package com.agri.cms.ai.tool;

import com.agri.cms.ai.audit.AgentAuditLog;
import com.agri.cms.ai.audit.AuditLogService;
import com.agri.cms.ai.client.DsmlSanitizer;
import com.agri.cms.ai.client.LlmClient;
import com.agri.cms.ai.conversation.AgentConversationMessage;
import com.agri.cms.ai.model.ChatCompletionResponse;
import com.agri.cms.ai.model.ChatMessage;
import com.agri.cms.ai.model.ToolCall;
import com.agri.cms.ai.model.ToolDefinition;
import com.agri.cms.ai.prompt.PromptTemplateManager;
import com.agri.cms.common.utils.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * 工具调用编排服务（A-05），并在 A-06 接入指令审计。
 *
 * 在大模型与业务工具之间完成一轮闭环：
 * 1. 携带工具清单请求大模型，模型自主决定直接回答或调用工具；
 * 2. 读工具：参数校验通过后直接执行，结果回传模型生成自然语言；
 * 3. 写工具：参数校验通过后不立即执行，返回确认令牌，由用户二次确认；
 * 4. 确认接口凭令牌执行写工具，生成回执编号并返回。
 *
 * 每一轮处理（含确认）都会异步写入审计表，可追溯用户、指令、工具与结果。
 *
 * @author agrinav
 */
@Service
public class ToolCallingService {

    private static final Logger log = LoggerFactory.getLogger(ToolCallingService.class);

    /** 默认工具调度提示词：用户未显式提供系统提示词时加载，强化口语意图识别 */
    private static final String DEFAULT_TOOL_PROMPT_PATH = "prompts/common/tool-orchestration.txt";

    /** 单条用户消息最多允许的「模型请求 → 工具结果」往返轮数，防止模型无限调用工具 */
    private static final int MAX_TOOL_ROUNDS = 4;

    private final LlmClient llmClient;
    private final ToolRegistry toolRegistry;
    private final ToolArgumentValidator argumentValidator;
    private final ConfirmationManager confirmationManager;
    private final AuditLogService auditLogService;
    private final ToolAccessControl accessControl;
    private final PromptTemplateManager promptTemplateManager;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ToolCallingService(LlmClient llmClient,
                              ToolRegistry toolRegistry,
                              ToolArgumentValidator argumentValidator,
                              ConfirmationManager confirmationManager,
                              AuditLogService auditLogService,
                              ToolAccessControl accessControl,
                              PromptTemplateManager promptTemplateManager) {
        this.llmClient = llmClient;
        this.toolRegistry = toolRegistry;
        this.argumentValidator = argumentValidator;
        this.confirmationManager = confirmationManager;
        this.auditLogService = auditLogService;
        this.accessControl = accessControl;
        this.promptTemplateManager = promptTemplateManager;
    }

    /**
     * 处理用户消息，可携带系统提示词。
     */
    public ToolConversation handle(String systemPrompt, String userMessage) {
        return handle(systemPrompt, userMessage, List.of());
    }

    /**
     * 处理用户消息，携带会话历史以支持多轮追问补参。
     *
     * @param systemPrompt 系统提示词，可空
     * @param userMessage  当前用户输入
     * @param history      最近若干轮会话消息（按时间正序），可空
     */
    public ToolConversation handle(String systemPrompt, String userMessage,
                                   List<AgentConversationMessage> history) {
        return handle(systemPrompt, userMessage, history, null);
    }

    /**
     * 处理用户消息，并在系统提示词后追加本轮业务上下文（如当前用户名下的任务清单），
     * 让模型能直接补齐地块、作业类型等参数，而不是反问用户。
     */
    public ToolConversation handle(String systemPrompt, String userMessage,
                                   List<AgentConversationMessage> history,
                                   String extraContext) {
        long startNanos = System.nanoTime();
        List<ChatMessage> messages = new ArrayList<>();
        // 工具调度规则（选工具、写参数、不得臆造工具名）必须始终存在；
        // 智能体的角色提示词属于"附加人格"，不能整体替换掉它，
        // 否则模型会丢掉函数调用规范（实测 MA-04 会把未解析的调用标记直接吐进回答）。
        String toolRulePrompt = promptTemplateManager.renderTemplate(DEFAULT_TOOL_PROMPT_PATH, Map.of());
        String agentPrompt = (systemPrompt != null && !systemPrompt.isBlank()) ? systemPrompt : null;
        StringBuilder systemText = new StringBuilder();
        if (toolRulePrompt != null && !toolRulePrompt.isBlank()) {
            systemText.append(toolRulePrompt);
        }
        if (agentPrompt != null) {
            systemText.append("\n\n【当前智能体角色】\n").append(agentPrompt);
        }
        if (systemText.length() > 0) {
            messages.add(ChatMessage.system(systemText.toString()));
        }
        // 明确告知当前端：提示词里同时写了 App 与管理端两套规则，模型需要知道该套用哪一条，
        // 否则管理端问「某机手的任务」时会被误判成 App 端而拒绝（实测踩过）。
        String currentSide = AiSideContext.get();
        if (AiSideContext.APP.equals(currentSide)) {
            messages.add(ChatMessage.system(
                    "当前会话所属端：App 机手端（ag）。\n"
                            + "视角与措辞：第一人称、口语化、面向操作。只讲「你的」任务/作业单/结算/轨迹，"
                            + "给出可直接执行的步骤（在哪点、填什么、注意什么）。\n"
                            + "权限：只能查询当前登录用户本人的数据；问到其他机手的数据时，回答"
                            + "「我只能查询你本人的数据，其他人的数据请登录管理端查看」，不要调用查询工具。"));
        } else {
            messages.add(ChatMessage.system(
                    "当前会话所属端：管理端 Web（ma）。\n"
                            + "视角与措辞：管理视角，给汇总、判断依据与下一步去处。用户是管理者不是干活的机手，"
                            + "因此不要出现「你名下」这类机手话术，也不要建议管理者自己去认领或执行作业；需要动手时指向对应页面，由机手或经办人操作。\n"
                            + "当前业务流程是管理员/队长直接派单：派单提交后立即生效并进入进行中，不存在机手接单、认领或待接单环节。"
                            + "未派单的农活统一称「待派单」，已派单的农活称「已派单」或「进行中」；回答中不要使用「可接单」「待接单」「接单」「认领」等旧说法，也不要调用 claim_task。\n"
                            + "可以查询权限范围内其他机手的数据：问「某机手/编号/手机号后四位 的任务」时，"
                            + "必须调用 query_operator_tasks，operator_name 传用户给出的姓名或编号"
                            + "（如「2387」「田野通2387」「张三」），工具会模糊匹配、查不到时明确返回未找到。\n"
                            + "禁止回答「只能查询你本人的数据」这类 App 端话术。"));
        }
        // 业务上下文（确定性数据）放在用户消息前，降低模型臆造概率
        if (extraContext != null && !extraContext.isBlank()) {
            messages.add(ChatMessage.system(extraContext));
        }
        // 拼接历史消息，让模型理解用户当前输入是在回答上一轮追问
        if (history != null) {
            for (AgentConversationMessage msg : history) {
                if (msg.getContent() == null || msg.getContent().isBlank()) {
                    continue;
                }
                if ("assistant".equalsIgnoreCase(msg.getRole())) {
                    // 旧会话里可能存过模型泄漏的 DSML 工具标记，回灌给模型前先清理
                    String cleaned = DsmlSanitizer.clean(msg.getContent());
                    if (!cleaned.isBlank()) {
                        messages.add(ChatMessage.assistant(cleaned));
                    }
                } else {
                    messages.add(ChatMessage.user(msg.getContent()));
                }
            }
        }
        messages.add(ChatMessage.user(userMessage));

        ToolConversation result = run(messages);
        writeAudit(userMessage, result, elapsedMillis(startNanos));
        return result;
    }

    /**
     * 用户确认后执行写操作，返回执行结果与回执编号。
     */
    public ToolConversation confirm(String confirmToken) {
        return confirm(confirmToken, Map.of());
    }

    /**
     * 用户确认后执行写操作，可用 overrides 覆盖确认卡片上编辑过的参数（如作业幅宽）。
     */
    public ToolConversation confirm(String confirmToken, Map<String, Object> overrides) {
        long startNanos = System.nanoTime();
        // 先查看令牌但不消费：确认参数校验失败时保留令牌，用户可以改完再点确认，不必重新发起
        PendingConfirmation pending = confirmationManager.peek(confirmToken);
        if (pending == null) {
            ToolConversation result = ToolConversation.failed("确认令牌无效或已过期，请重新发起操作");
            writeAudit("确认执行写操作（令牌已失效）", result, elapsedMillis(startNanos));
            return result;
        }

        AgentTool tool = toolRegistry.getTool(pending.toolName());
        if (tool == null) {
            ToolConversation result = ToolConversation.failed("待执行的工具已不存在");
            writeAudit(pending.summary(), result, elapsedMillis(startNanos));
            return result;
        }

        // 确认执行前再次校验权限，防止越权确认
        if (!accessControl.canAccess(tool)) {
            ToolConversation result = ToolConversation.failed(accessControl.denyReason(tool));
            writeAudit(pending.summary(), result, elapsedMillis(startNanos));
            return result;
        }

        // 合并用户在确认卡片上修改过的参数
        Map<String, Object> arguments = new java.util.LinkedHashMap<>(pending.arguments());
        if (overrides != null) {
            overrides.forEach((k, v) -> {
                if (v != null) {
                    arguments.put(k, v);
                }
            });
        }

        // 预校验：确认卡片上改过的参数不合法时，保留令牌并把原因返回给用户
        String invalid = tool.validateForWrite(arguments);
        if (invalid != null && !invalid.isBlank()) {
            ToolConversation conv = ToolConversation.failed(
                    "操作未成功：" + invalid)
                    .withTool(tool.name(), writeArguments(arguments));
            writeAudit(pending.summary(), conv, elapsedMillis(startNanos));
            return conv;
        }

        // 校验通过后再真正消费令牌，防止重复提交
        PendingConfirmation consumed = confirmationManager.consume(confirmToken);
        if (consumed == null) {
            ToolConversation result = ToolConversation.failed("确认令牌无效或已过期，请重新发起操作");
            writeAudit("确认执行写操作（令牌已失效）", result, elapsedMillis(startNanos));
            return result;
        }

        ToolResult result = tool.execute(arguments);
        if (!result.success()) {
            ToolConversation conv = ToolConversation.failed(
                    "操作未成功：" + result.errorMessage())
                    .withTool(tool.name(), writeArguments(arguments));
            writeAudit(pending.summary(), conv, elapsedMillis(startNanos));
            return conv;
        }

        log.info("写操作确认执行完成：{} 回执={}", tool.name(), result.receiptNo());
        ToolConversation conv = new ToolConversation(
                "REPLY", result.content(), null, null, null,
                result.receiptNo(), tool.name(), writeArguments(arguments));
        writeAudit(pending.summary(), conv, elapsedMillis(startNanos));
        return conv;
    }

    /**
     * 直接登记一笔待确认的写操作（不经过大模型），用于业务服务确定性预填参数后请求用户确认。
     *
     * @param toolName  工具名
     * @param arguments 已填好的调用参数
     * @return 携带确认令牌与确认卡片数据的会话结果；参数非法时返回失败
     */
    public ToolConversation proposeWrite(String toolName, Map<String, Object> arguments) {
        AgentTool tool = toolRegistry.getTool(toolName);
        if (tool == null) {
            return ToolConversation.failed("待执行的工具不存在");
        }
        if (!accessControl.canAccess(tool)) {
            return ToolConversation.failed(accessControl.denyReason(tool));
        }
        // 与模型发起的写操作保持同样的预校验：目标对象不成立时不登记确认令牌
        String invalid = tool.validateForWrite(arguments);
        if (invalid != null && !invalid.isBlank()) {
            return ToolConversation.failed(invalid).withTool(tool.name(), writeArguments(arguments));
        }
        String summary = tool.buildSummary(arguments);
        if (summary == null || summary.isBlank()) {
            summary = buildSummary(tool, arguments);
        }
        Map<String, Object> detail = tool.buildConfirmDetail(arguments);
        String token = confirmationManager
                .register(PendingConfirmation.of(tool.name(), arguments, summary));
        log.info("确定性写操作等待确认：{} 确认令牌={}", tool.name(), token);
        return ToolConversation.needConfirm(token, summary, detail)
                .withTool(tool.name(), writeArguments(arguments));
    }

    /**
     * 执行带工具的模型交互。
     *
     * 读工具执行后把结果作为 tool 消息回传，并**继续携带完整的工具清单**再次请求模型：
     * 模型既可以基于结果生成最终回答，也可以继续调用其他读工具（如先查结算单、再查明细）。
     * 每次请求都带 tools 是必须的——DeepSeek 新版模型在「带工具调用历史但不带 tools」的请求里，
     * 会把原生 DSML 调用标记直接写进 content，前端就会看到一段工具标记而不是回答。
     * 写工具仍然只登记确认令牌，不在此处执行。
     */
    private ToolConversation run(List<ChatMessage> messages) {
        // 只把当前用户有权限、且适用于当前端的工具下发给大模型，模型看不到无权/不适用的工具
        // 例：query_operator_tasks 只声明 ma，App 端（ag）提问时它不会出现在工具列表里，
        // 因此 App 端无法查询他人数据。
        String side = AiSideContext.get();
        // 当前智能体声明的工具集合（null 表示不限制），按角色收敛能力：
        // 例如调度建议 Agent 拿不到异常研判类工具，异常研判 Agent 也拿不到派单工具。
        Set<String> agentTools = AiAgentContext.allowedTools();
        List<AgentTool> accessible = accessControl.accessibleTools(toolRegistry.listTools())
                .stream()
                .filter(tool -> tool.sides() == null || tool.sides().isEmpty() || tool.sides().contains(side))
                .filter(tool -> agentTools == null || agentTools.contains(tool.name()))
                .toList();
        List<ToolDefinition> tools = toolRegistry.toDefinitions(accessible);

        // 最后一次读工具的兜底会话：模型最终不可用时，至少把工具结果原文返回给用户
        ToolConversation lastRead = null;

        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            ChatCompletionResponse response = llmClient.exchange(messages, tools);
            if (response == null) {
                if (lastRead != null) {
                    return lastRead;
                }
                return ToolConversation.failed("智能助手暂时无法响应，请稍后再试");
            }

            ChatMessage message = response.choices().get(0).message();
            List<ToolCall> toolCalls = message.toolCalls();
            if (toolCalls == null || toolCalls.isEmpty()) {
                // 模型未调用工具，直接返回文本（过滤偶发泄漏的 DSML 标记）
                String content = DsmlSanitizer.clean(message.content());
                if (content == null || content.isBlank()) {
                    if (lastRead != null) {
                        return lastRead;
                    }
                    return ToolConversation.failed("智能助手没有返回有效回答，请稍后再试");
                }
                ToolConversation reply = ToolConversation.reply(content);
                return lastRead != null
                        ? reply.withTool(lastRead.toolName(), lastRead.toolArguments())
                        : reply;
            }

            // 保留 assistant 的工具调用消息，便于后续回传
            messages.add(ChatMessage.assistant(toolCalls));
            for (ToolCall call : toolCalls) {
                String rawArguments = call.function().arguments();
                AgentTool tool = toolRegistry.getTool(call.function().name());
                if (tool == null) {
                return ToolConversation.failed("我暂时无法完成这个操作，请换个说法再试试。");
                }

                Map<String, Object> arguments = parseArguments(rawArguments);

                // 执行前权限兜底校验：即使模型经工具清单过滤，也防止直接调用越权工具
                if (!accessControl.canAccess(tool)) {
                    log.warn("越权工具调用被拒绝：用户={} 工具={}", SecurityUtils.getUsername(), tool.name());
                    return ToolConversation.failed(accessControl.denyReason(tool));
                }

                List<String> missing = argumentValidator.validate(tool, arguments);
                if (!missing.isEmpty()) {
                    List<String> labels = new ArrayList<>();
                    for (String name : missing) {
                        String label = friendlyParameterLabel(name);
                        if (!labels.contains(label)) {
                            labels.add(label);
                        }
                    }
                    return ToolConversation.needParams("还需要补充：" + String.join("、", labels)
                            + "。请补充后再试。").withTool(tool.name(), rawArguments);
                }

                if (tool.isWriteOperation()) {
                    // 写操作预校验：目标对象/参数语义不成立时直接回失败，不登记确认令牌
                    String invalid = tool.validateForWrite(arguments);
                    if (invalid != null && !invalid.isBlank()) {
                        return ToolConversation.failed(invalid).withTool(tool.name(), rawArguments);
                    }
                    // 写操作：登记待确认，等待用户二次确认；摘要优先用工具提供的口语化文案
                    String summary = tool.buildSummary(arguments);
                    if (summary == null || summary.isBlank()) {
                        summary = buildSummary(tool, arguments);
                    }
                    Map<String, Object> detail = tool.buildConfirmDetail(arguments);
                    String token = confirmationManager
                            .register(PendingConfirmation.of(tool.name(), arguments, summary));
                    log.info("写操作等待确认：{} 确认令牌={}", tool.name(), token);
                    return ToolConversation.needConfirm(token, summary, detail)
                            .withTool(tool.name(), rawArguments);
                }

                // 读操作：执行并把结果作为 tool 消息回传，下一轮继续请求模型（仍携带 tools）
                ToolResult result = tool.execute(arguments);
                String toolContent = result.success()
                        ? result.content()
                        : "工具执行失败：" + result.errorMessage();
                messages.add(ChatMessage.tool(call.id(), toolContent));
                lastRead = ToolConversation.reply(result.success() ? result.content() : toolContent)
                        .withTool(tool.name(), rawArguments);

                // 约定固定格式的工具直接用原文答复，避免模型改写导致样式漂移
                if (tool.usesRawResult() && result.success()) {
                    return lastRead;
                }
            }
        }

        // 工具往返轮数达到上限：返回最后一次工具结果，避免用户只看到异常
        if (lastRead != null) {
            return lastRead;
        }
        return ToolConversation.failed("工具调用次数过多，请缩小问题范围后重试");
    }

    /**
     * 统一构建并异步写入审计记录，审计本身异常不影响主流程。
     */
    private void writeAudit(String userMessage, ToolConversation result, long costMs) {
        try {
            AgentAuditLog auditLog = new AgentAuditLog();
            // 端与意图必须落库，否则运行监控页的「端 / 意图」两列为空、按它们筛选也无效
            auditLog.setSide(AiSideContext.get());
            auditLog.setIntent(AiIntentContext.get());
            auditLog.setMessage(userMessage);
            auditLog.setStatus(result.status());
            auditLog.setReply(result.reply());
            auditLog.setReceiptNo(result.receiptNo());
            auditLog.setToolName(result.toolName());
            auditLog.setToolArguments(result.toolArguments());
            if (result.summary() != null) {
                auditLog.setToolResult(result.summary());
            }
            if ("FAILED".equals(result.status())) {
                auditLog.setErrorMsg(result.reply());
            }
            auditLog.setCostMs(costMs);
            auditLogService.record(auditLog);
        } catch (Exception e) {
            log.warn("写入审计记录时发生异常：{}", e.getMessage());
        }
    }

    /**
     * 解析模型给出的工具参数 JSON，解析失败返回空 Map，由校验环节触发缺参提示。
     */
    private Map<String, Object> parseArguments(String argumentsJson) {
        try {
            return objectMapper.readValue(argumentsJson, Map.class);
        } catch (Exception e) {
            log.warn("工具参数 JSON 解析失败：{}，原文：{}", e.getMessage(), argumentsJson);
            return Map.of();
        }
    }

    /**
     * 把参数 Map 序列化为 JSON 字符串用于审计，失败时返回兜底文本。
     */
    private String writeArguments(Map<String, Object> arguments) {
        try {
            return objectMapper.writeValueAsString(arguments);
        } catch (Exception e) {
            return String.valueOf(arguments);
        }
    }

    /**
     * 生成写操作的确认摘要。
     */
    private String buildSummary(AgentTool tool, Map<String, Object> arguments) {
        return "请确认是否执行本次操作？确认后将写入业务数据。";
    }

    /** 把内部参数名换成普通人能看懂的中文，避免在回复中暴露字段名。 */
    private static String friendlyParameterLabel(String name) {
        if (name == null) {
            return "必要信息";
        }
        return switch (name) {
            case "farm_work_id" -> "农活";
            case "work_type" -> "作业类型";
            case "plot_id" -> "地块";
            case "work_no" -> "作业单号";
            case "width" -> "作业幅宽";
            case "reported_area" -> "上报面积";
            case "trajectory_info_id" -> "作业单";
            case "description" -> "异常描述";
            case "alert_type" -> "异常类型";
            case "work_order_id" -> "关联作业单";
            case "occur_time" -> "发生时间";
            case "entity" -> "业务类型";
            case "action" -> "操作";
            case "id" -> "业务编号";
            case "data" -> "业务信息";
            case "operator_name" -> "机手姓名";
            case "operator_id" -> "机手";
            case "machine_id" -> "农机";
            case "deadline" -> "截止时间";
            case "unit_price" -> "单价";
            case "remark" -> "备注";
            case "longitude" -> "经度";
            case "latitude" -> "纬度";
            case "plot_name" -> "地块名称";
            default -> "必要信息";
        };
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
