package com.grindset.backend.service.interview;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grindset.backend.common.BizException;
import com.grindset.backend.common.ErrorCode;
import com.grindset.backend.common.InterviewQuestionType;
import com.grindset.backend.common.InterviewStyle;
import com.grindset.backend.common.JobLevel;
import com.grindset.backend.common.SnowflakeIdGenerator;
import com.grindset.backend.dedup.InterviewDedupService;
import com.grindset.backend.dto.CreateInterviewRequest;
import com.grindset.backend.dto.InterviewDetail;
import com.grindset.backend.dto.InterviewStats;
import com.grindset.backend.dto.InterviewSummary;
import com.grindset.backend.dto.JdProfile;
import com.grindset.backend.dto.PageResult;
import com.grindset.backend.entity.InterviewMessage;
import com.grindset.backend.entity.InterviewQuestion;
import com.grindset.backend.entity.InterviewSession;
import com.grindset.backend.entity.Resume;
import com.grindset.backend.mapper.InterviewMessageMapper;
import com.grindset.backend.mapper.InterviewQuestionMapper;
import com.grindset.backend.mapper.InterviewSessionMapper;
import com.grindset.backend.mapper.InterviewWeaknessMapper;
import com.grindset.backend.mapper.ResumeMapper;
import com.grindset.backend.dto.ResumeDetail;
import com.grindset.backend.service.ResumeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.grindset.backend.service.interview.InterviewConstants.DEFAULT_CODING_TIME_LIMIT_SEC;
import static com.grindset.backend.service.interview.InterviewConstants.MAX_FOCUS;
import static com.grindset.backend.service.interview.InterviewConstants.QUESTION_COUNTS;

import static com.grindset.backend.common.constant.InterviewSessionStatus.FINISHED;
import static com.grindset.backend.common.constant.InterviewSessionStatus.ONGOING;
import static com.grindset.backend.service.interview.InterviewViews.format;
import static com.grindset.backend.common.Numbers.intValue;

/**
 * 面试会话生命周期:创建、列表、详情、删除,以及会话归属校验。
 * 出题答题在 {@link InterviewTurnService},复盘在 {@link InterviewReportService}。
 */
@Service
public class InterviewSessionService {

    private static final Logger log = LoggerFactory.getLogger(InterviewSessionService.class);

    private final InterviewSessionMapper sessionMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewMessageMapper messageMapper;
    private final InterviewWeaknessMapper weaknessMapper;
    private final ResumeMapper resumeMapper;
    private final ResumeService resumeService;
    private final InterviewJdService jdService;
    private final InterviewWeaknessViewAugmenter weaknessViewAugmenter;
    private final InterviewDedupService dedupService;
    private final SnowflakeIdGenerator idGenerator;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public InterviewSessionService(InterviewSessionMapper sessionMapper,
                                   InterviewQuestionMapper questionMapper,
                                   InterviewMessageMapper messageMapper,
                                   InterviewWeaknessMapper weaknessMapper,
                                   ResumeMapper resumeMapper,
                                   ResumeService resumeService,
                                   InterviewJdService jdService,
                                   InterviewWeaknessViewAugmenter weaknessViewAugmenter,
                                   InterviewDedupService dedupService,
                                   SnowflakeIdGenerator idGenerator,
                                   TransactionTemplate transactionTemplate,
                                   ObjectMapper objectMapper) {
        this.sessionMapper = sessionMapper;
        this.questionMapper = questionMapper;
        this.messageMapper = messageMapper;
        this.weaknessMapper = weaknessMapper;
        this.resumeMapper = resumeMapper;
        this.resumeService = resumeService;
        this.jdService = jdService;
        this.weaknessViewAugmenter = weaknessViewAugmenter;
        this.dedupService = dedupService;
        this.idGenerator = idGenerator;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    /** 创建会话:校验简历归属与解析状态,不在这里出题 */
    public InterviewDetail create(long userId, CreateInterviewRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请求不能为空");
        }
        long resumeId = parseId(request.getResumeId(), "简历 ID 不合法");

        String company = jdService.normalizeCompany(request.getCompany());
        String jdText = jdService.normalizeJdText(request.getJdText());

        String position = request.getPosition() == null ? "" : request.getPosition().strip();
        if (position.isEmpty() && jdText == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请选择面试岗位");
        }
        if (position.length() > 64) {
            throw new BizException(ErrorCode.BAD_REQUEST, "面试岗位过长");
        }

        InterviewStyle style = InterviewStyle.from(request.getStyle());
        if (style == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "面试风格不合法");
        }

        String round = request.getRound() == null ? null : request.getRound().strip();
        if (round != null && round.isEmpty()) {
            round = null;
        }
        if (round != null && round.length() > 32) {
            throw new BizException(ErrorCode.BAD_REQUEST, "面试轮次过长");
        }

        List<String> focus = normalizeFocus(request.getFocus());

        JobLevel jobLevel = JobLevel.from(request.getJobLevel());
        if (request.getJobLevel() != null && !request.getJobLevel().isBlank() && jobLevel == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "岗位级别不合法");
        }

        int questionCount = request.getQuestionCount() == null ? 5 : request.getQuestionCount();
        if (!QUESTION_COUNTS.contains(questionCount)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "题数只能是 3 / 5 / 8");
        }

        ResumeDetail resume = resumeService.get(userId, resumeId);
        if (resume.parseStatus() != 1) {
            throw new BizException(ErrorCode.BAD_REQUEST, "这份简历还没有解析成功,请先在简历管理页重新上传");
        }

        if (jobLevel == null) {
            jobLevel = JobLevel.fromCandidateType(resume.candidateType());
        }
        // 前端预览过就直接用回传画像,避免创建时再调一次模型;否则现场解析
        JdProfile jdProfile = jdText == null ? null
                : jdService.normalizeProvided(request.getJdProfile(), position, company, jobLevel);
        if (jdProfile == null) {
            jdProfile = jdService.parseProfile(userId, resumeId,
                    position.isEmpty() ? "目标岗位" : position, jdText, company, jobLevel);
        }
        if (position.isEmpty() && jdProfile != null && jdProfile.title() != null) {
            position = jdProfile.title();
        }
        if (position.isEmpty()) {
            position = "目标岗位";
        }
        if (company == null && jdProfile != null) {
            company = jdProfile.company();
        }

        long sessionId = idGenerator.nextId();
        InterviewSession session = new InterviewSession();
        session.setId(sessionId);
        session.setUserId(userId);
        session.setResumeId(resumeId);
        session.setPosition(position);
        session.setCompany(company);
        session.setJobLevel(jobLevel);
        session.setJdText(jdText);
        session.setJdProfileJson(jdService.toJson(jdProfile));
        session.setStyle(style);
        session.setRound(round);
        session.setFocus(focus);
        session.setQuestionCount(questionCount);
        // 产品约定:非 HR 面必须包含一道手撕代码,HR 面自动关闭,不信任前端开关
        boolean hrRound = round != null && round.contains("HR");
        session.setCodingEnabled(hrRound ? 0 : 1);
        session.setCodingTimeLimitSec(normalizeCodingLimit(request.getCodingTimeLimitSec()));
        session.setCompletedQuestions(0);
        session.setStatus(ONGOING);
        session.setStartedAt(LocalDateTime.now());
        sessionMapper.insert(session);

        return detail(userId, sessionId);
    }

    /** 历史会话列表：分页 + 筛选 + 排序，最新在前 */
    public PageResult<InterviewSummary> list(long userId, List<Long> filterResumeIds, Integer status,
                                             String keyword, Integer minScore, Integer maxScore,
                                             LocalDate from, LocalDate to, String sort,
                                             int page, int size) {
        int pageNo = Math.max(1, page);
        int pageSize = Math.min(50, Math.max(1, size));
        String kw = keyword == null ? "" : keyword.strip();

        // 关键词命中简历文件名时，把对应 resumeId 一并作为 OR 条件
        List<Long> keywordResumeIds = List.of();
        if (!kw.isEmpty()) {
            keywordResumeIds = resumeMapper.selectList(new QueryWrapper<Resume>()
                            .eq("user_id", userId)
                            .like("file_name", kw))
                    .stream().map(Resume::getId).toList();
        }

        QueryWrapper<InterviewSession> countWrapper = new QueryWrapper<>();
        applyFilters(countWrapper, userId, filterResumeIds, status, kw, keywordResumeIds,
                minScore, maxScore, from, to);
        Long count = sessionMapper.selectCount(countWrapper);
        long total = count == null ? 0 : count;

        List<InterviewSession> sessions = List.of();
        if (total > 0) {
            QueryWrapper<InterviewSession> pageWrapper = new QueryWrapper<>();
            applyFilters(pageWrapper, userId, filterResumeIds, status, kw, keywordResumeIds,
                    minScore, maxScore, from, to);
            applySort(pageWrapper, sort);
            long offset = (long) (pageNo - 1) * pageSize;
            pageWrapper.last("LIMIT " + offset + "," + pageSize);
            sessions = sessionMapper.selectList(pageWrapper);
        }
        return new PageResult<>(toSummaries(sessions), total, pageNo, pageSize);
    }

    /** 面试档案统计：概览、趋势、维度平均、高频弱项 */
    public InterviewStats stats(long userId) {
        List<InterviewSession> sessions = sessionMapper.selectList(new QueryWrapper<InterviewSession>()
                .eq("user_id", userId)
                .orderByAsc("created_at"));
        int total = sessions.size();
        int finished = 0;
        int ongoing = 0;
        int weekCount = 0;
        int scoreSum = 0;
        int scoreCount = 0;
        int best = 0;
        LocalDateTime weekAgo = LocalDateTime.now().minusDays(7);
        List<InterviewStats.ScorePoint> trend = new ArrayList<>();
        Map<String, Integer> dimensionSum = new LinkedHashMap<>();
        Map<String, Integer> dimensionCount = new LinkedHashMap<>();
        Map<String, Integer> weaknessCount = new LinkedHashMap<>();

        for (InterviewSession session : sessions) {
            if (intValue(session.getStatus()) == FINISHED) {
                finished++;
            } else {
                ongoing++;
            }
            if (session.getCreatedAt() != null && session.getCreatedAt().isAfter(weekAgo)) {
                weekCount++;
            }
            if (session.getOverallScore() != null) {
                scoreSum += session.getOverallScore();
                scoreCount++;
                best = Math.max(best, session.getOverallScore());
                if (session.getCreatedAt() != null) {
                    trend.add(new InterviewStats.ScorePoint(
                            session.getCreatedAt().toLocalDate().toString(), session.getOverallScore()));
                }
            }

            ReportPreview preview = reportPreview(session.getReportJson());
            for (Map.Entry<String, Integer> entry : preview.dimensionScores().entrySet()) {
                dimensionSum.merge(entry.getKey(), entry.getValue(), Integer::sum);
                dimensionCount.merge(entry.getKey(), 1, Integer::sum);
            }
            for (String name : preview.weakPoints()) {
                weaknessCount.merge(name, 1, Integer::sum);
            }
        }

        List<InterviewStats.ScorePoint> trendTail = trend.size() > 10
                ? trend.subList(trend.size() - 10, trend.size()) : trend;
        Map<String, Double> dimensionAvg = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : dimensionSum.entrySet()) {
            int count = dimensionCount.getOrDefault(entry.getKey(), 0);
            dimensionAvg.put(entry.getKey(), count == 0 ? 0.0
                    : round1((double) entry.getValue() / count));
        }
        List<InterviewStats.WeaknessStat> topWeaknesses = weaknessCount.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .map(entry -> new InterviewStats.WeaknessStat(entry.getKey(), entry.getValue()))
                .toList();
        Double avgScore = scoreCount == 0 ? null : round1((double) scoreSum / scoreCount);
        Integer bestScore = scoreCount == 0 ? null : best;
        return new InterviewStats(total, finished, ongoing, avgScore, bestScore, weekCount,
                List.copyOf(trendTail), dimensionAvg, topWeaknesses);
    }

    /** 复用原场配置再开一场，题目和弱项会重新生成 */
    public InterviewDetail retry(long userId, long id) {
        InterviewSession source = requireOwned(userId, id);
        CreateInterviewRequest request = new CreateInterviewRequest();
        request.setResumeId(String.valueOf(source.getResumeId()));
        request.setPosition(source.getPosition());
        request.setCompany(source.getCompany());
        request.setJobLevel(source.getJobLevel() == null ? null : source.getJobLevel().code());
        request.setJdText(source.getJdText());
        request.setJdProfile(jdService.profileOf(source));
        request.setStyle(source.getStyle() == null ? null : source.getStyle().code());
        request.setRound(source.getRound());
        request.setFocus(source.getFocus());
        request.setQuestionCount(source.getQuestionCount());
        request.setCodingEnabled(source.getCodingEnabled() != null && source.getCodingEnabled() == 1);
        request.setCodingTimeLimitSec(source.getCodingTimeLimitSec());
        return create(userId, request);
    }

    private static void applyFilters(QueryWrapper<InterviewSession> wrapper, long userId,
                                     List<Long> filterResumeIds, Integer status, String keyword,
                                     List<Long> keywordResumeIds, Integer minScore, Integer maxScore,
                                     LocalDate from, LocalDate to) {
        wrapper.eq("user_id", userId);
        if (filterResumeIds != null && !filterResumeIds.isEmpty()) {
            if (filterResumeIds.size() > 50) {
                throw new BizException(ErrorCode.BAD_REQUEST, "简历筛选数量过多");
            }
            wrapper.in("resume_id", filterResumeIds);
        }
        if (status != null) {
            wrapper.eq("status", status);
        }
        if (minScore != null) {
            wrapper.ge("overall_score", minScore);
        }
        if (maxScore != null) {
            wrapper.le("overall_score", maxScore);
        }
        if (from != null) {
            wrapper.ge("created_at", from.atStartOfDay());
        }
        if (to != null) {
            wrapper.lt("created_at", to.plusDays(1).atStartOfDay());
        }
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.and(w -> {
                w.like("position", keyword).or().like("company", keyword);
                if (!keywordResumeIds.isEmpty()) {
                    w.or().in("resume_id", keywordResumeIds);
                }
            });
        }
    }

    private static void applySort(QueryWrapper<InterviewSession> wrapper, String sort) {
        String value = sort == null ? "" : sort.strip();
        switch (value) {
            case "createdAt_asc", "created_asc" -> wrapper.orderByAsc("created_at");
            case "score_desc" -> wrapper.orderByDesc("overall_score").orderByDesc("created_at");
            case "score_asc" -> wrapper.orderByAsc("overall_score").orderByDesc("created_at");
            default -> wrapper.orderByDesc("created_at");
        }
    }

    private List<InterviewSummary> toSummaries(List<InterviewSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        List<Long> resumeIds = sessions.stream().map(InterviewSession::getResumeId).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        for (Resume resume : resumeMapper.selectBatchIds(resumeIds)) {
            names.put(resume.getId(), resume.getFileName());
        }

        List<InterviewSummary> result = new ArrayList<>(sessions.size());
        for (InterviewSession session : sessions) {
            ReportPreview preview = reportPreview(session.getReportJson());
            result.add(new InterviewSummary(String.valueOf(session.getId()),
                    names.getOrDefault(session.getResumeId(), "已删除的简历"),
                    session.getPosition(), session.getCompany(), styleCode(session), session.getRound(),
                    intValue(session.getQuestionCount()), intValue(session.getCompletedQuestions()),
                    intValue(session.getStatus()), session.getOverallScore(),
                    format(session.getCreatedAt()),
                    session.getFinishedAt() == null ? null : format(session.getFinishedAt()),
                    durationMinutes(session),
                    preview.available(),
                    preview.weakPoints().stream().limit(3).toList(),
                    preview.dimensionScores()));
        }
        return result;
    }

    /** 从 report_json 里抽取列表需要的弱项和维度分，坏 JSON 不影响列表 */
    private ReportPreview reportPreview(String json) {
        if (json == null || json.isBlank()) {
            return ReportPreview.EMPTY;
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            Map<String, Integer> dimensions = new LinkedHashMap<>();
            JsonNode dimensionNode = root.path("dimensionScores");
            if (dimensionNode.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> iterator = dimensionNode.fields();
                while (iterator.hasNext()) {
                    Map.Entry<String, JsonNode> entry = iterator.next();
                    dimensions.put(entry.getKey(), entry.getValue().asInt());
                }
            }

            List<String> weakPoints = new ArrayList<>();
            JsonNode weaknesses = root.path("weaknesses");
            if (weaknesses.isArray()) {
                for (JsonNode item : weaknesses) {
                    String name = item.path("kpName").asText("");
                    if (name.isBlank()) {
                        name = item.path("name").asText("");
                    }
                    if (!name.isBlank() && !weakPoints.contains(name)) {
                        weakPoints.add(name);
                    }
                }
            }
            if (weakPoints.isEmpty()) {
                JsonNode legacy = root.path("weakPoints");
                if (legacy.isArray()) {
                    for (JsonNode item : legacy) {
                        String name = item.asText("");
                        if (!name.isBlank() && !weakPoints.contains(name)) {
                            weakPoints.add(name);
                        }
                    }
                }
            }
            return new ReportPreview(true, List.copyOf(weakPoints), dimensions);
        } catch (Exception e) {
            log.warn("面试报告摘要解析失败", e);
            return ReportPreview.EMPTY;
        }
    }

    private static Integer durationMinutes(InterviewSession session) {
        if (intValue(session.getStatus()) != FINISHED) {
            return null;
        }
        if (session.getDurationSec() != null && session.getDurationSec() > 0) {
            return Math.max(1, session.getDurationSec() / 60);
        }
        LocalDateTime start = session.getStartedAt() == null
                ? session.getCreatedAt() : session.getStartedAt();
        LocalDateTime end = session.getFinishedAt() == null
                ? session.getUpdatedAt() : session.getFinishedAt();
        if (start == null || end == null || end.isBefore(start)) {
            return null;
        }
        long seconds = Duration.between(start, end).getSeconds();
        return seconds <= 0 ? null : Math.max(1, (int) (seconds / 60));
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private record ReportPreview(boolean available, List<String> weakPoints,
                                 Map<String, Integer> dimensionScores) {
        private static final ReportPreview EMPTY =
                new ReportPreview(false, List.of(), Map.of());
    }

    /** 会话详情,刷新页面后靠它恢复全部线程 */
    public InterviewDetail detail(long userId, long id) {
        InterviewSession session = requireOwned(userId, id);
        return buildDetail(session);
    }

    /** 删除会话及全部线程消息 */
    public void delete(long userId, long id) {
        InterviewSession session = requireOwned(userId, id);
        // 先清理语义记忆和向量，再删业务数据；去重服务失败不影响删除
        dedupService.deleteSession(userId, id);
        transactionTemplate.executeWithoutResult(status -> {
            List<InterviewQuestion> questions = questionMapper.selectList(
                    new QueryWrapper<InterviewQuestion>().eq("session_id", id));
            if (!questions.isEmpty()) {
                List<Long> questionIds = questions.stream().map(InterviewQuestion::getId).toList();
                messageMapper.delete(new QueryWrapper<InterviewMessage>().in("question_id", questionIds));
                questionMapper.delete(new QueryWrapper<InterviewQuestion>().eq("session_id", id));
            }
            weaknessMapper.delete(new QueryWrapper<com.grindset.backend.entity.InterviewWeakness>()
                    .eq("user_id", userId)
                    .eq("session_id", id));
            sessionMapper.deleteById(session.getId());
        });
    }

    /** 归属校验失败统一 404,避免泄露会话是否存在 */
    public InterviewSession requireOwned(long userId, long id) {
        InterviewSession session = sessionMapper.selectById(id);
        if (session == null || session.getUserId() == null || session.getUserId() != userId) {
            throw new BizException(ErrorCode.NOT_FOUND, "面试会话不存在");
        }
        return session;
    }

    private InterviewDetail buildDetail(InterviewSession session) {
        Resume resume = resumeMapper.selectById(session.getResumeId());
        String resumeFileName = resume == null ? "已删除的简历" : resume.getFileName();

        List<InterviewQuestion> questions = questionMapper.selectList(new QueryWrapper<InterviewQuestion>()
                .eq("session_id", session.getId())
                .orderByAsc("seq"));
        Map<Long, List<InterviewMessage>> messagesByQuestion = new LinkedHashMap<>();
        if (!questions.isEmpty()) {
            List<Long> questionIds = questions.stream().map(InterviewQuestion::getId).toList();
            List<InterviewMessage> messages = messageMapper.selectList(new QueryWrapper<InterviewMessage>()
                    .in("question_id", questionIds)
                    .orderByAsc("seq"));
            for (InterviewMessage message : messages) {
                messagesByQuestion.computeIfAbsent(message.getQuestionId(), key -> new ArrayList<>()).add(message);
            }
        }

        List<InterviewDetail.QuestionView> questionViews = new ArrayList<>(questions.size());
        for (InterviewQuestion question : questions) {
            List<InterviewDetail.MessageView> messages = messagesByQuestion
                    .getOrDefault(question.getId(), List.of()).stream()
                    .map(InterviewViews::toView)
                    .toList();
            questionViews.add(new InterviewDetail.QuestionView(String.valueOf(question.getId()),
                    intValue(question.getSeq()),
                    (question.getQuestionType() == null
                            ? InterviewQuestionType.VERBAL : question.getQuestionType()).name(),
                    intValue(question.getStatus()),
                    intValue(question.getFollowUpCount()), question.getScore(),
                    question.getKnowledgePoints() == null ? List.of() : question.getKnowledgePoints(),
                    question.getCompetency(),
                    InterviewViews.jdGapOf(objectMapper, question.getEvaluationJson()),
                    question.getComment(), question.getSuggestion(),
                    question.getCodingQuestionId() == null ? null : String.valueOf(question.getCodingQuestionId()),
                    question.getCodingTitle(), question.getJudgeStatus(),
                    question.getPassed(), question.getTotal(),
                    question.getCodingSubmissionId() == null ? null : String.valueOf(question.getCodingSubmissionId()),
                    format(question.getDeadlineAt()), messages));
        }

        InterviewDetail.ReportView report = null;
        if (session.getReportJson() != null && !session.getReportJson().isBlank()) {
            report = InterviewViews.parseReport(objectMapper, session.getReportJson());
            report = weaknessViewAugmenter.augment(session.getUserId(), session.getId(), report, questions);
        }

        JdProfile jdProfile = jdService.profileOf(session);
        boolean jdEnabled = session.getJdText() != null && !session.getJdText().isBlank();
        return new InterviewDetail(String.valueOf(session.getId()), String.valueOf(session.getResumeId()),
                resumeFileName, session.getPosition(), session.getCompany(),
                session.getJobLevel() == null ? null : session.getJobLevel().code(),
                jdEnabled, jdProfile,
                styleCode(session), session.getRound(),
                session.getFocus() == null ? List.of() : session.getFocus(),
                intValue(session.getQuestionCount()),
                intValue(session.getCodingEnabled()) == 1,
                positive(session.getCodingTimeLimitSec(), DEFAULT_CODING_TIME_LIMIT_SEC),
                intValue(session.getCompletedQuestions()),
                intValue(session.getStatus()), session.getOverallScore(),
                format(session.getCreatedAt()),
                session.getFinishedAt() == null ? null : format(session.getFinishedAt()),
                durationMinutes(session),
                questionViews, report);
    }

    private static String styleCode(InterviewSession session) {
        return session.getStyle() == null ? null : session.getStyle().code();
    }

    private List<String> normalizeFocus(List<String> focus) {
        List<String> result = new ArrayList<>();
        if (focus == null) {
            return result;
        }
        for (String item : focus) {
            if (item == null || item.isBlank()) {
                continue;
            }
            if (result.size() >= MAX_FOCUS) {
                throw new BizException(ErrorCode.BAD_REQUEST, "侧重方向最多选 " + MAX_FOCUS + " 个");
            }
            String value = item.strip();
            if (value.length() > 32) {
                throw new BizException(ErrorCode.BAD_REQUEST, "侧重方向过长");
            }
            result.add(value);
        }
        return result;
    }

    private static int normalizeCodingLimit(Integer value) {
        if (value == null || value <= 0) {
            return DEFAULT_CODING_TIME_LIMIT_SEC;
        }
        return Math.min(7200, Math.max(300, value));
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static long parseId(String value, String message) {
        try {
            return Long.parseLong(value == null ? "" : value.strip());
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, message);
        }
    }
}
