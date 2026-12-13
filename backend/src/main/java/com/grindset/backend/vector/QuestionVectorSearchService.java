package com.grindset.backend.vector;

import com.grindset.backend.common.BizException;
import com.grindset.backend.common.ErrorCode;
import com.grindset.backend.config.EmbeddingProperties;
import com.grindset.backend.dto.SimilarQuestionItem;
import com.grindset.backend.entity.QuestionBank;
import com.grindset.backend.mapper.QuestionBankMapper;
import com.grindset.backend.service.EmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 相似题检索：向量召回 top N，再用领域、知识点、难度做重排。
 *
 * <p>只推同一判题形态的题（问答推问答、编程推编程），并排除自身。
 * Qdrant 不可用或尚未建索引时返回空列表，不影响题目详情页其它功能。</p>
 */
@Service
public class QuestionVectorSearchService {

    private static final Logger log = LoggerFactory.getLogger(QuestionVectorSearchService.class);

    private static final int ONLINE = 1;
    private static final int MIN_CANDIDATES = 20;
    private static final int MAX_CANDIDATES = 100;
    private static final int MAX_LIMIT = 20;

    private final QuestionBankMapper bankMapper;
    private final QdrantClient qdrantClient;
    private final EmbeddingService embeddingService;
    private final QuestionVectorTextBuilder textBuilder;
    private final EmbeddingProperties properties;

    public QuestionVectorSearchService(QuestionBankMapper bankMapper, QdrantClient qdrantClient,
                                       EmbeddingService embeddingService,
                                       QuestionVectorTextBuilder textBuilder,
                                       EmbeddingProperties properties) {
        this.bankMapper = bankMapper;
        this.qdrantClient = qdrantClient;
        this.embeddingService = embeddingService;
        this.textBuilder = textBuilder;
        this.properties = properties;
    }

    public List<SimilarQuestionItem> similar(long questionId, int limit) {
        int size = clamp(limit, 1, MAX_LIMIT);
        QuestionBank source = bankMapper.selectById(questionId);
        if (source == null || !Objects.equals(source.getStatus(), ONLINE)) {
            throw new BizException(ErrorCode.NOT_FOUND, "题目不存在或已下架");
        }
        if (!properties.isEnabled()) {
            return List.of();
        }

        String collection = properties.getCollection();
        try {
            if (!qdrantClient.collectionExists(collection)) {
                return List.of();
            }

            float[] vector = embeddingService.embedOne(textBuilder.build(source));
            Map<String, Object> filter = new LinkedHashMap<>();
            filter.put("source", QuestionVectorTextBuilder.SOURCE);
            filter.put("judge_mode", QuestionVectorTextBuilder.modeOf(source).name());

            int candidates = clamp(size * 4, MIN_CANDIDATES, MAX_CANDIDATES);
            List<QdrantClient.Hit> hits = qdrantClient.search(collection, vector, candidates, filter);

            List<QdrantClient.Hit> usableHits = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            for (QdrantClient.Hit hit : hits) {
                if (hit.id() == questionId) {
                    continue;
                }
                usableHits.add(hit);
                ids.add(hit.id());
            }
            if (ids.isEmpty()) {
                return List.of();
            }

            Map<Long, QuestionBank> candidateById = new HashMap<>();
            for (QuestionBank question : bankMapper.selectBatchIds(ids)) {
                if (Objects.equals(question.getStatus(), ONLINE)) {
                    candidateById.put(question.getId(), question);
                }
            }

            List<ScoredQuestion> scored = new ArrayList<>();
            for (QdrantClient.Hit hit : usableHits) {
                QuestionBank candidate = candidateById.get(hit.id());
                if (candidate == null) {
                    continue;
                }
                List<String> shared = sharedKpNames(source, candidate);
                double score = finalScore(hit.score(), source, candidate);
                scored.add(new ScoredQuestion(candidate, score, shared));
            }
            scored.sort(Comparator.comparingDouble(ScoredQuestion::score).reversed());
            return scored.stream().limit(size).map(this::toView).toList();
        } catch (Exception e) {
            // 相似题是增强功能，失败时降级为空列表，不阻断题目详情
            log.warn("相似题检索失败 questionId={}", questionId, e);
            return List.of();
        }
    }

    /**
     * 向量分 0.60 + 同领域 0.15 + 知识点 Jaccard 0.15 + 同题型 0.05 + 难度接近度 0.05。
     * 规则项用来压住 embedding 召回的噪声。
     */
    private static double finalScore(double rawVectorScore, QuestionBank source, QuestionBank candidate) {
        double vectorScore = Math.max(0.0, Math.min(1.0, rawVectorScore));
        double score = 0.60 * vectorScore;

        String sourceDomain = safe(source.getDomain());
        String candidateDomain = safe(candidate.getDomain());
        if (!sourceDomain.isEmpty() && sourceDomain.equals(candidateDomain)) {
            score += 0.15;
        }
        score += 0.15 * jaccard(source.getKpNames(), candidate.getKpNames());
        if (typeOf(source).equals(typeOf(candidate))) {
            score += 0.05;
        }
        score += 0.05 * (1.0 - Math.abs(difficulty(source) - difficulty(candidate)) / 2.0);
        return Math.round(score * 10000.0) / 10000.0;
    }

    private SimilarQuestionItem toView(ScoredQuestion scored) {
        QuestionBank question = scored.question();
        return new SimilarQuestionItem(
                String.valueOf(question.getId()),
                question.getTitle(),
                question.getDomain(),
                typeOf(question),
                QuestionVectorTextBuilder.modeOf(question).name(),
                difficulty(question),
                nonNull(question.getKpNames()),
                scored.sharedKpNames(),
                scored.score(),
                reason(scored.sharedKpNames(), question.getDomain()));
    }

    private static String reason(List<String> sharedKpNames, String domain) {
        if (!sharedKpNames.isEmpty()) {
            return "共同知识点：" + String.join("、", sharedKpNames);
        }
        String safeDomain = safe(domain);
        if (!safeDomain.isEmpty()) {
            return "同属 " + safeDomain + " 领域";
        }
        return "语义相近";
    }

    private static List<String> sharedKpNames(QuestionBank source, QuestionBank candidate) {
        List<String> sourceNames = nonNull(source.getKpNames());
        Set<String> candidateNames = new HashSet<>(nonNull(candidate.getKpNames()));
        List<String> shared = new ArrayList<>();
        for (String name : sourceNames) {
            if (candidateNames.contains(name) && !shared.contains(name)) {
                shared.add(name);
            }
        }
        return shared;
    }

    private static double jaccard(List<String> left, List<String> right) {
        Set<String> a = cleanSet(left);
        Set<String> b = cleanSet(right);
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return (double) intersection.size() / union.size();
    }

    private static Set<String> cleanSet(List<String> values) {
        Set<String> set = new HashSet<>();
        for (String value : nonNull(values)) {
            if (value != null && !value.isBlank()) {
                set.add(value.strip());
            }
        }
        return set;
    }

    private static String typeOf(QuestionBank question) {
        return question.getType() == null ? "" : question.getType().name();
    }

    private static int difficulty(QuestionBank question) {
        return question.getDifficulty() == null ? 2 : question.getDifficulty();
    }

    private static List<String> nonNull(List<String> values) {
        return values == null ? List.of() : values;
    }

    private static String safe(String value) {
        return value == null ? "" : value.strip();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private record ScoredQuestion(QuestionBank question, double score, List<String> sharedKpNames) {
    }
}
