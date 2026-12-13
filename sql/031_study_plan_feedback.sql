-- 031_study_plan_feedback.sql
-- 学习计划 AI 题/编程题的批改结果快照（命中要点、建议、参考答案、运行输出）
-- 手工执行：mysql --default-character-set=utf8mb4 -uroot -p123456 grindset < sql/031_study_plan_feedback.sql

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_task ADD COLUMN feedback_json JSON NULL COMMENT ''批改结果快照'' AFTER missed_points',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_task' AND COLUMN_NAME = 'feedback_json');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;
