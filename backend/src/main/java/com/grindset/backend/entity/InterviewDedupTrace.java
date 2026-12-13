package com.grindset.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 出题去重溯源记录。每次候选判断都写一条，用于解释和复盘调参。
 */
@TableName("interview_dedup_trace")
public class InterviewDedupTrace {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String traceId;

    private Long userId;

    private Long sessionId;

    private Integer seq;

    private String candidateText;

    private String competency;

    private String candidateAngle;

    private String embeddingModel;

    private String vectorCollection;

    private Double maxSimilarity;

    private Long matchedQuestionId;

    private Long matchedSessionId;

    private Integer matchedScore;

    private LocalDateTime matchedAskedAt;

    /** ACCEPT / DUPLICATE / ALLOW_REVISIT / SKIPPED */
    private String decision;

    private String rejectReason;

    /** 当次生效阈值快照 */
    private String thresholdJson;

    private String promptVersion;

    private String policyVersion;

    private String generatorModel;

    /** SHADOW / OFF */
    private String mode;

    private Integer latencyMs;

    private Long selectedQuestionId;

    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
    }

    public Integer getSeq() {
        return seq;
    }

    public void setSeq(Integer seq) {
        this.seq = seq;
    }

    public String getCandidateText() {
        return candidateText;
    }

    public void setCandidateText(String candidateText) {
        this.candidateText = candidateText;
    }

    public String getCompetency() {
        return competency;
    }

    public void setCompetency(String competency) {
        this.competency = competency;
    }

    public String getCandidateAngle() {
        return candidateAngle;
    }

    public void setCandidateAngle(String candidateAngle) {
        this.candidateAngle = candidateAngle;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public String getVectorCollection() {
        return vectorCollection;
    }

    public void setVectorCollection(String vectorCollection) {
        this.vectorCollection = vectorCollection;
    }

    public Double getMaxSimilarity() {
        return maxSimilarity;
    }

    public void setMaxSimilarity(Double maxSimilarity) {
        this.maxSimilarity = maxSimilarity;
    }

    public Long getMatchedQuestionId() {
        return matchedQuestionId;
    }

    public void setMatchedQuestionId(Long matchedQuestionId) {
        this.matchedQuestionId = matchedQuestionId;
    }

    public Long getMatchedSessionId() {
        return matchedSessionId;
    }

    public void setMatchedSessionId(Long matchedSessionId) {
        this.matchedSessionId = matchedSessionId;
    }

    public Integer getMatchedScore() {
        return matchedScore;
    }

    public void setMatchedScore(Integer matchedScore) {
        this.matchedScore = matchedScore;
    }

    public LocalDateTime getMatchedAskedAt() {
        return matchedAskedAt;
    }

    public void setMatchedAskedAt(LocalDateTime matchedAskedAt) {
        this.matchedAskedAt = matchedAskedAt;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }

    public String getThresholdJson() {
        return thresholdJson;
    }

    public void setThresholdJson(String thresholdJson) {
        this.thresholdJson = thresholdJson;
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public void setPromptVersion(String promptVersion) {
        this.promptVersion = promptVersion;
    }

    public String getPolicyVersion() {
        return policyVersion;
    }

    public void setPolicyVersion(String policyVersion) {
        this.policyVersion = policyVersion;
    }

    public String getGeneratorModel() {
        return generatorModel;
    }

    public void setGeneratorModel(String generatorModel) {
        this.generatorModel = generatorModel;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    public Long getSelectedQuestionId() {
        return selectedQuestionId;
    }

    public void setSelectedQuestionId(Long selectedQuestionId) {
        this.selectedQuestionId = selectedQuestionId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
