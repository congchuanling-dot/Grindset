package com.grindset.backend.service;

import com.grindset.backend.common.BizException;
import com.grindset.backend.common.ErrorCode;
import com.grindset.backend.config.EmbeddingProperties;
import com.grindset.backend.llm.EmbeddingClient;
import com.grindset.backend.llm.LlmException;
import com.grindset.backend.llm.LlmTarget;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 向量化服务：把文本切成厂商允许的批量，交给 EmbeddingClient，
 * 失败时按渠道 key 轮换（和对话的 LlmRouter 同一套 key 池）。
 *
 * <p>灌库属于系统运维操作，不经过用户钱包，也不记 AI 用量。</p>
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    /** 单把 key 遇到限流/网络错误时的最大尝试次数 */
    private static final int MAX_ATTEMPTS = 3;
    /** 多批灌库时批与批之间的间隔，降低触发厂商限流的概率 */
    private static final long BATCH_INTERVAL_MS = 120L;

    private final EmbeddingProperties properties;
    private final ModelCatalogService catalogService;
    private final EmbeddingClient client;
    private final LlmKeyService keyService;

    public EmbeddingService(EmbeddingProperties properties, ModelCatalogService catalogService,
                            EmbeddingClient client, LlmKeyService keyService) {
        this.properties = properties;
        this.catalogService = catalogService;
        this.client = client;
        this.keyService = keyService;
    }

    public boolean enabled() {
        return properties.isEnabled();
    }

    /**
     * 索引任务开始前先校验一次渠道和 key，避免没有可用 key 时还把整个题库跑一遍。
     * 也用于重建前拦截，防止删了旧集合却灌不进去。
     */
    public void ensureConfigured() {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "向量模型未启用");
        }
        catalogService.requireProviderTargets(properties.getProvider());
    }

    /** 批量向量化，返回顺序与入参一致 */
    public List<float[]> embed(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "向量模型未启用");
        }

        List<LlmTarget> targets = catalogService.requireProviderTargets(properties.getProvider());
        int batchSize = Math.max(1, properties.getBatchSize());
        List<float[]> result = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += batchSize) {
            int end = Math.min(texts.size(), start + batchSize);
            result.addAll(embedBatch(targets, texts.subList(start, end)));
            // 灌库时会连续发很多批，稍微间隔一下，单条查询不受影响
            if (end < texts.size()) {
                sleep(BATCH_INTERVAL_MS);
            }
        }
        return result;
    }

    public float[] embedOne(String text) {
        List<float[]> vectors = embed(List.of(text == null ? "" : text));
        if (vectors.isEmpty()) {
            throw new LlmException(502, "向量模型返回为空");
        }
        return vectors.get(0);
    }

    /** 一批失败时先重试（限流/网络），仍失败再换下一把 key */
    private List<float[]> embedBatch(List<LlmTarget> targets, List<String> batch) {
        LlmException last = null;
        for (LlmTarget target : targets) {
            LlmException targetError = null;
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                try {
                    EmbeddingClient.EmbeddingResult result = client.embed(
                            target, properties.getModel(), properties.getDimensions(), batch);
                    validateDimensions(result.vectors(), batch.size());
                    keyService.markUsed(target.keyId());
                    return result.vectors();
                } catch (LlmException e) {
                    targetError = e;
                    log.warn("向量调用失败 provider={} keyId={} attempt={} reason={}",
                            target.providerId(), target.keyId(), attempt, e.getMessage());
                    if (attempt < MAX_ATTEMPTS && retryable(e.getUpstreamStatus())) {
                        sleep(500L * attempt);
                        continue;
                    }
                    break;
                }
            }
            last = targetError;
            keyService.markFailed(target.keyId(),
                    targetError == null ? null : targetError.getUpstreamStatus());
        }
        throw last == null ? new LlmException(502, "没有可用的向量模型服务") : last;
    }

    /** 429 和 5xx 值得重试；400/401/403 直接换 key */
    private static boolean retryable(Integer upstreamStatus) {
        return upstreamStatus == null || upstreamStatus == 429 || upstreamStatus >= 500;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException(502, "向量调用被中断");
        }
    }

    private void validateDimensions(List<float[]> vectors, int expectedCount) {
        if (vectors.size() != expectedCount) {
            // 条数不匹配可能是上游偶发问题，交给上层换 key 重试
            throw new LlmException(502, "向量模型返回条数不匹配");
        }
        int expected = properties.getDimensions();
        for (float[] vector : vectors) {
            if (vector == null || vector.length != expected) {
                // 维度不一致是配置问题，换 key 也没用，直接终止这次调用
                throw new BizException(ErrorCode.BAD_GATEWAY,
                        "向量维度不一致，期望 " + expected + "，实际 "
                                + (vector == null ? 0 : vector.length)
                                + "，请检查 app.embedding.dimensions 或更换集合");
            }
        }
    }
}
