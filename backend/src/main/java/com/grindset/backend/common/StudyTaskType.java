package com.grindset.backend.common;

/**
 * 学习计划任务类型。
 * 主题模式会有基础讲义与 AI 现场出的题，弱项模式只有题库题。
 */
public enum StudyTaskType {

    LESSON("基础知识"),
    QUESTION("问答刷题"),
    AI_QUESTION("AI 出题"),
    CODING("编程题");

    private final String label;

    StudyTaskType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static StudyTaskType from(String raw) {
        if (raw == null || raw.isBlank()) {
            return QUESTION;
        }
        try {
            return valueOf(raw.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return QUESTION;
        }
    }
}
