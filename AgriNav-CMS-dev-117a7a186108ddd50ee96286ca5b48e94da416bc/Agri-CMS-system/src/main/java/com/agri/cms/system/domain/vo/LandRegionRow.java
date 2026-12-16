package com.agri.cms.system.domain.vo;

/**
 * 片区（组织部门）管理行：片区即 sys_dept 中根节点「田野通」下的二级部门，
 * 与地块 dept_id、用户 dept_id 及队长数据权限共用同一套片区口径。
 */
public class LandRegionRow {
    private Long deptId;
    private String deptName;
    private String leader;
    private String phone;
    private Integer orderNum;
    private String status;
    private Long plotCount;
    private Double plotArea;
    private Long userCount;

    public Long getDeptId() {
        return deptId;
    }

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
    }

    public String getDeptName() {
        return deptName;
    }

    public void setDeptName(String deptName) {
        this.deptName = deptName;
    }

    public String getLeader() {
        return leader;
    }

    public void setLeader(String leader) {
        this.leader = leader;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public Integer getOrderNum() {
        return orderNum;
    }

    public void setOrderNum(Integer orderNum) {
        this.orderNum = orderNum;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getPlotCount() {
        return plotCount;
    }

    public void setPlotCount(Long plotCount) {
        this.plotCount = plotCount;
    }

    public Double getPlotArea() {
        return plotArea;
    }

    public void setPlotArea(Double plotArea) {
        this.plotArea = plotArea;
    }

    public Long getUserCount() {
        return userCount;
    }

    public void setUserCount(Long userCount) {
        this.userCount = userCount;
    }
}
