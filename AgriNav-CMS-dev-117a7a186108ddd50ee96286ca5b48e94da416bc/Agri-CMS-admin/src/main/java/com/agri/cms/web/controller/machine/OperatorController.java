package com.agri.cms.web.controller.machine;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.domain.entity.SysDept;
import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.system.domain.AgriculturalMachinery;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.service.AgriculturalMachineryInfoService;
import com.agri.cms.system.service.region.RegionManageService;
import com.agri.cms.system.mapper.SysDeptMapper;
import com.agri.cms.system.mapper.SysRoleMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 机手管理（独立页面）：按机手查看所属片区、可操作农机与当前派单情况。
 *
 * 数据范围：管理员全量；队长仅本片区机手。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/operator")
@Tag(name = "机手管理")
public class OperatorController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(OperatorController.class);

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysDeptMapper sysDeptMapper;
    private final AgriculturalMachineryInfoService machineryInfoService;
    private final WorkDispatchMapper workDispatchMapper;
    private final RegionManageService regionManageService;

    public OperatorController(SysUserMapper sysUserMapper,
                              SysRoleMapper sysRoleMapper,
                              SysDeptMapper sysDeptMapper,
                              AgriculturalMachineryInfoService machineryInfoService,
                              WorkDispatchMapper workDispatchMapper,
                              RegionManageService regionManageService) {
        this.sysUserMapper = sysUserMapper;
        this.sysRoleMapper = sysRoleMapper;
        this.sysDeptMapper = sysDeptMapper;
        this.machineryInfoService = machineryInfoService;
        this.workDispatchMapper = workDispatchMapper;
        this.regionManageService = regionManageService;
    }

    @Operation(summary = "机手列表（片区 + 可操作农机 + 派单情况）")
    @GetMapping("/list")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader')")
    public AjaxResult list() {
        List<SysUser> users = sysUserMapper.selectUserList(new SysUser());
        LoginScope scope = LoginScope.current();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysUser user : users) {
            try {
                List<SysRole> roles = sysRoleMapper.selectRolePermissionByUserId(user.getUserId());
                boolean isOperator = roles != null && roles.stream()
                        .anyMatch(r -> "operator".equals(r.getRoleKey()));
                if (!isOperator) {
                    continue;
                }
                if (scope.isTeamLeader() && !Objects.equals(user.getDeptId(), scope.getDeptId())) {
                    continue;
                }
                String deptName = null;
                if (user.getDeptId() != null) {
                    SysDept dept = sysDeptMapper.selectDeptById(user.getDeptId());
                    if (dept != null) {
                        deptName = dept.getDeptName();
                    }
                }
                // 该片区可操作的农机（一个片区的机手只能使用同一片区的农机）
                List<AgriculturalMachinery> machines = user.getDeptId() == null ? List.of()
                        : machineryInfoService.list(new LambdaQueryWrapper<AgriculturalMachinery>()
                                .eq(AgriculturalMachinery::getDeptId, user.getDeptId())
                                .ne(AgriculturalMachinery::getStatus, 2)
                                .orderByAsc(AgriculturalMachinery::getName));
                List<WorkDispatch> dispatches = workDispatchMapper.selectList(
                        new LambdaQueryWrapper<WorkDispatch>()
                                .eq(WorkDispatch::getAssigneeId, String.valueOf(user.getUserId())));
                long inFlight = dispatches.stream()
                        .filter(d -> WorkDispatch.STATUS_DISPATCHED.equals(d.getStatus())
                                || WorkDispatch.STATUS_ACCEPTED.equals(d.getStatus()))
                        .count();
                long completed = dispatches.stream()
                        .filter(d -> WorkDispatch.STATUS_COMPLETED.equals(d.getStatus()))
                        .count();

                Map<String, Object> row = new LinkedHashMap<>();
                row.put("userId", user.getUserId().toString());
                row.put("nickName", user.getNickName());
                row.put("userName", user.getUserName());
                row.put("phoneNumber", user.getPhonenumber());
                row.put("deptId", user.getDeptId());
                row.put("deptName", deptName);
                row.put("status", user.getStatus());
                row.put("machines", machines.stream().map(AgriculturalMachinery::getName).collect(Collectors.toList()));
                row.put("machineCount", machines.size());
                row.put("inFlight", inFlight);
                row.put("completed", completed);
                rows.add(row);
            } catch (RuntimeException e) {
                // 单个账号异常不影响整页
                log.warn("组装机手列表失败 userId={}", user.getUserId(), e);
            }
        }
        var regions = regionManageService.list().stream()
                .filter(region -> !scope.isTeamLeader() || Objects.equals(region.getDeptId(), scope.getDeptId()))
                .map(region -> Map.of("deptId", region.getDeptId().toString(), "deptName", region.getDeptName(),
                        "status", Objects.toString(region.getStatus(), "0")))
                .toList();
        return AjaxResult.success(rows).put("regions", regions);
    }
}
