package com.grindset.backend.dedup;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.grindset.backend.config.EmbeddingProperties;
import com.grindset.backend.config.InterviewDedupProperties;
import com.grindset.backend.entity.InterviewQuestion;
import com.grindset.backend.entity.InterviewQuestionMemory;
import com.grindset.backend.mapper.InterviewQuestionMemoryMapper;
import com.grindset.backend.service.EmbeddingService;
import com.grindset.backend.vector.QdrantClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户历史题目记忆：MySQL 存事实与溯源，Qdrant 存向量。
 * 所有远程调用都按“尽力而为”处理，去重服务不可用不能影响面试主流程。
 */
@Service
public class InterviewQuestionMemoryService {

    private static final Logger log = LoggerFactory.getLogger(InterviewQuestionMemoryService.class);

    private static final String SOURCE = "interview_question";
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InterviewQuestionMemoryMapper memoryMapper;
    private final QdrantClient qdrantClient;
    private final EmbeddingService embeddingService;
    private final EmbeddingProperties embeddingProperties;
    private final InterviewDedupProperties dedupProperties;

    public InterviewQuestionMemoryService(InterviewQuestionMemoryMapper memoryMapper,
                                          QdrantClient qdrantClient,
                                          EmbeddingService embeddingService,
                                          EmbeddingProperties embeddingProperties,
                                          InterviewDedupProperties dedupProperties) {
        this.memoryMapper = memoryMapper;
        this.qdrantClient = qdrantClient;
        this.embeddingService = embeddingService;
        this.embeddingProperties = embeddingProperties;
        this.dedupProperties = dedupProperties;
    }

    /** 出题落库后写入记忆；向量失败不影响 MySQL 记忆，仍可用于降级检索 */
    public void index(InterviewQuestion question, String text, long userId) {
        if (!dedupProperties.isEnabled() || question == null || question.getId() == null
                || text == null || text.isBlank()) {
            return;
        }
        try {
            LocalDateTime now = LocalDateTime.now();
            InterviewQuestionMemory memory = new InterviewQuestionMemory();
            memory.setId(question.getId());
            memory.setUserId(userId);
            memory.setSessionId(question.getSessionId());
            memory.setQuestionId(question.getId());
            memory.setQuestionText(text);
            memory.setCompetency(question.getCompetency());
            memory.setKpNames(question.getKnowledgePoints() == null
                    ? List.of() : question.getKnowledgePoints());
            memory.setScore(question.getScore());
            memory.setAskedAt(now);
            memory.setEmbeddingModel(embeddingProperties.getModel());
            memory.setVectorCollection(dedupProperties.getCollection());
            memory.setStatus(1);
            memory.setCreatedAt(now);
            memory.setUpdatedAt(now);

            InterviewQuestionMemory existing = memoryMapper.selectById(question.getId());
            if (existing == null) {
                memoryMapper.insert(memory);
            } else {
                memory.setCreatedAt(existing.getCreatedAt());
                memoryMapper.updateById(memory);
            }

            float[] vector = embeddingService.embedOne(text);
            qdrantClient.ensureCollection(dedupProperties.getCollection(),
                    embeddingProperties.getDimensions());
            qdrantClient.upsert(dedupProperties.getCollection(),
                    List.of(new QdrantClient.Point(question.getId(), vector, payload(memory))));
        } catch (Exception e) {
            log.warn("题目记忆写入失败 questionId={} reason={}",
                    question.getId(), e.getMessage());
        }
    }

    /** 本题评分落库后回写分数，供后续去重判断 */
    public void updateScore(long questionId, Integer score, List<String> kpNames) {
        if (!dedupProperties.isEnabled() || score == null) {
            return;
        }
        try {
            InterviewQuestionMemory memory = memoryMapper.selectById(questionId);
            if (memory == null) {
                return;
            }
            memory.setScore(score);
            if (kpNames != null && !kpNames.isEmpty()) {
                memory.setKpNames(kpNames);
            }
            memory.setUpdatedAt(LocalDateTime.now());
            memoryMapper.updateById(memory);

            Map<String, Object> patch = new LinkedHashMap<>();
            patch.put("score", score);
            if (kpNames != null && !kpNames.isEmpty()) {
                patch.put("kp_names", kpNames);
            }
            qdrantClient.setPayload(dedupProperties.getCollection(), questionId, patch);
        } catch (Exception e) {
            log.warn("题目记忆评分回写失败 questionId={} reason={}", questionId, e.getMessage());
        }
    }

    /** 按用户检索历史题目向量 */
    public List<QdrantClient.Hit> search(float[] vector, long userId, int limit) {
        if (!dedupProperties.isEnabled() || vector == null) {
            return List.of();
        }
        try {
            qdrantClient.ensureCollection(dedupProperties.getCollection(),
                    embeddingProperties.getDimensions());
            Map<String, Object> filter = new LinkedHashMap<>();
            filter.put("source", SOURCE);
            filter.put("user_id", userId);
            return qdrantClient.search(dedupProperties.getCollection(), vector,
                    Math.max(1, Math.min(50, limit)), filter);
        } catch (Exception e) {
            log.warn("历史题目检索失败 userId={} reason={}", userId, e.getMessage());
            return List.of();
        }
    }

    /** 按 questionId 批量取记忆，用于把 Qdrant 命中补全为可展示/可溯源的数据 */
    public Map<Long, InterviewQuestionMemory> byQuestionIds(List<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, InterviewQuestionMemory> result = new LinkedHashMap<>();
        for (InterviewQuestionMemory memory : memoryMapper.selectBatchIds(questionIds)) {
            result.put(memory.getQuestionId(), memory);
        }
        return result;
    }

    /** 向量服务不可用时的降级：按时间倒序取最近问过的题 */
    public List<InterviewQuestionMemory> recent(long userId, int limit) {
        try {
            return memoryMapper.selectList(new QueryWrapper<InterviewQuestionMemory>()
                    .eq("user_id", userId)
                    .eq("status", 1)
                    .orderByDesc("asked_at")
                    .last("LIMIT " + Math.max(1, Math.min(50, limit))));
        } catch (Exception e) {
            log.warn("最近题目记忆查询失败 userId={}", userId, e);
            return List.of();
        }
    }

    /** 删除会话时同步清理记忆和向量 */
    public void deleteBySession(long userId, long sessionId) {
        try {
            List<InterviewQuestionMemory> rows = memoryMapper.selectList(
                    new QueryWrapper<InterviewQuestionMemory>()
                            .eq("user_id", userId)
                            .eq("session_id", sessionId));
            if (rows.isEmpty()) {
                return;
            }
            List<Long> questionIds = new ArrayList<>();
            for (InterviewQuestionMemory row : rows) {
                if (row.getQuestionId() != null) {
                    questionIds.add(row.getQuestionId());
                }
            }
            memoryMapper.delete(new QueryWrapper<InterviewQuestionMemory>()
                    .eq("user_id", userId)
                    .eq("session_id", sessionId));
            if (!questionIds.isEmpty()) {
                qdrantClient.deletePoints(dedupProperties.getCollection(), questionIds);
            }
        } catch (Exception e) {
            log.warn("题目记忆清理失败 sessionId={} reason={}", sessionId, e.getMessage());
        }
    }

    private Map<String, Object> payload(InterviewQuestionMemory memory) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("source", SOURCE);
        payload.put("user_id", memory.getUserId());
        payload.put("session_id", memory.getSessionId());
        payload.put("question_id", memory.getQuestionId());
        payload.put("question_text", memory.getQuestionText());
        if (memory.getCompetency() != null && !memory.getCompetency().isBlank()) {
            payload.put("competency", memory.getCompetency());
        }
        payload.put("kp_names", memory.getKpNames() == null ? List.of() : memory.getKpNames());
        if (memory.getScore() != null) {
            payload.put("score", memory.getScore());
        }
        if (memory.getAskedAt() != null) {
            payload.put("asked_at", memory.getAskedAt().format(TIME_FORMAT));
        }
        payload.put("embedding_model", memory.getEmbeddingModel());
        return payload;
    }
}
