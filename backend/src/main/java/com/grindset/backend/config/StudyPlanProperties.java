package com.grindset.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 学习计划配置：每日题量换算、周期上限、LLM 理由开关。
 * 阈值集中在这里，排期引擎不写死数字。
 */
@Component
@ConfigurationProperties(prefix = "app.study-plan")
public class StudyPlanProperties {

    private boolean enabled = true;

    /** 每日预算分钟默认值 */
    private int defaultDailyMinutes = 40;

    private int minDailyMinutes = 15;

    private int maxDailyMinutes = 180;

    private int defaultWeekDays = 5;

    /** 计划最长天数，防止一次排太久 */
    private int maxDays = 60;

    /** 主题模式最长天数：每天都要生成讲义，天数太多成本与等待都不可控 */
    private int topicMaxDays = 14;

    /** 同一用户同时进行中的计划数上限 */
    private int maxActivePlans = 1;

    /** 问答每题预计耗时（分钟），用于把每日时长换算成题量 */
    private int minutesPerQuestion = 6;

    /** 编程题每题预计耗时（分钟） */
    private int minutesPerCoding = 20;

    /** 是否允许模型为每天写一句理由，失败自动降级 */
    private boolean reasonEnabled = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getDefaultDailyMinutes() {
        return defaultDailyMinutes;
    }

    public void setDefaultDailyMinutes(int defaultDailyMinutes) {
        this.defaultDailyMinutes = defaultDailyMinutes;
    }

    public int getMinDailyMinutes() {
        return minDailyMinutes;
    }

    public void setMinDailyMinutes(int minDailyMinutes) {
        this.minDailyMinutes = minDailyMinutes;
    }

    public int getMaxDailyMinutes() {
        return maxDailyMinutes;
    }

    public void setMaxDailyMinutes(int maxDailyMinutes) {
        this.maxDailyMinutes = maxDailyMinutes;
    }

    public int getDefaultWeekDays() {
        return defaultWeekDays;
    }

    public void setDefaultWeekDays(int defaultWeekDays) {
        this.defaultWeekDays = defaultWeekDays;
    }

    public int getMaxDays() {
        return maxDays;
    }

    public void setMaxDays(int maxDays) {
        this.maxDays = maxDays;
    }

    public int getTopicMaxDays() {
        return topicMaxDays;
    }

    public void setTopicMaxDays(int topicMaxDays) {
        this.topicMaxDays = topicMaxDays;
    }

    public int getMaxActivePlans() {
        return maxActivePlans;
    }

    public void setMaxActivePlans(int maxActivePlans) {
        this.maxActivePlans = maxActivePlans;
    }

    public int getMinutesPerQuestion() {
        return minutesPerQuestion;
    }

    public void setMinutesPerQuestion(int minutesPerQuestion) {
        this.minutesPerQuestion = minutesPerQuestion;
    }

    public int getMinutesPerCoding() {
        return minutesPerCoding;
    }

    public void setMinutesPerCoding(int minutesPerCoding) {
        this.minutesPerCoding = minutesPerCoding;
    }

    public boolean isReasonEnabled() {
        return reasonEnabled;
    }

    public void setReasonEnabled(boolean reasonEnabled) {
        this.reasonEnabled = reasonEnabled;
    }
}
