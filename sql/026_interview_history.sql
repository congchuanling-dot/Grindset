-- ============================================================
-- 面试历史增强：开始/结束时间、时长，以及按用户+状态+时间的复合索引
-- 可重复执行：列和索引都已存在时跳过
-- 执行：mysql -uroot -p123456 < sql/026_interview_history.sql
-- ============================================================

USE grindset;

DROP PROCEDURE IF EXISTS add_interview_history_column;
DELIMITER //
CREATE PROCEDURE add_interview_history_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl TEXT)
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

CALL add_interview_history_column('interview_sessions', 'started_at',
  'ALTER TABLE interview_sessions ADD COLUMN started_at DATETIME NULL COMMENT ''面试开始时间'' AFTER overall_score');
CALL add_interview_history_column('interview_sessions', 'finished_at',
  'ALTER TABLE interview_sessions ADD COLUMN finished_at DATETIME NULL COMMENT ''面试结束时间'' AFTER started_at');
CALL add_interview_history_column('interview_sessions', 'duration_sec',
  'ALTER TABLE interview_sessions ADD COLUMN duration_sec INT NULL COMMENT ''面试时长（秒）'' AFTER finished_at');

DROP PROCEDURE IF EXISTS add_interview_history_index;
DELIMITER //
CREATE PROCEDURE add_interview_history_index(IN idx VARCHAR(64), IN ddl TEXT)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'interview_sessions' AND index_name = idx
  ) THEN
    SET @ddl = ddl;
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END //
DELIMITER ;

CALL add_interview_history_index('idx_user_status_created',
  'ALTER TABLE interview_sessions ADD INDEX idx_user_status_created (user_id, status, created_at)');

DROP PROCEDURE IF EXISTS add_interview_history_column;
DROP PROCEDURE IF EXISTS add_interview_history_index;
