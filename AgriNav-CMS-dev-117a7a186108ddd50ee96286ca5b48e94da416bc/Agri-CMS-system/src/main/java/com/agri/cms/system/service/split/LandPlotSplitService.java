package com.agri.cms.system.service.split;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.GeoJsonLandPlotImportMapper;
import com.agri.cms.system.mapper.LandPlotSplitMapper;
import com.agri.cms.system.service.boundary.BoundaryCoordinates;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import static com.agri.cms.system.service.split.LandPlotSplitModels.*;

@Service
@DS("pg")
public class LandPlotSplitService {
    private static final Logger log = LoggerFactory.getLogger(LandPlotSplitService.class);
    private static final BigDecimal MU_PER_M2 = new BigDecimal("0.0015");
    private final LandPlotSplitMapper mapper;
    private final GeoJsonLandPlotImportMapper geometryWriter;
    private final RedisCache redis;

    public LandPlotSplitService(LandPlotSplitMapper mapper, GeoJsonLandPlotImportMapper geometryWriter, RedisCache redis) {
        this.mapper = mapper;
        this.geometryWriter = geometryWriter;
        this.redis = redis;
    }

    public Source source(long id, Actor actor) {
        return source(id, actor, false);
    }

    public Preview preview(long id, Request request, Actor actor) {
        Source source = source(id, actor, false);
        List<Piece> pieces = calculate(id, source, request);
        return new Preview(source.revision(), mu(source.areaM2()), pieces.stream()
                .map(piece -> new Part(piece.geometry(), mu(piece.areaM2()))).toList());
    }

    @Transactional(rollbackFor = Exception.class)
    public Saved split(long id, Request request, Actor actor) {
        Source source = source(id, actor, true);
        if (!mapper.hasSplitTable() || !geometryWriter.hasCodeTable()) {
            throw new ServiceException("地块拆分表或地块编码表尚未初始化，请先运行对应数据库迁移");
        }
        if (mapper.hasOpenWork(id)) {
            throw new ServiceException("该地块仍有关联的进行中作业或有效任务，请先处理后再拆分");
        }
        List<Piece> pieces = calculate(id, source, request);
        boolean copyGroups = mapper.hasGroupsTable();
        String actorId = String.valueOf(actor.userId());
        List<Child> children = new ArrayList<>(2);
        long[] childIds = { IdWorker.getId(), IdWorker.getId() };
        for (int index = 0; index < childIds.length; index++) {
            long childId = childIds[index];
            Piece piece = pieces.get(index);
            String code = "DK-" + childId;
            requireWrite(mapper.insertChild(id, childId, "-" + (index + 1), piece, actorId));
            requireWrite(geometryWriter.insertCode(code, childId, actorId));
            requireWrite(geometryWriter.insertBoundary(childId));
            for (String exclusion : mapper.getExclusionPieces(id, childId)) {
                requireWrite(mapper.insertExclusion(childId, IdWorker.getId(), exclusion));
            }
            if (copyGroups) {
                mapper.copyGroups(id, childId, actorId);
            }
            children.add(new Child(Long.toString(childId), code, mu(piece.areaM2())));
        }
        requireWrite(mapper.recordSplit(id, childIds[0], childIds[1], actorId));
        requireWrite(mapper.retireParent(id, actorId));
        mapper.retireBoundary(id);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                refreshLocationIndex(id, childIds, pieces);
            }
        });
        return new Saved(List.copyOf(children));
    }

    private Source source(long id, Actor actor, boolean lock) {
        if (actor == null || actor.userId() <= 0) {
            throw new ServiceException("请先登录", 401);
        }
        Source source = mapper.source(id, actor.admin() ? null : String.valueOf(actor.userId()), lock);
        if (source == null) {
            throw new ServiceException("地块不存在、已拆分或无权维护", 403);
        }
        if (source.areaM2() == null || source.areaM2().signum() <= 0) {
            throw new ServiceException("地块边界或有效面积异常，请先核对地块");
        }
        return source;
    }

    private List<Piece> calculate(long id, Source source, Request request) {
        if (request == null || request.start() == null || request.end() == null) {
            throw new ServiceException("请在地图上选择切割线的两个端点");
        }
        if (!source.revision().equals(request.revision())) {
            throw new ServiceException("地块边界或排除区已变化，请重新打开拆分窗口", 409);
        }
        Point start = request.start();
        Point end = request.end();
        try {
            BoundaryCoordinates.validate(start.longitude(), start.latitude());
            BoundaryCoordinates.validate(end.longitude(), end.latitude());
        } catch (IllegalArgumentException invalid) {
            throw new ServiceException(invalid.getMessage());
        }
        if (start.longitude().doubleValue() == end.longitude().doubleValue()
                && start.latitude().doubleValue() == end.latitude().doubleValue()) {
            throw new ServiceException("切割线的两个端点不能重合");
        }
        String line = "LINESTRING(" + start.longitude() + " " + start.latitude() + ","
                + end.longitude() + " " + end.latitude() + ")";
        List<Piece> pieces = mapper.cut(id, line);
        if (pieces.size() != 2 || pieces.stream().anyMatch(piece -> piece.areaM2() == null || piece.areaM2().signum() <= 0)) {
            throw new ServiceException("切割线须穿过地块内部并恰好得到两块有效地块，请重新画线");
        }
        BigDecimal total = pieces.get(0).areaM2().add(pieces.get(1).areaM2());
        BigDecimal tolerance = source.areaM2().multiply(new BigDecimal("0.0001")).max(new BigDecimal("0.1"));
        if (total.subtract(source.areaM2()).abs().compareTo(tolerance) > 0) {
            throw new ServiceException("拆分前后面积校验失败，请检查边界和排除区");
        }
        return pieces;
    }

    private void refreshLocationIndex(long parent, long[] ids, List<Piece> pieces) {
        try {
            redis.deleteCacheGeoValue(Constants.LAND_PLOT_GEO_KEY, parent);
            for (int index = 0; index < ids.length; index++) {
                Piece piece = pieces.get(index);
                redis.setCacheGeoValue(Constants.LAND_PLOT_GEO_KEY,
                        new org.springframework.data.geo.Point(piece.longitude(), piece.latitude()), ids[index]);
            }
        } catch (RuntimeException failure) {
            log.warn("地块 {} 已拆分，更新附近地块索引失败", parent, failure);
        }
    }

    private BigDecimal mu(BigDecimal area) {
        return area.multiply(MU_PER_M2).setScale(4, RoundingMode.HALF_UP);
    }

    private void requireWrite(int count) {
        if (count != 1) {
            throw new ServiceException("地块拆分写入失败，请刷新后重试");
        }
    }
}
