package com.grindset.backend.dto;

/**
 * 题库向量索引状态。管理端重建/同步是异步任务，用它轮询进度。
 */
public record VectorIndexStatus(boolean running, String action, String collection, String model,
                                int dimensions, long points, int total, int indexed, int failed,
                                String lastError, String lastFinishedAt) {
}
