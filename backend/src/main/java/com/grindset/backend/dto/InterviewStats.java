package com.grindset.backend.dto;

import java.util.List;
import java.util.Map;

/**
 * 面试档案统计：概览数字 + 分数趋势 + 维度平均分 + 高频弱项。
 * 只统计当前用户，不包含其他用户数据。
 */
public record InterviewStats(
        int total,
        int finished,
        int ongoing,
        Double avgScore,
        Integer bestScore,
        int weekCount,
        List<ScorePoint> scoreTrend,
        Map<String, Double> dimensionAvg,
        List<WeaknessStat> topWeaknesses) {

    /** 趋势图上的一个点，date 为 yyyy-MM-dd */
    public record ScorePoint(String date, int score) {
    }

    /** 高频弱项及其出现次数 */
    public record WeaknessStat(String name, int count) {
    }
}
