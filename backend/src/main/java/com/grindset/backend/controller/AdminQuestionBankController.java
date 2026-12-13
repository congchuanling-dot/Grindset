package com.grindset.backend.controller;

import com.grindset.backend.common.AdminGuard;
import com.grindset.backend.dto.ApiResponse;
import com.grindset.backend.dto.QuestionBankImportRequest;
import com.grindset.backend.dto.QuestionBankImportResult;
import com.grindset.backend.dto.QuestionImageUploadResult;
import com.grindset.backend.dto.VectorIndexStatus;
import com.grindset.backend.service.QuestionBankService;
import com.grindset.backend.service.QuestionImageService;
import com.grindset.backend.vector.QuestionVectorIndexService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 题库导入与向量索引管理接口（需要 X-Admin-Token）。
 * POST /api/admin/questions/import            JSON 批量导入，按题干内容哈希幂等
 * POST /api/admin/questions/images            上传配图到 OSS，返回后端代理 URL
 * POST /api/admin/questions/vectors/rebuild   删除集合并全量重建向量索引
 * POST /api/admin/questions/vectors/sync      增量同步新增/变更/下架题目
 * GET  /api/admin/questions/vectors/status    查询索引进度与集合状态
 */
@RestController
@RequestMapping("/api/admin/questions")
public class AdminQuestionBankController {

    private static final Logger log = LoggerFactory.getLogger(AdminQuestionBankController.class);

    private final AdminGuard guard;
    private final QuestionBankService questionBankService;
    private final QuestionImageService questionImageService;
    private final QuestionVectorIndexService vectorIndexService;

    public AdminQuestionBankController(AdminGuard guard, QuestionBankService questionBankService,
                                       QuestionImageService questionImageService,
                                       QuestionVectorIndexService vectorIndexService) {
        this.guard = guard;
        this.questionBankService = questionBankService;
        this.questionImageService = questionImageService;
        this.vectorIndexService = vectorIndexService;
    }

    @PostMapping("/import")
    public ApiResponse<QuestionBankImportResult> importQuestions(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @RequestBody QuestionBankImportRequest request) {
        guard.check(token);
        QuestionBankImportResult result = questionBankService.importQuestions(
                request == null ? null : request.questions());
        // 导入成功后异步补建向量，避免新题搜不到；失败不影响导入结果
        if (result.imported() > 0) {
            try {
                vectorIndexService.syncAsync();
            } catch (Exception e) {
                log.warn("题库导入后触发向量同步失败", e);
            }
        }
        return ApiResponse.ok(result);
    }

    @PostMapping("/vectors/rebuild")
    public ApiResponse<VectorIndexStatus> rebuildVectors(
            @RequestHeader(name = "X-Admin-Token", required = false) String token) {
        guard.check(token);
        return ApiResponse.ok(vectorIndexService.rebuildAsync());
    }

    @PostMapping("/vectors/sync")
    public ApiResponse<VectorIndexStatus> syncVectors(
            @RequestHeader(name = "X-Admin-Token", required = false) String token) {
        guard.check(token);
        return ApiResponse.ok(vectorIndexService.syncAsync());
    }

    @GetMapping("/vectors/status")
    public ApiResponse<VectorIndexStatus> vectorStatus(
            @RequestHeader(name = "X-Admin-Token", required = false) String token) {
        guard.check(token);
        return ApiResponse.ok(vectorIndexService.status());
    }

    @PostMapping("/images")
    public ApiResponse<QuestionImageUploadResult> uploadImage(
            @RequestHeader(name = "X-Admin-Token", required = false) String token,
            @RequestParam("file") MultipartFile file) {
        guard.check(token);
        return ApiResponse.ok(questionImageService.upload(file));
    }
}
