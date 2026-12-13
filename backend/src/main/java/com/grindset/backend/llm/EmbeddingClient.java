package com.grindset.backend.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grindset.backend.config.EmbeddingProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * OpenAI 兼容协议的 Embedding 客户端。
 * DashScope 兼容模式、智谱、硅基流动等都支持 POST {baseUrl}/embeddings，
 * 所以和对话客户端一样只维护一份实现。
 *
 * <p>请求体：{"model":"...","input":["..."],"dimensions":1024}
 * 返回体：{"data":[{"index":0,"embedding":[...]}],"usage":{"total_tokens":123}}</p>
 */
@Component
public class EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingClient.class);

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);

    private final ObjectMapper objectMapper;
    private final EmbeddingProperties properties;
    private final HttpClient httpClient;

    public EmbeddingClient(ObjectMapper objectMapper, EmbeddingProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    /**
     * 一批文本一次请求。调用方负责保证 inputs.size() 不超过厂商批量上限。
     * 返回顺序与入参一致，失败抛 {@link LlmException}。
     */
    public EmbeddingResult embed(LlmTarget target, String model, int dimensions, List<String> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return new EmbeddingResult(List.of(), 0);
        }

        String url = trimTrailingSlash(target.baseUrl()) + "/embeddings";
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        if (dimensions > 0) {
            body.put("dimensions", dimensions);
        }
        ArrayNode inputNode = body.putArray("input");
        for (String input : inputs) {
            inputNode.add(input == null ? "" : input);
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(Math.max(5, properties.getTimeoutSeconds())))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + target.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("请求向量模型失败 provider={} url={}", target.providerId(), url, e);
            throw new LlmException(502, "无法连接向量模型服务,请稍后再试");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException(502, "请求向量模型被中断");
        }

        if (response.statusCode() / 100 != 2) {
            String message = errorMessage(response.body());
            log.warn("向量模型返回错误 provider={} status={} body={}", target.providerId(),
                    response.statusCode(), truncate(response.body(), 500));
            throw new LlmException(502, "向量模型调用失败: " + message, response.statusCode());
        }

        try {
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            if (!data.isArray() || data.isEmpty()) {
                throw new LlmException(502, "向量模型返回为空");
            }

            float[][] vectors = new float[inputs.size()][];
            int fallbackIndex = 0;
            for (JsonNode item : data) {
                int index = item.path("index").asInt(fallbackIndex);
                fallbackIndex++;
                if (index < 0 || index >= vectors.length) {
                    continue;
                }
                JsonNode embedding = item.path("embedding");
                if (!embedding.isArray() || embedding.isEmpty()) {
                    continue;
                }
                float[] vector = new float[embedding.size()];
                for (int i = 0; i < embedding.size(); i++) {
                    vector[i] = (float) embedding.get(i).asDouble();
                }
                vectors[index] = vector;
            }
            for (int i = 0; i < vectors.length; i++) {
                if (vectors[i] == null) {
                    throw new LlmException(502, "向量模型返回条数不足");
                }
            }

            int totalTokens = root.path("usage").path("total_tokens").asInt(0);
            // 显式指定元素类型，避免把 float[][] 当成单个元素
            return new EmbeddingResult(List.<float[]>of(vectors), totalTokens);
        } catch (IOException e) {
            throw new LlmException(502, "解析向量模型响应失败");
        }
    }

    public record EmbeddingResult(List<float[]> vectors, int totalTokens) {
    }

    private String errorMessage(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            String message = root.path("error").path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
            message = root.path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        } catch (IOException ignored) {
            // 上游返回的不是 JSON，直接退回原始文本
        }
        return body == null || body.isBlank() ? "上游返回空响应" : truncate(body, 300);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    private static String trimTrailingSlash(String url) {
        String value = url == null ? "" : url.strip();
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
