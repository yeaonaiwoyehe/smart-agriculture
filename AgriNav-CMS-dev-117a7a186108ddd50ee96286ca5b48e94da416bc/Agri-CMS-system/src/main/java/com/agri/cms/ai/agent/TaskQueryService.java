package com.agri.cms.ai.agent;

import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.system.domain.*;
import com.agri.cms.system.mapper.*;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 任务查询服务（A-11，AG-01 任务助手）。
 *
 * 负责把农活（farm_work）连同地块、作业类型、单价规则、认领状态与距离，
 * 组装成农机手视角的任务卡片，并按"可认领 / 我的任务"分组。
 *
 * 数据原则：所有字段均来自真实业务表；单价无规则、定位缺失时对应字段留空，
 * 由上层明确标注，绝不臆造。
 *
 * @author agrinav
 */
@Service
public class TaskQueryService {

    private static final Logger log = LoggerFactory.getLogger(TaskQueryService.class);

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 农活类型（work_type 表 2001-2008）到单价规则类型（work 表 4001-4006）的语义映射。
     * 2007 无人机飞防、2008 粮食转运暂无单价规则，不在此表中。
     */
    private static final Map<Long, Long> WORK_TYPE_TO_PRICING_TYPE = Map.of(
            2001L, 4001L,
            2002L, 4002L,
            2003L, 4003L,
            2004L, 4004L,
            2005L, 4005L,
            2006L, 4006L
    );

    private final FarmWorkInfoMapper farmWorkMapper;
    private final FarmWorkLandPlotMapper workLandPlotMapper;
    private final FarmWorkTypeMapper workTypeRelMapper;
    private final LandPlotMapper landPlotMapper;
    private final WorkTypeMapper workTypeMapper;
    private final PricingRuleMapper pricingRuleMapper;
    private final AgentTaskClaimMapper claimMapper;
    private final WorkDispatchMapper workDispatchMapper;
    /**
     * 作业类型名称翻译：同一套 ID 既可能是 work_type（2001~2008），也可能是
     * work 表（4001~4006 耕地/旋耕/…）。只查第一张表会导致 4002 这类 ID 名称为 null。
     */
    private final com.agri.cms.system.service.WorkTypeService workTypeService;

    public TaskQueryService(FarmWorkInfoMapper farmWorkMapper,
                            FarmWorkLandPlotMapper workLandPlotMapper,
                            FarmWorkTypeMapper workTypeRelMapper,
                            LandPlotMapper landPlotMapper,
                            WorkTypeMapper workTypeMapper,
                            PricingRuleMapper pricingRuleMapper,
                            AgentTaskClaimMapper claimMapper,
                            WorkDispatchMapper workDispatchMapper,
                            com.agri.cms.system.service.WorkTypeService workTypeService) {
        this.farmWorkMapper = farmWorkMapper;
        this.workLandPlotMapper = workLandPlotMapper;
        this.workTypeRelMapper = workTypeRelMapper;
        this.landPlotMapper = landPlotMapper;
        this.workTypeMapper = workTypeMapper;
        this.pricingRuleMapper = pricingRuleMapper;
        this.claimMapper = claimMapper;
        this.workDispatchMapper = workDispatchMapper;
        this.workTypeService = workTypeService;
    }

    /**
     * 农活类型映射为作业/单价类型（4001-4006）。
     * 任务表单直接存 work 表 ID（4001~4006）时原样返回；work_type（2001~2006）走映射表。
     * 2007 无人机飞防、2008 粮食转运暂无映射，返回 null。
     */
    public Long pricingTypeOf(Long workTypeId) {
        if (workTypeId == null) {
            return null;
        }
        Long mapped = WORK_TYPE_TO_PRICING_TYPE.get(workTypeId);
        if (mapped != null) {
            return mapped;
        }
        // 已经是 work 表 ID（任务表单来源），本身就是计价 ID
        return workTypeId >= 4001 && workTypeId <= 4006 ? workTypeId : null;
    }

    /**
     * 查询当前可认领任务与我的任务。
     *
     * @param currentUserId 当前登录用户 ID（字符串形式）
     * @param longitude     可选，农机手当前经度
     * @param latitude      可选，农机手当前纬度
     * @return 分组后的任务卡片
     */
    public TaskQueryResult queryTasks(String currentUserId, Double longitude, Double latitude) {
        boolean hasLocation = longitude != null && latitude != null;
        log.info("[A-11] queryTasks 入口 currentUserId={}", currentUserId);

        // 1. 查所有"可认领"状态的农活（status=0）
        List<FarmWork> farmWorks = farmWorkMapper.selectList(
                new LambdaQueryWrapper<FarmWork>()
                        .eq(FarmWork::getStatus, Constants.AVAILABLE)
                        .orderByDesc(FarmWork::getCreateTime));

        // 1.5 额外查当前用户已认领、且尚未完成的农活。
        // 认领记录（agent_task_claim）在完工后仍是 CLAIMED，若按认领记录无条件取，
        // 已完成(3)/已下架(1)/已截止(4)的任务会继续出现在「我的任务」里，
        // 导致问「今天有什么任务」时把已经干完的活也返回。
        List<FarmWork> myClaimedWorks = new ArrayList<>();
        if (currentUserId != null) {
            List<AgentTaskClaim> myClaims = claimMapper.selectList(
                    new LambdaQueryWrapper<AgentTaskClaim>()
                            .eq(AgentTaskClaim::getUserId, currentUserId)
                            .eq(AgentTaskClaim::getStatus, ClaimStatus.CLAIMED.code()));
            log.info("[A-11] currentUserId={}, myClaims.size()={}", currentUserId, myClaims.size());
            if (!myClaims.isEmpty()) {
                List<String> claimedWorkIds = myClaims.stream().map(AgentTaskClaim::getFarmWorkId).toList();
                myClaimedWorks = farmWorkMapper.selectList(
                        new LambdaQueryWrapper<FarmWork>()
                                .in(FarmWork::getId, claimedWorkIds)
                                .eq(FarmWork::getStatus, Constants.AVAILABLE));
                log.info("[A-11] myClaimedWorks.size()={}", myClaimedWorks.size());
            }
        }

        // 合并：可认领的 + 我已认领的（去重）
        Set<String> existingIds = farmWorks.stream().map(FarmWork::getId).collect(Collectors.toSet());
        for (FarmWork w : myClaimedWorks) {
            if (!existingIds.contains(w.getId())) {
                farmWorks.add(w);
                existingIds.add(w.getId());
            }
        }

        if (farmWorks.isEmpty()) {
            log.info("[A-11] 当前没有可认领状态的农活");
            return new TaskQueryResult(List.of(), List.of(), hasLocation, 0);
        }

        List<String> workIds = farmWorks.stream().map(FarmWork::getId).toList();

        // 2. 农活 -> 地块
        Map<String, Long> workToLand = workLandPlotMapper.selectList(
                        new LambdaQueryWrapper<FarmWorkLandPlot>().in(FarmWorkLandPlot::getFarmWorkId, workIds))
                .stream()
                .collect(Collectors.toMap(FarmWorkLandPlot::getFarmWorkId, FarmWorkLandPlot::getLandPlotId, (a, b) -> a));

        // 3. 农活 -> 作业类型（2001-2008）
        Map<String, Long> workToType = workTypeRelMapper.selectList(
                        new LambdaQueryWrapper<FarmWorkType>().in(FarmWorkType::getFarmWorkId, workIds))
                .stream()
                .collect(Collectors.toMap(FarmWorkType::getFarmWorkId, FarmWorkType::getWorkTypeId, (a, b) -> a));

        // 4. 地块详情
        Set<Long> landIds = new HashSet<>(workToLand.values());
        Map<Long, LandPlot> landMap = landIds.isEmpty()
                ? Map.of()
                : landPlotMapper.selectBatchIds(landIds).stream()
                .collect(Collectors.toMap(LandPlot::getId, Function.identity(), (a, b) -> a));

        // 5. 作业类型名称（work_type 2001-2008）
        Set<Long> typeIds = new HashSet<>(workToType.values());
        Map<Long, WorkType> typeMap = typeIds.isEmpty()
                ? Map.of()
                : workTypeMapper.selectBatchIds(typeIds).stream()
                .collect(Collectors.toMap(WorkType::getId, Function.identity(), (a, b) -> a));

        // 6. 启用中的单价规则，按其 work_type（4001-4006）索引
        Map<Long, PricingRule> pricingMap = pricingRuleMapper.selectList(
                        new LambdaQueryWrapper<PricingRule>().eq(PricingRule::getStatus, (short) 0))
                .stream()
                .filter(pr -> pr.getWorkType() != null)
                .collect(Collectors.toMap(PricingRule::getWorkType, Function.identity(), (a, b) -> a));

        // 7. 已生效的认领记录（CLAIMED），按农活 ID 索引
        Map<String, AgentTaskClaim> claimMap = claimMapper.selectList(
                        new LambdaQueryWrapper<AgentTaskClaim>()
                                .in(AgentTaskClaim::getFarmWorkId, workIds)
                                .eq(AgentTaskClaim::getStatus, ClaimStatus.CLAIMED.code()))
                .stream()
                .collect(Collectors.toMap(AgentTaskClaim::getFarmWorkId, Function.identity(), (a, b) -> a));

        // 8. 我名下已接单/已完成的派单：单价以派单价为准（结算也是按这个价），
        //    不能再回落到 pricing_rule 的规则价，否则机手看到的钱和结算单对不上。
        //    已完成也保留：结算已经按这个价付过款，卡片显示规则价同样是错的。
        Map<String, WorkDispatch> myDispatchMap = currentUserId == null
                ? Map.of()
                : workDispatchMapper.selectList(
                        new LambdaQueryWrapper<WorkDispatch>()
                                .eq(WorkDispatch::getAssigneeId, currentUserId)
                                .in(WorkDispatch::getStatus,
                                        List.of(WorkDispatch.STATUS_ACCEPTED, WorkDispatch.STATUS_COMPLETED)))
                .stream()
                .collect(Collectors.toMap(WorkDispatch::getFarmWorkId, Function.identity(), (a, b) -> a));

        // 8.1 已被有效派单占用的农活：不再作为「可认领」开放，避免机手绕过派单自己认领，
        //    也避免同一张农活在列表里出现两个价格（规则价 vs 派单价）
        Set<String> dispatchedWorkIds = workDispatchMapper.selectList(
                        new LambdaQueryWrapper<WorkDispatch>()
                                .in(WorkDispatch::getFarmWorkId, workIds)
                                .in(WorkDispatch::getStatus,
                                        List.of(WorkDispatch.STATUS_DISPATCHED, WorkDispatch.STATUS_ACCEPTED)))
                .stream()
                .map(WorkDispatch::getFarmWorkId)
                .collect(Collectors.toSet());

        // 9. 逐张组装卡片
        List<TaskCard> available = new ArrayList<>();
        List<TaskCard> myTasks = new ArrayList<>();

        for (FarmWork work : farmWorks) {
            Long landId = workToLand.get(work.getId());
            LandPlot plot = landId == null ? null : landMap.get(landId);
            Long typeId = workToType.get(work.getId());
            WorkType workType = typeId == null ? null : typeMap.get(typeId);
            AgentTaskClaim claim = claimMap.get(work.getId());

            // 单价：农活类型 -> 单价规则类型 -> 单价
            // 用 pricingTypeOf 而不是直接查映射表：任务表单存的就是 4001~4006，直查映射表会漏成 null
            BigDecimal unitPrice = null;
            Long pricingType = pricingTypeOf(typeId);
            if (pricingType != null) {
                PricingRule rule = pricingMap.get(pricingType);
                if (rule != null) {
                    unitPrice = rule.getUnitPrice();
                }
            }

            // 预估金额 = 单价 × 本次作业亩数
            BigDecimal estimated = null;
            if (unitPrice != null && work.getArea() != null) {
                estimated = unitPrice.multiply(work.getArea()).setScale(2, RoundingMode.HALF_UP);
            }

            // 我名下已有派单的，按派单价覆盖规则价（结算就是这么算的）
            WorkDispatch myDispatch = myDispatchMap.get(work.getId());
            if (myDispatch != null && myDispatch.getUnitPrice() != null) {
                unitPrice = myDispatch.getUnitPrice();
                estimated = work.getArea() == null
                        ? null
                        : unitPrice.multiply(work.getArea()).setScale(2, RoundingMode.HALF_UP);
            }

            // 距离：需要定位 + 地块中心
            Double distance = null;
            if (hasLocation && plot != null && plot.getCenterPoint() != null) {
                distance = GeoUtils.haversineMeters(
                        longitude, latitude,
                        plot.getCenterPoint().getX(), plot.getCenterPoint().getY());
            }

            Double lng = null;
            Double lat = null;
            if (plot != null && plot.getCenterPoint() != null) {
                lng = plot.getCenterPoint().getX();
                lat = plot.getCenterPoint().getY();
            }

            boolean claimed = claim != null;
            boolean claimedByMe = claimed && currentUserId != null
                    && currentUserId.equals(String.valueOf(claim.getUserId()));

            TaskCard card = new TaskCard(
                    work.getId(),
                    work.getName(),
                    typeId,
                    workType == null ? workTypeService.getNameById(typeId) : workType.getWorkName(),
                    landId,
                    plot == null ? null : plot.getLandName(),
                    plot == null ? null : plot.getAddress(),
                    work.getArea(),
                    unitPrice,
                    estimated,
                    distance,
                    lng,
                    lat,
                    work.getEndTime() == null ? null : work.getEndTime().format(FMT),
                    work.getPhoneNumber(),
                    claimed,
                    claimedByMe,
                    claimedByMe ? claim.getReceiptNo() : null
            );

            if (claimedByMe) {
                myTasks.add(card);
            } else if (!claimed && !dispatchedWorkIds.contains(work.getId())) {
                available.add(card);
            }
            // 被他人认领的卡片不在当前用户的两组中展示
        }

        // 可认领任务按距离排序（有定位时），方便就近选择
        if (hasLocation) {
            available.sort(Comparator.comparing(c -> c.distanceMeters() == null
                    ? Double.MAX_VALUE : c.distanceMeters()));
        }

        // 9. 额外查询 work_dispatch 表里当前用户"已接收/进行中"的派单（首页"当前作业"数据源）
        // 首页和 AI 之前是两套数据体系，导致 AI 说"没有认领任务"但首页明明显示有已接收的任务
        if (currentUserId != null) {
            // 只把「已接单但还没进任务列表」的派单补进来；已完成的派单不再当成待办任务
            List<WorkDispatch> acceptedDispatches = myDispatchMap.values().stream()
                    .filter(dispatch -> WorkDispatch.STATUS_ACCEPTED.equals(dispatch.getStatus()))
                    .sorted(Comparator.comparing(WorkDispatch::getDispatchTime,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();

            for (WorkDispatch dispatch : acceptedDispatches) {
                // 避免重复：如果 farm_work 里已经查到了这个任务，就不再添加
                boolean alreadyExists = myTasks.stream()
                        .anyMatch(c -> c.farmWorkId().equals(dispatch.getFarmWorkId()));
                if (alreadyExists) continue;

                // 从 farm_work 表里补充完整信息（如果存在）
                FarmWork work = farmWorkMapper.selectById(dispatch.getFarmWorkId());
                Long landId = dispatch.getPlotId();
                LandPlot plot = landId == null ? null : landPlotMapper.selectById(landId);

                Double lng = null;
                Double lat = null;
                if (plot != null && plot.getCenterPoint() != null) {
                    lng = plot.getCenterPoint().getX();
                    lat = plot.getCenterPoint().getY();
                }

                Double distance = null;
                if (hasLocation && plot != null && plot.getCenterPoint() != null) {
                    distance = GeoUtils.haversineMeters(
                            longitude, latitude,
                            plot.getCenterPoint().getX(), plot.getCenterPoint().getY());
                }

                // 派单上谈好的单价优先于规则价：结算也是按这个价，卡片必须一致
                BigDecimal dispatchPrice = dispatch.getUnitPrice();
                BigDecimal dispatchEstimated = null;
                if (dispatchPrice != null && work != null && work.getArea() != null) {
                    dispatchEstimated = dispatchPrice.multiply(work.getArea()).setScale(2, RoundingMode.HALF_UP);
                }
                Long dispatchTypeId = null;
                if (dispatch.getWorkType() != null) {
                    try {
                        dispatchTypeId = Long.parseLong(dispatch.getWorkType().trim());
                    } catch (NumberFormatException ignore) {
                        // work_type 非数字时按无类型处理，不阻断任务卡片
                    }
                }

                TaskCard card = new TaskCard(
                        dispatch.getFarmWorkId(),
                        dispatch.getFarmWorkName(),
                        dispatchTypeId,
                        workTypeService.getNameById(dispatchTypeId),
                        landId,
                        plot == null ? null : plot.getLandName(),
                        plot == null ? null : plot.getAddress(),
                        work == null ? null : work.getArea(),
                        dispatchPrice,
                        dispatchEstimated,
                        distance,
                        lng,
                        lat,
                        dispatch.getDeadline() == null ? null : dispatch.getDeadline().format(FMT),
                        work == null ? null : work.getPhoneNumber(),
                        true,   // claimed = true（已接收）
                        true,   // claimedByMe = true
                        dispatch.getDispatchNo()
                );
                myTasks.add(card);
            }
        }

        int total = available.size() + myTasks.size();
        log.info("[A-11] 组装任务卡片完成：可认领 {} 张，我的任务 {} 张，定位={}",
                available.size(), myTasks.size(), hasLocation);
        return new TaskQueryResult(available, myTasks, hasLocation, total);
    }

    /**
     * 认领状态常量（与 agent_task_claim.status 对应）。
     */
    public enum ClaimStatus {
        CLAIMED("CLAIMED"),
        CANCELLED("CANCELLED");

        private final String code;

        ClaimStatus(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
