package com.grindset.backend.vector;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.grindset.backend.common.BizException;
import com.grindset.backend.common.ErrorCode;
import com.grindset.backend.config.EmbeddingProperties;
import com.grindset.backend.dto.VectorIndexStatus;
import com.grindset.backend.entity.QuestionBank;
import com.grindset.backend.mapper.QuestionBankMapper;
import com.grindset.backend.service.EmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 题库向量索引：全量重建与增量同步。
 *
 * <p>重建：删集合 → 建集合 → 重新灌全部上架题目。
 * 同步：roll Qdrant 拿到已索引的 content_hash，只重灌新增/变更的题，并删除已下架的点。
 * 两者都在虚拟线程里跑，管理端通过 status 轮询进度。</p>
 */
@Service
public class QuestionVectorIndexService {

    private static final Logger log = LoggerFactory.getLogger(QuestionVectorIndexService.class);

    private static final int ONLINE = 1;
    private static final int SCROLL_PAGE_SIZE = 512;
    private static final int DELETE_BATCH_SIZE = 256;
    private static final int MAX_SCROLL_PAGES = 1000;
    /** 每批处理的题目数；EmbeddingService 内部再按厂商批量拆成 20 条一次请求 */
    private static final int INDEX_BATCH_SIZE = 200;

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final QuestionBankMapper bankMapper;
    private final QdrantClient qdrantClient;
    private final EmbeddingService embeddingService;
    private final QuestionVectorTextBuilder textBuilder;
    private final EmbeddingProperties properties;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<String> action = new AtomicReference<>();
    private final AtomicInteger total = new AtomicInteger();
    private final AtomicInteger indexed = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();
    private final AtomicReference<String> lastError = new AtomicReference<>();
    private final AtomicReference<String> lastFinishedAt = new AtomicReference<>();

    public QuestionVectorIndexService(QuestionBankMapper bankMapper, QdrantClient qdrantClient,
                                      EmbeddingService embeddingService,
                                      QuestionVectorTextBuilder textBuilder,
                                      EmbeddingProperties properties) {
        this.bankMapper = bankMapper;
        this.qdrantClient = qdrantClient;
        this.embeddingService = embeddingService;
        this.textBuilder = textBuilder;
        this.properties = properties;
    }

    /** 全量重建；已有任务在跑时返回 409 */
    public VectorIndexStatus rebuildAsync() {
        ensureEnabled();
        if (!running.compareAndSet(false, true)) {
            throw new BizException(ErrorCode.CONFLICT, "向量索引任务正在执行,请稍后再试");
        }
        reset("REBUILD");
        Thread.ofVirtual().name("question-vector-rebuild").start(() -> runTask("REBUILD", this::doRebuild));
        return status();
    }

    /** 增量同步；已有任务在跑时直接返回当前状态，不打断调用方（导入后自动触发） */
    public VectorIndexStatus syncAsync() {
        ensureEnabled();
        if (!running.compareAndSet(false, true)) {
            return status();
        }
        reset("SYNC");
        Thread.ofVirtual().name("question-vector-sync").start(() -> runTask("SYNC", this::doSync));
        return status();
    }

    public VectorIndexStatus status() {
        long points = 0;
        try {
            if (qdrantClient.collectionExists(properties.getCollection())) {
                points = qdrantClient.count(properties.getCollection());
            }
        } catch (Exception e) {
            log.debug("查询 Qdrant 状态失败", e);
        }
        return new VectorIndexStatus(running.get(), action.get(), properties.getCollection(),
                properties.getModel(), properties.getDimensions(), points, total.get(),
                indexed.get(), failed.get(), lastError.get(), lastFinishedAt.get());
    }

    private void doRebuild() {
        String collection = properties.getCollection();
        // 先确认渠道和 key 可用，避免删了旧集合却灌不进去
        embeddingService.ensureConfigured();
        if (qdrantClient.collectionExists(collection)) {
            qdrantClient.deleteCollection(collection);
        }
        qdrantClient.ensureCollection(collection, properties.getDimensions());

        List<QuestionBank> questions = onlineQuestions();
        total.set(questions.size());
        log.info("题库向量重建开始,共 {} 条,集合 {}", questions.size(), collection);
        indexQuestions(questions);
    }

    private void doSync() {
        String collection = properties.getCollection();
        embeddingService.ensureConfigured();
        qdrantClient.ensureCollection(collection, properties.getDimensions());

        List<QuestionBank> questions = onlineQuestions();
        Map<Long, QuestionBank> onlineById = new HashMap<>();
        for (QuestionBank question : questions) {
            onlineById.put(question.getId(), question);
        }

        Map<Long, String> indexedHashes = loadIndexedHashes(collection);
        List<Long> staleIds = new ArrayList<>();
        for (Long id : indexedHashes.keySet()) {
            if (!onlineById.containsKey(id)) {
                staleIds.add(id);
            }
        }
        deleteInBatches(collection, staleIds);

        List<QuestionBank> toIndex = new ArrayList<>();
        for (QuestionBank question : questions) {
            if (!Objects.equals(indexedHashes.get(question.getId()), question.getContentHash())) {
                toIndex.add(question);
            }
        }
        total.set(toIndex.size());
        log.info("题库向量同步:在线 {} 条,已索引 {} 条,待更新 {} 条,待删除 {} 条",
                questions.size(), indexedHashes.size(), toIndex.size(), staleIds.size());
        indexQuestions(toIndex);
    }

    /** 逐批 embedding + upsert；单批失败只跳过这一批，不中断整个任务 */
    private void indexQuestions(List<QuestionBank> questions) {
        if (questions.isEmpty()) {
            return;
        }
        String collection = properties.getCollection();
        for (int start = 0; start < questions.size(); start += INDEX_BATCH_SIZE) {
            int end = Math.min(questions.size(), start + INDEX_BATCH_SIZE);
            List<QuestionBank> chunk = questions.subList(start, end);
            try {
                List<String> texts = new ArrayList<>(chunk.size());
                for (QuestionBank question : chunk) {
                    texts.add(textBuilder.build(question));
                }
                // embed 内部按厂商批量（20 条）拆请求，这里只负责一次拿回 200 条向量
                List<float[]> vectors = embeddingService.embed(texts);
                List<QdrantClient.Point> points = new ArrayList<>(chunk.size());
                for (int i = 0; i < chunk.size(); i++) {
                    QuestionBank question = chunk.get(i);
                    points.add(new QdrantClient.Point(question.getId(), vectors.get(i),
                            textBuilder.payload(question)));
                }
                qdrantClient.upsert(collection, points);
                indexed.addAndGet(chunk.size());
            } catch (Exception e) {
                failed.addAndGet(chunk.size());
                lastError.set("题目 " + chunk.get(0).getId() + " 起的 " + chunk.size()
                        + " 条失败: " + e.getMessage());
                log.warn("题库向量写入失败,跳过这一批 {}~{}",
                        chunk.get(0).getId(), chunk.get(chunk.size() - 1).getId(), e);
            }
            if (end % (INDEX_BATCH_SIZE * 5) == 0 || end == questions.size()) {
                log.info("题库向量进度 {}/{}", end, questions.size());
            }
        }
    }

    private Map<Long, String> loadIndexedHashes(String collection) {
        Map<Long, String> indexed = new HashMap<>();
        JsonNode offset = null;
        int pages = 0;
        while (pages++ < MAX_SCROLL_PAGES) {
            QdrantClient.ScrollPage page = qdrantClient.scroll(collection, SCROLL_PAGE_SIZE, offset);
            for (QdrantClient.StoredPoint point : page.points()) {
                JsonNode payload = point.payload();
                if (payload == null
                        || !QuestionVectorTextBuilder.SOURCE.equals(payload.path("source").asText(""))) {
                    continue;
                }
                indexed.put(point.id(), payload.path("content_hash").asText(""));
            }
            offset = page.nextOffset();
            if (offset == null) {
                break;
            }
        }
        return indexed;
    }

    private void deleteInBatches(String collection, List<Long> ids) {
        for (int start = 0; start < ids.size(); start += DELETE_BATCH_SIZE) {
            int end = Math.min(ids.size(), start + DELETE_BATCH_SIZE);
            qdrantClient.deletePoints(collection, ids.subList(start, end));
        }
    }

    private List<QuestionBank> onlineQuestions() {
        return bankMapper.selectList(new QueryWrapper<QuestionBank>()
                .eq("status", ONLINE)
                .orderByAsc("id"));
    }

    private void ensureEnabled() {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "向量模型未启用");
        }
    }

    private void reset(String actionName) {
        action.set(actionName);
        total.set(0);
        indexed.set(0);
        failed.set(0);
        lastError.set(null);
        lastFinishedAt.set(null);
    }

    private void runTask(String actionName, Runnable task) {
        try {
            task.run();
        } catch (Exception e) {
            lastError.set(e.getMessage());
            log.error("题库向量任务失败 action={}", actionName, e);
        } finally {
            running.set(false);
            lastFinishedAt.set(LocalDateTime.now().format(TIME_FORMAT));
        }
    }
}
