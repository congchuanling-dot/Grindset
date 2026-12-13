package com.grindset.backend.controller;

import com.grindset.backend.common.AdminGuard;
import com.grindset.backend.dedup.InterviewDedupBackfillService;
import com.grindset.backend.dedup.InterviewDedupPolicyService;
import com.grindset.backend.dedup.InterviewDedupService;
import com.grindset.backend.dto.ApiResponse;
import com.grindset.backend.dto.DedupBackfillResult;
import com.grindset.backend.dto.DedupMetrics;
import com.grindset.backend.dto.DedupPolicyRequest;
import com.grindset.backend.dto.DedupPolicyView;
import com.grindset.backend.dto.DedupTraceView;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 面试出题去重管理接口（需要 X-Admin-Token）。
 */
@RestController
@RequestMapping("/api/admin/interviews/dedup")
public class AdminInterviewDedupController {

    private final AdminGuard guard;
    private final InterviewDedupService dedupService;
    private final InterviewDedupPolicyService policyService;
    private final InterviewDedupBackfillService backfillService;

    public AdminInterviewDedupController(AdminGuard guard,
                                         InterviewDedupService dedupService,
                                         InterviewDedupPolicyService policyService,
                                         InterviewDedupBackfillService backfillService) {
        this.guard = guard;
        this.dedupService = dedupService;
        this.policyService = policyService;
        this.backfillService = backfillService;
    }

    @GetMapping("/traces")
    public ApiResponse<List<DedupTraceView>> traces(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Long userId,
            @RequestParam(defaultValue = "50") int limit) {
        guard.check(token);
        return ApiResponse.ok(dedupService.traces(sessionId, userId, limit));
    }

    @GetMapping("/metrics")
    public ApiResponse<DedupMetrics> metrics(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        guard.check(token);
        return ApiResponse.ok(dedupService.metrics(from, to));
    }

    @GetMapping("/policies")
    public ApiResponse<List<DedupPolicyView>> policies(
            @RequestHeader(name = "X-Admin-Token", required = false) String token) {
        guard.check(token);
        return ApiResponse.ok(policyService.list());
    }

    @PostMapping("/policies")
    public ApiResponse<DedupPolicyView> createPolicy(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @RequestBody DedupPolicyRequest request) {
        guard.check(token);
        return ApiResponse.ok(policyService.create(request));
    }

    @PutMapping("/policies/{id}")
    public ApiResponse<DedupPolicyView> updatePolicy(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @PathVariable long id,
            @RequestBody DedupPolicyRequest request) {
        guard.check(token);
        return ApiResponse.ok(policyService.update(id, request));
    }

    @PostMapping("/reindex")
    public ApiResponse<DedupBackfillResult> reindex(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) Long userId,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "false") boolean force) {
        guard.check(token);
        return ApiResponse.ok(backfillService.reindex(userId, limit, force));
    }
}
