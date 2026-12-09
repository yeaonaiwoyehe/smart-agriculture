package com.agri.cms.web.controller.trajectory;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.accounting.AccountingModels.PreviewRequest;
import com.agri.cms.system.service.accounting.TrajectoryAccountingService;
import com.agri.cms.system.service.accounting.WorkOrderTrajectoryArchiveService;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/trajectory/accounting")
@Tag(name = "B-10 幅宽面积核算")
public class TrajectoryAccountingController extends BaseController {
    private final TrajectoryAccountingService service;
    private final WorkOrderTrajectoryArchiveService archives;

    public TrajectoryAccountingController(TrajectoryAccountingService service, WorkOrderTrajectoryArchiveService archives) {
        this.service = service;
        this.archives = archives;
    }
    private Actor actor() {
        return new Actor(getUserId(), getUsername(), SecurityUtils.isAdmin(getUserId()) || SecurityUtils.hasRole("admin"));
    }
    @PostMapping("/preview")
    @Operation(summary = "按地块、厘米幅宽及分段轨迹只读试算面积，返回去重与裁剪扣减明细")
    public AjaxResult preview(@RequestBody PreviewRequest body) { return success(service.preview(body, actor())); }
    @GetMapping
    @Operation(summary = "按作业单已记录的幅宽及归档轨迹只读重算，不回填历史面积")
    public AjaxResult archived(@RequestParam String trajectoryId) { return success(service.archived(trajectoryId, actor())); }

    @GetMapping("/live")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "读取本人作业单最近收到的有效暂存轨迹点")
    public AjaxResult live(@RequestParam String trajectoryId) {
        return success(archives.liveTrack(trajectoryId, actor()));
    }

    @PostMapping("/archive")
    @PreAuthorize("@ss.hasPermi('trajectory:effective:generate')")
    @Operation(summary = "按已完成的 WO 作业单归档有效暂存点并回填面积")
    public AjaxResult archive(@RequestParam String trajectoryId) {
        return success(archives.archive(trajectoryId, actor()));
    }
}
