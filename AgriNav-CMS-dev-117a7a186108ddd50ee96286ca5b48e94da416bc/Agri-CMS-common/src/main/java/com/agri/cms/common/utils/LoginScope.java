package com.agri.cms.common.utils;

import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.model.LoginUser;
import com.agri.cms.common.utils.spring.SpringUtils;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 当前登录者的数据范围视图。
 *
 * 统一封装角色判断，业务 Service 据此决定列表过滤口径：
 * admin / company_admin 看全量；team_leader 看本片区；
 * operator 看本人；finance 看全量财务数据。
 *
 * 注意：若依 SysUserService.selectUserByUserName 只查 sys_user 表，不 join 角色表，
 * 因此 LoginUser.getUser().getRoles() 通常为空集。本类在 roles 缺失时 fallback
 * 到 JdbcTemplate 直接查 DB，确保角色判断总是可靠。
 *
 * @author agrinav
 */
public class LoginScope {

    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_COMPANY_ADMIN = "company_admin";
    public static final String ROLE_TEAM_LEADER = "team_leader";
    public static final String ROLE_FINANCE = "finance";
    public static final String ROLE_OPERATOR = "operator";

    private final Long userId;
    private final Long deptId;
    private final Set<String> roles;

    private LoginScope(Long userId, Long deptId, Set<String> roles) {
        this.userId = userId;
        this.deptId = deptId;
        this.roles = roles;
    }

    /**
     * 从安全上下文构建当前登录者范围。
     */
    public static LoginScope current() {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Set<String> roleKeys;
        if (loginUser.getUser() != null
                && loginUser.getUser().getRoles() != null
                && !loginUser.getUser().getRoles().isEmpty()) {
            roleKeys = loginUser.getUser().getRoles().stream()
                    .map(SysRole::getRoleKey)
                    .filter(StringUtils::hasText)
                    .collect(Collectors.toSet());
        } else {
            //若依默认不 join sys_user_role，这里 fallback 直查 DB
            roleKeys = queryRoleKeysFromDb(loginUser.getUserId());
        }
        return new LoginScope(loginUser.getUserId(), loginUser.getDeptId(), roleKeys);
    }

    /** 使用 JdbcTemplate 查当前用户的 role_key 集合（绕过 SysUser.roles 缺失）。 */
    private static Set<String> queryRoleKeysFromDb(Long userId) {
        if (userId == null) return Collections.emptySet();
        try {
            javax.sql.DataSource ds = SpringUtils.getBean(javax.sql.DataSource.class);
            try (var conn = ds.getConnection();
                 var ps = conn.prepareStatement(
                         "SELECT r.role_key FROM sys_role r " +
                         "JOIN sys_user_role ur ON r.role_id = ur.role_id " +
                         "WHERE ur.user_id = ? AND r.status = '0'")) {
                ps.setLong(1, userId);
                try (var rs = ps.executeQuery()) {
                    java.util.Set<String> keys = new java.util.HashSet<>();
                    while (rs.next()) {
                        String k = rs.getString("role_key");
                        if (StringUtils.hasText(k)) keys.add(k);
                    }
                    return keys;
                }
            }
        } catch (Exception e) {
            // DB 不可用时保持空集合，让上层按无角色处理
            return Collections.emptySet();
        }
    }

    public boolean isAdmin() {
        return roles.contains(ROLE_ADMIN);
    }

    public boolean isCompanyAdmin() {
        return roles.contains(ROLE_COMPANY_ADMIN);
    }

    public boolean isTeamLeader() {
        return roles.contains(ROLE_TEAM_LEADER);
    }

    public boolean isFinance() {
        return roles.contains(ROLE_FINANCE);
    }

    public boolean isOperator() {
        return roles.contains(ROLE_OPERATOR);
    }

    /**
     * 全量数据范围：超级管理员或公司管理员。
     */
    public boolean isFullScope() {
        return isAdmin() || isCompanyAdmin();
    }

    public Long getUserId() {
        return userId;
    }

    public Long getDeptId() {
        return deptId;
    }

    public Set<String> getRoles() {
        return roles;
    }
}
