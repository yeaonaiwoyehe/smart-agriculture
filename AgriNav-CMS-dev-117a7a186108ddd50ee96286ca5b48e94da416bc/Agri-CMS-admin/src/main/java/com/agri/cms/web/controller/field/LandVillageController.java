package com.agri.cms.web.controller.field;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.system.service.village.VillageManageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 行政村字典：供地块新增/编辑选择所属行政村；与组织片区（sys_dept）相互独立。
 */
@RestController
@RequestMapping("/landPlot/villages")
@Tag(name = "行政村字典")
public class LandVillageController extends BaseController {

    private final VillageManageService service;

    public LandVillageController(VillageManageService service) {
        this.service = service;
    }

    public record VillageBody(String villageName) {
    }

    @GetMapping
    @Operation(summary = "行政村列表（含地块数/面积）")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult list() {
        return success(service.list());
    }

    @PostMapping
    @Operation(summary = "新增行政村（自动生成12位村编码）")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult create(@RequestBody VillageBody body) {
        if (body == null) return AjaxResult.error("请求体不能为空");
        return success(service.createVillage(body.villageName(), getUserId()));
    }
}
