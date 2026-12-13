package com.grindset.backend.dto;

/**
 * 学习计划的入参。
 * planType=TOPIC 时按 topic + days 排课；planType=WEAK 时沿用弱项规则。
 * 主题模式的 outline 由预览接口返回，创建时原样带回可避免重复调用模型。
 */
public final class StudyPlanRequests {

    public record Preview(
            String planType,
            String topic,
            String position,
            String targetDate,
            Integer days,
            Integer dailyMinutes,
            Integer weekDays) {
    }

    public record Create(
            String planType,
            String topic,
            String position,
            String company,
            String targetDate,
            Integer days,
            Integer dailyMinutes,
            Integer weekDays,
            Boolean recommended,
            java.util.List<StudyPlanViews.OutlineDay> outline) {
    }

    /** AI 题的作答：编程题带语言，问答题为空 */
    public record Answer(String answer, String language) {
    }

    private StudyPlanRequests() {
    }
}
