package com.agri.cms.system.service.live;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.EffectivePointBuffer;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.vo.LiveMonitorRow;
import com.agri.cms.system.mapper.EffectivePointBufferMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.mapper.TrajectoryLiveMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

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
      /** 手机实测（自由行走）演示地块名前缀；仅用于管理端演示真实手机 GPS，结束后清理 */
      public static final String WALK_PLOT_PREFIX = "【手机实测】";
      private static final DateTimeFormatter WALK_ID_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

      private final TrajectoryLiveMapper liveMapper;
      private final TrajectoryInfoMapper orders;
      private final EffectivePointBufferMapper buffer;
      private final LandPlotMapper landPlots;

      public TrajectoryLiveService(TrajectoryLiveMapper liveMapper, TrajectoryInfoMapper orders,
                                   EffectivePointBufferMapper buffer, LandPlotMapper landPlots) {
          this.liveMapper = liveMapper;
          this.orders = orders;
          this.buffer = buffer;
          this.landPlots = landPlots;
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

      /**
       * 手机实测开始：创建进行中演示作业单，使手机真实 GPS 可走通「上报 → 实时监控 → 轨迹」链路。
       *
       * <p>plotId 为空时创建无边界演示地块，让“随便走”不被界内校验丢弃；
       * plotId 非空时使用真实地块（如「河北师范大学」），按该地块边界校验，界外点丢弃。
       * 仅管理端演示使用；同账号重复开始会先清理上一次实测数据；结束后由 stopPhoneWalk 清理，
       * 不进入正式核算，真实地块本身与正式作业单不受影响。</p>
       */
      @Transactional(rollbackFor = Exception.class)
      public Map<String, Object> startPhoneWalk(String username, Long userId, Long deptId,
                                                String nickName, Long plotId) {
          if (username == null || username.isBlank()) {
              throw new ServiceException("无法识别当前登录账号");
          }
          cleanupPhoneWalk(username);
          LocalDateTime now = LocalDateTime.now(WORK_OFFSET);

          LandPlot plot;
          boolean demoPlot = false;
          if (plotId != null) {
              // 使用真实地块（如「河北师范大学」）：按该地块边界做界内校验，走出边界会记为 outOfPlot
              plot = landPlots.selectById(plotId);
              if (plot == null || !Integer.valueOf(0).equals(plot.getIsDeleted())) {
                  throw new ServiceException("所选地块不存在或已删除，请刷新后重新选择");
              }
          } else {
              // 自由行走：临时无边界演示地块，任意走动点位都能入库
              demoPlot = true;
              plot = new LandPlot();
              plot.setLandName(WALK_PLOT_PREFIX + "自由行走");
              plot.setLandType("演示实测");
              plot.setIsDeleted(0);
              plot.setAddress("手机 GPS 实时上报（无地块边界，仅用于实时监控实测，不参与正式核算）");
              plot.setCreateBy(username);
              plot.setCreateTime(now);
              plot.setDeptId(deptId);
              plot.setOwnerName(nickName == null || nickName.isBlank() ? username : nickName);
              plot.setOwnerPhone(username);
              landPlots.insert(plot);
          }

          // 轨迹查询/归档链路要求作业单号以 WO- 开头（WorkOrderTrajectoryArchiveService.validateRequest）
          String trajectoryId = "WO-WALK-" + now.format(WALK_ID_FMT) + "-"
                  + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
          TrajectoryInfo order = new TrajectoryInfo();
          order.setTrajectoryInfoId(trajectoryId);
          // 4001=耕地/可用作业类型；无边界演示地块不用于正式面积核算
          order.setWorkType("4001");
          order.setPhoneNumber(username);
          // 2 米幅宽（与作业单宽度同单位，厘米）：走动轨迹可读出大致覆盖面积
          order.setWidth(200);
          order.setCreatedBy(userId == null ? null : String.valueOf(userId));
          order.setCreatedTime(now);
          order.setStatus((short) 0);
          // 提前 1 秒，避免首点与 start_time 同毫秒导致轨迹窗口为空
          order.setStartTime(now.minusSeconds(1));
          order.setPlotId(plot.getId());
          order.setPaused(false);
          order.setPausedSeconds(0L);
          orders.insert(order);

          Map<String, Object> result = new LinkedHashMap<>();
          result.put("trajectoryId", trajectoryId);
          result.put("plotId", String.valueOf(plot.getId()));
          result.put("plotName", plot.getLandName());
          result.put("width", order.getWidth());
          result.put("workType", order.getWorkType());
          result.put("startedAt", order.getStartTime());
          result.put("boundaryVerified", liveMapper.countPlotBoundary(plot.getId()) > 0);
          result.put("demoPlot", demoPlot);
          return result;
      }

      /** 结束手机实测并清理演示地块、演示作业单与暂存定位点。 */
      @Transactional(rollbackFor = Exception.class)
      public Map<String, Object> stopPhoneWalk(String username) {
          return cleanupPhoneWalk(username);
      }

      /**
       * 清理当前账号名下的手机实测数据：暂存点 → 演示作业单 → 演示地块。
       * 只清理 land_name 以 WALK_PLOT_PREFIX 开头且 create_by=当前账号的地块，不触碰正式数据。
       */
      private Map<String, Object> cleanupPhoneWalk(String username) {
          Map<String, Object> result = new LinkedHashMap<>();
          result.put("orders", 0);
          result.put("points", 0);
          result.put("plots", 0);
          if (username == null || username.isBlank()) {
              return result;
          }
          List<LandPlot> demoPlots = landPlots.selectList(new LambdaQueryWrapper<LandPlot>()
                  .eq(LandPlot::getCreateBy, username)
                  .likeRight(LandPlot::getLandName, WALK_PLOT_PREFIX)
                  .eq(LandPlot::getIsDeleted, 0));
          Set<Long> demoPlotIds = new HashSet<>();
          for (LandPlot p : demoPlots) {
              if (p.getId() != null) demoPlotIds.add(p.getId());
          }
          // 只清理本账号的实测作业单（WO-WALK-*）；真实地块上的正式作业单/点位不动
          List<TrajectoryInfo> walkOrders = orders.selectList(new LambdaQueryWrapper<TrajectoryInfo>()
                  .eq(TrajectoryInfo::getPhoneNumber, username)
                  .likeRight(TrajectoryInfo::getTrajectoryInfoId, "WO-WALK-"));
          int points = 0;
          int ordersDeleted = 0;
          for (TrajectoryInfo order : walkOrders) {
              if (order.getPlotId() == null) {
                  ordersDeleted += orders.deleteById(order.getTrajectoryInfoId());
                  continue;
              }
              LambdaQueryWrapper<EffectivePointBuffer> pointQuery =
                      new LambdaQueryWrapper<EffectivePointBuffer>()
                              .eq(EffectivePointBuffer::getPhoneNumber, username)
                              .eq(EffectivePointBuffer::getPlotId, order.getPlotId());
              // 真实地块：仅删本次实测开始后的点，不误删该地块上正式作业单的点
              if (!demoPlotIds.contains(order.getPlotId()) && order.getStartTime() != null) {
                  pointQuery.ge(EffectivePointBuffer::getDeviceTime, order.getStartTime().minusSeconds(60));
              }
              points += buffer.delete(pointQuery);
              ordersDeleted += orders.deleteById(order.getTrajectoryInfoId());
          }
          // 清理演示地块残留（含旧数据/异常中断）与演示地块本身
          for (Long plotId : demoPlotIds) {
              points += buffer.delete(new LambdaQueryWrapper<EffectivePointBuffer>()
                      .eq(EffectivePointBuffer::getPhoneNumber, username)
                      .eq(EffectivePointBuffer::getPlotId, plotId));
              ordersDeleted += orders.delete(new LambdaQueryWrapper<TrajectoryInfo>()
                      .eq(TrajectoryInfo::getPhoneNumber, username)
                      .eq(TrajectoryInfo::getPlotId, plotId));
          }
          int plotsDeleted = demoPlotIds.isEmpty() ? 0 : landPlots.deleteBatchIds(demoPlotIds);
          result.put("orders", ordersDeleted);
          result.put("points", points);
          result.put("plots", plotsDeleted);
          return result;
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
