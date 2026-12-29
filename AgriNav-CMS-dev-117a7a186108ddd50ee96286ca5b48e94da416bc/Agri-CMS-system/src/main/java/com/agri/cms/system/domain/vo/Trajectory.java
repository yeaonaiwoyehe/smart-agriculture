package com.agri.cms.system.domain.vo;

import com.agri.cms.system.domain.TrajectoryExclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class Trajectory {
    private String trajectoryInfoId;
    /**
     * 手机号
     */
    private String phoneNumber;
    /**
     * 农机手昵称（按 phoneNumber 反查系统用户，如「农机手1」）
     */
    private String operatorName;
    /**
     * 作业类型
     */
    @NotNull(message = "作业类型不能为空")
    private String workType;
    /**
     * 作物
     */
    @NotNull(message = "作物不能为空")
    private String crop;
    /**
     * 位置
     */
    @NotNull(message = "位置不能为空")
    private String location;
    /**
     * 幅宽
     */
    private int width;
    /**
     * 地块id（19 位雪花 ID 按字符串下发，避免前端精度丢失）
     */
    @JsonSerialize(using = ToStringSerializer.class)
    private long plotId;
    /**
     * 点集
     */
    private List<Point> points;
    /**
     * 轨迹图片
     */
    private String trajectoryImg;
    /**
     * 平台按轨迹核算的 GPS 实际有效覆盖面积（亩）
     */
    private BigDecimal area;
    /**
     * 农户/终端上报的作业面积（亩）
     */
    private BigDecimal reportedArea;
    /**
     * 地块登记面积（亩，关联 land_plot）
     */
    private BigDecimal landArea;
    /**
     * 面积差异率（百分数）：(上报面积 - GPS 实际面积) / 上报面积 * 100；上报面积为空或 0 时为 null
     */
    private BigDecimal diffRate;
    /**
     * 排除区域
     */
    private List<TrajectoryExclude> trajectoryExclude;
    /**
     * 是否正式归档：true 表示已生成正式轨迹并回填核算面积；暂存预估时为 false
     */
    private Boolean archived;
    /**
     * 未归档时按暂存点预估的面积（亩，幅宽去重、不做地块裁剪），仅用于归档前参考；正式面积见 area
     */
    private BigDecimal estimateArea;

    public String getTrajectoryImg() {
        return trajectoryImg;
    }

    public void setTrajectoryImg(String trajectoryImg) {
        this.trajectoryImg = trajectoryImg;
    }

    /**
     * 开始时间
     */
    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;

    /**
     * 结束时间
     */
    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;

    /** 对应农活（farm_work）ID，用于 App 从任务跳作业单 */
    private String farmWorkId;

    /** 是否暂停中：作业单仍进行中，但暂停期间不上报轨迹点、不计入作业时长 */
    private Boolean paused;
    /** 当前暂停开始时间（仅 paused=true 时有效） */
    private LocalDateTime pausedAt;
    /** 已累计暂停秒数（不含当前暂停段） */
    private Long pausedSeconds;

    /**
     * 认证码
     */
    public String getTrajectoryInfoId() {
        return trajectoryInfoId;
    }

    public void setTrajectoryInfoId(String trajectoryInfoId) {
        this.trajectoryInfoId = trajectoryInfoId;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getWorkType() {
        return workType;
    }

    public void setWorkType(String workType) {
        this.workType = workType;
    }

    public String getCrop() {
        return crop;
    }

    public void setCrop(String crop) {
        this.crop = crop;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public long getPlotId() {
        return plotId;
    }

    public void setPlotId(long plotId) {
        this.plotId = plotId;
    }

    public List<Point> getPoints() {
        return points;
    }

    public void setPoints(List<Point> points) {
        this.points = points;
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

    public BigDecimal getLandArea() {
        return landArea;
    }

    public void setLandArea(BigDecimal landArea) {
        this.landArea = landArea;
    }

    public BigDecimal getDiffRate() {
        return diffRate;
    }

    public void setDiffRate(BigDecimal diffRate) {
        this.diffRate = diffRate;
    }

    public List<TrajectoryExclude> getTrajectoryExclude() {
        return trajectoryExclude;
    }

    public void setTrajectoryExclude(List<TrajectoryExclude> trajectoryExclude) {
        this.trajectoryExclude = trajectoryExclude;
    }

    public Boolean getArchived() {
        return archived;
    }

    public void setArchived(Boolean archived) {
        this.archived = archived;
    }

    public BigDecimal getEstimateArea() {
        return estimateArea;
    }

    public void setEstimateArea(BigDecimal estimateArea) {
        this.estimateArea = estimateArea;
    }

    public Trajectory() {
    }

    public String getFarmWorkId() {
        return farmWorkId;
    }

    public void setFarmWorkId(String farmWorkId) {
        this.farmWorkId = farmWorkId;
    }

    public String getOperatorName() {
        return operatorName;
    }

    public void setOperatorName(String operatorName) {
        this.operatorName = operatorName;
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