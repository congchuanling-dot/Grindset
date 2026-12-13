package com.grindset.backend.dedup;

import java.util.List;

/** 出题前注入提示词的历史题分组。 */
public record DedupHistory(List<DedupHistoryItem> avoid,
                           List<DedupHistoryItem> revisit) {

    public static final DedupHistory EMPTY = new DedupHistory(List.of(), List.of());

    public boolean isEmpty() {
        return avoid.isEmpty() && revisit.isEmpty();
    }
}
