package com.agri.cms.ai.agent;

import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.ai.tool.ToolResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 管理端未干完作业查询（读工具）。
 *
 * 解决管理端提问「现在有哪些未干完的作业」时被误路由到 query_my_work_orders（只查当前登录人）
 * 的问题：本工具按管理范围汇总进行中作业单、已派单未完成、待派/待认领作业需求。
 */
@Component
public class QueryUnfinishedWorksTool implements AgentTool {

    private final ObjectMapper objectMapper;
    private final UnfinishedWorksService unfinishedWorksService;

    public QueryUnfinishedWorksTool(ObjectMapper objectMapper, UnfinishedWorksService unfinishedWorksService) {
        this.objectMapper = objectMapper;
        this.unfinishedWorksService = unfinishedWorksService;
    }

    @Override
    public String name() {
        return "query_unfinished_works";
    }

    @Override
    public String description() {
        return "管理端查询未干完的作业：进行中作业单、已派单未完成（待接单/进行中，含农活已截止但派单未关闭）、待派/待认领作业需求。"
                + "管理员/公司管理员可查全平台，片区队长查本片区。"
                + "当管理员问「现在有哪些未干完的作业」「还有哪些活没干完」「进行中的作业有哪些」时调用本工具。"
                + "不要用 query_my_work_orders 回答管理端全局待办问题（它只查当前登录账号本人的作业单）。"
                + "若用户问的是「我的作业单」「我做过哪些作业」等个人记录，请改用 query_my_work_orders，不要调用本工具。";
    }

    @Override
    public List<String> requiredParams() {
        return List.of();
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        schema.set("properties", objectMapper.createObjectNode());
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return false;
    }

    @Override
    public List<String> sides() {
        return List.of(AiSideContext.ADMIN);
    }

    @Override
    public boolean usesRawResult() {
        return true;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        return ToolResult.ok(unfinishedWorksService.summarize());
    }
}
