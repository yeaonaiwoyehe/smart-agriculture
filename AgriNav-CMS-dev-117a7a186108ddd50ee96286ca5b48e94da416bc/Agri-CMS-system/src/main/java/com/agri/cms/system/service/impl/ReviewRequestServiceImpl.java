package com.agri.cms.system.service.impl;

import com.agri.cms.system.domain.ReviewRequest;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.mapper.ReviewRequestMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.service.DataScopeService;
import com.agri.cms.system.service.ReviewRequestService;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.common.exception.ServiceException;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 复核申请 Service 实现
 */
@Service
public class ReviewRequestServiceImpl implements ReviewRequestService {

    private static final Logger log = LoggerFactory.getLogger(ReviewRequestServiceImpl.class);

    @Resource
    private ReviewRequestMapper reviewRequestMapper;

    @Resource
    private TrajectoryInfoMapper trajectoryInfoMapper;

    @Resource
    private DataScopeService dataScopeService;

    @Override
    public List<ReviewRequest> selectList(ReviewRequest query) {
        LambdaQueryWrapper<ReviewRequest> wrapper = new LambdaQueryWrapper<>();
        if (query != null) {
            if (query.getReviewNo() != null && !query.getReviewNo().isEmpty()) {
                wrapper.like(ReviewRequest::getReviewNo, query.getReviewNo());
            }
            if (query.getPhoneNumber() != null && !query.getPhoneNumber().isEmpty()) {
                wrapper.eq(ReviewRequest::getPhoneNumber, query.getPhoneNumber());
            }
            if (query.getStatus() != null) {
                wrapper.eq(ReviewRequest::getStatus, query.getStatus());
            }
        }
        wrapper.orderByDesc(ReviewRequest::getCreateTime);
        applyDataScope(wrapper);
        return reviewRequestMapper.selectList(wrapper);
    }

    /**
     * 数据范围：全量角色不加条件；队长限本片区机手手机号；其余角色（含 finance、机手）仅本人手机号。
     */
    private void applyDataScope(LambdaQueryWrapper<ReviewRequest> wrapper) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> phones = dataScopeService.listPhonesByDept(scope.getDeptId());
            if (phones.isEmpty()) {
                wrapper.eq(ReviewRequest::getPhoneNumber, "-1");
            } else {
                wrapper.in(ReviewRequest::getPhoneNumber, phones);
            }
        } else {
            String phone = SecurityUtils.getLoginUser().getUser().getPhonenumber();
            wrapper.eq(ReviewRequest::getPhoneNumber, phone);
        }
    }

    @Override
    public ReviewRequest selectById(Long id) {
        ReviewRequest request = reviewRequestMapper.selectById(id);
        if (request != null) {
            assertCanRead(request);
        }
        return request;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submit(ReviewRequest request) {
        LoginScope scope = LoginScope.current();
        // 依据作业单回填关键信息，保证复核数据与作业单一致
        if (request.getTrajectoryInfoId() != null && !request.getTrajectoryInfoId().isEmpty()) {
            TrajectoryInfo info = trajectoryInfoMapper.selectById(request.getTrajectoryInfoId());
            if (info != null) {
                request.setPhoneNumber(info.getPhoneNumber());
                request.setPlotId(info.getPlotId());
                request.setWorkType(info.getWorkType());
                request.setSystemArea(info.getArea());
            }
        }
        // 非全量角色只能为本人提交，防止凭他人作业单号代提复核
        if (!scope.isFullScope()) {
            String currentPhone = SecurityUtils.getLoginUser().getUser().getPhonenumber();
            if (!currentPhone.equals(request.getPhoneNumber())) {
                throw new ServiceException("只能提交本人的复核申请", 403);
            }
        }
        request.setReviewNo(generateReviewNo());
        request.setStatus((short) 0);
        request.setCreateTime(LocalDateTime.now());
        reviewRequestMapper.insert(request);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void initialReview(Long id, boolean pass, String comment, String reviewer) {
        ReviewRequest request = mustGet(id);
        assertCanReview(request);
        if (request.getStatus() != 0) {
            throw new IllegalStateException("当前复核单不是待初核状态，无法初核");
        }
        request.setInitialReviewer(reviewer);
        request.setInitialComment(comment);
        request.setInitialTime(LocalDateTime.now());
        request.setUpdateTime(LocalDateTime.now());
        // 初核通过 -> 流转终审；驳回 -> 终态并通知机手
        request.setStatus(pass ? (short) 1 : (short) 2);
        reviewRequestMapper.updateById(request);
        if (!pass) {
            notifyOperator(request);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void finalReview(Long id, boolean pass, String comment, String reviewer) {
        LoginScope scope = LoginScope.current();
        if (!scope.isAdmin()) {
            throw new ServiceException("无权进行终审");
        }
        ReviewRequest request = mustGet(id);
        if (request.getStatus() != 1) {
            throw new IllegalStateException("当前复核单未通过初核，无法终审");
        }
        request.setFinalReviewer(reviewer);
        request.setFinalComment(comment);
        request.setFinalTime(LocalDateTime.now());
        request.setUpdateTime(LocalDateTime.now());
        // 终审通过/驳回均为终态，并将结果推机手
        request.setStatus(pass ? (short) 3 : (short) 4);
        reviewRequestMapper.updateById(request);
        notifyOperator(request);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyClaimedArea(Long id) {
        LoginScope scope = LoginScope.current();
        if (!scope.isAdmin()) {
            throw new ServiceException("无权采纳主张面积");
        }
        ReviewRequest request = mustGet(id);
        if (request.getStatus() == null || request.getStatus() != 3) {
            throw new IllegalStateException("只有终审通过的复核单才能采纳主张面积");
        }
        if (request.getClaimedArea() == null || request.getClaimedArea().signum() <= 0) {
            throw new IllegalStateException("该复核单未填写机手主张面积，无法采纳");
        }
        TrajectoryInfo info = trajectoryInfoMapper.selectById(request.getTrajectoryInfoId());
        if (info == null) {
            throw new IllegalStateException("对应作业单不存在，无法采纳");
        }
        // 已经是主张面积则不重复写
        if (info.getArea() != null && info.getArea().compareTo(request.getClaimedArea()) == 0) {
            return;
        }
        BigDecimal before = info.getArea();
        info.setArea(request.getClaimedArea());
        trajectoryInfoMapper.updateById(info);
        // 留痕：写复核单终审意见后缀 + 日志；不改动已生成的历史结算单
        request.setUpdateTime(LocalDateTime.now());
        reviewRequestMapper.updateById(request);
        log.info("[复核采纳] 复核单 {} 作业单 {} 面积 {} → {}（主张面积），操作人={}",
                request.getReviewNo(), request.getTrajectoryInfoId(), before,
                request.getClaimedArea(), SecurityUtils.getUsername());
    }

    private ReviewRequest mustGet(Long id) {
        ReviewRequest request = reviewRequestMapper.selectById(id);
        if (request == null) {
            throw new IllegalArgumentException("复核单不存在");
        }
        return request;
    }

    /**
     * 复核单读取所有权：全量角色放行；队长限本片区手机号；其余角色仅本人。
     */
    private void assertCanRead(ReviewRequest request) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (dataScopeService.listPhonesByDept(scope.getDeptId()).contains(request.getPhoneNumber())) {
                return;
            }
            throw new ServiceException("无权查看其他片区的复核单", 403);
        }
        String currentPhone = SecurityUtils.getLoginUser().getUser().getPhonenumber();
        if (!currentPhone.equals(request.getPhoneNumber())) {
            throw new ServiceException("无权查看该复核单", 403);
        }
    }

    /**
     * 初核管理所有权：全量角色放行；队长仅能初核本片区手机号的单；其余角色拒绝。
     */
    private void assertCanReview(ReviewRequest request) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (dataScopeService.listPhonesByDept(scope.getDeptId()).contains(request.getPhoneNumber())) {
                return;
            }
            throw new ServiceException("只能初核本片区的复核单", 403);
        }
        throw new ServiceException("无权进行初核", 403);
    }

    private void notifyOperator(ReviewRequest request) {
        reviewRequestMapper.insertNotification(
                UUID.randomUUID().toString(),
                request.getPhoneNumber(),
                String.valueOf(request.getId()));
    }

    private String generateReviewNo() {
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        int seq = ThreadLocalRandom.current().nextInt(100, 1000);
        return "FH-" + date + "-" + seq;
    }
}
