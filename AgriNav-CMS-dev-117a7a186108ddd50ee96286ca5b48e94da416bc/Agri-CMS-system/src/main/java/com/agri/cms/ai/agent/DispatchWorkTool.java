package com.agri.cms.ai.agent;

import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.ai.tool.ReceiptGenerator;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.AgriculturalMachinery;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkType;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.domain.dto.DispatchRequest;
import com.agri.cms.system.mapper.AgriculturalMachineryInfoMapper;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkTypeMapper;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.mapper.SysRoleMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.agri.cms.system.service.DispatchService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 派单工具（写操作，管理端）。
 *
 * 把一条待派农活派给机手并绑定具体农机。参数尽量少填，缺的由工具自动处理：
 * <ul>
 *   <li>farm_work 省略：取当前最新一条未被占用/认领的待派农活</li>
 *   <li>operator 省略：取空闲且历史完成率最高的本片区机手</li>
 *   <li>machine 省略：取该机手片区内未被占用的农机（优先匹配农活作业类型）</li>
 *   <li>deadline 省略：默认 3 天后 18:00</li>
 *   <li>unit_price 省略：由结算时按计价规则回落</li>
 * </ul>
 * 写操作统一走二次确认：先给出确认摘要与回执，用户确认后才真正落库。
 *
 * @author agrinav
 */
@Component
public class DispatchWorkTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(DispatchWorkTool.class);

    private static final String FARM_WORK = "farm_work";
    private static final String OPERATOR = "operator";
    private static final String MACHINE = "machine";
    private static final String DEADLINE = "deadline";
    private static final String UNIT_PRICE = "unit_price";
    private static final String REMARK = "remark";

    private static final List<String> OPEN_STATUSES =
            List.of(WorkDispatch.STATUS_DISPATCHED, WorkDispatch.STATUS_ACCEPTED);
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final List<DateTimeFormatter> DEADLINE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"));

    private final ObjectMapper objectMapper;
    private final DispatchService dispatchService;
    private final DispatchSuggestionService suggestionService;
    private final FarmWorkInfoMapper farmWorkMapper;
    private final FarmWorkTypeMapper farmWorkTypeMapper;
    private final FieldWorkMapper fieldWorkMapper;
    private final AgriculturalMachineryInfoMapper machineryMapper;
    private final WorkDispatchMapper workDispatchMapper;
    private final AgentTaskClaimMapper claimMapper;
    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final ReceiptGenerator receiptGenerator;

    public DispatchWorkTool(ObjectMapper objectMapper,
                            DispatchService dispatchService,
                            DispatchSuggestionService suggestionService,
                            FarmWorkInfoMapper farmWorkMapper,
                            FarmWorkTypeMapper farmWorkTypeMapper,
                            FieldWorkMapper fieldWorkMapper,
                            AgriculturalMachineryInfoMapper machineryMapper,
                            WorkDispatchMapper workDispatchMapper,
                            AgentTaskClaimMapper claimMapper,
                            SysUserMapper sysUserMapper,
                            SysRoleMapper sysRoleMapper,
                            ReceiptGenerator receiptGenerator) {
        this.objectMapper = objectMapper;
        this.dispatchService = dispatchService;
        this.suggestionService = suggestionService;
        this.farmWorkMapper = farmWorkMapper;
        this.farmWorkTypeMapper = farmWorkTypeMapper;
        this.fieldWorkMapper = fieldWorkMapper;
        this.machineryMapper = machineryMapper;
        this.workDispatchMapper = workDispatchMapper;
        this.claimMapper = claimMapper;
        this.sysUserMapper = sysUserMapper;
        this.sysRoleMapper = sysRoleMapper;
        this.receiptGenerator = receiptGenerator;
    }

    @Override
    public String name() {
        return "dispatch_work";
    }

    @Override
    public String description() {
        return "把待派农活派给机手并绑定具体农机（写操作，先展示确认卡片，用户确认后才写入）。"
                + "当用户说派单、直接派单、继续派单、把这个活派给某人、帮我派单时调用。"
                + "参数全部可选：farm_work 传农活 ID 或名称（不传则取最新一条待派农活）；"
                + "operator 传机手姓名/手机号/用户 ID（不传则自动选空闲且完成率最高的本片区机手）；"
                + "machine 传农机 ID 或名称（不传则自动选该机手片区内未占用的适用农机）；"
                + "deadline 为完成时限（如 2027-01-05 18:00，不传默认 3 天后 18:00）；"
                + "unit_price 为派单单价（元/亩，不传按计价规则）。";
    }

    @Override
    public List<String> requiredParams() {
        return List.of();
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = objectMapper.createObjectNode();

        ObjectNode farmWork = objectMapper.createObjectNode();
        farmWork.put("type", "string");
        farmWork.put("description", "农活 ID 或名称；不传时自动取最新一条未被占用的待派农活");
        properties.set(FARM_WORK, farmWork);

        ObjectNode operator = objectMapper.createObjectNode();
        operator.put("type", "string");
        operator.put("description", "机手姓名、手机号或用户 ID；不传时自动选空闲且历史完成率最高的本片区机手");
        properties.set(OPERATOR, operator);

        ObjectNode machine = objectMapper.createObjectNode();
        machine.put("type", "string");
        machine.put("description", "农机 ID 或名称；不传时自动选该机手片区内未占用的适用农机");
        properties.set(MACHINE, machine);

        ObjectNode deadline = objectMapper.createObjectNode();
        deadline.put("type", "string");
        deadline.put("description", "完成时限，格式 yyyy-MM-dd HH:mm（例如 2027-01-05 18:00）；不传默认 3 天后 18:00");
        properties.set(DEADLINE, deadline);

        ObjectNode unitPrice = objectMapper.createObjectNode();
        unitPrice.put("type", "number");
        unitPrice.put("description", "派单单价（元/亩，可选，不传按计价规则）");
        properties.set(UNIT_PRICE, unitPrice);

        ObjectNode remark = objectMapper.createObjectNode();
        remark.put("type", "string");
        remark.put("description", "派单备注（可选）");
        properties.set(REMARK, remark);

        schema.set("properties", properties);
        schema.set("required", objectMapper.createArrayNode());
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return true;
    }

    @Override
    public String requiredPermission() {
        return "agri:dispatch:list";
    }

    @Override
    public List<String> sides() {
        return List.of(AiSideContext.ADMIN);
    }

    @Override
    public String buildSummary(Map<String, Object> arguments) {
        try {
            Resolved r = resolve(arguments);
            StringBuilder sb = new StringBuilder("确认派单？\n");
            sb.append("- 农活：").append(r.work.getName())
                    .append(r.work.getArea() == null ? "" : "（" + r.work.getArea().stripTrailingZeros().toPlainString() + " 亩）")
                    .append("\n");
            sb.append("- 机手：").append(displayName(r.operator))
                    .append("（").append(r.operator.getUserName()).append("）\n");
            sb.append("- 农机：").append(r.machine.getName()).append("\n");
            sb.append("- 截止时间：").append(r.deadline.format(DT_FMT)).append("\n");
            sb.append("- 单价：").append(r.unitPrice == null ? "按计价规则" : r.unitPrice.stripTrailingZeros().toPlainString() + " 元/亩");
            if (r.workTypeName != null) {
                sb.append("\n- 作业类型：").append(r.workTypeName);
            }
            sb.append("\n确认后将立即派单并通知机手。");
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Map<String, Object> buildConfirmDetail(Map<String, Object> arguments) {
        try {
            Resolved r = resolve(arguments);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("type", "dispatch_work");
            detail.put("farmWorkId", r.work.getId());
            detail.put("farmWorkName", r.work.getName());
            detail.put("operatorId", r.operator.getUserId());
            detail.put("operatorName", displayName(r.operator));
            detail.put("operatorPhone", r.operator.getUserName());
            detail.put("machineId", r.machine.getId());
            detail.put("machineName", r.machine.getName());
            detail.put("deadline", r.deadline.format(DT_FMT));
            detail.put("unitPrice", r.unitPrice);
            detail.put("workTypeName", r.workTypeName);
            detail.put("remark", r.remark);
            return detail;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String validateForWrite(Map<String, Object> arguments) {
        try {
            resolve(arguments);
            return null;
        } catch (IllegalArgumentException | ServiceException e) {
            return e.getMessage();
        } catch (Exception e) {
            log.warn("[dispatch_work] 预校验失败：{}", e.getMessage(), e);
            return "派单参数校验失败，请核对后重试。";
        }
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        Resolved r;
        try {
            r = resolve(arguments);
        } catch (IllegalArgumentException | ServiceException e) {
            return ToolResult.fail(e.getMessage());
        } catch (Exception e) {
            log.warn("[dispatch_work] 参数解析失败：{}", e.getMessage(), e);
            return ToolResult.fail("派单参数解析失败，请核对后重试。");
        }

        DispatchRequest request = new DispatchRequest();
        request.setFarmWorkId(r.work.getId());
        request.setAssigneeId(r.operator.getUserId());
        request.setDeadline(r.deadline);
        request.setRemark(r.remark);
        request.setUnitPrice(r.unitPrice);
        request.setMachineId(r.machine.getId());

        try {
            WorkDispatch dispatch = dispatchService.dispatchOne(request, SecurityUtils.getUsername());
            String receipt = receiptGenerator.next();
            String content = "派单成功，派单号：" + dispatch.getDispatchNo()
                    + "；农活「" + r.work.getName() + "」"
                    + "；机手：" + displayName(r.operator) + "（" + r.operator.getUserName() + "）"
                    + "；农机：「" + r.machine.getName() + "」"
                    + "；截止时间：" + r.deadline.format(DT_FMT)
                    + "。回执编号：" + receipt;
            return ToolResult.ok(content, receipt);
        } catch (ServiceException e) {
            return ToolResult.fail(e.getMessage());
        } catch (Exception e) {
            log.warn("[dispatch_work] 派单失败：{}", e.getMessage(), e);
            return ToolResult.fail("派单失败：" + (e.getMessage() == null ? "系统异常，请稍后重试" : e.getMessage()));
        }
    }

    /* ==================== 解析 ==================== */

    private static final class Resolved {
        FarmWork work;
        SysUser operator;
        AgriculturalMachinery machine;
        LocalDateTime deadline;
        BigDecimal unitPrice;
        String remark;
        String workTypeName;
    }

    private Resolved resolve(Map<String, Object> arguments) {
        Resolved r = new Resolved();
        String workArg = ToolArgs.toText(ToolArgs.get(arguments, FARM_WORK));
        r.work = (workArg == null || workArg.isBlank()) ? pickLatestPendingWork() : matchWork(workArg);
        ensureAssignable(r.work);
        r.workTypeName = resolveWorkTypeName(r.work == null ? null : r.work.getId());
        r.operator = resolveOperator(ToolArgs.toText(ToolArgs.get(arguments, OPERATOR)));
        r.machine = resolveMachine(ToolArgs.toText(ToolArgs.get(arguments, MACHINE)), r.operator, r.work);
        r.deadline = resolveDeadline(ToolArgs.toText(ToolArgs.get(arguments, DEADLINE)));
        r.unitPrice = resolveUnitPrice(ToolArgs.get(arguments, UNIT_PRICE));
        r.remark = ToolArgs.toText(ToolArgs.get(arguments, REMARK));
        return r;
    }

    /** 派单前校验农活状态：已下架/已完成/已截止/已过期/已被占用或认领的农活提前拦下，不弹确认卡片 */
    private void ensureAssignable(FarmWork work) {
        if (work == null) {
            throw new IllegalArgumentException("未找到待派农活，请先创建农活。");
        }
        Integer status = work.getStatus();
        if (status != null && status != 0) {
            String state = status == 1 ? "已下架" : status == 3 ? "已完成" : status == 4 ? "已截止" : "状态" + status;
            throw new IllegalArgumentException("农活「" + work.getName() + "」当前" + state
                    + "，不能派单" + (status == 1 ? "，请重新发布或创建新的农活后再派单。" : "。"));
        }
        if (work.getEndTime() != null && work.getEndTime().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("农活「" + work.getName() + "」已过截止时间，请先延长截止时间再派单。");
        }
        Long open = workDispatchMapper.selectCount(new LambdaQueryWrapper<WorkDispatch>()
                .eq(WorkDispatch::getFarmWorkId, work.getId())
                .in(WorkDispatch::getStatus, OPEN_STATUSES));
        if (open != null && open > 0) {
            throw new IllegalArgumentException("农活「" + work.getName() + "」已有进行中的派单，请勿重复派单。");
        }
        AgentTaskClaim claim = claimMapper.selectOne(new LambdaQueryWrapper<AgentTaskClaim>()
                .eq(AgentTaskClaim::getFarmWorkId, work.getId())
                .eq(AgentTaskClaim::getStatus, "CLAIMED")
                .last("limit 1"));
        if (claim != null) {
            String who = claim.getNickName() == null || claim.getNickName().isBlank()
                    ? claim.getUserName() : claim.getNickName();
            throw new IllegalArgumentException("农活「" + work.getName() + "」已被机手「" + who
                    + "」认领或正在作业，不能重复派单。");
        }
    }

    private FarmWork matchWork(String arg) {
        String text = arg.trim();
        FarmWork byId = farmWorkMapper.selectById(text);
        if (byId != null) {
            return byId;
        }
        List<FarmWork> matches = farmWorkMapper.selectList(new LambdaQueryWrapper<FarmWork>()
                .eq(FarmWork::getStatus, 0)
                .like(FarmWork::getName, text)
                .orderByDesc(FarmWork::getCreateTime));
        if (matches.isEmpty()) {
            throw new IllegalArgumentException("未找到待派农活「" + text + "」，请确认农活名称或编号（也可以先让我查待派农活）。");
        }
        List<FarmWork> exact = matches.stream().filter(w -> text.equals(w.getName())).toList();
        if (exact.size() == 1) {
            return exact.get(0);
        }
        if (matches.size() == 1) {
            return matches.get(0);
        }
        List<FarmWork> candidates = exact.size() > 1 ? exact : matches;
        String list = candidates.stream().limit(5)
                .map(w -> "「" + w.getName() + "」(ID:" + w.getId() + ")")
                .collect(Collectors.joining("、"));
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        throw new IllegalArgumentException("找到多个匹配的农活：" + list + "，请告诉我要派哪一个（提供农活 ID 最准确）。");
    }

    /** 未指定农活时：取最新一条 status=0、没有被在途派单占用、也没有被机手认领的农活。 */
    private FarmWork pickLatestPendingWork() {
        List<FarmWork> works = farmWorkMapper.selectList(new LambdaQueryWrapper<FarmWork>()
                .eq(FarmWork::getStatus, 0)
                .orderByDesc(FarmWork::getCreateTime));
        for (FarmWork w : works) {
            Long open = workDispatchMapper.selectCount(new LambdaQueryWrapper<WorkDispatch>()
                    .eq(WorkDispatch::getFarmWorkId, w.getId())
                    .in(WorkDispatch::getStatus, OPEN_STATUSES));
            if (open != null && open > 0) {
                continue;
            }
            Long claimed = claimMapper.selectCount(new LambdaQueryWrapper<AgentTaskClaim>()
                    .eq(AgentTaskClaim::getFarmWorkId, w.getId())
                    .eq(AgentTaskClaim::getStatus, "CLAIMED"));
            if (claimed != null && claimed > 0) {
                continue;
            }
            return w;
        }
            throw new IllegalArgumentException("当前没有可派单的待派农活，请先创建农活，或确认已有农活未被其他派单占用。");
    }

    private String resolveWorkTypeName(String farmWorkId) {
        if (farmWorkId == null) {
            return null;
        }
        FarmWorkType rel = farmWorkTypeMapper.selectOne(new LambdaQueryWrapper<FarmWorkType>()
                .eq(FarmWorkType::getFarmWorkId, farmWorkId)
                .last("limit 1"));
        if (rel == null || rel.getWorkTypeId() == null) {
            return null;
        }
        FieldWork fieldWork = fieldWorkMapper.selectById(rel.getWorkTypeId());
        return fieldWork == null ? null : fieldWork.getWorkName();
    }

    private Long workTypeIdOf(String farmWorkId) {
        if (farmWorkId == null) {
            return null;
        }
        FarmWorkType rel = farmWorkTypeMapper.selectOne(new LambdaQueryWrapper<FarmWorkType>()
                .eq(FarmWorkType::getFarmWorkId, farmWorkId)
                .last("limit 1"));
        return rel == null ? null : rel.getWorkTypeId();
    }

    private SysUser resolveOperator(String arg) {
        List<DispatchSuggestionResult.OperatorCandidate> candidates;
        try {
            DispatchSuggestionResult suggestion = suggestionService.suggest();
            candidates = suggestion == null || suggestion.operatorCandidates() == null
                    ? List.of() : suggestion.operatorCandidates();
        } catch (Exception e) {
            candidates = List.of();
        }
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("当前没有可派单的机手（需要机手账号，且队长只能派给本片区机手）。");
        }
        if (arg == null || arg.isBlank()) {
            DispatchSuggestionResult.OperatorCandidate best = candidates.stream()
                    .filter(DispatchSuggestionResult.OperatorCandidate::idle)
                    .sorted(Comparator.comparingDouble(DispatchSuggestionResult.OperatorCandidate::completionRate)
                            .reversed()
                            .thenComparingLong(DispatchSuggestionResult.OperatorCandidate::inFlight))
                    .findFirst()
                    .orElse(null);
            if (best == null) {
                String names = candidates.stream().limit(5)
                        .map(c -> displayCandidate(c))
                        .collect(Collectors.joining("、"));
                throw new IllegalArgumentException("当前没有空闲机手（候选：" + names + "），请指定机手或等待在途派单结束。");
            }
            return sysUserMapper.selectUserById(best.userId());
        }
        String text = arg.trim();
        List<DispatchSuggestionResult.OperatorCandidate> matches = candidates.stream()
                .filter(c -> text.equals(String.valueOf(c.userId()))
                        || text.equals(c.userName())
                        || text.equals(c.nickName())
                        || (c.nickName() != null && c.nickName().contains(text))
                        || (c.userName() != null && c.userName().contains(text)))
                .toList();
        if (matches.isEmpty()) {
            String names = candidates.stream().limit(6)
                    .map(DispatchWorkTool::displayCandidate)
                    .collect(Collectors.joining("、"));
            throw new IllegalArgumentException("未找到可派机手「" + text + "」。当前可派机手：" + names + "。");
        }
        DispatchSuggestionResult.OperatorCandidate hit;
        if (matches.size() == 1) {
            hit = matches.get(0);
        } else {
            hit = matches.stream()
                    .filter(c -> text.equals(c.userName()) || text.equals(c.nickName())
                            || text.equals(String.valueOf(c.userId())))
                    .findFirst().orElse(null);
            if (hit == null) {
                String names = matches.stream().limit(6)
                        .map(DispatchWorkTool::displayCandidate)
                        .collect(Collectors.joining("、"));
                throw new IllegalArgumentException("匹配到多个机手：" + names + "，请提供完整姓名或手机号。");
            }
        }
        SysUser user = sysUserMapper.selectUserById(hit.userId());
        if (user == null) {
            throw new IllegalArgumentException("机手「" + text + "」的账号不存在，请刷新后重试。");
        }
        return user;
    }

    private AgriculturalMachinery resolveMachine(String arg, SysUser operator, FarmWork work) {
        List<Map<String, Object>> options;
        try {
            options = dispatchService.machineOptions(operator.getUserId());
        } catch (Exception e) {
            options = List.of();
        }
        if (arg == null || arg.isBlank()) {
            if (options.isEmpty()) {
                throw new IllegalArgumentException("机手「" + displayName(operator)
                        + "」所在片区暂无上架农机，请先维护农机或指定其他机手。");
            }
            Long workTypeId = workTypeIdOf(work.getId());
            Map<String, Object> chosen = null;
            for (Map<String, Object> row : options) {
                if (Boolean.TRUE.equals(row.get("occupied"))) {
                    continue;
                }
                String machineId = row.get("id") == null ? null : String.valueOf(row.get("id"));
                if (machineId == null) {
                    continue;
                }
                AgriculturalMachinery m = machineryMapper.selectById(machineId);
                if (m == null) {
                    continue;
                }
                boolean typeMatch = workTypeId != null && workTypeIdMatches(m.getWorkTypeIds(), workTypeId);
                if (typeMatch) {
                    chosen = row;
                    break;
                }
                if (chosen == null) {
                    chosen = row;
                }
            }
            if (chosen == null) {
                String busy = options.stream()
                        .filter(r -> Boolean.TRUE.equals(r.get("occupied")))
                        .map(r -> "「" + r.get("name") + "」")
                        .limit(5)
                        .collect(Collectors.joining("、"));
                throw new IllegalArgumentException("机手「" + displayName(operator)
                        + "」所在片区暂无空闲农机" + (busy.isEmpty() ? "" : "（占用中：" + busy + "）")
                        + "，请先结束占用派单或指定其他机手。");
            }
            return machineryMapper.selectById(String.valueOf(chosen.get("id")));
        }
        String text = arg.trim();
        AgriculturalMachinery byId = machineryMapper.selectById(text);
        if (byId != null && Integer.valueOf(0).equals(byId.getStatus())) {
            return validateMachine(byId, operator);
        }
        List<AgriculturalMachinery> matches = machineryMapper.selectList(
                new LambdaQueryWrapper<AgriculturalMachinery>()
                        .eq(AgriculturalMachinery::getStatus, 0)
                        .like(AgriculturalMachinery::getName, text));
        if (matches.isEmpty()) {
            throw new IllegalArgumentException("未找到上架农机「" + text + "」，请核对农机名称或编号。");
        }
        List<AgriculturalMachinery> exact = matches.stream().filter(m -> text.equals(m.getName())).toList();
        if (exact.size() == 1) {
            return validateMachine(exact.get(0), operator);
        }
        if (matches.size() == 1) {
            return validateMachine(matches.get(0), operator);
        }
        String list = (exact.isEmpty() ? matches : exact).stream().limit(5)
                .map(m -> "「" + m.getName() + "」(ID:" + m.getId() + ")")
                .collect(Collectors.joining("、"));
        throw new IllegalArgumentException("找到多个匹配的农机：" + list + "，请提供农机 ID 或更完整的名称。");
    }

    private AgriculturalMachinery validateMachine(AgriculturalMachinery machine, SysUser operator) {
        if (operator.getDeptId() != null && machine.getDeptId() != null
                && !operator.getDeptId().equals(machine.getDeptId())) {
            throw new IllegalArgumentException("农机「" + machine.getName() + "」属于其他片区，机手「"
                    + displayName(operator) + "」只能使用本片区农机，请换一台或选其他片区的机手。");
        }
        Long busy = workDispatchMapper.selectCount(new LambdaQueryWrapper<WorkDispatch>()
                .eq(WorkDispatch::getMachineId, machine.getId())
                .in(WorkDispatch::getStatus, OPEN_STATUSES));
        if (busy != null && busy > 0) {
            throw new IllegalArgumentException("农机「" + machine.getName() + "」正被其他派单占用，请换一台农机。");
        }
        return machine;
    }

    private static boolean workTypeIdMatches(String workTypeIds, Long workTypeId) {
        if (workTypeIds == null || workTypeId == null) {
            return false;
        }
        for (String part : workTypeIds.split(",")) {
            if (part.trim().equals(String.valueOf(workTypeId))) {
                return true;
            }
        }
        return false;
    }

    private LocalDateTime resolveDeadline(String arg) {
        LocalDateTime now = LocalDateTime.now();
        if (arg == null || arg.isBlank()) {
            return now.plusDays(3).withHour(18).withMinute(0).withSecond(0).withNano(0);
        }
        String text = arg.trim().replace('T', ' ').replace('/', '-');
        for (DateTimeFormatter f : DEADLINE_FORMATS) {
            try {
                LocalDateTime parsed = text.length() <= 10
                        ? LocalDateTime.parse(text + " 18:00:00", DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                        : LocalDateTime.parse(text, f);
                if (!parsed.isAfter(now)) {
                    throw new IllegalArgumentException("截止时间 " + arg + " 已经过期，请给出一个未来的时间（例如 2027-01-05 18:00）。");
                }
                return parsed;
            } catch (DateTimeParseException ignored) {
                // 尝试下一个格式
            }
        }
        throw new IllegalArgumentException("截止时间「" + arg + "」格式无法识别，请用 2027-01-05 18:00 这样的格式。");
    }

    private BigDecimal resolveUnitPrice(Object raw) {
        Double value = ToolArgs.toDouble(raw);
        if (value == null) {
            return null;
        }
        if (value <= 0) {
            throw new IllegalArgumentException("派单单价需要大于 0（元/亩）。");
        }
        return BigDecimal.valueOf(value);
    }

    private static String displayName(SysUser user) {
        if (user == null) {
            return "未指定";
        }
        return user.getNickName() == null || user.getNickName().isBlank()
                ? user.getUserName() : user.getNickName();
    }

    private static String displayCandidate(DispatchSuggestionResult.OperatorCandidate c) {
        String name = c.nickName() == null || c.nickName().isBlank() ? c.userName() : c.nickName();
        return name + "(" + c.userName() + ")";
    }
}
