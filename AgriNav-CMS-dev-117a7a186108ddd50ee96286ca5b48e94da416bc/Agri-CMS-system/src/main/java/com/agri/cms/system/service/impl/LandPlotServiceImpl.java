package com.agri.cms.system.service.impl;

import cn.hutool.core.util.NumberUtil;
import cn.hutool.core.util.ObjectUtil;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.constant.LandPlotConstants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.LandPlotException;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.StringUtils;
import com.agri.cms.common.utils.file.FileUploadUtils;
import com.agri.cms.system.domain.dto.AddressAreaDTO;
import com.agri.cms.system.domain.LandAddress;
import com.agri.cms.system.domain.EffectivePointBuffer;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.dto.LandPlotQueryDTO;
import com.agri.cms.system.domain.record.LandPlotRecord;
import com.agri.cms.system.domain.vo.HeatmapDataVO;
import com.agri.cms.system.domain.vo.LandLedgerDistrict;
import com.agri.cms.system.domain.vo.LandLedgerGroupStat;
import com.agri.cms.system.domain.vo.LandLedgerOverview;
import com.agri.cms.system.domain.vo.LandLedgerRow;
import com.agri.cms.system.domain.vo.LandPlotVO;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.LandPlotSplitMapper;
import com.agri.cms.system.mapper.LandPlotMergeMapper;
import com.agri.cms.system.mapper.RegionManageMapper;
import com.agri.cms.system.mapper.VillageManageMapper;
import com.agri.cms.system.mapper.GeoJsonLandPlotImportMapper;
import com.agri.cms.system.mapper.EffectivePointBufferMapper;
import com.agri.cms.system.service.ILandAddressService;
import com.agri.cms.system.service.ILandPlotExcludeService;
import com.agri.cms.system.service.ISysUserService;
import com.agri.cms.system.service.LandPlotService;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.elasticsearch.index.query.BoolQueryBuilder;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.search.SearchHit;
import org.postgis.Polygon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchTemplate;
import org.springframework.data.elasticsearch.client.elc.NativeQueryBuilder;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.geo.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.agri.cms.common.utils.SecurityUtils.getUsername;

/**
 * @author simon
 * @since 2024/9/19
 */
@Service
//@Transactional(rollbackFor = Exception.class)
public class LandPlotServiceImpl extends ServiceImpl<LandPlotMapper, LandPlot> implements LandPlotService {


    private static final Logger log = LoggerFactory.getLogger(LandPlotServiceImpl.class);

    @Resource
    private RedisCache redisCache;
    @Resource
    private LandPlotMapper landPlotMapper;
    @Resource
    private LandPlotSplitMapper landPlotSplitMapper;
    @Resource
    private LandPlotMergeMapper landPlotMergeMapper;

    @Resource
    private GeoJsonLandPlotImportMapper importMapper;
    @Resource
    private ILandAddressService landAddressService;
    @Resource
    private ILandPlotExcludeService landPlotExcludeService;
    @Resource
    @Lazy
    private CheckPathServiceImpl checkPathService;
    @Resource
    private ISysUserService sysUserService;

    @Resource
    private ElasticsearchTemplate template;

    @Resource
    private EffectivePointBufferMapper effectivePointBufferMapper;

    @Resource
    private RegionManageMapper regionManageMapper;

    @Resource
    private VillageManageMapper villageManageMapper;

    @Override
    @Transactional
    public List<LandPlot> getLandPlotByCreatorName(Long userId, Long current, Long size) {
        LoginScope scope = LoginScope.current();
        LambdaQueryWrapper<LandPlot> plotQueryWrapper = new LambdaQueryWrapper<>();
        plotQueryWrapper.eq(LandPlot::getIsDeleted, Constants.NOT_DELETED);
        if (scope.isFullScope()) {
            // 全量角色：不加归属条件
        } else if (scope.isTeamLeader()) {
            plotQueryWrapper.eq(LandPlot::getDeptId, scope.getDeptId());
        } else {
            plotQueryWrapper.eq(LandPlot::getCreateBy, String.valueOf(userId));
        }
        // 降序
        plotQueryWrapper.orderByDesc(LandPlot::getCreateTime);
        return list(new Page<>(current, size), plotQueryWrapper);
    }

    @Override
    public IPage<LandLedgerRow> getLedgerPage(Long userId, long current, long size, String keyword, String district, String village) {
        LoginScope scope = LoginScope.current();
        boolean fullScope = scope.isFullScope();
        Long deptId = scope.isTeamLeader() ? scope.getDeptId() : null;
        return landPlotMapper.selectLedgerPage(new Page<>(current, size), userId.toString(), keyword, district, village,
                importMapper.hasCodeTable(), landPlotMapper.hasDemoProfiles(), fullScope, deptId);
    }

    @Override
    public LandLedgerOverview getLedgerOverview(Long userId, String keyword, String district, String village) {
        LoginScope scope = LoginScope.current();
        boolean fullScope = scope.isFullScope();
        Long deptId = scope.isTeamLeader() ? scope.getDeptId() : null;
        boolean codes = importMapper.hasCodeTable();
        boolean profiles = landPlotMapper.hasDemoProfiles();
        Map<String, Object> totals = landPlotMapper.selectLedgerTotals(userId.toString(), keyword, district, village,
                codes, profiles, fullScope, deptId);
        LandLedgerOverview overview = new LandLedgerOverview();
        overview.setTotal(longValue(totals, "total"));
        overview.setArea(doubleValue(totals, "area"));
        overview.setCodedCount(longValue(totals, "codedCount"));
        overview.setDemoCount(longValue(totals, "demoCount"));
        overview.setPendingCount(longValue(totals, "pendingCount"));
        List<LandLedgerGroupStat> villages = landPlotMapper.selectLedgerVillageStats(userId.toString(), fullScope, deptId);
        List<LandLedgerGroupStat> districts = landPlotMapper.selectLedgerDistrictStats(userId.toString(), fullScope, deptId);
        overview.setVillages(villages);
        overview.setDistricts(districts);
        return overview;
    }

    private static Long longValue(Map<String, Object> map, String key) {
        Object value = mapValue(map, key);
        return value == null ? 0L : ((Number) value).longValue();
    }

    private static Double doubleValue(Map<String, Object> map, String key) {
        Object value = mapValue(map, key);
        return value == null ? 0D : ((Number) value).doubleValue();
    }

    private static Object mapValue(Map<String, Object> map, String key) {
        if (map == null) return null;
        if (map.containsKey(key)) return map.get(key);
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) return entry.getValue();
        }
        return null;
    }

    @Override
    public List<LandLedgerDistrict> summarizeLedger(Long userId) {
        LoginScope scope = LoginScope.current();
        boolean fullScope = scope.isFullScope();
        Long deptId = scope.isTeamLeader() ? scope.getDeptId() : null;
        return landPlotMapper.summarizeLedger(userId.toString(), importMapper.hasCodeTable(),
                landPlotMapper.hasDemoProfiles(), fullScope, deptId);
    }

    /** 校验表单提交的所属片区：必须是田野通下未删除的二级片区（sys_dept） */
    private Long resolveRegionDeptId(Long deptId) {
        if (deptId == null) return null;
        if (regionManageMapper.selectRegion(deptId) == null) {
            throw new LandPlotException("所属片区不存在或已删除，请重新选择所属片区");
        }
        return deptId;
    }

    @Override
    @Transactional
    public AjaxResult updateLandPlot(LandPlotVO landPlotVO, MultipartFile file) {
        AjaxResult params = AjaxResult.success();
        LandPlot landPlot = new LandPlot();
        BeanUtils.copyProperties(landPlotVO, landPlot);
        String villageCode = landPlotVO.getVillageCode() == null ? null : landPlotVO.getVillageCode().trim();
        if (StringUtils.isNotBlank(villageCode) && villageManageMapper.villageName(villageCode) == null) {
            throw new LandPlotException("所属行政村不存在或已删除，请重新选择所属行政村");
        }
        try {
            // 检查重复性(排除自身ID)
            if (StringUtils.isNotBlank(landPlot.getLandName()) && StringUtils.isNotBlank(landPlot.getAddress())) {
                LambdaQueryWrapper<LandPlot> landPlotQueryWrapper = new LambdaQueryWrapper<>();
                landPlotQueryWrapper.eq(LandPlot::getLandName, landPlot.getLandName())
                        .eq(LandPlot::getIsDeleted, Constants.NOT_DELETED)
                        .eq(LandPlot::getAddress, landPlot.getAddress())
                        // 排除自身ID
                        .ne(LandPlot::getId, landPlot.getId());
                if (count(landPlotQueryWrapper) > 0) {
                    throw new LandPlotException(LandPlotConstants.LAND_PLOT_DUPLICATE_EXCEPTION);
                }
            }

        landPlot.setBoundary(new Polygon(landPlotVO.getBoundary()));
        if (landPlotVO.getDeptId() != null) {
            landPlot.setDeptId(resolveRegionDeptId(landPlotVO.getDeptId()));
        }
        landPlot.setUpdateBy(SecurityUtils.getUserId().toString());
            landPlot.setUpdateTime(LocalDateTime.now());
            if (file != null && !file.isEmpty()) {
                String image = FileUploadUtils.uploadMinio(file);
                landPlot.setImage(image);
                params.put("url", image);
            }
            params.put("data", saveOrUpdate(landPlot));
            // 行政村归组：villageCode 为 null 时保持原归属；为空串时清空（台账按地址兜底）；非空时写入/覆盖
            if (landPlotVO.getVillageCode() != null) {
                if (villageCode.isEmpty()) {
                    villageManageMapper.unassignVillage(landPlot.getId());
                } else {
                    villageManageMapper.assignVillage(landPlot.getId(), villageCode,
                            String.valueOf(SecurityUtils.getUserId()));
                }
            }
            return params;
        } catch (SQLException | IOException e) {
            throw new LandPlotException(LandPlotConstants.LAND_PLOT_UPDATE_EXCEPTION, e);
        }
    }

    @Override
    @Transactional
    public AjaxResult addLandPlot(LandPlotVO landPlotVO, MultipartFile file) {
        AjaxResult params = AjaxResult.success();
        LandPlot landPlot = new LandPlot();
        BeanUtils.copyProperties(landPlotVO, landPlot);
        String villageCode = landPlotVO.getVillageCode() == null ? null : landPlotVO.getVillageCode().trim();
        if (StringUtils.isNotBlank(villageCode) && villageManageMapper.villageName(villageCode) == null) {
            throw new LandPlotException("所属行政村不存在或已删除，请重新选择所属行政村");
        }
        try {
            landPlot.setBoundary(new Polygon(landPlotVO.getBoundary()));
            landPlot.setCenterPoint(new org.postgis.Point(landPlotVO.getCenterPoint()));
            landPlot.setIsDeleted(Constants.NOT_DELETED);
            landPlot.setCreateBy(SecurityUtils.getUserId().toString());
            // 新增地块：优先使用表单选择的片区；未选择时默认取当前账号所属片区（仅当它是有效片区）
            Long requestedDeptId;
            if (landPlotVO.getDeptId() != null) {
                requestedDeptId = resolveRegionDeptId(landPlotVO.getDeptId());
            } else {
                Long currentDeptId = SecurityUtils.getDeptId();
                requestedDeptId = currentDeptId != null && regionManageMapper.selectRegion(currentDeptId) != null
                        ? currentDeptId : null;
            }
            landPlot.setDeptId(requestedDeptId);
            landPlot.setUpdateBy(SecurityUtils.getUserId().toString());
            landPlot.setUpdateTime(LocalDateTime.now());
            landPlot.setCreateTime(LocalDateTime.now());
            // 地块影像改为可选：没有上传时 image 留空，不再强制新增必须带图
            if (file != null && !file.isEmpty()) {
                String image = FileUploadUtils.uploadMinio(file);
                landPlot.setImage(image);
                params.put("url", image);
            }

            // 判断地名和地址名称，除去本身的重复
            handleRepeat(landPlot);
            // 保存地块信息
            if (! save(landPlot)) {
                throw new LandPlotException(LandPlotConstants.LAND_PLOT_ADD_EXCEPTION);
            }
            params.put("data", landPlot);

            // 行政村归组：写入所选行政村；之后台账按村筛选/统计使用该归属
            if (StringUtils.isNotBlank(villageCode)) {
                villageManageMapper.assignVillage(landPlot.getId(), villageCode,
                        String.valueOf(SecurityUtils.getUserId()));
            }

            // 补地块编码：编码单独存在 land_plot_import_code 表，原先只有导入/合并/拆分
            // 才会写入，手工新建的地块在台账一直显示「—」。这里统一补 DK-{id}（幂等）。
            try {
                importMapper.insertCodeIfAbsent("DK-" + landPlot.getId(), landPlot.getId(),
                        SecurityUtils.getUserId().toString());
            } catch (Exception e) {
                // 编码补写失败不影响地块入库
                log.warn("补充地块编码失败：id={} {}", landPlot.getId(), e.getMessage());
            }

            //如果是插花地则插入子地块
            if (StringUtils.isNotBlank(landPlotVO.getLandType()) && landPlotVO.getLandType().equals(LandPlotConstants.LAND_FOR_ARRANGING_FLOWERS)) {
                List<String> landPlotExcludes = landPlotVO.getLandPlotExcludes();
                landPlotExcludeService.batchSave(landPlotExcludes, landPlot.getId());
            }

            // 添加到redis：Spring Data Geo Point 构造为 (longitude, latitude)，WKT 为 POINT(lng lat)
            String point = landPlotVO.getCenterPoint();
            String lngText = point.substring(point.indexOf("(") + 1, point.indexOf(" "));
            String latText = point.substring(point.indexOf(" ") + 1, point.indexOf(")"));
            redisCache.setCacheGeoValue(
                    Constants.LAND_PLOT_GEO_KEY,
                    new Point(Double.parseDouble(lngText), Double.parseDouble(latText)),
                    landPlot.getId()
            );
            checkPathService.initSingleLandPlot(landPlot.getId());
            return params;
        } catch (SQLException | IOException e) {
            throw new LandPlotException(LandPlotConstants.LAND_PLOT_ADD_EXCEPTION, e);
        }
    }

    @Override
    public void restoreLandPlot(Long id) {
        LandPlot one = getOne(new LambdaQueryWrapper<LandPlot>()
                .eq(LandPlot::getId, id)
                .eq(LandPlot::getIsDeleted, Constants.DELETED));
        if(ObjectUtil.isNull(one)){
            throw new LandPlotException(LandPlotConstants.LAND_PLOT_NOT_EXIST_EXCEPTION);
        }
        if (landPlotSplitMapper.hasSplitTable() && landPlotSplitMapper.isSplitParent(id)) {
            throw new LandPlotException("该地块已经拆分，请使用拆分后的子地块");
        }
        if (landPlotMergeMapper.hasTable() && landPlotMergeMapper.isMergedSource(id)) {
            throw new LandPlotException("该地块已经合并，请使用合并后的地块");
        }
        one.setIsDeleted(Constants.NOT_DELETED);
        updateById(one);
    }

    @Override
    public List<LandPlot> getHistoryLandPlots(Page<LandPlot> page,Long userId,String username) {
        return list(page,
                new LambdaQueryWrapper<LandPlot>()
                        .eq(LandPlot::getIsDeleted, Constants.DELETED)
                        .and(q->q
                                .eq(LandPlot::getCreateBy,String.valueOf(userId))
                                .or()
                                .eq(LandPlot::getOwnerPhone,username)
                        )
                        .orderByDesc(LandPlot::getUpdateTime)
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByUsername(String username) {
        LambdaUpdateWrapper<LandPlot> wrapper = new LambdaUpdateWrapper<>();
        //设置删除状态
        wrapper.set(LandPlot::getIsDeleted, Constants.DELETED);
        //根据创建人条件
        wrapper.eq(LandPlot::getCreateBy, username);
        landPlotMapper.update(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteById(String id) {
        if (StringUtils.isBlank(id)) {
            throw new LandPlotException("ID不能为空或无效");
        }

        try {
            Long longId = Long.parseLong(id);

            // 先查询地块信息
            LandPlot plot = lambdaQuery()
                    .eq(LandPlot::getId, longId)
                    // 确保未删除
                    .eq(LandPlot::getIsDeleted, Constants.NOT_DELETED)
                    .one();

            if (ObjectUtil.isNull(plot)) {
                throw new LandPlotException(LandPlotConstants.LAND_PLOT_NOT_EXIST_EXCEPTION);
            }

            // 更新删除状态
            LambdaUpdateWrapper<LandPlot> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(LandPlot::getId, longId)
                    .set(LandPlot::getIsDeleted, Constants.DELETED);

            if (!update(updateWrapper)) {
                throw new LandPlotException(LandPlotConstants.LAND_PLOT_DELETE_EXCEPTION);
            }

            // 如果是插花地则删除无用区域
            if (LandPlotConstants.LAND_FOR_ARRANGING_FLOWERS.equals(plot.getLandType())) {
                landPlotExcludeService.deleteLandPlotExclude(longId);
            }

            // 删除该地块边界(逻辑删除)
            checkPathService.deleteBoundary(longId);

            //原始轨迹删除

            //有效轨迹删除
            //删除缓存
            redisCache.deleteCacheGeoValue(Constants.LAND_PLOT_GEO_KEY, longId);

        } catch (NumberFormatException e) {
            throw new LandPlotException("无效的ID格式", e);
        } catch (LandPlotException e) {
            throw e;
        } catch (Exception e) {
            throw new LandPlotException("删除地块失败：" + e.getMessage(), e);
        }
    }

    /**
     * 处理重复
     *
     * @author mfr
     * @since 2024/10/25
     */
    private void handleRepeat(LandPlot landPlot) {
        if (StringUtils.isNotBlank(landPlot.getLandName()) && StringUtils.isNotBlank(landPlot.getAddress())) {
            LambdaQueryWrapper<LandPlot> landPlotQueryWrapper = new LambdaQueryWrapper<>();
            landPlotQueryWrapper.eq(LandPlot::getLandName, landPlot.getLandName());
            landPlotQueryWrapper.eq(LandPlot::getIsDeleted, Constants.NOT_DELETED);
            landPlotQueryWrapper.eq(LandPlot::getAddress, landPlot.getAddress());
            if (count(landPlotQueryWrapper) > 0) {
                throw new LandPlotException(LandPlotConstants.LAND_PLOT_DUPLICATE_EXCEPTION);
            }
        }
    }

    @Override
    public List<LandPlot> checkByCoordinate(Double longitude, Double latitude, Double distance) {
        //通过Redis查询附近地块的ID
        List<Integer> cacheGeoValue = redisCache.
                getCacheGeoValue(Constants.LAND_PLOT_GEO_KEY, longitude, latitude, distance);
        //通过Id查询地块详情
        return cacheGeoValue.isEmpty() ?
                List.of() : list(new LambdaQueryWrapper<LandPlot>().in(LandPlot::getId, cacheGeoValue).eq(LandPlot::getIsDeleted, Constants.NOT_DELETED));
    }

    @Override
    public AjaxResult queryByConditions(LandPlotQueryDTO landPlotQueryDTO) {
        LambdaQueryWrapper<LandPlot> plotQueryWrapper = new LambdaQueryWrapper<>();
        // 有效地块
        plotQueryWrapper.eq(LandPlot::getIsDeleted, landPlotQueryDTO.getIsDeleted());
        plotQueryWrapper.like(StringUtils.isNotBlank(landPlotQueryDTO.getLandType()), LandPlot::getLandType, landPlotQueryDTO.getLandType());
        plotQueryWrapper.like(StringUtils.isNotBlank(landPlotQueryDTO.getLandName()), LandPlot::getLandName, landPlotQueryDTO.getLandName());
        plotQueryWrapper.like(StringUtils.isNotBlank(landPlotQueryDTO.getAddress()), LandPlot::getAddress, landPlotQueryDTO.getAddress());
        plotQueryWrapper.like(StringUtils.isNotBlank(landPlotQueryDTO.getMeasurementMethod()), LandPlot::getMeasurementMethod, landPlotQueryDTO.getMeasurementMethod());
        com.agri.cms.system.service.grouping.PlotGroupFilter.apply(plotQueryWrapper,landPlotQueryDTO);

        // 时间比较逻辑,分开分别判断
        // 开始时间判断
        if (StringUtils.isNotBlank(landPlotQueryDTO.getStartTime())) {
            plotQueryWrapper.apply("create_time >= TO_TIMESTAMP({0}, 'YYYY-MM-DD HH24:MI:SS')",
                    landPlotQueryDTO.getStartTime());
        }
        // 结束时间判断
        if (StringUtils.isNotBlank(landPlotQueryDTO.getEndTime())) {
            plotQueryWrapper.apply("create_time <= TO_TIMESTAMP({0}, 'YYYY-MM-DD HH24:MI:SS')",
                    landPlotQueryDTO.getEndTime());
        }

        // 面积比较逻辑，使用 CAST 将字符串转换为 numeric 类型
        // 最小面积判断
        if (StringUtils.isNotBlank(landPlotQueryDTO.getBeginArea())) {
            plotQueryWrapper.apply("land_area >= CAST({0} AS NUMERIC)",
                    landPlotQueryDTO.getBeginArea());
        }

        // 最大面积判断
        if (StringUtils.isNotBlank(landPlotQueryDTO.getEndArea())) {
            plotQueryWrapper.apply("land_area <= CAST({0} AS NUMERIC)",
                    landPlotQueryDTO.getEndArea());
        }

        // 获取当前登录用户ID，只有明确传入isCurrent=false时才查询所有,否则就根据创建人或者拥有者查询
        plotQueryWrapper.eq(landPlotQueryDTO.isCurrent() || landPlotQueryDTO.getGroupType()!=null,
                LandPlot::getCreateBy, SecurityUtils.getUserId().toString());
        // 降序
        plotQueryWrapper.orderByDesc(LandPlot::getCreateTime);

        try {
            IPage<LandPlot> page = page(new Page<>(landPlotQueryDTO.getCurrent(), landPlotQueryDTO.getSize()), plotQueryWrapper);
            // 处理记录，将createBy和updateBy转换为用户名，抽象方法
            List<LandPlot> records = handleRecords(page.getRecords());
            long total = page.getTotal();

            AjaxResult ajax = AjaxResult.success();
            ajax.put("data", records);
            ajax.put("total", total);

            return ajax;
        } catch (Exception e) {
            throw new LandPlotException("查询地块失败：" + e.getMessage(), e);
        }
    }

    @DS("master")
    public List<LandPlot> handleRecords(List<LandPlot> records) {
        records.forEach(landPlot -> {
            // 获取创建人
            String createBy = sysUserService.selectUserById(Long.parseLong(landPlot.getCreateBy())).getUserName();
            if (StringUtils.isNotEmpty(createBy)){
                landPlot.setCreateBy(createBy);
            }
            // 获取更新人
            String updateBy = sysUserService.selectUserById(Long.parseLong(landPlot.getUpdateBy())).getUserName();
            if (StringUtils.isNotEmpty(landPlot.getUpdateBy())){
                landPlot.setUpdateBy(updateBy);
            }

        });
        return records;
    }


    @Override
    public List<HeatmapDataVO> getHeatmapData() {
        // 基于真实作业 GPS 点（effective_point_buffer）渲染作业热力图，
        // 每个点权重为 1，热力图按半径内点的叠加密度自动呈现作业覆盖热度。
        List<EffectivePointBuffer> points = effectivePointBufferMapper.selectList(null);
        return points.stream().map(p -> {
            HeatmapDataVO vo = new HeatmapDataVO();
            vo.setId(p.getId());
            vo.setLongitude(p.getLongitude());
            vo.setLatitude(p.getLatitude());
            vo.setWeight(1.0);
            return vo;
        }).collect(Collectors.toList());
    }

    /**
     * 获取指定行政区划级别下的地块面积统计
     *
     * @param addressCode 行政区划代码
     * @param level       行政区划级别(省/市/区/乡/村)
     * @return 返回地址-面积映射的统计结果
     */
    @Override
    @Transactional
    public AjaxResult getArea(Long addressCode, int level) {
        try {
            if (!isValidLevel(level)) {
                throw new LandPlotException(LandPlotConstants.LAND_PLOT_AREA_ERROR_EXCEPTION + "无效的行政区划级别" + level);
            }

            List<LandAddress> addressList = getAddressList(addressCode, level);
            Map<String, AddressAreaDTO> areaStatistics = calculateAreaStatistics(addressList);

            return AjaxResult.success(areaStatistics);
        } catch (Exception e) {
            throw new LandPlotException(LandPlotConstants.LAND_PLOT_AREA_ERROR_EXCEPTION, e);
        }
    }

    @Override
    public double getAreaByAddress(String address) {
        return list(new LambdaQueryWrapper<LandPlot>()
                .like(LandPlot::getAddress, address).eq(LandPlot::getIsDeleted, Constants.NOT_DELETED))
                .stream()
                .mapToDouble(LandPlot::getLandArea)
                .sum();
    }

    /**
     * 校验行政区划级别是否有效
     */
    private boolean isValidLevel(int level) {
        return level == Constants.PROVINCE
                || level == Constants.CITY
                || level == Constants.DISTRICT
                || level == Constants.VILLAGE
                || level == Constants.HAMLET;
    }

    /**
     * 根据行政区划代码和级别获取地址列表
     *
     * @param addressCode 行政区划代码
     * @param level       行政区划级别
     * @return 地址列表
     */
    private List<LandAddress> getAddressList(Long addressCode, int level) {
        QueryWrapper<LandAddress> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq(Constants.AREA_LEVEL, level);

        // 如果是查询全国省份数据,不需要上级编码条件
        if (!(addressCode == 0 && level == Constants.PROVINCE)) {
            queryWrapper.eq(Constants.SENIOR_CODE, addressCode);
        }

        return landAddressService.list(queryWrapper);
    }

    /**
     * 计算地址列表中每个地址的地块面积总和
     *
     * @param addressList 地址列表
     * @return 地址-面积映射
     */
    private Map<String, AddressAreaDTO> calculateAreaStatistics(List<LandAddress> addressList) {
        return addressList.stream()
                .collect(Collectors.toMap(
                        LandAddress::getName,
                        address -> {
                            double area = calculateAddressArea(address);
                            return new AddressAreaDTO(address.getCode(), address.getName(), address.getLevel(), address.getPcode(), address.getCategory(), area);
                        }
                ));
    }

    /**
     * 计算单个地址下的地块面积总和
     *
     * @param address 地址对象
     * @return 面积总和
     */
    private double calculateAddressArea(LandAddress address) {
        try {
            List<LandPlot> landPlots = query()
                    .like("address", address.getName())
                    .eq("is_deleted", Constants.NOT_DELETED)
                    .list();

            return landPlots.stream()
                    .map(LandPlot::getLandArea)
                    .map(Object::toString)
                    .mapToDouble(Double::parseDouble)
                    .sum();
        } catch (Exception e) {
            throw new LandPlotException("计算地址面积失败：" + e.getMessage(), e);
        }
    }

}
