package com.agri.cms.ai.agent;

import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.agri.cms.system.service.DataScopeService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 管理端“未干完的作业”汇总（只读）。
 *
 * 管理端 AI 需要跨账号看待办，而 query_my_work_orders 只按 created_by 查当前登录人，
 * 超级管理员本人没有作业单时会被误答为“您还没有作业单”。本服务按管理范围汇总：
 * 1) 进行中作业单（trajectory_info.status=0，含暂停中）；
 * 2) 已派单未完成（work_dispatch 状态 DISPATCHED/ACCEPTED，含农活已截止但派单未关闭）；
 * 3) 待派/待认领作业需求（farm_work.status=0 且无有效认领/派单）。
 *
 * 数据范围：admin/company_admin/finance 全平台；team_leader 本片区（按机手账号归属）；
 * 其余角色无管理端全量权限。
 */
@Service
public class UnfinishedWorksService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_ITEMS = 15;

    private final WorkDispatchMapper dispatchMapper;
    private final FarmWorkInfoMapper farmWorkMapper;
    private final FarmWorkLandPlotMapper farmWorkLandPlotMapper;
    private final TrajectoryInfoMapper trajectoryInfoMapper;
    private final LandPlotMapper landPlotMapper;
    private final FieldWorkMapper fieldWorkMapper;
    private final AgentTaskClaimMapper claimMapper;
    private final SysUserMapper sysUserMapper;
    private final DataScopeService dataScopeService;

    public UnfinishedWorksService(WorkDispatchMapper dispatchMapper,
                                  FarmWorkInfoMapper farmWorkMapper,
                                  FarmWorkLandPlotMapper farmWorkLandPlotMapper,
                                  TrajectoryInfoMapper trajectoryInfoMapper,
                                  LandPlotMapper landPlotMapper,
                                  FieldWorkMapper fieldWorkMapper,
                                  AgentTaskClaimMapper claimMapper,
                                  SysUserMapper sysUserMapper,
                                  DataScopeService dataScopeService) {
        this.dispatchMapper = dispatchMapper;
        this.farmWorkMapper = farmWorkMapper;
        this.farmWorkLandPlotMapper = farmWorkLandPlotMapper;
        this.trajectoryInfoMapper = trajectoryInfoMapper;
        this.landPlotMapper = landPlotMapper;
        this.fieldWorkMapper = fieldWorkMapper;
        this.claimMapper = claimMapper;
        this.sysUserMapper = sysUserMapper;
        this.dataScopeService = dataScopeService;
    }

    public String summarize() {
        LoginScope scope = LoginScope.current();
        boolean full = scope.isFullScope() || scope.isFinance();
        boolean teamLeader = scope.isTeamLeader();
        if (!full && !teamLeader) {
            return "当前账号没有查看管理端未完成作业的权限；机手请查询本人任务。";
        }
        String scopeLabel = full ? "全平台" : "本片区";
        List<String> deptUserIds = teamLeader
                ? dataScopeService.listUserIdsByDept(scope.getDeptId()) : List.of();
        boolean noTeamUsers = teamLeader && (deptUserIds == null || deptUserIds.isEmpty());

        List<WorkDispatch> openDispatches = noTeamUsers ? List.of() : loadOpenDispatches(teamLeader, deptUserIds);
        List<TrajectoryInfo> activeOrders = noTeamUsers ? List.of() : loadActiveOrders(teamLeader, deptUserIds);
        List<FarmWork> pendingWorks = loadPendingWorks(teamLeader, scope.getDeptId());

        Map<Long, LandPlot> plotMap = loadPlots(activeOrders);
        Map<Long, String> workTypeMap = loadWorkTypeNames(activeOrders);
        Map<Long, String> userMap = loadUserNames(activeOrders);

        StringBuilder sb = new StringBuilder();
        sb.append("管理端 · 未干完的作业（数据范围：").append(scopeLabel).append("）：\n");
        sb.append("1. 进行中作业单：").append(activeOrders.size()).append(" 条\n");
        int shown = 0;
        for (TrajectoryInfo order : activeOrders) {
            if (shown++ >= MAX_ITEMS) break;
            LandPlot plot = order.getPlotId() == null ? null : plotMap.get(order.getPlotId());
            sb.append("   - 作业单 ").append(order.getTrajectoryInfoId());
            if (plot != null) sb.append("｜地块：").append(plot.getLandName());
            String typeName = workTypeName(order, workTypeMap);
            if (typeName != null) sb.append("｜类型：").append(typeName);
            sb.append("｜机手：").append(operatorName(order, userMap));
            if (order.getStartTime() != null) sb.append("｜开始：").append(order.getStartTime().format(TIME_FMT));
            if (Boolean.TRUE.equals(order.getPaused())) sb.append("｜暂停中");
            sb.append('\n');
        }
        if (activeOrders.size() > MAX_ITEMS) {
            sb.append("   （仅列前 ").append(MAX_ITEMS).append(" 条）\n");
        }

        sb.append("2. 已派单未完成：").append(openDispatches.size()).append(" 条\n");
        shown = 0;
        for (WorkDispatch dispatch : openDispatches) {
            if (shown++ >= MAX_ITEMS) break;
            FarmWork work = dispatch.getFarmWorkId() == null ? null : farmWorkMapper.selectById(dispatch.getFarmWorkId());
            String state = WorkDispatch.STATUS_DISPATCHED.equals(dispatch.getStatus()) ? "待接单" : "进行中";
            boolean workExpired = work != null && (Objects.equals(work.getStatus(), Constants.EXPIRED)
                    || (work.getEndTime() != null && work.getEndTime().isBefore(LocalDateTime.now())));
            String operator = dispatch.getAssigneeNick() != null && !dispatch.getAssigneeNick().isBlank()
                    ? dispatch.getAssigneeNick() : dispatch.getAssigneeName();
            String machine = dispatch.getMachineName() != null && !dispatch.getMachineName().isBlank()
                    ? dispatch.getMachineName() + "（" + dispatch.getMachineId() + "）" : "未指定农机";
            sb.append("   - 派单 ").append(dispatch.getDispatchNo())
                    .append("｜作业：").append(dispatch.getFarmWorkName() == null ? "—" : dispatch.getFarmWorkName())
                    .append("｜机手：").append(operator == null ? "—" : operator)
                    .append("｜农机：").append(machine);
            if (dispatch.getDeadline() != null) sb.append("｜截止：").append(dispatch.getDeadline().format(TIME_FMT));
            sb.append("｜状态：").append(state);
            if (workExpired) sb.append("（农活已截止/结束但派单未关闭，需核实）");
            sb.append('\n');
        }
        if (openDispatches.size() > MAX_ITEMS) {
            sb.append("   （仅列前 ").append(MAX_ITEMS).append(" 条）\n");
        }

        sb.append("3. 待派/待认领作业需求：").append(pendingWorks.size()).append(" 条\n");
        shown = 0;
        for (FarmWork work : pendingWorks) {
            if (shown++ >= MAX_ITEMS) break;
            sb.append("   - ").append(work.getId()).append("｜").append(work.getName());
            if (work.getArea() != null) sb.append("｜").append(work.getArea().stripTrailingZeros().toPlainString()).append(" 亩");
            if (work.getEndTime() != null) sb.append("｜截止：").append(work.getEndTime().format(TIME_FMT));
            sb.append('\n');
        }
        if (pendingWorks.size() > MAX_ITEMS) {
            sb.append("   （仅列前 ").append(MAX_ITEMS).append(" 条）\n");
        }

        if (activeOrders.isEmpty() && openDispatches.isEmpty() && pendingWorks.isEmpty()) {
            sb.append("当前没有未干完的作业。\n");
        }
        sb.append("说明：作业单指已开工的作业记录；已派单未完成按派单状态（待接单/进行中）统计；完整清单见「作业调度管理」。");
        return sb.toString();
    }

    private List<WorkDispatch> loadOpenDispatches(boolean teamLeader, List<String> deptUserIds) {
        LambdaQueryWrapper<WorkDispatch> wrapper = new LambdaQueryWrapper<WorkDispatch>()
                .in(WorkDispatch::getStatus, List.of(WorkDispatch.STATUS_DISPATCHED, WorkDispatch.STATUS_ACCEPTED))
                .orderByAsc(WorkDispatch::getDeadline)
                .orderByAsc(WorkDispatch::getDispatchTime);
        if (teamLeader) {
            wrapper.in(WorkDispatch::getAssigneeId, deptUserIds);
        }
        return dispatchMapper.selectList(wrapper);
    }

    private List<TrajectoryInfo> loadActiveOrders(boolean teamLeader, List<String> deptUserIds) {
        LambdaQueryWrapper<TrajectoryInfo> wrapper = new LambdaQueryWrapper<TrajectoryInfo>()
                .eq(TrajectoryInfo::getStatus, (short) 0)
                .orderByDesc(TrajectoryInfo::getStartTime);
        if (teamLeader) {
            wrapper.in(TrajectoryInfo::getCreatedBy, deptUserIds);
        }
        return trajectoryInfoMapper.selectList(wrapper);
    }

    private List<FarmWork> loadPendingWorks(boolean teamLeader, Long deptId) {
        List<FarmWork> available = farmWorkMapper.selectList(new LambdaQueryWrapper<FarmWork>()
                .eq(FarmWork::getStatus, Constants.AVAILABLE)
                .orderByAsc(FarmWork::getEndTime));
        if (available.isEmpty()) {
            return List.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (FarmWork w : available) ids.add(w.getId());
        Set<String> claimed = new HashSet<>();
        claimMapper.selectList(new LambdaQueryWrapper<AgentTaskClaim>()
                        .eq(AgentTaskClaim::getStatus, "CLAIMED")
                        .in(AgentTaskClaim::getFarmWorkId, ids))
                .forEach(c -> claimed.add(c.getFarmWorkId()));
        Set<String> dispatched = new HashSet<>();
        dispatchMapper.selectList(new LambdaQueryWrapper<WorkDispatch>()
                        .in(WorkDispatch::getStatus, List.of(WorkDispatch.STATUS_DISPATCHED,
                                WorkDispatch.STATUS_ACCEPTED, WorkDispatch.STATUS_COMPLETED, WorkDispatch.STATUS_TIMEOUT))
                        .in(WorkDispatch::getFarmWorkId, ids))
                .forEach(d -> dispatched.add(d.getFarmWorkId()));
        List<FarmWork> pending = new ArrayList<>();
        for (FarmWork w : available) {
            if (!claimed.contains(w.getId()) && !dispatched.contains(w.getId())) {
                pending.add(w);
            }
        }
        if (!teamLeader || deptId == null || pending.isEmpty()) {
            return pending;
        }
        // 队长只保留本片区地块上的待派需求
        List<FarmWorkLandPlot> links = farmWorkLandPlotMapper.selectList(new LambdaQueryWrapper<FarmWorkLandPlot>()
                .in(FarmWorkLandPlot::getFarmWorkId, pending.stream().map(FarmWork::getId).toList()));
        Map<String, Set<Long>> workPlots = new HashMap<>();
        Set<Long> plotIds = new HashSet<>();
        for (FarmWorkLandPlot link : links) {
            if (link.getFarmWorkId() == null || link.getLandPlotId() == null) continue;
            workPlots.computeIfAbsent(link.getFarmWorkId(), k -> new HashSet<>()).add(link.getLandPlotId());
            plotIds.add(link.getLandPlotId());
        }
        Map<Long, LandPlot> plots = plotIds.isEmpty() ? Map.of()
                : landPlotMapper.selectBatchIds(plotIds).stream()
                .collect(java.util.stream.Collectors.toMap(LandPlot::getId, p -> p, (a, b) -> a));
        List<FarmWork> scoped = new ArrayList<>();
        for (FarmWork w : pending) {
            Set<Long> pids = workPlots.getOrDefault(w.getId(), Set.of());
            boolean mine = pids.stream().anyMatch(pid -> {
                LandPlot p = plots.get(pid);
                return p != null && Objects.equals(p.getDeptId(), deptId);
            });
            if (mine) scoped.add(w);
        }
        return scoped;
    }

    private Map<Long, LandPlot> loadPlots(List<TrajectoryInfo> orders) {
        Set<Long> ids = new LinkedHashSet<>();
        for (TrajectoryInfo o : orders) if (o.getPlotId() != null) ids.add(o.getPlotId());
        if (ids.isEmpty()) return Map.of();
        Map<Long, LandPlot> map = new HashMap<>();
        for (LandPlot p : landPlotMapper.selectBatchIds(ids)) map.put(p.getId(), p);
        return map;
    }

    private Map<Long, String> loadWorkTypeNames(List<TrajectoryInfo> orders) {
        Set<Long> ids = new LinkedHashSet<>();
        for (TrajectoryInfo o : orders) {
            Long id = parseLong(o.getWorkType());
            if (id != null) ids.add(id);
        }
        if (ids.isEmpty()) return Map.of();
        Map<Long, String> map = new HashMap<>();
        for (FieldWork w : fieldWorkMapper.selectBatchIds(ids)) map.put(w.getId(), w.getWorkName());
        return map;
    }

    private Map<Long, String> loadUserNames(List<TrajectoryInfo> orders) {
        Set<Long> ids = new LinkedHashSet<>();
        for (TrajectoryInfo o : orders) {
            Long id = parseLong(o.getCreatedBy());
            if (id != null) ids.add(id);
        }
        Map<Long, String> map = new HashMap<>();
        for (Long id : ids) {
            try {
                SysUser u = sysUserMapper.selectUserById(id);
                if (u != null) {
                    map.put(id, u.getNickName() != null && !u.getNickName().isBlank() ? u.getNickName() : u.getUserName());
                }
            } catch (RuntimeException ignored) {
                // 用户名只作展示，失败时回退为账号 ID / 手机号
            }
        }
        return map;
    }

    private String workTypeName(TrajectoryInfo order, Map<Long, String> names) {
        Long id = parseLong(order.getWorkType());
        if (id == null) return order.getWorkType();
        return names.getOrDefault(id, String.valueOf(id));
    }

    private String operatorName(TrajectoryInfo order, Map<Long, String> names) {
        Long id = parseLong(order.getCreatedBy());
        if (id != null && names.containsKey(id)) return names.get(id);
        if (order.getCreatedBy() != null && !order.getCreatedBy().isBlank()) return order.getCreatedBy();
        return order.getPhoneNumber() == null || order.getPhoneNumber().isBlank() ? "—" : order.getPhoneNumber();
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
