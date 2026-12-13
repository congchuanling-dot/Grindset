package com.grindset.backend.dto;

import java.util.List;

/**
 * 学习计划出参。日期统一 yyyy-MM-dd，长 ID 一律字符串。
 */
public final class StudyPlanViews {

    /** 系统推荐：弱项模式给周期，主题模式直接给课程大纲 */
    public record Preview(
            String planType,
            String topic,
            String position,
            String recommendedStartDate,
            String recommendedEndDate,
            int recommendedDays,
            int dailyMinutes,
            int weekDays,
            int questionPerDay,
            int codingPerDay,
            int readiness,
            boolean hasProfile,
            List<DimensionHint> weakDimensions,
            List<String> notes,
            List<OutlineDay> outline) {
    }

    public record DimensionHint(String code, String label, int mastery) {
    }

    /** 主题课程大纲里的一天；讲义在创建时单独生成 */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record OutlineDay(
            int dayIndex,
            String title,
            List<String> kpNames,
            String summary,
            Lesson lesson,
            boolean coding) {
    }

    /** 当日讲义：一段导语 + 若干知识点小节 + 自检问题 */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record Lesson(
            String intro,
            List<LessonSection> sections,
            List<String> checklist) {
    }

    /** 单个知识点：结论、解释、类比、示例、易错、面试答法 */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record LessonSection(
            String kpName,
            String oneLiner,
            String explain,
            String analogy,
            String example,
            String pitfall,
            String interview) {
    }

    /** AI 现场出的题 */
    public record Generated(
            String content,
            List<String> keyPoints,
            String referenceAnswer,
            String questionType) {
    }

    /** 批改结果：问答与编程共用，编程题额外带运行输出 */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record TaskFeedback(
            List<String> hitPoints,
            List<String> missedPoints,
            String suggestion,
            String referenceAnswer,
            String detailedFeedback,
            List<String> improvements,
            String runStatus,
            String stdout,
            String stderr,
            Integer exitCode,
            Integer runtimeMs) {
    }

    public record Task(
            String id,
            int seq,
            String type,
            String typeLabel,
            String questionId,
            String title,
            String domain,
            Integer difficulty,
            String kpName,
            String dimension,
            String dimensionLabel,
            boolean done,
            String finishedAt,
            String answerText,
            Generated generated,
            Integer score,
            String comment,
            List<String> missedPoints,
            TaskFeedback feedback) {
    }

    public record Day(
            String id,
            int dayIndex,
            String date,
            String weekday,
            String title,
            List<String> kpNames,
            Lesson lesson,
            String focusDimension,
            String focusLabel,
            String reason,
            int taskCount,
            int doneCount,
            int status,
            boolean today,
            boolean missed,
            List<Task> tasks) {
    }

    public record Detail(
            String id,
            String title,
            String planType,
            String topic,
            String position,
            String company,
            String targetDate,
            String startDate,
            String endDate,
            int totalDays,
            int studyDays,
            int dailyMinutes,
            int weekDays,
            int status,
            int taskTotal,
            int taskDone,
            int todayDone,
            int todayTotal,
            int streakDays,
            int daysToTarget,
            boolean hasToday,
            List<Day> days) {
    }

    private StudyPlanViews() {
    }
}
