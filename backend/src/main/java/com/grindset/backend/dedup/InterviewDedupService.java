package com.grindset.backend.dedup;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grindset.backend.common.Numbers;
import com.grindset.backend.common.SnowflakeIdGenerator;
import com.grindset.backend.config.EmbeddingProperties;
import com.grindset.backend.config.InterviewDedupProperties;
import com.grindset.backend.config.InterviewProperties;
import com.grindset.backend.dto.DedupMetrics;
import com.grindset.backend.dto.DedupTraceView;
import com.grindset.backend.entity.InterviewDedupTrace;
import com.grindset.backend.entity.InterviewQuestion;
import com.grindset.backend.entity.InterviewQuestionMemory;
import com.grindset.backend.entity.InterviewSession;
import com.grindset.backend.mapper.InterviewDedupTraceMapper;
import com.grindset.backend.service.EmbeddingService;
import com.grindset.backend.vector.QdrantClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 出题去重服务：历史检索、候选评估、策略选择、溯源与指标。
 * SHADOW 只记录；ENFORCE 会选第一个通过策略的候选，全部不通过时按最低相似度兜底。
 */
@Service
public class InterviewDedupService {

    private static final Logger log = LoggerFactory.getLogger(InterviewDedupService.class);

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InterviewDedupProperties properties;
    private final EmbeddingProperties embeddingProperties;
    private final InterviewProperties interviewProperties;
    private final EmbeddingService embeddingService;
    private final InterviewQuestionMemoryService memoryService;
    private final InterviewDedupPolicyService policyService;
    private final InterviewDedupTraceMapper traceMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

    public InterviewDedupService(InterviewDedupProperties properties,
                                 EmbeddingProperties embeddingProperties,
                                 InterviewProperties interviewProperties,
                                 EmbeddingService embeddingService,
                                 InterviewQuestionMemoryService memoryService,
                                 InterviewDedupPolicyService policyService,
                                 InterviewDedupTraceMapper traceMapper,
                                 SnowflakeIdGenerator idGenerator,
                                 ObjectMapper objectMapper) {
        this.properties = properties;
        this.embeddingProperties = embeddingProperties;
        this.interviewProperties = interviewProperties;
        this.embeddingService = embeddingService;
        this.memoryService = memoryService;
        this.policyService = policyService;
        this.traceMapper = traceMapper;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
    }

    public boolean isEnabled() {
        return properties.isEnabled() && !"OFF".equalsIgnoreCase(properties.getMode());
    }

    public boolean isEnforce() {
        return isEnabled() && "ENFORCE".equalsIgnoreCase(properties.getMode());
    }

    public DedupPolicy resolvePolicy(long userId, InterviewSession session, String competency) {
        return policyService.resolve(userId,
                session == null ? null : session.getPosition(), competency);
    }

    public DedupHistory historyContext(long userId, InterviewSession session, String competency) {
        return historyContext(userId, session, competency,
                resolvePolicy(userId, session, competency));
    }

    /** 出题前：按岗位/轮次/能力项检索历史题，分成“不要重复”和“可以复测”两组 */
    public DedupHistory historyContext(long userId, InterviewSession session, String competency,
                                       DedupPolicy policy) {
        if (!isEnabled()) {
            return DedupHistory.EMPTY;
        }
        try {
            String query = "岗位：" + blankToEmpty(session.getPosition())
                    + "；轮次：" + blankToEmpty(session.getRound())
                    + "；能力项：" + blankToEmpty(competency);
            float[] vector = embeddingService.embedOne(query);
            List<QdrantClient.Hit> hits = memoryService.search(vector, userId, policy.historyLimit());
            List<DedupHistoryItem> items = toItems(hits);
            if (items.isEmpty()) {
                items = recentItems(userId, policy.historyLimit() * 2);
            }
            List<DedupHistoryItem> avoid = items.stream()
                    .filter(item -> item.score() == null || item.score() > policy.lowScore())
                    .limit(policy.historyLimit())
                    .toList();
            List<DedupHistoryItem> revisit = items.stream()
                    .filter(item -> item.score() != null && item.score() <= policy.lowScore())
                    .limit(policy.historyLimit())
                    .toList();
            return new DedupHistory(avoid, revisit);
        } catch (Exception e) {
            log.warn("出题历史检索失败 userId={} reason={}", userId, e.getMessage());
            List<DedupHistoryItem> items = recentItems(userId, policy.historyLimit() * 2);
            return new DedupHistory(
                    items.stream()
                            .filter(item -> item.score() == null || item.score() > policy.lowScore())
                            .limit(policy.historyLimit())
                            .toList(),
                    items.stream()
                            .filter(item -> item.score() != null && item.score() <= policy.lowScore())
                            .limit(policy.historyLimit())
                            .toList());
        }
    }

    /** 单题校验（兼容旧调用） */
    public DedupCheckResult checkAndTrace(long userId, InterviewSession session,
                                          InterviewQuestion question, String candidateText,
                                          int latencyMs) {
        DedupPolicy policy = resolvePolicy(userId, session,
                question == null ? null : question.getCompetency());
        return checkAndTrace(userId, session, question, candidateText, latencyMs, policy, null);
    }

    /** 单题校验：语义检索 + 策略判断 + 写溯源 */
    public DedupCheckResult checkAndTrace(long userId, InterviewSession session,
                                          InterviewQuestion question, String candidateText,
                                          int latencyMs, DedupPolicy policy, String angle) {
        if (!isEnabled()) {
            return DedupCheckResult.skipped("OFF");
        }
        try {
            float[] vector = embeddingService.embedOne(candidateText);
            List<QdrantClient.Hit> hits = memoryService.search(vector, userId, policy.checkLimit());
            DedupHistoryItem matched = null;
            for (DedupHistoryItem item : toItems(hits)) {
                if (question != null && question.getId() != null
                        && item.questionId() != null && item.questionId().equals(question.getId())) {
                    continue;
                }
                if (matched == null || item.similarity() > matched.similarity()) {
                    matched = item;
                }
            }

            String decision;
            String reason;
            if (matched == null || matched.similarity() < policy.softRejectSimilarity()) {
                decision = "ACCEPT";
                reason = null;
            } else if (matched.similarity() >= policy.hardRejectSimilarity()) {
                decision = "DUPLICATE";
                reason = "HARD_DUPLICATE";
            } else if (matched.score() == null) {
                decision = "DUPLICATE";
                reason = "UNSCORED_HISTORY";
            } else if (matched.score() >= policy.highScore() && isRecent(matched.askedAt(), policy)) {
                decision = "DUPLICATE";
                reason = "HIGH_SCORE_RECENT";
            } else if (matched.score() <= policy.lowScore()) {
                decision = "ALLOW_REVISIT";
                reason = "LOW_SCORE_REVISIT";
            } else {
                decision = "DUPLICATE";
                reason = "SOFT_DUPLICATE";
            }

            DedupCheckResult result = new DedupCheckResult(decision, reason,
                    matched == null ? null : round4(matched.similarity()), matched, false, null);
            Long traceId = recordTrace(userId, session, question, candidateText, angle,
                    result, policy, latencyMs);
            return new DedupCheckResult(result.decision(), result.reason(), result.maxSimilarity(),
                    result.matched(), false, traceId);
        } catch (Exception e) {
            log.warn("出题去重校验失败 sessionId={} reason={}",
                    session == null ? null : session.getId(), e.getMessage());
            DedupCheckResult skipped = DedupCheckResult.skipped("VECTOR_UNAVAILABLE");
            Long traceId = recordTrace(userId, session, question, candidateText, angle,
                    skipped, policy, latencyMs);
            return new DedupCheckResult(skipped.decision(), skipped.reason(), null, null, true, traceId);
        }
    }

    /**
     * 多候选评估与选择。
     * SHADOW 选第一个候选，只记录；ENFORCE 选第一个通过策略的候选，全部拒绝时选相似度最低的兜底。
     */
    public DedupSelection selectCandidates(long userId, InterviewSession session, int seq,
                                           String competency, List<QuestionCandidate> candidates,
                                           DedupPolicy policy, int latencyMs) {
        List<DedupCheckResult> checks = new ArrayList<>();
        for (QuestionCandidate candidate : candidates) {
            InterviewQuestion placeholder = new InterviewQuestion();
            placeholder.setSeq(seq);
            placeholder.setCompetency(candidate.competency() == null
                    || candidate.competency().isBlank() ? competency : candidate.competency());
            checks.add(checkAndTrace(userId, session, placeholder, candidate.question(),
                    latencyMs, policy, candidate.angle()));
        }
        if (checks.isEmpty()) {
            return new DedupSelection(-1, checks, policy, false);
        }

        int chosen = 0;
        boolean fallback = false;
        if (isEnforce()) {
            int accepted = -1;
            for (int i = 0; i < checks.size(); i++) {
                if (checks.get(i).acceptable()) {
                    accepted = i;
                    break;
                }
            }
            if (accepted >= 0) {
                chosen = accepted;
            } else {
                fallback = true;
                double best = Double.MAX_VALUE;
                for (int i = 0; i < checks.size(); i++) {
                    double similarity = checks.get(i).maxSimilarity() == null
                            ? 0 : checks.get(i).maxSimilarity();
                    if (similarity < best) {
                        best = similarity;
                        chosen = i;
                    }
                }
            }
        }
        return new DedupSelection(chosen, checks, policy, fallback);
    }

    /** 选中候选落库后，把对应溯源记录标记为最终题；兜底时改 decision=FALLBACK */
    public void markSelected(Long traceRowId, Long questionId, String decision) {
        if (traceRowId == null) {
            return;
        }
        try {
            InterviewDedupTrace patch = new InterviewDedupTrace();
            patch.setId(traceRowId);
            patch.setSelectedQuestionId(questionId);
            if (decision != null) {
                patch.setDecision(decision);
            }
            traceMapper.updateById(patch);
        } catch (Exception e) {
            log.warn("出题溯源选中标记失败 traceId={} reason={}", traceRowId, e.getMessage());
        }
    }

    public void indexQuestion(long userId, InterviewQuestion question, String questionText) {
        memoryService.index(question, questionText, userId);
    }

    public void updateScore(long questionId, Integer score, List<String> kpNames) {
        memoryService.updateScore(questionId, score, kpNames);
    }

    public void deleteSession(long userId, long sessionId) {
        memoryService.deleteBySession(userId, sessionId);
        try {
            traceMapper.delete(new QueryWrapper<InterviewDedupTrace>()
                    .eq("user_id", userId)
                    .eq("session_id", sessionId));
        } catch (Exception e) {
            log.warn("出题溯源清理失败 sessionId={} reason={}", sessionId, e.getMessage());
        }
    }

    /** 管理端按会话/用户查溯源 */
    public List<DedupTraceView> traces(Long sessionId, Long userId, int limit) {
        QueryWrapper<InterviewDedupTrace> wrapper = new QueryWrapper<>();
        if (sessionId != null) {
            wrapper.eq("session_id", sessionId);
        }
        if (userId != null) {
            wrapper.eq("user_id", userId);
        }
        wrapper.orderByDesc("created_at")
                .last("LIMIT " + Math.max(1, Math.min(200, limit)));
        return traceMapper.selectList(wrapper).stream().map(this::toView).toList();
    }

    /** 管理端指标：拒绝率、兜底率、平均相似度、平均耗时 */
    public DedupMetrics metrics(LocalDate from, LocalDate to) {
        QueryWrapper<InterviewDedupTrace> wrapper = new QueryWrapper<>();
        if (from != null) {
            wrapper.ge("created_at", from.atStartOfDay());
        }
        if (to != null) {
            wrapper.lt("created_at", to.plusDays(1).atStartOfDay());
        }
        List<InterviewDedupTrace> rows = traceMapper.selectList(wrapper);
        long total = rows.size();
        long accept = 0;
        long duplicate = 0;
        long allowRevisit = 0;
        long fallback = 0;
        long skipped = 0;
        double similaritySum = 0;
        long similarityCount = 0;
        double latencySum = 0;
        long latencyCount = 0;
        for (InterviewDedupTrace row : rows) {
            String decision = row.getDecision() == null ? "" : row.getDecision();
            switch (decision) {
                case "ACCEPT" -> accept++;
                case "DUPLICATE" -> duplicate++;
                case "ALLOW_REVISIT" -> allowRevisit++;
                case "FALLBACK" -> fallback++;
                default -> skipped++;
            }
            if (row.getMaxSimilarity() != null) {
                similaritySum += row.getMaxSimilarity();
                similarityCount++;
            }
            if (row.getLatencyMs() != null) {
                latencySum += row.getLatencyMs();
                latencyCount++;
            }
        }
        double duplicateRate = total == 0 ? 0 : round4((double) duplicate / total);
        Double avgSimilarity = similarityCount == 0 ? null
                : round4(similaritySum / similarityCount);
        Double avgLatency = latencyCount == 0 ? null
                : Math.round(latencySum / latencyCount * 10.0) / 10.0;
        return new DedupMetrics(total, accept, duplicate, allowRevisit, fallback, skipped,
                duplicateRate, avgSimilarity, avgLatency);
    }

    private List<DedupHistoryItem> toItems(List<QdrantClient.Hit> hits) {
        if (hits == null || hits.isEmpty()) {
            return List.of();
        }
        List<Long> questionIds = new ArrayList<>();
        for (QdrantClient.Hit hit : hits) {
            questionIds.add(hit.id());
        }
        Map<Long, InterviewQuestionMemory> memories = memoryService.byQuestionIds(questionIds);
        List<DedupHistoryItem> items = new ArrayList<>();
        for (QdrantClient.Hit hit : hits) {
            InterviewQuestionMemory memory = memories.get(hit.id());
            if (memory == null) {
                continue;
            }
            items.add(new DedupHistoryItem(memory.getQuestionId(), memory.getSessionId(),
                    memory.getQuestionText(), memory.getCompetency(), memory.getScore(),
                    memory.getAskedAt(), hit.score()));
        }
        return items;
    }

    private List<DedupHistoryItem> recentItems(long userId, int limit) {
        List<DedupHistoryItem> items = new ArrayList<>();
        for (InterviewQuestionMemory memory : memoryService.recent(userId, limit)) {
            items.add(new DedupHistoryItem(memory.getQuestionId(), memory.getSessionId(),
                    memory.getQuestionText(), memory.getCompetency(), memory.getScore(),
                    memory.getAskedAt(), 0.0));
        }
        return items;
    }

    private Long recordTrace(long userId, InterviewSession session, InterviewQuestion question,
                             String candidateText, String angle, DedupCheckResult result,
                             DedupPolicy policy, int latencyMs) {
        try {
            InterviewDedupTrace trace = new InterviewDedupTrace();
            trace.setId(idGenerator.nextId());
            trace.setTraceId(UUID.randomUUID().toString());
            trace.setUserId(userId);
            trace.setSessionId(session == null ? 0L : session.getId());
            trace.setSeq(question == null ? 0 : Numbers.intValue(question.getSeq()));
            trace.setCandidateText(candidateText);
            trace.setCompetency(question == null ? null : question.getCompetency());
            trace.setCandidateAngle(angle);
            trace.setEmbeddingModel(embeddingProperties.getModel());
            trace.setVectorCollection(properties.getCollection());
            trace.setMaxSimilarity(result.maxSimilarity());
            if (result.matched() != null) {
                trace.setMatchedQuestionId(result.matched().questionId());
                trace.setMatchedSessionId(result.matched().sessionId());
                trace.setMatchedScore(result.matched().score());
                trace.setMatchedAskedAt(result.matched().askedAt());
            }
            trace.setDecision(result.decision());
            trace.setRejectReason(result.reason());
            trace.setThresholdJson(thresholdJson(policy));
            trace.setPromptVersion(properties.getPromptVersion());
            trace.setPolicyVersion(policy.version());
            String generatorModel = interviewProperties.getLlm().getModel();
            trace.setGeneratorModel(generatorModel == null || generatorModel.isBlank()
                    ? null : generatorModel);
            trace.setMode(properties.getMode());
            trace.setLatencyMs(latencyMs);
            trace.setSelectedQuestionId(question == null ? null : question.getId());
            trace.setCreatedAt(LocalDateTime.now());
            traceMapper.insert(trace);
            return trace.getId();
        } catch (Exception e) {
            log.warn("出题去重溯源写入失败 sessionId={} reason={}",
                    session == null ? null : session.getId(), e.getMessage());
            return null;
        }
    }

    private String thresholdJson(DedupPolicy policy) {
        Map<String, Object> thresholds = new LinkedHashMap<>();
        thresholds.put("candidateCount", policy.candidateCount());
        thresholds.put("maxRegenerate", policy.maxRegenerate());
        thresholds.put("hardRejectSimilarity", policy.hardRejectSimilarity());
        thresholds.put("softRejectSimilarity", policy.softRejectSimilarity());
        thresholds.put("recentDays", policy.recentDays());
        thresholds.put("highScore", policy.highScore());
        thresholds.put("lowScore", policy.lowScore());
        thresholds.put("historyLimit", policy.historyLimit());
        thresholds.put("checkLimit", policy.checkLimit());
        thresholds.put("fallbackStrategy", policy.fallbackStrategy());
        try {
            return objectMapper.writeValueAsString(thresholds);
        } catch (Exception e) {
            return "{}";
        }
    }

    private DedupTraceView toView(InterviewDedupTrace trace) {
        return new DedupTraceView(
                String.valueOf(trace.getId()),
                trace.getTraceId(),
                trace.getUserId() == null ? null : String.valueOf(trace.getUserId()),
                trace.getSessionId() == null ? null : String.valueOf(trace.getSessionId()),
                Numbers.intValue(trace.getSeq()),
                trace.getCandidateText(),
                trace.getCompetency(),
                trace.getCandidateAngle(),
                trace.getMaxSimilarity(),
                trace.getMatchedQuestionId() == null ? null : String.valueOf(trace.getMatchedQuestionId()),
                trace.getMatchedSessionId() == null ? null : String.valueOf(trace.getMatchedSessionId()),
                trace.getMatchedScore(),
                format(trace.getMatchedAskedAt()),
                trace.getDecision(),
                trace.getRejectReason(),
                trace.getPromptVersion(),
                trace.getPolicyVersion(),
                trace.getGeneratorModel(),
                trace.getMode(),
                trace.getLatencyMs(),
                trace.getSelectedQuestionId() == null ? null : String.valueOf(trace.getSelectedQuestionId()),
                format(trace.getCreatedAt()));
    }

    private boolean isRecent(LocalDateTime askedAt, DedupPolicy policy) {
        return askedAt != null
                && askedAt.isAfter(LocalDateTime.now().minusDays(policy.recentDays()));
    }

    private static double round4(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : time.format(TIME_FORMAT);
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
