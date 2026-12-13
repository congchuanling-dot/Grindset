package com.grindset.backend.dedup;

import java.util.List;

/** 候选评估与最终选择结果。 */
public record DedupSelection(int chosenIndex,
                             List<DedupCheckResult> checks,
                             DedupPolicy policy,
                             boolean fallback) {
}
