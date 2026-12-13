-- ============================================================
-- 面试出题去重 P1：策略表、溯源扩展列
-- 可重复执行
-- 执行：mysql -uroot -p123456 < sql/028_interview_dedup_policy.sql
-- ============================================================

USE grindset;

DROP PROCEDURE IF EXISTS add_interview_dedup_trace_column;
DELIMITER //
CREATE PROCEDURE add_interview_dedup_trace_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl TEXT)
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

CALL add_interview_dedup_trace_column('interview_dedup_trace', 'candidate_angle',
  'ALTER TABLE interview_dedup_trace ADD COLUMN candidate_angle VARCHAR(32) NULL COMMENT ''候选切入角度'' AFTER competency');
CALL add_interview_dedup_trace_column('interview_dedup_trace', 'policy_version',
  'ALTER TABLE interview_dedup_trace ADD COLUMN policy_version VARCHAR(32) NULL COMMENT ''策略版本'' AFTER prompt_version');

DROP PROCEDURE IF EXISTS add_interview_dedup_trace_column;

CREATE TABLE IF NOT EXISTS interview_dedup_policy (
  id              BIGINT       NOT NULL COMMENT '主键，雪花 ID',
  name            VARCHAR(64)  NOT NULL COMMENT '策略名',
  scope           VARCHAR(32)  NOT NULL COMMENT 'GLOBAL / USER / POSITION / COMPETENCY',
  scope_value     VARCHAR(128) NULL COMMENT 'USER 为用户 ID，POSITION/COMPETENCY 为名称',
  rules_json      JSON         NOT NULL COMMENT '阈值与候选数量等规则',
  version         VARCHAR(32)  NOT NULL COMMENT '版本号，写入溯源',
  enabled         TINYINT      NOT NULL DEFAULT 1,
  effective_from  DATETIME     NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_scope (scope, scope_value, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='面试出题去重策略';

INSERT INTO interview_dedup_policy
(id, name, scope, scope_value, rules_json, version, enabled, effective_from)
SELECT 1, 'default', 'GLOBAL', NULL,
       JSON_OBJECT(
         'candidateCount', 3,
         'maxRegenerate', 1,
         'historyLimit', 5,
         'checkLimit', 5,
         'hardRejectSimilarity', 0.90,
         'softRejectSimilarity', 0.85,
         'recentDays', 30,
         'highScore', 4,
         'lowScore', 2,
         'fallbackStrategy', 'LOWEST_SIMILARITY'
       ),
       'v1', 1, NOW()
WHERE NOT EXISTS (
  SELECT 1 FROM interview_dedup_policy WHERE scope = 'GLOBAL' AND name = 'default'
);
