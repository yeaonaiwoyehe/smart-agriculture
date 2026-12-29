package com.agri.cms.system.service.impl;

import cn.hutool.core.util.ObjectUtil;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.bean.BeanUtils;
import com.agri.cms.common.utils.uuid.UUID;
import com.agri.cms.system.domain.*;
import com.agri.cms.system.domain.dto.AgriculturalMachineryDTO;
import com.agri.cms.system.domain.vo.AgriculturalMachineryVO;
import com.agri.cms.system.mapper.AgriculturalMachineryInfoMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.agri.cms.system.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.dynamic.datasource.annotation.DSTransactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.validation.ConstraintViolation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.alibaba.fastjson2.JSON;
import com.agri.cms.common.utils.file.FileUploadUtils;
import jakarta.validation.Validator;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * @author 姚锦伦
 */
@Service
public class AgriculturalMachineryServiceImpl implements AgriculturalMachineryService {
    @Autowired
    private AgriculturalMachineryCropService agriculturalMachineryCropService;
    @Autowired
    private AgriculturalMachineryImageService agriculturalMachineryImageService;
    @Autowired
    private AgriculturalMachineryInfoService agriculturalMachineryInfoService;
    @Autowired
    private AgriculturalMachineryInfoMapper agriculturalMachineryInfoMapper;
    @Autowired
    private WorkDispatchMapper workDispatchMapper;
    @Autowired
    private AgriculturalMachineryLocationService agriculturalMachineryLocationService;
    @Autowired
    private AgriculturalMachineryTypeService agriculturalMachineryTypeService;
    @Autowired
    private ICropService cropService;
    @Autowired
    private Validator validator;
    @Autowired
    private SysUserServiceImpl userService;
    @Autowired
    private DataScopeService dataScopeService;
    @Autowired
    private TrajectoryInfoService trajectoryInfoService;
    @Autowired
    private IFieldWorkService fieldWorkService;
    @Autowired
    private com.agri.cms.system.mapper.SysDeptMapper sysDeptMapper;
    @Autowired
    private com.agri.cms.system.mapper.SysUserMapper sysUserMapper;
    private static final Logger log = LoggerFactory.getLogger(AgriculturalMachineryServiceImpl.class);
    private final int DELETE = 2;
    private static final String BUCKET_NAME = "agricultural-machinery";

    @Override
    public void insert(AgriculturalMachineryDTO agriculturalMachineryDTO, String userId) {
        //将DTO转换成实体类
        UUID uuid = UUID.fastUUID();
        List<AgriculturalMachineryCrop> agriculturalMachineryCrop = agriculturalMachineryDTO.toAgriculturalMachineryCrop(uuid);
        List<AgriculturalMachineryImage> agriculturalMachineryImage = agriculturalMachineryDTO.toAgriculturalMachineryImage(uuid);
        List<AgriculturalMachineryLocation> agriculturalMachineryLocation = agriculturalMachineryDTO.toAgriculturalMachineryLocation(uuid);
        AgriculturalMachinery agriculturalMachinery = agriculturalMachineryDTO.toAgriculturalMachinery(uuid);
        // 片区：未显式指定时默认归到当前账号所属片区（管理员可在表单选择）
        if (agriculturalMachinery.getDeptId() == null) {
            agriculturalMachinery.setDeptId(LoginScope.current().getDeptId());
        }
        //设置状态
        agriculturalMachinery.setStatus(Constants.AVAILABLE);
        //设置创建人
        agriculturalMachinery.setCreateBy(userId);
        //设置创建时间
        agriculturalMachinery.setCreateTime(LocalDateTime.now());
        agriculturalMachineryInfoService.save(agriculturalMachinery);
        agriculturalMachineryCropService.saveBatch(agriculturalMachineryCrop);
        agriculturalMachineryImageService.saveBatch(agriculturalMachineryImage);
        agriculturalMachineryLocationService.saveBatch(agriculturalMachineryLocation);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String id) {
        // 写操作所有权校验，防止越权下架他人农机
        assertCanManage(id);
        LambdaUpdateWrapper<AgriculturalMachinery> wrapper = new LambdaUpdateWrapper<>();
        //设置删除状态
        wrapper.set(AgriculturalMachinery::getStatus, Constants.NO_LONGER_AVAILABLE);
        //根据id条件
        wrapper.eq(AgriculturalMachinery::getId, id);
        agriculturalMachineryInfoService.update(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void relist(String id) {
        assertCanManage(id);
        AgriculturalMachinery target = agriculturalMachineryInfoService.getById(id);
        if (target == null) {
            throw new ServiceException("农机不存在", 404);
        }
        if (target.getStatus() != null && target.getStatus() == DELETE) {
            throw new ServiceException("该农机已注销，不能重新上架，请新增农机", 400);
        }
        if (target.getEndTime() != null && target.getEndTime().isBefore(LocalDateTime.now())) {
            throw new ServiceException("该农机有效期已过（" + target.getEndTime().toLocalDate()
                    + "），请先编辑有效期后再上架", 400);
        }
        if (target.getStatus() != null && target.getStatus() == Constants.AVAILABLE) {
            throw new ServiceException("该农机已经是上架状态", 400);
        }
        LambdaUpdateWrapper<AgriculturalMachinery> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(AgriculturalMachinery::getId, id)
                .set(AgriculturalMachinery::getStatus, Constants.AVAILABLE)
                .set(AgriculturalMachinery::getUpdateBy, LoginScope.current().getUserId().toString())
                .set(AgriculturalMachinery::getUpdateTime, LocalDateTime.now());
        agriculturalMachineryInfoService.update(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(String id) {
        assertCanManage(id);
        AgriculturalMachinery target = agriculturalMachineryInfoService.getById(id);
        if (target == null) {
            throw new ServiceException("农机不存在", 404);
        }
        long dispatchCount = agriculturalMachineryInfoMapper.countDispatchesByMachineId(id);
        if (dispatchCount > 0) {
            throw new ServiceException("该农机已有 " + dispatchCount + " 条派单记录，不能删除；请使用「下架」保留历史记录", 400);
        }
        // 仅删除无派单历史的档案及其图片/作物/作业区域子表
        agriculturalMachineryCropService.remove(new LambdaQueryWrapper<AgriculturalMachineryCrop>()
                .eq(AgriculturalMachineryCrop::getAgriculturalMachineryId, id));
        agriculturalMachineryImageService.remove(new LambdaQueryWrapper<AgriculturalMachineryImage>()
                .eq(AgriculturalMachineryImage::getAgriculturalMachineryId, id));
        agriculturalMachineryLocationService.remove(new LambdaQueryWrapper<AgriculturalMachineryLocation>()
                .eq(AgriculturalMachineryLocation::getAgriculturalMachineryId, id));
        agriculturalMachineryInfoService.removeById(id);
    }

    @Override
    public void update(AgriculturalMachineryDTO agriculturalMachineryDTO, String userId) {
        // 写操作所有权校验，防止越权修改他人农机
        assertCanManage(agriculturalMachineryDTO.getId());
        //将DTO转换成实体类
        List<AgriculturalMachineryCrop> agriculturalMachineryCrop = agriculturalMachineryDTO.toAgriculturalMachineryCrop();
        List<AgriculturalMachineryImage> agriculturalMachineryImage = agriculturalMachineryDTO.toAgriculturalMachineryImage();
        List<AgriculturalMachineryLocation> agriculturalMachineryLocation = agriculturalMachineryDTO.toAgriculturalMachineryLocation();
        AgriculturalMachinery agriculturalMachinery = agriculturalMachineryDTO.toAgriculturalMachinery();

        String id = agriculturalMachinery.getId();
        //更新农机作物信息
        updateAgriculturalMachineryCrop(id, agriculturalMachineryCrop);
        //更新农机图片信息
        updateAgriculturalMachineryImage(id, agriculturalMachineryImage);
        //更新农机位置信息
        updateAgriculturalMachineryLocation(id, agriculturalMachineryLocation);
        //更新农机信息
        agriculturalMachinery.setUpdateBy(userId);
        agriculturalMachinery.setUpdateTime(LocalDateTime.now());
        agriculturalMachineryInfoService.updateById(agriculturalMachinery);
    }

    @Override
    public AjaxResult list(AgriculturalMachineryDTO agriculturalMachineryDTO, String userId, int pageNum, int pageSize) {
        // 1. 构建基础查询条件
        var queryWrapper = buildBaseQueryWrapper(agriculturalMachineryDTO, userId);

        // 2. 处理位置和作物条件
        handleLocationAndCropConditions(queryWrapper, agriculturalMachineryDTO);

        // 3. 叠加角色数据范围（全量/队长片区/本人）
        applyDataScope(queryWrapper, userId);

        // 4. 执行分页查询
        Page<AgriculturalMachinery> page = agriculturalMachineryInfoService.page(Page.of(pageNum, pageSize), queryWrapper);
        if (page.getRecords().isEmpty()) {
            return AjaxResult.success()
                    .put("data", Collections.emptyList())
                    .put("total", 0);
        }

        // 5. 批量构建VO列表
        List<AgriculturalMachineryVO> voList = batchBuildVOs(page.getRecords());

        return AjaxResult.success()
                .put("data", voList)
                .put("total", page.getTotal());
    }

    @Override
    @Scheduled(cron = "0 59 23 * * ?")
    public void checkEffect() {
        LocalDateTime now = LocalDateTime.now();
        var queryWrapper = new LambdaQueryWrapper<AgriculturalMachinery>();
        //查询所有截止时间小于当前时间的数据
        queryWrapper.le(AgriculturalMachinery::getEndTime, now);
        List<AgriculturalMachinery> expiredList = agriculturalMachineryInfoService.list(queryWrapper);
        //将这些数据状态设置为已过期
        expiredList.forEach(item -> {
            item.setStatus(Constants.NO_LONGER_AVAILABLE);
        });
        agriculturalMachineryInfoService.updateBatchById(expiredList);
    }

    @Override
    public void deleteByUsername(String username) {
        //通过username查找userid
        SysUser sysUser = userService.selectUserByUserName(username);
        Long userId = userService.selectUserByUserName(username).getUserId();
        //删除该用户的农机信息
        deleteAgriculturalMachinery(userId.toString());
    }
    private void deleteAgriculturalMachinery(String userId) {
        LambdaUpdateWrapper<AgriculturalMachinery> wrapper = new LambdaUpdateWrapper<>();
        //设置删除状态
        wrapper.set(AgriculturalMachinery::getStatus, DELETE);
        //根据id条件
        wrapper.eq(AgriculturalMachinery::getCreateBy, userId);
        agriculturalMachineryInfoService.update(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult add(String agriculturalMachineryDTO, List<MultipartFile> image, String userId) {
        AgriculturalMachineryDTO switchAgriculturalMachineryDTO = JSON.parseObject(agriculturalMachineryDTO, AgriculturalMachineryDTO.class);
        // 手动验证 DTO 对象
        Set<ConstraintViolation<AgriculturalMachineryDTO>> violations = validator.validate(switchAgriculturalMachineryDTO);
        if (!violations.isEmpty()) {
            // 如果有验证错误，收集错误信息并返回
            List<String> errors = violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .collect(Collectors.toList());
            return AjaxResult.error("验证失败: " + String.join(", ", errors));
        }
        //判断截止时间是否大于当前时间
        if (switchAgriculturalMachineryDTO.getEndTime().isBefore(LocalDateTime.now())) {
            return AjaxResult.error("截止时间不得小于当前时间");
        }
        List<String> urls = new ArrayList<>();
        //获取每个图片上传成功后的url
        if (image != null) {
            image.forEach(item -> {
                try {
                    if (item.isEmpty()) {
                        return;
                    }
                    String url = FileUploadUtils.uploadMinio(item, BUCKET_NAME);
                    urls.add(url);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        if (urls.isEmpty()) {
            return AjaxResult.error("图片不得为空");
        }
        switchAgriculturalMachineryDTO.setImage(urls);
        insert(switchAgriculturalMachineryDTO, userId);
        return AjaxResult.success();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult updateAgriculturalMachinery(String agriculturalMachineryDTO, List<MultipartFile> image, String userId) {
        //将String转为对象
        AgriculturalMachineryDTO switchAgriculturalMachineryDTO = JSON.parseObject(agriculturalMachineryDTO, AgriculturalMachineryDTO.class);
        // 手动验证 DTO 对象
        Set<ConstraintViolation<AgriculturalMachineryDTO>> violations = validator.validate(switchAgriculturalMachineryDTO);
        if (!violations.isEmpty()) {
            // 如果有验证错误，收集错误信息并返回
            List<String> errors = violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .collect(Collectors.toList());
            return AjaxResult.error(String.join(", ", errors));
        }
        //判断截止时间是否大于当前时间
        if (switchAgriculturalMachineryDTO.getEndTime().isBefore(LocalDateTime.now())) {
            return AjaxResult.error("截止时间不得小于当前时间");
        }
        List<String> urls = new ArrayList<>();
        //保存已有的图片url
        if (switchAgriculturalMachineryDTO.getImage() != null) {
            urls.addAll(switchAgriculturalMachineryDTO.getImage());
        }
        //处理新上传的图片
        if (image != null) {
            image.forEach(item -> {
                if (item.isEmpty()) {
                    return;
                }
                try {
                    String url = FileUploadUtils.uploadMinio(item, BUCKET_NAME);
                    urls.add(url);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        switchAgriculturalMachineryDTO.setImage(urls);
        update(switchAgriculturalMachineryDTO, userId);
        return AjaxResult.success();
    }

    /**
     * 数据范围：全量角色（admin/company_admin）不加条件；队长限本片区成员创建的数据；
     * 其余角色（finance、operator）仅本人创建的数据。归属字段 createBy 存 user_id。
     */
    private void applyDataScope(LambdaQueryWrapper<AgriculturalMachinery> wrapper, String userId) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            // 按农机所属片区过滤（一个片区的机手只能使用同一片区的农机）；
            // 历史上未回填 dept_id 的旧数据再用「创建人在本片区」兜底
            List<String> userIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            wrapper.and(w -> w.eq(AgriculturalMachinery::getDeptId, scope.getDeptId())
                    .or(o -> o.isNull(AgriculturalMachinery::getDeptId).in(AgriculturalMachinery::getCreateBy,
                            userIds.isEmpty() ? List.of("-1") : userIds)));
            return;
        }
        wrapper.eq(AgriculturalMachinery::getCreateBy, userId);
    }

    /**
     * 写操作所有权：全量角色可操作任意；队长限本片区成员创建的数据；其余角色仅本人创建的数据。
     */
    private void assertCanManage(String id) {
        AgriculturalMachinery target = agriculturalMachineryInfoService.getById(id);
        if (target == null) {
            throw new ServiceException("农机不存在", 404);
        }
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (scope.getDeptId() != null && scope.getDeptId().equals(target.getDeptId())) {
                return;
            }
            List<String> userIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            if (target.getDeptId() == null && userIds.contains(target.getCreateBy())) {
                return;
            }
            throw new ServiceException("无权操作其他片区的农机", 403);
        }
        if (!scope.getUserId().toString().equals(target.getCreateBy())) {
            throw new ServiceException("无权操作他人发布的农机", 403);
        }
    }

    private LambdaQueryWrapper<AgriculturalMachinery> buildBaseQueryWrapper(
            AgriculturalMachineryDTO dto, String userId) {
        return new LambdaQueryWrapper<AgriculturalMachinery>()
                .ne(AgriculturalMachinery::getStatus, DELETE)
                // 名称
                .like(dto.getName() != null, AgriculturalMachinery::getName, dto.getName())
                //是否有粮车
                .eq(dto.getHavingGrainCarrier() != null,
                        AgriculturalMachinery::getHavingGrainCarrier, dto.getHavingGrainCarrier())
                //农机类型
                .eq(dto.getTypeId() != null, AgriculturalMachinery::getTypeId, dto.getTypeId())
                // 状态
                .eq(dto.getStatus() != null, AgriculturalMachinery::getStatus, dto.getStatus())
                // 联系号码
                .eq(dto.getPhoneNumber() != null, AgriculturalMachinery::getPhoneNumber, dto.getPhoneNumber())
                //是否查询自己本人发布的开关
                .eq(dto.getMyAgriculturalMachinery() != null && dto.getMyAgriculturalMachinery(),
                        AgriculturalMachinery::getCreateBy, userId)
                //发布时间
                .eq(dto.getCreateTime() != null, AgriculturalMachinery::getCreateTime, dto.getCreateTime())
                //发布时间降序
                .orderByDesc(dto.getOrderByCreateTimeDesc() != null && dto.getOrderByCreateTimeDesc(),
                        AgriculturalMachinery::getCreateTime)
                .orderByAsc(dto.getOrderByCreateTimeDesc() != null && !dto.getOrderByCreateTimeDesc(), AgriculturalMachinery::getCreateTime);
    }

    /**
     * 位置与作物筛选（参数化，禁止字符串拼接 SQL）：
     * 分别用安全 Wrapper 查关联表得到农机 ID 集合，多个条件在内存做交集，
     * 最后以 in 条件安全传入主查询，杜绝 SQL 注入。
     */
    private void handleLocationAndCropConditions(LambdaQueryWrapper<AgriculturalMachinery> wrapper,
                                                 AgriculturalMachineryDTO dto) {
        Set<String> matched = null;

        // 地址：多个地址必须同时命中，like 自动参数化
        if (dto.getLocation() != null && !dto.getLocation().isEmpty()) {
            Set<String> ids = null;
            for (String location : dto.getLocation()) {
                Set<String> one = agriculturalMachineryLocationService.list(
                                new LambdaQueryWrapper<AgriculturalMachineryLocation>()
                                        .like(AgriculturalMachineryLocation::getLocation, location))
                        .stream()
                        .map(AgriculturalMachineryLocation::getAgriculturalMachineryId)
                        .collect(Collectors.toSet());
                ids = intersect(ids, one);
            }
            matched = intersect(matched, ids);
        }

        // 作物：多个作物必须同时命中，eq 自动参数化
        if (dto.getCropId() != null && !dto.getCropId().isEmpty()) {
            Set<String> ids = null;
            for (Long cropId : dto.getCropId()) {
                Set<String> one = agriculturalMachineryCropService.list(
                                new LambdaQueryWrapper<AgriculturalMachineryCrop>()
                                        .eq(AgriculturalMachineryCrop::getCropId, cropId))
                        .stream()
                        .map(AgriculturalMachineryCrop::getAgriculturalMachineryId)
                        .collect(Collectors.toSet());
                ids = intersect(ids, one);
            }
            matched = intersect(matched, ids);
        }

        if (matched != null) {
            if (matched.isEmpty()) {
                wrapper.in(AgriculturalMachinery::getId, List.of("-1"));
            } else {
                wrapper.in(AgriculturalMachinery::getId, matched);
            }
        }
    }

    /**
     * 集合交集：首次直接复制，后续保留共同元素。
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

    private List<AgriculturalMachineryVO> batchBuildVOs(List<AgriculturalMachinery> machineries) {
        if (machineries.isEmpty()) {
            return Collections.emptyList();
        }

        // 1. 收集所有需要的ID
        Set<String> machineryIds = machineries.stream()
                .map(AgriculturalMachinery::getId)
                .collect(Collectors.toSet());

        Set<String> typeIds = machineries.stream()
                .map(AgriculturalMachinery::getTypeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // 2. 批量查询关联数据
        Map<String, AgriculturalMachineryType> typeMap = batchQueryTypes(typeIds);
        Map<String, List<AgriculturalMachineryImage>> imageMap = batchQueryImages(machineryIds);
        Map<String, List<AgriculturalMachineryLocation>> locationMap = batchQueryLocations(machineryIds);
        Map<String, List<AgriculturalMachineryCrop>> cropMap = batchQueryCrops(machineryIds);

        // 3. 批量查询作物信息
        Set<Long> cropIds = cropMap.values().stream()
                .flatMap(List::stream)
                .map(AgriculturalMachineryCrop::getCropId)
                .collect(Collectors.toSet());

        Map<Long, Crop> cropsMap = cropService.listByIds(cropIds)
                .stream()
                .collect(Collectors.toMap(Crop::getId, crop -> crop));

        // 作业类型字典（work 表 4001~4006）：用于把农机上的 workTypeIds 翻译成名称
        Map<Long, String> workNameMap = fieldWorkService.list().stream()
                .filter(w -> w.getId() != null && w.getWorkName() != null)
                .collect(Collectors.toMap(FieldWork::getId, FieldWork::getWorkName, (a, b) -> a));

        // 4. 构建VO列表
        return machineries.stream()
                .map(machinery -> buildSingleVO(machinery, typeMap, imageMap, locationMap, cropMap, cropsMap, workNameMap))
                .collect(Collectors.toList());
    }

    private Map<String, AgriculturalMachineryType> batchQueryTypes(Set<String> typeIds) {
        if (typeIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return agriculturalMachineryTypeService.listByIds(typeIds)
                .stream()
                .collect(Collectors.toMap(AgriculturalMachineryType::getId, type -> type));
    }

    private Map<String, List<AgriculturalMachineryImage>> batchQueryImages(Set<String> machineryIds) {
        return agriculturalMachineryImageService.list(new LambdaQueryWrapper<AgriculturalMachineryImage>()
                        .in(AgriculturalMachineryImage::getAgriculturalMachineryId, machineryIds))
                .stream()
                .collect(Collectors.groupingBy(AgriculturalMachineryImage::getAgriculturalMachineryId));
    }

    private Map<String, List<AgriculturalMachineryLocation>> batchQueryLocations(Set<String> machineryIds) {
        return agriculturalMachineryLocationService.list(new LambdaQueryWrapper<AgriculturalMachineryLocation>()
                        .in(AgriculturalMachineryLocation::getAgriculturalMachineryId, machineryIds))
                .stream()
                .collect(Collectors.groupingBy(AgriculturalMachineryLocation::getAgriculturalMachineryId));
    }

    private Map<String, List<AgriculturalMachineryCrop>> batchQueryCrops(Set<String> machineryIds) {
        return agriculturalMachineryCropService.list(new LambdaQueryWrapper<AgriculturalMachineryCrop>()
                        .in(AgriculturalMachineryCrop::getAgriculturalMachineryId, machineryIds))
                .stream()
                .collect(Collectors.groupingBy(AgriculturalMachineryCrop::getAgriculturalMachineryId));
    }

    private AgriculturalMachineryVO buildSingleVO(
            AgriculturalMachinery machinery,
            Map<String, AgriculturalMachineryType> typeMap,
            Map<String, List<AgriculturalMachineryImage>> imageMap,
            Map<String, List<AgriculturalMachineryLocation>> locationMap,
            Map<String, List<AgriculturalMachineryCrop>> cropMap,
            Map<Long, Crop> cropsMap,
            Map<Long, String> workNameMap) {

        AgriculturalMachineryVO vo = new AgriculturalMachineryVO();
        BeanUtils.copyProperties(machinery, vo);
        // 片区名称 + 机手（按联系方式匹配机手账号）
        if (machinery.getDeptId() != null) {
            try {
                var dept = sysDeptMapper.selectDeptById(machinery.getDeptId());
                if (dept != null) {
                    vo.setDeptName(dept.getDeptName());
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (machinery.getPhoneNumber() != null && !machinery.getPhoneNumber().isBlank()) {
            try {
                var operator = sysUserMapper.selectUserByPhoneNumber(machinery.getPhoneNumber());
                if (operator != null) {
                    vo.setOperatorName(operator.getNickName() != null && !operator.getNickName().isBlank()
                            ? operator.getNickName() : operator.getUserName());
                }
            } catch (RuntimeException ignored) {
            }
        }
        //根据用户id查找用户名
        String userName = userService.selectUserById(Long.parseLong(machinery.getCreateBy())).getUserName();
        vo.setCreateBy(userName);
        if (ObjectUtil.isNotEmpty(machinery.getUpdateBy())){
            String updateBy = userService.selectUserById(Long.parseLong(machinery.getUpdateBy())).getUserName();
            vo.setUpdateBy(updateBy);
        }
        
        // 设置类型信息
        AgriculturalMachineryType type = typeMap.get(machinery.getTypeId());
        if (type != null) {
            vo.setTypeId(type.getId());
            vo.setTypeName(type.getName());
        }

        // 设置图片
        List<AgriculturalMachineryImage> images = imageMap.getOrDefault(vo.getId(), Collections.emptyList());
        vo.setImage(images.stream()
                .map(AgriculturalMachineryImage::getImage)
                .collect(Collectors.toList()));

        // 设置地区
        List<AgriculturalMachineryLocation> locations = locationMap.getOrDefault(vo.getId(), Collections.emptyList());
        vo.setLocation(locations.stream()
                .map(AgriculturalMachineryLocation::getLocation)
                .collect(Collectors.toList()));

        // 设置作物
        List<AgriculturalMachineryCrop> crops = cropMap.getOrDefault(vo.getId(), Collections.emptyList());
        vo.setCropId(crops.stream()
                .map(AgriculturalMachineryCrop::getCropId)
                .collect(Collectors.toList()));
        vo.setCrop(crops.stream()
                .map(crop -> cropsMap.get(crop.getCropId()))
                .filter(Objects::nonNull)
                .map(Crop::getCropName)
                .collect(Collectors.toList()));

        // 适用作业类型：把逗号分隔的 work 表 ID 翻译成作业名称（如 4002 -> 旋耕）
        vo.setWorkTypeNames(resolveWorkTypeNames(machinery.getWorkTypeIds(), workNameMap));

        // 作业状态与作业量：按真实业务链路关联 农机 → 派单(machine_id) → 农活(farm_work_id) → 作业单(farm_work_id)；
        // 不再用联系电话拼接作业单（联系电话只是档案联系方式，与作业单归属无必然关系）。
        fillWorkStats(vo);

        return vo;
    }

    /**
     * 把农机上逗号分隔的作业类型 ID（work 表）翻译成中文名称；
     * 字典缺失时保留原 ID，ID 为空返回 null（前端显示「未设置」）。
     */
    private String resolveWorkTypeNames(String workTypeIds, Map<Long, String> workNameMap) {
        if (workTypeIds == null || workTypeIds.isBlank()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (String part : workTypeIds.split(",")) {
            String idText = part.trim();
            if (idText.isEmpty()) {
                continue;
            }
            String name = null;
            try {
                name = workNameMap.get(Long.parseLong(idText));
            } catch (NumberFormatException ignored) {
                // 保留原文 ID
            }
            names.add(name != null ? name : idText);
        }
        return names.isEmpty() ? null : String.join("、", names);
    }

    /**
     * 农机作业状态与作业量：今日面积 / 效率 / 累计面积。
     *
     * 数据链路：农机(id) → work_dispatch.machine_id → work_dispatch.farm_work_id
     * → trajectory_info.farm_work_id。联系电话仅作档案联系方式，不参与作业单归属。
     * <ul>
     *   <li>作业状态：有 ACCEPTED/DISPATCHED 派单，或关联作业单存在 status=0 进行中 → 作业中；否则闲置；</li>
     *   <li>累计面积 = 关联的已结束作业单（status=1）核算面积之和；</li>
     *   <li>今日面积 = 其中 end_time 落在今天的部分；效率 = 今日面积 / 今日作业时长；</li>
     *   <li>没有关联派单/作业单时面积保持 null，页面显示「暂无数据」，不编造。</li>
     * </ul>
     */
    private void fillWorkStats(AgriculturalMachineryVO vo) {
        // 作业状态只有两种：有进行中派单/进行中作业单=作业中，其余一律=闲置
        vo.setWorkStatus("闲置");
        if (vo.getId() == null) {
            return;
        }
        try {
            List<WorkDispatch> dispatches = workDispatchMapper.selectList(
                    new LambdaQueryWrapper<WorkDispatch>()
                            .eq(WorkDispatch::getMachineId, vo.getId())
                            .ne(WorkDispatch::getStatus, WorkDispatch.STATUS_CANCELLED));
            boolean hasOpenDispatch = dispatches.stream().anyMatch(d ->
                    WorkDispatch.STATUS_ACCEPTED.equals(d.getStatus())
                            || WorkDispatch.STATUS_DISPATCHED.equals(d.getStatus()));
            if (hasOpenDispatch) {
                vo.setWorkStatus("作业中");
            }
            Set<String> farmWorkIds = dispatches.stream()
                    .map(WorkDispatch::getFarmWorkId)
                    .filter(id -> id != null && !id.isBlank())
                    .collect(Collectors.toSet());
            if (farmWorkIds.isEmpty()) {
                return;
            }
            List<TrajectoryInfo> orders = trajectoryInfoService.list(
                    new LambdaQueryWrapper<TrajectoryInfo>()
                            .in(TrajectoryInfo::getFarmWorkId, farmWorkIds));
            if (orders.isEmpty()) {
                return;
            }
            boolean working = orders.stream().anyMatch(o -> o.getStatus() != null && o.getStatus() == 0);
            if (working) {
                vo.setWorkStatus("作业中");
            }
            java.math.BigDecimal total = java.math.BigDecimal.ZERO;
            java.math.BigDecimal today = java.math.BigDecimal.ZERO;
            double todayHours = 0;
            java.time.LocalDate todayDate = java.time.LocalDate.now();
            for (TrajectoryInfo order : orders) {
                // 只统计已结束的作业单；进行中的面积还没核算，不能计入
                if (order.getStatus() == null || order.getStatus() != 1) {
                    continue;
                }
                if (order.getArea() != null) {
                    total = total.add(order.getArea());
                }
                if (order.getEndTime() != null && order.getEndTime().toLocalDate().equals(todayDate)) {
                    if (order.getArea() != null) {
                        today = today.add(order.getArea());
                    }
                    if (order.getStartTime() != null) {
                        todayHours += java.time.Duration.between(order.getStartTime(), order.getEndTime()).toMinutes() / 60.0;
                    }
                }
            }
            vo.setTotalArea(total);
            vo.setTodayArea(today);
            vo.setEfficiency(todayHours > 0
                    ? today.divide(java.math.BigDecimal.valueOf(todayHours), 2, java.math.RoundingMode.HALF_UP)
                    : null);
        } catch (RuntimeException e) {
            // 统计属于增强展示，失败不影响档案列表
            log.warn("农机作业量统计失败 machine={}", vo.getId(), e);
        }
    }

    private void updateAgriculturalMachineryLocation(String id, List<AgriculturalMachineryLocation> agriculturalMachineryLocation) {
        var queryWrapper = new LambdaQueryWrapper<AgriculturalMachineryLocation>();
        queryWrapper.eq(AgriculturalMachineryLocation::getAgriculturalMachineryId, id);
        agriculturalMachineryLocationService.remove(queryWrapper);
        agriculturalMachineryLocationService.saveBatch(agriculturalMachineryLocation);
    }

    private void updateAgriculturalMachineryImage(String id, List<AgriculturalMachineryImage> agriculturalMachineryImage) {
        var queryWrapper = new LambdaQueryWrapper<AgriculturalMachineryImage>();
        queryWrapper.eq(AgriculturalMachineryImage::getAgriculturalMachineryId, id);
        agriculturalMachineryImageService.remove(queryWrapper);
        agriculturalMachineryImageService.saveBatch(agriculturalMachineryImage);
    }

    private void updateAgriculturalMachineryCrop(String id, List<AgriculturalMachineryCrop> agriculturalMachineryCrop) {
        var queryWrapper = new LambdaQueryWrapper<AgriculturalMachineryCrop>();
        queryWrapper.eq(AgriculturalMachineryCrop::getAgriculturalMachineryId, id);
        agriculturalMachineryCropService.remove(queryWrapper);
        agriculturalMachineryCropService.saveBatch(agriculturalMachineryCrop);
    }
}
