package com.grindset.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * study_plan_task 表：某天要刷的一道题。
 * 完成状态不靠用户手动打卡，由 question_attempts 当天的作答记录自动回写。
 */
@TableName("study_plan_task")
public class StudyPlanTask {

    @TableId(type = IdType.INPUT)
    private Long id;

    private Long planId;

    private Long dayId;

    private Long userId;

    private LocalDate planDate;

    private Integer seq;

    /** QUESTION 问答刷题 / CODING 编程题 */
    private String taskType;

    private Long questionId;

    /** AI 题快照，JSON：题干/要点/参考答案/题型 */
    private String generatedJson;

    private String title;

    private String domain;

    private Integer difficulty;

    private String kpName;

    private String dimension;

    /** AI 题作答 */
    private String answerText;

    private Integer score;

    private String comment;

    /** 遗漏要点，JSON 数组字符串 */
    private String missedPoints;

    /** 批改结果快照：命中要点/建议/参考答案/运行输出 */
    private String feedbackJson;

    /** 0 待完成 / 1 已完成 */
    private Integer status;

    private LocalDateTime finishedAt;

    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPlanId() {
        return planId;
    }

    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    public Long getDayId() {
        return dayId;
    }

    public void setDayId(Long dayId) {
        this.dayId = dayId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public LocalDate getPlanDate() {
        return planDate;
    }

    public void setPlanDate(LocalDate planDate) {
        this.planDate = planDate;
    }

    public Integer getSeq() {
        return seq;
    }

    public void setSeq(Integer seq) {
        this.seq = seq;
    }

    public String getTaskType() {
        return taskType;
    }

    public void setTaskType(String taskType) {
        this.taskType = taskType;
    }

    public Long getQuestionId() {
        return questionId;
    }

    public void setQuestionId(Long questionId) {
        this.questionId = questionId;
    }

    public String getGeneratedJson() {
        return generatedJson;
    }

    public void setGeneratedJson(String generatedJson) {
        this.generatedJson = generatedJson;
    }

    public String getAnswerText() {
        return answerText;
    }

    public void setAnswerText(String answerText) {
        this.answerText = answerText;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public String getMissedPoints() {
        return missedPoints;
    }

    public void setMissedPoints(String missedPoints) {
        this.missedPoints = missedPoints;
    }

    public String getFeedbackJson() {
        return feedbackJson;
    }

    public void setFeedbackJson(String feedbackJson) {
        this.feedbackJson = feedbackJson;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDomain() {
        return domain;
    }

    public void setDomain(String domain) {
        this.domain = domain;
    }

    public Integer getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(Integer difficulty) {
        this.difficulty = difficulty;
    }

    public String getKpName() {
        return kpName;
    }

    public void setKpName(String kpName) {
        this.kpName = kpName;
    }

    public String getDimension() {
        return dimension;
    }

    public void setDimension(String dimension) {
        this.dimension = dimension;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(LocalDateTime finishedAt) {
        this.finishedAt = finishedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
