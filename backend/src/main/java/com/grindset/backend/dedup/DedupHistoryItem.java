package com.grindset.backend.dedup;

import java.time.LocalDateTime;

/** 记忆库里的一条历史题目，用于出题前提示和出题后溯源。 */
public record DedupHistoryItem(Long questionId,
                               Long sessionId,
                               String questionText,
                               String competency,
                               Integer score,
                               LocalDateTime askedAt,
                               double similarity) {
}
