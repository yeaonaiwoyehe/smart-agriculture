package com.agri.cms.web.controller.field;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.system.service.region.RegionManageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 片区管理：片区统一为组织部门（田野通下的二级部门），
 * 与地块 dept_id、用户 dept_id、队长数据权限同一口径。
 */
@RestController
@RequestMapping("/landPlot/regions")
@Tag(name = "片区管理")
public class LandRegionController extends BaseController {

    private final RegionManageService service;

    public LandRegionController(RegionManageService service) {
        this.service = service;
    }

    public record RegionBody(String deptName, String leader, String phone, Integer orderNum, String status) {
    }

    public record AssignBody(Long deptId, List<String> plotIds) {
    }

      @GetMapping
      @Operation(summary = "片区列表（含地块数/面积/账号数）")
      @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
      public AjaxResult list() {
          return success(service.list());
      }

      @GetMapping("/team-leaders")
      @Operation(summary = "片区负责人可选项（队长角色账号，联系电话随账号带出）")
      @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
      public AjaxResult teamLeaders() {
          return success(service.listTeamLeaders());
      }

    @PostMapping
    @Operation(summary = "新增片区")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult create(@RequestBody RegionBody body) {
        if (body == null) return AjaxResult.error("请求体不能为空");
        service.create(body.deptName(), body.leader(), body.phone(), body.orderNum(), body.status(), getUserId());
        return AjaxResult.success("片区已新增");
    }

    @PutMapping("/{deptId}")
    @Operation(summary = "编辑片区")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult update(@PathVariable Long deptId, @RequestBody RegionBody body) {
        if (body == null) return AjaxResult.error("请求体不能为空");
        service.update(deptId, body.deptName(), body.leader(), body.phone(), body.orderNum(), body.status(), getUserId());
        return AjaxResult.success("片区已保存");
    }

    @DeleteMapping("/{deptId}")
    @Operation(summary = "删除片区（有地块或账号时禁止）")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult delete(@PathVariable Long deptId) {
        service.delete(deptId);
        return AjaxResult.success("片区已删除");
    }

    @PutMapping("/assign")
    @Operation(summary = "批量把地块调整到指定片区")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin')")
    public AjaxResult assign(@RequestBody AssignBody body) {
        if (body == null) return AjaxResult.error("请求体不能为空");
        int count = service.assignPlots(body.deptId(), body.plotIds(), getUserId());
        return AjaxResult.success("已调整 " + count + " 块地块的所属片区");
    }
}
