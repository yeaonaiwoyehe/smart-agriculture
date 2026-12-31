package com.agri.cms.ai.agent;

import com.agri.cms.ai.agent.mapper.AgentAlertMapper;
import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.system.domain.AgriculturalMachinery;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.FarmWorkType;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.PricingRule;
import com.agri.cms.system.domain.ReviewRequest;
import com.agri.cms.system.domain.Settlement;
import com.agri.cms.system.domain.SysNotice;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.mapper.AgriculturalMachineryInfoMapper;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.FarmWorkTypeMapper;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.PricingRuleMapper;
import com.agri.cms.system.mapper.ReviewRequestMapper;
import com.agri.cms.system.mapper.SettlementMapper;
import com.agri.cms.system.mapper.SysDeptMapper;
import com.agri.cms.system.mapper.SysNoticeMapper;
import com.agri.cms.system.mapper.SysRoleMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 通用业务查询工具（管理端，读操作）。
 *
 * 覆盖各业务模块的「查」：地块、农活、农机、单价规则、派单、结算、复核、公告、
 * 机手、系统用户、作业单、异常上报。支持按 id 精确查、关键字模糊查、状态过滤与条数限制。
 *
 * @author agrinav
 */
@Component
public class QueryRecordsTool implements AgentTool {

    private static final int DEFAULT_LIMIT = 5;
    private static final int MAX_LIMIT = 20;

    private final ObjectMapper objectMapper;
    private final LandPlotMapper landPlotMapper;
    private final FarmWorkInfoMapper farmWorkMapper;
    private final AgriculturalMachineryInfoMapper machineryMapper;
    private final PricingRuleMapper pricingRuleMapper;
    private final WorkDispatchMapper dispatchMapper;
    private final SettlementMapper settlementMapper;
    private final ReviewRequestMapper reviewMapper;
    private final TrajectoryInfoMapper trajectoryInfoMapper;
    private final SysNoticeMapper noticeMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final AgentAlertMapper alertMapper;
    private final FarmWorkLandPlotMapper farmWorkLandPlotMapper;
    private final FarmWorkTypeMapper farmWorkTypeMapper;
    private final FieldWorkMapper fieldWorkMapper;
    private final AgentTaskClaimMapper claimMapper;

    public QueryRecordsTool(ObjectMapper objectMapper,
                            LandPlotMapper landPlotMapper,
                            FarmWorkInfoMapper farmWorkMapper,
                            AgriculturalMachineryInfoMapper machineryMapper,
                            PricingRuleMapper pricingRuleMapper,
                            WorkDispatchMapper dispatchMapper,
                            SettlementMapper settlementMapper,
                            ReviewRequestMapper reviewMapper,
                            TrajectoryInfoMapper trajectoryInfoMapper,
                            SysNoticeMapper noticeMapper,
                            SysUserMapper userMapper,
                            SysRoleMapper roleMapper,
                            SysDeptMapper deptMapper,
                            AgentAlertMapper alertMapper,
                            FarmWorkLandPlotMapper farmWorkLandPlotMapper,
                            FarmWorkTypeMapper farmWorkTypeMapper,
                            FieldWorkMapper fieldWorkMapper,
                            AgentTaskClaimMapper claimMapper) {
        this.objectMapper = objectMapper;
        this.landPlotMapper = landPlotMapper;
        this.farmWorkMapper = farmWorkMapper;
        this.machineryMapper = machineryMapper;
        this.pricingRuleMapper = pricingRuleMapper;
        this.dispatchMapper = dispatchMapper;
        this.settlementMapper = settlementMapper;
        this.reviewMapper = reviewMapper;
        this.trajectoryInfoMapper = trajectoryInfoMapper;
        this.noticeMapper = noticeMapper;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.deptMapper = deptMapper;
        this.alertMapper = alertMapper;
        this.farmWorkLandPlotMapper = farmWorkLandPlotMapper;
        this.farmWorkTypeMapper = farmWorkTypeMapper;
        this.fieldWorkMapper = fieldWorkMapper;
        this.claimMapper = claimMapper;
    }

    @Override
    public String name() {
        return "query_records";
    }

    @Override
    public String description() {
        return "查询/列举业务记录（管理端，只读）。entity 支持：land_plot(地块)、farm_work(农活/作业需求)、"
                + "agricultural_machinery(农机)、pricing_rule(单价规则)、dispatch(派单)、settlement(结算单)、"
                + "review_request(复核申请)、notice(通知公告)、operator(机手)、user(系统用户)、"
                + "work_order(作业单)、alert(异常上报)。"
                + "可用 id 精确查单条，keyword 模糊查名称/手机号/编号，status 过滤状态，limit 控制条数（默认5，最多20）。"
                + "农活状态：待派单（尚未派单）、进行中（已派单）、已截止、已下架、已完成；待派单会排除已被有效派单或机手认领的任务。"
                + "用户想查、列出、看看某类数据时调用。";
    }

    @Override
    public List<String> requiredParams() {
        return List.of("entity");
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = objectMapper.createObjectNode();

        ObjectNode entity = objectMapper.createObjectNode();
        entity.put("type", "string");
        entity.put("description", "实体：land_plot/farm_work/agricultural_machinery/pricing_rule/dispatch/settlement/review_request/notice/operator/user/work_order/alert");
        properties.set("entity", entity);

        ObjectNode keyword = objectMapper.createObjectNode();
        keyword.put("type", "string");
        keyword.put("description", "关键字（名称/手机号/编号等，可选）");
        properties.set("keyword", keyword);

        ObjectNode status = objectMapper.createObjectNode();
        status.put("type", "string");
        status.put("description", "状态过滤（可选，数字或状态名；农活可用 待派单/进行中/已截止/已下架/已完成，派单可用 ACCEPTED/COMPLETED 等）");
        properties.set("status", status);

        ObjectNode id = objectMapper.createObjectNode();
        id.put("type", "string");
        id.put("description", "记录 ID（可选，精确查询某一条）");
        properties.set("id", id);

        ObjectNode limit = objectMapper.createObjectNode();
        limit.put("type", "integer");
        limit.put("description", "最多返回多少条（默认5，最多20）");
        properties.set("limit", limit);

        schema.set("properties", properties);
        ObjectNode required = objectMapper.createObjectNode();
        schema.set("required", objectMapper.createArrayNode().add("entity"));
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return false;
    }

    @Override
    public boolean isAdminOnly() {
        return true;
    }

    @Override
    public List<String> sides() {
        return List.of(AiSideContext.ADMIN);
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String entity = normalizeEntity(ToolArgs.toText(ToolArgs.get(arguments, "entity")));
        String keyword = blankToNull(ToolArgs.toText(ToolArgs.get(arguments, "keyword")));
        String status = blankToNull(ToolArgs.toText(ToolArgs.get(arguments, "status")));
        String id = blankToNull(ToolArgs.toText(ToolArgs.get(arguments, "id")));
        Integer limitRaw = ToolArgs.toInt(ToolArgs.get(arguments, "limit"));
        int limit = limitRaw == null || limitRaw <= 0 ? DEFAULT_LIMIT : Math.min(limitRaw, MAX_LIMIT);
        try {
            List<Map<String, Object>> rows = switch (entity) {
                case "land_plot" -> queryLandPlots(keyword, status, id, limit);
                case "farm_work" -> queryFarmWorks(keyword, status, id, limit);
                case "agricultural_machinery" -> queryMachinery(keyword, status, id, limit);
                case "pricing_rule" -> queryPricingRules(keyword, status, id, limit);
                case "dispatch" -> queryDispatches(keyword, status, id, limit);
                case "settlement" -> querySettlements(keyword, status, id, limit);
                case "review_request" -> queryReviews(keyword, status, id, limit);
                case "notice" -> queryNotices(keyword, status, id, limit);
                case "operator" -> queryUsers(keyword, true, limit);
                case "user" -> queryUsers(keyword, false, limit);
                case "work_order" -> queryWorkOrders(keyword, status, id, limit);
                case "alert" -> queryAlerts(keyword, status, id, limit);
                default -> throw new IllegalArgumentException("不支持的查询对象「" + entity
                        + "」。支持：地块 land_plot、农活 farm_work、农机 agricultural_machinery、单价规则 pricing_rule、"
                        + "派单 dispatch、结算 settlement、复核 review_request、公告 notice、机手 operator、用户 user、"
                        + "作业单 work_order、异常上报 alert。");
            };
            return ToolResult.ok("查询到 " + rows.size() + " 条 " + entity + " 记录：\n"
                    + objectMapper.writeValueAsString(rows));
        } catch (IllegalArgumentException e) {
            return ToolResult.fail(e.getMessage());
        } catch (Exception e) {
            return ToolResult.fail("查询失败：" + (e.getMessage() == null ? "系统异常" : e.getMessage()));
        }
    }

    @Override
    public boolean usesRawResult() {
        return false;
    }

    /* ==================== 各实体查询 ==================== */

    private List<Map<String, Object>> queryLandPlots(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<LandPlot> w = new LambdaQueryWrapper<>();
        w.eq(LandPlot::getIsDeleted, 0);
        Long pid = parseLong(id);
        if (pid != null) {
            w.eq(LandPlot::getId, pid);
        }
        if (keyword != null) {
            w.and(q -> q.like(LandPlot::getLandName, keyword).or().like(LandPlot::getAddress, keyword));
        }
        Integer st = parseInt(status);
        if (st != null) {
            w.eq(LandPlot::getIsDeleted, st);
        }
        w.orderByDesc(LandPlot::getCreateTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (LandPlot p : landPlotMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", str(p.getId()));
            m.put("landName", p.getLandName());
            m.put("landType", p.getLandType());
            m.put("landArea", p.getLandArea());
            m.put("address", p.getAddress());
            m.put("deptId", p.getDeptId());
            m.put("deptName", deptName(p.getDeptId()));
            m.put("ownerName", p.getOwnerName());
            m.put("ownerPhone", p.getOwnerPhone());
            m.put("createBy", p.getCreateBy());
            m.put("createTime", str(p.getCreateTime()));
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> queryFarmWorks(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<FarmWork> w = new LambdaQueryWrapper<>();
        if (id != null) {
            w.eq(FarmWork::getId, id);
        }
        if (keyword != null) {
            w.and(q -> q.like(FarmWork::getName, keyword).or().like(FarmWork::getPhoneNumber, keyword));
        }
        Integer st = parseInt(status);
        boolean pendingOnly = st != null && st == 0;
        boolean assignedOnly = false;
        if (st == null && status != null && !status.isBlank()) {
            String t = status.trim();
            if (t.contains("待派") || t.contains("可接") || t.contains("未派")) {
                st = 0;
                pendingOnly = true;
            } else if (t.contains("已派") || t.contains("进行") || t.contains("作业中")) {
                st = 0;
                pendingOnly = false;
                assignedOnly = true;
            } else if (t.contains("完成")) {
                st = 3;
            } else if (t.contains("截止") || t.contains("过期")) {
                st = 4;
            } else if (t.contains("下架") || t.contains("结束")) {
                st = 1;
            }
        }
        if (st != null) {
            w.eq(FarmWork::getStatus, st);
        }
        w.orderByDesc(FarmWork::getCreateTime);
        List<FarmWork> farmWorks = farmWorkMapper.selectList(w);

        List<String> workIds = new ArrayList<>();
        for (FarmWork f : farmWorks) {
            workIds.add(f.getId());
        }
        // 派单后直接生效，farm_work.status 仍可能是 0；必须结合有效派单/认领记录
        // 判断真实作业状态，否则已派给机手的农活会被误报为「待派单」。
        Map<String, WorkDispatch> activeDispatches = new LinkedHashMap<>();
        Map<String, AgentTaskClaim> claims = new LinkedHashMap<>();
        if (!workIds.isEmpty()) {
            List<WorkDispatch> dispatches = dispatchMapper.selectList(new LambdaQueryWrapper<WorkDispatch>()
                    .in(WorkDispatch::getFarmWorkId, workIds)
                    .in(WorkDispatch::getStatus, List.of(WorkDispatch.STATUS_DISPATCHED, WorkDispatch.STATUS_ACCEPTED))
                    .orderByDesc(WorkDispatch::getDispatchTime));
            for (WorkDispatch d : dispatches) {
                activeDispatches.putIfAbsent(d.getFarmWorkId(), d);
            }
            List<AgentTaskClaim> claimRows = claimMapper.selectList(new LambdaQueryWrapper<AgentTaskClaim>()
                    .in(AgentTaskClaim::getFarmWorkId, workIds)
                    .eq(AgentTaskClaim::getStatus, "CLAIMED"));
            for (AgentTaskClaim c : claimRows) {
                claims.putIfAbsent(c.getFarmWorkId(), c);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (FarmWork f : farmWorks) {
            boolean openStatus = f.getStatus() != null && f.getStatus() == 0;
            WorkDispatch active = activeDispatches.get(f.getId());
            boolean claimed = openStatus && claims.containsKey(f.getId());
            boolean assigned = openStatus && (active != null || claimed);
            if (pendingOnly && assigned) {
                continue;
            }
            if (assignedOnly && !assigned) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", f.getId());
            m.put("name", f.getName());
            m.put("area", f.getArea());
            m.put("status", f.getStatus());
            m.put("statusText", assigned ? "进行中" : farmWorkStatus(f.getStatus()));
            if (active != null) {
                m.put("dispatchNo", active.getDispatchNo());
                m.put("dispatchStatus", dispatchStatus(active.getStatus()));
                m.put("assigneeName", active.getAssigneeNick() != null && !active.getAssigneeNick().isBlank()
                        ? active.getAssigneeNick() : active.getAssigneeName());
                m.put("dispatchDeadline", str(active.getDeadline()));
            } else if (claimed) {
                AgentTaskClaim c = claims.get(f.getId());
                m.put("assigneeName", c.getNickName() != null && !c.getNickName().isBlank()
                        ? c.getNickName() : c.getUserName());
            }
            m.put("endTime", str(f.getEndTime()));
            m.put("phoneNumber", f.getPhoneNumber());
            m.put("createBy", f.getCreateBy());
            m.put("createTime", str(f.getCreateTime()));
            FarmWorkLandPlot rel = farmWorkLandPlotMapper.selectOne(new LambdaQueryWrapper<FarmWorkLandPlot>()
                    .eq(FarmWorkLandPlot::getFarmWorkId, f.getId()).last("limit 1"));
            if (rel != null) {
                m.put("plotId", String.valueOf(rel.getLandPlotId()));
                LandPlot plot = rel.getLandPlotId() == null ? null : landPlotMapper.selectById(rel.getLandPlotId());
                if (plot != null) {
                    m.put("plotName", plot.getLandName());
                }
            }
            FarmWorkType type = farmWorkTypeMapper.selectOne(new LambdaQueryWrapper<FarmWorkType>()
                    .eq(FarmWorkType::getFarmWorkId, f.getId()).last("limit 1"));
            if (type != null && type.getWorkTypeId() != null) {
                m.put("workTypeId", type.getWorkTypeId());
                FieldWork fw = fieldWorkMapper.selectById(type.getWorkTypeId());
                if (fw != null) {
                    m.put("workTypeName", fw.getWorkName());
                }
            }
            rows.add(m);
            if (rows.size() >= limit) {
                break;
            }
        }
        return rows;
    }

    private List<Map<String, Object>> queryMachinery(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<AgriculturalMachinery> w = new LambdaQueryWrapper<>();
        if (id != null) {
            w.eq(AgriculturalMachinery::getId, id);
        }
        if (keyword != null) {
            w.and(q -> q.like(AgriculturalMachinery::getName, keyword)
                    .or().like(AgriculturalMachinery::getPhoneNumber, keyword));
        }
        Integer st = parseInt(status);
        if (st != null) {
            w.eq(AgriculturalMachinery::getStatus, st);
        } else {
            w.ne(AgriculturalMachinery::getStatus, 2);
        }
        w.orderByDesc(AgriculturalMachinery::getCreateTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AgriculturalMachinery m : machineryMapper.selectList(w)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.getId());
            row.put("name", m.getName());
            row.put("typeId", m.getTypeId());
            row.put("phoneNumber", m.getPhoneNumber());
            row.put("deptId", m.getDeptId());
            row.put("deptName", deptName(m.getDeptId()));
            row.put("status", m.getStatus());
            row.put("statusText", machineryStatus(m.getStatus()));
            row.put("workTypeIds", m.getWorkTypeIds());
            row.put("endTime", str(m.getEndTime()));
            row.put("createBy", m.getCreateBy());
            row.put("createTime", str(m.getCreateTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> queryPricingRules(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<PricingRule> w = new LambdaQueryWrapper<>();
        Long rid = parseLong(id);
        if (rid != null) {
            w.eq(PricingRule::getId, rid);
        }
        if (keyword != null) {
            w.like(PricingRule::getRuleName, keyword);
        }
        Short st = parseShort(status);
        if (st != null) {
            w.eq(PricingRule::getStatus, st);
        }
        w.orderByDesc(PricingRule::getCreateTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PricingRule r : pricingRuleMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", str(r.getId()));
            m.put("ruleName", r.getRuleName());
            m.put("workType", r.getWorkType());
            m.put("unitPrice", r.getUnitPrice());
            m.put("minArea", r.getMinArea());
            m.put("maxArea", r.getMaxArea());
            m.put("status", r.getStatus());
            m.put("createTime", str(r.getCreateTime()));
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> queryDispatches(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<WorkDispatch> w = new LambdaQueryWrapper<>();
        Long did = parseLong(id);
        if (did != null) {
            w.eq(WorkDispatch::getId, did);
        }
        if (keyword != null) {
            w.and(q -> q.like(WorkDispatch::getDispatchNo, keyword)
                    .or().like(WorkDispatch::getFarmWorkName, keyword)
                    .or().like(WorkDispatch::getAssigneeNick, keyword)
                    .or().like(WorkDispatch::getAssigneeName, keyword));
        }
        if (status != null) {
            w.eq(WorkDispatch::getStatus, normalizeDispatchStatus(status));
        }
        w.orderByDesc(WorkDispatch::getDispatchTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (WorkDispatch d : dispatchMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", str(d.getId()));
            m.put("dispatchNo", d.getDispatchNo());
            m.put("farmWorkId", d.getFarmWorkId());
            m.put("farmWorkName", d.getFarmWorkName());
            m.put("plotId", str(d.getPlotId()));
            m.put("assigneeId", d.getAssigneeId());
            m.put("assigneeName", d.getAssigneeNick() == null || d.getAssigneeNick().isBlank()
                    ? d.getAssigneeName() : d.getAssigneeNick());
            m.put("machineId", d.getMachineId());
            m.put("machineName", d.getMachineName());
            m.put("status", d.getStatus());
            m.put("statusText", dispatchStatus(d.getStatus()));
            m.put("unitPrice", d.getUnitPrice());
            m.put("deadline", str(d.getDeadline()));
            m.put("dispatchTime", str(d.getDispatchTime()));
            m.put("completeTime", str(d.getCompleteTime()));
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> querySettlements(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<Settlement> w = new LambdaQueryWrapper<>();
        Long sid = parseLong(id);
        if (sid != null) {
            w.eq(Settlement::getId, sid);
        }
        if (keyword != null) {
            w.and(q -> q.like(Settlement::getSettlementNo, keyword).or().like(Settlement::getPhoneNumber, keyword));
        }
        Short st = parseShort(status);
        if (st != null) {
            w.eq(Settlement::getStatus, st);
        }
        w.orderByDesc(Settlement::getCreateTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Settlement s : settlementMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", str(s.getId()));
            m.put("settlementNo", s.getSettlementNo());
            m.put("phoneNumber", s.getPhoneNumber());
            m.put("periodType", s.getPeriodType());
            m.put("periodStart", str(s.getPeriodStart()));
            m.put("periodEnd", str(s.getPeriodEnd()));
            m.put("totalArea", s.getTotalArea());
            m.put("totalAmount", s.getTotalAmount());
            m.put("status", s.getStatus());
            m.put("statusText", settlementStatus(s.getStatus()));
            m.put("settlementType", s.getSettlementType());
            m.put("createTime", str(s.getCreateTime()));
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> queryReviews(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<ReviewRequest> w = new LambdaQueryWrapper<>();
        Long rid = parseLong(id);
        if (rid != null) {
            w.eq(ReviewRequest::getId, rid);
        }
        if (keyword != null) {
            w.and(q -> q.like(ReviewRequest::getReviewNo, keyword)
                    .or().like(ReviewRequest::getPhoneNumber, keyword)
                    .or().like(ReviewRequest::getTrajectoryInfoId, keyword));
        }
        Short st = parseShort(status);
        if (st != null) {
            w.eq(ReviewRequest::getStatus, st);
        }
        w.orderByDesc(ReviewRequest::getCreateTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ReviewRequest r : reviewMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", str(r.getId()));
            m.put("reviewNo", r.getReviewNo());
            m.put("trajectoryInfoId", r.getTrajectoryInfoId());
            m.put("phoneNumber", r.getPhoneNumber());
            m.put("plotId", str(r.getPlotId()));
            m.put("workType", r.getWorkType());
            m.put("systemArea", r.getSystemArea());
            m.put("claimedArea", r.getClaimedArea());
            m.put("status", r.getStatus());
            m.put("statusText", reviewStatus(r.getStatus()));
            m.put("reason", r.getReason());
            m.put("createTime", str(r.getCreateTime()));
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> queryNotices(String keyword, String status, String id, int limit) {
        SysNotice query = new SysNotice();
        if (keyword != null) {
            query.setNoticeTitle(keyword);
        }
        if (status != null) {
            query.setStatus(status);
        }
        List<SysNotice> all = noticeMapper.selectNoticeList(query);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysNotice n : all) {
            if (id != null && !id.equals(str(n.getNoticeId()))) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("noticeId", str(n.getNoticeId()));
            m.put("noticeTitle", n.getNoticeTitle());
            m.put("noticeType", n.getNoticeType());
            m.put("noticeTypeText", "1".equals(n.getNoticeType()) ? "通知"
                    : "2".equals(n.getNoticeType()) ? "公告" : n.getNoticeType());
            m.put("status", n.getStatus());
            m.put("statusText", "0".equals(n.getStatus()) ? "正常"
                    : "1".equals(n.getStatus()) ? "关闭" : n.getStatus());
            m.put("createBy", n.getCreateBy());
            m.put("createTime", str(n.getCreateTime()));
            rows.add(m);
            if (rows.size() >= limit) {
                break;
            }
        }
        return rows;
    }

    private List<Map<String, Object>> queryUsers(String keyword, boolean operatorOnly, int limit) {
        List<SysUser> users = userMapper.selectUserList(new SysUser());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysUser u : users) {
            if (operatorOnly && !isOperator(u.getUserId())) {
                continue;
            }
            if (keyword != null && !contains(u.getNickName(), keyword) && !contains(u.getUserName(), keyword)) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("userId", str(u.getUserId()));
            m.put("nickName", u.getNickName());
            m.put("userName", u.getUserName());
            m.put("phoneNumber", u.getPhonenumber());
            m.put("deptId", u.getDeptId());
            m.put("deptName", deptName(u.getDeptId()));
            m.put("status", u.getStatus());
            rows.add(m);
            if (rows.size() >= limit) {
                break;
            }
        }
        return rows;
    }

    private List<Map<String, Object>> queryWorkOrders(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<TrajectoryInfo> w = new LambdaQueryWrapper<>();
        if (id != null) {
            w.eq(TrajectoryInfo::getTrajectoryInfoId, id);
        }
        if (keyword != null) {
            w.and(q -> q.like(TrajectoryInfo::getTrajectoryInfoId, keyword)
                    .or().like(TrajectoryInfo::getPhoneNumber, keyword));
        }
        Short st = parseShort(status);
        if (st != null) {
            w.eq(TrajectoryInfo::getStatus, st);
        }
        w.orderByDesc(TrajectoryInfo::getStartTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TrajectoryInfo t : trajectoryInfoMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("trajectoryInfoId", t.getTrajectoryInfoId());
            m.put("phoneNumber", t.getPhoneNumber());
            m.put("workType", t.getWorkType());
            m.put("width", t.getWidth());
            m.put("status", t.getStatus());
            m.put("startTime", str(t.getStartTime()));
            m.put("endTime", str(t.getEndTime()));
            m.put("area", t.getArea());
            m.put("reportedArea", t.getReportedArea());
            m.put("plotId", str(t.getPlotId()));
            m.put("farmWorkId", t.getFarmWorkId());
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> queryAlerts(String keyword, String status, String id, int limit) {
        LambdaQueryWrapper<AgentAlert> w = new LambdaQueryWrapper<>();
        Long aid = parseLong(id);
        if (aid != null) {
            w.eq(AgentAlert::getId, aid);
        }
        if (keyword != null) {
            w.and(q -> q.like(AgentAlert::getAlertNo, keyword)
                    .or().like(AgentAlert::getDescription, keyword)
                    .or().like(AgentAlert::getReporterName, keyword));
        }
        if (status != null) {
            w.eq(AgentAlert::getStatus, status);
        }
        w.orderByDesc(AgentAlert::getOccurTime).last("limit " + limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AgentAlert a : alertMapper.selectList(w)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", str(a.getId()));
            m.put("alertNo", a.getAlertNo());
            m.put("alertType", a.getAlertType());
            m.put("description", a.getDescription());
            m.put("status", a.getStatus());
            m.put("workOrderId", a.getWorkOrderId());
            m.put("plotId", str(a.getPlotId()));
            m.put("reporterName", a.getReporterNick() == null || a.getReporterNick().isBlank()
                    ? a.getReporterName() : a.getReporterNick());
            m.put("handlerName", a.getHandlerName());
            m.put("occurTime", str(a.getOccurTime()));
            m.put("deadline", str(a.getDeadline()));
            m.put("handleResult", a.getHandleResult());
            rows.add(m);
        }
        return rows;
    }

    /* ==================== 小工具 ==================== */

    private boolean isOperator(Long userId) {
        if (userId == null) {
            return false;
        }
        try {
            List<SysRole> roles = roleMapper.selectRolePermissionByUserId(userId);
            return roles != null && roles.stream().anyMatch(r -> "operator".equals(r.getRoleKey()));
        } catch (Exception e) {
            return false;
        }
    }

    private String deptName(Long deptId) {
        if (deptId == null) {
            return null;
        }
        try {
            var dept = deptMapper.selectDeptById(deptId);
            return dept == null ? null : dept.getDeptName();
        } catch (Exception e) {
            return null;
        }
    }

    private static String normalizeEntity(String raw) {
        String e = raw == null ? "" : raw.trim().toLowerCase();
        return switch (e) {
            case "land", "land_plot", "landplot", "plot", "地块" -> "land_plot";
            case "farm_work", "farmwork", "work", "task", "农活", "作业需求" -> "farm_work";
            case "agricultural_machinery", "machinery", "machine", "农机" -> "agricultural_machinery";
            case "pricing_rule", "pricingrule", "pricing", "单价", "单价规则" -> "pricing_rule";
            case "dispatch", "派单" -> "dispatch";
            case "settlement", "settle", "结算", "结算单" -> "settlement";
            case "review_request", "review", "reviewrequest", "复核", "复核申请" -> "review_request";
            case "notice", "announcement", "公告", "通知公告" -> "notice";
            case "operator", "operators", "机手" -> "operator";
            case "user", "users", "用户", "系统用户" -> "user";
            case "work_order", "workorder", "trajectory", "作业单" -> "work_order";
            case "alert", "异常", "异常上报" -> "alert";
            default -> e;
        };
    }

    private static Long parseLong(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parseInt(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Short parseShort(String s) {
        Integer i = parseInt(s);
        return i == null ? null : i.shortValue();
    }

    private static String normalizeDispatchStatus(String s) {
        String t = s.trim().toUpperCase();
        if (t.contains("待") || t.contains("派单")) {
            return WorkDispatch.STATUS_DISPATCHED;
        }
        if (t.contains("进行") || t.contains("接单") || t.contains("作业中")) {
            return WorkDispatch.STATUS_ACCEPTED;
        }
        if (t.contains("完成")) {
            return WorkDispatch.STATUS_COMPLETED;
        }
        if (t.contains("超时")) {
            return WorkDispatch.STATUS_TIMEOUT;
        }
        if (t.contains("取消")) {
            return WorkDispatch.STATUS_CANCELLED;
        }
        return t;
    }

    private static String farmWorkStatus(Integer s) {
        if (s == null) {
            return "";
        }
        return switch (s) {
            case 0 -> "待派单";
            case 1 -> "已下架";
            case 3 -> "已完成";
            case 4 -> "已截止";
            default -> "状态 " + s;
        };
    }

    private static String machineryStatus(Integer s) {
        if (s == null) {
            return "";
        }
        return switch (s) {
            case 0 -> "已上架";
            case 1 -> "已下架";
            case 2 -> "已删除";
            default -> "状态 " + s;
        };
    }

    private static String dispatchStatus(String s) {
        if (s == null) {
            return "";
        }
        return switch (s) {
            case WorkDispatch.STATUS_DISPATCHED -> "已派单";
            case WorkDispatch.STATUS_ACCEPTED -> "进行中";
            case WorkDispatch.STATUS_COMPLETED -> "已完成";
            case WorkDispatch.STATUS_TIMEOUT -> "已超时";
            case WorkDispatch.STATUS_CANCELLED -> "已取消";
            default -> s;
        };
    }

    private static String settlementStatus(Short s) {
        if (s == null) {
            return "";
        }
        return switch (s) {
            case 0 -> "已生成";
            case 1 -> "已确认";
            case 2 -> "已付款";
            default -> "状态 " + s;
        };
    }

    private static String reviewStatus(Short s) {
        if (s == null) {
            return "";
        }
        return switch (s) {
            case 0 -> "待初核";
            case 1 -> "初核通过（待终审）";
            case 2 -> "初核驳回";
            case 3 -> "终审通过";
            case 4 -> "终审驳回";
            default -> "状态 " + s;
        };
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.contains(keyword);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
