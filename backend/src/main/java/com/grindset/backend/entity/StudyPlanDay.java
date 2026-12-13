package com.grindset.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * study_plan_day 表：学习计划里的一天（休息日不落行）。
 */
@TableName("study_plan_day")
public class StudyPlanDay {

    @TableId(type = IdType.INPUT)
    private Long id;

    private Long planId;

    private Long userId;

    private LocalDate planDate;

    private Integer dayIndex;

    private String title;

    /** 当日知识点，JSON 数组字符串 */
    private String kpNames;

    private String focusDimension;

    private String reason;

    /** 当日讲义快照，JSON：讲解/要点/易错/面试问法 */
    private String lessonJson;

    private Integer taskCount;

    private Integer doneCount;

    /** 0 待开始 / 1 已完成 / 2 已错过 */
    private Integer status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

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

    public Integer getDayIndex() {
        return dayIndex;
    }

    public void setDayIndex(Integer dayIndex) {
        this.dayIndex = dayIndex;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getKpNames() {
        return kpNames;
    }

    public void setKpNames(String kpNames) {
        this.kpNames = kpNames;
    }

    public String getLessonJson() {
        return lessonJson;
    }

    public void setLessonJson(String lessonJson) {
        this.lessonJson = lessonJson;
    }

    public String getFocusDimension() {
        return focusDimension;
    }

    public void setFocusDimension(String focusDimension) {
        this.focusDimension = focusDimension;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Integer getTaskCount() {
        return taskCount;
    }

    public void setTaskCount(Integer taskCount) {
        this.taskCount = taskCount;
    }

    public Integer getDoneCount() {
        return doneCount;
    }

    public void setDoneCount(Integer doneCount) {
        this.doneCount = doneCount;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
