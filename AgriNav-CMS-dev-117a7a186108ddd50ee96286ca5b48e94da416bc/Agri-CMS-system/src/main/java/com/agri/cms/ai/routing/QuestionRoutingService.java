package com.agri.cms.ai.routing;

import com.agri.cms.ai.agent.TaskCard;
import com.agri.cms.ai.agent.TaskQueryResult;
import com.agri.cms.ai.agent.TaskQueryService;
import com.agri.cms.ai.agent.WorkOrderService;
import com.agri.cms.ai.client.LlmClient;
import com.agri.cms.ai.conversation.AgentConversation;
import com.agri.cms.ai.conversation.AgentConversationMessage;
import com.agri.cms.ai.conversation.ConversationService;
import com.agri.cms.ai.guard.AiScopeGuard;
import com.agri.cms.ai.intent.IntentRecognitionService;
import com.agri.cms.ai.intent.IntentResult;
import com.agri.cms.ai.intent.IntentType;
import com.agri.cms.ai.knowledge.KnowledgeQaService;
import com.agri.cms.ai.tool.ToolCallingService;
import com.agri.cms.ai.tool.ToolConversation;
import com.agri.cms.common.utils.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 问答路由编排服务（A-07，A-10 接入会话留存）。
 *
 * 先做意图识别，再把问题分发到对应链路：
 * 业务数据问答走工具调用，制度知识问答走知识库，闲聊直接对话，未知走兜底；
 * 每条回答都带明确的来源标注。同时把每一轮问与答归入会话留存，
 * 前端可凭 conversationId 续接同一会话。
 *
 * @author agrinav
 */
@Service
public class QuestionRoutingService {

    private static final Logger log = LoggerFactory.getLogger(QuestionRoutingService.class);

    private final IntentRecognitionService intentRecognitionService;
    private final ToolCallingService toolCallingService;
    private final KnowledgeQaService knowledgeQaService;
    private final LlmClient llmClient;
    private final ConversationService conversationService;
    private final TaskQueryService taskQueryService;
    private final WorkOrderService workOrderService;
    private final AiScopeGuard scopeGuard;

    public QuestionRoutingService(IntentRecognitionService intentRecognitionService,
                                  ToolCallingService toolCallingService,
                                  KnowledgeQaService knowledgeQaService,
                                  LlmClient llmClient,
                                  ConversationService conversationService,
                                  TaskQueryService taskQueryService,
                                  WorkOrderService workOrderService,
                                  AiScopeGuard scopeGuard) {
        this.intentRecognitionService = intentRecognitionService;
        this.toolCallingService = toolCallingService;
        this.knowledgeQaService = knowledgeQaService;
        this.llmClient = llmClient;
        this.conversationService = conversationService;
        this.taskQueryService = taskQueryService;
        this.workOrderService = workOrderService;
        this.scopeGuard = scopeGuard;
    }

    /**
     * 路由处理用户问题，不限制所属端，自动新建会话。
     */
    public RoutedAnswer route(String message) {
        return route(message, null, null);
    }

    /**
     * 路由处理用户问题，自动新建会话。
     */
    public RoutedAnswer route(String message, String side) {
        return route(message, side, null);
    }

    /**
     * 路由处理用户问题，并归入指定会话。
     *
     * @param message        用户问题
     * @param side           所属端 ag / ma，可空
     * @param conversationId 会话 ID，为空则新建会话
     */
    public RoutedAnswer route(String message, String side, Long conversationId) {
        long start = System.currentTimeMillis();
        if (message == null || message.isBlank()) {
            return RoutedAnswer.unknown("请输入你的问题。");
        }

        // 1. 续接或新建会话，先留存用户提问
        AgentConversation conversation =
                conversationService.getOrCreateConversation(conversationId, message, side);
        // 取最近若干轮历史（当前消息尚未落库，不会重复），用于多轮上下文续接
        List<AgentConversationMessage> history =
                conversationService.getRecentMessages(conversation.getId(), 12);
        conversationService.saveUserMessage(conversation.getId(), message);

        // 2. 意图识别 + 路由分发，得到带来源标注的回答
        RoutedAnswer answer = doRoute(message, side, history);

        // 3. 留存助手回答并刷新会话计数，最后把会话 ID 与耗时回传给前端
        long costMs = System.currentTimeMillis() - start;
        conversationService.saveAssistantMessage(conversation.getId(), answer);
        conversationService.touchAfterRound(conversation.getId());
        return answer.withConversation(conversation.getId(), costMs);
    }

    /**
     * 意图识别并按路由类型分发到对应链路。
     */
    private RoutedAnswer doRoute(String message, String side, List<AgentConversationMessage> history) {
        // 0. 服务范围与安全边界：违法有害、越权隐私、高危农事直接拒绝，不调用大模型
        String hardRefusal = scopeGuard.hardRefusal(message);
        if (hardRefusal != null) {
            log.info("消息命中安全边界，直接拒答");
            return RoutedAnswer.refused(hardRefusal);
        }

        IntentResult intent = intentRecognitionService.recognize(message, side, history);
        QueryRouteType routeType = QueryRouteType.fromIntent(intent.intent());
        log.info("问答路由：意图={} 路由类型={}", intent.intent().getCode(), routeType.getCode());

        // 1. 农业服务范围校验：与农业无关的问题礼貌拒答（简短续答与问候语放行）
        if (!scopeGuard.isInScope(message) && !scopeGuard.isContinuation(message, history)) {
            log.info("消息超出农业服务范围，直接拒答");
            return RoutedAnswer.refused(scopeGuard.outOfScopeReply());
        }

        return switch (routeType) {
            case BUSINESS_DATA -> handleBusinessData(intent, message, history);
            case KNOWLEDGE ->
                    RoutedAnswer.knowledge(knowledgeQaService.answer(message));
            case CHITCHAT ->
                    RoutedAnswer.chitchat(llmClient.chat(message));
            case UNKNOWN ->
                    RoutedAnswer.unknown("抱歉，我暂时无法理解这个问题，你可以换个说法，或联系人工客服。");
        };
    }

    /** 默认作业幅宽（厘米），与 StartWorkTool 保持一致 */
    private static final int DEFAULT_WIDTH = 200;

    /** 从用户原话里识别作业幅宽，如「幅宽 300」「300厘米」「3米」 */
    private static final Pattern WIDTH_CM = Pattern.compile("(\\d{2,3})\\s*(?:厘米|cm|CM|公分)");
    private static final Pattern WIDTH_M = Pattern.compile("(\\d(?:\\.\\d)?)\\s*(?:米|m)(?![m])");
    private static final Pattern WIDTH_KEYWORD = Pattern.compile("幅宽\\s*(?:调到|设为|改成|为|是)?\\s*(\\d{2,3})");

    /**
     * 业务数据问答：对「开始作业」做确定性处理，其余交给大模型工具调用。
     *
     * 开启作业时，先看当前用户名下的任务：
     * - 只有 1 个任务：直接把该任务的地块/类型/默认幅宽预填成确认卡片，不让用户再报参数；
     * - 有多个任务：把任务清单作为上下文交给模型，由模型追问"选哪一个"；
     * - 没有任务：走普通工具调用（会提示无任务）。
     */
    private RoutedAnswer handleBusinessData(IntentResult intent, String message,
                                            List<AgentConversationMessage> history) {
        if (intent.intent() != IntentType.START_WORK) {
            return RoutedAnswer.fromTool(toolCallingService.handle(null, message, history));
        }

        List<TaskCard> myTasks;
        String userId;
        try {
            userId = String.valueOf(SecurityUtils.getUserId());
            TaskQueryResult tasks = taskQueryService.queryTasks(userId, null, null);
            myTasks = tasks.myTasks();
        } catch (Exception e) {
            log.warn("开工前查询我的任务失败，退回模型工具调用：{}", e.getMessage());
            return RoutedAnswer.fromTool(toolCallingService.handle(null, message, history));
        }

        if (myTasks == null || myTasks.isEmpty()) {
            return RoutedAnswer.fromTool(toolCallingService.handle(null, message, history));
        }

        // 已有进行中的作业单时直接提示，避免确认后才失败
        if (workOrderService.findActiveWorkOrder(userId) != null) {
            return RoutedAnswer.businessReply(
                    "你当前已经有一个进行中的作业单，请先结束当前作业，再开始新的作业。");
        }

        // 单任务：直接预填确认卡片
        if (myTasks.size() == 1) {
            return buildStartWorkConfirm(myTasks.get(0), message, history);
        }

        // 多任务：把清单交给模型，让它引导用户选择
        String context = buildMyTasksContext(myTasks);
        return RoutedAnswer.fromTool(toolCallingService.handle(null, message, history, context));
    }

    /**
     * 用唯一任务预填开工确认卡片，幅宽默认 200，用户可在卡片上调整。
     */
    private RoutedAnswer buildStartWorkConfirm(TaskCard card, String message,
                                               List<AgentConversationMessage> history) {
        Long workType = taskQueryService.pricingTypeOf(card.workTypeId());
        if (card.landPlotId() == null || workType == null) {
            // 任务缺少地块或作业类型映射，交给模型兜底
            return RoutedAnswer.fromTool(toolCallingService.handle(null, message, history));
        }

        int width = resolveWidthFromMessage(message);

        Map<String, Object> args = new LinkedHashMap<>();
        args.put("plot_id", card.landPlotId());
        args.put("work_no", card.farmWorkId());
        args.put("work_type", workType);
        args.put("width", width);

        ToolConversation conv = toolCallingService.proposeWrite("start_work", args);

        Map<String, Object> detail = new LinkedHashMap<>();
        if (conv.confirmDetail() != null) {
            detail.putAll(conv.confirmDetail());
        }
        // 补齐任务卡片字段，让确认卡片与任务卡片信息一致
        detail.put("type", "start_work");
        detail.put("workNo", card.farmWorkId());
        detail.put("workName", card.workName());
        detail.put("workTypeName", card.workTypeName());
        detail.put("plotName", card.landPlotName());
        detail.put("plotAddress", card.landAddress());
        detail.put("area", card.area());
        detail.put("unitPrice", card.unitPrice());
        detail.put("estimatedAmount", card.estimatedAmount());
        detail.put("deadline", card.endTime());
        detail.put("width", width);
        detail.put("widthDefault", DEFAULT_WIDTH);

        ToolConversation enriched = new ToolConversation(
                conv.status(), conv.reply(), conv.confirmToken(), conv.summary(),
                detail, conv.receiptNo(), conv.toolName(), conv.toolArguments());
        return RoutedAnswer.fromTool(enriched);
    }

    /**
     * 把"我的任务"整理成模型可读的上下文，多任务时由模型引导用户选择。
     */
    private String buildMyTasksContext(List<TaskCard> tasks) {
        StringBuilder sb = new StringBuilder("当前登录用户名下的作业任务（请据此直接补齐参数，不要反问地块编号）：\n");
        int i = 1;
        for (TaskCard card : tasks) {
            Long workType = taskQueryService.pricingTypeOf(card.workTypeId());
            sb.append(i++).append(". 任务编号 ").append(card.farmWorkId())
                    .append("，名称：").append(card.workName());
            if (card.workTypeName() != null) {
                sb.append("，作业类型：").append(card.workTypeName());
            }
            if (workType != null) {
                sb.append("（start_work 的 work_type=").append(workType).append("）");
            }
            if (card.landPlotId() != null) {
                sb.append("，plot_id=").append(card.landPlotId());
            }
            if (card.landPlotName() != null) {
                sb.append("，地块：").append(card.landPlotName());
            }
            sb.append('\n');
        }
        sb.append("用户未指定具体任务且任务多于 1 个时，先简短列出任务让用户选择，不要一次性展开所有细节。");
        return sb.toString();
    }

    /**
     * 从用户原话解析作业幅宽：支持「幅宽 300」「300厘米」「3米」，缺省 200 厘米。
     */
    private int resolveWidthFromMessage(String message) {
        if (message != null) {
            Matcher keyword = WIDTH_KEYWORD.matcher(message);
            if (keyword.find()) {
                return Integer.parseInt(keyword.group(1));
            }
            Matcher cm = WIDTH_CM.matcher(message);
            if (cm.find()) {
                return Integer.parseInt(cm.group(1));
            }
            Matcher meter = WIDTH_M.matcher(message);
            if (meter.find()) {
                return (int) Math.round(Double.parseDouble(meter.group(1)) * 100);
            }
        }
        return DEFAULT_WIDTH;
    }
}
