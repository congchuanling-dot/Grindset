package com.grindset.backend.controller;

import com.grindset.backend.dto.ApiResponse;
import com.grindset.backend.dto.CodeRunRequest;
import com.grindset.backend.dto.CodeRunResult;
import com.grindset.backend.dto.StudyPlanRequests;
import com.grindset.backend.dto.StudyPlanViews;
import com.grindset.backend.security.CurrentUser;
import com.grindset.backend.security.LoginUser;
import com.grindset.backend.service.plan.StudyPlanService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学习计划接口。
 * POST /api/study-plans/preview         创建前看系统推荐（弱项周期 / 主题课程大纲）
 * POST /api/study-plans                 生成计划
 * GET  /api/study-plans/current         当前进行中的计划（今日 + 全部日程）
 * GET  /api/study-plans/{id}            计划详情
 * POST /api/study-plans/{id}/tasks/{taskId}/answer    AI 题作答并由 AI 批改
 * POST /api/study-plans/{id}/tasks/{taskId}/complete  讲义标记完成
 * POST /api/study-plans/{id}/rebalance  按完成率重排今天及以后（仅弱项模式）
 * DELETE /api/study-plans/{id}          放弃计划
 */
@RestController
@RequestMapping("/api/study-plans")
public class StudyPlanController {

    private final StudyPlanService studyPlanService;

    public StudyPlanController(StudyPlanService studyPlanService) {
        this.studyPlanService = studyPlanService;
    }

    @PostMapping("/preview")
    public ApiResponse<StudyPlanViews.Preview> preview(
            @AuthenticationPrincipal LoginUser loginUser,
            @RequestBody(required = false) StudyPlanRequests.Preview request) {
        return ApiResponse.ok(studyPlanService.preview(CurrentUser.requireId(loginUser), request));
    }

    @PostMapping
    public ApiResponse<StudyPlanViews.Detail> create(
            @AuthenticationPrincipal LoginUser loginUser,
            @RequestBody(required = false) StudyPlanRequests.Create request) {
        return ApiResponse.ok(studyPlanService.create(CurrentUser.requireId(loginUser), request));
    }

    @GetMapping("/current")
    public ApiResponse<StudyPlanViews.Detail> current(@AuthenticationPrincipal LoginUser loginUser) {
        return ApiResponse.ok(studyPlanService.current(CurrentUser.requireId(loginUser)));
    }

    @GetMapping("/{id}")
    public ApiResponse<StudyPlanViews.Detail> detail(@AuthenticationPrincipal LoginUser loginUser,
                                                     @PathVariable long id) {
        return ApiResponse.ok(studyPlanService.detail(CurrentUser.requireId(loginUser), id));
    }

    @PostMapping("/{id}/rebalance")
    public ApiResponse<StudyPlanViews.Detail> rebalance(@AuthenticationPrincipal LoginUser loginUser,
                                                        @PathVariable long id) {
        return ApiResponse.ok(studyPlanService.rebalance(CurrentUser.requireId(loginUser), id));
    }

    @PostMapping("/{id}/tasks/{taskId}/answer")
    public ApiResponse<StudyPlanViews.Detail> answer(@AuthenticationPrincipal LoginUser loginUser,
                                                     @PathVariable long id,
                                                     @PathVariable long taskId,
                                                     @RequestBody(required = false) StudyPlanRequests.Answer request) {
        return ApiResponse.ok(studyPlanService.answerTask(CurrentUser.requireId(loginUser), id, taskId,
                request == null ? null : request.answer(),
                request == null ? null : request.language()));
    }

    @PostMapping("/{id}/tasks/{taskId}/run")
    public ApiResponse<CodeRunResult> run(@AuthenticationPrincipal LoginUser loginUser,
                                          @PathVariable long id,
                                          @PathVariable long taskId,
                                          @RequestBody(required = false) CodeRunRequest request) {
        return ApiResponse.ok(studyPlanService.runTaskCode(CurrentUser.requireId(loginUser), id, taskId, request));
    }

    @PostMapping("/{id}/tasks/{taskId}/complete")
    public ApiResponse<StudyPlanViews.Detail> complete(@AuthenticationPrincipal LoginUser loginUser,
                                                       @PathVariable long id,
                                                       @PathVariable long taskId) {
        return ApiResponse.ok(studyPlanService.completeTask(CurrentUser.requireId(loginUser), id, taskId));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> abandon(@AuthenticationPrincipal LoginUser loginUser,
                                     @PathVariable long id) {
        studyPlanService.abandon(CurrentUser.requireId(loginUser), id);
        return ApiResponse.ok(null);
    }
}
