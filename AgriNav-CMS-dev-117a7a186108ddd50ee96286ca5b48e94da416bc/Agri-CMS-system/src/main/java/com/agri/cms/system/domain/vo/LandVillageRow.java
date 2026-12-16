package com.agri.cms.system.domain.vo;

/**
 * 行政村字典行：land_plot_group 中 group_type=VILLAGE 的分组，附带当前地块数与面积。
 */
public class LandVillageRow {
    private String code;
    private String name;
    private Long plotCount;
    private Double area;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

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
