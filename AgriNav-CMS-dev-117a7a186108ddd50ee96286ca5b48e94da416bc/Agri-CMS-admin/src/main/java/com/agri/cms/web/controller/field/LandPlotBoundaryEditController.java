package com.agri.cms.web.controller.field;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.agri.cms.system.service.boundary.LandPlotBoundaryEditModels.Request;
import com.agri.cms.system.service.boundary.LandPlotBoundaryEditService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/landPlot/{id}/boundary")
@PreAuthorize("@ss.hasPermi('field:square:update')")
public class LandPlotBoundaryEditController extends BaseController {
    private final LandPlotBoundaryEditService service;

    public LandPlotBoundaryEditController(LandPlotBoundaryEditService service) {
        this.service = service;
    }

    @GetMapping
    public AjaxResult source(@PathVariable long id) {
        return success(service.source(id, actor()));
    }

    @GetMapping("/versions")
    public AjaxResult versions(@PathVariable long id, @RequestParam(required = false) Long before) {
        return success(service.versions(id, before, actor()));
    }

    @PostMapping("/preview")
    public AjaxResult preview(@PathVariable long id, @RequestBody Request request) {
        return success(service.preview(id, request, actor()));
    }

    @PutMapping
    public AjaxResult save(@PathVariable long id, @RequestBody Request request) {
        return success(service.save(id, request, actor()));
    }

    private Actor actor() {
        long id = getUserId();
        return new Actor(id, getUsername(), SecurityUtils.isAdmin(id) || SecurityUtils.hasRole("admin"));
    }
}
