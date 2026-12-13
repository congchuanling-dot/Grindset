package com.grindset.backend.vector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grindset.backend.config.QdrantProperties;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Qdrant REST 薄封装（6333 端口）。只负责建集合、写入、检索、计数、删除，
 * 不含任何业务逻辑。过滤条件统一用 payload 精确匹配（AND 关系），
 * 足够支撑题库相似题、弱项训练等场景。
 */
@Component
public class QdrantClient {

    private static final Logger log = LoggerFactory.getLogger(QdrantClient.class);

    private final ObjectMapper objectMapper;
    private final QdrantProperties properties;
    private final HttpClient httpClient;
    private final String baseUrl;

    public QdrantClient(ObjectMapper objectMapper, QdrantProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.baseUrl = trimTrailingSlash(properties.getUrl());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                .build();
    }

    /** 一条待写入的点；payload 是过滤用的元数据 */
    public record Point(long id, float[] vector, Map<String, Object> payload) {
    }

    /** 一条检索结果 */
    public record Hit(long id, double score, JsonNode payload) {
    }

    /** scroll 返回的轻量 point（不取向量） */
    public record StoredPoint(long id, JsonNode payload) {
    }

    /** scroll 一页：nextOffset 为 null 表示已经到末尾 */
    public record ScrollPage(List<StoredPoint> points, JsonNode nextOffset) {
    }

    /** 健康检查，不校验 api-key */
    public boolean ping() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/healthz"))
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                    .GET()
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString()).statusCode() == 200;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** 集合不存在则创建；已存在则校验维度，避免把向量写进维度不一致的集合 */
    public void ensureCollection(String collection, int dimension) {
        JsonNode existing = getCollection(collection);
        if (existing != null) {
            int actual = existing.path("result").path("config").path("params")
                    .path("vectors").path("size").asInt(0);
            if (actual != 0 && actual != dimension) {
                throw new IllegalStateException(
                        "Qdrant 集合 " + collection + " 维度为 " + actual + "，期望 " + dimension);
            }
            return;
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.putObject("vectors").put("size", dimension).put("distance", "Cosine");
        body.put("on_disk_payload", true);
        call("PUT", "/collections/" + collection, body);
        log.info("已创建 Qdrant 集合 {}，维度 {}", collection, dimension);
    }

    public boolean collectionExists(String collection) {
        return getCollection(collection) != null;
    }

    /** 批量写入；同一 id 为覆盖更新，天然幂等 */
    public void upsert(String collection, List<Point> points) {
        ArrayNode array = objectMapper.createArrayNode();
        for (Point point : points) {
            ObjectNode node = array.addObject();
            node.put("id", point.id());
            ArrayNode vector = node.putArray("vector");
            for (float value : point.vector()) {
                vector.add(value);
            }
            if (point.payload() != null && !point.payload().isEmpty()) {
                node.set("payload", objectMapper.valueToTree(point.payload()));
            }
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.set("points", array);
        call("PUT", "/collections/" + collection + "/points?wait=true", body);
    }

    /**
     * 向量检索。payloadMatch 非空时按字段精确匹配过滤（多个条件为 AND），
     * 例如 {"source": "question_bank", "user_id": 1001}。
     */
    public List<Hit> search(String collection, float[] vector, int limit, Map<String, Object> payloadMatch) {
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode vectorNode = body.putArray("vector");
        for (float value : vector) {
            vectorNode.add(value);
        }
        body.put("limit", limit);
        body.put("with_payload", true);
        if (payloadMatch != null && !payloadMatch.isEmpty()) {
            ArrayNode must = body.putObject("filter").putArray("must");
            for (Map.Entry<String, Object> entry : payloadMatch.entrySet()) {
                ObjectNode condition = must.addObject();
                condition.put("key", entry.getKey());
                condition.putObject("match").set("value", objectMapper.valueToTree(entry.getValue()));
            }
        }
        JsonNode response = call("POST", "/collections/" + collection + "/points/search", body);
        List<Hit> hits = new ArrayList<>();
        for (JsonNode item : response.path("result")) {
            hits.add(new Hit(item.path("id").asLong(), item.path("score").asDouble(), item.path("payload")));
        }
        return hits;
    }

    public long count(String collection) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("exact", true);
        JsonNode response = call("POST", "/collections/" + collection + "/points/count", body);
        return response.path("result").path("count").asLong();
    }

    /**
     * 分页扫描 point 的 ID 与 payload（不取向量），用于增量同步时比对 content_hash。
     * offset 传上一页返回的 nextOffset，首页传 null。
     */
    public ScrollPage scroll(String collection, int limit, JsonNode offset) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("limit", limit);
        body.put("with_payload", true);
        body.put("with_vector", false);
        if (offset != null && !offset.isNull()) {
            body.set("offset", offset);
        }
        JsonNode response = call("POST", "/collections/" + collection + "/points/scroll", body);
        JsonNode result = response.path("result");
        List<StoredPoint> points = new ArrayList<>();
        for (JsonNode item : result.path("points")) {
            points.add(new StoredPoint(item.path("id").asLong(), item.path("payload")));
        }
        JsonNode next = result.path("next_page_offset");
        return new ScrollPage(points, next == null || next.isMissingNode() || next.isNull() ? null : next);
    }

    /** 按 point ID 批量删除（题目下架/删除时清理） */
    public void deletePoints(String collection, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (Long id : ids) {
            array.add(id);
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.set("points", array);
        call("POST", "/collections/" + collection + "/points/delete?wait=true", body);
    }

    /** 只更新 payload（评分回写），不重新计算向量 */
    public void setPayload(String collection, long id, Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            return;
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.set("payload", objectMapper.valueToTree(payload));
        body.putArray("points").add(id);
        call("POST", "/collections/" + collection + "/points/payload?wait=true", body);
    }

    public void deleteCollection(String collection) {
        call("DELETE", "/collections/" + collection, null);
    }

    /** 集合存在返回 GET /collections/{name} 的响应体，不存在返回 null */
    private JsonNode getCollection(String collection) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + "/collections/" + collection))
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()));
            if (hasApiKey()) {
                builder.header("api-key", properties.getApiKey());
            }
            HttpResponse<String> response = httpClient.send(builder.GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                return null;
            }
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException(
                        "Qdrant 查询集合失败 [" + response.statusCode() + "]: " + response.body());
            }
            return objectMapper.readTree(response.body());
        } catch (IOException e) {
            throw new IllegalStateException("Qdrant 连接失败: " + baseUrl, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Qdrant 请求被中断", e);
        }
    }

    private JsonNode call(String method, String path, JsonNode body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                    .header("Content-Type", "application/json");
            if (hasApiKey()) {
                builder.header("api-key", properties.getApiKey());
            }
            if (body == null) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.method(method, HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(body), StandardCharsets.UTF_8));
            }
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("Qdrant " + method + " " + path + " 失败 ["
                        + response.statusCode() + "]: " + response.body());
            }
            String text = response.body();
            return text == null || text.isBlank()
                    ? objectMapper.createObjectNode()
                    : objectMapper.readTree(text);
        } catch (IOException e) {
            throw new IllegalStateException("Qdrant 请求失败 " + method + " " + path, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Qdrant 请求被中断 " + method + " " + path, e);
        }
    }

    private boolean hasApiKey() {
        return properties.getApiKey() != null && !properties.getApiKey().isBlank();
    }

    private static String trimTrailingSlash(String url) {
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
