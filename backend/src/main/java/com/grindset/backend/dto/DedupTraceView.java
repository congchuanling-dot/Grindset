package com.grindset.backend.dto;

/**
 * 出题去重溯源视图。ID 用字符串返回，避免前端精度丢失。
 */
public record DedupTraceView(String id,
                             String traceId,
                             String userId,
                             String sessionId,
                             int seq,
                             String candidateText,
                             String competency,
                             String candidateAngle,
                             Double maxSimilarity,
                             String matchedQuestionId,
                             String matchedSessionId,
                             Integer matchedScore,
                             String matchedAskedAt,
                             String decision,
                             String rejectReason,
                             String promptVersion,
                             String policyVersion,
                             String generatorModel,
                             String mode,
                             Integer latencyMs,
                             String selectedQuestionId,
                             String createdAt) {
}
