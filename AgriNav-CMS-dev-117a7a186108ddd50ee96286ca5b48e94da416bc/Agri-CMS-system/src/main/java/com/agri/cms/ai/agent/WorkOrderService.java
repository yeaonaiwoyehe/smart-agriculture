package com.agri.cms.ai.agent;

import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.ai.agent.mapper.WorkOrderGeoMapper;
import com.agri.cms.ai.tool.ReceiptGenerator;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 作业单服务（A-12，AG-02 作业助手）。
 *
 * 负责开始作业（创建作业单）与结束作业（更新作业单），含归属、状态、
 * 超界提醒等完整校验。所有数值坚持"取数回填、不估算"：作业面积不在此
 * 计算，留待轨迹核算流程回填，结束单明确标注"待核算"。
 *
 * @author agrinav
 */
@Service
public class WorkOrderService {

    private static final Logger log = LoggerFactory.getLogger(WorkOrderService.class);

    /** 作业单状态：0 进行中 / 1 已完成 */
    public static final short STATUS_IN_PROGRESS = 0;
    public static final short STATUS_FINISHED = 1;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId WORK_ZONE = ZoneId.of("Asia/Shanghai");

    private final TrajectoryInfoMapper trajectoryInfoMapper;
    private final WorkOrderGeoMapper geoMapper;
    private final LandPlotMapper landPlotMapper;
    private final FieldWorkMapper fieldWorkMapper;
    private final FarmWorkLandPlotMapper farmWorkLandPlotMapper;
    private final ReceiptGenerator receiptGenerator;
    /** 认领记录：开工时用于把作业单与农活任务绑定 */
    private final AgentTaskClaimMapper claimMapper;
    /** 农活任务：完工时把对应任务置为已完成，自动释放地块 */
    private final FarmWorkInfoMapper farmWorkMapper;
    private final com.agri.cms.system.mapper.WorkDispatchMapper dispatchMapper;

    public WorkOrderService(TrajectoryInfoMapper trajectoryInfoMapper,
                            WorkOrderGeoMapper geoMapper,
                            LandPlotMapper landPlotMapper,
                            FieldWorkMapper fieldWorkMapper,
                            FarmWorkLandPlotMapper farmWorkLandPlotMapper,
                            ReceiptGenerator receiptGenerator,
                            AgentTaskClaimMapper claimMapper,
                            FarmWorkInfoMapper farmWorkMapper,
                            com.agri.cms.system.mapper.WorkDispatchMapper dispatchMapper) {
        this.trajectoryInfoMapper = trajectoryInfoMapper;
        this.geoMapper = geoMapper;
        this.landPlotMapper = landPlotMapper;
        this.fieldWorkMapper = fieldWorkMapper;
        this.farmWorkLandPlotMapper = farmWorkLandPlotMapper;
        this.receiptGenerator = receiptGenerator;
        this.claimMapper = claimMapper;
        this.farmWorkMapper = farmWorkMapper;
        this.dispatchMapper = dispatchMapper;
    }

    /**
     * 开始作业：创建作业单。
     *
     * @param plotId       地块 ID（必填）
     * @param workTypeId   作业类型 ID（work 表 4001-4006，必填）
     * @param width        作业幅宽（厘米，可选）
     * @param reportedAreaMu 农户/终端上报的作业面积（亩，可选；用于和 GPS 实际面积算差异率）
     * @param longitude    开始定位经度（可选）
     * @param latitude     开始定位纬度（可选）
     * @param userId       当前用户 ID
     * @param userName     当前登录账号（手机号）
     * @return 作业单结果
     */
    public WorkOrderResult startWork(Long plotId, Long workTypeId, Integer width,
                                     BigDecimal reportedAreaMu,
                                     Double longitude, Double latitude,
                                     String userId, String userName) {
        return startWork(plotId, workTypeId, width, reportedAreaMu, longitude, latitude, userId, userName, null);
    }

    /**
     * 开始作业（可关联农活任务）：作业单绑定任务后，完工时任务自动置为已完成，地块随之释放。
     *
     * @param farmWorkId 农活任务 ID，可空；为空时按"该机手已认领且落在同一地块"的唯一任务推断
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkOrderResult startWork(Long plotId, Long workTypeId, Integer width,
                                     BigDecimal reportedAreaMu,
                                     Double longitude, Double latitude,
                                     String userId, String userName, String farmWorkId) {
        String invalidPosition=validatePosition(longitude,latitude);
        if(invalidPosition!=null)return fail(null,invalidPosition);
        if (plotId == null) {
            return fail(null, "开始作业需要指定地块，请告诉我在哪块地作业。");
        }
        if (workTypeId == null) {
            return fail(null, "开始作业需要指定作业类型（如耕地、播种、植保等）。");
        }
        if (reportedAreaMu != null && reportedAreaMu.signum() < 0) {
            return fail(null, "上报作业面积不能为负数，请核对后再开始作业。");
        }

        // 校验地块
        LandPlot plot = landPlotMapper.lockForWork(plotId);
        if (plot == null || plot.getIsDeleted() == 1) {
            return fail(null, "未找到编号为 " + plotId + " 的地块，请核对后再试。");
        }

        // 校验作业类型
        FieldWork work = fieldWorkMapper.selectById(workTypeId);
        if (work == null || Boolean.TRUE.equals(work.getIsDeleted())) {
            return fail(null, "作业类型 " + workTypeId + " 不存在或已停用，请选择有效类型。");
        }

        // 防止同一用户同时存在多个进行中作业单（暂停中的单也保留占用，需继续或结束后再开新单）
        TrajectoryInfo active = findActiveWorkOrder(userId);
        if (active != null) {
            String state = Boolean.TRUE.equals(active.getPaused()) ? "暂停中" : "进行中";
            return fail(active.getTrajectoryInfoId(),
                    "您已有一个" + state + "的作业单（" + active.getTrajectoryInfoId()
                            + "），请先继续或结束当前作业再开始新的作业。");
        }

        // 开始点超界提醒（仅提醒，不阻止开始）
        String boundaryWarning = checkBoundary(plotId, longitude, latitude);

        // 生成业务作业单号，并作为作业单主键
        LocalDateTime now = LocalDateTime.now(WORK_ZONE);
        String workOrderNo = nextWorkOrderNo(now.toLocalDate());

        TrajectoryInfo info = new TrajectoryInfo();
        info.setTrajectoryInfoId(workOrderNo);
        info.setWorkType(String.valueOf(workTypeId));
        info.setPhoneNumber(userName);
        info.setWidth(width);
        info.setCreatedBy(userId);
        info.setCreatedTime(now);
        info.setStatus(STATUS_IN_PROGRESS);
        info.setStartTime(now);
        info.setPlotId(plotId);
        // 绑定农活任务：显式传入优先，否则按认领记录唯一推断；绑定失败不阻断开工
        info.setFarmWorkId(resolveFarmWorkId(farmWorkId, userId, plotId));
        info.setArea(null); // 面积待轨迹核算，不估算
        info.setReportedArea(reportedAreaMu == null ? null : reportedAreaMu.stripTrailingZeros());
        trajectoryInfoMapper.insert(info);

        String receiptNo = receiptGenerator.next();
        log.info("[A-12] 用户 {} 开始作业，作业单 {}，回执 {}，超界提醒={}",
                userId, workOrderNo, receiptNo, boundaryWarning);

        String message = "作业已开始。作业单号：" + workOrderNo
                + "，地块：" + plot.getLandName()
                + "，类型：" + work.getWorkName()
                + "。作业面积将在结束后按轨迹核算。";
        return new WorkOrderResult(true, message, workOrderNo, workOrderNo,
                STATUS_IN_PROGRESS, "进行中", receiptNo, boundaryWarning);
    }

    /**
     * 结束作业：更新作业单。
     *
     * @param workOrderId 作业单号（必填）
     * @param longitude   结束定位经度（可选）
     * @param latitude    结束定位纬度（可选）
     * @param userId      当前用户 ID
     * @return 作业单结果
     */
    public WorkOrderResult endWork(String workOrderId, Double longitude, Double latitude, String userId) {
        String invalidPosition=validatePosition(longitude,latitude);
        if(invalidPosition!=null)return fail(workOrderId,invalidPosition);
        if (workOrderId == null || workOrderId.isBlank()) {
            return fail(null, "结束作业需要提供作业单号。若您只有一个进行中的作业，也可以直接告诉我地块。");
        }

        TrajectoryInfo info = trajectoryInfoMapper.selectById(workOrderId);
        if (info == null) {
            return fail(workOrderId, "未找到作业单 " + workOrderId + "，请核对单号。");
        }

        // 归属校验
        if (info.getCreatedBy() != null && !info.getCreatedBy().equals(userId)) {
            return fail(workOrderId, "该作业单不属于您，无法结束。");
        }

        // 状态校验
        if (info.getStatus() == null || info.getStatus() != STATUS_IN_PROGRESS) {
            return fail(workOrderId, "该作业单已结束，无需重复操作。");
        }

        // 结束点超界提醒
        String boundaryWarning = checkBoundary(info.getPlotId(), longitude, latitude);

        LocalDateTime now = LocalDateTime.now(WORK_ZONE);
        // 若当前处于暂停中，先把最后一段暂停时长累计进去，避免结束等待时间被算进作业时长
        finalizePause(info, now);
        info.setEndTime(now);
        info.setStatus(STATUS_FINISHED);
        // area 保持待核算，由后续轨迹核算流程回填，不在此估算
        trajectoryInfoMapper.updateById(info);
        // 完工即释放地块：把绑定的农活任务置为已完成
        completeBoundFarmWork(info.getFarmWorkId());
        // 同步关闭派单：否则 App 首页「当前作业」仍显示「已接收」、Web 派单列表停在「已接单」
        completeBoundDispatch(info.getFarmWorkId());

        String receiptNo = receiptGenerator.next();
        log.info("[A-12] 用户 {} 结束作业单 {}，回执 {}，超界提醒={}",
                userId, workOrderId, receiptNo, boundaryWarning);

        String message = "作业已结束。作业单号：" + workOrderId
                + "，开始时间：" + (info.getStartTime() == null ? "—" : info.getStartTime().format(DT_FMT))
                + "，结束时间：" + info.getEndTime().format(DT_FMT)
                + "。作业面积待轨迹核算后回填，可凭回执核对。";
        return new WorkOrderResult(true, message, workOrderId, workOrderId,
                STATUS_FINISHED, "已完成", receiptNo, boundaryWarning);
    }

    /**
     * 查询当前用户进行中的作业单，不存在返回 null。
     */
    public TrajectoryInfo findActiveWorkOrder(String userId) {
        return trajectoryInfoMapper.selectOne(
                new LambdaQueryWrapper<TrajectoryInfo>()
                        .eq(TrajectoryInfo::getCreatedBy, userId)
                        .eq(TrajectoryInfo::getStatus, STATUS_IN_PROGRESS)
                        .orderByDesc(TrajectoryInfo::getStartTime)
                        .last("limit 1"));
    }

    /**
     * 根据农活/工单编号（如 F005）解析对应的地块 ID。
     *
     * @param workNo 农活编号
     * @return 地块 ID，找不到返回 null
     */
    public Long resolvePlotIdByWorkNo(String workNo) {
        if (workNo == null || workNo.isBlank()) {
            return null;
        }
        FarmWorkLandPlot relation = farmWorkLandPlotMapper.selectOne(
                new LambdaQueryWrapper<FarmWorkLandPlot>()
                        .eq(FarmWorkLandPlot::getFarmWorkId, workNo.trim())
                        .last("limit 1"));
        return relation == null ? null : relation.getLandPlotId();
    }

    /**
     * 查询地块名称，找不到返回 null（确认摘要展示用）。
     */
    public String plotName(Long plotId) {
        if (plotId == null) {
            return null;
        }
        LandPlot plot = landPlotMapper.selectById(plotId);
        return plot == null ? null : plot.getLandName();
    }

    /**
     * 查询当前用户的全部作业单（按开始时间倒序），组装成卡片。
     *
     * @param userId 当前用户 ID
     * @return 作业单卡片列表
     */
    public List<WorkOrderCard> listMyWorkOrders(String userId) {
        List<TrajectoryInfo> infos = trajectoryInfoMapper.selectList(
                new LambdaQueryWrapper<TrajectoryInfo>()
                        .eq(TrajectoryInfo::getCreatedBy, userId)
                        .orderByDesc(TrajectoryInfo::getStartTime));

        if (infos.isEmpty()) {
            return List.of();
        }

        // 批量查地块
        Set<Long> plotIds = infos.stream().map(TrajectoryInfo::getPlotId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, LandPlot> plotMap = plotIds.isEmpty()
                ? Map.of()
                : landPlotMapper.selectBatchIds(plotIds).stream()
                .collect(Collectors.toMap(LandPlot::getId, Function.identity(), (a, b) -> a));

        // 批量查作业类型（workType 存的是 4001-4006 字符串）
        Set<Long> workTypeIds = infos.stream()
                .map(TrajectoryInfo::getWorkType)
                .filter(t -> t != null && !t.isBlank())
                .map(t -> Long.valueOf(t.trim()))
                .collect(Collectors.toSet());
        Map<Long, FieldWork> workMap = workTypeIds.isEmpty()
                ? Map.of()
                : fieldWorkMapper.selectBatchIds(workTypeIds).stream()
                .collect(Collectors.toMap(FieldWork::getId, Function.identity(), (a, b) -> a));

        List<WorkOrderCard> cards = new ArrayList<>();
        for (TrajectoryInfo info : infos) {
            Long plotId = info.getPlotId();
            LandPlot plot = plotId == null ? null : plotMap.get(plotId);

            Long workTypeId = info.getWorkType() == null ? null : Long.valueOf(info.getWorkType().trim());
            FieldWork work = workTypeId == null ? null : workMap.get(workTypeId);

            boolean finished = info.getStatus() != null && info.getStatus() == STATUS_FINISHED;
            boolean areaPending = info.getArea() == null;

            cards.add(new WorkOrderCard(
                    info.getTrajectoryInfoId(),
                    info.getStatus(),
                    finished ? "已完成" : "进行中",
                    plotId,
                    plot == null ? null : plot.getLandName(),
                    info.getWorkType(),
                    work == null ? null : work.getWorkName(),
                    info.getWidth(),
                    info.getStartTime() == null ? null : info.getStartTime().format(DT_FMT),
                    info.getEndTime() == null ? null : info.getEndTime().format(DT_FMT),
                    info.getArea(),
                    info.getReportedArea(),
                    diffRate(info.getReportedArea(), info.getArea()),
                    areaPending
            ));
        }
        return cards;
    }

    /**
     * 面积差异率（百分数）：(上报面积 - GPS 实际面积) / 上报面积 * 100。
     * 上报面积为空或 ≤0 时返回 null，由上层标注"—"，不估算、不兜底成 0。
     */
    private static BigDecimal diffRate(BigDecimal reported, BigDecimal effective) {
        if (reported == null || reported.signum() <= 0 || effective == null) {
            return null;
        }
        return reported.subtract(effective)
                .divide(reported, 4, java.math.RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    /**
     * 超界判断：定位点不在地块边界内时返回提醒文本，否则返回 null。
     */
    private String checkBoundary(Long plotId, Double longitude, Double latitude) {
        if (plotId == null || longitude == null || latitude == null) {
            return null;
        }
        Integer inside;
        try {inside=geoMapper.countPointInside(plotId,longitude,latitude);}
        catch(RuntimeException unavailable){
            log.warn("作业单定位边界校验暂不可用，plotId={}",plotId,unavailable);
            return "提醒：地块边界暂时无法核对，请检查边界数据；本次未确认定位是否在界内。";
        }
        if (inside != null && inside > 0) {
            return null;
        }
        return "提醒：当前定位点（" + longitude + ", " + latitude
                + "）不在该地块边界内，可能已超界，请核对作业位置。";
    }

    /**
     * 定位可全部省略；提供时须同时给出有效的经纬度。
     */
    private String validatePosition(Double longitude,Double latitude) {
        if(longitude==null&&latitude==null)return null;
        try {com.agri.cms.system.service.boundary.BoundaryCoordinates.validate(longitude,latitude);return null;}
        catch(IllegalArgumentException invalid){return invalid.getMessage();}
    }

    /** 生成业务作业单号：WO-yyyyMMdd-6位大写随机。 */
    private String nextWorkOrderNo(LocalDate workDate) {
        String date = workDate.format(DATE_FMT);
        String random = UUID.randomUUID().toString().replace("-", "")
                .substring(0, 6).toUpperCase();
        return "WO-" + date + "-" + random;
    }

    /**
     * 暂停作业：作业单保持进行中（不结束、不核算），保留已上报轨迹；
     * 暂停期间不计入作业时长，也不再接收实时轨迹点，可随时继续作业。
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkOrderResult pauseWork(String workOrderId, String userId, String username) {
        if (workOrderId == null || workOrderId.isBlank()) {
            return fail(null, "缺少作业单号，无法暂停。");
        }
        TrajectoryInfo info = trajectoryInfoMapper.selectById(workOrderId);
        if (info == null) {
            return fail(workOrderId, "未找到作业单 " + workOrderId + "，请核对单号。");
        }
        if (!isOwner(info, userId, username)) {
            return fail(workOrderId, "该作业单不属于您，无法暂停。");
        }
        if (info.getStatus() == null || info.getStatus() != STATUS_IN_PROGRESS) {
            return fail(workOrderId, "该作业单已结束，无法暂停。");
        }
        if (Boolean.TRUE.equals(info.getPaused())) {
            return fail(workOrderId, "当前作业已暂停，无需重复暂停。");
        }
        info.setPaused(true);
        info.setPausedAt(LocalDateTime.now(WORK_ZONE));
        if (info.getPausedSeconds() == null) {
            info.setPausedSeconds(0L);
        }
        trajectoryInfoMapper.updateById(info);
        log.info("[A-12] 用户 {} 暂停作业单 {}", username, workOrderId);
        return new WorkOrderResult(true,
                "作业已暂停。作业单 " + workOrderId + " 保留，已上报轨迹不会丢失；暂停期间不计入作业时长，可随时继续作业。",
                workOrderId, workOrderId, STATUS_IN_PROGRESS, "已暂停", null, null);
    }

    /**
     * 继续作业：把当前暂停段计入累计暂停时长，之后恢复计时与实时轨迹上报；
     * 仍然累加同一张作业单与同一批轨迹点。
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkOrderResult resumeWork(String workOrderId, String userId, String username) {
        if (workOrderId == null || workOrderId.isBlank()) {
            return fail(null, "缺少作业单号，无法继续作业。");
        }
        TrajectoryInfo info = trajectoryInfoMapper.selectById(workOrderId);
        if (info == null) {
            return fail(workOrderId, "未找到作业单 " + workOrderId + "，请核对单号。");
        }
        if (!isOwner(info, userId, username)) {
            return fail(workOrderId, "该作业单不属于您，无法继续。");
        }
        if (info.getStatus() == null || info.getStatus() != STATUS_IN_PROGRESS) {
            return fail(workOrderId, "该作业单已结束，无法继续。");
        }
        if (!Boolean.TRUE.equals(info.getPaused())) {
            return fail(workOrderId, "当前作业未暂停，无需继续。");
        }
        LocalDateTime now = LocalDateTime.now(WORK_ZONE);
        long total = info.getPausedSeconds() == null ? 0L : info.getPausedSeconds();
        if (info.getPausedAt() != null) {
            total += Math.max(0L, Duration.between(info.getPausedAt(), now).getSeconds());
        }
        info.setPausedSeconds(total);
        info.setPaused(false);
        trajectoryInfoMapper.updateById(info);
        log.info("[A-12] 用户 {} 继续作业单 {}，累计暂停 {} 秒", username, workOrderId, total);
        return new WorkOrderResult(true,
                "已继续作业。作业单 " + workOrderId + "，暂停时长已从本次作业时长中扣除。",
                workOrderId, workOrderId, STATUS_IN_PROGRESS, "作业中", null, null);
    }

    private boolean isOwner(TrajectoryInfo info, String userId, String username) {
        if (info.getCreatedBy() != null && info.getCreatedBy().equals(userId)) {
            return true;
        }
        return username != null && username.equals(info.getPhoneNumber());
    }

    /** 结束时若仍处于暂停中，把最后一段暂停时长累计进去 */
    private void finalizePause(TrajectoryInfo info, LocalDateTime now) {
        if (!Boolean.TRUE.equals(info.getPaused())) {
            return;
        }
        long total = info.getPausedSeconds() == null ? 0L : info.getPausedSeconds();
        if (info.getPausedAt() != null) {
            total += Math.max(0L, Duration.between(info.getPausedAt(), now).getSeconds());
        }
        info.setPausedSeconds(total);
        info.setPaused(false);
    }

    /**
     * 管理员强制结束作业单：机手失联、设备损坏等无法自行完工时使用。
     *
     * 与机手自己完工的区别：多记录一个强制原因（force_end_reason），便于事后追溯；
     * 其余处理一致——置结束时间与完成状态，并把绑定的农活置为已完成以释放地块。
     * 作业面积仍留空，等轨迹核算流程回填，不在强制结束时估算。
     */
    public WorkOrderResult forceEnd(String workOrderId, String reason, String operatorId) {
        if (workOrderId == null || workOrderId.isBlank()) {
            return fail(null, "缺少作业单号，无法强制结束。");
        }
        TrajectoryInfo info = trajectoryInfoMapper.selectById(workOrderId);
        if (info == null) {
            return fail(workOrderId, "未找到作业单 " + workOrderId + "，请核对单号。");
        }
        if (info.getStatus() == null || info.getStatus() != STATUS_IN_PROGRESS) {
            return fail(workOrderId, "该作业单已结束，无需重复操作。");
        }
        LocalDateTime now = LocalDateTime.now(WORK_ZONE);
        finalizePause(info, now);
        info.setEndTime(now);
        info.setStatus(STATUS_FINISHED);
        info.setForceEndReason(reason == null || reason.isBlank() ? "管理员强制结束" : reason.trim());
        trajectoryInfoMapper.updateById(info);
        // 释放地块：把绑定的农活置为已完成（与原完工逻辑一致）
        completeBoundFarmWork(info.getFarmWorkId());

        String receiptNo = receiptGenerator.next();
        log.info("[A-12] 管理员 {} 强制结束作业单 {}，原因={}", operatorId, workOrderId, info.getForceEndReason());
        return new WorkOrderResult(true,
                "已强制结束作业单 " + workOrderId + "。作业面积仍待轨迹核算，任务已置为已完成并释放地块。",
                workOrderId, workOrderId, STATUS_FINISHED, "已结束", receiptNo, null);
    }

    private WorkOrderResult fail(String workOrderId, String message) {
        log.info("[A-12] 作业单操作失败 workOrderId={} 原因={}", workOrderId, message);
        return new WorkOrderResult(false, message, workOrderId, null, null, null, null, null);
    }

    /**
     * 解析作业单要绑定的农活任务。
     * 1. 显式传入（从任务卡片开工，或用户说了工单号）直接采用；
     * 2. 否则在"该机手已认领且未完成"的任务里，按同一地块唯一定位——命中多条时宁可不绑定，
     *    避免把作业记到错误的农活上。
     */
    private String resolveFarmWorkId(String farmWorkId, String userId, Long plotId) {
        if (farmWorkId != null && !farmWorkId.isBlank()) {
            return farmWorkId.trim();
        }
        try {
            List<String> claimedIds = claimMapper.selectList(new LambdaQueryWrapper<AgentTaskClaim>()
                            .eq(AgentTaskClaim::getUserId, userId)
                            .eq(AgentTaskClaim::getStatus, "CLAIMED"))
                    .stream()
                    .map(AgentTaskClaim::getFarmWorkId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (claimedIds.isEmpty()) {
                return null;
            }
            List<String> matched = farmWorkMapper.selectBatchIds(claimedIds).stream()
                    .filter(work -> work.getStatus() != null && work.getStatus() == Constants.AVAILABLE)
                    .filter(work -> farmWorkLandPlotMapper.selectCount(new LambdaQueryWrapper<FarmWorkLandPlot>()
                            .eq(FarmWorkLandPlot::getFarmWorkId, work.getId())
                            .eq(FarmWorkLandPlot::getLandPlotId, plotId)) > 0)
                    .map(FarmWork::getId)
                    .toList();
            return matched.size() == 1 ? matched.get(0) : null;
        } catch (RuntimeException ignored) {
            // 绑定属于增强信息，失败不能拖累开工
            log.warn("[A-12] 作业单绑定农活任务失败，本次不绑定，plotId={}", plotId, ignored);
            return null;
        }
    }

    /**
     * 完工后把绑定的派单置为「已完成」。
     *
     * 原先 App 结束作业只改作业单与农活状态，派单一直停在 ACCEPTED，导致：
     * App 首页「当前作业」不消失、Web 派单列表仍显示已接单、完成率把它算成在途。
     */
    private void completeBoundDispatch(String farmWorkId) {
        if (farmWorkId == null || farmWorkId.isBlank()) {
            return;
        }
        try {
            int updated = dispatchMapper.update(null,
                    new LambdaUpdateWrapper<com.agri.cms.system.domain.WorkDispatch>()
                            .set(com.agri.cms.system.domain.WorkDispatch::getStatus,
                                    com.agri.cms.system.domain.WorkDispatch.STATUS_COMPLETED)
                            .set(com.agri.cms.system.domain.WorkDispatch::getCompleteTime,
                                    java.time.LocalDateTime.now(WORK_ZONE))
                            .eq(com.agri.cms.system.domain.WorkDispatch::getFarmWorkId, farmWorkId)
                            .in(com.agri.cms.system.domain.WorkDispatch::getStatus, java.util.List.of(
                                    com.agri.cms.system.domain.WorkDispatch.STATUS_ACCEPTED,
                                    com.agri.cms.system.domain.WorkDispatch.STATUS_DISPATCHED)));
            log.info("[A-12] 作业单完工，农活 {} 对应派单置为已完成，更新 {} 行", farmWorkId, updated);
        } catch (RuntimeException failure) {
            log.warn("[A-12] 农活 {} 对应派单关闭失败，需人工处理", farmWorkId, failure);
        }
    }

    /**
     * 完工后把绑定的农活任务置为已完成，地块由此自动释放（不再需要手动下架）。
     * 只更新仍处于"可认领"状态的任务，避免覆盖下架等人工操作。
     */
    private void completeBoundFarmWork(String farmWorkId) {
        if (farmWorkId == null || farmWorkId.isBlank()) {
            return;
        }
        try {
            int updated = farmWorkMapper.update(null, new LambdaUpdateWrapper<FarmWork>()
                    .set(FarmWork::getStatus, Constants.COMPLETED)
                    .eq(FarmWork::getId, farmWorkId)
                    .eq(FarmWork::getStatus, Constants.AVAILABLE));
            log.info("[A-12] 作业单完工，农活 {} 状态更新 {} 行", farmWorkId, updated);
        } catch (RuntimeException failure) {
            log.warn("[A-12] 农活 {} 置为已完成失败，地块需手动释放", farmWorkId, failure);
        }
    }
}
