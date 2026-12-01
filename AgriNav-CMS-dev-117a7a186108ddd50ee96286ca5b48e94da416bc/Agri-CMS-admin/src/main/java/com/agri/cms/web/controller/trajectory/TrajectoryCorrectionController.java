package com.agri.cms.web.controller.trajectory;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.playback.PlaybackModels.Actor;
import com.agri.cms.system.service.playback.TrajectoryCorrectionService;
import com.agri.cms.system.service.playback.TrajectoryCorrectionService.Request;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/trajectory/playback/corrections")
@PreAuthorize("@ss.hasPermi('agri:reviewRequest:review')")
@Tag(name = "B-12 轨迹人工修正")
public class TrajectoryCorrectionController extends BaseController {
    private final TrajectoryCorrectionService service;

    public TrajectoryCorrectionController(TrajectoryCorrectionService service) { this.service = service; }

    @PostMapping
    @Operation(summary = "记录轨迹点标记、剔除或恢复及原因")
    public AjaxResult apply(@RequestParam String trajectoryId, @RequestBody Request request) {
        return success(service.apply(trajectoryId, request, actor()));
    }

    @GetMapping
    @Operation(summary = "读取归档点状态和修正后的回放片段")
    public AjaxResult review(@RequestParam String trajectoryId) {
        return success(service.review(trajectoryId, actor()));
    }

    @GetMapping("/history")
    @Operation(summary = "读取修正日志，按 nextBefore 分页")
    public AjaxResult history(@RequestParam String trajectoryId, @RequestParam(required = false) Long before) {
        return success(service.history(trajectoryId, before, actor()));
    }

    private Actor actor() {
        long userId = getUserId();
        return new Actor(userId, getUsername(), SecurityUtils.isAdmin(userId) || SecurityUtils.hasRole("admin"));
    }
}
