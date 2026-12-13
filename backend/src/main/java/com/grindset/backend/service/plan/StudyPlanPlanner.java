package com.grindset.backend.service.plan;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grindset.backend.common.JudgeMode;
import com.grindset.backend.common.StudyTaskType;
import com.grindset.backend.common.Texts;
import com.grindset.backend.common.TrainingDimension;
import com.grindset.backend.config.StudyPlanProperties;
import com.grindset.backend.dto.StudyPlanViews;
import com.grindset.backend.entity.QuestionBank;
import com.grindset.backend.entity.UserKpMastery;
import com.grindset.backend.entity.UserQuestionProgress;
import com.grindset.backend.mapper.QuestionBankMapper;
import com.grindset.backend.mapper.UserQuestionProgressMapper;
import com.grindset.backend.service.training.KnowledgePointKeys;
import com.grindset.backend.service.training.MasteryService;
import com.grindset.backend.service.training.MistakeService;
import com.grindset.backend.service.training.QuestionKpMatcher;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.grindset.backend.common.Numbers.intValue;

/**
 * 学习计划排期规则：决定周期、每天几道题、刷哪道题。
 *
 * <p>两种模式：
 * 弱项模式按掌握度与错题选题；主题模式按主题课程大纲，先排讲义，再从题库召回知识点相关的题，
 * 最后补 AI 现场出的题。</p>
 *
 * <p>这里不调模型、不写库，只输出草稿，交给 {@link StudyPlanService} 落库。</p>
 */
@Component
public class StudyPlanPlanner {

    private static final int TEXT_POOL_LIMIT = 8000;

    private final MasteryService masteryService;
    private final MistakeService mistakeService;
    private final QuestionBankMapper bankMapper;
    private final UserQuestionProgressMapper progressMapper;
    private final StudyPlanProperties properties;
    private final ObjectMapper objectMapper;

    public StudyPlanPlanner(MasteryService masteryService,
                            MistakeService mistakeService,
                            QuestionBankMapper bankMapper,
                            UserQuestionProgressMapper progressMapper,
                            StudyPlanProperties properties,
                            ObjectMapper objectMapper) {
        this.masteryService = masteryService;
        this.mistakeService = mistakeService;
        this.bankMapper = bankMapper;
        this.progressMapper = progressMapper;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------
    // 推荐
    // ------------------------------------------------------------------

    public StudyPlanViews.Preview recommend(long userId, String position, LocalDate targetDate,
                                            Integer dailyMinutes, Integer weekDays) {
        int readiness = readiness(userId);
        boolean hasProfile = masteryService.hasData(userId);
        LocalDate start = LocalDate.now();
        LocalDate end;
        if (targetDate != null && targetDate.isAfter(start)) {
            end = targetDate.minusDays(1);
            long cap = properties.getMaxDays();
            if (ChronoUnit.DAYS.between(start, end) + 1 > cap) {
                end = start.plusDays(cap - 1);
            }
        } else {
            end = start.plusDays(recommendedDays(readiness, hasProfile) - 1L);
        }
        int days = (int) ChronoUnit.DAYS.between(start, end) + 1;
        int minutes = clamp(dailyMinutes, properties.getMinDailyMinutes(),
                properties.getMaxDailyMinutes(), properties.getDefaultDailyMinutes());
        int studyWeekDays = clamp(weekDays, 3, 7, properties.getDefaultWeekDays());
        List<StudyPlanViews.DimensionHint> weak = weakHints(userId, 3);

        List<String> notes = new ArrayList<>();
        if (!hasProfile) {
            notes.add("还没有掌握度画像，先做一次基线测评，计划会更准");
        } else if (!weak.isEmpty()) {
            notes.add("优先补「" + weak.get(0).label() + "」，约占每天七成时间");
        }
        int due = masteryService.dueCount(userId);
        if (due > 0) {
            notes.add("有 " + due + " 个知识点到期复习，会优先插队");
        }
        int mistakes = mistakeService.openCount(userId);
        if (mistakes > 0) {
            notes.add("错题本里还有 " + mistakes + " 道未解决，先重刷这些");
        }
        notes.add("每周留 " + (7 - studyWeekDays) + " 天休息，别把计划排满");

        return new StudyPlanViews.Preview(
                "WEAK", null,
                position == null ? "" : position,
                start.toString(),
                end.toString(),
                days, minutes, studyWeekDays,
                questionPerDay(minutes), codingPerDay(minutes),
                readiness, hasProfile, weak, notes, List.of());
    }

    public int recommendedDays(int readiness, boolean hasProfile) {
        if (!hasProfile || readiness < 50) {
            return 21;
        }
        return readiness < 65 ? 14 : 7;
    }

    public boolean hasProfile(long userId) {
        return masteryService.hasData(userId);
    }

    public int questionPerDay(int dailyMinutes) {
        int per = Math.max(1, properties.getMinutesPerQuestion());
        int count = (int) Math.round(dailyMinutes * 0.62 / per);
        return Math.max(1, Math.min(5, count));
    }

    public int codingPerDay(int dailyMinutes) {
        return dailyMinutes >= properties.getMinutesPerCoding() ? 1 : 0;
    }

    // ------------------------------------------------------------------
    // 弱项模式排期
    // ------------------------------------------------------------------

    public Draft build(long userId,
                       String position,
                       String company,
                       LocalDate start,
                       LocalDate end,
                       int dailyMinutes,
                       int weekDays,
                       Integer questionOverride) {
        int totalDays = (int) ChronoUnit.DAYS.between(start, end) + 1;
        int minutes = Math.max(properties.getMinDailyMinutes(),
                Math.min(properties.getMaxDailyMinutes(), dailyMinutes));
        int studyWeekDays = Math.max(3, Math.min(7, weekDays));
        int questionCount = questionOverride == null ? questionPerDay(minutes) : Math.max(1, questionOverride);
        int codingCount = codingPerDay(minutes);
        int difficulty = difficultyFor(readiness(userId));

        List<UserKpMastery> weak = masteryService.weakItems(userId, 12).stream()
                .filter(item -> item.getEliminatedAt() == null)
                .toList();
        List<TrainingDimension> ranked = rankedDimensions(userId);
        List<QuestionBank> textPool = textPool();
        List<QuestionBank> codingPool = codingPool();
        Map<Long, Integer> progress = progressOf(userId);
        Set<Long> used = new HashSet<>();

        List<DayDraft> days = new ArrayList<>();
        int studyIndex = 0;
        for (int offset = 0; offset < totalDays; offset++) {
            LocalDate date = start.plusDays(offset);
            if (offset % 7 >= studyWeekDays) {
                continue;
            }
            UserKpMastery focus = weak.isEmpty() ? null : weak.get(studyIndex % weak.size());
            TrainingDimension dimension = focus == null
                    ? ranked.get(studyIndex % Math.max(1, ranked.size()))
                    : TrainingDimension.from(focus.getDimension());
            String focusKpKey = focus == null ? null : focus.getKpKey();

            List<TaskDraft> tasks = new ArrayList<>();
            for (int i = 0; i < questionCount; i++) {
                QuestionBank picked = pickText(textPool, used, progress, weak, focusKpKey, dimension, difficulty);
                if (picked == null) {
                    break;
                }
                used.add(picked.getId());
                tasks.add(textDraft(picked, focusKpKey));
            }
            for (int i = 0; i < codingCount; i++) {
                QuestionBank picked = pickCoding(codingPool, used, progress, difficulty);
                if (picked == null) {
                    break;
                }
                used.add(picked.getId());
                tasks.add(new TaskDraft(StudyTaskType.CODING, picked.getId(), picked.getTitle(),
                        picked.getDomain(), picked.getDifficulty(), null, TrainingDimension.CODING, null));
            }
            if (tasks.isEmpty()) {
                continue;
            }
            studyIndex++;
            String title = "第 " + studyIndex + " 天 · "
                    + (focus == null ? dimension.label() : focus.getKpName());
            days.add(new DayDraft(date, studyIndex, title, dimension, tasks, null, null));
        }

        Map<String, Object> strategy = new LinkedHashMap<>();
        strategy.put("mode", "WEAK");
        strategy.put("readiness", readiness(userId));
        strategy.put("difficulty", difficulty);
        strategy.put("questionPerDay", questionCount);
        strategy.put("codingPerDay", codingCount);
        strategy.put("textPool", textPool.size());
        strategy.put("codingPool", codingPool.size());
        strategy.put("weakKps", weak.stream().map(UserKpMastery::getKpName).limit(6).toList());

        String planTitle = position == null || position.isBlank()
                ? "面试学习计划" : position.strip() + " 学习计划";
        return new Draft(planTitle, start, end, totalDays, studyWeekDays, minutes,
                strategy, days);
    }

    // ------------------------------------------------------------------
    // 主题模式排期
    // ------------------------------------------------------------------

    /**
     * 按课程大纲排期：每天一篇讲义 + 若干题库题 + AI 题（题库没有的题型）。
     * AI 出题失败时用知识点兜底出一道自测题，保证每天都有 AI 环节。
     */
    public Draft buildTopic(long userId,
                            String topic,
                            List<StudyPlanViews.OutlineDay> outline,
                            Map<Integer, StudyPlanViews.Lesson> lessons,
                            Map<Integer, List<StudyPlanLlmService.GeneratedDraft>> aiQuestions,
                            LocalDate start,
                            int dailyMinutes,
                            int weekDays) {
        int minutes = Math.max(properties.getMinDailyMinutes(),
                Math.min(properties.getMaxDailyMinutes(), dailyMinutes));
        int studyWeekDays = Math.max(3, Math.min(7, weekDays));
        int bankPerDay = Math.max(1, Math.min(4, questionPerDay(minutes) - 1));
        int difficulty = difficultyFor(readiness(userId));

        List<QuestionBank> textPool = textPool();
        Map<Long, Integer> progress = progressOf(userId);
        Set<Long> used = new HashSet<>();

        List<DayDraft> days = new ArrayList<>();
        int calendar = 0;
        for (StudyPlanViews.OutlineDay day : outline) {
            while (calendar % 7 >= studyWeekDays) {
                calendar++;
            }
            LocalDate date = start.plusDays(calendar++);
            List<TaskDraft> tasks = new ArrayList<>();

            tasks.add(new TaskDraft(StudyTaskType.LESSON, null,
                    "今日讲义：" + day.title(), topic, null, firstOf(day.kpNames()),
                    TrainingDimension.BASICS, null));

            for (int i = 0; i < bankPerDay; i++) {
                QuestionBank picked = pickTopicText(textPool, used, progress, topic, day.kpNames());
                if (picked == null) {
                    break;
                }
                used.add(picked.getId());
                tasks.add(new TaskDraft(StudyTaskType.QUESTION, picked.getId(), picked.getTitle(),
                        picked.getDomain(), picked.getDifficulty(), firstOf(day.kpNames()),
                        TrainingDimension.of(picked.getType(), picked.getJudgeMode(), picked.getDomain()),
                        null));
            }

            boolean hasCoding = false;
            boolean hasAi = false;
            for (StudyPlanLlmService.GeneratedDraft generated
                    : aiQuestions.getOrDefault(day.dayIndex(), List.of())) {
                if (generated.coding() && !day.coding()) {
                    continue;
                }
                tasks.add(new TaskDraft(
                        generated.coding() ? StudyTaskType.CODING : StudyTaskType.AI_QUESTION,
                        null, generated.title(), topic, 2, firstOf(day.kpNames()),
                        TrainingDimension.BASICS, toJson(generated)));
                hasAi = true;
                hasCoding = hasCoding || generated.coding();
            }
            if (!hasAi) {
                tasks.add(fallbackAi(day, topic));
            }
            if (day.coding() && !hasCoding) {
                tasks.add(codingFallback(day, topic));
            }

            days.add(new DayDraft(date, day.dayIndex(),
                    "第 " + day.dayIndex() + " 天 · " + day.title(),
                    TrainingDimension.BASICS, tasks,
                    toJson(day.kpNames()), toJson(lessons.get(day.dayIndex()))));
        }

        LocalDate first = days.isEmpty() ? start : days.get(0).date();
        LocalDate last = days.isEmpty() ? start : days.get(days.size() - 1).date();
        int totalDays = (int) ChronoUnit.DAYS.between(first, last) + 1;

        Map<String, Object> strategy = new LinkedHashMap<>();
        strategy.put("mode", "TOPIC");
        strategy.put("topic", topic);
        strategy.put("bankPerDay", bankPerDay);
        strategy.put("textPool", textPool.size());
        strategy.put("outlineDays", outline.size());

        String planTitle = topic.strip() + " · " + outline.size() + " 天学习计划";
        return new Draft(planTitle, first, last, totalDays, studyWeekDays, minutes, strategy, days);
    }

    /** 从题库取该主题真实问法与参考答案，作为讲义的事实素材，降低模型瞎编 */
    public Map<Integer, String> references(String topic, List<StudyPlanViews.OutlineDay> outline) {
        if (outline.isEmpty() || topic == null || topic.isBlank()) {
            return Map.of();
        }
        String token = topic.strip().split("[\\s,，、/]+")[0];
        List<QuestionBank> rows = bankMapper.selectList(new QueryWrapper<QuestionBank>()
                .select("id", "title", "domain", "judge_mode", "kp_names", "reference_answer")
                .eq("status", 1)
                .eq("judge_mode", JudgeMode.TEXT.name())
                .and(wrapper -> wrapper.like("domain", token).or().like("kp_names", token))
                .orderByAsc("id")
                .last("LIMIT 120"));
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<Integer, String> result = new LinkedHashMap<>();
        for (StudyPlanViews.OutlineDay day : outline) {
            List<QuestionBank> matched = new ArrayList<>();
            for (QuestionBank question : rows) {
                if (question.getReferenceAnswer() == null || question.getReferenceAnswer().isBlank()) {
                    continue;
                }
                boolean hit = false;
                for (String kp : day.kpNames()) {
                    if (QuestionKpMatcher.contains(question, KnowledgePointKeys.keyOf(kp))) {
                        hit = true;
                        break;
                    }
                }
                if (hit) {
                    matched.add(question);
                }
                if (matched.size() >= 3) {
                    break;
                }
            }
            if (matched.isEmpty()) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            for (QuestionBank question : matched) {
                text.append("- 问：").append(Texts.truncate(question.getTitle(), 80)).append('\n')
                        .append("  答：").append(Texts.truncate(
                                question.getReferenceAnswer().replaceAll("\\s+", " "), 260))
                        .append('\n');
            }
            result.put(day.dayIndex(), text.toString().strip());
        }
        return result;
    }

    /** 题库里没有 AI 出题结果时，用当天知识点兜底一道口述自测题 */
    private TaskDraft fallbackAi(StudyPlanViews.OutlineDay day, String topic) {
        List<String> kps = day.kpNames();
        String focus = kps.isEmpty() ? day.title() : String.join("、", kps);
        StudyPlanLlmService.GeneratedDraft generated = new StudyPlanLlmService.GeneratedDraft(
                "自测：" + day.title(),
                "围绕「" + focus + "」讲清楚：核心原理、为什么这样设计、什么场景会用、常见坑是什么。",
                kps, null, "SCENARIO", false);
        return new TaskDraft(StudyTaskType.AI_QUESTION, null, generated.title(), topic, 2,
                firstOf(kps), TrainingDimension.BASICS, toJson(generated));
    }

    /** 大纲标了 coding 但模型没给题时，给一道可手写的通用实现题 */
    private TaskDraft codingFallback(StudyPlanViews.OutlineDay day, String topic) {
        StudyPlanLlmService.GeneratedDraft generated = new StudyPlanLlmService.GeneratedDraft(
                "编码练习：" + day.title(),
                "结合「" + topic + "」写一段可运行的代码，体现当天知识点（" + String.join("、", day.kpNames())
                        + "）的核心机制，并说明复杂度与边界。",
                day.kpNames(), null, "CODING", true);
        return new TaskDraft(StudyTaskType.CODING, null, generated.title(), topic, 2,
                firstOf(day.kpNames()), TrainingDimension.CODING, toJson(generated));
    }

    // ------------------------------------------------------------------
    // 选题
    // ------------------------------------------------------------------

    private QuestionBank pickText(List<QuestionBank> pool, Set<Long> used,
                                  Map<Long, Integer> progress, List<UserKpMastery> weak,
                                  String focusKpKey, TrainingDimension focusDimension, int difficulty) {
        QuestionBank best = null;
        int bestScore = Integer.MIN_VALUE;
        for (QuestionBank question : pool) {
            if (question.getId() == null || used.contains(question.getId())) {
                continue;
            }
            int score = 0;
            Integer status = progress.get(question.getId());
            if (status != null && status == 2) {
                score += 18;
            } else if (status != null) {
                score -= 6;
            } else {
                score += 10;
            }
            if (focusKpKey != null && QuestionKpMatcher.contains(question, focusKpKey)) {
                score += 36;
            } else {
                for (int i = 0; i < weak.size() && i < 6; i++) {
                    if (QuestionKpMatcher.contains(question, weak.get(i).getKpKey())) {
                        score += 22 - i * 3;
                        break;
                    }
                }
            }
            TrainingDimension dimension = TrainingDimension.of(
                    question.getType(), question.getJudgeMode(), question.getDomain());
            if (dimension == focusDimension) {
                score += 12;
            }
            if (question.getDifficulty() != null) {
                score += Math.max(0, 4 - Math.abs(question.getDifficulty() - difficulty) * 4);
            }
            boolean better = best == null || score > bestScore
                    || (score == bestScore && question.getId() < best.getId());
            if (better) {
                best = question;
                bestScore = score;
            }
        }
        return best;
    }

    /** 主题模式：优先命中当天知识点，其次同领域，最后难度贴合 */
    private QuestionBank pickTopicText(List<QuestionBank> pool, Set<Long> used,
                                       Map<Long, Integer> progress, String topic, List<String> kpNames) {
        QuestionBank best = null;
        int bestScore = Integer.MIN_VALUE;
        String topicKey = topic == null ? "" : topic.strip().toLowerCase(Locale.ROOT);
        for (QuestionBank question : pool) {
            if (question.getId() == null || used.contains(question.getId())) {
                continue;
            }
            int score = 0;
            Integer status = progress.get(question.getId());
            if (status == null) {
                score += 10;
            } else if (status == 2) {
                score += 16;
            } else {
                score -= 4;
            }
            String domain = question.getDomain() == null ? "" : question.getDomain().toLowerCase(Locale.ROOT);
            boolean inTopic = !topicKey.isEmpty()
                    && (domain.contains(topicKey) || topicKey.contains(domain));
            if (inTopic) {
                score += 26;
            }
            for (int i = 0; i < kpNames.size() && i < 5; i++) {
                if (QuestionKpMatcher.contains(question, KnowledgePointKeys.keyOf(kpNames.get(i)))) {
                    score += 30 - i * 2;
                    break;
                }
            }
            if (question.getDifficulty() != null && question.getDifficulty() == 2) {
                score += 4;
            }
            boolean better = best == null || score > bestScore
                    || (score == bestScore && question.getId() < best.getId());
            if (better) {
                best = question;
                bestScore = score;
            }
        }
        return best;
    }

    private QuestionBank pickCoding(List<QuestionBank> pool, Set<Long> used,
                                    Map<Long, Integer> progress, int difficulty) {
        QuestionBank best = null;
        int bestScore = Integer.MIN_VALUE;
        for (QuestionBank question : pool) {
            if (question.getId() == null || used.contains(question.getId())) {
                continue;
            }
            int score = question.getHotScore() == null ? 0 : Math.min(40, question.getHotScore());
            Integer status = progress.get(question.getId());
            if (status == null) {
                score += 15;
            } else if (status == 2) {
                score += 8;
            } else {
                score -= 5;
            }
            if (question.getDifficulty() != null) {
                score += Math.max(0, 6 - Math.abs(question.getDifficulty() - difficulty) * 6);
            }
            boolean better = best == null || score > bestScore
                    || (score == bestScore && question.getId() < best.getId());
            if (better) {
                best = question;
                bestScore = score;
            }
        }
        return best;
    }

    private TaskDraft textDraft(QuestionBank question, String focusKpKey) {
        String kpName = null;
        if (focusKpKey != null && QuestionKpMatcher.contains(question, focusKpKey)) {
            kpName = question.getKpNames() == null ? null : question.getKpNames().stream()
                    .filter(name -> KnowledgePointKeys.keyOf(name).equals(focusKpKey))
                    .findFirst().orElse(null);
        }
        if (kpName == null && question.getKpNames() != null && !question.getKpNames().isEmpty()) {
            kpName = question.getKpNames().get(0);
        }
        TrainingDimension dimension = TrainingDimension.of(
                question.getType(), question.getJudgeMode(), question.getDomain());
        return new TaskDraft(StudyTaskType.QUESTION, question.getId(), question.getTitle(),
                question.getDomain(), question.getDifficulty(), kpName, dimension, null);
    }

    private List<QuestionBank> textPool() {
        return bankMapper.selectList(new QueryWrapper<QuestionBank>()
                .select("id", "title", "type", "judge_mode", "difficulty", "domain", "kp_names")
                .eq("status", 1)
                .eq("judge_mode", JudgeMode.TEXT.name())
                .orderByAsc("id")
                .last("LIMIT " + TEXT_POOL_LIMIT));
    }

    private List<QuestionBank> codingPool() {
        return bankMapper.selectList(new QueryWrapper<QuestionBank>()
                .select("id", "title", "type", "judge_mode", "difficulty", "domain", "hot_score")
                .eq("status", 1)
                .eq("judge_mode", JudgeMode.CODING.name())
                .orderByDesc("hot_score")
                .orderByAsc("id")
                .last("LIMIT 500"));
    }

    private Map<Long, Integer> progressOf(long userId) {
        Map<Long, Integer> result = new HashMap<>();
        for (UserQuestionProgress row : progressMapper.selectList(new QueryWrapper<UserQuestionProgress>()
                .select("question_id", "status")
                .eq("user_id", userId))) {
            if (row.getQuestionId() != null) {
                result.put(row.getQuestionId(), intValue(row.getStatus()));
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 画像
    // ------------------------------------------------------------------

    public int readiness(long userId) {
        Map<TrainingDimension, Integer> dimensions = masteryService.dimensionMastery(userId);
        return (int) Math.round(dimensions.values().stream()
                .mapToInt(Integer::intValue).average().orElse(50));
    }

    private List<TrainingDimension> rankedDimensions(long userId) {
        Map<TrainingDimension, Integer> dimensions = masteryService.dimensionMastery(userId);
        List<TrainingDimension> ranked = new ArrayList<>(dimensions.keySet());
        ranked.sort(Comparator.comparingInt(dimensions::get));
        if (ranked.isEmpty()) {
            ranked.add(TrainingDimension.BASICS);
        }
        return ranked;
    }

    private List<StudyPlanViews.DimensionHint> weakHints(long userId, int limit) {
        Map<TrainingDimension, Integer> dimensions = masteryService.dimensionMastery(userId);
        List<Map.Entry<TrainingDimension, Integer>> entries = new ArrayList<>(dimensions.entrySet());
        entries.sort(Map.Entry.comparingByValue());
        List<StudyPlanViews.DimensionHint> hints = new ArrayList<>();
        for (Map.Entry<TrainingDimension, Integer> entry : entries) {
            if (hints.size() >= limit) {
                break;
            }
            hints.add(new StudyPlanViews.DimensionHint(
                    entry.getKey().name(), entry.getKey().label(), entry.getValue()));
        }
        return hints;
    }

    private static int difficultyFor(int readiness) {
        int base = readiness < 50 ? 1 : readiness < 70 ? 2 : 3;
        return Math.max(1, Math.min(3, base));
    }

    private static String firstOf(List<String> values) {
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    private static int clamp(Integer value, int min, int max, int fallback) {
        if (value == null) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "null";
        }
    }

    static String weekdayOf(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return switch (day) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }

    public record TaskDraft(StudyTaskType type, Long questionId, String title, String domain,
                            Integer difficulty, String kpName, TrainingDimension dimension,
                            String generatedJson) {
    }

    public record DayDraft(LocalDate date, int dayIndex, String title,
                           TrainingDimension dimension, List<TaskDraft> tasks,
                           String kpNamesJson, String lessonJson) {
    }

    public record Draft(String title, LocalDate start, LocalDate end, int totalDays,
                        int weekDays, int dailyMinutes, Map<String, Object> strategy,
                        List<DayDraft> days) {
    }
}
