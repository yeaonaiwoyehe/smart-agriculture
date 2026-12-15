package com.agri.cms.system.service.impl;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.constant.LandPlotConstants;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.utils.StringUtils;
import com.agri.cms.system.domain.*;
import com.agri.cms.system.domain.vo.Point;
import com.agri.cms.system.domain.vo.PlotWorkOrderRow;
import com.agri.cms.system.domain.vo.SortMessage;
import com.agri.cms.system.domain.vo.Trajectory;
import com.agri.cms.system.mapper.*;
import com.agri.cms.system.service.TrajectoryExcludeService;
import com.agri.cms.system.service.TrajectoryPointsService;
import com.agri.cms.system.utils.LineStringUtils;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.postgis.Polygon;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 *
 * @Author: 姚锦伦
 * @CreateTime: 2024-09-26
 * @Description:
 * @Version: 1.0
 */
@Service
public class TrajectoryPointsServiceImpl extends ServiceImpl<TrajectoryPointsMapper, TrajectoryPoints> implements TrajectoryPointsService {
    @Autowired
    private TrajectoryInfoMapper trajectoryInfoMapper;
    @Autowired
    private TrajectoryPointsMapper trajectoryPointsMapper;
    @Autowired
    private CropMapper cropMapper;
    @Autowired
    private CropWorkMapper cropWorkMapper;
    @Autowired
    private LandPlotMapper landPlotMapper;
    @Autowired
    private FieldWorkMapper fieldWorkMapper;
    @Autowired
    private TrajectoryExcludeService trajectoryExcludeService;
    @Autowired
    private SysUserServiceImpl userService;
    @Autowired
    private EffectivePointBufferMapper effectivePointBufferMapper;
    @Autowired
    private AreaCalculationServiceImpl areaCalculationService;
    private static final int MIN_POINTS = 2;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean savePoints(Trajectory trajectory, UUID uuid) {
        if (trajectory == null || trajectory.getPoints() == null || trajectory.getPoints().size() < MIN_POINTS) {
            return false;
        }
        return this.saveBatch(List.of(buildStoredPoints(uuid.toString(), trajectory.getPoints())));
    }

    @Override
    public boolean saveWorkOrderPoints(String trajectoryId, List<Point> points) {
        if (points == null || points.size() < MIN_POINTS) {
            return false;
        }
        // Polygon 列至少需要四个闭合坐标。重复真实终点，回放时按坐标和时间去重。
        List<Point> stored = points.size() == MIN_POINTS
                ? List.of(points.get(0), points.get(1), points.get(1)) : points;
        return getBaseMapper().insert(buildStoredPoints(trajectoryId, stored)) == 1;
    }

    private TrajectoryPoints buildStoredPoints(String trajectoryId, List<Point> points) {
        StringBuilder geometryBuilder = new StringBuilder("POLYGON((");
        StringBuilder timesBuilder = new StringBuilder();

        for (int i = 0; i < points.size(); i++) {
            Point point = points.get(i);
            geometryBuilder.append(String.format(Locale.ROOT, "%.12f %.12f", point.getLongitude(), point.getLatitude()));
            timesBuilder.append(point.getTime());

            if (i < points.size() - 1) {
                geometryBuilder.append(",");
                timesBuilder.append(",");
            }
        }
        Point firstPoint = points.get(0);
        geometryBuilder.append(String.format(Locale.ROOT, ",%.12f %.12f", firstPoint.getLongitude(), firstPoint.getLatitude()));
        geometryBuilder.append("))");

        TrajectoryPoints stored = new TrajectoryPoints();
        stored.setTrajectoryId(trajectoryId);
        try {
            stored.setPoints(new Polygon(geometryBuilder.toString()));
            stored.setTimes(timesBuilder.toString());
        } catch (SQLException e) {
            throw new IllegalStateException("轨迹几何保存失败: " + trajectoryId, e);
        }
        return stored;
    }

    @Override
    public Page<Trajectory> queryAll(String phoneNumber, Integer pageNum, Integer pageSize) {
        // 创建分页对象
        Page<TrajectoryInfo> page = new Page<>(pageNum, pageSize);

        // 创建查询条件
        LambdaQueryWrapper<TrajectoryInfo> wrapper = new LambdaQueryWrapper<>();
        // phoneNumber 为空表示全量范围账号（管理员/队长）要查看全部机手的作业单，此时不加手机号过滤。
        wrapper.eq(StringUtils.isNotBlank(phoneNumber), TrajectoryInfo::getPhoneNumber, phoneNumber);
        // status 是作业状态：0进行中、1已完成、2已删除；历史空状态也可查看。
        wrapper.and(state -> state.isNull(TrajectoryInfo::getStatus).or().ne(TrajectoryInfo::getStatus, 2));
        //根据创建时间倒序排序
        wrapper.orderByDesc(TrajectoryInfo::getCreatedTime);

        // 执行分页查询
        IPage<TrajectoryInfo> infoPage = trajectoryInfoMapper.selectPage(page, wrapper);
        infoPage.getRecords().forEach(item -> {
            // created_by 可能是用户 id，也可能是 App 写入的手机号/账号；解析失败或查不到用户时保留原值，避免整页 500。
            String createdBy = item.getCreatedBy();
            if (StringUtils.isNotBlank(createdBy)) {
                try {
                    var owner = userService.selectUserById(Long.parseLong(createdBy));
                    if (owner != null && StringUtils.isNotBlank(owner.getUserName())) {
                        item.setCreatedBy(owner.getUserName());
                    }
                } catch (NumberFormatException ignored) {
                    // 非数字账号保持原样
                }
            }
        });

        // 创建结果分页对象
        Page<Trajectory> resultPage = new Page<>(infoPage.getCurrent(), infoPage.getSize(), infoPage.getTotal());
        List<Trajectory> records = new ArrayList<>();

        // 遍历 TrajectoryInfo 列表，为每个轨迹查询对应的点
        for (TrajectoryInfo info : infoPage.getRecords()) {
            Trajectory trajectory = new Trajectory();

            // 复制 TrajectoryInfo 的属性到 Trajectory
            Trajectory trajectoryChecked = checkNull(info);

            // 查询对应的 TrajectoryPoints
            LambdaQueryWrapper<TrajectoryPoints> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(TrajectoryPoints::getTrajectoryId, info.getTrajectoryInfoId());
            TrajectoryPoints points = trajectoryPointsMapper.selectOne(queryWrapper);
            //判断轨迹对应的地块类型是否是插花地，如果是插花地，则添加上应该排除的数据
            LambdaQueryWrapper<LandPlot> plotQueryWrapper = new LambdaQueryWrapper<>();
            plotQueryWrapper.eq(LandPlot::getId, info.getPlotId()).
                    eq(LandPlot::getIsDeleted, Constants.NOT_DELETED);
            LandPlot landPlotForArrangingFlowers = landPlotMapper.selectOne(plotQueryWrapper);
            if (landPlotForArrangingFlowers != null && landPlotForArrangingFlowers.getLandType().equals(LandPlotConstants.LAND_FOR_ARRANGING_FLOWERS)) {
                List<TrajectoryExclude> processedTrajectoryExcludes = trajectoryExcludeService.queryTrajectaryExcludes(info);
                trajectoryChecked.setTrajectoryExclude(processedTrajectoryExcludes);
            }
            if (points != null) {
                // 解析点数据和时间数据
                List<Point> trajectoryPoints = parsePoints(points.getPoints(), points.getTimes());
                trajectoryChecked.setPoints(trajectoryPoints);
            } else {
                // 未归档：trajectory_points 里没有记录，回退到 effective_point_buffer 暂存点，
                // 让平台核算列表/详情在归档前就能看到实时轨迹（与 playback 的 LIVE_BUFFER 回退保持一致）。
                List<Point> livePoints = liveBufferPoints(info);
                if (!livePoints.isEmpty()) trajectoryChecked.setPoints(livePoints);
            }
            // 查询并设置location信息
            LandPlot landPlot = null;
            if (info.getPlotId() != null) {
                landPlot = landPlotMapper.selectById(info.getPlotId());
                if (landPlot != null) {
                    trajectoryChecked.setLocation(landPlot.getAddress());
                }
            }
            fillAreaMetrics(trajectoryChecked, info, landPlot);
            applyArchiveState(trajectoryChecked, info);
            //查询并设置工作类型信息和作物信息
            if (info.getWorkType() != null) {
                LambdaQueryWrapper<FieldWork> workWapper = new LambdaQueryWrapper<>();
                workWapper.eq(FieldWork::getId, Long.parseLong(info.getWorkType()));
                FieldWork fieldWork = fieldWorkMapper.selectOne(workWapper);
                if (fieldWork != null) {
                    trajectoryChecked.setWorkType(fieldWork.getWorkName());
                }
                //查询工作类型对应的作物id（一个农活可关联多种作物，使用 selectList）
                LambdaQueryWrapper<CropWork> cropWorkWapper = new LambdaQueryWrapper<>();
                cropWorkWapper.eq(CropWork::getWorkId, Long.parseLong(info.getWorkType()));
                List<CropWork> cropWorks = cropWorkMapper.selectList(cropWorkWapper);
                //查询并拼接所有作物名称
                if (cropWorks != null && !cropWorks.isEmpty()) {
                    List<String> cropNames = new ArrayList<>();
                    for (CropWork cw : cropWorks) {
                        Crop crop = cropMapper.selectById(cw.getCropId());
                        if (crop != null) {
                            cropNames.add(crop.getCropName());
                        }
                    }
                    if (!cropNames.isEmpty()) {
                        trajectoryChecked.setCrop(String.join("、", cropNames));
                    }
                }
            }

            records.add(trajectoryChecked);
        }

        resultPage.setRecords(records);
        return resultPage;
    }

    private List<Point> liveBufferPoints(TrajectoryInfo info) {
        if (info.getPhoneNumber() == null || info.getPlotId() == null || info.getWidth() == null
                || info.getWorkType() == null || info.getStartTime() == null) {
            return List.of();
        }
        int workType;
        try {
            workType = Integer.parseInt(info.getWorkType().trim());
        } catch (NumberFormatException invalid) {
            return List.of();
        }
        LocalDateTime start = info.getStartTime();
        LocalDateTime end = info.getEndTime() == null
                ? LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai")) : info.getEndTime();
        if (!start.isBefore(end)) {
            return List.of();
        }
        var rows = effectivePointBufferMapper.recentWorkOrderPoints(info.getPhoneNumber(), info.getPlotId(),
                workType, info.getWidth(), start, end, 10001);
        // mapper 按时间倒序返回（用于最近点场景），轨迹回放/列表需要按作业时间正序，这里反转。
        java.util.Collections.reverse(rows);
        List<Point> result = new ArrayList<>(rows.size());
        for (EffectivePointBuffer row : rows) {
            Point point = new Point(row.getLongitude(), row.getLatitude());
            point.setTime(row.getDeviceTime());
            result.add(point);
        }
        return result;
    }

    private List<Point> parsePoints(Polygon polygon, String times) {
        List<Point> points = new ArrayList<>();
        String[] timeArray = times.split(",");

        // 获取多边形的外环
        org.postgis.LinearRing ring = polygon.getRing(0);
        org.postgis.Point[] pgPoints = ring.getPoints();

        // 遍历点，跳过最后一个（它是第一个点的重复）
        for (int i = 0; i < pgPoints.length - 1; i++) {
            org.postgis.Point pgPoint = pgPoints[i];
            Point point = new Point();
            point.setLongitude(pgPoint.x);
            point.setLatitude(pgPoint.y);

            // 将时间字符串解析为 LocalDateTime
            LocalDateTime dateTime = LocalDateTime.parse(timeArray[i], DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            point.setTime(dateTime);

            points.add(point);
        }

        return points;
    }

    @Override
    public Page<Trajectory> queryByConditions(SortMessage sortMessage, String phoneNumber, Integer pageNum, Integer pageSize) {
        // 创建分页对象
        Page<TrajectoryInfo> page = new Page<>(pageNum, pageSize);

        // 创建查询条件
        LambdaQueryWrapper<TrajectoryInfo> wrapper = new LambdaQueryWrapper<>();
        // phoneNumber 为空表示全量范围账号（管理员/队长）要查看全部机手的作业单，此时不加手机号过滤。
        wrapper.eq(StringUtils.isNotBlank(phoneNumber), TrajectoryInfo::getPhoneNumber, phoneNumber);
        wrapper.and(state -> state.isNull(TrajectoryInfo::getStatus).or().ne(TrajectoryInfo::getStatus, 2));
        wrapper.orderByDesc(TrajectoryInfo::getCreatedTime);

        // 根据sortMessage应用额外的条件
        wrapper.eq(sortMessage.getWorkType() != null && !sortMessage.getWorkType().isEmpty(), TrajectoryInfo::getWorkType, sortMessage.getWorkType());
        if (StringUtils.isNotEmpty(sortMessage.getLocalDate())) {
            LocalDate date = LocalDate.parse(sortMessage.getLocalDate());
            //如果没有传开始时间和结束时间，就使用当天的整天时间
            LocalTime beginTime = sortMessage.getBeginTime() != null ? sortMessage.getBeginTime() : LocalTime.MIN;
            LocalTime endTime = sortMessage.getEndTime() != null ? sortMessage.getEndTime() : LocalTime.MAX;
            LocalDateTime startDateTime = LocalDateTime.of(date, beginTime);
            LocalDateTime endDateTime = LocalDateTime.of(date, endTime);
            wrapper.ge(TrajectoryInfo::getStartTime, startDateTime)
                    .le(TrajectoryInfo::getEndTime, endDateTime);
        }

        //位置条件
        if (StringUtils.isNotEmpty(sortMessage.getAddress())) {
            LambdaQueryWrapper<LandPlot> wrapperAddress = new LambdaQueryWrapper<>();
            wrapperAddress.like(LandPlot::getAddress, sortMessage.getAddress());
            List<LandPlot> landPlots = landPlotMapper.selectList(wrapperAddress);

            List<Long> plotIds = landPlots.stream()
                    .map(LandPlot::getId)
                    .collect(Collectors.toList());
            if (!plotIds.isEmpty()) {
                wrapper.in(TrajectoryInfo::getPlotId, plotIds);
            } else {
                // 如果没有匹配的地块，返回空的分页结果
                return new Page<>(pageNum, pageSize);
            }
        }

        // 执行分页查询
        IPage<TrajectoryInfo> infoPage = trajectoryInfoMapper.selectPage(page, wrapper);
        infoPage.getRecords().forEach(item -> {
            // created_by 可能是用户 id，也可能是 App 写入的手机号/账号；解析失败或查不到用户时保留原值，避免整页 500。
            String createdBy = item.getCreatedBy();
            if (StringUtils.isNotBlank(createdBy)) {
                try {
                    var owner = userService.selectUserById(Long.parseLong(createdBy));
                    if (owner != null && StringUtils.isNotBlank(owner.getUserName())) {
                        item.setCreatedBy(owner.getUserName());
                    }
                } catch (NumberFormatException ignored) {
                    // 非数字账号保持原样
                }
            }
        });

        // 创建结果分页对象
        Page<Trajectory> resultPage = new Page<>(infoPage.getCurrent(), infoPage.getSize(), infoPage.getTotal());
        List<Trajectory> records = new ArrayList<>();

        // 遍历 TrajectoryInfo 列表，为每个轨迹查询对应的点
        for (TrajectoryInfo info : infoPage.getRecords()) {
            Trajectory trajectory = checkNull(info);
            //设置面积信息
            if (info.getArea() != null) {
                trajectory.setArea(info.getArea());
            }
            // 查询并设置location信息
            LandPlot landPlot = null;
            if (info.getPlotId() != null) {
                landPlot = landPlotMapper.selectById(info.getPlotId());
                if (landPlot != null) {
                    trajectory.setLocation(landPlot.getAddress());
                }
            }
            fillAreaMetrics(trajectory, info, landPlot);
            //查询并设置工作类型信息
            if (info.getWorkType() != null) {
                LambdaQueryWrapper<FieldWork> workWapper = new LambdaQueryWrapper<>();
                workWapper.eq(FieldWork::getId, Long.parseLong(info.getWorkType()));
                FieldWork fieldWork = fieldWorkMapper.selectOne(workWapper);
                if (fieldWork != null) {
                    trajectory.setWorkType(fieldWork.getWorkName());
                }
                //查询工作类型对应的作物id（一个农活可关联多种作物，使用 selectList）
                LambdaQueryWrapper<CropWork> cropWorkWapper = new LambdaQueryWrapper<>();
                cropWorkWapper.eq(CropWork::getWorkId, Long.parseLong(info.getWorkType()));
                List<CropWork> cropWorks = cropWorkMapper.selectList(cropWorkWapper);
                //查询并拼接所有作物名称
                if (cropWorks != null && !cropWorks.isEmpty()) {
                    List<String> cropNames = new ArrayList<>();
                    for (CropWork cw : cropWorks) {
                        Crop crop = cropMapper.selectById(cw.getCropId());
                        if (crop != null) {
                            cropNames.add(crop.getCropName());
                        }
                    }
                    if (!cropNames.isEmpty()) {
                        trajectory.setCrop(String.join("、", cropNames));
                    }
                }
            }

            // 查询对应的 TrajectoryPoints
            LambdaQueryWrapper<TrajectoryPoints> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(TrajectoryPoints::getTrajectoryId, info.getTrajectoryInfoId());
            TrajectoryPoints points = trajectoryPointsMapper.selectOne(queryWrapper);
            //判断轨迹对应的地块类型是否是插花地，如果是插花地，则添加上应该排除的数据
            LambdaQueryWrapper<LandPlot> plotQueryWrapper = new LambdaQueryWrapper<>();
            plotQueryWrapper.eq(LandPlot::getId, info.getPlotId()).
                    eq(LandPlot::getIsDeleted, Constants.NOT_DELETED);
            LandPlot landPlotForArrangingFlowers = landPlotMapper.selectOne(plotQueryWrapper);
            if (landPlotForArrangingFlowers != null && landPlotForArrangingFlowers.getLandType().equals(LandPlotConstants.LAND_FOR_ARRANGING_FLOWERS)) {
                List<TrajectoryExclude> processedTrajectoryExcludes = trajectoryExcludeService.queryTrajectaryExcludes(info);
                trajectory.setTrajectoryExclude(processedTrajectoryExcludes);
            }
            if (points != null) {
                List<Point> trajectoryPoints = parsePoints(points.getPoints(), points.getTimes());
                trajectory.setPoints(trajectoryPoints);
            } else {
                // 未归档：trajectory_points 里没有记录，回退到 effective_point_buffer 暂存点，
                // 让平台核算列表/详情在归档前就能看到实时轨迹（与 queryAll/playback 的回退保持一致）。
                List<Point> livePoints = liveBufferPoints(info);
                if (!livePoints.isEmpty()) {
                    trajectory.setPoints(livePoints);
                }
            }
            applyArchiveState(trajectory, info);
            records.add(trajectory);
        }

        resultPage.setRecords(records);
        return resultPage;
    }

    @Override
    public Page<PlotWorkOrderRow> listPlotWorkOrders(
            long plotId, String phoneNumber, String operatorName, int pageNum, int pageSize) {
        var query = new LambdaQueryWrapper<TrajectoryInfo>()
                .select(TrajectoryInfo::getTrajectoryInfoId, TrajectoryInfo::getArea, TrajectoryInfo::getStatus)
                .eq(TrajectoryInfo::getPlotId, plotId)
                .eq(TrajectoryInfo::getPhoneNumber, phoneNumber)
                .and(state -> state.isNull(TrajectoryInfo::getStatus).or().ne(TrajectoryInfo::getStatus, 2))
                .orderByDesc(TrajectoryInfo::getCreatedTime, TrajectoryInfo::getTrajectoryInfoId);
        var source = trajectoryInfoMapper.selectPage(new Page<>(pageNum, pageSize), query);
        var result = new Page<PlotWorkOrderRow>(pageNum, pageSize, source.getTotal());
        result.setRecords(source.getRecords().stream().map(order -> {
            String status = switch (order.getStatus() == null ? -1 : order.getStatus()) {
                case 0 -> "进行中";
                case 1 -> "已完成";
                default -> "";
            };
            return new PlotWorkOrderRow(order.getTrajectoryInfoId(), order.getArea(), status, operatorName);
        }).toList());
        return result;
    }

    Trajectory checkNull(TrajectoryInfo info) {
        Trajectory trajectory = new Trajectory();
        if (info.getPlotId() != null) {
            trajectory.setPlotId(info.getPlotId());
        } else {
            trajectory.setPlotId(-1);
        }
        if (info.getTrajectoryInfoId() != null) {
            trajectory.setTrajectoryInfoId(info.getTrajectoryInfoId());
        }
        if (info.getWorkType() != null) {
            trajectory.setWorkType(info.getWorkType());
        }
        if (info.getStartTime() != null) {
            trajectory.setStartTime(info.getStartTime());
        }
        if (info.getEndTime() != null) {
            trajectory.setEndTime(info.getEndTime());
        }
        if (info.getTrajectoryImg() != null) {
            trajectory.setTrajectoryImg(info.getTrajectoryImg());
        }
        if (info.getWidth() != null) {
            trajectory.setWidth(info.getWidth());
        } else {
            trajectory.setWidth(-1);
        }
        if (info.getPhoneNumber() != null) {
            trajectory.setPhoneNumber(info.getPhoneNumber());
            // 作业单详情展示农机手称谓：按手机号反查系统用户昵称（查不到保持为空，页面显示 —）
            try {
                SysUser operator = userService.selectUserByUserName(info.getPhoneNumber());
                if (operator != null && StringUtils.isNotBlank(operator.getNickName())) {
                    trajectory.setOperatorName(operator.getNickName());
                }
            } catch (Exception ignored) {
                // 反查失败不影响轨迹数据返回
            }
        }
        if (info.getFarmWorkId() != null) {
            trajectory.setFarmWorkId(info.getFarmWorkId());
        }
        if (info.getArea() != null) {
            trajectory.setArea(info.getArea());
        }
        if (info.getReportedArea() != null) {
            trajectory.setReportedArea(info.getReportedArea());
        }
        trajectory.setPaused(Boolean.TRUE.equals(info.getPaused()));
        trajectory.setPausedAt(info.getPausedAt());
        trajectory.setPausedSeconds(info.getPausedSeconds() == null ? 0L : info.getPausedSeconds());
        return trajectory;
    }

    /**
     * 回填面积口径：
     * area = 平台按轨迹核算的 GPS 实际有效面积；reportedArea = 农户/终端上报面积；
     * landArea = 地块登记面积；diffRate = (上报 - GPS 实际) / 上报 * 100，上报为空或 0 时为 null。
     */
    private void fillAreaMetrics(Trajectory trajectory, TrajectoryInfo info, LandPlot plot) {
        if (plot != null && plot.getLandArea() != null) {
            trajectory.setLandArea(BigDecimal.valueOf(plot.getLandArea()));
        }
        trajectory.setDiffRate(calcDiffRate(info.getReportedArea(), info.getArea()));
    }

    /**
     * 归档状态与暂存预估：
     * archived 只认正式回填的核算面积（归档流程写入 info.area），暂存预估不得冒充已核算；
     * 未归档时按暂存点做幅宽去重预估（平方米转亩，不做地块裁剪），写入 estimateArea 仅供参考，
     * 预估失败不阻断列表加载。
     */
    private void applyArchiveState(Trajectory trajectory, TrajectoryInfo info) {
        boolean archived = info.getArea() != null;
        trajectory.setArchived(archived);
        if (archived) {
            return;
        }
        List<Point> pts = trajectory.getPoints();
        if (pts == null || pts.size() < 2 || info.getWidth() == null || info.getWidth() <= 0) {
            return;
        }
        try {
            BigDecimal squareMetres = areaCalculationService
                    .calculateTrajectoryAreaAndDuplicateRemoval(pts, info.getWidth());
            trajectory.setEstimateArea(squareMetres.multiply(new BigDecimal("0.0015"))
                    .setScale(4, RoundingMode.HALF_UP));
        } catch (RuntimeException ignored) {
            // 预估失败保持预估面积为空，不影响列表与其他字段
        }
    }

    private static BigDecimal calcDiffRate(BigDecimal reported, BigDecimal effective) {
        if (reported == null || reported.signum() <= 0 || effective == null) {
            return null;
        }
        return reported.subtract(effective)
                .divide(reported, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }
}
