package com.agri.cms.system.service.merge;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.GeoJsonLandPlotImportMapper;
import com.agri.cms.system.mapper.LandPlotMergeMapper;
import com.agri.cms.system.mapper.LandPlotSplitMapper;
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
import java.util.List;
import static com.agri.cms.system.service.merge.LandPlotMergeModels.*;

@Service
@DS("pg")
public class LandPlotMergeService {
    private static final Logger log = LoggerFactory.getLogger(LandPlotMergeService.class);
    private final LandPlotMergeMapper mapper;
    private final LandPlotSplitMapper plots;
    private final GeoJsonLandPlotImportMapper geometry;
    private final RedisCache redis;

    public LandPlotMergeService(LandPlotMergeMapper mapper, LandPlotSplitMapper plots,
                                GeoJsonLandPlotImportMapper geometry, RedisCache redis) {
        this.mapper = mapper;
        this.plots = plots;
        this.geometry = geometry;
        this.redis = redis;
    }

    public Preview preview(Request request, Actor actor) {
        List<Long> ids = validate(request, actor, false);
        Calculation result = calculate(ids);
        return new Preview(result.revision(), result.originals(), result.geometry(),
                mu(result.originalAreaM2()), mu(result.areaM2()));
    }

    @Transactional(rollbackFor = Exception.class)
    public Saved merge(Request request, Actor actor) {
        List<Long> ids = validate(request, actor, true);
        if (!mapper.hasTable() || !geometry.hasCodeTable()) {
            throw new ServiceException("请先应用地块合并和地块编码表迁移");
        }
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > 100) {
            throw new ServiceException("新地块名称须为1至100个字符");
        }
        Calculation result = calculate(ids);
        if (!result.revision().equals(request.revision())) {
            throw new ServiceException("源地块或分组已变化，请重新预览后保存", 409);
        }
        long merged = IdWorker.getId();
        String actorId = Long.toString(actor.userId());
        String code = "DK-" + merged;
        requireWrite(mapper.insertMerged(ids.get(0), merged, name, result, actorId, mapper.hasDeptColumn()));
        requireWrite(geometry.insertCode(code, merged, actorId));
        requireWrite(geometry.insertBoundary(merged));
        for (String wkt : mapper.exclusions(ids.get(0), ids.get(1))) {
            requireWrite(plots.insertExclusion(merged, IdWorker.getId(), wkt));
        }
        if (plots.hasGroupsTable()) {
            plots.copyGroups(ids.get(0), merged, actorId);
        }
        for (long source : ids) {
            requireWrite(mapper.recordSource(source, merged, actorId));
            requireWrite(plots.retireParent(source, actorId));
            plots.retireBoundary(source);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    for (long source : ids) redis.deleteCacheGeoValue(Constants.LAND_PLOT_GEO_KEY, source);
                    redis.setCacheGeoValue(Constants.LAND_PLOT_GEO_KEY,
                            new org.springframework.data.geo.Point(result.longitude(), result.latitude()), merged);
                } catch (RuntimeException failure) {
                    log.warn("地块合并 {} 已提交，位置索引待更新", merged, failure);
                }
            }
        });
        return new Saved(Long.toString(merged), code, mu(result.areaM2()));
    }

    public List<History> history(long id, Actor actor) {
        requireActor(actor);
        if (!mapper.hasTable()) return List.of();
        return mapper.history(id, actor.admin() ? null : Long.toString(actor.userId()));
    }

    private List<Long> validate(Request request, Actor actor, boolean lock) {
        requireActor(actor);
        if (request == null || request.ids() == null || request.ids().size() != 2
                || request.ids().stream().anyMatch(id -> id == null || id <= 0)
                || request.ids().get(0).equals(request.ids().get(1))) {
            throw new ServiceException("请选择两个不同的地块");
        }
        // 按固定顺序加锁，避免相反顺序的并发合并产生死锁。
        List<Long> ids = request.ids().stream().sorted().toList();
        String creator = actor.admin() ? null : Long.toString(actor.userId());
        for (long id : ids) {
            var plot = plots.source(id, creator, lock);
            if (plot == null) throw new ServiceException("地块不存在、已停用或无权维护", 403);
            if (plot.areaM2() == null || plot.areaM2().signum() <= 0) {
                throw new ServiceException("源地块边界或有效面积异常");
            }
            if (plots.hasOpenWork(id)) throw new ServiceException("源地块存在进行中作业或有效任务，请先处理");
        }
        return ids;
    }

    private Calculation calculate(List<Long> ids) {
        Calculation result = mapper.calculate(ids.get(0), ids.get(1), plots.hasGroupsTable());
        if (result == null) throw new ServiceException("地块状态已变化，请刷新后重新选择", 409);
        if (!result.compatible()) {
            throw new ServiceException("两块地的管理人、部门、权属、地块类型或分组不同，请先核对后统一");
        }
        if (!result.adjacent()) throw new ServiceException("请选择共用一段边界且没有重叠的两块地");
        if (result.areaM2() == null || result.areaM2().signum() <= 0) throw new ServiceException("合并后的有效面积异常");
        BigDecimal tolerance = result.originalAreaM2().multiply(new BigDecimal("0.0001")).max(new BigDecimal("0.1"));
        if (result.areaM2().subtract(result.originalAreaM2()).abs().compareTo(tolerance) > 0) {
            throw new ServiceException("合并前后面积校验失败，请核对边界和排除区");
        }
        return result;
    }

    private void requireActor(Actor actor) {
        if (actor == null || actor.userId() <= 0) throw new ServiceException("请先登录", 401);
    }

    private BigDecimal mu(BigDecimal m2) {
        return m2.multiply(new BigDecimal("0.0015")).setScale(4, RoundingMode.HALF_UP);
    }

    private void requireWrite(int count) {
        if (count != 1) throw new ServiceException("地块合并保存失败，请刷新后重试");
    }
}
