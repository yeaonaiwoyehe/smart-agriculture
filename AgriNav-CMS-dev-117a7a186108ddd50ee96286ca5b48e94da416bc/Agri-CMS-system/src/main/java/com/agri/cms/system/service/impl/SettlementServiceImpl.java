package com.agri.cms.system.service.impl;

import com.agri.cms.system.domain.PricingRule;
import com.agri.cms.system.domain.Settlement;
import com.agri.cms.system.domain.SettlementItem;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.domain.vo.SettlementExportVO;
import com.agri.cms.system.mapper.PricingRuleMapper;
import com.agri.cms.system.mapper.SettlementItemMapper;
import com.agri.cms.system.mapper.SettlementMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.agri.cms.system.service.DataScopeService;
import com.agri.cms.system.service.SettlementService;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.common.exception.ServiceException;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 结算单 Service 实现
 */
@Service
public class SettlementServiceImpl implements SettlementService {

    @Resource
    private SettlementMapper settlementMapper;
    @Resource
    private SettlementItemMapper settlementItemMapper;
    @Resource
    private TrajectoryInfoMapper trajectoryInfoMapper;
    @Resource
    private PricingRuleMapper pricingRuleMapper;
    @Resource
    private WorkDispatchMapper workDispatchMapper;
    @Resource
    private DataScopeService dataScopeService;

    @Override
    public List<Settlement> selectList(Settlement query) {
        LambdaQueryWrapper<Settlement> wrapper = new LambdaQueryWrapper<>();
        if (query != null) {
            if (query.getSettlementNo() != null && !query.getSettlementNo().isEmpty()) {
                wrapper.like(Settlement::getSettlementNo, query.getSettlementNo());
            }
            if (query.getPhoneNumber() != null && !query.getPhoneNumber().isEmpty()) {
                wrapper.eq(Settlement::getPhoneNumber, query.getPhoneNumber());
            }
            if (query.getPeriodType() != null) {
                wrapper.eq(Settlement::getPeriodType, query.getPeriodType());
            }
            if (query.getStatus() != null) {
                wrapper.eq(Settlement::getStatus, query.getStatus());
            }
        }
        wrapper.orderByDesc(Settlement::getCreateTime);
        applyDataScope(wrapper);
        return settlementMapper.selectList(wrapper);
    }

    /**
     * 数据范围：admin/company_admin/finance 全量；队长限本片区机手手机号；机手仅本人。
     */
    private void applyDataScope(LambdaQueryWrapper<Settlement> wrapper) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope() || scope.isFinance()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> phones = dataScopeService.listPhonesByDept(scope.getDeptId());
            if (phones.isEmpty()) {
                wrapper.eq(Settlement::getPhoneNumber, "-1");
            } else {
                wrapper.in(Settlement::getPhoneNumber, phones);
            }
        } else {
            String phone = SecurityUtils.getLoginUser().getUser().getPhonenumber();
            wrapper.eq(Settlement::getPhoneNumber, phone);
        }
    }

    /**
     * 详情/明细所有权：口径与列表 applyDataScope 完全一致。
     * admin/company_admin/finance 全量；队长限本片区手机号；其余角色仅本人手机号。
     */
    private void assertCanRead(Settlement settlement) {
        if (settlement == null) {
            throw new ServiceException("结算单不存在", 404);
        }
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope() || scope.isFinance()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (dataScopeService.listPhonesByDept(scope.getDeptId()).contains(settlement.getPhoneNumber())) {
                return;
            }
            throw new ServiceException("无权查看其他片区的结算单", 403);
        }
        String phone = SecurityUtils.getLoginUser().getUser().getPhonenumber();
        if (!phone.equals(settlement.getPhoneNumber())) {
            throw new ServiceException("无权查看该结算单", 403);
        }
    }

    @Override
    public Settlement selectById(Long id) {
        Settlement settlement = settlementMapper.selectById(id);
        assertCanRead(settlement);
        return settlement;
    }

    @Override
    public List<SettlementItem> selectItems(Long settlementId) {
        // 先校验结算单所有权，再返回明细，防止凭 settlementId 越权拉明细
        assertCanRead(settlementMapper.selectById(settlementId));
        LambdaQueryWrapper<SettlementItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SettlementItem::getSettlementId, settlementId)
                .orderByAsc(SettlementItem::getId);
        return settlementItemMapper.selectList(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Settlement generate(Short periodType, LocalDate periodStart, LocalDate periodEnd,
                               String phoneNumber, String username) {
        assertSettlementWritable();
        if (periodStart == null || periodEnd == null || periodEnd.isBefore(periodStart)) {
            throw new IllegalArgumentException("结算周期不合法");
        }
        // 防止同一机手、同一周期重复生成
        LambdaQueryWrapper<Settlement> dup = new LambdaQueryWrapper<>();
        dup.eq(Settlement::getPhoneNumber, phoneNumber)
                .eq(Settlement::getPeriodStart, periodStart)
                .eq(Settlement::getPeriodEnd, periodEnd);
        if (settlementMapper.selectCount(dup) > 0) {
            throw new IllegalStateException("该机手在该周期已存在结算单，请勿重复生成");
        }

        // 取周期内该机手已完成的作业单（A-12 状态语义：status=1 已完成，只有完成态才能结算）
        LambdaQueryWrapper<TrajectoryInfo> tw = new LambdaQueryWrapper<>();
        tw.eq(TrajectoryInfo::getPhoneNumber, phoneNumber)
                .eq(TrajectoryInfo::getStatus, (short) 1)
                .ge(TrajectoryInfo::getStartTime, periodStart.atStartOfDay())
                .le(TrajectoryInfo::getStartTime, periodEnd.atTime(23, 59, 59))
                .orderByAsc(TrajectoryInfo::getStartTime);
        List<TrajectoryInfo> workList = trajectoryInfoMapper.selectList(tw);
        if (workList.isEmpty()) {
            throw new IllegalStateException("该周期内没有可结算的作业单");
        }

        Settlement settlement = new Settlement();
        settlement.setSettlementNo(generateSettlementNo());
        settlement.setPeriodType(periodType);
        settlement.setPeriodStart(periodStart);
        settlement.setPeriodEnd(periodEnd);
        settlement.setPhoneNumber(phoneNumber);
        settlement.setStatus((short) 0);
        settlement.setCreateBy(username);
        settlement.setCreateTime(LocalDateTime.now());

        BigDecimal totalArea = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        int billed = 0;

        // 先插入结算单，拿到雪花ID
        settlementMapper.insert(settlement);

        for (TrajectoryInfo info : workList) {
            BigDecimal area = info.getArea() == null ? BigDecimal.ZERO : info.getArea();
            // 0 面积（未归档/无有效轨迹/空跑）不生成明细：结算金额为 0 的行只会污染结算单
            if (area.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            // 单价口径：优先用派单约定的单价（议价），无派单或派单未填单价时才回落到价格规则
            BigDecimal unitPrice = resolveDispatchUnitPrice(info);
            if (unitPrice == null) {
                unitPrice = resolveUnitPrice(info.getWorkType(), area);
            }
            if (unitPrice == null) {
                throw new IllegalStateException("作业类型 " + info.getWorkType() + " 未配置启用单价，无法结算");
            }
            BigDecimal amount = area.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);

            SettlementItem item = new SettlementItem();
            item.setSettlementId(settlement.getId());
            item.setTrajectoryInfoId(info.getTrajectoryInfoId());
            item.setPlotId(info.getPlotId());
            item.setWorkType(info.getWorkType());
            item.setArea(area);
            item.setUnitPrice(unitPrice);
            item.setAmount(amount);
            item.setCreateTime(LocalDateTime.now());
            settlementItemMapper.insert(item);

            totalArea = totalArea.add(area);
            totalAmount = totalAmount.add(amount);
            billed++;
        }

        if (billed == 0) {
            throw new IllegalStateException("该周期内的作业单均无有效核算面积，无法结算");
        }

        settlement.setTotalArea(totalArea);
        settlement.setTotalAmount(totalAmount.setScale(2, RoundingMode.HALF_UP));
        settlementMapper.updateById(settlement);
        return settlement;
    }

    @Override
    public void updateStatus(Long id, Short status) {
        assertSettlementWritable();
        Settlement settlement = settlementMapper.selectById(id);
        if (settlement == null) {
            throw new IllegalArgumentException("结算单不存在");
        }
        settlement.setStatus(status);
        settlement.setUpdateTime(LocalDateTime.now());
        settlementMapper.updateById(settlement);
    }

    @Override
    public List<SettlementExportVO> buildExportData(Long settlementId) {
        assertSettlementWritable();
        return settlementItemMapper.selectExportData(settlementId);
    }

    /**
     * 结算写操作仅超管与财务可执行。
     * 注意区分两个维度：isFullScope（含 company_admin）只决定数据"可见范围"，
     * 而结算生成/确认/支付/导出属于财务专属"业务操作"，company_admin、team_leader 均不放行。
     */
    private void assertSettlementWritable() {
        LoginScope scope = LoginScope.current();
        if (!scope.isAdmin() && !scope.isFinance()) {
            throw new ServiceException("无权进行结算操作", 403);
        }
    }

    /**
     * 取该作业单对应派单约定的单价：按 farm_work_id 找已接单/已完成的派单，
     * 派单价为空时返回 null，由价格规则兜底。
     */
    private BigDecimal resolveDispatchUnitPrice(TrajectoryInfo info) {
        if (info.getFarmWorkId() == null || info.getFarmWorkId().isBlank()) {
            return null;
        }
        LambdaQueryWrapper<WorkDispatch> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WorkDispatch::getFarmWorkId, info.getFarmWorkId())
                .in(WorkDispatch::getStatus,
                        List.of(WorkDispatch.STATUS_ACCEPTED, WorkDispatch.STATUS_COMPLETED))
                .isNotNull(WorkDispatch::getUnitPrice)
                .orderByDesc(WorkDispatch::getDispatchTime)
                .last("limit 1");
        WorkDispatch dispatch = workDispatchMapper.selectOne(wrapper);
        return dispatch == null ? null : dispatch.getUnitPrice();
    }

    /**
     * 按作业类型与面积匹配启用单价：支持阶梯，取满足条件中 min_area 最大（最具体）的规则
     */
    private BigDecimal resolveUnitPrice(String workType, BigDecimal area) {
        Long wt = Long.valueOf(workType);
        LambdaQueryWrapper<PricingRule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(PricingRule::getWorkType, wt)
                .eq(PricingRule::getStatus, (short) 0)
                .orderByAsc(PricingRule::getMinArea);
        List<PricingRule> rules = pricingRuleMapper.selectList(wrapper);
        BigDecimal matched = null;
        for (PricingRule rule : rules) {
            BigDecimal minArea = rule.getMinArea() == null ? BigDecimal.ZERO : rule.getMinArea();
            boolean geMin = area.compareTo(minArea) >= 0;
            boolean leMax = rule.getMaxArea() == null || area.compareTo(rule.getMaxArea()) <= 0;
            if (geMin && leMax) {
                matched = rule.getUnitPrice();
            }
        }
        return matched;
    }

    private String generateSettlementNo() {
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        int seq = ThreadLocalRandom.current().nextInt(100, 1000);
        return "ST-" + date + "-" + seq;
    }
}
