package com.grindset.backend.dto;

/** 历史题目回填结果。 */
public record DedupBackfillResult(int processed, int skipped) {
}
