package com.agri.cms.web.controller.field;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.LandPlotWorkDefaultsService;
import com.agri.cms.system.service.LandPlotWorkDefaultsService.Request;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/landPlot/{id}/work-defaults")
@PreAuthorize("@ss.hasPermi('field:square:update')")
public class LandPlotWorkDefaultsController extends BaseController {
    private final LandPlotWorkDefaultsService service;

    public LandPlotWorkDefaultsController(LandPlotWorkDefaultsService service) {
        this.service = service;
    }

    @GetMapping
    public AjaxResult get(@PathVariable long id) {
        return success(service.get(id, actor()));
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
