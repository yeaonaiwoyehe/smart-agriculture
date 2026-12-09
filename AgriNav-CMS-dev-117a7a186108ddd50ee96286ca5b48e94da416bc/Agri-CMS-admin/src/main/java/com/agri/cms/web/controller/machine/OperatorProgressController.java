package com.agri.cms.web.controller.machine;

import com.agri.cms.ai.agent.AgentTaskClaim;
import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 机手作业进度（后台视角：谁负责哪块地、干到哪一步）。
 *
 * 数据链路：认领/派单（统一写入 agent_task_claim）→ 农活任务 → 任务关联地块 → 作业单。
 * 进度不靠人工维护，全部由作业单与任务状态推导：
 * <ul>
 *   <li>ASSIGNED  已分配待开工：已认领/已派单，但还没有作业单；</li>
 *   <li>IN_PROGRESS 进行中：存在 status=0 的作业单；</li>
 *   <li>COMPLETED 已完成：任务 status=3（完工自动写入）或作业单全部结束；</li>
 *   <li>CANCELLED 已取消：任务已下架（status=1）。</li>
 * </ul>
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/operatorProgress")
@Tag(name = "机手作业进度")
public class OperatorProgressController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(OperatorProgressController.class);

    /** 与 Constants.AVAILABLE / COMPLETED 保持一致 */
    private static final int TASK_AVAILABLE = 0;
    private static final int TASK_CANCELLED = 1;
    private static final int TASK_COMPLETED = 3;

    private final AgentTaskClaimMapper claimMapper;
    private final FarmWorkInfoMapper farmWorkMapper;
    private final FarmWorkLandPlotMapper linkMapper;
    private final LandPlotMapper landPlotMapper;
    private final TrajectoryInfoMapper trajectoryInfoMapper;
    private final SysUserMapper sysUserMapper;

    public OperatorProgressController(AgentTaskClaimMapper claimMapper,
                                      FarmWorkInfoMapper farmWorkMapper,
                                      FarmWorkLandPlotMapper linkMapper,
                                      LandPlotMapper landPlotMapper,
                                      TrajectoryInfoMapper trajectoryInfoMapper,
                                      SysUserMapper sysUserMapper) {
        this.claimMapper = claimMapper;
        this.farmWorkMapper = farmWorkMapper;
        this.linkMapper = linkMapper;
        this.landPlotMapper = landPlotMapper;
        this.trajectoryInfoMapper = trajectoryInfoMapper;
        this.sysUserMapper = sysUserMapper;
    }

    /**
     * 机手作业进度列表。
     *
     * @param progress 可选过滤：ASSIGNED / IN_PROGRESS / COMPLETED / CANCELLED
     */
    @Operation(summary = "机手作业进度（谁负责哪块地、进行到哪一步）")
    @GetMapping("/list")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader')")
    public AjaxResult list(@RequestParam(required = false) String progress) {
        List<AgentTaskClaim> claims = claimMapper.selectList(
                new LambdaQueryWrapper<AgentTaskClaim>()
                        .eq(AgentTaskClaim::getStatus, "CLAIMED")
                        .orderByDesc(AgentTaskClaim::getCreateTime));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (AgentTaskClaim claim : claims) {
            try {
                Map<String, Object> row = toRow(claim);
                if (row == null) {
                    continue;
                }
                if (progress != null && !progress.isBlank()
                        && !progress.trim().equalsIgnoreCase(String.valueOf(row.get("progress")))) {
                    continue;
                }
                rows.add(row);
            } catch (RuntimeException e) {
                // 单条脏数据不影响整页展示
                log.warn("机手进度组装失败 claimId={} farmWorkId={}", claim.getId(), claim.getFarmWorkId(), e);
            }
        }
        return AjaxResult.success(rows);
    }

    private Map<String, Object> toRow(AgentTaskClaim claim) {
        FarmWork task = farmWorkMapper.selectById(claim.getFarmWorkId());
        if (task == null) {
            return null;
        }
        Long operatorId = parseLong(claim.getUserId());
        SysUser operator = operatorId == null ? null : sysUserMapper.selectUserById(operatorId);

        FarmWorkLandPlot link = linkMapper.selectOne(new LambdaQueryWrapper<FarmWorkLandPlot>()
                .eq(FarmWorkLandPlot::getFarmWorkId, task.getId())
                .last("limit 1"));
        LandPlot plot = link == null || link.getLandPlotId() == null
                ? null : landPlotMapper.selectById(link.getLandPlotId());

        List<TrajectoryInfo> orders = trajectoryInfoMapper.selectList(
                new LambdaQueryWrapper<TrajectoryInfo>().eq(TrajectoryInfo::getFarmWorkId, task.getId()));
        TrajectoryInfo activeOrder = orders.stream()
                .filter(o -> o.getStatus() != null && o.getStatus() == 0)
                .findFirst().orElse(null);
        TrajectoryInfo finishedOrder = orders.stream()
                .filter(o -> o.getStatus() != null && o.getStatus() == 1)
                .findFirst().orElse(null);

        String progress;
        String progressText;
        if (task.getStatus() != null && task.getStatus() == TASK_CANCELLED) {
            progress = "CANCELLED";
            progressText = "已取消";
        } else if (task.getStatus() != null && task.getStatus() == TASK_COMPLETED) {
            progress = "COMPLETED";
            progressText = "已完成";
        } else if (activeOrder != null) {
            progress = "IN_PROGRESS";
            progressText = "进行中";
        } else if (finishedOrder != null) {
            progress = "COMPLETED";
            progressText = "已完成";
        } else if (task.getStatus() != null && task.getStatus() == TASK_AVAILABLE) {
            progress = "ASSIGNED";
            progressText = "已分配待开工";
        } else {
            progress = "UNKNOWN";
            progressText = "状态未知";
        }

        TrajectoryInfo latestOrder = activeOrder != null ? activeOrder : finishedOrder;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("claimId", claim.getId());
        row.put("operatorId", claim.getUserId());
        row.put("operatorName", operator == null ? claim.getUserName() : operator.getUserName());
        row.put("operatorNick", operator == null ? claim.getNickName() : operator.getNickName());
        row.put("deptId", operator == null ? null : operator.getDeptId());
        row.put("farmWorkId", task.getId());
        row.put("taskName", task.getName());
        row.put("taskStatus", task.getStatus());
        row.put("area", task.getArea());
        row.put("plotId", plot == null ? null : String.valueOf(plot.getId()));
        row.put("plotName", plot == null ? null : plot.getLandName());
        row.put("progress", progress);
        row.put("progressText", progressText);
        row.put("workOrderId", latestOrder == null ? null : latestOrder.getTrajectoryInfoId());
        row.put("workOrderStatus", latestOrder == null ? null : latestOrder.getStatus());
        row.put("startTime", latestOrder == null ? null : latestOrder.getStartTime());
        row.put("endTime", latestOrder == null ? null : latestOrder.getEndTime());
        row.put("claimedAt", claim.getCreateTime());
        row.put("updateTime", latestUpdate(claim, task, latestOrder));
        return row;
    }

    private LocalDateTime latestUpdate(AgentTaskClaim claim, FarmWork task, TrajectoryInfo order) {
        List<LocalDateTime> times = new ArrayList<>();
        times.add(claim.getCreateTime());
        times.add(task.getCreateTime());
        times.add(task.getUpdateTime());
        if (order != null) {
            times.add(order.getStartTime());
            times.add(order.getEndTime());
        }
        return times.stream().filter(Objects::nonNull).max(LocalDateTime::compareTo).orElse(null);
    }

    private Long parseLong(String value) {
        try {
            return value == null ? null : Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
