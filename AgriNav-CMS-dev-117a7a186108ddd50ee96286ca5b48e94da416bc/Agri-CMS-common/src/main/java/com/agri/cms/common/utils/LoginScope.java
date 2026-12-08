package com.agri.cms.common.utils;

import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.model.LoginUser;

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
        Set<String> roleKeys = Collections.emptySet();
        if (loginUser.getUser() != null && loginUser.getUser().getRoles() != null) {
            roleKeys = loginUser.getUser().getRoles().stream()
                    .map(SysRole::getRoleKey)
                    .filter(StringUtils::hasText)
                    .collect(Collectors.toSet());
        }
        return new LoginScope(loginUser.getUserId(), loginUser.getDeptId(), roleKeys);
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
