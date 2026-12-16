package com.agri.cms.system.domain.vo;

import java.util.List;

/**
 * 地块台账概览：当前筛选条件下的地块数/面积/编码/演示状态汇总，
 * 以及可选的行政村、片区列表（供筛选下拉使用）。
 */
public class LandLedgerOverview {
    private Long total;
    private Double area;
    private Long codedCount;
    private Long demoCount;
    private Long pendingCount;
    private List<LandLedgerGroupStat> villages;
    private List<LandLedgerGroupStat> districts;

    public Long getTotal() {
        return total;
    }

    public void setTotal(Long total) {
        this.total = total;
    }

    public Double getArea() {
        return area;
    }

    public void setArea(Double area) {
        this.area = area;
    }

    public Long getCodedCount() {
        return codedCount;
    }

    public void setCodedCount(Long codedCount) {
        this.codedCount = codedCount;
    }

    public Long getDemoCount() {
        return demoCount;
    }

    public void setDemoCount(Long demoCount) {
        this.demoCount = demoCount;
    }

    public Long getPendingCount() {
        return pendingCount;
    }

    public void setPendingCount(Long pendingCount) {
        this.pendingCount = pendingCount;
    }

    public List<LandLedgerGroupStat> getVillages() {
        return villages;
    }

    public void setVillages(List<LandLedgerGroupStat> villages) {
        this.villages = villages;
    }

    public List<LandLedgerGroupStat> getDistricts() {
        return districts;
    }

    public void setDistricts(List<LandLedgerGroupStat> districts) {
        this.districts = districts;
    }
}
