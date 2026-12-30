package com.agri.cms.ai.routing;

import com.agri.cms.ai.knowledge.KnowledgeAnswer;
import com.agri.cms.ai.tool.ToolConversation;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.util.List;
import java.util.Map;

/**
 * 问答路由的统一返回结果（A-07，A-10 扩展会话与工具信息）。
 *
 * 在回答之外显式标注路由类型与来源，并透传业务写操作的确认令牌与回执，
 * 让前端能够区分"业务取数"与"制度知识"并展示来源。
 *
 * @param routeType      路由类型 code
 * @param routeName      路由类型显示名
 * @param status         处理状态：REPLY / NEED_CONFIRM / NEED_PARAMS / FAILED
 * @param answer         回答文本
 * @param source         来源标注
 * @param confirmToken   写操作确认令牌，可空
 * @param confirmDetail  写操作确认卡片的结构化数据，可空（前端渲染可编辑小卡片）
 * @param receiptNo      回执编号，可空
 * @param toolName       实际命中的工具名，可空（A-10 会话留存用）
 * @param costMs         本轮处理耗时（毫秒），可空（A-10）
 * @param conversationId 所属会话 ID，可空（A-10，前端据此续接对话）
 * @author agrinav
 */
public record RoutedAnswer(
        String routeType,
        String routeName,
        String status,
        String answer,
        String source,
        String confirmToken,
        Map<String, Object> confirmDetail,
        String receiptNo,
          String toolName,
          Long costMs,
          // 雪花 ID 超过 JS 安全整数范围：必须按字符串下发，否则前端回传的 conversationId 会被四舍五入，
          // 下一轮续接找不到会话，逐项追问草稿/多轮上下文全部断链
          @JsonSerialize(using = ToStringSerializer.class)
          Long conversationId
  ) {

    /**
     * 从业务工具调用结果构造路由回答，并按状态生成数据来源标注。
     */
    public static RoutedAnswer fromTool(ToolConversation conv) {
        String source = buildDataSource(conv);
        // NEED_CONFIRM 时 reply 为空，回退为确认摘要（口语化文案）返回给前端展示
        String answer = (conv.reply() != null && !conv.reply().isBlank())
                ? conv.reply()
                : conv.summary();
        return new RoutedAnswer(
                QueryRouteType.BUSINESS_DATA.getCode(),
                QueryRouteType.BUSINESS_DATA.getDisplayName(),
                conv.status(),
                answer,
                source,
                conv.confirmToken(),
                conv.confirmDetail(),
                conv.receiptNo(),
                conv.toolName(),
                null,
                null);
    }

    /**
     * 从制度知识问答结果构造路由回答，并标注知识来源。
     */
    public static RoutedAnswer knowledge(KnowledgeAnswer knowledge) {
        String source;
        if (knowledge.retrieved()) {
            List<String> docs = knowledge.sources();
            String docText = (docs == null || docs.isEmpty()) ? "相关文档" : String.join("、", docs);
            source = "知识来源：制度知识库（文档：" + docText + "）";
        } else {
            source = "知识来源：制度知识库（建设中，当前为占位回答）";
        }
        return new RoutedAnswer(
                QueryRouteType.KNOWLEDGE.getCode(),
                QueryRouteType.KNOWLEDGE.getDisplayName(),
                "REPLY",
                knowledge.content(),
                source,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * 闲聊回答，不涉及取数或检索。
     */
    public static RoutedAnswer chitchat(String answer) {
        return new RoutedAnswer(
                QueryRouteType.CHITCHAT.getCode(),
                QueryRouteType.CHITCHAT.getDisplayName(),
                "REPLY",
                answer,
                "来源：—（闲聊，未取数）",
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * 无法识别时的兜底回答。
     */
    public static RoutedAnswer unknown(String answer) {
        return new RoutedAnswer(
                QueryRouteType.UNKNOWN.getCode(),
                QueryRouteType.UNKNOWN.getDisplayName(),
                "REPLY",
                answer,
                "来源：—",
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * 业务数据路径的直接答复（如确定性构造的"请选择任务"提示）。
     */
    public static RoutedAnswer businessReply(String answer) {
        return new RoutedAnswer(
                QueryRouteType.BUSINESS_DATA.getCode(),
                QueryRouteType.BUSINESS_DATA.getDisplayName(),
                "REPLY",
                answer,
                "数据来源：业务系统（当前账号的任务）",
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * 多任务开工前的任务选择：把候选项结构化下发，App 端渲染成可选卡片，
     * 用户点选后直接进入幅宽确认，不再由模型输出冗长清单。
     */
    public static RoutedAnswer selectWork(String answer, List<Map<String, Object>> options) {
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("type", "select_work");
        detail.put("options", options);
        return new RoutedAnswer(
                QueryRouteType.BUSINESS_DATA.getCode(),
                QueryRouteType.BUSINESS_DATA.getDisplayName(),
                "REPLY",
                answer,
                "数据来源：业务系统（当前账号的任务）",
                null,
                detail,
                null,
                null,
                null,
                null);
    }

    /**
     * 超出农业服务范围或触碰安全边界时的拒答。
     */
    public static RoutedAnswer refused(String answer) {
        return new RoutedAnswer(
                QueryRouteType.UNKNOWN.getCode(),
                "超出服务范围",
                "REPLY",
                answer,
                "来源：AI 安全边界（仅回答农业相关问题）",
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * 附上所属会话 ID 与本轮耗时，返回新的结果对象（record 不可变）。
     */
    public RoutedAnswer withConversation(Long conversationId, Long costMs) {
        return new RoutedAnswer(
                routeType, routeName, status, answer, source,
                confirmToken, confirmDetail, receiptNo, toolName, costMs, conversationId);
    }

    /** 替换回答文本（用于统一清洗面向用户的输出）。 */
    public RoutedAnswer withAnswer(String newAnswer) {
        return new RoutedAnswer(
                routeType, routeName, status, newAnswer, source,
                confirmToken, confirmDetail, receiptNo, toolName, costMs, conversationId);
    }

    private static String buildDataSource(ToolConversation conv) {
        return switch (conv.status()) {
            case "REPLY" -> conv.toolName() != null
                    ? "数据来源：业务系统"
                    : "数据来源：智能助手（未调用业务工具）";
            case "NEED_CONFIRM" -> "数据来源：业务系统（等待确认）";
            case "NEED_PARAMS" -> "数据来源：业务系统（待补充信息）";
            default -> "来源：—（处理失败）";
        };
    }
}
