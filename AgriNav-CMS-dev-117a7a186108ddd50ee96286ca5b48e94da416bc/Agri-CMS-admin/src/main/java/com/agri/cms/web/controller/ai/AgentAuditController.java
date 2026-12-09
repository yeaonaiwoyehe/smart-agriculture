package com.agri.cms.web.controller.ai;

import com.agri.cms.ai.audit.AgentAuditLog;
import com.agri.cms.ai.audit.mapper.AgentAuditLogMapper;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.page.TableDataInfo;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.DataScopeService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 智能体指令审计查询接口（A-06）。
 *
 * 提供分页列表与详情查询，支持按用户、意图、状态、端与时间范围过滤。
 * 审计属于管理职责，限 admin/company_admin/team_leader 访问，并按数据范围
 * 限制：全量角色看全部、队长仅本片区；finance、机手等无权访问。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/agent/audit")
@Tag(name = "智能体指令审计")
public class AgentAuditController extends BaseController {

    private final AgentAuditLogMapper auditLogMapper;
    private final DataScopeService dataScopeService;

    public AgentAuditController(AgentAuditLogMapper auditLogMapper,
                                DataScopeService dataScopeService) {
        this.auditLogMapper = auditLogMapper;
        this.dataScopeService = dataScopeService;
    }

    @Operation(summary = "分页查询审计记录")
    @GetMapping("/list")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader,operator')")
    public TableDataInfo list(AgentAuditLog query,
                              @RequestParam(required = false) String beginTime,
                              @RequestParam(required = false) String endTime) {
        QueryWrapper<AgentAuditLog> wrapper = new QueryWrapper<>();
        wrapper.eq(query.getUserName() != null, "user_name", query.getUserName());
        wrapper.eq(query.getIntent() != null, "intent", query.getIntent());
        wrapper.eq(query.getStatus() != null, "status", query.getStatus());
        wrapper.eq(query.getSide() != null, "side", query.getSide());
        wrapper.ge(beginTime != null, "create_time", beginTime);
        wrapper.le(endTime != null, "create_time", endTime);
        applyScope(wrapper);
        wrapper.orderByDesc("create_time");

        startPage();
        List<AgentAuditLog> list = auditLogMapper.selectList(wrapper);
        return getDataTable(list);
    }

    @Operation(summary = "查询审计记录详情")
    @GetMapping("/{id}")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader,operator')")
    public AjaxResult getInfo(@PathVariable Long id) {
        AgentAuditLog auditLog = auditLogMapper.selectById(id);
        if (auditLog != null) {
            assertCanRead(auditLog);
        }
        return success(auditLog);
    }

    /**
     * 审计数据范围：全量角色不加条件；队长限本片区用户；机手等其他角色仅限本人。
     */
    private void applyScope(QueryWrapper<AgentAuditLog> wrapper) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> userIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            if (userIds.isEmpty()) {
                wrapper.eq("user_id", "-1");
            } else {
                wrapper.in("user_id", userIds);
            }
            return;
        }
        // 机手（operator）等其余角色：只能看自己的记录
        // App 端用 /agent/audit/list 读取本人认领结果，因此必须放行但限定本人
        wrapper.eq("user_id", String.valueOf(SecurityUtils.getUserId()));
    }

    /**
     * 审计详情所有权：全量角色放行；队长仅能读本片区用户；其余角色仅限本人。
     */
    private void assertCanRead(AgentAuditLog auditLog) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (dataScopeService.listUserIdsByDept(scope.getDeptId()).contains(auditLog.getUserId())) {
                return;
            }
            throw new ServiceException("无权查看其他片区的审计记录", 403);
        }
        // 机手等其余角色：只能读自己的
        if (auditLog.getUserId() != null
                && auditLog.getUserId().equals(String.valueOf(SecurityUtils.getUserId()))) {
            return;
        }
        throw new ServiceException("无权查看审计记录", 403);
    }
}
