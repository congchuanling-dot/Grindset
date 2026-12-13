package com.grindset.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Qdrant 向量库连接配置。业务代码统一通过 QdrantClient 使用，不直接读这些字段。
 */
@Component
@ConfigurationProperties(prefix = "app.qdrant")
public class QdrantProperties {

    /** REST 地址；本地单容器部署即 http://localhost:6333 */
    private String url = "http://localhost:6333";

    /** 与容器环境变量 QDRANT__SERVICE__API_KEY 保持一致；为空表示服务端未开鉴权 */
    private String apiKey = "";

    /** 单次请求超时（秒） */
    private int timeoutSeconds = 10;

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }
}
