package com.agri.cms.web.controller.field;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.agri.cms.system.service.merge.LandPlotMergeModels.Request;
import com.agri.cms.system.service.merge.LandPlotMergeService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/landPlot/merge")
@PreAuthorize("@ss.hasPermi('field:square:update')")
public class LandPlotMergeController extends BaseController {
    private final LandPlotMergeService service;
    public LandPlotMergeController(LandPlotMergeService service) { this.service = service; }
    @PostMapping("/preview")
    public AjaxResult preview(@RequestBody Request request) { return success(service.preview(request, actor())); }
    @PostMapping
    public AjaxResult merge(@RequestBody Request request) { return success(service.merge(request, actor())); }
    @GetMapping("/{id}/sources")
    public AjaxResult sources(@PathVariable long id) { return success(service.history(id, actor())); }
    private Actor actor() {
        return new Actor(getUserId(), getUsername(), SecurityUtils.isAdmin(getUserId()) || SecurityUtils.hasRole("admin"));
    }
}
