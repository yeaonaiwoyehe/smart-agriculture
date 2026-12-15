package com.agri.cms.system.service.impl;

import cn.hutool.core.util.ObjectUtil;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.bean.BeanUtils;
import com.agri.cms.system.domain.*;
import com.agri.cms.system.domain.dto.FarmWorkDTO;
import com.agri.cms.system.domain.vo.FarmWorkVO;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.agri.cms.system.service.*;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.dynamic.datasource.annotation.DSTransactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.beans.factory.annotation.Autowired;
import com.agri.cms.common.utils.uuid.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * @author 姚锦伦
 */
@Service
public class FarmWorkServiceImpl implements FarmWorkService {
    @Autowired
    private FarmWorkCropService farmWorkCropService;
    @Autowired
    private FarmWorkInfoService farmWorkInfoService;
    @Autowired
    private FarmWorkLandPlotService farmWorkLandPlotService;
    @Autowired
    private ICropService cropService;
    @Autowired
    private LandPlotService landPlotService;
    @Autowired
    private IFieldWorkService workTypeService;
    @Autowired
    private FarmWorkTypeService farmWorkTypeService;
    @Autowired
    private WorkTypeService uniqueWorkTypeService;
    @Autowired
    private SysUserServiceImpl userService;
    @Autowired
    private DataScopeService dataScopeService;
    @Autowired
    private WorkDispatchMapper workDispatchMapper;
    private static final int DELETE = 2;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void insert(FarmWorkDTO farmWorkDTO, String userId) {
        UUID uuid = UUID.fastUUID();
        // 同一地块同一时间只允许一个未结束任务（防重复派活、重复核算、重复结算）
        assertPlotsAvailable(farmWorkDTO.getLandPlotId(), null);
        //获取FarmWork对象
        FarmWork farmWork = farmWorkDTO.toFarmWork(uuid);
        //设置状态
        farmWork.setStatus(Constants.AVAILABLE);
        //设置创建人
        farmWork.setCreateBy(userId);
        //设置创建时间
        farmWork.setCreateTime(LocalDateTime.now());
        //获取FarmWorkCrop集合
        List<FarmWorkCrop> farmWorkCrop = farmWorkDTO.toFarmWorkCrop(uuid);
        //获取FarmWorkLandPlot集合
        List<FarmWorkLandPlot> farmWorkLandPlot = farmWorkDTO.toFarmWorkLandPlot(uuid);
        //获取FarmWorkType集合
        List<FarmWorkType> farmWorkType = farmWorkDTO.toFarmWorkType(uuid);
        farmWorkInfoService.save(farmWork);
        farmWorkCropService.saveBatch(farmWorkCrop);
        farmWorkLandPlotService.saveBatch(farmWorkLandPlot);
        farmWorkTypeService.saveBatch(farmWorkType);
    }

    /**
     * 地块占用校验：同一地块同一时间只允许存在一个未结束的任务，
     * 避免同一块地被重复派活，进而重复作业、重复核算面积、重复结算。
     *
     * 判定口径与地块边界编辑使用的 hasOpenWork 保持一致：
     * 该地块关联的任务中，存在 status=0（可认领）且未过期（end_time 为空或晚于当前时间）的记录即视为占用。
     *
     * @param landPlotIds        本次任务关联的地块，可为空
     * @param excludeFarmWorkId  编辑场景传入自身 ID，避免把自己算成占用
     */
    private void assertPlotsAvailable(List<String> landPlotIds, String excludeFarmWorkId) {
        if (landPlotIds == null || landPlotIds.isEmpty()) {
            return;
        }
        for (String raw : landPlotIds) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Long plotId;
            try {
                plotId = Long.parseLong(raw.trim());
            } catch (NumberFormatException ignore) {
                continue;
            }
            List<String> workIds = farmWorkLandPlotService.list(
                            new LambdaQueryWrapper<FarmWorkLandPlot>()
                                    .eq(FarmWorkLandPlot::getLandPlotId, plotId))
                    .stream()
                    .map(FarmWorkLandPlot::getFarmWorkId)
                    .filter(Objects::nonNull)
                    .toList();
            if (workIds.isEmpty()) {
                continue;
            }
            List<FarmWork> active = farmWorkInfoService.list(new LambdaQueryWrapper<FarmWork>()
                    .in(FarmWork::getId, workIds)
                    .eq(FarmWork::getStatus, Constants.AVAILABLE)
                    .and(w -> w.isNull(FarmWork::getEndTime).or().gt(FarmWork::getEndTime, LocalDateTime.now())));
            FarmWork conflict = active.stream()
                    .filter(w -> excludeFarmWorkId == null || !excludeFarmWorkId.equals(w.getId()))
                    .findFirst()
                    .orElse(null);
            if (conflict != null) {
                LandPlot plot = landPlotService.getById(plotId);
                String plotName = plot == null || plot.getLandName() == null ? String.valueOf(plotId) : plot.getLandName();
                throw new ServiceException("地块「" + plotName + "」已有未结束的任务「" + conflict.getName()
                        + "」，请先完成并下架后再发布新任务");
            }
        }
    }

    @Override
    public void deleteById(String id) {
        // 写操作所有权校验，防止越权下架他人农活
        assertCanManage(id);
        LambdaUpdateWrapper<FarmWork> wrapper = new LambdaUpdateWrapper<>();
        //设置下架状态
        wrapper.set(FarmWork::getStatus, Constants.NO_LONGER_AVAILABLE);
        //根据id条件
        wrapper.eq(FarmWork::getId, id);
        farmWorkInfoService.update(wrapper);
    }

    @Override
    public void update(FarmWorkDTO farmWorkDTO, String userId) {
        // 写操作所有权校验，防止越权修改他人农活
        assertCanManage(farmWorkDTO.getId());
        // 编辑同样校验地块占用，排除自身这条任务
        assertPlotsAvailable(farmWorkDTO.getLandPlotId(), farmWorkDTO.getId());
        //将FarmWorkDTO转换为FarmWork对象
        FarmWork farmWork = farmWorkDTO.toFarmWork();
        //将FarmWorkDTO转为FarmWorkCrop集合
        List<FarmWorkCrop> farmWorkCrop = farmWorkDTO.toFarmWorkCrop();
        //将FarmWorkDTO转为FarmWorkLandPlot集合
        List<FarmWorkLandPlot> farmWorkLandPlot = farmWorkDTO.toFarmWorkLandPlot();
        //将FarmWorkDTO转为FarmWorkType集合
        List<FarmWorkType> farmWorkType = farmWorkDTO.toFarmWorkType();
        String id = farmWork.getId();
        // 终态任务不允许再编辑：已下架(1)、已完成(3)、已截止(4)。
        // 「已截止」不是可恢复状态，需要继续作业请重新发布任务（与前端按钮显隐保持一致）。
        FarmWork existing = farmWorkInfoService.getById(id);
        if (existing != null && existing.getStatus() != null) {
            int current = existing.getStatus();
            if (current == Constants.EXPIRED) {
                throw new ServiceException("该任务已截止，不能编辑；如需继续作业请重新发布任务");
            }
            if (current == Constants.COMPLETED) {
                throw new ServiceException("该任务已完成，不能编辑");
            }
            if (current == Constants.NO_LONGER_AVAILABLE) {
                throw new ServiceException("该任务已下架，不能编辑");
            }
        }
        //更新农活信息
        farmWork.setUpdateBy(userId);
        farmWork.setUpdateTime(LocalDateTime.now());
        //更新农活作物信息
        updateFarmWorkCrop(id, farmWorkCrop);
        //更新农活地块信息
        updateFarmWorkLandPlot(id, farmWorkLandPlot);
        //更新农活作业类型信息
        updateFarmWorkType(id, farmWorkType);
        farmWorkInfoService.updateById(farmWork);
    }

    private void updateFarmWorkType(String id, List<FarmWorkType> farmWorkType) {
        LambdaQueryWrapper<FarmWorkType> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FarmWorkType::getFarmWorkId, id);
        farmWorkTypeService.remove(wrapper);
        farmWorkTypeService.saveBatch(farmWorkType);
    }

    @Override
    public AjaxResult list(FarmWorkDTO farmWorkDTO, String userId, int pageNum, int pageSize) {
        // 1. 构建基础查询条件
        var queryWrapper = new LambdaQueryWrapper<FarmWork>();
        queryWrapper
                .ne(FarmWork::getStatus, DELETE)
                .like(farmWorkDTO.getName() != null, FarmWork::getName, farmWorkDTO.getName())
                .le(farmWorkDTO.getMaxArea() != null, FarmWork::getArea, farmWorkDTO.getMaxArea())
                .ge(farmWorkDTO.getMinArea() != null, FarmWork::getArea, farmWorkDTO.getMinArea())
                .le(farmWorkDTO.getEndTime() != null, FarmWork::getEndTime, farmWorkDTO.getEndTime())
                .eq(farmWorkDTO.getStatus() != null, FarmWork::getStatus, farmWorkDTO.getStatus())
                .eq(farmWorkDTO.getMyFarmWork() != null && farmWorkDTO.getMyFarmWork(), FarmWork::getCreateBy, userId)
                .orderByDesc(farmWorkDTO.getOrderByCreateTimeDesc() != null && farmWorkDTO.getOrderByCreateTimeDesc(),
                        FarmWork::getCreateTime)
                .orderByAsc(farmWorkDTO.getOrderByCreateTimeDesc() != null && !farmWorkDTO.getOrderByCreateTimeDesc(), FarmWork::getCreateTime);
        // 2. 处理关联条件
        handleRelatedConditions(queryWrapper, farmWorkDTO);

        // 3. 叠加角色数据范围（全量/队长片区/本人）
        applyDataScope(queryWrapper, userId);

        // 4. 执行分页查询获取基础数据
        Page<FarmWork> page = farmWorkInfoService.page(Page.of(pageNum, pageSize), queryWrapper);
        if (page.getRecords().isEmpty()) {
            return AjaxResult.success()
                    .put("data", Collections.emptyList())
                    .put("total", 0);
        }

        // 5. 批量查询关联数据
        List<FarmWorkVO> voList = batchQueryAndBuildVOs(page.getRecords());

        return AjaxResult.success()
                .put("data", voList)
                .put("total", page.getTotal());
    }

    @Override
    // 原来只在每天 23:59 跑一次：当天 00:00 过期的任务要挂到深夜才变「已下架」，
    // 一整天都能继续派单。改为每 5 分钟扫一次，过期即时下架。
    @Scheduled(cron = "0 */5 * * * ?")
    public void checkEffect() {
        //查询所有截止时间小于当前时间的农活（只处理仍在架上的，避免反复写已下架数据）
        var queryWrapper = new LambdaQueryWrapper<FarmWork>();
        queryWrapper.le(FarmWork::getEndTime, LocalDateTime.now())
                .eq(FarmWork::getStatus, Constants.AVAILABLE);
        List<FarmWork> expiredList = farmWorkInfoService.list(queryWrapper);
        if (expiredList.isEmpty()) {
            return;
        }
        //将这些数据状态设置为「已截止」（与人工下架的「已下架」区分开）
        expiredList.forEach(item -> {
            item.setStatus(Constants.EXPIRED);
        });
        farmWorkInfoService.updateBatchById(expiredList);
    }

    @Override
    @DSTransactional(rollbackFor = Exception.class)
    public void deleteByUsername(String username) {
        //通过username查找userid
        String userId = userService.selectUserByUserName(username).getUserId().toString();
        var wrapper = new LambdaUpdateWrapper<FarmWork>();
        wrapper.eq(FarmWork::getCreateBy, userId);
        wrapper.set(FarmWork::getStatus, DELETE);
        farmWorkInfoService.update(wrapper);

    }

    /**
     * 数据范围：全量角色（admin/company_admin/finance）不加条件；队长限本片区发布的数据；
     * 其余角色（operator）可见"平台可认领任务 + 自己发布的任务"。
     * 归属字段 createBy 存 user_id。
     *
     * 注意：farm_work 是"任务"而不是"个人资产"。机手本职是接单、没有发单权限
     * （Controller 的 hasPermi('home:farmWork:add') 只对管理员放行，sys_menu 也没有该按钮），
     * 若仍按 create_by = 本人 过滤，机手将永远看到空列表——这是 2026-12-09 修正的缺陷。
     */
    private void applyDataScope(LambdaQueryWrapper<FarmWork> wrapper, String userId) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> userIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            if (userIds.isEmpty()) {
                wrapper.eq(FarmWork::getCreateBy, "-1");
            } else {
                wrapper.in(FarmWork::getCreateBy, userIds);
            }
            return;
        }
        // 机手：平台发布的可认领任务（status=0）+ 自己发布的 + 已派给我的农活（含已接收/作业中/已完成/已超时）
        // 若不包含已派单农活，App 端派单任务会查不到农活，导致作业类型、面积、单价全部丢失
        // （历史只含 DISPATCHED/ACCEPTED 时，已完成的派单看不到农活，任务卡片显示「4005 / 0.00 亩」）
        List<String> dispatchedWorkIds = workDispatchMapper.selectList(
                        new LambdaQueryWrapper<WorkDispatch>()
                                .eq(WorkDispatch::getAssigneeId, userId)
                                .in(WorkDispatch::getStatus, "DISPATCHED", "ACCEPTED", "COMPLETED", "TIMEOUT"))
                .stream()
                .map(WorkDispatch::getFarmWorkId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        wrapper.and(w -> {
            w.eq(FarmWork::getStatus, Constants.AVAILABLE)
                    .or()
                    .eq(FarmWork::getCreateBy, userId);
            if (!dispatchedWorkIds.isEmpty()) {
                w.or().in(FarmWork::getId, dispatchedWorkIds);
            }
        });
    }

    /**
     * 写操作所有权：全量角色可操作任意；队长限本片区成员创建的数据；其余角色仅本人创建的数据。
     */
    private void assertCanManage(String id) {
        FarmWork target = farmWorkInfoService.getById(id);
        if (target == null) {
            throw new ServiceException("农活不存在", 404);
        }
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> userIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            if (userIds.contains(target.getCreateBy())) {
                return;
            }
            throw new ServiceException("无权操作其他片区的农活", 403);
        }
        if (!scope.getUserId().toString().equals(target.getCreateBy())) {
            throw new ServiceException("无权操作他人发布的农活", 403);
        }
    }

    /**
     * 关联条件筛选（参数化，禁止字符串拼接 SQL）：
     * 用安全 Wrapper 分别查关联表得到农活 ID 集合，多个条件在内存做交集，
     * 最后以 in 条件安全传入主查询，杜绝 SQL 注入。
     */
    private void handleRelatedConditions(LambdaQueryWrapper<FarmWork> queryWrapper, FarmWorkDTO farmWorkDTO) {
        Set<String> matched = null;

        // 作物：多个作物必须同时命中，eq 自动参数化
        if (farmWorkDTO.getCropId() != null && !farmWorkDTO.getCropId().isEmpty()) {
            Set<String> ids = null;
            for (Long cropId : farmWorkDTO.getCropId()) {
                Set<String> one = farmWorkCropService.list(
                                new LambdaQueryWrapper<FarmWorkCrop>()
                                        .eq(FarmWorkCrop::getCropId, cropId))
                        .stream()
                        .map(FarmWorkCrop::getFarmWorkId)
                        .collect(Collectors.toSet());
                ids = intersect(ids, one);
            }
            matched = intersect(matched, ids);
        }

        // 作业类型：多个类型必须同时命中
        if (farmWorkDTO.getWorkTypeId() != null && !farmWorkDTO.getWorkTypeId().isEmpty()) {
            Set<String> ids = null;
            for (Long workTypeId : farmWorkDTO.getWorkTypeId()) {
                Set<String> one = farmWorkTypeService.list(
                                new LambdaQueryWrapper<FarmWorkType>()
                                        .eq(FarmWorkType::getWorkTypeId, workTypeId))
                        .stream()
                        .map(FarmWorkType::getFarmWorkId)
                        .collect(Collectors.toSet());
                ids = intersect(ids, one);
            }
            matched = intersect(matched, ids);
        }

        // 地址：先按地址 like 查地块，再反查关联表得农活 ID
        if (farmWorkDTO.getLocation() != null && !farmWorkDTO.getLocation().isEmpty()) {
            Set<Long> plotIds = null;
            for (String location : farmWorkDTO.getLocation()) {
                Set<Long> one = landPlotService.list(
                                new LambdaQueryWrapper<LandPlot>()
                                        .like(LandPlot::getAddress, location))
                        .stream()
                        .map(LandPlot::getId)
                        .collect(Collectors.toSet());
                plotIds = intersectLong(plotIds, one);
            }
            matched = intersect(matched, farmWorkIdsByPlotIds(plotIds));
        }

        // 地块 ID：字符串转 Long 后反查关联表，非法 ID 直接判无匹配
        if (farmWorkDTO.getLandPlotId() != null && !farmWorkDTO.getLandPlotId().isEmpty()) {
            Set<Long> plotIds = new HashSet<>();
            boolean valid = true;
            for (String landPlotId : farmWorkDTO.getLandPlotId()) {
                try {
                    plotIds.add(Long.parseLong(landPlotId));
                } catch (NumberFormatException e) {
                    valid = false;
                    break;
                }
            }
            if (valid) {
                matched = intersect(matched, farmWorkIdsByPlotIds(plotIds));
            } else {
                matched = new HashSet<>();
            }
        }

        if (matched != null) {
            if (matched.isEmpty()) {
                queryWrapper.in(FarmWork::getId, List.of("-1"));
            } else {
                queryWrapper.in(FarmWork::getId, matched);
            }
        }
    }

    /**
     * 按地块 ID 集合反查关联表，得到农活 ID 集合。
     */
    private Set<String> farmWorkIdsByPlotIds(Set<Long> plotIds) {
        if (plotIds == null || plotIds.isEmpty()) {
            return new HashSet<>();
        }
        return farmWorkLandPlotService.list(
                        new LambdaQueryWrapper<FarmWorkLandPlot>()
                                .in(FarmWorkLandPlot::getLandPlotId, plotIds))
                .stream()
                .map(FarmWorkLandPlot::getFarmWorkId)
                .collect(Collectors.toSet());
    }

    /**
     * 字符串集合交集：首次直接复制，后续保留共同元素。
     */
    private Set<String> intersect(Set<String> acc, Set<String> one) {
        if (one == null) {
            return acc;
        }
        if (acc == null) {
            return new HashSet<>(one);
        }
        acc.retainAll(one);
        return acc;
    }

    /**
     * Long 集合交集。
     */
    private Set<Long> intersectLong(Set<Long> acc, Set<Long> one) {
        if (one == null) {
            return acc;
        }
        if (acc == null) {
            return new HashSet<>(one);
        }
        acc.retainAll(one);
        return acc;
    }

    private List<FarmWorkVO> batchQueryAndBuildVOs(List<FarmWork> farmWorks) {
        // 1. 收集所有ID
        final Set<String> farmWorkIds = farmWorks.stream()
                .map(FarmWork::getId)
                .collect(Collectors.toSet());

        // 2. 批量查询关联数据
        final Map<String, List<FarmWorkCrop>> cropMap = batchQueryCrops(farmWorkIds);
        final Map<String, List<FarmWorkType>> workTypeMap = batchQueryWorkTypes(farmWorkIds);
        final Map<String, List<FarmWorkLandPlot>> landPlotMap = batchQueryLandPlots(farmWorkIds);

        // 2.5 批量查询进行中的派单（待接单/已接单）：列表需要据此显示真实状态并隐藏派单入口。
        // 农活 status 只在完工后变 3，已派单/已接单期间仍是 0（可接单），光看 status 会误导。
        final Map<String, WorkDispatch> openDispatchMap = farmWorkIds.isEmpty()
                ? Collections.emptyMap()
                : workDispatchMapper.selectList(new LambdaQueryWrapper<WorkDispatch>()
                                .in(WorkDispatch::getFarmWorkId, farmWorkIds)
                                .in(WorkDispatch::getStatus, "DISPATCHED", "ACCEPTED"))
                        .stream()
                        .collect(Collectors.toMap(WorkDispatch::getFarmWorkId,
                                dispatch -> dispatch, (a, b) -> a));

        // 3. 批量查询详情数据
        Set<Long> cropIds = cropMap.values().stream()
                .flatMap(List::stream)
                .map(FarmWorkCrop::getCropId)
                .collect(Collectors.toSet());

        final Map<Long, Crop> cropDetailsMap;
        if (!cropIds.isEmpty()) {
            cropDetailsMap = cropService.listByIds(cropIds)
                    .stream()
                    .collect(Collectors.toMap(Crop::getId, crop -> crop));
        } else {
            cropDetailsMap = Collections.emptyMap();
        }

        Set<Long> landPlotIds = landPlotMap.values().stream()
                .flatMap(List::stream)
                .map(FarmWorkLandPlot::getLandPlotId)
                .collect(Collectors.toSet());

        final Map<Long, LandPlot> landPlotDetailsMap;
        if (!landPlotIds.isEmpty()) {
            landPlotDetailsMap = landPlotService.listByIds(landPlotIds)
                    .stream()
                    .collect(Collectors.toMap(
                            LandPlot::getId,
                            plot -> plot,
                            (existing, replacement) -> existing,
                            HashMap::new
                    ));
        } else {
            landPlotDetailsMap = Collections.emptyMap();
        }

        // 4. 构建VO对象
        return farmWorks.stream()
                .map(farmWork -> buildFarmWorkVO(farmWork, cropMap, workTypeMap, landPlotMap,
                        cropDetailsMap, landPlotDetailsMap, openDispatchMap))
                .collect(Collectors.toList());
    }

    private Map<String, List<FarmWorkType>> batchQueryWorkTypes(Set<String> farmWorkIds) {
        return farmWorkTypeService.list(new LambdaQueryWrapper<FarmWorkType>()
                        .in(FarmWorkType::getFarmWorkId, farmWorkIds))
                .stream()
                .collect(Collectors.groupingBy(FarmWorkType::getFarmWorkId));
    }

    private Map<String, List<FarmWorkLandPlot>> batchQueryLandPlots(Set<String> farmWorkIds) {
        return farmWorkLandPlotService.list(new LambdaQueryWrapper<FarmWorkLandPlot>()
                        .in(FarmWorkLandPlot::getFarmWorkId, farmWorkIds))
                .stream()
                .collect(Collectors.groupingBy(FarmWorkLandPlot::getFarmWorkId));
    }

    private Map<String, List<FarmWorkCrop>> batchQueryCrops(Set<String> farmWorkIds) {
        return farmWorkCropService.list(new LambdaQueryWrapper<FarmWorkCrop>()
                        .in(FarmWorkCrop::getFarmWorkId, farmWorkIds))
                .stream()
                .collect(Collectors.groupingBy(FarmWorkCrop::getFarmWorkId));
    }

    private FarmWorkVO buildFarmWorkVO(FarmWork farmWork,
                                       Map<String, List<FarmWorkCrop>> cropMap,
                                       Map<String, List<FarmWorkType>> workTypeMap,
                                       Map<String, List<FarmWorkLandPlot>> landPlotMap,
                                       Map<Long, Crop> cropDetailsMap,
                                       Map<Long, LandPlot> landPlotDetailsMap,
                                       Map<String, WorkDispatch> openDispatchMap) {
        FarmWorkVO vo = new FarmWorkVO();
        BeanUtils.copyProperties(farmWork, vo);
        // 进行中的派单：列表据此显示「待接单/进行中」并隐藏「派单」入口
        WorkDispatch openDispatch = openDispatchMap.get(farmWork.getId());
        if (openDispatch != null) {
            vo.setDispatchStatus(openDispatch.getStatus());
            vo.setDispatchId(openDispatch.getId());
            vo.setDispatchAssigneeNick(openDispatch.getAssigneeNick());
        }
        // 发布方：账号（手机号）兼容旧前端 + 昵称（App 展示「发布方」用，避免显示成接单人）
        com.agri.cms.common.core.domain.entity.SysUser creator =
                userService.selectUserById(Long.parseLong(farmWork.getCreateBy()));
        if (creator != null) {
            vo.setCreateBy(creator.getUserName());
            vo.setCreateByName(creator.getNickName());
        }
        if (ObjectUtil.isNotEmpty(farmWork.getUpdateBy())){
            String updateBy = userService.selectUserById(Long.parseLong(farmWork.getUpdateBy())).getUserName();
            vo.setUpdateBy(updateBy);
        }
        // 设置作物信息
        List<FarmWorkCrop> crops = cropMap.getOrDefault(vo.getId(), Collections.emptyList());
        vo.setCropId(crops.stream()
                .map(FarmWorkCrop::getCropId)
                .collect(Collectors.toList()));
        vo.setCropName(crops.stream()
                .map(crop -> cropDetailsMap.get(crop.getCropId()))
                .filter(Objects::nonNull)
                .map(Crop::getCropName)
                .collect(Collectors.toList()));

        // 设置作业类型信息
        List<FarmWorkType> workTypes = workTypeMap.getOrDefault(vo.getId(), Collections.emptyList());
        vo.setWorkTypeId(workTypes.stream()
                .map(FarmWorkType::getWorkTypeId)
                .collect(Collectors.toList()));
        vo.setWorkTypeName(workTypes.stream()
                .map(type -> uniqueWorkTypeService.getNameById(type.getWorkTypeId()))
                .collect(Collectors.toList()));

        // 设置地块信息
        List<FarmWorkLandPlot> landPlots = landPlotMap.getOrDefault(vo.getId(), Collections.emptyList());
        List<String> landPlotIds = landPlots.stream()
                .map(FarmWorkLandPlot::getLandPlotId)
                .map(String::valueOf)
                .toList();
        vo.setLandPlotId(landPlotIds);


        List<LandPlot> landPlotDetails = landPlots.stream()
                .map(plot -> landPlotDetailsMap.get(plot.getLandPlotId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        vo.setLandPlotName(landPlotDetails.stream()
                .map(LandPlot::getLandName)
                .collect(Collectors.toList()));
        vo.setLandPlotImage(landPlotDetails.stream()
                .map(LandPlot::getImage)
                .collect(Collectors.toList()));
        vo.setLandAddress(landPlotDetails.stream()
                .map(LandPlot::getAddress)
                .collect(Collectors.toList()));

        return vo;
    }

    private void updateFarmWorkLandPlot(String id, List<FarmWorkLandPlot> farmWorkLandPlot) {
        var queryWrapper = new LambdaQueryWrapper<FarmWorkLandPlot>();
        queryWrapper.eq(FarmWorkLandPlot::getFarmWorkId, id);
        farmWorkLandPlotService.remove(queryWrapper);
        farmWorkLandPlotService.saveBatch(farmWorkLandPlot);
    }

    private void updateFarmWorkCrop(String id, List<FarmWorkCrop> farmWorkCrop) {
        var queryWrapper = new LambdaQueryWrapper<FarmWorkCrop>();
        queryWrapper.eq(FarmWorkCrop::getFarmWorkId, id);
        farmWorkCropService.remove(queryWrapper);
        farmWorkCropService.saveBatch(farmWorkCrop);
    }
}
