package com.agri.cms.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * @author 姚锦伦
 */
@TableName("trajectory_info") // 映射到数据库表名
public class TrajectoryInfo {
    @TableId(value = "trajectory_info_id")
    @NotBlank
    private String trajectoryInfoId;
    @NotBlank
    private String workType;
    private String phoneNumber;
    private Integer width;
    private String createdBy;
    private LocalDateTime createdTime;
    private Short status;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String trajectoryImg;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long plotId;
    /** 关联的农活任务 ID：开工时按工单号或机手认领记录绑定，完工时据此把任务置为已完成 */
    private String farmWorkId;
    /** 管理员强制结束的原因（机手失联、设备异常等），普通完工为空 */
    private String forceEndReason;
    /** 平台按轨迹核算的 GPS 实际有效覆盖面积（亩），归档时回填 */
    private BigDecimal area;
    /** 农户/终端开工时登记（或自算后上报）的作业面积（亩），用于和 GPS 实际面积算差异率 */
    private BigDecimal reportedArea;
    /** 是否暂停中：暂停期间不上报轨迹点、不计入作业时长；作业单仍保持进行中，可继续作业 */
    private Boolean paused;
    /** 当前暂停开始时间（仅 paused=true 时有效） */
    private LocalDateTime pausedAt;
    /** 已累计的暂停秒数（不含当前暂停段），用于计算净作业时长 */
    private Long pausedSeconds;

    public String getTrajectoryInfoId() {
        return trajectoryInfoId;
    }

    public void setTrajectoryInfoId(String trajectoryInfoId) {
        this.trajectoryInfoId = trajectoryInfoId;
    }

    public LocalDateTime getCreatedTime() {
        return createdTime;
    }

    public void setCreatedTime(LocalDateTime createdTime) {
        this.createdTime = createdTime;
    }

    public Short getStatus() {
        return status;
    }

    public void setStatus(Short status) {
        this.status = status;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }


    public Long getPlotId() {
        return plotId;
    }

    public void setPlotId(Long plotId) {
        this.plotId = plotId;
    }

    public String getTrajectoryImg() {
        return trajectoryImg;
    }

    public void setTrajectoryImg(String trajectoryImg) {
        this.trajectoryImg = trajectoryImg;
    }

    public String getTrajectoryId() {
        return trajectoryInfoId;
    }

    public void setTrajectoryId(String trajectoryId) {
        this.trajectoryInfoId = trajectoryId;
    }

    public String getWorkType() {
        return workType;
    }

    public void setWorkType(String workType) {
        this.workType = workType;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public Integer getWidth() {
        return width;
    }

    public void setWidth(Integer width) {
        this.width = width;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public BigDecimal getArea() {
        return area;
    }

    public void setArea(BigDecimal area) {
        this.area = area;
    }

    public BigDecimal getReportedArea() {
        return reportedArea;
    }

    public void setReportedArea(BigDecimal reportedArea) {
        this.reportedArea = reportedArea;
    }

    public String getFarmWorkId() {
        return farmWorkId;
    }

    public void setFarmWorkId(String farmWorkId) {
        this.farmWorkId = farmWorkId;
    }

    public String getForceEndReason() {
        return forceEndReason;
    }

    public void setForceEndReason(String forceEndReason) {
        this.forceEndReason = forceEndReason;
    }

    public Boolean getPaused() {
        return paused;
    }

    public void setPaused(Boolean paused) {
        this.paused = paused;
    }

    public LocalDateTime getPausedAt() {
        return pausedAt;
    }

    public void setPausedAt(LocalDateTime pausedAt) {
        this.pausedAt = pausedAt;
    }

    public Long getPausedSeconds() {
        return pausedSeconds;
    }

    public void setPausedSeconds(Long pausedSeconds) {
        this.pausedSeconds = pausedSeconds;
    }
}