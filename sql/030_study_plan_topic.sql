-- 030_study_plan_topic.sql
-- 学习计划支持主题模式：指定主题（如 Redis）排 N 天课程，含讲义、题库题、AI 出题
-- 手工执行：mysql --default-character-set=utf8mb4 -uroot -p123456 grindset < sql/030_study_plan_topic.sql

-- ---------- study_plan：计划类型与主题 ----------
SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan ADD COLUMN plan_type VARCHAR(16) NOT NULL DEFAULT ''WEAK'' COMMENT ''WEAK 按弱项补 / TOPIC 按主题学'' AFTER title',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan' AND COLUMN_NAME = 'plan_type');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan ADD COLUMN topic VARCHAR(64) NULL COMMENT ''学习主题，如 Redis'' AFTER plan_type',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan' AND COLUMN_NAME = 'topic');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

-- ---------- study_plan_day：知识点与当日讲义 ----------
SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_day ADD COLUMN kp_names JSON NULL COMMENT ''当日知识点'' AFTER title',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_day' AND COLUMN_NAME = 'kp_names');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_day ADD COLUMN lesson_json JSON NULL COMMENT ''当日讲义：讲解/要点/易错/面试问法'' AFTER reason',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_day' AND COLUMN_NAME = 'lesson_json');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

-- ---------- study_plan_task：AI 题与作答结果 ----------
ALTER TABLE study_plan_task MODIFY COLUMN question_id BIGINT NULL COMMENT 'question_bank.id；AI 生成题为空';

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_task ADD COLUMN generated_json JSON NULL COMMENT ''AI 题快照：题干/要点/参考答案/题型'' AFTER question_id',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_task' AND COLUMN_NAME = 'generated_json');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_task ADD COLUMN answer_text TEXT NULL COMMENT ''AI 题作答'' AFTER dimension',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_task' AND COLUMN_NAME = 'answer_text');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_task ADD COLUMN score TINYINT NULL COMMENT ''AI 批改得分 1~5'' AFTER answer_text',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_task' AND COLUMN_NAME = 'score');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_task ADD COLUMN comment VARCHAR(500) NULL COMMENT ''AI 点评'' AFTER score',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_task' AND COLUMN_NAME = 'comment');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE study_plan_task ADD COLUMN missed_points JSON NULL COMMENT ''遗漏要点'' AFTER comment',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_plan_task' AND COLUMN_NAME = 'missed_points');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;
