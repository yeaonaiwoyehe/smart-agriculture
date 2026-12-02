package com.agri.cms.web.controller.ai;

import com.agri.cms.ai.learning.LearningDraftService;
import com.agri.cms.ai.learning.LearningReviewService;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * RAG 自学习管理接口。
 *
 * 串联「未命中收集 - 草稿生成 - 人工审核 - 入库」闭环：
 * 管理员查看待学习记录、触发草稿生成、对草稿执行通过入库或驳回。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/learning")
@Tag(name = "RAG自学习管理")
public class LearningController extends BaseController {

    private final LearningDraftService draftService;
    private final LearningReviewService reviewService;

    public LearningController(LearningDraftService draftService,
                              LearningReviewService reviewService) {
        this.draftService = draftService;
        this.reviewService = reviewService;
    }

    @Operation(summary = "待学习记录列表（可按状态过滤）")
    @PreAuthorize("@ss.hasRole('admin')")
    @GetMapping("/list")
    public AjaxResult list(@RequestParam(required = false) String status) {
        return success(reviewService.listByStatus(status));
    }

    @Operation(summary = "为待处理问题生成FAQ草稿（管理员）")
    @PreAuthorize("@ss.hasRole('admin')")
    @PostMapping("/draft")
    public AjaxResult draft(@RequestParam(defaultValue = "5") Integer limit) {
        int[] result = draftService.generateDrafts(limit);
        return AjaxResult.success("草稿生成完成，成功 " + result[0] + " 条、失败 " + result[1] + " 条", result);
    }

    @Operation(summary = "审核通过并写入知识库（管理员）")
    @PreAuthorize("@ss.hasRole('admin')")
    @PostMapping("/approve/{id}")
    public AjaxResult approve(@PathVariable Long id) {
        reviewService.approve(id);
        return AjaxResult.success("已审核通过并写入知识库");
    }

    @Operation(summary = "审核驳回（管理员）")
    @PreAuthorize("@ss.hasRole('admin')")
    @PostMapping("/reject/{id}")
    public AjaxResult reject(@PathVariable Long id,
                             @RequestParam(required = false) String reason) {
        reviewService.reject(id, reason);
        return AjaxResult.success("已驳回该条草稿");
    }
}
