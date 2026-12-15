package com.agri.cms.system.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * @author 姚锦伦
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FarmWorkVO {
    /**
     * 农事作业id
     */
    private String id;
    /**
     * 作业名称
     */
    private String name;
    /**
     * 作业亩数（计划面积）
     */
    private BigDecimal area;
    /**
     * 实际完成面积（亩）：该农活下已归档作业单 GPS 核算面积合计，未核算前为 null
     */
    private BigDecimal actualArea;
    /**
     * 期限时间
     */
    private LocalDateTime endTime;
    /**
     * 联系方式
     */
    private String phoneNumber;
    /**
     * 创建时间
     */
    private LocalDateTime createTime;
    /**
     * 创建者（账号/手机号，兼容旧前端）
     */
    private String createBy;
    /**
     * 创建者昵称（发布方展示用，如「陈有福」）
     */
    private String createByName;
    /**
     * 状态
     */
    private Integer status;
    /**
     * 当前进行中的派单状态：DISPATCHED 待接单 / ACCEPTED 已接单；为空表示尚未派单。
     * 农活自身 status 在完成后才变 3，光看 status 会把已接单的任务仍显示成可接单。
     */
    private String dispatchStatus;
    /**
     * 进行中的派单主键（长整型，序列化为字符串避免前端精度丢失）
     */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long dispatchId;
    /**
     * 进行中派单的接单机手昵称
     */
    private String dispatchAssigneeNick;
    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
    /**
     * 更新者
     */
    private String updateBy;
    /**
     * 作物id
     */
    private List<Long> cropId;
    /**
     * 作业类型id
     */
    private List<Long> workTypeId;
    /**
     * 地块id
     */
//    @JsonSerialize(using= ToStringSerializer.class)
    private List<String> landPlotId;
    /**
     * 作物名
     */
    private List<String> cropName;
    /**
     * 作业类型名
     */
    private List<String> workTypeName;
    /**
     * 地块名
     */
    private List<String> landPlotName;
    /**
     * 地块图片
     */
    private List<String> landPlotImage;
    private List<String> landAddress;

    public List<Long> getCropId() {
        return cropId;
    }

    public void setCropId(List<Long> cropId) {
        this.cropId = cropId;
    }

    public List<Long> getWorkTypeId() {
        return workTypeId;
    }

    public void setWorkTypeId(List<Long> workTypeId) {
        this.workTypeId = workTypeId;
    }

    public List<String> getLandPlotId() {
        return landPlotId;
    }

    public void setLandPlotId(List<String> landPlotId) {
        this.landPlotId = landPlotId;
    }

    public List<String> getCropName() {
        return cropName;
    }

    public void setCropName(List<String> cropName) {
        this.cropName = cropName;
    }

    public List<String> getWorkTypeName() {
        return workTypeName;
    }

    public void setWorkTypeName(List<String> workTypeName) {
        this.workTypeName = workTypeName;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getArea() {
        return area;
    }

    public void setArea(BigDecimal area) {
        this.area = area;
    }

    public BigDecimal getActualArea() {
        return actualArea;
    }

    public void setActualArea(BigDecimal actualArea) {
        this.actualArea = actualArea;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public String getCreateBy() {
        return createBy;
    }

    public void setCreateBy(String createBy) {
        this.createBy = createBy;
    }

    public String getCreateByName() {
        return createByName;
    }

    public void setCreateByName(String createByName) {
        this.createByName = createByName;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }

    public String getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(String updateBy) {
        this.updateBy = updateBy;
    }

    public List<String> getLandPlotName() {
        return landPlotName;
    }

    public void setLandPlotName(List<String> landPlotName) {
        this.landPlotName = landPlotName;
    }

    public List<String> getLandAddress() {
        return landAddress;
    }

    public void setLandAddress(List<String> landAddress) {
        this.landAddress = landAddress;
    }

    public List<String> getLandPlotImage() {
        return landPlotImage;
    }

    public void setLandPlotImage(List<String> landPlotImage) {
        this.landPlotImage = landPlotImage;
    }

    public String getDispatchStatus() {
        return dispatchStatus;
    }

    public void setDispatchStatus(String dispatchStatus) {
        this.dispatchStatus = dispatchStatus;
    }

    public Long getDispatchId() {
        return dispatchId;
    }

    public void setDispatchId(Long dispatchId) {
        this.dispatchId = dispatchId;
    }

    public String getDispatchAssigneeNick() {
        return dispatchAssigneeNick;
    }

    public void setDispatchAssigneeNick(String dispatchAssigneeNick) {
        this.dispatchAssigneeNick = dispatchAssigneeNick;
    }
}
