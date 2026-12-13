package com.grindset.backend.dto;

import com.grindset.backend.dedup.QuestionCandidate;

import java.util.List;

/** LLM 候选生成 JSON 协议。 */
public record QuestionCandidateBatch(List<QuestionCandidate> candidates) {
}
