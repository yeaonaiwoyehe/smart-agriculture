package com.agri.cms.system.service.boundary;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.LandPlotBoundaryEditMapper;
import com.agri.cms.system.mapper.LandPlotSplitMapper;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.geo.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import static com.agri.cms.system.service.boundary.LandPlotBoundaryEditModels.*;

@Service
@DS("pg")
public class LandPlotBoundaryEditService {
    private static final Logger log = LoggerFactory.getLogger(LandPlotBoundaryEditService.class);
    private static final GeometryFactory GEOMETRY = new GeometryFactory();
    private final LandPlotBoundaryEditMapper mapper;
    private final LandPlotSplitMapper plotMapper;
    private final RedisCache redis;

    public LandPlotBoundaryEditService(LandPlotBoundaryEditMapper mapper, LandPlotSplitMapper plotMapper,
                                       RedisCache redis) {
        this.mapper = mapper;
        this.plotMapper = plotMapper;
        this.redis = redis;
    }

    public Source source(long id, Actor actor) {
        return source(id, actor, false);
    }

    public Preview preview(long id, Request request, Actor actor) {
        Source source = source(id, actor, false);
        String wkt = validateRequest(request, source);
        Candidate candidate = calculate(id, wkt);
        return result(source, candidate);
    }

    public List<Version> versions(long id, Long before, Actor actor) {
        source(id, actor, false);
        requireVersionTable();
        return mapper.versions(id, before);
    }

    @Transactional(rollbackFor = Exception.class)
    public Preview save(long id, Request request, Actor actor) {
        Source before = source(id, actor, true);
        String wkt = validateRequest(request, before);
        if (plotMapper.hasOpenWork(id)) {
            throw new ServiceException("地块有关联的进行中作业或有效任务，请处理后再编辑");
        }
        Candidate candidate = calculate(id, wkt);
        requireVersionTable();
        String editor = Long.toString(actor.userId());
        requireWrite(mapper.updateBoundary(id, wkt, candidate.areaMu(), editor));
        plotMapper.retireBoundary(id);
        requireWrite(mapper.insertBoundaryIndex(id, IdWorker.getId()));
        Source after = source(id, actor, false);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    redis.setCacheGeoValue(Constants.LAND_PLOT_GEO_KEY,
                            new Point(candidate.longitude(), candidate.latitude()), id);
                } catch (RuntimeException failure) {
                    log.warn("地块 {} 边界已保存，更新附近地块索引失败", id, failure);
                }
            }
        });
        return new Preview(after.revision(), candidate.geometry(), rounded(before.areaMu()), rounded(candidate.areaMu()));
    }

    private Source source(long id, Actor actor, boolean lock) {
        if (actor == null || actor.userId() <= 0) {
            throw new ServiceException("请先登录", 401);
        }
        Source result = mapper.source(id, actor.admin() ? null : Long.toString(actor.userId()), lock);
        if (result == null) {
            throw new ServiceException("地块不存在、已停用或无权维护", 403);
        }
        if (result.geometry() == null) {
            throw new ServiceException("地块尚无边界，请先补录原始边界");
        }
        return result;
    }

    private String validateRequest(Request request, Source source) {
        if (request == null || !source.revision().equals(request.revision())) {
            throw new ServiceException("地块边界或排除区已变化，请重新打开边界微调窗口", 409);
        }
        try {
            List<List<List<Double>>> coordinates = request.coordinates();
            if (coordinates == null || coordinates.isEmpty()) {
                throw new IllegalArgumentException("请提供地块边界坐标");
            }
            LinearRing shell = ring(coordinates.get(0));
            LinearRing[] holes = new LinearRing[coordinates.size() - 1];
            for (int i = 1; i < coordinates.size(); i++) {
                holes[i - 1] = ring(coordinates.get(i));
            }
            Polygon polygon = GEOMETRY.createPolygon(shell, holes);
            if (!polygon.isValid() || polygon.getArea() <= 0 || polygon.getEnvelopeInternal().getWidth() >= 180) {
                throw new IllegalArgumentException("边界自相交、退化或包含无效内环，请调整顶点");
            }
            return polygon.toText();
        } catch (IllegalArgumentException invalid) {
            throw new ServiceException(invalid.getMessage());
        }
    }

    private LinearRing ring(List<List<Double>> positions) {
        if (positions == null || positions.size() < 4) {
            throw new IllegalArgumentException("每圈边界至少需要三个不同的顶点");
        }
        Coordinate[] ring = new Coordinate[positions.size()];
        for (int i = 0; i < ring.length; i++) {
            List<Double> point = positions.get(i);
            if (point == null || point.size() != 2) {
                throw new IllegalArgumentException("顶点必须是 [经度, 纬度] 坐标");
            }
            BoundaryCoordinates.validate(point.get(0), point.get(1));
            ring[i] = new Coordinate(point.get(0), point.get(1));
            if (i > 0 && ring[i].equals2D(ring[i - 1])) {
                throw new IllegalArgumentException("相邻顶点不能重合");
            }
        }
        if (!ring[0].equals2D(ring[ring.length - 1])) {
            throw new IllegalArgumentException("边界首尾必须闭合");
        }
        return GEOMETRY.createLinearRing(ring);
    }

    private Candidate calculate(long id, String wkt) {
        Candidate candidate = mapper.calculate(id, wkt);
        if (candidate == null || candidate.areaMu() == null || candidate.areaMu().signum() <= 0) {
            throw new ServiceException("边界无效或有效面积为零");
        }
        if (!candidate.exclusionsCovered()) {
            throw new ServiceException("调整后的边界必须包含原有排除区");
        }
        if (!candidate.changed()) {
            throw new ServiceException("边界未发生变化");
        }
        return candidate;
    }

    private static Preview result(Source source, Candidate candidate) {
        return new Preview(source.revision(), candidate.geometry(), rounded(source.areaMu()), rounded(candidate.areaMu()));
    }

    private static BigDecimal rounded(BigDecimal value) {
        return value == null ? null : value.setScale(4, RoundingMode.HALF_UP);
    }

    private static void requireWrite(int affected) {
        if (affected != 1) {
            throw new ServiceException("边界保存失败，请刷新后重试");
        }
    }

    private void requireVersionTable() {
        if (!mapper.hasVersionTable()) {
            throw new ServiceException("边界版本功能尚未初始化，请先应用数据库迁移");
        }
    }
}
