package com.agri.cms.system.service.impl;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.system.domain.Crop;
import com.agri.cms.system.domain.CropWork;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.mapper.CropMapper;
import com.agri.cms.system.service.ICropService;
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
@Service
public class CropServiceImpl extends ServiceImpl<CropMapper, Crop> implements ICropService {

    @Resource
    private CropMapper cropMapper;

    @Resource
    private CropWorkServiceImpl cropWorkService;
    @Resource
    private FieldWorkServiceImpl fieldWorkService;

    @Transactional
    public AjaxResult addCrop(Crop crop) {
        if (crop == null || crop.getCropName() == null || crop.getCropName().trim().isEmpty()) {
            return AjaxResult.warn("作物名称不能为空");
        }
        String name = crop.getCropName().trim();
        // 仅校验未删除作物重名；已删除作物不占用名称
        if (cropMapper.checkCropIsInsertedByName(name)) {
            return AjaxResult.warn("当前作物已经存在");
        }
        crop.setId(UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE);
        crop.setCropName(name);
        // crop.is_deleted：false=可用，true=已删除（与 getCrop 查询条件保持一致）
        crop.setIsDeleted(false);
        LocalDateTime now = LocalDateTime.now();
        crop.setCreateTime(now);
        crop.setUpdateTime(now);

        if (cropMapper.insert(crop) > 0) {
            return AjaxResult.success("新增成功");
        }

        return AjaxResult.error("新增失败");
    }

    @Transactional
    public AjaxResult deleteCrop(Long cropId) {
        // 参数验证
        if (cropId == null || cropId <= 0) {
            return AjaxResult.warn("参数错误");
        }

        Crop crop = cropMapper.selectById(cropId);
        if (crop == null || Boolean.TRUE.equals(crop.getIsDeleted())) {
            return AjaxResult.warn("作物不存在或已删除");
        }

        // crop.is_deleted：false=可用，true=已删除；停用后 getCrop 不再返回
        crop.setIsDeleted(true);
        crop.setUpdateTime(LocalDateTime.now());
        cropMapper.updateById(crop);

        // crop_work.is_available：true=可用；同步停用该作物的作业项关联
        QueryWrapper<CropWork> cropWorkQueryWrapper = new QueryWrapper<>();
        cropWorkQueryWrapper.eq("crop_id", cropId)
                .eq("is_available", Constants.IS_AVAILABLE);
        CropWork cropWork = new CropWork();
        cropWork.setAvailable(false);
        cropWorkService.update(cropWork, cropWorkQueryWrapper);

        return AjaxResult.success("删除成功");
    }

    @Transactional
    public AjaxResult updateCrop(Crop crop) {
        // 数据完整性校验
        if (crop == null || crop.getId() == null || crop.getCropName() == null || crop.getCropName().trim().isEmpty()) {
            return AjaxResult.error("作物ID或名称不合法");
        }
        String name = crop.getCropName().trim();

        // 尝试获取当前数据库中的记录
        Crop existingCrop = cropMapper.selectById(crop.getId());
        if (existingCrop == null || Boolean.TRUE.equals(existingCrop.getIsDeleted())) {
            return AjaxResult.warn("该作物不存在");
        }

        if (existingCrop.getCropName().equals(name)) {
            return AjaxResult.warn("无需修改，数据无差异");
        }
        // 仅校验未删除作物重名（排除自身）
        QueryWrapper<Crop> duplicate = new QueryWrapper<>();
        duplicate.eq("crop_name", name)
                .ne("id", crop.getId())
                .eq("is_deleted", false);
        if (cropMapper.selectCount(duplicate) > 0) {
            return AjaxResult.warn("当前作物已经存在");
        }

        // 仅修改名称，不触碰 is_deleted 与 crop_work 关联
        existingCrop.setCropName(name);
        existingCrop.setUpdateTime(LocalDateTime.now());
        return cropMapper.updateById(existingCrop) > 0
                ? AjaxResult.success("修改成功")
                : AjaxResult.error("更新失败");
    }
}
