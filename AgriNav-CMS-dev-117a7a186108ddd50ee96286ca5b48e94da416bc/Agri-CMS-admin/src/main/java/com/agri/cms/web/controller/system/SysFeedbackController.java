package com.agri.cms.web.controller.system;

import cn.hutool.core.util.ObjectUtil;
import com.agri.cms.common.annotation.Anonymous;
import com.agri.cms.common.annotation.AsyncNotification;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.domain.entity.SysDictData;
import com.agri.cms.common.core.domain.model.NotificationType;
import com.agri.cms.common.utils.DictUtils;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.Feedback;
import com.agri.cms.system.domain.SysFeedbackLabel;
import com.agri.cms.system.domain.dto.FeedbackDTO;
import com.agri.cms.system.service.ISysFeedbackService;
import com.agri.cms.system.service.ISysDictTypeService;
import com.agri.cms.system.service.SysFeedbackLabelService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotBlank;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * @author simon
 * @since 2024/10/4
 */
@RestController
@Anonymous
@RequestMapping("/system/feedback")
@Tag(name = "用户反馈管理")
public class SysFeedbackController extends BaseController {
    @Resource
    private ISysFeedbackService iSysFeedbackService;
    @Resource
    private SysFeedbackLabelService sysFeedbackLabelService;
    @Resource
    private ISysDictTypeService dictTypeService;

    /**
     * 提交反馈信息
     *
     * @return AjaxResult
     * @author simon
     * @since 2024/10/4
     */
    @PostMapping
    @Transactional(rollbackFor = Exception.class)
    @Operation(summary = "提交反馈信息")
    public AjaxResult commitFeedback(@RequestBody Feedback feedback) {
        String uuid = IdWorker.get32UUID();
        feedback.setId(uuid)
                .setIsChecked(Constants.NOT_CHECKED)
                .setPhoneNumber(getLoginUser().getUser().getPhonenumber())
                .setUsername(getLoginUser().getUser().getNickName())
                .setCommitTime(LocalDateTime.now());
        if (ObjectUtil.isNotEmpty(feedback.getLabels())){
            feedback.getLabels()
                    .stream()
                    .map(SysDictData::getDictCode)
                    .map(code->new SysFeedbackLabel(uuid, code))
                    .forEach(sysFeedbackLabelService::save);
        }
        boolean saved = iSysFeedbackService.save(feedback);
        // data 返回生成的工单 id，App 端据此展示工单编号并跳转详情
        return AjaxResult.success(saved ? "提交成功" : "提交失败", saved ? uuid : null);
    }
    @GetMapping("/myFeedback")
    @Operation(summary = "获取我的反馈")
    public AjaxResult getMyFeedback(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize){
        //获取当前用户手机号（与提交时写入的 phone_number 保持一致），缺失时退回账号名
        String phone = getLoginUser().getUser().getPhonenumber();
        String account = (phone == null || phone.isBlank()) ? getLoginUser().getUsername() : phone;
        return iSysFeedbackService.getMyFeedback(pageNum, pageSize, account);
    }

    /**
     * 取消上报：删除本人未受理的工单及其标签
     */
    @DeleteMapping("/{id}")
    @Transactional(rollbackFor = Exception.class)
    @Operation(summary = "取消上报")
    public AjaxResult cancelFeedback(@PathVariable String id) {
        String phone = getLoginUser().getUser().getPhonenumber();
        Feedback feedback = iSysFeedbackService.getById(id);
        if (feedback == null) {
            return AjaxResult.error("工单不存在");
        }
        if (!Objects.equals(feedback.getPhoneNumber(), phone)) {
            return AjaxResult.error("只能取消本人提交的工单");
        }
        if (Objects.equals(feedback.getIsChecked(), Constants.CHECKED)) {
            return AjaxResult.error("工单已受理，无法取消");
        }
        iSysFeedbackService.removeById(id);
        sysFeedbackLabelService.remove(new LambdaQueryWrapper<SysFeedbackLabel>()
                .eq(SysFeedbackLabel::getFeedbackId, id));
        return AjaxResult.success("已取消上报");
    }

    @PostMapping("/list")
    @Operation(summary = "获取反馈列表")
    public AjaxResult getFeedbackList(
            Page<Feedback> page,
            @RequestBody FeedbackDTO feedback) {
        return iSysFeedbackService.queryData(page, feedback);
    }
    @PostMapping("/check")
    @AsyncNotification(
            type = NotificationType.FEEDBACK_REPLY,
            receiver = "#feedback.phoneNumber",
            relationIdentity = "#feedback.id"
    )
    @Operation(summary = "确认反馈")
    public AjaxResult checkFeedback(@RequestBody Feedback feedback
            ,@NotBlank(message = "反馈回复不能为空") String reply) {
        return success(iSysFeedbackService
                .updateById(feedback
                        .setIsChecked(Constants.CHECKED)
                        .setCheckedBy(SecurityUtils.getUsername())
                        .setCheckedTime(LocalDateTime.now())
                        .setReply(reply)));
    }
    @GetMapping("/labels")
    public AjaxResult getLabels() {
        // 返回 SysDictData 列表（含 dictCode / dictLabel），App 端据此提交 labels:[{dictCode}]
        List<SysDictData> labels = dictTypeService.selectDictDataByType(Constants.FEEDBACK_LABEL);
        return AjaxResult.success(labels == null ? List.of() : labels);
    }
}
