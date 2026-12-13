-- ============================================================
-- 面试出题去重基础表
-- 1) interview_questions 增加题目正文
-- 2) interview_question_memory：用户历史题目语义记忆
-- 3) interview_dedup_trace：每次候选判断的溯源记录
-- 可重复执行
-- 执行：mysql -uroot -p123456 < sql/027_interview_dedup.sql
-- ============================================================

USE grindset;

DROP PROCEDURE IF EXISTS add_interview_dedup_column;
DELIMITER //
CREATE PROCEDURE add_interview_dedup_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl TEXT)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = tbl AND column_name = col
  ) THEN
    SET @ddl = ddl;
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END //
DELIMITER ;

CALL add_interview_dedup_column('interview_questions', 'question_text',
  'ALTER TABLE interview_questions ADD COLUMN question_text TEXT NULL COMMENT ''主问题正文，用于出题去重与溯源'' AFTER seq');

DROP PROCEDURE IF EXISTS add_interview_dedup_column;

CREATE TABLE IF NOT EXISTS interview_question_memory (
  id                 BIGINT       NOT NULL COMMENT '主键，雪花 ID',
  user_id            BIGINT       NOT NULL COMMENT 'users.id',
  session_id         BIGINT       NOT NULL COMMENT 'interview_sessions.id',
  question_id        BIGINT       NOT NULL COMMENT 'interview_questions.id，同时作为 Qdrant point id',
  question_text      TEXT         NOT NULL COMMENT '主问题正文',
  competency         VARCHAR(64)  NULL COMMENT '考察能力项',
  kp_names           JSON         NULL COMMENT '知识点名称快照',
  score              TINYINT      NULL COMMENT '本题得分 1~5，未评分为空',
  asked_at           DATETIME     NOT NULL COMMENT '提问时间',
  embedding_model    VARCHAR(64)  NOT NULL COMMENT '向量模型',
  vector_collection  VARCHAR(64)  NOT NULL COMMENT 'Qdrant 集合',
  status             TINYINT      NOT NULL DEFAULT 1 COMMENT '1 有效 / 0 失效',
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_question (question_id),
  KEY idx_user_asked (user_id, asked_at),
  KEY idx_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户面试题目语义记忆';

CREATE TABLE IF NOT EXISTS interview_dedup_trace (
  id                    BIGINT       NOT NULL COMMENT '主键，雪花 ID',
  trace_id              VARCHAR(64)  NOT NULL COMMENT '一次出题判断的追踪 ID',
  user_id               BIGINT       NOT NULL,
  session_id            BIGINT       NOT NULL,
  seq                   INT          NOT NULL COMMENT '第几题',
  candidate_text        TEXT         NOT NULL COMMENT '候选题目正文',
  competency            VARCHAR(64)  NULL,
  embedding_model       VARCHAR(64)  NULL,
  vector_collection     VARCHAR(64)  NULL,
  max_similarity        DECIMAL(6,4) NULL COMMENT '与历史最相似题目的余弦相似度',
  matched_question_id   BIGINT       NULL,
  matched_session_id    BIGINT       NULL,
  matched_score         TINYINT      NULL,
  matched_asked_at      DATETIME     NULL,
  decision              VARCHAR(24)  NOT NULL COMMENT 'ACCEPT / DUPLICATE / ALLOW_REVISIT / SKIPPED',
  reject_reason         VARCHAR(64)  NULL,
  threshold_json        JSON         NULL COMMENT '当次生效的阈值快照',
  prompt_version        VARCHAR(32)  NULL,
  generator_model       VARCHAR(128) NULL,
  mode                  VARCHAR(16)  NOT NULL COMMENT 'SHADOW / OFF',
  latency_ms            INT          NULL,
  selected_question_id  BIGINT       NULL,
  created_at            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_user_created (user_id, created_at),
  KEY idx_session (session_id),
  KEY idx_decision (decision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='面试出题去重溯源';
