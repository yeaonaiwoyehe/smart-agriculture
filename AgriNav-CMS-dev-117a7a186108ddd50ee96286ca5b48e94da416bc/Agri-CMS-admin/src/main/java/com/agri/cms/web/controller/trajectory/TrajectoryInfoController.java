package com.agri.cms.web.controller.trajectory;

import com.agri.cms.ai.agent.WorkOrderResult;
import com.agri.cms.ai.agent.WorkOrderService;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.domain.model.LoginUser;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.service.DataScopeService;
import com.agri.cms.system.service.SearchEngineService;
import com.agri.cms.system.service.TrajectoryInfoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * @author 姚锦伦
 */
@RestController
@RequestMapping("/trajectoryInfo")
@Tag(name = "轨迹信息")
public class TrajectoryInfoController extends BaseController {
    @Autowired
    private TrajectoryInfoService trajectoryInfoService;


    @Resource
    private SearchEngineService searchEngineService;

    @Autowired
    private DataScopeService dataScopeService;

    @Autowired
    private WorkOrderService workOrderService;

    /**
     * 管理员强制结束进行中的作业单（机手失联、设备损坏等无法自行完工的场景）。
     * 与机手完工的区别：会记录强制原因，便于事后追溯。
     */
    @Operation(summary = "强制结束作业单（管理员/队长）")
    @PutMapping("/{id}/force-end")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader')")
    public AjaxResult forceEnd(@PathVariable String id,
                               @RequestParam(required = false) String reason) {
        WorkOrderResult result = workOrderService.forceEnd(id, reason, String.valueOf(getUserId()));
        return result.success() ? AjaxResult.success(result.message()) : AjaxResult.error(result.message());
    }

    /**
     * 暂停作业（机手本人）：作业单保持进行中，保留已上报轨迹，暂停期间不计入工时；
     * 后续可继续作业，仍累加同一张作业单。
     */
    @Operation(summary = "暂停作业单（机手本人）")
    @PostMapping("/{id}/pause")
    @PreAuthorize("isAuthenticated()")
    public AjaxResult pause(@PathVariable String id) {
        LoginUser loginUser = getLoginUser();
        WorkOrderResult result = workOrderService.pauseWork(id,
                String.valueOf(loginUser.getUserId()), loginUser.getUsername());
        return result.success() ? AjaxResult.success(result.message()) : AjaxResult.error(result.message());
    }

    /** 继续作业（机手本人）：累计暂停时长后恢复计时与实时轨迹上报 */
    @Operation(summary = "继续作业单（机手本人）")
    @PostMapping("/{id}/resume")
    @PreAuthorize("isAuthenticated()")
    public AjaxResult resume(@PathVariable String id) {
        LoginUser loginUser = getLoginUser();
        WorkOrderResult result = workOrderService.resumeWork(id,
                String.valueOf(loginUser.getUserId()), loginUser.getUsername());
        return result.success() ? AjaxResult.success(result.message()) : AjaxResult.error(result.message());
    }

    /**
     * 根据轨迹信息上传轨迹信息
     *
     * @param trajectoryInfo
     * @return AjaxResult
     * @author 姚锦伦
     * @since 2024/9/24
     */
    @PostMapping
    @Operation(summary = "上传轨迹信息")
    public AjaxResult add(@RequestBody TrajectoryInfo trajectoryInfo) {
        AjaxResult result = AjaxResult.success();
        LoginUser loginUser = getLoginUser();
        trajectoryInfo.setPhoneNumber(loginUser.getUsername());
        trajectoryInfo.setCreatedBy(loginUser.getUsername());
        trajectoryInfo.setCreatedTime(LocalDateTime.now());
        boolean isInsert = trajectoryInfoService.saveOrUpdate(trajectoryInfo);
        if (!isInsert) {
            return AjaxResult.error("插入失败");
        }
        return result;
    }

    /**
     * 生成轨迹id
     *
     * @param phoneNumber
     * @return AjaxResult
     * @author 姚锦伦
     * @since 2024/9/26
     */
    @Operation(summary = "生成轨迹id")
    @PostMapping("/create")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader,finance,operator')")
    public AjaxResult createTrajectoryId(String phoneNumber) {
        AjaxResult result = AjaxResult.success();
        //生成轨迹id
        String trajectoryId = phoneNumber + ";" + Instant.now().toEpochMilli();
        //将轨迹id插入到轨迹信息表中
        TrajectoryInfo trajectoryInfo = new TrajectoryInfo();
        trajectoryInfo.setTrajectoryId(trajectoryId);
        boolean isInsert = trajectoryInfoService.saveOrUpdate(trajectoryInfo);
        if (!isInsert) {
            return AjaxResult.error("生成轨迹ID失败");
        }
        return result.put("trajectoryId", trajectoryId);
    }

    @GetMapping("/picture")
    @PreAuthorize("@ss.hasAnyRoles('admin,company_admin,team_leader,finance,operator')")
    public AjaxResult getTrajectoryPictures(String phoneNumber, LocalDateTime startTime, LocalDateTime endTime) {
        // 去掉匿名访问，按角色校验手机号所有权，防止匿名枚举任意手机号轨迹图片
        assertCanReadPhone(phoneNumber);
        return success(searchEngineService.findByClientIdAndTimeRange(phoneNumber, startTime, endTime));
    }

    /**
     * 手机号读取范围：全量角色放行；队长限本片区手机号；其余角色仅本人手机号。
     */
    private void assertCanReadPhone(String phoneNumber) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (dataScopeService.listPhonesByDept(scope.getDeptId()).contains(phoneNumber)) {
                return;
            }
            throw new ServiceException("无权查看其他片区的轨迹图片", 403);
        }
        String currentPhone = getLoginUser().getUser().getPhonenumber();
        if (!currentPhone.equals(phoneNumber)) {
            throw new ServiceException("无权查看他人的轨迹图片", 403);
        }
    }

}
