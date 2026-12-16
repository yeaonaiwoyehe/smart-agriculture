package com.agri.cms.system.service.impl;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.system.domain.Crop;
import com.agri.cms.system.domain.CropWork;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.mapper.CropMapper;
import com.agri.cms.system.mapper.CropWorkMapper;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.service.IFieldWorkService;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * @author 李鸿麟
 */

/**
 * 田间工作服务实现类
 *
 * @author 李鸿麟
 */
@Service
public class FieldWorkServiceImpl extends ServiceImpl<FieldWorkMapper, FieldWork> implements IFieldWorkService {

    @Resource
    private FieldWorkMapper fieldWorkMapper;

    @Resource
    private CropWorkServiceImpl cropWorkService;

    @Resource
    private CropWorkMapper cropWorkMapper;

    @Resource
    private CropMapper cropMapper;

    /**
     * 获取指定作物可用的田间工作
     *
     * @param cropId 作物ID
     * @return 可用的田间工作列表
     */
    public AjaxResult getAvailableFieldWorks(Long cropId) {
        // 参数校验
        if (cropId == null || cropId <= 0) {
            return AjaxResult.warn("作物ID不能为空");
        }

        // 检查作物是否存在
        Crop crop = cropMapper.selectById(cropId);
        if (crop == null) {
            return AjaxResult.warn("指定的作物不存在");
        }

        // 查询符合条件的 CropWork
        QueryWrapper<CropWork> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("crop_id", cropId)
                .eq("is_available", Constants.IS_AVAILABLE);

        // 查找符合条件的作物作业
        List<CropWork> cropWorks = cropWorkMapper.selectList(queryWrapper);

        // 判断是否有可用作业
        if (cropWorks.isEmpty()) {
            return AjaxResult.warn("当前作物没有可用作业");
        }

        // 提取可用作业对应的 workId
        List<Long> cropWorkIds = cropWorks.stream()
                .map(CropWork::getWorkId)
                .collect(Collectors.toList());

        // 查询对应的田间工作
        List<FieldWork> fieldWorks = fieldWorkMapper.selectBatchIds(cropWorkIds);
        fieldWorks = fieldWorks.stream()
                .filter(w -> !Boolean.TRUE.equals(w.getIsDeleted()))
                .collect(Collectors.toList());

        return AjaxResult.success(fieldWorks);
    }

    /**
     * 添加新的田间工作
     *
     * @param work   田间工作对象
     * @param cropId 作物ID
     * @return 操作结果
     */
    @Transactional
    public AjaxResult addWork(FieldWork work, Long cropId) {
        // 参数校验
        if (work == null || work.getWorkName() == null || work.getWorkName().trim().isEmpty()) {
            return AjaxResult.warn("工作名称不能为空");
        }
        String workName = work.getWorkName().trim();
        work.setWorkName(workName);

        // 仅在指定作物时校验该作物；字典新增不指定作物时关联全部可用作物
        Crop targetCrop = null;
        if (cropId != null) {
            if (cropId <= 0) return AjaxResult.warn("作物ID不合法");
            targetCrop = cropMapper.selectById(cropId);
            if (targetCrop == null || Boolean.TRUE.equals(targetCrop.getIsDeleted())) {
                return AjaxResult.warn("指定的作物不存在");
            }
        }

        // 仅校验未删除作业项重名
        QueryWrapper<FieldWork> checkWrapper = new QueryWrapper<>();
        checkWrapper.eq("work_name", workName).eq("is_deleted", false);
        if (fieldWorkMapper.selectCount(checkWrapper) > 0) {
            return AjaxResult.warn("该工作名称已存在");
        }

        // 生成新的UUID
        work.setId(UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE);
        work.setCreateTime(LocalDateTime.now());
        work.setUpdateTime(LocalDateTime.now());
        work.setIsDeleted(false);

        // 插入新工作
        int insertResult = fieldWorkMapper.insert(work);
        if (insertResult <= 0) {
            return AjaxResult.error("插入工作失败");
        }

        // 与作物关联：指定作物则关联该作物，否则关联全部可用作物（保证任务创建时可选）
        List<Crop> crops;
        if (targetCrop != null) {
            crops = List.of(targetCrop);
        } else {
            QueryWrapper<Crop> cropWrapper = new QueryWrapper<>();
            cropWrapper.eq("is_deleted", false);
            crops = cropMapper.selectList(cropWrapper);
        }
        for (Crop crop : crops) {
            // 构造参数顺序：cropId, workId, isAvailable（历史调用写反，导致 getWork 查不到新作业项）
            CropWork cropWork = new CropWork(crop.getId(), work.getId(), Constants.IS_AVAILABLE);
            cropWorkMapper.insert(cropWork);
        }

        return AjaxResult.success("添加工作成功");
    }

    /**
     * 删除田间工作
     *
     * @param workId 工作ID
     * @return 操作结果
     */
    @Transactional
    public AjaxResult deleteWork(Long workId) {
        if (workId == null || workId <= 0) {
            return AjaxResult.warn("工作ID不能为空");
        }

        // 查询工作是否存在且未删除
        FieldWork existingWork = fieldWorkMapper.selectById(workId);
        if (existingWork == null || Boolean.TRUE.equals(existingWork.getIsDeleted())) {
            return AjaxResult.warn("该工作不存在或已被删除");
        }

        try {
            // work.is_deleted：false=可用，true=已删除
            existingWork.setIsDeleted(true);
            existingWork.setUpdateTime(LocalDateTime.now());
            fieldWorkMapper.updateById(existingWork);

            // 更新crop_work表的is_available字段
            QueryWrapper<CropWork> cropWorkWrapper = new QueryWrapper<>();
            cropWorkWrapper.eq("work_id", workId);
            CropWork cropWork = new CropWork();
            cropWork.setAvailable(false);
            cropWorkService.update(cropWork, cropWorkWrapper);

            return AjaxResult.success("删除成功");
        } catch (Exception e) {
            log.error("删除工作id为:" + workId + "时失败", e);
            return AjaxResult.error("删除失败");
        }
    }

    /**
     * 更新田间工作
     *
     * @param work 更新后的工作对象
     * @return 操作结果
     */
    @Transactional
    public AjaxResult updateWork(FieldWork work) {
        // 数据完整性校验
        if (work == null || work.getId() == null || work.getId() <= 0) {
            return AjaxResult.error("工作ID不能为空");
        }

        // 尝试获取当前数据库中的记录
        FieldWork existingWork = fieldWorkMapper.selectById(work.getId());
        if (existingWork == null || Boolean.TRUE.equals(existingWork.getIsDeleted())) {
            return AjaxResult.warn("该工作不存在");
        }

        if (work.getWorkName() == null || work.getWorkName().trim().isEmpty()) {
            return AjaxResult.warn("工作名称不能为空");
        }
        String workName = work.getWorkName().trim();
        if (existingWork.getWorkName().equals(workName)) {
            return AjaxResult.warn("无需修改，数据无差异");
        }
        // 检查其它未删除作业项是否重名（排除自身）
        QueryWrapper<FieldWork> duplicate = new QueryWrapper<>();
        duplicate.eq("work_name", workName)
                .eq("is_deleted", false)
                .ne("id", work.getId());
        if (fieldWorkMapper.selectCount(duplicate) > 0) {
            return AjaxResult.warn("该工作名称已存在");
        }

        // 仅更新名称，不触碰 is_deleted 与 crop_work 关联，避免编辑作业项导致全部作物关联失效
        existingWork.setWorkName(workName);
        existingWork.setUpdateTime(LocalDateTime.now());
        int updatedCount = fieldWorkMapper.updateById(existingWork);

        if (updatedCount > 0) {
            return AjaxResult.success("更新成功");
        }

        return AjaxResult.error("更新失败");
    }

    @Override
    public String getWorkTypeNames(Long workTypeId) {
        return fieldWorkMapper.selectById(workTypeId).getWorkName();
    }
}
