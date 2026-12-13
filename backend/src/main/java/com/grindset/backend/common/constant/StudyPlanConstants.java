package com.grindset.backend.common.constant;

/**
 * 学习计划的闭集状态值。数据库存数字，业务代码统一引用常量。
 */
public final class StudyPlanConstants {

    public static final int PLAN_RUNNING = 0;
    public static final int PLAN_FINISHED = 1;
    public static final int PLAN_ABANDONED = 2;

    public static final int DAY_PENDING = 0;
    public static final int DAY_DONE = 1;
    public static final int DAY_MISSED = 2;

    public static final int TASK_TODO = 0;
    public static final int TASK_DONE = 1;

    private StudyPlanConstants() {
    }
}
