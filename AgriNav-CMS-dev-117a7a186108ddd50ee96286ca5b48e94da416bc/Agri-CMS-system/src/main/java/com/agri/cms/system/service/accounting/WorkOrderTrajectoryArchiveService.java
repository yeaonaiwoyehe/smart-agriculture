package com.agri.cms.system.service.accounting;

import com.agri.cms.ai.agent.WorkOrderService;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.EffectivePointBuffer;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.vo.Point;
import com.agri.cms.system.mapper.EffectivePointBufferMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.service.TrajectoryPointsService;
import com.agri.cms.system.service.boundary.BoundaryCoordinates;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.baomidou.dynamic.datasource.annotation.DSTransactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class WorkOrderTrajectoryArchiveService {
    public record Result(String trajectoryId, BigDecimal areaMu, boolean alreadyArchived) { }
    public record LivePoint(double longitude, double latitude, long timestamp) { }
    /**
     * 实时作业轨迹：points 为按时间正序的暂存点；estimateAreaMu 为按幅宽去重预估的面积（亩，
     * 不做地块裁剪，归档前仅供参考，可为 null）；pointCount 为本次返回点数，便于 App 直接显示。
     */
    public record LiveTrack(List<LivePoint> points, boolean truncated, BigDecimal estimateAreaMu,
                            int pointCount) { }

    private static final int LIVE_POINT_LIMIT = 500;
    private static final ZoneOffset WORK_OFFSET = ZoneOffset.ofHours(8);
    private static final BigDecimal SQUARE_METRE_TO_MU = new BigDecimal("0.0015");

    private final TrajectoryInfoMapper orders;
    private final EffectivePointBufferMapper buffer;
    private final TrajectoryPointsService points;
    private final TrajectoryAccountingService accounting;
    /**
     * 实时面积预估用的铺宽计算器。用字段注入而非构造参数，避免破坏既有单测的构造签名；
     * 缺失时实时轨迹照常返回，仅面积预估为 null。
     */
    @Autowired(required = false)
    private com.agri.cms.system.service.impl.AreaCalculationServiceImpl areaCalculator;

    /**
     * 农活实际面积回写用的 Mapper。用字段注入，避免破坏既有单测的构造签名；
     * 缺失时归档照常成功，仅不回写农活实际面积。
     */
    @Autowired(required = false)
    private com.agri.cms.system.mapper.FarmWorkInfoMapper farmWorks;

    public WorkOrderTrajectoryArchiveService(TrajectoryInfoMapper orders, EffectivePointBufferMapper buffer,
                                             TrajectoryPointsService points, TrajectoryAccountingService accounting) {
        this.orders = orders;
        this.buffer = buffer;
        this.points = points;
        this.accounting = accounting;
    }

    public LiveTrack liveTrack(String trajectoryId, Actor actor) {
        validateRequest(trajectoryId, actor);
        var order = orders.selectById(trajectoryId);
        // 本人可看自己的实时轨迹；管理员/队长可看任一在作业单（监控页需要切换查看），其余一律 403
        boolean owner = String.valueOf(actor.userId()).equals(order == null ? null : order.getCreatedBy());
        if (order == null || (!owner && !actor.admin())
                || Short.valueOf((short) 2).equals(order.getStatus())) {
            throw new ServiceException("作业单不存在或无权访问", 403);
        }
        var start = order.getStartTime();
        var end = order.getEndTime() == null ? LocalDateTime.now(WORK_OFFSET) : order.getEndTime();
        if (order.getArea() != null || start == null || !start.isBefore(end)) {
            return new LiveTrack(List.of(), false, null, 0);
        }
        int workType = workTypeForBuffer(order);
        var rows = buffer.recentWorkOrderPoints(order.getPhoneNumber(), order.getPlotId(), workType,
                order.getWidth(), start, end, LIVE_POINT_LIMIT + 1);
        boolean truncated = rows.size() > LIVE_POINT_LIMIT;
        var recent = new ArrayList<>(rows.subList(0, Math.min(rows.size(), LIVE_POINT_LIMIT)));
        Collections.reverse(recent);
        var track = recent.stream().map(this::toPoint)
                .map(point -> new LivePoint(point.getLongitude(), point.getLatitude(),
                        point.getTime().toInstant(WORK_OFFSET).toEpochMilli()))
                .toList();
        var path = recent.stream().map(this::toPoint).toList();
        return new LiveTrack(track, truncated, estimateAreaMu(path, order.getWidth()), track.size());
    }

    /**
     * 作业中的面积预估：按当前幅宽对暂存点做去重铺宽计算，平方米转亩，不做地块裁剪。
     * 只用于实时展示，归档后以正式核算面积为准；点数不足或计算失败时返回 null，不阻断实时轨迹。
     */
    private BigDecimal estimateAreaMu(List<Point> path, Integer widthCm) {
        if (areaCalculator == null || path == null || path.size() < 2 || widthCm == null || widthCm <= 0) {
            return null;
        }
        try {
            return areaCalculator.calculateTrajectoryAreaAndDuplicateRemoval(path, widthCm)
                    .multiply(SQUARE_METRE_TO_MU)
                    .setScale(4, java.math.RoundingMode.HALF_UP);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @DSTransactional(rollbackFor = Exception.class)
    public Result archive(String trajectoryId, Actor actor) {
        validateRequest(trajectoryId, actor);
        TrajectoryInfo order = orders.lockForArchive(trajectoryId);
        if (order == null || Short.valueOf((short) 2).equals(order.getStatus())
                || (!actor.admin() && !String.valueOf(actor.userId()).equals(order.getCreatedBy())
                && (actor.username() == null || !actor.username().equals(order.getPhoneNumber())))) {
            throw new ServiceException("作业单不存在或无权访问", 403);
        }
        if (!Short.valueOf(WorkOrderService.STATUS_FINISHED).equals(order.getStatus())) {
            throw new ServiceException("请结束作业后再归档轨迹");
        }
        var saved = points.getById(trajectoryId);
        if (saved != null || order.getArea() != null) {
            if (saved == null || saved.getPoints() == null || order.getArea() == null) {
                throw new ServiceException("作业单已有不完整的归档或面积，请先复核");
            }
            rollupFarmWorkActualArea(order);
            return new Result(trajectoryId, order.getArea(), true);
        }

        List<EffectivePointBuffer> rows = lockPoints(order);
        if (rows.size() < 2) {
            throw new ServiceException("符合该作业单的有效暂存点不足，请核对终端、地块、时间、作业类型和幅宽");
        }
        if (rows.size() > TrajectoryAccountingService.MAX_POINTS) {
            throw new ServiceException("有效暂存点超过核算上限");
        }
        List<Point> path = rows.stream().map(this::toPoint).toList();
        if (!points.saveWorkOrderPoints(trajectoryId, path)) {
            throw new ServiceException("有效轨迹保存失败");
        }

        // 从同一份归档分段重算，保持回填面积与 B-10 查询接口一致。
        var calculation = accounting.archived(trajectoryId, actor).calculation();
        if (calculation.travelLengthMetres().signum() <= 0) {
            throw new ServiceException("没有可核算的连续有效轨迹");
        }
        BigDecimal areaMu = orders.recordArchivedArea(trajectoryId, calculation.effectiveAreaMu());
        if (areaMu == null) {
            throw new ServiceException("作业单面积回填失败");
        }
        List<Long> consumed = rows.stream().map(EffectivePointBuffer::getId).toList();
        if (buffer.deleteBatchIds(consumed) != consumed.size()) {
            throw new ServiceException("有效暂存点清理失败");
        }
        rollupFarmWorkActualArea(order);
        return new Result(trajectoryId, areaMu, false);
    }

    /**
     * 归档后把该作业单所属农活的实际完成面积重算一遍：取该农活下所有已归档作业单的
     * GPS 核算面积合计，写入 farm_work.actual_area。计划面积 area 保持不变。
     * 一个农活可能被多个作业单（多次派单/多个机手）完成，所以是合计而不是覆盖单次结果。
     */
    private void rollupFarmWorkActualArea(TrajectoryInfo order) {
        if (farmWorks == null || order.getFarmWorkId() == null || order.getFarmWorkId().isBlank()) {
            return;
        }
        farmWorks.rollupActualArea(order.getFarmWorkId());
    }

    private void validateRequest(String trajectoryId, Actor actor) {
        if (actor == null || actor.userId() <= 0) {
            throw new ServiceException("请先登录", 401);
        }
        if (trajectoryId == null || !trajectoryId.startsWith("WO-") || trajectoryId.length() > 64) {
            throw new ServiceException("请填写 WO 开头的作业单号");
        }
    }

    private List<EffectivePointBuffer> lockPoints(TrajectoryInfo order) {
        var start = order.getStartTime();
        var end = order.getEndTime();
        if (start == null || end == null || !start.isBefore(end)
                || Duration.between(start, end).compareTo(Duration.ofHours(24)) > 0) {
            throw new ServiceException("作业单须有有效且不超过24小时的作业时段");
        }
        return buffer.lockWorkOrderPoints(order.getPhoneNumber(), order.getPlotId(), workTypeForBuffer(order),
                order.getWidth(), start, end, TrajectoryAccountingService.MAX_POINTS + 1);
    }

    private int workTypeForBuffer(TrajectoryInfo order) {
        Integer width = order.getWidth();
        if (order.getPhoneNumber() == null || !order.getPhoneNumber().matches("[0-9]{5,20}")
                || order.getPlotId() == null || width == null || width < 1
                || width > TrajectoryAccountingService.MAX_WIDTH_CM) {
            throw new ServiceException("作业单缺少有效的终端、地块或厘米幅宽");
        }
        try {
            return Integer.parseInt(order.getWorkType());
        } catch (NumberFormatException invalid) {
            throw new ServiceException("作业单缺少有效的作业类型");
        }
    }

    private Point toPoint(EffectivePointBuffer row) {
        try {
            BoundaryCoordinates.validate(row.getLongitude(), row.getLatitude());
        } catch (IllegalArgumentException invalid) {
            throw new ServiceException("暂存轨迹包含无效坐标，请先复核");
        }
        Point point = new Point(row.getLongitude(), row.getLatitude());
        point.setTime(row.getDeviceTime());
        return point;
    }
}
