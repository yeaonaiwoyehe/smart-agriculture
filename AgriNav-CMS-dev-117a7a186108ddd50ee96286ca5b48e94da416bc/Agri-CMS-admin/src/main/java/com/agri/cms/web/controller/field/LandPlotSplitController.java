package com.agri.cms.web.controller.field;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.agri.cms.system.service.split.LandPlotSplitModels.Request;
import com.agri.cms.system.service.split.LandPlotSplitService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/landPlot/{id}/split")
@PreAuthorize("@ss.hasPermi('field:square:update')")
public class LandPlotSplitController extends BaseController {
    private final LandPlotSplitService service;

    public LandPlotSplitController(LandPlotSplitService service) {
        this.service = service;
    }

    @GetMapping
    public AjaxResult source(@PathVariable long id) {
        return success(service.source(id, actor()));
    }

    @PostMapping("/preview")
    public AjaxResult preview(@PathVariable long id, @RequestBody Request request) {
        return success(service.preview(id, request, actor()));
    }

    @PostMapping
    public AjaxResult split(@PathVariable long id, @RequestBody Request request) {
        return success(service.split(id, request, actor()));
    }

    private Actor actor() {
        return new Actor(getUserId(), getUsername(), SecurityUtils.isAdmin(getUserId()) || SecurityUtils.hasRole("admin"));
    }
}
