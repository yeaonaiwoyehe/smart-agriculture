package com.agri.cms.system.domain.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * @author 姚锦伦
 */
public class AgriculturalMachineryVO {
    /**
     * ·
     * 农机id
     */
    private String id;
    /**
     * 农机类型
     */
    private String typeName;
    /**
     * 联系方式
     */
    private String phoneNumber;
    /**
     * 农机状态
     */
    private int status;
    /**
     * 创建人
     */
    private String createBy;
    /**
     * 创建时间
     */
    private LocalDateTime createTime;
    /**
     * 更新人
     */
    private String updateBy;
    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
    /**
     * 是否配备运粮车
     */
    private boolean havingGrainCarrier;
    /**
     * 截止日期
     */
    private LocalDateTime endTime;
    /**
     * 图片
     */
    private List<String> image;
    /**
     * 位置
     */
    private List<String> location;
    /**
     * 农作物
     */
    private List<String> crop;
    /**
     * 农机找活名称
     */
    private String name;
    /**
     * 农机类型id
     */
    private String typeId;
    /**
     * 农作物id
     */
    private List<Long> cropId;
    /**
     * 省市前缀
     */
    private String addressPrefix;

    public String getAddressPrefix() {
        return addressPrefix;
    }

    public void setAddressPrefix(String addressPrefix) {
        this.addressPrefix = addressPrefix;
    }

    public String getTypeId() {
        return typeId;
    }

    public void setTypeId(String typeId) {
        this.typeId = typeId;
    }

    public List<Long> getCropId() {
        return cropId;
    }

    public void setCropId(List<Long> cropId) {
        this.cropId = cropId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTypeName() {
        return typeName;
    }

    public void setTypeName(String typeName) {
        this.typeName = typeName;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public int getStatus() {
        return status;
    }

    public void setStatus(int status) {
        this.status = status;
    }

    public String getCreateBy() {
        return createBy;
    }

    public void setCreateBy(String createBy) {
        this.createBy = createBy;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public String getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(String updateBy) {
        this.updateBy = updateBy;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }

    public boolean isHavingGrainCarrier() {
        return havingGrainCarrier;
    }

    public void setHavingGrainCarrier(boolean havingGrainCarrier) {
        this.havingGrainCarrier = havingGrainCarrier;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public List<String> getImage() {
        return image;
    }

    public void setImage(List<String> image) {
        this.image = image;
    }

    public List<String> getLocation() {
        return location;
    }

    public void setLocation(List<String> location) {
        this.location = location;
    }

    public List<String> getCrop() {
        return crop;
    }

    public void setCrop(List<String> crop) {
        this.crop = crop;
    }

    /** 适用作业类型 ID，逗号分隔（如 "4001,4002"），对应 work 表 */
    private String workTypeIds;
    /** 适用作业类型名称，逗号分隔（由前端或服务端按 ID 映射） */
    private String workTypeNames;
    /** 今日作业面积（亩）：该机手手机号下今天已结束作业单的核算面积合计 */
    private java.math.BigDecimal todayArea;
    /** 今日作业效率（亩/小时） */
    private java.math.BigDecimal efficiency;
    /** 累计作业面积（亩） */
    private java.math.BigDecimal totalArea;

    /** 作业状态：作业中 / 闲置（按该手机号是否存在进行中的作业单推导） */
    private String workStatus;
    /** 所属片区 */
    private Long deptId;
    private String deptName;
    /** 机手（按联系方式匹配机手账号） */
    private String operatorName;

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

    public String getOperatorName() {
        return operatorName;
    }

    public void setOperatorName(String operatorName) {
        this.operatorName = operatorName;
    }

    public String getWorkStatus() {
        return workStatus;
    }

    public void setWorkStatus(String workStatus) {
        this.workStatus = workStatus;
    }

    public java.math.BigDecimal getTodayArea() {
        return todayArea;
    }

    public void setTodayArea(java.math.BigDecimal todayArea) {
        this.todayArea = todayArea;
    }

    public java.math.BigDecimal getEfficiency() {
        return efficiency;
    }

    public void setEfficiency(java.math.BigDecimal efficiency) {
        this.efficiency = efficiency;
    }

    public java.math.BigDecimal getTotalArea() {
        return totalArea;
    }

    public void setTotalArea(java.math.BigDecimal totalArea) {
        this.totalArea = totalArea;
    }

    public String getWorkTypeIds() {
        return workTypeIds;
    }

    public void setWorkTypeIds(String workTypeIds) {
        this.workTypeIds = workTypeIds;
    }

    public String getWorkTypeNames() {
        return workTypeNames;
    }

    public void setWorkTypeNames(String workTypeNames) {
        this.workTypeNames = workTypeNames;
    }

    @Override
    public String toString() {
        return "AgriculturalMachineryVO{" +
                "id='" + id + '\'' +
                ", typeName='" + typeName + '\'' +
                ", phoneNumber='" + phoneNumber + '\'' +
                ", status=" + status +
                ", createBy='" + createBy + '\'' +
                ", createTime=" + createTime +
                ", updateBy='" + updateBy + '\'' +
                ", updateTime=" + updateTime +
                ", havingGrainCarrier=" + havingGrainCarrier +
                ", endTime=" + endTime +
                ", image=" + image +
                ", location=" + location +
                ", crop=" + crop +
                '}';
    }
}
