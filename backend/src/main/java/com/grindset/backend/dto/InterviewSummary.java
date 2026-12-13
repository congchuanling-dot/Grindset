package com.grindset.backend.dto;

import java.util.List;
import java.util.Map;

/**
 * 面试历史列表项。除基础信息外，带时长、报告状态、弱项预览和维度分，
 * 列表页不用再逐条拉详情。
 */
public record InterviewSummary(
        String id,
        String resumeFileName,
        String position,
        String company,
        String style,
        String round,
        int questionCount,
        int completedQuestions,
        int status,
        Integer overallScore,
        String createdAt,
        String finishedAt,
        Integer durationMinutes,
        boolean reportAvailable,
        List<String> topWeakPoints,
        Map<String, Integer> dimensionScores) {
}
