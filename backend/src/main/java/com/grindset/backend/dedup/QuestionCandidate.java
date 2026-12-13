package com.grindset.backend.dedup;

/** LLM 生成的候选题。 */
public record QuestionCandidate(String question, String competency, String angle) {
}
