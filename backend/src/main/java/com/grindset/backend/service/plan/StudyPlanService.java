package com.grindset.backend.service.plan;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grindset.backend.common.BizException;
import com.grindset.backend.common.ErrorCode;
import com.grindset.backend.common.SnowflakeIdGenerator;
import com.grindset.backend.common.StudyTaskType;
import com.grindset.backend.common.Texts;
import com.grindset.backend.common.TrainingDimension;
import com.grindset.backend.common.constant.JudgeLanguage;
import com.grindset.backend.config.StudyPlanProperties;
import com.grindset.backend.dto.CodeRunRequest;
import com.grindset.backend.dto.CodeRunResult;
import com.grindset.backend.dto.StudyPlanRequests;
import com.grindset.backend.dto.StudyPlanViews;
import com.grindset.backend.dto.TrainingEvaluation;
import com.grindset.backend.dto.TrainingQuestionSnapshot;
import com.grindset.backend.entity.QuestionAttempt;
import com.grindset.backend.entity.StudyPlan;
import com.grindset.backend.entity.StudyPlanDay;
import com.grindset.backend.entity.StudyPlanTask;
import com.grindset.backend.mapper.QuestionAttemptMapper;
import com.grindset.backend.mapper.StudyPlanDayMapper;
import com.grindset.backend.mapper.StudyPlanMapper;
import com.grindset.backend.mapper.StudyPlanTaskMapper;
import com.grindset.backend.service.JudgeService;
import com.grindset.backend.service.training.KnowledgePointKeys;
import com.grindset.backend.service.training.MasteryService;
import com.grindset.backend.service.training.TrainingLlmService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static com.grindset.backend.common.Numbers.intValue;
import static com.grindset.backend.common.constant.InputLimits.MAX_ANSWER_LENGTH;
import static com.grindset.backend.common.constant.InputLimits.MAX_CODE_LENGTH;
import static com.grindset.backend.common.constant.StudyPlanConstants.DAY_DONE;
import static com.grindset.backend.common.constant.StudyPlanConstants.DAY_MISSED;
import static com.grindset.backend.common.constant.StudyPlanConstants.DAY_PENDING;
import static com.grindset.backend.common.constant.StudyPlanConstants.PLAN_ABANDONED;
import static com.grindset.backend.common.constant.StudyPlanConstants.PLAN_FINISHED;
import static com.grindset.backend.common.constant.StudyPlanConstants.PLAN_RUNNING;
import static com.grindset.backend.common.constant.StudyPlanConstants.TASK_DONE;
import static com.grindset.backend.common.constant.StudyPlanConstants.TASK_TODO;
import static com.grindset.backend.common.constant.TimeFormats.format;
import static com.grindset.backend.common.constant.TrainingConstants.MIN_ANSWER_LENGTH;

/**
 * 学习计划生命周期。
 *
 * <p>两种模式：TOPIC 按主题排课（讲义 + 题库题 + AI 题），WEAK 按弱项补题。
 * 完成度不靠打卡：题库题按 question_attempts 当天记录自动回写；
 * AI 题与讲义通过显式接口提交后回写。</p>
 */
@Service
public class StudyPlanService {

    private static final Logger log = LoggerFactory.getLogger(StudyPlanService.class);

    private static final int RUN_TIME_LIMIT_MS = 5000;
    private static final int RUN_MEMORY_LIMIT_MB = 256;

    private final StudyPlanMapper planMapper;
    private final StudyPlanDayMapper dayMapper;
    private final StudyPlanTaskMapper taskMapper;
    private final QuestionAttemptMapper attemptMapper;
    private final StudyPlanPlanner planner;
    private final StudyPlanLlmService llmService;
    private final TrainingLlmService trainingLlmService;
    private final MasteryService masteryService;
    private final JudgeService judgeService;
    private final StudyPlanProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    /** 同一用户同一时刻只允许一个运行/批改任务，与题库判题保持一致 */
    private final Set<Long> activeUsers = ConcurrentHashMap.newKeySet();

    public StudyPlanService(StudyPlanMapper planMapper,
                            StudyPlanDayMapper dayMapper,
                            StudyPlanTaskMapper taskMapper,
                            QuestionAttemptMapper attemptMapper,
                            StudyPlanPlanner planner,
                            StudyPlanLlmService llmService,
                            TrainingLlmService trainingLlmService,
                            MasteryService masteryService,
                            JudgeService judgeService,
                            StudyPlanProperties properties,
                            SnowflakeIdGenerator idGenerator,
                            TransactionTemplate transactionTemplate,
                            ObjectMapper objectMapper) {
        this.planMapper = planMapper;
        this.dayMapper = dayMapper;
        this.taskMapper = taskMapper;
        this.attemptMapper = attemptMapper;
        this.planner = planner;
        this.llmService = llmService;
        this.trainingLlmService = trainingLlmService;
        this.masteryService = masteryService;
        this.judgeService = judgeService;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------
    // 推荐 / 生成
    // ------------------------------------------------------------------

    public StudyPlanViews.Preview preview(long userId, StudyPlanRequests.Preview request) {
        requireEnabled();
        int minutes = clamp(request == null ? null : request.dailyMinutes(),
                properties.getMinDailyMinutes(), properties.getMaxDailyMinutes(),
                properties.getDefaultDailyMinutes());
        int weekDays = clamp(request == null ? null : request.weekDays(), 3, 7,
                properties.getDefaultWeekDays());

        if ("TOPIC".equals(planTypeOf(request == null ? null : request.planType()))) {
            String topic = requireTopic(request.topic());
            int days = clamp(request.days(), 1, properties.getTopicMaxDays(), 5);
            List<StudyPlanViews.OutlineDay> outline = llmService.outline(topic, days, minutes, userId);
            LocalDate start = LocalDate.now();
            LocalDate end = lastStudyDate(start, outline.size(), weekDays);
            int bankPerDay = Math.max(1, Math.min(4, planner.questionPerDay(minutes) - 1));

            List<String> notes = new ArrayList<>();
            notes.add("每天约 " + minutes + " 分钟：一节讲义 + " + bankPerDay
                    + " 道题库题 + 1 道 AI 题");
            notes.add("讲义按知识点拆开讲：结论、大白话解释、类比、命令示例、面试答法");
            notes.add("AI 按当天知识点现场出题并批改，题库没有的问法也能练到");
            if (outline.stream().anyMatch(StudyPlanViews.OutlineDay::coding)) {
                notes.add("标了 coding 的天会加一道可手写的编码练习");
            }
            return new StudyPlanViews.Preview(
                    "TOPIC", topic, "",
                    start.toString(), end.toString(), outline.size(),
                    minutes, weekDays,
                    bankPerDay + 1, outline.stream().anyMatch(StudyPlanViews.OutlineDay::coding) ? 1 : 0,
                    planner.readiness(userId), planner.hasProfile(userId),
                    List.of(), notes, outline);
        }

        return planner.recommend(userId,
                Texts.truncate(Texts.blankToNull(request == null ? null : request.position()), 64),
                parseDate(request == null ? null : request.targetDate()),
                request == null ? null : request.dailyMinutes(),
                request == null ? null : request.weekDays());
    }

    public StudyPlanViews.Detail create(long userId, StudyPlanRequests.Create request) {
        requireEnabled();
        expireStale(userId);
        long active = planMapper.selectCount(new QueryWrapper<StudyPlan>()
                .eq("user_id", userId)
                .eq("status", PLAN_RUNNING));
        if (active >= Math.max(1, properties.getMaxActivePlans())) {
            throw new BizException(ErrorCode.CONFLICT, "已有进行中的学习计划，先结束或放弃再新建");
        }

        LocalDate start = LocalDate.now();
        int minutes = clamp(request == null ? null : request.dailyMinutes(),
                properties.getMinDailyMinutes(), properties.getMaxDailyMinutes(),
                properties.getDefaultDailyMinutes());
        int weekDays = clamp(request == null ? null : request.weekDays(), 3, 7,
                properties.getDefaultWeekDays());
        String planType = planTypeOf(request == null ? null : request.planType());

        if ("TOPIC".equals(planType)) {
            String topic = requireTopic(request.topic());
            List<StudyPlanViews.OutlineDay> outline = validOutline(request.outline(), properties.getTopicMaxDays())
                    ? request.outline()
                    : llmService.outline(topic,
                    clamp(request.days(), 1, properties.getTopicMaxDays(), 5), minutes, userId);            Map<Integer, String> references = planner.references(topic, outline);
            Map<Integer, StudyPlanViews.Lesson> lessons =
                    llmService.lessons(topic, outline, references, userId);
            Map<Integer, List<StudyPlanPlanner.SectionPlan>> plans =
                    planner.sectionPlans(userId, topic, outline, lessons, minutes);
            Map<Integer, List<StudyPlanLlmService.GeneratedDraft>> aiQuestions =
                    llmService.questions(topic, outline, lessons, plans, userId);
            StudyPlanPlanner.Draft draft = planner.buildTopic(userId, topic, outline, lessons, plans,
                    aiQuestions, start, minutes, weekDays);
            if (draft.days().isEmpty()) {
                throw new BizException(ErrorCode.BAD_GATEWAY, "课程没有可安排的题目，请稍后再试");
            }
            StudyPlan plan = newPlan(userId, planType, topic,
                    Texts.blankToNull(request == null ? null : request.position()),
                    Texts.blankToNull(request == null ? null : request.company()),
                    null, draft, minutes, weekDays, Boolean.TRUE.equals(request.recommended()));
            Long planId = transactionTemplate.execute(status -> {
                planMapper.insert(plan);
                persistDays(plan, draft, Map.of());
                return plan.getId();
            });
            if (planId == null) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "学习计划创建失败");
            }
            return detail(userId, planId);
        }

        LocalDate end = parseDate(request == null ? null : request.targetDate());
        if (end == null) {
            int days = planner.recommendedDays(planner.readiness(userId), planner.hasProfile(userId));
            end = start.plusDays(days - 1L);
        } else {
            end = end.minusDays(1);
            if (end.isBefore(start)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "面试日期至少要排到明天之后");
            }
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > properties.getMaxDays()) {
            end = start.plusDays(properties.getMaxDays() - 1L);
        }
        StudyPlanPlanner.Draft draft = planner.build(userId,
                Texts.truncate(Texts.blankToNull(request == null ? null : request.position()), 64),
                Texts.truncate(Texts.blankToNull(request == null ? null : request.company()), 64),
                start, end, minutes, weekDays, null);
        if (draft.days().isEmpty()) {
            throw new BizException(ErrorCode.BAD_GATEWAY, "题库暂时没有可安排的题目，请稍后再试");
        }
        Map<Integer, String> reasons = llmService.reasons(draft, userId);
        StudyPlan plan = newPlan(userId, "WEAK", null,
                Texts.blankToNull(request == null ? null : request.position()),
                Texts.blankToNull(request == null ? null : request.company()),
                request == null ? null : parseDate(request.targetDate()),
                draft, minutes, weekDays, Boolean.TRUE.equals(request.recommended()));
        Long planId = transactionTemplate.execute(status -> {
            planMapper.insert(plan);
            persistDays(plan, draft, reasons);
            return plan.getId();
        });
        if (planId == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "学习计划创建失败");
        }
        return detail(userId, planId);
    }

    public StudyPlanViews.Detail current(long userId) {
        requireEnabled();
        expireStale(userId);
        // 取最近一份未放弃的计划：已结束的计划也返回，前端展示结果而不是直接消失
        StudyPlan plan = planMapper.selectOne(new QueryWrapper<StudyPlan>()
                .eq("user_id", userId)
                .ne("status", PLAN_ABANDONED)
                .orderByDesc("created_at")
                .last("LIMIT 1"));
        if (plan == null) {
            return null;
        }
        sync(plan);
        return view(plan);
    }

    public StudyPlanViews.Detail detail(long userId, long planId) {
        StudyPlan plan = requirePlan(userId, planId);
        sync(plan);
        return view(plan);
    }

    // ------------------------------------------------------------------
    // 作答 / 完成
    // ------------------------------------------------------------------

    /** AI 出的题：问答提交文字、编程提交代码，AI 批改后自动完成 */
    public StudyPlanViews.Detail answerTask(long userId, long planId, long taskId,
                                            String answer, String language) {
        requireEnabled();
        StudyPlan plan = requirePlan(userId, planId);
        StudyPlanTask task = requireTask(userId, planId, taskId);
        if (intValue(plan.getStatus()) != PLAN_RUNNING) {
            throw new BizException(ErrorCode.CONFLICT, "这个学习计划已经结束了");
        }
        if (intValue(task.getStatus()) == TASK_DONE) {
            return view(plan);
        }
        if (task.getQuestionId() != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "这道题请到题库页面作答");
        }
        if (StudyTaskType.from(task.getTaskType()) == StudyTaskType.CODING) {
            return gradeCoding(userId, plan, task, answer, language);
        }

        String text = answer == null ? "" : answer.strip();
        if (text.length() < MIN_ANSWER_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "再想想，至少写 " + MIN_ANSWER_LENGTH + " 个字");
        }
        if (text.length() > MAX_ANSWER_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "回答不能超过 " + MAX_ANSWER_LENGTH + " 字");
        }
        StudyPlanViews.Generated generated = requireGenerated(task);

        TrainingQuestionSnapshot snapshot = new TrainingQuestionSnapshot(
                task.getTitle(), generated.content(),
                generated.keyPoints() == null ? List.of() : generated.keyPoints(),
                generated.referenceAnswer(), task.getDifficulty());
        TrainingEvaluation evaluation = trainingLlmService.evaluate(snapshot, text, userId, taskId);
        String suggestion = evaluation.improvements() == null || evaluation.improvements().isEmpty()
                ? null : evaluation.improvements().get(0);

        task.setAnswerText(text);
        task.setScore(evaluation.score());
        task.setComment(Texts.truncate(evaluation.summary(), 500));
        task.setMissedPoints(toJson(evaluation.missedPoints()));
        task.setFeedbackJson(toJson(new StudyPlanViews.TaskFeedback(
                evaluation.hitPoints(),
                evaluation.missedPoints(),
                Texts.truncate(suggestion, 300),
                evaluation.referenceAnswer(),
                evaluation.detailedFeedback(),
                evaluation.improvements(),
                null, null, null, null, null)));
        task.setStatus(TASK_DONE);
        task.setFinishedAt(LocalDateTime.now());
        taskMapper.updateById(task);

        observeMastery(userId, planId, task, evaluation.score());
        sync(plan);
        return view(plan);
    }

    /** 计划里的编码练习：先自由运行，再让 AI 看代码与控制台输出点评 */
    private StudyPlanViews.Detail gradeCoding(long userId, StudyPlan plan, StudyPlanTask task,
                                              String code, String language) {
        String source = code == null ? "" : code;
        if (source.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先写代码再提交");
        }
        if (source.length() > MAX_CODE_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "代码不能超过 " + MAX_CODE_LENGTH + " 字符");
        }
        JudgeLanguage lang = language == null ? null
                : JudgeService.parse(language);
        if (lang == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "暂时只支持 Java 和 Python");
        }
        StudyPlanViews.Generated generated = requireGenerated(task);

        if (!activeUsers.add(userId)) {
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "上一次运行还没结束，请稍候");
        }
        try {
            JudgeService.FreeRunOutcome outcome = judgeService.runFree(lang, source,
                    RUN_TIME_LIMIT_MS, RUN_MEMORY_LIMIT_MB);
            StudyPlanLlmService.CodeReview review = llmService.codeReview(
                    task.getTitle(), generated.content(), lang.name(), source,
                    outcome.status().name(), outcome.stdout(), outcome.stderr(),
                    outcome.exitCode(), userId, task.getId());

            task.setAnswerText(source);
            task.setScore(review.score());
            task.setComment(Texts.truncate(review.comment(), 500));
            task.setMissedPoints(toJson(review.missedPoints()));
            task.setFeedbackJson(toJson(new StudyPlanViews.TaskFeedback(
                    review.hitPoints(),
                    review.missedPoints(),
                    review.suggestion(),
                    null, null, List.of(),
                    outcome.status().name(),
                    Texts.truncate(outcome.stdout(), 4000),
                    Texts.truncate(outcome.stderr(), 4000),
                    outcome.exitCode(),
                    outcome.runtimeMs())));
            task.setStatus(TASK_DONE);
            task.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(task);

            observeMastery(userId, plan.getId(), task, review.score());
            sync(plan);
            return view(plan);
        } finally {
            activeUsers.remove(userId);
        }
    }

    /** 计划内的编码练习自由运行：只回控制台输出，不写点评 */
    public CodeRunResult runTaskCode(long userId, long planId, long taskId, CodeRunRequest request) {
        requireEnabled();
        requirePlan(userId, planId);
        StudyPlanTask task = requireTask(userId, planId, taskId);
        if (StudyTaskType.from(task.getTaskType()) != StudyTaskType.CODING || task.getQuestionId() != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "这道题不支持在线运行");
        }
        String code = request == null || request.code() == null ? "" : request.code();
        if (code.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先写代码再运行");
        }
        if (code.length() > MAX_CODE_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "代码不能超过 " + MAX_CODE_LENGTH + " 字符");
        }
        JudgeLanguage language = request == null ? null
                : JudgeService.parse(request.language());
        if (language == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "暂时只支持 Java 和 Python");
        }
        if (!activeUsers.add(userId)) {
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "上一次运行还没结束，请稍候");
        }
        try {
            JudgeService.FreeRunOutcome outcome = judgeService.runFree(language, code,
                    RUN_TIME_LIMIT_MS, RUN_MEMORY_LIMIT_MB);
            return new CodeRunResult(outcome.status().name(), outcome.stdout(), outcome.stderr(),
                    outcome.exitCode(), outcome.runtimeMs());
        } finally {
            activeUsers.remove(userId);
        }
    }

    /** 讲义是阅读类任务，无法自动判定，由用户点完成 */
    public StudyPlanViews.Detail completeTask(long userId, long planId, long taskId) {
        requireEnabled();
        StudyPlan plan = requirePlan(userId, planId);
        StudyPlanTask task = requireTask(userId, planId, taskId);
        if (StudyTaskType.from(task.getTaskType()) != StudyTaskType.LESSON) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只有讲义可以手动标记完成");
        }
        if (intValue(task.getStatus()) != TASK_DONE) {
            task.setStatus(TASK_DONE);
            task.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(task);
        }
        sync(plan);
        return view(plan);
    }

    /** 按最近完成率重排今天及以后的安排（仅弱项模式） */
    public StudyPlanViews.Detail rebalance(long userId, long planId) {
        requireEnabled();
        StudyPlan plan = requirePlan(userId, planId);
        if ("TOPIC".equals(plan.getPlanType())) {
            throw new BizException(ErrorCode.CONFLICT, "主题课程请调整天数后新建一份");
        }
        if (intValue(plan.getStatus()) != PLAN_RUNNING) {
            throw new BizException(ErrorCode.CONFLICT, "这个计划已经结束了");
        }
        LocalDate today = LocalDate.now();
        if (plan.getEndDate() == null || plan.getEndDate().isBefore(today)) {
            throw new BizException(ErrorCode.CONFLICT, "计划已经到期，重新建一份更合适");
        }
        List<StudyPlanTask> past = taskMapper.selectList(new QueryWrapper<StudyPlanTask>()
                .eq("plan_id", planId)
                .lt("plan_date", today));
        long pastDone = past.stream().filter(task -> intValue(task.getStatus()) == TASK_DONE).count();
        double rate = past.isEmpty() ? 1 : (double) pastDone / past.size();
        int questionCount = planner.questionPerDay(intValue(plan.getDailyMinutes()));
        if (rate < 0.6) {
            questionCount = Math.max(1, questionCount - 1);
        }

        StudyPlanPlanner.Draft draft = planner.build(userId, plan.getGoalPosition(), plan.getGoalCompany(),
                today, plan.getEndDate(), intValue(plan.getDailyMinutes()), intValue(plan.getWeekDays()),
                questionCount);
        Map<Integer, String> reasons = llmService.reasons(draft, userId);
        final int finalQuestionCount = questionCount;

        transactionTemplate.executeWithoutResult(status -> {
            taskMapper.delete(new QueryWrapper<StudyPlanTask>()
                    .eq("plan_id", planId)
                    .ge("plan_date", today));
            dayMapper.delete(new QueryWrapper<StudyPlanDay>()
                    .eq("plan_id", planId)
                    .ge("plan_date", today));
            persistDays(plan, draft, reasons);

            List<StudyPlanTask> all = taskMapper.selectList(new QueryWrapper<StudyPlanTask>()
                    .eq("plan_id", planId));
            StudyPlan patch = new StudyPlan();
            patch.setId(planId);
            patch.setTaskTotal(all.size());
            patch.setTaskDone((int) all.stream()
                    .filter(task -> intValue(task.getStatus()) == TASK_DONE).count());
            patch.setStudyDays(Math.toIntExact(dayMapper.selectCount(new QueryWrapper<StudyPlanDay>()
                    .eq("plan_id", planId))));
            planMapper.updateById(patch);
            log.info("学习计划重排 planId={} questionPerDay={} pastRate={}",
                    planId, finalQuestionCount, rate);
        });
        return detail(userId, planId);
    }

    public void abandon(long userId, long planId) {
        StudyPlan plan = requirePlan(userId, planId);
        if (intValue(plan.getStatus()) == PLAN_FINISHED) {
            throw new BizException(ErrorCode.CONFLICT, "已结束的计划不能放弃");
        }
        StudyPlan patch = new StudyPlan();
        patch.setId(planId);
        patch.setStatus(PLAN_ABANDONED);
        planMapper.updateById(patch);
    }

    // ------------------------------------------------------------------
    // 落库
    // ------------------------------------------------------------------

    private StudyPlan newPlan(long userId, String planType, String topic,
                              String position, String company, LocalDate targetDate,
                              StudyPlanPlanner.Draft draft, int minutes, int weekDays,
                              boolean recommended) {
        StudyPlan plan = new StudyPlan();
        plan.setId(idGenerator.nextId());
        plan.setUserId(userId);
        plan.setTitle(draft.title());
        plan.setPlanType(planType);
        plan.setTopic(topic);
        plan.setGoalPosition(Texts.truncate(position, 64));
        plan.setGoalCompany(Texts.truncate(company, 64));
        plan.setTargetDate(targetDate);
        plan.setStartDate(draft.start());
        plan.setEndDate(draft.end());
        plan.setTotalDays(draft.totalDays());
        plan.setStudyDays(draft.days().size());
        plan.setDailyMinutes(minutes);
        plan.setWeekDays(weekDays);
        plan.setTaskTotal(0);
        plan.setTaskDone(0);
        plan.setStatus(PLAN_RUNNING);
        plan.setSource(recommended ? "RECOMMEND" : "CUSTOM");
        plan.setStrategyJson(toJson(draft.strategy()));
        plan.setCreatedAt(LocalDateTime.now());
        return plan;
    }

    private void persistDays(StudyPlan plan, StudyPlanPlanner.Draft draft, Map<Integer, String> reasons) {
        int taskTotal = 0;
        for (StudyPlanPlanner.DayDraft dayDraft : draft.days()) {
            StudyPlanDay day = new StudyPlanDay();
            day.setId(idGenerator.nextId());
            day.setPlanId(plan.getId());
            day.setUserId(plan.getUserId());
            day.setPlanDate(dayDraft.date());
            day.setDayIndex(dayDraft.dayIndex());
            day.setTitle(dayDraft.title());
            day.setKpNames(dayDraft.kpNamesJson());
            day.setFocusDimension(dayDraft.dimension().name());
            day.setReason(reasons.get(dayDraft.dayIndex()));
            day.setLessonJson(dayDraft.lessonJson());
            day.setTaskCount(dayDraft.tasks().size());
            day.setDoneCount(0);
            day.setStatus(DAY_PENDING);
            day.setCreatedAt(LocalDateTime.now());
            dayMapper.insert(day);

            int seq = 1;
            for (StudyPlanPlanner.TaskDraft taskDraft : dayDraft.tasks()) {
                StudyPlanTask task = new StudyPlanTask();
                task.setId(idGenerator.nextId());
                task.setPlanId(plan.getId());
                task.setDayId(day.getId());
                task.setUserId(plan.getUserId());
                task.setPlanDate(dayDraft.date());
                task.setSeq(seq++);
                task.setTaskType(taskDraft.type().name());
                task.setQuestionId(taskDraft.questionId());
                task.setGeneratedJson(taskDraft.generatedJson());
                task.setTitle(Texts.truncate(taskDraft.title(), 200));
                task.setDomain(Texts.truncate(taskDraft.domain(), 32));
                task.setDifficulty(taskDraft.difficulty());
                task.setKpName(Texts.truncate(taskDraft.kpName(), 80));
                task.setDimension(taskDraft.dimension().name());
                task.setStatus(TASK_TODO);
                task.setCreatedAt(LocalDateTime.now());
                taskMapper.insert(task);
                taskTotal++;
            }
        }
        StudyPlan patch = new StudyPlan();
        patch.setId(plan.getId());
        patch.setTaskTotal(taskTotal);
        planMapper.updateById(patch);
        plan.setTaskTotal(taskTotal);
    }

    // ------------------------------------------------------------------
    // 完成回写
    // ------------------------------------------------------------------

    private void sync(StudyPlan plan) {
        List<StudyPlanDay> days = dayMapper.selectList(new QueryWrapper<StudyPlanDay>()
                .eq("plan_id", plan.getId())
                .orderByAsc("plan_date"));
        if (days.isEmpty()) {
            return;
        }
        List<StudyPlanTask> tasks = taskMapper.selectList(new QueryWrapper<StudyPlanTask>()
                .eq("plan_id", plan.getId())
                .orderByAsc("plan_date")
                .orderByAsc("seq"));

        LocalDate today = LocalDate.now();
        List<StudyPlanTask> pending = tasks.stream()
                .filter(task -> intValue(task.getStatus()) == TASK_TODO)
                .filter(task -> task.getQuestionId() != null)
                .filter(task -> task.getPlanDate() != null && !task.getPlanDate().isAfter(today))
                .toList();
        if (!pending.isEmpty()) {
            Map<Long, LocalDateTime> attempts = attemptsSince(plan.getUserId(),
                    pending.stream().map(StudyPlanTask::getQuestionId).filter(Objects::nonNull).toList(),
                    plan.getStartDate(), today);
            boolean changed = false;
            for (StudyPlanTask task : pending) {
                LocalDateTime answeredAt = attempts.get(task.getQuestionId());
                if (answeredAt != null && task.getPlanDate().equals(answeredAt.toLocalDate())) {
                    task.setStatus(TASK_DONE);
                    task.setFinishedAt(answeredAt);
                    taskMapper.updateById(task);
                    changed = true;
                }
            }
            if (changed) {
                tasks = taskMapper.selectList(new QueryWrapper<StudyPlanTask>()
                        .eq("plan_id", plan.getId())
                        .orderByAsc("plan_date")
                        .orderByAsc("seq"));
            }
        }

        Map<Long, List<StudyPlanTask>> byDay = new HashMap<>();
        for (StudyPlanTask task : tasks) {
            byDay.computeIfAbsent(task.getDayId(), key -> new ArrayList<>()).add(task);
        }
        for (StudyPlanDay day : days) {
            List<StudyPlanTask> dayTasks = byDay.getOrDefault(day.getId(), List.of());
            int done = (int) dayTasks.stream()
                    .filter(task -> intValue(task.getStatus()) == TASK_DONE).count();
            int status = done >= dayTasks.size() && !dayTasks.isEmpty() ? DAY_DONE
                    : day.getPlanDate().isBefore(today) ? DAY_MISSED : DAY_PENDING;
            if (intValue(day.getDoneCount()) != done || intValue(day.getStatus()) != status) {
                day.setDoneCount(done);
                day.setStatus(status);
                dayMapper.updateById(day);
            }
        }

        int done = (int) tasks.stream().filter(task -> intValue(task.getStatus()) == TASK_DONE).count();
        int finished = done >= tasks.size() || today.isAfter(plan.getEndDate()) ? PLAN_FINISHED : PLAN_RUNNING;
        if (intValue(plan.getTaskTotal()) != tasks.size()
                || intValue(plan.getTaskDone()) != done
                || intValue(plan.getStatus()) != finished) {
            StudyPlan patch = new StudyPlan();
            patch.setId(plan.getId());
            patch.setTaskTotal(tasks.size());
            patch.setTaskDone(done);
            patch.setStatus(finished);
            planMapper.updateById(patch);
            plan.setTaskTotal(tasks.size());
            plan.setTaskDone(done);
            plan.setStatus(finished);
        }
    }

    /** 计划区间内每道题最近一次作答时间 */
    private Map<Long, LocalDateTime> attemptsSince(long userId, List<Long> questionIds,
                                                   LocalDate from, LocalDate to) {
        if (questionIds.isEmpty() || from == null) {
            return Map.of();
        }
        Map<Long, LocalDateTime> result = new LinkedHashMap<>();
        List<QuestionAttempt> rows = attemptMapper.selectList(new QueryWrapper<QuestionAttempt>()
                .select("question_id", "created_at")
                .eq("user_id", userId)
                .in("question_id", questionIds)
                .ge("created_at", from.atStartOfDay())
                .lt("created_at", to.plusDays(1).atStartOfDay()));
        for (QuestionAttempt row : rows) {
            if (row.getQuestionId() == null || row.getCreatedAt() == null) {
                continue;
            }
            result.put(row.getQuestionId(), row.getCreatedAt());
        }
        return result;
    }

    private void observeMastery(long userId, long planId, StudyPlanTask task, int score) {
        String kpName = Texts.blankToNull(task.getKpName());
        if (kpName == null) {
            return;
        }
        try {
            masteryService.observeTraining(userId, planId, task.getId(),
                    KnowledgePointKeys.keyOf(kpName), kpName, task.getDimension(), score, false);
        } catch (Exception e) {
            log.warn("学习计划作答回写掌握度失败 taskId={} reason={}", task.getId(), e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // 出参组装
    // ------------------------------------------------------------------

    private StudyPlanViews.Detail view(StudyPlan plan) {
        LocalDate today = LocalDate.now();
        List<StudyPlanDay> days = dayMapper.selectList(new QueryWrapper<StudyPlanDay>()
                .eq("plan_id", plan.getId())
                .orderByAsc("plan_date"));
        List<StudyPlanTask> tasks = taskMapper.selectList(new QueryWrapper<StudyPlanTask>()
                .eq("plan_id", plan.getId())
                .orderByAsc("plan_date")
                .orderByAsc("seq"));
        Map<Long, List<StudyPlanTask>> byDay = new HashMap<>();
        for (StudyPlanTask task : tasks) {
            byDay.computeIfAbsent(task.getDayId(), key -> new ArrayList<>()).add(task);
        }

        List<StudyPlanViews.Day> dayViews = new ArrayList<>(days.size());
        int todayDone = 0;
        int todayTotal = 0;
        int streak = 0;
        boolean counting = true;
        for (int i = days.size() - 1; i >= 0; i--) {
            StudyPlanDay day = days.get(i);
            if (counting && !day.getPlanDate().isAfter(today)) {
                if (day.getPlanDate().isEqual(today) && intValue(day.getStatus()) != DAY_DONE) {
                    // 今天还没做完不算断，从昨天开始数
                } else if (intValue(day.getStatus()) == DAY_DONE) {
                    streak++;
                } else {
                    counting = false;
                }
            }
            List<StudyPlanViews.Task> taskViews = new ArrayList<>();
            for (StudyPlanTask task : byDay.getOrDefault(day.getId(), List.of())) {
                taskViews.add(toTaskView(task));
            }
            boolean isToday = day.getPlanDate().isEqual(today);
            if (isToday) {
                todayDone = intValue(day.getDoneCount());
                todayTotal = taskViews.size();
            }
            dayViews.add(new StudyPlanViews.Day(
                    String.valueOf(day.getId()),
                    intValue(day.getDayIndex()),
                    day.getPlanDate().toString(),
                    StudyPlanPlanner.weekdayOf(day.getPlanDate()),
                    day.getTitle(),
                    parseStringList(day.getKpNames()),
                    parseLesson(day.getLessonJson()),
                    day.getFocusDimension(),
                    TrainingDimension.from(day.getFocusDimension()).label(),
                    day.getReason(),
                    taskViews.size(),
                    intValue(day.getDoneCount()),
                    intValue(day.getStatus()),
                    isToday,
                    intValue(day.getStatus()) == DAY_MISSED,
                    taskViews));
        }
        dayViews.sort((left, right) -> left.date().compareTo(right.date()));

        int daysToTarget = plan.getTargetDate() == null ? 0
                : (int) Math.max(0, ChronoUnit.DAYS.between(today, plan.getTargetDate()));
        boolean hasToday = dayViews.stream().anyMatch(StudyPlanViews.Day::today);
        return new StudyPlanViews.Detail(
                String.valueOf(plan.getId()),
                plan.getTitle(),
                plan.getPlanType() == null ? "WEAK" : plan.getPlanType(),
                plan.getTopic(),
                plan.getGoalPosition(),
                plan.getGoalCompany(),
                plan.getTargetDate() == null ? null : plan.getTargetDate().toString(),
                plan.getStartDate() == null ? null : plan.getStartDate().toString(),
                plan.getEndDate() == null ? null : plan.getEndDate().toString(),
                intValue(plan.getTotalDays()),
                intValue(plan.getStudyDays()),
                intValue(plan.getDailyMinutes()),
                intValue(plan.getWeekDays()),
                intValue(plan.getStatus()),
                intValue(plan.getTaskTotal()),
                intValue(plan.getTaskDone()),
                todayDone,
                todayTotal,
                streak,
                daysToTarget,
                hasToday,
                dayViews);
    }

    private StudyPlanViews.Task toTaskView(StudyPlanTask task) {
        StudyTaskType type = StudyTaskType.from(task.getTaskType());
        TrainingDimension dimension = TrainingDimension.from(task.getDimension());
        return new StudyPlanViews.Task(
                String.valueOf(task.getId()),
                intValue(task.getSeq()),
                type.name(),
                type.label(),
                task.getQuestionId() == null ? null : String.valueOf(task.getQuestionId()),
                task.getTitle(),
                task.getDomain(),
                task.getDifficulty(),
                task.getKpName(),
                dimension.name(),
                dimension.label(),
                intValue(task.getStatus()) == TASK_DONE,
                format(task.getFinishedAt()),
                task.getAnswerText(),
                parseGenerated(task.getGeneratedJson()),
                task.getScore(),
                task.getComment(),
                parseStringList(task.getMissedPoints()),
                parseFeedback(task.getFeedbackJson()));
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    private StudyPlan requirePlan(long userId, long planId) {
        StudyPlan plan = planMapper.selectById(planId);
        if (plan == null || plan.getUserId() == null || plan.getUserId() != userId) {
            throw new BizException(ErrorCode.NOT_FOUND, "学习计划不存在");
        }
        return plan;
    }

    private StudyPlanTask requireTask(long userId, long planId, long taskId) {
        StudyPlanTask task = taskMapper.selectById(taskId);
        if (task == null || task.getUserId() == null || task.getUserId() != userId
                || task.getPlanId() == null || task.getPlanId() != planId) {
            throw new BizException(ErrorCode.NOT_FOUND, "学习任务不存在");
        }
        return task;
    }

    private void expireStale(long userId) {
        StudyPlan patch = new StudyPlan();
        patch.setStatus(PLAN_FINISHED);
        planMapper.update(patch, new QueryWrapper<StudyPlan>()
                .eq("user_id", userId)
                .eq("status", PLAN_RUNNING)
                .lt("end_date", LocalDate.now()));
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.NOT_FOUND, "学习计划暂未开放");
        }
    }

    private static String planTypeOf(String raw) {
        return "TOPIC".equalsIgnoreCase(Texts.blankToNull(raw)) ? "TOPIC" : "WEAK";
    }

    private static String requireTopic(String raw) {
        String topic = Texts.blankToNull(raw);
        if (topic == null || topic.length() < 2) {
            throw new BizException(ErrorCode.BAD_REQUEST, "想学什么？至少写两个字，比如 Redis");
        }
        return Texts.truncate(topic, 64);
    }

    private static boolean validOutline(List<StudyPlanViews.OutlineDay> outline, int maxDays) {
        if (outline == null || outline.isEmpty() || outline.size() > maxDays) {
            return false;
        }
        return outline.stream().allMatch(day -> day != null
                && Texts.blankToNull(day.title()) != null
                && day.kpNames() != null && !day.kpNames().isEmpty());
    }

    /** 按每周学习天数，算出排满 count 个学习日后的最后一天 */
    private static LocalDate lastStudyDate(LocalDate start, int count, int weekDays) {
        int seen = 0;
        int offset = 0;
        while (seen < Math.max(1, count) && offset < 7 * count + 7) {
            if (offset % 7 < weekDays) {
                seen++;
            }
            if (seen >= count) {
                break;
            }
            offset++;
        }
        return start.plusDays(offset);
    }

    private static int clamp(Integer value, int min, int max, int fallback) {
        if (value == null) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static LocalDate parseDate(String raw) {
        String value = Texts.blankToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "日期格式应为 yyyy-MM-dd");
        }
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (JsonProcessingException e) {
            return Collections.emptyList();
        }
    }

    private StudyPlanViews.Lesson parseLesson(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return null;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode node = objectMapper.readTree(json);
            if (node == null || node.isNull()) {
                return null;
            }
            if (node.has("sections") || node.has("intro")) {
                return objectMapper.treeToValue(node, StudyPlanViews.Lesson.class);
            }
            // 旧版讲义：overview + keyPoints + pitfalls + interviewAngles
            String overview = node.path("overview").asText(null);
            List<String> keyPoints = readStringList(node.get("keyPoints"));
            List<String> pitfalls = readStringList(node.get("pitfalls"));
            List<String> angles = readStringList(node.get("interviewAngles"));
            if (overview == null && keyPoints.isEmpty()) {
                return null;
            }
            List<StudyPlanViews.LessonSection> sections = new ArrayList<>();
            if (overview != null) {
                sections.add(new StudyPlanViews.LessonSection(
                        "当天要点", null, overview, null, null,
                        String.join("；", pitfalls), String.join("；", angles)));
            }
            return new StudyPlanViews.Lesson(overview, sections, keyPoints);
        } catch (Exception e) {
            log.warn("讲义解析失败", e);
            return null;
        }
    }

    private List<String> readStringList(com.fasterxml.jackson.databind.JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        node.forEach(item -> {
            if (item != null && !item.isNull() && !item.asText("").isBlank()) {
                values.add(item.asText());
            }
        });
        return values;
    }

    private StudyPlanViews.Generated parseGenerated(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, StudyPlanViews.Generated.class);
        } catch (JsonProcessingException e) {
            log.warn("AI 题解析失败", e);
            return null;
        }
    }

    private StudyPlanViews.Generated requireGenerated(StudyPlanTask task) {
        StudyPlanViews.Generated generated = parseGenerated(task.getGeneratedJson());
        if (generated == null || generated.content() == null) {
            throw new BizException(ErrorCode.CONFLICT, "题目内容缺失，请重新生成计划");
        }
        return generated;
    }

    private StudyPlanViews.TaskFeedback parseFeedback(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, StudyPlanViews.TaskFeedback.class);
        } catch (JsonProcessingException e) {
            log.warn("批改结果解析失败", e);
            return null;
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("学习计划快照序列化失败", e);
            return "null";
        }
    }
}
