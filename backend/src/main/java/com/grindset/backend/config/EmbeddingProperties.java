package com.grindset.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 题库向量化配置。渠道地址与 API Key 复用 llm_channels / llm_keys，
 * 这里只声明用哪个厂商、哪个 embedding 模型以及目标集合。
 */
@Component
@ConfigurationProperties(prefix = "app.embedding")
public class EmbeddingProperties {

    /** 关闭后相似题接口返回空列表，管理端重建/同步会直接报错 */
    private boolean enabled = true;

    /** 复用 llm_channels.provider_id，例如 qwen */
    private String provider = "qwen";

    /** 调用厂商时传的模型 ID，例如 qwen3.7-text-embedding */
    private String model = "qwen3.7-text-embedding";

    /** 向量维度；qwen3.7-text-embedding 默认 1024 */
    private int dimensions = 1024;

    /** Qdrant 集合名；换 embedding 模型时必须换集合名并全量重建 */
    private String collection = "question_bank_qwen37_1024";

    /** 单次请求最多送多少条文本（qwen3.7 上限 20，text-embedding-v4 上限 10） */
    private int batchSize = 20;

    /** 单次 embedding 请求超时（秒） */
    private int timeoutSeconds = 60;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public int getDimensions() {
        return dimensions;
    }

    public void setDimensions(int dimensions) {
        this.dimensions = dimensions;
    }

    public String getCollection() {
        return collection;
    }

    public void setCollection(String collection) {
        this.collection = collection;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }
}
