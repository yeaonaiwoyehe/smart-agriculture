package com.agri.cms.web.controller.field;

import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.system.domain.Crop;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.service.impl.CropServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * @author 李鸿麟
 * @description: 作物Controller
 */

@Tag(name = "作物相关API")
@RestController
@RequestMapping("/crop")
public class CropController {
    @Resource
    CropServiceImpl cropService;


    /**
     * 获取作物列表
     *
     * @return List<Crop>
     * @author 李鸿麟
     * @since 2024/9/22
     */
    @GetMapping("/getCrop")
    @Operation(summary = "查看数据库中可用的作物列表")
    public AjaxResult getCrops() {
        // 只读字典接口，登录即可读取：原先 hasPermi('field:crop:check') 在 sys_menu 中没有对应按钮，
        // 除 admin（*:*:*）外所有角色都被 403 拦掉，导致新增任务时"作物"下拉为空。
        QueryWrapper<Crop> queryWrapper = new QueryWrapper<>();
        // 修正：is_deleted 与"可用"语义相反，必须查 false；原写 Constants.IS_AVAILABLE(=TRUE)
        // 只会查出已删除作物，正常作物永远返回空列表。
        queryWrapper.eq(Constants.IS_STILL_AVAILABLE, Boolean.FALSE);
        return AjaxResult.success(cropService.list(queryWrapper));
    }

    @PostMapping("/addCrop")
    @PreAuthorize("@ss.hasPermi('field:crop:add')")
    @Operation(summary = "添加新的作物")
    public AjaxResult addCrop(@RequestBody @NotNull Crop crop) {
        return cropService.addCrop(crop);
    }

    @DeleteMapping("/deleteCrop")
    @PreAuthorize("@ss.hasPermi('field:crop:delete')")
    @Operation(summary = "删除作物")
    public AjaxResult deleteCrop(@RequestParam @NotNull Long cropId) {
        return cropService.deleteCrop(cropId);
    }

    @PostMapping("/updateCrop")
    @PreAuthorize("@ss.hasPermi('field:crop:update')")
    @Operation(summary = "修改作物信息")
    public AjaxResult updateCrop(@RequestBody Crop crop) {
        return cropService.updateCrop(crop);
    }

}
