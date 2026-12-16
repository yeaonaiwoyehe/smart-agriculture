package com.agri.cms.system.domain.vo;

/**
 * 地块台账按行政村/片区聚合统计行。
 * name：行政村名称或片区名称；plotCount：地块数；area：合计面积（亩）。
 */
public class LandLedgerGroupStat {
    private String name;
    private Long plotCount;
    private Double area;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getPlotCount() {
        return plotCount;
    }

    public void setPlotCount(Long plotCount) {
        this.plotCount = plotCount;
    }

    public Double getArea() {
        return area;
    }

    public void setArea(Double area) {
        this.area = area;
    }
}
