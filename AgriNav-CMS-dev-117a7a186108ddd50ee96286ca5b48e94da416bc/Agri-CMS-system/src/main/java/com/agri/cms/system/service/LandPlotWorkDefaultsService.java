package com.agri.cms.system.service;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.LandPlotWorkDefaultsMapper;
import com.agri.cms.system.service.accounting.TrajectoryAccountingService;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.baomidou.dynamic.datasource.annotation.DS;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
@DS("pg")
public class LandPlotWorkDefaultsService {
    public record Defaults(BigDecimal unitPrice, Integer widthCm, String qualityRequirement) { }
    public record Request(BigDecimal unitPrice, BigDecimal widthCm, String qualityRequirement) { }

    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");
    private final LandPlotWorkDefaultsMapper mapper;

    public LandPlotWorkDefaultsService(LandPlotWorkDefaultsMapper mapper) {
        this.mapper = mapper;
    }

    public Defaults get(long id, Actor actor) {
        requireEditable(id, actor, false);
        Defaults defaults = mapper.find(id);
        return defaults == null ? new Defaults(null, null, null) : defaults;
    }

    @Transactional(rollbackFor = Exception.class)
    public Defaults save(long id, Request request, Actor actor) {
        requireEditable(id, actor, true);
        if (request == null) {
            throw new ServiceException("请填写作业配置");
        }
        BigDecimal price = request.unitPrice();
        Integer width = null;
        if (price != null && (price.signum() < 0 || price.compareTo(MAX_PRICE) > 0
                || price.stripTrailingZeros().scale() > 2)) {
            throw new ServiceException("单价须为非负数，最多两位小数");
        }
        if (request.widthCm() != null) {
            try {
                width = request.widthCm().intValueExact();
            } catch (ArithmeticException invalid) {
                throw new ServiceException("幅宽须使用整数厘米");
            }
            if (width < 1 || width > TrajectoryAccountingService.MAX_WIDTH_CM) {
                throw new ServiceException("幅宽必须在 1 至 " + TrajectoryAccountingService.MAX_WIDTH_CM + " 厘米之间");
            }
        }
        String quality = request.qualityRequirement() == null ? null : request.qualityRequirement().strip();
        if (quality != null && quality.length() > 500) {
            throw new ServiceException("质量要求最多 500 字");
        }
        Defaults defaults = new Defaults(price == null ? null : price.setScale(2, RoundingMode.UNNECESSARY), width,
                quality == null || quality.isEmpty() ? null : quality);
        if (mapper.save(id, defaults, Long.toString(actor.userId())) != 1) {
            throw new ServiceException("地块作业配置保存失败");
        }
        return defaults;
    }

    private void requireEditable(long id, Actor actor, boolean lock) {
        if (actor == null || actor.userId() <= 0) {
            throw new ServiceException("请先登录", 401);
        }
        String creator = actor.admin() ? null : Long.toString(actor.userId());
        Long match = mapper.editablePlot(id, creator, lock);
        if (match == null) {
            throw new ServiceException("地块不存在、已停用或无权维护", 403);
        }
        if (!mapper.hasDefaultsTable()) {
            throw new ServiceException("地块作业配置表尚未初始化，请先应用数据库迁移");
        }
    }
}
