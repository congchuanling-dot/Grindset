package com.grindset.backend.vector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grindset.backend.config.QdrantProperties;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 QdrantClient 的写入与检索。需要本地 Qdrant 已启动：
 *   docker compose -f docker-compose.qdrant.yml up -d
 *
 * 不加载 Spring 上下文，避免依赖 MySQL / Redis。
 */
class QdrantClientTest {

    private static final int DIMENSION = 4;

    @Test
    void writeAndSearch() {
        QdrantClient client = newClient();
        assertTrue(client.ping(), "Qdrant 未启动，请先执行 docker compose -f docker-compose.qdrant.yml up -d");

        String collection = "grindset_smoke_" + System.currentTimeMillis();
        try {
            client.ensureCollection(collection, DIMENSION);
            client.upsert(collection, List.of(
                    new QdrantClient.Point(1L, new float[]{1f, 0f, 0f, 0f},
                            Map.of("source", "smoke", "title", "Java 基础")),
                    new QdrantClient.Point(2L, new float[]{0f, 1f, 0f, 0f},
                            Map.of("source", "smoke", "title", "MySQL 索引")),
                    new QdrantClient.Point(3L, new float[]{0.9f, 0.1f, 0f, 0f},
                            Map.of("source", "other", "title", "不该被过滤命中"))));

            assertEquals(3L, client.count(collection), "写入后应有 3 条");

            List<QdrantClient.Hit> hits = client.search(
                    collection, new float[]{1f, 0f, 0f, 0f}, 5, Map.of("source", "smoke"));
            assertEquals(2, hits.size(), "按 payload 过滤后应只剩 smoke 的两条");
            assertEquals(1L, hits.get(0).id(), "完全相同向量应排第一");
            assertTrue(hits.get(0).score() > hits.get(1).score(), "相似度应按降序返回");
            assertEquals("Java 基础", hits.get(0).payload().path("title").asText());
        } finally {
            client.deleteCollection(collection);
        }
    }

    @Test
    void scrollAndDeletePoints() {
        QdrantClient client = newClient();
        assertTrue(client.ping(), "Qdrant 未启动，请先执行 docker compose -f docker-compose.qdrant.yml up -d");

        String collection = "grindset_scroll_" + System.currentTimeMillis();
        try {
            client.ensureCollection(collection, 2);
            client.upsert(collection, List.of(
                    new QdrantClient.Point(11L, new float[]{1f, 0f},
                            Map.of("source", "question_bank", "content_hash", "a")),
                    new QdrantClient.Point(12L, new float[]{0f, 1f},
                            Map.of("source", "question_bank", "content_hash", "b")),
                    new QdrantClient.Point(13L, new float[]{1f, 1f},
                            Map.of("source", "other", "content_hash", "c"))));

            Map<Long, String> seen = new HashMap<>();
            JsonNode offset = null;
            do {
                QdrantClient.ScrollPage page = client.scroll(collection, 1, offset);
                for (QdrantClient.StoredPoint point : page.points()) {
                    seen.put(point.id(), point.payload().path("content_hash").asText());
                }
                offset = page.nextOffset();
            } while (offset != null);

            assertEquals(3, seen.size(), "分页 scroll 应覆盖全部 point");
            assertEquals("a", seen.get(11L));

            client.setPayload(collection, 11L, Map.of("score", 5));
            boolean patched = false;
            for (QdrantClient.StoredPoint point : client.scroll(collection, 10, null).points()) {
                if (point.id() == 11L && point.payload().path("score").asInt() == 5) {
                    patched = true;
                }
            }
            assertTrue(patched, "setPayload 应更新指定 point 的 payload");

            client.deletePoints(collection, List.of(12L));
            assertEquals(2L, client.count(collection), "删除后应剩 2 条");
        } finally {
            client.deleteCollection(collection);
        }
    }

    private QdrantClient newClient() {
        QdrantProperties properties = new QdrantProperties();
        properties.setUrl(env("QDRANT_URL", "http://localhost:6333"));
        properties.setApiKey(env("QDRANT_API_KEY", "grindset-local-key"));
        return new QdrantClient(new ObjectMapper(), properties);
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
