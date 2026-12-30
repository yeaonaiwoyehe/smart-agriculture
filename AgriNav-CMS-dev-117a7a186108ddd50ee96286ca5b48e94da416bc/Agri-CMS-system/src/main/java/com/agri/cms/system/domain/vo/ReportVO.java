package com.agri.cms.system.domain.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * B-13 统计报表返回结构（对应 MP-05 报表页）。
 *
 * <p>字段命名与前端 {@code Agri-CMS-ui-v3/src/views/report/Report.vue} 期望的结构保持一致：
 * kpi / trend7 / trend6m / district / machineEff / operator / anomalyRate。</p>
 *
 * <p>统计分母或效率时长缺失时，对应比率为 null；实际日期和异常判定覆盖率单独返回。</p>
 */
public class ReportVO {

    /** 统计区间口径说明，供前端展示，避免口径歧义。 */
    public record FilterOption(String value, String label) { }
    public record FilterOptions(List<FilterOption> districts, List<FilterOption> workTypes,
                                List<FilterOption> operators) { }

    private FilterOptions filterOptions;
    private String scope;
    private String startDate;
    private String endDate;
    private boolean hasData;
    private int trajectoryCount;
    private int anomalyChecked;
    /** 确认类异常作业单数（系统/人工剔除、定位跳点、严重超速），计入异常率 */
    private int anomalyAbnormal;
    /** 疑似类作业单数（仅命中推断超速/疑似转场/归档断点等提示规则），不计入异常率 */
    private int anomalySuspected;
    private final List<String> warnings = new ArrayList<>();

    private Kpi kpi = new Kpi();
    private Trend trend7 = new Trend();
    private Trend6m trend6m = new Trend6m();
    private List<District> district = new ArrayList<>();
    private List<MachineEff> machineEff = new ArrayList<>();
    private List<Operator> operator = new ArrayList<>();
    private List<NameValue> anomalyRate = new ArrayList<>();

    public FilterOptions getFilterOptions() {
        return filterOptions;
    }

    public void setFilterOptions(FilterOptions filterOptions) {
        this.filterOptions = filterOptions;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public String getStartDate() {
        return startDate;
    }

    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    public boolean isHasData() {
        return hasData;
    }

    public void setHasData(boolean hasData) {
        this.hasData = hasData;
    }

    public int getTrajectoryCount() {
        return trajectoryCount;
    }

    public void setTrajectoryCount(int trajectoryCount) {
        this.trajectoryCount = trajectoryCount;
    }

    public int getAnomalyChecked() {
        return anomalyChecked;
    }

    public void setAnomalyChecked(int anomalyChecked) {
        this.anomalyChecked = anomalyChecked;
    }

    public int getAnomalyAbnormal() {
        return anomalyAbnormal;
    }

    public void setAnomalyAbnormal(int anomalyAbnormal) {
        this.anomalyAbnormal = anomalyAbnormal;
    }

    public int getAnomalySuspected() {
        return anomalySuspected;
    }

    public void setAnomalySuspected(int anomalySuspected) {
        this.anomalySuspected = anomalySuspected;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public Kpi getKpi() {
        return kpi;
    }

    public void setKpi(Kpi kpi) {
        this.kpi = kpi;
    }

    public Trend getTrend7() {
        return trend7;
    }

    public void setTrend7(Trend trend7) {
        this.trend7 = trend7;
    }

    public Trend6m getTrend6m() {
        return trend6m;
    }

    public void setTrend6m(Trend6m trend6m) {
        this.trend6m = trend6m;
    }

    public List<District> getDistrict() {
        return district;
    }

    public void setDistrict(List<District> district) {
        this.district = district;
    }

    public List<MachineEff> getMachineEff() {
        return machineEff;
    }

    public void setMachineEff(List<MachineEff> machineEff) {
        this.machineEff = machineEff;
    }

    public List<Operator> getOperator() {
        return operator;
    }

    public void setOperator(List<Operator> operator) {
        this.operator = operator;
    }

    public List<NameValue> getAnomalyRate() {
        return anomalyRate;
    }

    public void setAnomalyRate(List<NameValue> anomalyRate) {
        this.anomalyRate = anomalyRate;
    }

    /** KPI 指标卡：作业进度、农机效率、异常率、复核率，以及面积/金额。 */
    public static class Kpi {
        /** 累计作业面积（亩） */
        private BigDecimal totalArea = BigDecimal.ZERO;
        /** 平均效率（亩/小时） */
        private BigDecimal avgEfficiency;
        /** 异常率（%）：已判定作业中有异常证据的作业单占比 */
        private BigDecimal abnormalRate;
        /** 复核率（%）：有复核申请的作业单占比 */
        private BigDecimal reviewRate;
        /** 结算金额（万元） */
        private BigDecimal settleAmount = BigDecimal.ZERO;
        /** 任务完成率（%）：已完成派单 / 未取消派单 */
        private BigDecimal taskCompletion;

        public BigDecimal getTotalArea() {
            return totalArea;
        }

        public void setTotalArea(BigDecimal totalArea) {
            this.totalArea = totalArea;
        }

        public BigDecimal getAvgEfficiency() {
            return avgEfficiency;
        }

        public void setAvgEfficiency(BigDecimal avgEfficiency) {
            this.avgEfficiency = avgEfficiency;
        }

        public BigDecimal getAbnormalRate() {
            return abnormalRate;
        }

        public void setAbnormalRate(BigDecimal abnormalRate) {
            this.abnormalRate = abnormalRate;
        }

        public BigDecimal getReviewRate() {
            return reviewRate;
        }

        public void setReviewRate(BigDecimal reviewRate) {
            this.reviewRate = reviewRate;
        }

        public BigDecimal getSettleAmount() {
            return settleAmount;
        }

        public void setSettleAmount(BigDecimal settleAmount) {
            this.settleAmount = settleAmount;
        }

        public BigDecimal getTaskCompletion() {
            return taskCompletion;
        }

        public void setTaskCompletion(BigDecimal taskCompletion) {
            this.taskCompletion = taskCompletion;
        }
    }

    /** 近 7 天趋势：有效作业面积（亩）与异常任务数。 */
    public static class Trend {
        private List<String> days = new ArrayList<>();
        private List<BigDecimal> area = new ArrayList<>();
        private List<Integer> tasks = new ArrayList<>();
        private List<Integer> abnormal = new ArrayList<>();

        public List<String> getDays() {
            return days;
        }

        public void setDays(List<String> days) {
            this.days = days;
        }

        public List<BigDecimal> getArea() {
            return area;
        }

        public void setArea(List<BigDecimal> area) {
            this.area = area;
        }

        public List<Integer> getTasks() {
            return tasks;
        }

        public void setTasks(List<Integer> tasks) {
            this.tasks = tasks;
        }

        public List<Integer> getAbnormal() {
            return abnormal;
        }

        public void setAbnormal(List<Integer> abnormal) {
            this.abnormal = abnormal;
        }
    }

    /** 近 6 月趋势：作业面积（亩）与结算金额（万元）。 */
    public static class Trend6m {
        private List<String> months = new ArrayList<>();
        private List<BigDecimal> area = new ArrayList<>();
        private List<BigDecimal> amount = new ArrayList<>();

        public List<String> getMonths() {
            return months;
        }

        public void setMonths(List<String> months) {
            this.months = months;
        }

        public List<BigDecimal> getArea() {
            return area;
        }

        public void setArea(List<BigDecimal> area) {
            this.area = area;
        }

        public List<BigDecimal> getAmount() {
            return amount;
        }

        public void setAmount(List<BigDecimal> amount) {
            this.amount = amount;
        }
    }

    /** 片区维度：作业面积、派单完成率、平均效率、异常数、复核申请作业数。 */
    public static class District {
        private String name;
        private BigDecimal area = BigDecimal.ZERO;
        /** 派单完成率（%）：该片区已完成派单 / 未取消派单 */
        private BigDecimal rate;
        /** 平均效率（亩/小时） */
        private BigDecimal eff;
        private Integer abnormal;
        private Integer review = 0;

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

        public BigDecimal getRate() {
            return rate;
        }

        public void setRate(BigDecimal rate) {
            this.rate = rate;
        }

        public BigDecimal getEff() {
            return eff;
        }

        public void setEff(BigDecimal eff) {
            this.eff = eff;
        }

        public Integer getAbnormal() {
            return abnormal;
        }

        public void setAbnormal(Integer abnormal) {
            this.abnormal = abnormal;
        }

        public Integer getReview() {
            return review;
        }

        public void setReview(Integer review) {
            this.review = review;
        }
    }

    /** 按派单确定农机，仅面积与时长均可用的作业参与效率计算。 */
    public static class MachineEff {
        private String name;
        private String model;
        private BigDecimal eff;
        private int tasks;
        private int measured;

        public int getTasks() { return tasks; }
        public void setTasks(int tasks) { this.tasks = tasks; }
        public int getMeasured() { return measured; }
        public void setMeasured(int measured) { this.measured = measured; }
        private BigDecimal area = BigDecimal.ZERO;
        private BigDecimal hours = BigDecimal.ZERO;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public BigDecimal getEff() {
            return eff;
        }

        public void setEff(BigDecimal eff) {
            this.eff = eff;
        }

        public BigDecimal getArea() {
            return area;
        }

        public void setArea(BigDecimal area) {
            this.area = area;
        }

        public BigDecimal getHours() {
            return hours;
        }

        public void setHours(BigDecimal hours) {
            this.hours = hours;
        }
    }

    /** 机手工作量：按作业单手机号聚合。 */
    public static class Operator {
        private String name;
        private String district;
        private BigDecimal area = BigDecimal.ZERO;
        private Integer tasks = 0;
        /** 达标率（%）：该机手作业单中无异常剔除的占比 */
        private Integer rate;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDistrict() {
            return district;
        }

        public void setDistrict(String district) {
            this.district = district;
        }

        public BigDecimal getArea() {
            return area;
        }

        public void setArea(BigDecimal area) {
            this.area = area;
        }

        public Integer getTasks() {
            return tasks;
        }

        public void setTasks(Integer tasks) {
            this.tasks = tasks;
        }

        public Integer getRate() {
            return rate;
        }

        public void setRate(Integer rate) {
            this.rate = rate;
        }
    }

    /** 通用名称-数值对，用于异常类型分布等饼图。 */
    public static class NameValue {
        private String name;
        private Integer value;

        public NameValue() {
        }

        public NameValue(String name, Integer value) {
            this.name = name;
            this.value = value;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getValue() {
            return value;
        }

        public void setValue(Integer value) {
            this.value = value;
        }
    }
}
