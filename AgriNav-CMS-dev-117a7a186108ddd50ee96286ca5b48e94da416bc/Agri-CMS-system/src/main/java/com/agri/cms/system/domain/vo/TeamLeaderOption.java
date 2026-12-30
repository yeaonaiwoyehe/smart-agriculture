package com.agri.cms.system.domain.vo;

/**
 * 片区负责人下拉选项：仅来自具有 team_leader 角色的在岗账号，联系电话随账号带出。
 */
public class TeamLeaderOption {
    private Long userId;
    private String name;
    private String phone;
    private String deptName;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getDeptName() {
        return deptName;
    }

    public void setDeptName(String deptName) {
        this.deptName = deptName;
    }
}
