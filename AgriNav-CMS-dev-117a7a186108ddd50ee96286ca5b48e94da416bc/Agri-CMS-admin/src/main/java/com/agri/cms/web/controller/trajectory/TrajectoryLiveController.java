package com.agri.cms.web.controller.trajectory;

import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.domain.model.LoginUser;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.live.TrajectoryLiveService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 实时作业定位：手机端作业中推送定位点，平台监控页按作业单聚合展示。
 * 车载终端仍走 jtt808 网关，两条链路最终写入同一张 effective_point_buffer。
 */
@RestController
@Tag(name = "实时作业定位API")
@RequestMapping("trajectory/live")
public class TrajectoryLiveController extends BaseController {

    private final TrajectoryLiveService liveService;

    public TrajectoryLiveController(TrajectoryLiveService liveService) {
        this.liveService = liveService;
    }

    /** 手机端上报定位点请求体 */
    public static class ReportBody {
        private String trajectoryId;
        private List<TrajectoryLiveService.ReportPoint> points;

        public String getTrajectoryId() {
            return trajectoryId;
        }

        public void setTrajectoryId(String trajectoryId) {
            this.trajectoryId = trajectoryId;
        }

        public List<TrajectoryLiveService.ReportPoint> getPoints() {
            return points;
        }

        public void setPoints(List<TrajectoryLiveService.ReportPoint> points) {
            this.points = points;
        }
    }

    /** 手机实测开始请求体：plotId 为空表示自由行走（无边界演示地块）；传值则使用真实地块边界 */
    public static class WalkStartBody {
        private String plotId;

        public String getPlotId() {
            return plotId;
        }

        public void setPlotId(String plotId) {
            this.plotId = plotId;
        }
    }

    @PostMapping("/report")
    @Operation(summary = "手机端作业中上报定位点（批量，最多200点）")
    @PreAuthorize("isAuthenticated()")
    public AjaxResult report(@RequestBody ReportBody body) {
        LoginUser loginUser = getLoginUser();
        if (body == null) {
            return AjaxResult.error("请提交作业单号与定位点");
        }
        boolean privileged = SecurityUtils.isAdmin(getUserId()) || SecurityUtils.hasRole("admin")
                || SecurityUtils.hasRole("team_leader");
        return success(liveService.report(loginUser.getUsername(), privileged,
                body.getTrajectoryId(), body.getPoints()));
    }

    @GetMapping("/monitor")
    @Operation(summary = "在作业中的机手最新位置与在线状态")
    @PreAuthorize("isAuthenticated()")
    public AjaxResult monitor() {
        LoginUser loginUser = getLoginUser();
        boolean privileged = SecurityUtils.isAdmin(getUserId()) || SecurityUtils.hasRole("admin")
                || SecurityUtils.hasRole("team_leader");
        return success(liveService.monitor(loginUser.getUsername(), privileged));
    }

    /**
     * 手机实测（自由行走）开始：创建无边界演示地块 + 进行中作业单，手机浏览器即可上报真实 GPS。
     * 仅管理端演示使用，不参与正式核算；结束后由 /walk/stop 清理。
     */
    @PostMapping("/walk/start")
    @Operation(summary = "开始手机实测（自由行走演示）")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader')")
    public AjaxResult walkStart(@RequestBody(required = false) WalkStartBody body) {
        LoginUser loginUser = getLoginUser();
        Long deptId = loginUser.getUser() == null ? null : loginUser.getUser().getDeptId();
        String nickName = loginUser.getUser() == null ? null : loginUser.getUser().getNickName();
        Long plotId = null;
        if (body != null && body.getPlotId() != null && !body.getPlotId().isBlank()) {
            try {
                plotId = Long.parseLong(body.getPlotId().trim());
            } catch (NumberFormatException e) {
                return AjaxResult.error("地块 ID 不合法");
            }
        }
        return success(liveService.startPhoneWalk(loginUser.getUsername(), getUserId(), deptId, nickName, plotId));
    }

    /** 结束手机实测并清理演示地块、演示作业单与暂存定位点。 */
    @PostMapping("/walk/stop")
    @Operation(summary = "结束手机实测并清理演示数据")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader')")
    public AjaxResult walkStop() {
        return success(liveService.stopPhoneWalk(getLoginUser().getUsername()));
    }
}
