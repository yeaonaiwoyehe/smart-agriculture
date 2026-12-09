package com.agri.cms.ai.agent;

import com.agri.cms.ai.agent.mapper.OperatorLookupMapper;
import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.DataScopeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 按机手姓名查询任务（读工具）。
 *
 * 解决一个明确的问题：用户问「张三今天的任务是什么」时，
 * 原先只能调 {@link QueryTodayTasksTool}（写死当前登录用户）并原样返回答复，
 * 结果把**本人**的任务当成张三的任务输出——属于编造归属，比拒答更糟。
 *
 * 本工具的行为约定：
 * 1. 先按姓名解析账号；查不到就明确说「系统里没有这位机手」，绝不拿本人数据顶替；
 * 2. 同名/重名时列出候选，让用户确认，不擅自选一个；
 * 3. 越权访问（非管理员、非本片区）直接拒绝，不返回任何对方数据；
 * 4. 只返回该机手**已认领/进行中**的任务，不混入平台全部可接单任务；
 * 5. {@link #usesRawResult()} 为 true，结果原样输出，模型没有改写空间。
 *
 * @author agrinav
 */
@Component
public class QueryOperatorTasksTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(QueryOperatorTasksTool.class);

    private final ObjectMapper objectMapper;
    private final TaskQueryService taskQueryService;
    private final OperatorLookupMapper operatorLookupMapper;
    private final DataScopeService dataScopeService;

    public QueryOperatorTasksTool(ObjectMapper objectMapper,
                                  TaskQueryService taskQueryService,
                                  OperatorLookupMapper operatorLookupMapper,
                                  DataScopeService dataScopeService) {
        this.objectMapper = objectMapper;
        this.taskQueryService = taskQueryService;
        this.operatorLookupMapper = operatorLookupMapper;
        this.dataScopeService = dataScopeService;
    }

    @Override
    public String name() {
        return "query_operator_tasks";
    }

    @Override
    public String description() {
        return "按机手姓名查询**指定机手**的任务（不是当前登录用户本人的任务）。"
                + "当用户问「张三今天的任务是什么」「某机手的任务」「某某有几单」时调用本工具，"
                + "必须传入 operator_name。姓名不存在时会明确返回未找到，"
                + "严禁改用 query_today_tasks 把本人任务当成他人任务回答。";
    }

    @Override
    public List<String> requiredParams() {
        return List.of("operator_name");
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");

        ObjectNode properties = objectMapper.createObjectNode();

        ObjectNode operatorName = objectMapper.createObjectNode();
        operatorName.put("type", "string");
        operatorName.put("description", "机手姓名，取用户原话里的名字，如「张三」；不要填手机号或编号");
        properties.set("operator_name", operatorName);

        schema.set("properties", properties);
        schema.set("required", objectMapper.createArrayNode().add("operator_name"));
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return false;
    }

    /**
     * 仅管理端可用：App 机手端只能查本人数据，不具备查看其他机手的资格。
     * 工具筛选在 ToolCallingService 中按当前端执行，App 端不会下发本工具。
     */
    @Override
    public List<String> sides() {
        return List.of(com.agri.cms.ai.tool.AiSideContext.ADMIN);
    }

    @Override
    public boolean usesRawResult() {
        return true;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String name = text(arguments.get("operator_name"));
        if (name == null || name.isBlank()) {
            return ToolResult.ok("请告诉我机手的姓名，例如「张三今天有哪些任务」。");
        }
        name = name.trim();

        // 1. 解析姓名 → 账号（先精确，再模糊）
        List<Map<String, Object>> hits = operatorLookupMapper.findExact(name);
        boolean fuzzy = false;
        if (hits == null || hits.isEmpty()) {
            hits = operatorLookupMapper.findLike(name);
            fuzzy = true;
        }
        if (hits == null || hits.isEmpty()) {
            log.info("[A-12] 机手姓名未找到：{}", name);
            return ToolResult.ok("系统里没有查到名为「" + name + "」的机手或账号。\n"
                    + "请确认姓名是否正确；如果只知道手机号，可以告诉我手机号后四位，我再帮你查。");
        }

        // 2. 重名/模糊命中多条：列候选，不擅自选择
        if (hits.size() > 1) {
            StringBuilder sb = new StringBuilder();
            sb.append("「").append(name).append("」匹配到 ").append(hits.size())
                    .append(" 个账号，请确认是哪一位：\n");
            for (Map<String, Object> row : hits) {
                sb.append("- ").append(displayName(row))
                        .append("（手机号 ").append(maskPhone(text(row.get("phonenumber")))).append("）\n");
            }
            return ToolResult.ok(sb.toString().trim());
        }

        Map<String, Object> target = hits.get(0);
        String targetName = displayName(target);

        // 3. 权限校验：非管理员只能看本片区（仅组长）或本人
        if (!canView(target)) {
            log.info("[A-12] 越权查询被拦截：当前用户 {} 试图查看 {}", SecurityUtils.getUserId(), targetName);
            return ToolResult.ok("你没有权限查看「" + targetName + "」的任务数据。\n"
                    + "机手的任务明细仅管理员和本片区组长可见；需要时请联系管理员。");
        }

        // 4. 只取该机手已认领/进行中的任务
        TaskQueryResult result;
        try {
            result = taskQueryService.queryTasks(String.valueOf(target.get("user_id")), null, null);
        } catch (Exception e) {
            log.warn("[A-12] 查询 {} 的任务失败：{}", targetName, e.getMessage());
            return ToolResult.ok("查询「" + targetName + "」的任务时出错了，请稍后再试。");
        }

        List<TaskCard> claimed = result.myTasks() == null ? List.of()
                : result.myTasks().stream().filter(TaskCard::claimedByMe).toList();

        if (claimed.isEmpty()) {
            String prefix = fuzzy ? "（按「" + name + "」模糊匹配到 " + targetName + "）" : "";
            return ToolResult.ok(prefix + targetName + " 目前没有已认领或进行中的任务。");
        }

        StringBuilder sb = new StringBuilder();
        if (fuzzy) {
            sb.append("按「").append(name).append("」匹配到 ").append(targetName).append("：\n");
        } else {
            sb.append("机手「").append(targetName).append("」当前任务：\n");
        }
        // 每个任务压成一行，便于气泡内阅读；编号用序号，长 UUID 只在末尾附后四位便于核对
        int index = 1;
        for (TaskCard card : claimed) {
            sb.append(index++).append(". ");
            if (card.workName() != null && !card.workName().isBlank()) {
                sb.append(card.workName());
            } else {
                sb.append("作业任务");
            }
            if (card.workTypeName() != null && !card.workTypeName().isBlank()) {
                sb.append("（").append(card.workTypeName()).append("）");
            }
            if (card.landPlotName() != null && !card.landPlotName().isBlank()) {
                sb.append(" · ").append(card.landPlotName());
            }
            if (card.area() != null) {
                sb.append(" · ").append(plain(card.area())).append(" 亩");
            }
            if (card.estimatedAmount() != null) {
                sb.append(" · 约 ").append(plain(card.estimatedAmount())).append(" 元");
            }
            if (card.endTime() != null && !card.endTime().isBlank()) {
                sb.append(" · 截止 ")
                        .append(card.endTime().length() > 16 ? card.endTime().substring(0, 16) : card.endTime());
            }
            sb.append(" · 已认领");
            String workId = card.farmWorkId();
            if (workId != null && workId.length() > 4) {
                sb.append("（编号 …").append(workId.substring(workId.length() - 4)).append("）");
            }
            sb.append('\n');
        }
        sb.append("共 ").append(claimed.size()).append(" 个任务。");
        return ToolResult.ok(sb.toString().trim());
    }

    /**
     * 当前登录用户是否有权查看目标机手的任务。
     * 管理员/公司管理员：全部；组长：本片区成员；其他角色：仅本人。
     */
    private boolean canView(Map<String, Object> target) {
        Long me = SecurityUtils.getUserId();
        if (SecurityUtils.isAdmin(me) || SecurityUtils.hasRole("admin")
                || SecurityUtils.hasRole("company_admin")) {
            return true;
        }
        String targetUserId = text(target.get("user_id"));
        if (targetUserId != null && targetUserId.equals(String.valueOf(me))) {
            return true;
        }
        if (SecurityUtils.hasRole("team_leader")) {
            try {
                Long deptId = SecurityUtils.getLoginUser().getUser().getDeptId();
                if (deptId == null) {
                    return false;
                }
                List<String> phones = dataScopeService.listPhonesByDept(deptId);
                String phone = text(target.get("phonenumber"));
                return phones != null && phone != null && phones.contains(phone);
            } catch (Exception e) {
                log.warn("[A-12] 片区范围校验失败：{}", e.getMessage());
                return false;
            }
        }
        return false;
    }

    private String displayName(Map<String, Object> row) {
        String nick = text(row.get("nick_name"));
        if (nick != null && !nick.isBlank()) {
            return nick;
        }
        String userName = text(row.get("user_name"));
        return userName == null ? "未知机手" : userName;
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) {
            return "****";
        }
        return "****" + phone.substring(phone.length() - 4);
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
