package com.agri.cms.web.controller.report;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.ReportService;
import com.agri.cms.system.service.ReportService.Criteria;
import com.agri.cms.system.service.playback.PlaybackModels.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * B-13/B-14 统计报表 Controller，对接前端 MP-05 报表页（C-06）。
 */
@RestController
@RequestMapping("/report")
@Tag(name = "统计报表")
public class ReportController extends BaseController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @Operation(summary = "统计报表：作业进度、农机效率、异常率、复核率")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader,finance')")
    @GetMapping("/statistics")
    public AjaxResult statistics(@RequestParam(defaultValue = "week") String dimension,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                                 @RequestParam(required = false) String district,
                                 @RequestParam(required = false) String workType,
                                 @RequestParam(required = false) String operator) {
        long userId = getUserId();
        // 报表内的异常判定要读取作业单归档轨迹，Actor.admin 决定能否跨机手读取。
        // 财务与管理员同属全量报表范围（ReportServiceImpl.fullScope 已含 finance），
        // 这里同步放开，仅作用于本报表计算链，不放宽其他业务接口。
        boolean admin = SecurityUtils.isAdmin(userId) || SecurityUtils.hasRole("admin")
                || SecurityUtils.hasRole("finance");
        return success(reportService.buildReport(dimension, start, end, new Actor(userId, getUsername(), admin),
                new Criteria(district, workType, operator)));
    }
}
