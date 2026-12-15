package com.agri.cms.system.service.live;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.EffectivePointBuffer;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.vo.LiveMonitorRow;
import com.agri.cms.system.mapper.EffectivePointBufferMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.mapper.TrajectoryLiveMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 实时作业定位：手机端在作业中把定位点推上来，平台按“在作业中的作业单”聚合展示。
 *
 * <p>与车载终端共用 effective_point_buffer 暂存表与同一套界内校验，
 * 因此归档核算、轨迹回放、面积预估都不需要为手机端再写一套。</p>
 */
@Service
public class TrajectoryLiveService {

    /** 最近一次定位距今超过该秒数即判定为离线（手机端 5 秒推一次，容忍两次丢包） */
    public static final long ONLINE_WINDOW_SECONDS = 20;
    /** 单次上报点数上限，避免一次请求写入过多点 */
    public static final int MAX_REPORT_POINTS = 200;
    /** 作业开始前 60 秒内的点仍接收，容忍终端时钟略快 */
    private static final long START_TOLERANCE_SECONDS = 60;
    /** 允许比服务器时间快 10 分钟，超出视为时钟异常丢弃 */
    private static final long FUTURE_TOLERANCE_SECONDS = 600;
    private static final ZoneOffset WORK_OFFSET = ZoneOffset.ofHours(8);

    private final TrajectoryLiveMapper liveMapper;
    private final TrajectoryInfoMapper orders;
    private final EffectivePointBufferMapper buffer;

    public TrajectoryLiveService(TrajectoryLiveMapper liveMapper, TrajectoryInfoMapper orders,
                                 EffectivePointBufferMapper buffer) {
        this.liveMapper = liveMapper;
        this.orders = orders;
        this.buffer = buffer;
    }

    /** 手机端上报的单个定位点：time 为毫秒时间戳 */
    public record ReportPoint(Double longitude, Double latitude, Long time) { }

    /** 上报结果：accepted 为真正入库的点数，其余分项说明为什么没入库 */
    public record ReportResult(String trajectoryId, int received, int accepted, int rejected,
                               int outOfPlot, boolean boundaryVerified, LocalDateTime lastAcceptedTime) { }

    /** 监控项：作业单 + 最新位置 + 在线判定 */
    public record MonitorItem(String trajectoryId, String phoneNumber, String operatorName,
                              String workType, Long plotId, String plotName, Integer width,
                              LocalDateTime startTime, Double longitude, Double latitude,
                              LocalDateTime lastTime, Integer pointCount, boolean online,
                              Long idleSeconds) { }

    public record MonitorResult(List<MonitorItem> rows, Map<String, Object> summary) { }

    /**
     * 手机端实时点上报。只接受本人（或管理员/队长代传）处于“作业中”的作业单，
     * 点必须落在地块真实边界内；地块没有边界时不做近似，按未校验放行并如实返回。
     */
    @Transactional(rollbackFor = Exception.class)
    public ReportResult report(String username, boolean privileged, String trajectoryId,
                               List<ReportPoint> points) {
        if (trajectoryId == null || trajectoryId.isBlank() || trajectoryId.length() > 64) {
            throw new ServiceException("请指定作业单号");
        }
        if (points == null || points.isEmpty()) {
            throw new ServiceException("请至少上报一个定位点");
        }
        if (points.size() > MAX_REPORT_POINTS) {
            throw new ServiceException("单次最多上报 " + MAX_REPORT_POINTS + " 个定位点");
        }
        TrajectoryInfo order = orders.selectById(trajectoryId);
        if (order == null || Short.valueOf((short) 2).equals(order.getStatus())) {
            throw new ServiceException("作业单不存在", 404);
        }
        boolean owner = username != null && username.equals(order.getPhoneNumber());
        if (!owner && !privileged) {
            throw new ServiceException("只能上报本人作业单的定位", 403);
        }
        if (!Short.valueOf((short) 0).equals(order.getStatus()) || order.getArea() != null) {
            throw new ServiceException("作业已结束，不能再上报实时定位");
        }
        if (Boolean.TRUE.equals(order.getPaused())) {
            throw new ServiceException("作业已暂停，请继续作业后再上报实时定位");
        }
        if (order.getStartTime() == null) {
            throw new ServiceException("作业单缺少开工时间，无法校验定位");
        }
        if (order.getWidth() == null || order.getWidth() <= 0) {
            throw new ServiceException("作业单缺少作业幅宽，无法用于面积核算");
        }
        if (order.getPlotId() == null) {
            throw new ServiceException("作业单缺少地块，无法校验定位");
        }
        Integer workType = parseWorkType(order.getWorkType());
        if (workType == null) {
            throw new ServiceException("作业单缺少有效作业类型，无法写入实时点");
        }

        LocalDateTime now = LocalDateTime.now(WORK_OFFSET);
        LocalDateTime earliest = order.getStartTime().minusSeconds(START_TOLERANCE_SECONDS);
        LocalDateTime latest = now.plusSeconds(FUTURE_TOLERANCE_SECONDS);
        boolean boundaryVerified = liveMapper.countPlotBoundary(order.getPlotId()) > 0;

        int accepted = 0;
        int rejected = 0;
        int outOfPlot = 0;
        LocalDateTime lastAccepted = null;
        List<EffectivePointBuffer> rows = new ArrayList<>();
        for (ReportPoint point : points) {
            if (point == null || point.longitude() == null || point.latitude() == null
                    || point.time() == null) {
                rejected++;
                continue;
            }
            double lng = point.longitude();
            double lat = point.latitude();
            if (!Double.isFinite(lng) || !Double.isFinite(lat)
                    || Math.abs(lng) > 180 || Math.abs(lat) > 90
                    || (lng == 0 && lat == 0)) {
                rejected++;
                continue;
            }
            LocalDateTime deviceTime = Instant.ofEpochMilli(point.time())
                    .atZone(WORK_OFFSET).toLocalDateTime();
            if (deviceTime.isBefore(earliest) || deviceTime.isAfter(latest)) {
                rejected++;
                continue;
            }
            if (boundaryVerified && liveMapper.countPointInPlot(order.getPlotId(), lng, lat) == 0) {
                outOfPlot++;
                continue;
            }
            EffectivePointBuffer row = new EffectivePointBuffer();
            row.setPhoneNumber(order.getPhoneNumber());
            row.setPlotId(order.getPlotId());
            row.setWorkType(workType);
            row.setWidth(order.getWidth());
            row.setLongitude(lng);
            row.setLatitude(lat);
            row.setDeviceTime(deviceTime);
            row.setCreateTime(now);
            rows.add(row);
            accepted++;
            if (lastAccepted == null || deviceTime.isAfter(lastAccepted)) {
                lastAccepted = deviceTime;
            }
        }
        // 逐条写入：id 交由 MyBatis-Plus 雪花生成，与车载终端写入保持同构
        for (EffectivePointBuffer row : rows) {
            buffer.insert(row);
        }
        return new ReportResult(trajectoryId, points.size(), accepted, rejected, outOfPlot,
                boundaryVerified, lastAccepted);
    }

    /** 监控聚合：管理员/队长看全部在作业单，机手只看本人 */
    public MonitorResult monitor(String username, boolean privileged) {
        List<LiveMonitorRow> list = liveMapper.listWorkingOrders(privileged ? null : username);
        LocalDateTime now = LocalDateTime.now(WORK_OFFSET);
        List<MonitorItem> items = new ArrayList<>(list.size());
        int online = 0;
        int withPoint = 0;
        for (LiveMonitorRow row : list) {
            Long idleSeconds = null;
            boolean isOnline = false;
            if (row.getLastTime() != null) {
                withPoint++;
                long seconds = Math.max(0, Duration.between(row.getLastTime(), now).getSeconds());
                idleSeconds = seconds;
                isOnline = seconds <= ONLINE_WINDOW_SECONDS;
                if (isOnline) {
                    online++;
                }
            }
            items.add(new MonitorItem(row.getTrajectoryId(), row.getPhoneNumber(),
                    row.getOperatorName(), row.getWorkType(), row.getPlotId(), row.getPlotName(),
                    row.getWidth(), row.getStartTime(), row.getLongitude(), row.getLatitude(),
                    row.getLastTime(), row.getPointCount() == null ? 0 : row.getPointCount(),
                    isOnline, idleSeconds));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("working", items.size());
        summary.put("online", online);
        summary.put("offline", items.size() - online);
        summary.put("withPoint", withPoint);
        summary.put("onlineWindowSeconds", ONLINE_WINDOW_SECONDS);
        summary.put("now", now);
        return new MonitorResult(items, summary);
    }

    private Integer parseWorkType(String workType) {
        if (workType == null || workType.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(workType.trim());
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
}
