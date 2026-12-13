package com.grindset.backend.dedup;

/**
 * 一次候选判断的结果。SHADOW 只记录，ENFORCE 会根据 decision 决定是否采用。
 */
public record DedupCheckResult(String decision,
                               String reason,
                               Double maxSimilarity,
                               DedupHistoryItem matched,
                               boolean skipped,
                               Long traceRowId) {

    public static DedupCheckResult skipped(String reason) {
        return new DedupCheckResult("SKIPPED", reason, null, null, true, null);
    }

    public boolean acceptable() {
        return "ACCEPT".equals(decision) || "ALLOW_REVISIT".equals(decision);
    }
}
