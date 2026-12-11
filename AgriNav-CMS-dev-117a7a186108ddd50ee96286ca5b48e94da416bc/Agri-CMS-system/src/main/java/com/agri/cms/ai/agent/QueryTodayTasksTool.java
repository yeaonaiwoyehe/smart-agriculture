package com.agri.cms.ai.agent;

import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.common.utils.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 今日任务查询工具（A-11，读工具）。
 *
 * 农机手查询当前可认领任务与我的任务；可携带定位经纬度，用于计算到地块的距离。
 * 无必填参数，定位为可选；返回结构化任务卡片，由大模型组织成自然语言。
 *
 * @author agrinav
 */
@Component
public class QueryTodayTasksTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(QueryTodayTasksTool.class);

    private final ObjectMapper objectMapper;
    private final TaskQueryService taskQueryService;

    public QueryTodayTasksTool(ObjectMapper objectMapper, TaskQueryService taskQueryService) {
        this.objectMapper = objectMapper;
        this.taskQueryService = taskQueryService;
    }

    @Override
    public String name() {
        return "query_today_tasks";
    }

    @Override
    public String description() {
        return "查询当前可认领的农活任务以及我已认领的任务。可传入当前定位经纬度，用于计算到各地块的距离并按距离排序。当用户说看看任务、有什么活、附近的活、我的任务时调用。";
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

        ObjectNode longitude = objectMapper.createObjectNode();
        longitude.put("type", "number");
        longitude.put("description", "农机手当前定位经度（可选，用于计算距离）");
        properties.set("longitude", longitude);

        ObjectNode latitude = objectMapper.createObjectNode();
        latitude.put("type", "number");
        latitude.put("description", "农机手当前定位纬度（可选，用于计算距离）");
        properties.set("latitude", latitude);

        schema.set("properties", properties);
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return false;
    }

    /**
     * 任务清单固定由工具输出，保证 App 端始终按卡片样式渲染，不受模型改写影响。
     */
    @Override
    public boolean usesRawResult() {
        return true;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        Long userId = SecurityUtils.getUserId();
        Double longitude = toDouble(arguments.get("longitude"));
        Double latitude = toDouble(arguments.get("latitude"));

        log.info("[A-11] SecurityUtils.getUserId()={}, String.valueOf={}", userId, String.valueOf(userId));

        TaskQueryResult result = taskQueryService.queryTasks(
                String.valueOf(userId), longitude, latitude);

        return ToolResult.ok(render(result));
    }

    /**
     * 只输出卡片条目，不再附加「今天没有可接的新任务」等说明文字，
     * 让 App 端的回复样式与任务卡片保持一致（编号、名称、地块、面积、单价、金额、截止）。
     */
    /**
     * 当前调用者是否是管理端视角。
     *
     * 先看所属端：App 端（ag）一律按机手视角作答，即使登录人是管理员
     * （管理员拿手机用 App 时看的也是"自己的活"，不该输出管理端口吻）；
     * 再看角色：管理端里的 admin / company_admin / team_leader 走管理视角。
     */
    private boolean isManagerView() {
        if (AiSideContext.APP.equals(AiSideContext.get())) {
            return false;
        }
        try {
            Long userId = SecurityUtils.getUserId();
            return SecurityUtils.isAdmin(userId)
                    || SecurityUtils.hasRole("admin")
                    || SecurityUtils.hasRole("company_admin")
                    || SecurityUtils.hasRole("team_leader");
        } catch (Exception e) {
            return false;
        }
    }
    private String render(TaskQueryResult result) {
        List<TaskCard> available = result.availableTasks() == null ? List.of() : result.availableTasks();
        List<TaskCard> mine = result.myTasks() == null ? List.of() : result.myTasks();

        if (isManagerView()) {
            // 管理端：只讲"待派规模 + 明细 + 下一步去哪操作"，不出现"你接单 / 你名下"这类机手话术
            if (available.isEmpty() && mine.isEmpty()) {
                return "当前没有待派任务，也没有进行中的作业。";
            }
            StringBuilder sb = new StringBuilder();
            sb.append("当前作业需求：待派 ").append(available.size()).append(" 条");
            if (!mine.isEmpty()) {
                sb.append("，进行中 ").append(mine.size()).append(" 条");
            }
            sb.append("。\n");
            appendCards(sb, limit(available, 3), "待派");
            if (available.size() > 3) {
                sb.append("（仅列前 3 条，完整清单见「作业调度管理」）\n");
            }
            if (!mine.isEmpty()) {
                sb.append("\n进行中的作业：\n");
                appendCards(sb, limit(mine, 3), "进行中");
            }
            sb.append("\n如需指派给具体机手，请在「作业调度管理」页操作；")
                    .append("也可以告诉我机手姓名或编号，我查他手上的任务。");
            return sb.toString().trim();
        }

        // App 机手端：只讲"你能接什么、你已经接了什么"
        if (available.isEmpty() && mine.isEmpty()) {
            return "今天没有可接的新任务，你名下也没有进行中的任务。";
        }
        StringBuilder sb = new StringBuilder();
        appendCards(sb, available, "可接单");
        appendCards(sb, mine, "已认领");
        return sb.toString().trim();
    }

    /** 取前 n 条，避免管理端一次刷屏 */
    private List<TaskCard> limit(List<TaskCard> cards, int n) {
        if (cards == null || cards.isEmpty()) {
            return List.of();
        }
        return cards.size() <= n ? cards : cards.subList(0, n);
    }

    private void appendCards(StringBuilder sb, List<TaskCard> cards, String defaultStatus) {
        for (TaskCard card : cards) {
            sb.append("- **").append(card.farmWorkId()).append("** ")
                    .append(card.workName() == null ? "作业任务" : card.workName());
            if (card.workTypeName() != null && !card.workTypeName().isBlank()) {
                sb.append("（").append(card.workTypeName()).append("）");
            }
            sb.append('\n');

            if (card.landPlotName() != null && !card.landPlotName().isBlank()) {
                sb.append("  - 地块：").append(card.landPlotName());
                if (card.landAddress() != null && !card.landAddress().isBlank()) {
                    sb.append("（").append(card.landAddress()).append("）");
                }
                sb.append('\n');
            }
            if (card.area() != null) {
                sb.append("  - 面积：").append(plain(card.area())).append(" 亩\n");
            }
            if (card.unitPrice() != null) {
                sb.append("  - 单价：").append(plain(card.unitPrice())).append(" 元/亩\n");
            }
            if (card.estimatedAmount() != null) {
                sb.append("  - 预计金额：").append(plain(card.estimatedAmount())).append(" 元\n");
            }
            if (card.endTime() != null && !card.endTime().isBlank()) {
                sb.append("  - 截止时间：").append(shortTime(card.endTime())).append('\n');
            }
            if (card.distanceMeters() != null) {
                sb.append("  - 距离：")
                        .append(card.distanceMeters() >= 1000
                                ? String.format("%.1f 公里", card.distanceMeters() / 1000)
                                : Math.round(card.distanceMeters()) + " 米")
                        .append('\n');
            }
            sb.append("  - 状态：").append(card.claimedByMe() ? "已认领" : defaultStatus).append("\n\n");
        }
    }

    /** 去掉小数末尾多余的 0（60.00 → 60，38.50 → 38.5） */
    private String plain(java.math.BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** 截止时间只保留到分钟（去掉秒） */
    private String shortTime(String time) {
        return time.length() > 16 ? time.substring(0, 16) : time;
    }

    /**
     * 把工具参数中的定位值健壮地转为 Double（LLM 可能给数字或字符串）。
     */
    private Double toDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            String text = String.valueOf(value).trim();
            return text.isEmpty() ? null : Double.parseDouble(text);
        } catch (NumberFormatException e) {
            log.warn("[A-11] 无法解析的定位参数：{}", value);
            return null;
        }
    }
}
