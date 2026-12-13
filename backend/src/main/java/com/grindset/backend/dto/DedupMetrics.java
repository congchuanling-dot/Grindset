package com.grindset.backend.dto;

/** 出题去重指标。 */
public record DedupMetrics(long total,
                           long accept,
                           long duplicate,
                           long allowRevisit,
                           long fallback,
                           long skipped,
                           double duplicateRate,
                           Double avgSimilarity,
                           Double avgLatencyMs) {
}
