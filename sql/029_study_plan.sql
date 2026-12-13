-- 029_study_plan.sql
-- 学习计划：目标周期 + 每日任务 + 按已有作答数据自动回写完成度
-- 手工执行：mysql --default-character-set=utf8mb4 -uroot -p123456 grindset < sql/029_study_plan.sql

CREATE TABLE IF NOT EXISTS study_plan (
    id             BIGINT       NOT NULL COMMENT '主键，雪花 ID',
    user_id        BIGINT       NOT NULL COMMENT 'users.id',
    title          VARCHAR(120) NOT NULL COMMENT '计划标题',
    goal_position  VARCHAR(64)  NULL COMMENT '目标岗位',
    goal_company   VARCHAR(64)  NULL COMMENT '目标公司',
    target_date    DATE         NULL COMMENT '目标面试日',
    start_date     DATE         NOT NULL COMMENT '开始日期',
    end_date       DATE         NOT NULL COMMENT '结束日期（含）',
    total_days     INT          NOT NULL DEFAULT 0 COMMENT '自然日总数',
    study_days     INT          NOT NULL DEFAULT 0 COMMENT '实际安排学习的天数',
    daily_minutes  INT          NOT NULL DEFAULT 40 COMMENT '每日预算分钟',
    week_days      INT          NOT NULL DEFAULT 5 COMMENT '每周学习天数 3~7',
    task_total     INT          NOT NULL DEFAULT 0 COMMENT '任务总数',
    task_done      INT          NOT NULL DEFAULT 0 COMMENT '已完成任务数',
    status         TINYINT      NOT NULL DEFAULT 0 COMMENT '0 进行中 / 1 已结束 / 2 已放弃',
    source         VARCHAR(16)  NOT NULL DEFAULT 'RECOMMEND' COMMENT 'RECOMMEND 系统推荐 / CUSTOM 用户自定',
    strategy_json  JSON         NULL COMMENT '生成时的画像与规则快照',
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_status (user_id, status),
    KEY idx_user_dates (user_id, start_date, end_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习计划';

CREATE TABLE IF NOT EXISTS study_plan_day (
    id               BIGINT       NOT NULL COMMENT '主键，雪花 ID',
    plan_id          BIGINT       NOT NULL COMMENT 'study_plan.id',
    user_id          BIGINT       NOT NULL COMMENT 'users.id',
    plan_date        DATE         NOT NULL COMMENT '日期',
    day_index        INT          NOT NULL COMMENT '第几个学习日，从 1 开始',
    title            VARCHAR(120) NULL COMMENT '当天标题',
    focus_dimension  VARCHAR(24)  NULL COMMENT '聚焦能力维度',
    reason           VARCHAR(300) NULL COMMENT 'LLM 生成的一句话理由',
    task_count       INT          NOT NULL DEFAULT 0,
    done_count       INT          NOT NULL DEFAULT 0,
    status           TINYINT      NOT NULL DEFAULT 0 COMMENT '0 待开始 / 1 已完成 / 2 已错过',
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_date (plan_id, plan_date),
    KEY idx_user_date (user_id, plan_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习计划每日安排';

CREATE TABLE IF NOT EXISTS study_plan_task (
    id          BIGINT       NOT NULL COMMENT '主键，雪花 ID',
    plan_id     BIGINT       NOT NULL COMMENT 'study_plan.id',
    day_id      BIGINT       NOT NULL COMMENT 'study_plan_day.id',
    user_id     BIGINT       NOT NULL COMMENT 'users.id',
    plan_date   DATE         NOT NULL COMMENT '所属日期',
    seq         INT          NOT NULL COMMENT '当天内顺序，从 1 开始',
    task_type   VARCHAR(16)  NOT NULL COMMENT 'QUESTION 问答刷题 / CODING 编程题',
    question_id BIGINT       NOT NULL COMMENT 'question_bank.id',
    title       VARCHAR(200) NOT NULL COMMENT '题目标题快照',
    domain      VARCHAR(32)  NULL COMMENT '题目领域',
    difficulty  TINYINT      NULL COMMENT '难度 1~3',
    kp_name     VARCHAR(80)  NULL COMMENT '命中知识点',
    dimension   VARCHAR(24)  NULL COMMENT '能力维度',
    status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0 待完成 / 1 已完成',
    finished_at DATETIME     NULL COMMENT '完成时间',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_date (user_id, plan_date),
    KEY idx_plan_date (plan_id, plan_date),
    KEY idx_plan_question (plan_id, question_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习计划每日任务';
