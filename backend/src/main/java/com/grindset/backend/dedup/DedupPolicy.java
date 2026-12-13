package com.grindset.backend.dedup;

import java.util.Map;

/**
 * 解析后的去重策略。规则来自策略表，缺省值来自 application.yml。
 */
public record DedupPolicy(String name,
                          String version,
                          int candidateCount,
                          int maxRegenerate,
                          int historyLimit,
                          int checkLimit,
                          double hardRejectSimilarity,
                          double softRejectSimilarity,
                          int recentDays,
                          int highScore,
                          int lowScore,
                          String fallbackStrategy) {

    public static DedupPolicy from(Map<String, Object> rules, DedupPolicy defaults,
                                   String name, String version) {
        if (rules == null || rules.isEmpty()) {
            return new DedupPolicy(name, version, defaults.candidateCount(),
                    defaults.maxRegenerate(), defaults.historyLimit(), defaults.checkLimit(),
                    defaults.hardRejectSimilarity(), defaults.softRejectSimilarity(),
                    defaults.recentDays(), defaults.highScore(), defaults.lowScore(),
                    defaults.fallbackStrategy());
        }
        return new DedupPolicy(
                name,
                version,
                intValue(rules, "candidateCount", defaults.candidateCount()),
                intValue(rules, "maxRegenerate", defaults.maxRegenerate()),
                intValue(rules, "historyLimit", defaults.historyLimit()),
                intValue(rules, "checkLimit", defaults.checkLimit()),
                doubleValue(rules, "hardRejectSimilarity", defaults.hardRejectSimilarity()),
                doubleValue(rules, "softRejectSimilarity", defaults.softRejectSimilarity()),
                intValue(rules, "recentDays", defaults.recentDays()),
                intValue(rules, "highScore", defaults.highScore()),
                intValue(rules, "lowScore", defaults.lowScore()),
                stringValue(rules, "fallbackStrategy", defaults.fallbackStrategy()));
    }

    private static int intValue(Map<String, Object> rules, String key, int fallback) {
        Object value = rules.get(key);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static double doubleValue(Map<String, Object> rules, String key, double fallback) {
        Object value = rules.get(key);
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private static String stringValue(Map<String, Object> rules, String key, String fallback) {
        Object value = rules.get(key);
        return value instanceof String text && !text.isBlank() ? text : fallback;
    }
}
