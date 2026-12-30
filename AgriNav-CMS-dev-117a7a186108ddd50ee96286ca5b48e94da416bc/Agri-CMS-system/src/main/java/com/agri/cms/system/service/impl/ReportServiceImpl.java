package com.agri.cms.system.service.impl;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.system.domain.vo.ReportVO;
import com.agri.cms.system.mapper.LandPlotGroupingMapper;
import com.agri.cms.system.mapper.ReportMapper;
import com.agri.cms.system.mapper.ReportMapper.Filter;
import com.agri.cms.system.mapper.ReportMapper.Scope;
import com.agri.cms.system.mapper.ReportMapper.Window;
import com.agri.cms.system.mapper.TrajectoryCorrectionMapper;
import com.agri.cms.system.service.DataScopeService;
import com.agri.cms.system.service.ReportService;
import com.agri.cms.system.service.playback.PlaybackModels.Actor;
import com.agri.cms.system.service.playback.PlaybackModels.Query;
import com.agri.cms.system.service.playback.TrajectoryAnomalyService;
import com.agri.cms.system.service.playback.TrajectoryPlaybackService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ReportServiceImpl implements ReportService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10_000);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ARCHIVES = 200;
    private static final int MAX_ARCHIVED_POINTS = 250_000;
    /** 确认类异常：系统/人工剔除、定位跳点、严重超速；其余规则只作为疑似提示，不计入异常率。 */
    private static final Set<String> HARD_ANOMALY_TYPES =
            Set.of("系统剔除片段", "人工标记点", "人工剔除点", "定位跳点", "严重超速");
    /** 农机田间作业不可能持续超过 60 km/h；超过该速度视为严重超速（确认类），20~60 仅作疑似提示。 */
    private static final double SEVERE_OVERSPEED_KMH = 60.0;

    private final ReportMapper reportMapper;
    private final LandPlotGroupingMapper plotGrouping;
    private final ReportFilterCatalog filterCatalog;
    private final TrajectoryCorrectionMapper correctionMapper;
    private final TrajectoryAnomalyService anomalyService;
    private final DataScopeService dataScopeService;

    public ReportServiceImpl(ReportMapper reportMapper, TrajectoryCorrectionMapper correctionMapper,
                             TrajectoryAnomalyService anomalyService, LandPlotGroupingMapper plotGrouping,
                             ReportFilterCatalog filterCatalog, DataScopeService dataScopeService) {
        this.reportMapper = reportMapper;
        this.correctionMapper = correctionMapper;
        this.anomalyService = anomalyService;
        this.plotGrouping = plotGrouping;
        this.filterCatalog = filterCatalog;
        this.dataScopeService = dataScopeService;
    }

    @Override
    public ReportVO buildReport(String dimension, LocalDate start, LocalDate end, Actor actor, Criteria criteria) {
        if (actor == null || actor.userId() <= 0) {
            throw new ServiceException("请先登录", 401);
        }
        String dim = dimension == null ? "week" : dimension;
        if (!List.of("week", "month", "quarter").contains(dim)) {
            throw new ServiceException("统计维度只支持 week、month、quarter", 400);
        }

        if (start == null && end == null) {
            end = LocalDate.now(BUSINESS_ZONE);
            start = switch (dim) {
                case "month" -> end.withDayOfMonth(1);
                case "quarter" -> LocalDate.of(end.getYear(), ((end.getMonthValue() - 1) / 3) * 3 + 1, 1);
                default -> end.minusDays(6);
            };
        } else if (start == null || end == null || start.isAfter(end)
                || start.getYear() < 1 || end.getYear() > 9999 || ChronoUnit.DAYS.between(start, end) >= 366) {
            throw new ServiceException("请提供先后有序、跨度不超过 366 天的起止日期", 400);
        }

        String district = filterValue(criteria.district(), 160);
        String type = filterValue(criteria.workType(), 100);
        String operator = filterValue(criteria.operator(), 80);
        LoginScope loginScope = LoginScope.current();
        // 全量：超管/公司管理员；财务：全量（PRD「报表与效率分析：受限」指只读、不含下钻，
        // 数据范围与 sys_role.data_scope=1 及结算/单价口径一致）；队长走片区；其余角色走本人。
        boolean fullScope = loginScope.isFullScope() || loginScope.isFinance();
        boolean deptScoped = loginScope.isTeamLeader();
        List<String> deptPhones = deptScoped
                ? dataScopeService.listPhonesByDept(loginScope.getDeptId()) : List.of();
        List<String> deptUserIds = deptScoped
                ? dataScopeService.listUserIdsByDept(loginScope.getDeptId()) : List.of();
        Scope scope = new Scope(fullScope, Long.toString(actor.userId()), actor.phone(),
                deptScoped, deptPhones, deptUserIds);
        boolean groupsReady = plotGrouping.isReady();
        Window optionsWindow = window(start, end, scope, Filter.ALL, groupsReady);
        var catalog = filterCatalog.build(reportMapper.selectFilterCatalog(optionsWindow));
        var worker = catalog.bySelection().getOrDefault(operator == null ? "" : operator,
                new ReportFilterCatalog.Operator(null, null, ""));
        Filter filter = new Filter(district, type, operator != null, worker.accountId(), worker.phone());
        Window selected = window(start, end, scope, filter, groupsReady);
        LocalDate trendStart = end.minusDays(6);
        if (start.isAfter(trendStart)) {
            trendStart = start;
        }
        Map<String, Object> trajectory = reportMapper.selectKpi(selected);
        Map<String, Object> settlement = reportMapper.selectSettlementKpi(selected);
        List<Map<String, Object>> dispatches = reportMapper.selectDispatchCompletion(selected);
        int dispatched = dispatches.stream().mapToInt(row -> integer(row, "total")).sum();
        int completed = dispatches.stream().mapToInt(row -> integer(row, "done")).sum();
        int taskCount = integer(trajectory, "tasks");

        ReportVO report = new ReportVO();
        report.setFilterOptions(catalog.options());
        report.setStartDate(start.toString());
        report.setEndDate(end.toString());
        String scopeLabel = scope.admin() ? "全平台" : (scope.deptScoped() ? "本片区" : "本人可见数据");
        report.setScope(start + " 至 " + end + " · " + scopeLabel);
        report.setHasData(taskCount + dispatched + integer(settlement, "entries") > 0);
        report.setTrajectoryCount(taskCount);

        List<Assessment> all = assessAnomalies(selected, actor, report.getWarnings());
        List<Assessment> inPeriod = all;
        Counts anomaly = counts(inPeriod);
        report.setAnomalyChecked(anomaly.checked());
        report.setAnomalyAbnormal(anomaly.abnormal());
        report.setAnomalySuspected(anomaly.suspected());
        if (taskCount > 0) {
            int unchecked = taskCount - anomaly.checked();
            StringBuilder note = new StringBuilder("异常率按确认类异常单 ÷ 已判定作业单计算：已判定 ")
                    .append(anomaly.checked()).append(" 张（确认类异常 ").append(anomaly.abnormal())
                    .append(" 张；疑似类提示 ").append(anomaly.suspected()).append(" 张，仅作复核提示、不计入异常率）");
            if (unchecked > 0) {
                note.append("；另有 ").append(unchecked).append(" 张缺少可用归档轨迹或超出在线分析上限，未参与判定");
            }
            note.append("。");
            report.getWarnings().add(note.toString());
        }

        ReportVO.Kpi kpi = new ReportVO.Kpi();
        kpi.setTotalArea(decimal(trajectory, "area"));
        kpi.setAvgEfficiency(efficiency(trajectory));
        kpi.setAbnormalRate(percent(anomaly.abnormal(), anomaly.checked()));
        kpi.setReviewRate(percent(integer(trajectory, "review"), taskCount));
        kpi.setTaskCompletion(percent(completed, dispatched));
        kpi.setSettleAmount(decimal(settlement, "amount").divide(TEN_THOUSAND, 2, RoundingMode.HALF_UP));
        report.setKpi(kpi);
        report.setTrend7(buildTrend7(trendStart, end, selected, all));
        report.setTrend6m(buildTrend6m(start, end, selected));
        report.setDistrict(buildDistricts(selected, dispatches, inPeriod));
        report.setMachineEff(buildMachines(selected));
        report.setOperator(buildOperators(selected, inPeriod, catalog.labelsByPhone()));
        report.setAnomalyRate(buildAnomalyTypes(inPeriod));
        return report;
    }

    private List<Assessment> assessAnomalies(Window window, Actor actor, List<String> warnings) {
        Map<String, Map<String, Object>> corrections = Map.of();
        if (correctionMapper.tableAvailable()) {
            corrections = indexBy(reportMapper.selectCurrentCorrections(window), "id");
        } else {
            warnings.add("人工修正表尚未初始化，异常统计暂不含人工修正。");
        }

        List<Assessment> result = new ArrayList<>();
        int archivesRead = 0;
        int pointsRead = 0;
        for (Map<String, Object> row : reportMapper.selectAnomalyOrders(window)) {
            String id = text(row, "id");
            Map<String, Integer> types = new LinkedHashMap<>();
            addType(types, "系统剔除片段", integer(row, "excluded"));
            Map<String, Object> correction = corrections.getOrDefault(id, Map.of());
            addType(types, "人工标记点", integer(correction, "marked"));
            addType(types, "人工剔除点", integer(correction, "excluded"));

            boolean analyzed = false;
            int points = integer(row, "point_count");
            // ST_NPoints 可能包含一个闭合点；播放器按实际的有效点数限制回放。
            if (points >= 2 && points <= TrajectoryPlaybackService.MAX_POINTS + 1
                    && archivesRead < MAX_ARCHIVES && pointsRead + points <= MAX_ARCHIVED_POINTS) {
                archivesRead++;
                pointsRead += points;
                try {
                    var analysis = anomalyService.analyze(new Query("EFFECTIVE", id, null, null, null), actor);
                    analyzed = analysis.pointCount() >= 2;
                    for (var event : analysis.events()) {
                        addType(types, switch (event.kind()) {
                            case GAP -> "疑似漏采";
                            case ARCHIVE_GAP -> "归档断点";
                            case STOP -> "停留";
                            // 超过 60 km/h 明显超出农机田间作业可能速度，归为确认类；20~60 仅作疑似提示
                            case OVERSPEED -> event.inferredSpeedKmh() != null
                                    && event.inferredSpeedKmh() > SEVERE_OVERSPEED_KMH ? "严重超速" : "推断超速";
                            case GPS_SPIKE -> "定位跳点";
                            case TRANSFER_CANDIDATE -> "疑似转场";
                        }, 1);
                    }
                } catch (ServiceException unavailable) {
                    // 损坏、超长或已失去访问权限的单条归档不能作为无异常的证据。
                }
            }
            boolean hard = types.keySet().stream().anyMatch(HARD_ANOMALY_TYPES::contains);
            result.add(new Assessment(LocalDate.parse(text(row, "day")), text(row, "district"),
                    text(row, "operator_key"), analyzed || !types.isEmpty(), hard, types));
        }
        return result;
    }

    private ReportVO.Trend buildTrend7(LocalDate start, LocalDate end, Window selected, List<Assessment> assessed) {
        Map<String, Map<String, Object>> byDay = indexBy(reportMapper.selectDaily(window(start, end, selected.scope(), selected.filter(), selected.plotGroups())), "day");
        Map<LocalDate, Counts> byDate = new HashMap<>();
        for (Assessment row : assessed) {
            byDate.merge(row.day(), row.counts(), Counts::plus);
        }
        ReportVO.Trend trend = new ReportVO.Trend();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            Map<String, Object> row = byDay.getOrDefault(day.toString(), Map.of());
            int tasks = integer(row, "tasks");
            Counts counts = byDate.getOrDefault(day, Counts.ZERO);
            trend.getDays().add(String.format("%02d-%02d", day.getMonthValue(), day.getDayOfMonth()));
            trend.getArea().add(decimal(row, "area"));
            trend.getTasks().add(tasks);
            trend.getAbnormal().add(tasks > 0 && counts.checked() == 0 ? null : counts.abnormal());
        }
        return trend;
    }

    private ReportVO.Trend6m buildTrend6m(LocalDate selectedStart, LocalDate end, Window selected) {
        LocalDate start = end.withDayOfMonth(1).minusMonths(5);
        if (selectedStart.isAfter(start)) {
            start = selectedStart;
        }
        Window window = window(start, end, selected.scope(), selected.filter(), selected.plotGroups());
        Map<String, Map<String, Object>> area = indexBy(reportMapper.selectMonthlyArea(window), "month");
        Map<String, Map<String, Object>> amount = indexBy(reportMapper.selectMonthlySettlement(window), "month");
        ReportVO.Trend6m trend = new ReportVO.Trend6m();
        for (LocalDate month = start.withDayOfMonth(1); !month.isAfter(end); month = month.plusMonths(1)) {
            String key = String.format("%04d-%02d", month.getYear(), month.getMonthValue());
            trend.getMonths().add(key);
            trend.getArea().add(decimal(area.getOrDefault(key, Map.of()), "area"));
            trend.getAmount().add(decimal(amount.getOrDefault(key, Map.of()), "amount")
                    .divide(TEN_THOUSAND, 2, RoundingMode.HALF_UP));
        }
        return trend;
    }

    private List<ReportVO.District> buildDistricts(Window window, List<Map<String, Object>> dispatches,
                                                  List<Assessment> assessed) {
        Map<String, ReportVO.District> districts = new LinkedHashMap<>();
        Map<String, Counts> byDistrict = new HashMap<>();
        for (Assessment row : assessed) {
            byDistrict.merge(row.district(), row.counts(), Counts::plus);
        }
        for (Map<String, Object> row : reportMapper.selectDistricts(window)) {
            String name = text(row, "district");
            ReportVO.District district = districts.computeIfAbsent(name, ReportServiceImpl::district);
            Counts counts = byDistrict.getOrDefault(name, Counts.ZERO);
            district.setArea(decimal(row, "area"));
            district.setEff(efficiency(row));
            district.setAbnormal(counts.checked() == 0 ? null : counts.abnormal());
            district.setReview(integer(row, "review"));
        }
        for (Map<String, Object> row : dispatches) {
            ReportVO.District district = districts.computeIfAbsent(text(row, "district"), ReportServiceImpl::district);
            district.setRate(percent(integer(row, "done"), integer(row, "total")));
        }
        return new ArrayList<>(districts.values());
    }

    private static ReportVO.District district(String name) {
        ReportVO.District district = new ReportVO.District();
        district.setName(name);
        return district;
    }

    private List<ReportVO.MachineEff> buildMachines(Window window) {
        List<ReportVO.MachineEff> result = new ArrayList<>();
        for (Map<String, Object> row : reportMapper.selectMachineEfficiency(window)) {
            ReportVO.MachineEff machine = new ReportVO.MachineEff();
            machine.setName(text(row, "name"));
            machine.setModel(text(row, "model"));
            machine.setTasks(integer(row, "tasks"));
            machine.setMeasured(integer(row, "measured"));
            if (machine.getMeasured() > 0) {
                machine.setArea(decimal(row, "area"));
                machine.setHours(decimal(row, "hours"));
                machine.setEff(machine.getArea().divide(machine.getHours(), 2, RoundingMode.HALF_UP));
            } else {
                machine.setArea(null);
                machine.setHours(null);
            }
            result.add(machine);
        }
        return result;
    }

    private List<ReportVO.Operator> buildOperators(Window window, List<Assessment> assessed,
                                                   Map<String, String> labelsByPhone) {
        Map<String, Counts> byOperator = new HashMap<>();
        for (Assessment row : assessed) {
            byOperator.merge(row.operator(), row.counts(), Counts::plus);
        }

        List<ReportVO.Operator> result = new ArrayList<>();
        for (Map<String, Object> row : reportMapper.selectOperatorWorkload(window)) {
            String district = text(row, "district");
            String operatorKey = text(row, "operator_key");
            Counts counts = byOperator.getOrDefault(operatorKey, Counts.ZERO);
            ReportVO.Operator operator = new ReportVO.Operator();
            operator.setName(operatorKey.isEmpty() ? "未关联机手"
                    : labelsByPhone.getOrDefault(operatorKey, "机手 " + integer(row, "operator_number")));
            operator.setDistrict(district);
            operator.setArea(decimal(row, "area"));
            operator.setTasks(integer(row, "tasks"));
            BigDecimal rate = percent(counts.checked() - counts.abnormal(), counts.checked());
            operator.setRate(rate == null ? null : rate.intValue());
            result.add(operator);
        }
        return result;
    }

    private static List<ReportVO.NameValue> buildAnomalyTypes(List<Assessment> assessed) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Assessment row : assessed) {
            row.types().forEach((name, count) -> addType(counts, name, count));
        }
        return counts.entrySet().stream().map(entry -> new ReportVO.NameValue(entry.getKey(), entry.getValue())).toList();
    }

    private static Counts counts(List<Assessment> assessed) {
        return assessed.stream().map(Assessment::counts).reduce(Counts.ZERO, Counts::plus);
    }

    private record Assessment(LocalDate day, String district, String operator, boolean checked,
                              boolean hard, Map<String, Integer> types) {
        Counts counts() {
            boolean suspected = checked && !hard && !types.isEmpty();
            return new Counts(checked ? 1 : 0, hard ? 1 : 0, suspected ? 1 : 0);
        }
    }

    private record Counts(int checked, int abnormal, int suspected) {
        static final Counts ZERO = new Counts(0, 0, 0);

        Counts plus(Counts other) {
            return new Counts(checked + other.checked, abnormal + other.abnormal, suspected + other.suspected);
        }
    }

    private static Window window(LocalDate start, LocalDate end, Scope scope, Filter filter, boolean groupsReady) {
        return new Window(start.atStartOfDay(), end.plusDays(1).atStartOfDay(), scope, filter, groupsReady);
    }

    private static String filterValue(String raw, int maxLength) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > maxLength || value.chars().anyMatch(Character::isISOControl)) {
            throw new ServiceException("报表筛选条件无效", 400);
        }
        return value;
    }

    private static void addType(Map<String, Integer> types, String name, int count) {
        if (count > 0) {
            types.merge(name, count, Integer::sum);
        }
    }

    private static Map<String, Map<String, Object>> indexBy(List<Map<String, Object>> rows, String key) {
        Map<String, Map<String, Object>> index = new HashMap<>();
        for (Map<String, Object> row : rows) {
            index.put(text(row, key), row);
        }
        return index;
    }

    private static BigDecimal decimal(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }

    private static int integer(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static String text(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? "" : value.toString();
    }

    private static BigDecimal efficiency(Map<String, Object> row) {
        BigDecimal hours = decimal(row, "hours");
        return hours.signum() <= 0 ? null : decimal(row, "efficiency_area").divide(hours, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(long numerator, long denominator) {
        return denominator == 0 ? null : BigDecimal.valueOf(numerator).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }
}
