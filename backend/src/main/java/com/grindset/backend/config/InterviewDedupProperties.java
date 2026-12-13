package com.grindset.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 面试出题去重配置。P0 默认 SHADOW：只记录判断，不改变出题结果。
 * 阈值后续会迁移到策略表，这里先提供可调整的启动参数。
 */
@Component
@ConfigurationProperties(prefix = "app.interview.dedup")
public class InterviewDedupProperties {

    /** 关闭后不检索、不校验、不写溯源 */
    private boolean enabled = true;

    /** OFF / SHADOW；ENFORCE 在 P1 接入 */
    private String mode = "SHADOW";

    /** 用户历史题目向量集合，与题库集合分开 */
    private String collection = "interview_question_qwen37_1024";

    /** 出题前注入提示词的历史题数量 */
    private int historyLimit = 5;

    /** 出题后校验时召回的历史题数量 */
    private int checkLimit = 5;

    /** 相似度硬重复阈值 */
    private double hardRejectSimilarity = 0.90;

    /** 相似度软重复阈值 */
    private double softRejectSimilarity = 0.85;

    /** 高分题近多少天内不再重复 */
    private int recentDays = 30;

    /** 历史得分达到多少视为回答较好 */
    private int highScore = 4;

    /** 历史得分不高于多少视为弱项，可以复测 */
    private int lowScore = 2;

    /** 提示词版本，写入溯源记录 */
    private String promptVersion = "question_v2";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getCollection() {
        return collection;
    }

    public void setCollection(String collection) {
        this.collection = collection;
    }

    public int getHistoryLimit() {
        return historyLimit;
    }

    public void setHistoryLimit(int historyLimit) {
        this.historyLimit = historyLimit;
    }

    public int getCheckLimit() {
        return checkLimit;
    }

    public void setCheckLimit(int checkLimit) {
        this.checkLimit = checkLimit;
    }

    public double getHardRejectSimilarity() {
        return hardRejectSimilarity;
    }

    public void setHardRejectSimilarity(double hardRejectSimilarity) {
        this.hardRejectSimilarity = hardRejectSimilarity;
    }

    public double getSoftRejectSimilarity() {
        return softRejectSimilarity;
    }

    public void setSoftRejectSimilarity(double softRejectSimilarity) {
        this.softRejectSimilarity = softRejectSimilarity;
    }

    public int getRecentDays() {
        return recentDays;
    }

    public void setRecentDays(int recentDays) {
        this.recentDays = recentDays;
    }

    public int getHighScore() {
        return highScore;
    }

    public void setHighScore(int highScore) {
        this.highScore = highScore;
    }

    public int getLowScore() {
        return lowScore;
    }

    public void setLowScore(int lowScore) {
        this.lowScore = lowScore;
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public void setPromptVersion(String promptVersion) {
        this.promptVersion = promptVersion;
    }
}
