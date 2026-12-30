package com.agri.cms.ai.controller;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.agri.cms.ai.client.LlmClient;
import com.agri.cms.ai.guard.AiScopeGuard;
import com.agri.cms.ai.intent.IntentRecognitionService;
import com.agri.cms.ai.intent.IntentResult;
import com.agri.cms.ai.knowledge.KnowledgeDocument;
import com.agri.cms.ai.knowledge.KnowledgeQaService;
import com.agri.cms.ai.knowledge.KnowledgeRetrievalService;
import com.agri.cms.ai.prompt.AgentType;
import com.agri.cms.ai.prompt.PromptTemplateManager;
import com.agri.cms.ai.routing.QuestionRoutingService;
import com.agri.cms.ai.routing.RoutedAnswer;
import com.agri.cms.ai.tool.ToolCallingService;
import com.agri.cms.ai.tool.ToolConversation;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大模型对话测试接口。
 *
 * /llm/chat：不携带系统提示词的原始对话（A-01），仅管理员可用且受安全边界约束；
 * /llm/agent：按指定智能体加载系统提示词后对话（A-03）；
 * /llm/intent：输出结构化意图与参数，缺参时返回追问话术（A-04）。
 *
 * 生产主入口仍是 /llm/route，App / CMS 前端只对接 route 与 tool/confirm，
 * 这里的调试接口不对普通登录用户开放，避免被当成通用大模型入口。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/llm")
@Tag(name = "智能体测试")
public class LlmTestController extends BaseController {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy年MM月dd日");

    private final LlmClient llmClient;
    private final PromptTemplateManager promptTemplateManager;
    private final IntentRecognitionService intentRecognitionService;
    private final ToolCallingService toolCallingService;
    private final QuestionRoutingService questionRoutingService;
    private final KnowledgeRetrievalService knowledgeRetrievalService;
    private final KnowledgeQaService knowledgeQaService;
    private final AiScopeGuard scopeGuard;

    public LlmTestController(LlmClient llmClient,
                             PromptTemplateManager promptTemplateManager,
                             IntentRecognitionService intentRecognitionService,
                             ToolCallingService toolCallingService,
                             QuestionRoutingService questionRoutingService,
                             KnowledgeRetrievalService knowledgeRetrievalService,
                             KnowledgeQaService knowledgeQaService,
                             AiScopeGuard scopeGuard) {
        this.llmClient = llmClient;
        this.promptTemplateManager = promptTemplateManager;
        this.intentRecognitionService = intentRecognitionService;
        this.toolCallingService = toolCallingService;
        this.questionRoutingService = questionRoutingService;
        this.knowledgeRetrievalService = knowledgeRetrievalService;
        this.knowledgeQaService = knowledgeQaService;
        this.scopeGuard = scopeGuard;
    }

    /**
     * 原始对话：不携带系统提示词，保持 A-01 链路验证方式。
     *
     * 该接口没有任何业务提示词兜底，若对普通用户开放等同于开放的通用大模型，
     * 因此限制为管理员，并在调用前过一遍安全边界与农业服务范围校验。
     */
    @GetMapping("/chat")
    @PreAuthorize("@ss.hasRole('admin')")
    public AjaxResult chat(@RequestParam String message) {
        String refusal = scopeGuard.hardRefusal(message);
        if (refusal == null && !scopeGuard.isInScope(message)) {
            refusal = scopeGuard.outOfScopeReply();
        }
        if (refusal != null) {
            return AjaxResult.success("操作成功", refusal);
        }
        return AjaxResult.success("操作成功", llmClient.chat(message));
    }

    /**
     * 智能体对话：根据 agent 编号加载对应系统提示词，再与用户消息一起发给大模型。
     *
     * 系统提示词由服务端按编号加载，不接受客户端传入，避免提示词被篡改。
     */
    @GetMapping("/agent")
    @PreAuthorize("@ss.hasRole('admin')")
    public AjaxResult agent(@RequestParam String agent, @RequestParam String message) {
        AgentType type = AgentType.fromCode(agent);
        if (type == null) {
            return AjaxResult.error("未知的智能体编号：" + agent);
        }
        String refusal = scopeGuard.hardRefusal(message);
        if (refusal != null) {
            return AjaxResult.success("操作成功", refusal);
        }

        Map<String, Object> variables = new HashMap<>();
        variables.put("current_date", LocalDate.now().format(DATE_FORMATTER));
        variables.put("user_name", resolveDisplayName());
        // A-18：制度口径问答接入 A-08 真实 RAG 检索，按问题动态填充条款上下文
        if (type == AgentType.MA_03) {
            variables.put("retrieved_context", buildRetrievedContext(message));
        }

        String systemPrompt = promptTemplateManager.getSystemPrompt(type, variables);
        return AjaxResult.success("操作成功", llmClient.chat(systemPrompt, message));
    }

    /**
     * 意图识别：返回结构化意图、参数；缺参时附带一次追问话术。
     */
    @GetMapping("/intent")
    public AjaxResult intent(@RequestParam String message,
                             @RequestParam(required = false) String side) {
        IntentResult result = intentRecognitionService.recognize(message, side);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("intent", result.intent().getCode());
        data.put("intentName", result.intent().getDisplayName());
        data.put("confidence", result.confidence());
        data.put("parameters", result.parameters());
        data.put("missingParams", result.missingParams());
        data.put("needFollowUp", result.needFollowUp());
        if (result.needFollowUp()) {
            data.put("followUpQuestion", intentRecognitionService.buildFollowUpQuestion(result));
        }
        return AjaxResult.success("操作成功", data);
    }

    /**
     * 工具调用：携带工具清单请求大模型，读工具直接执行，写工具返回确认令牌。
     *
     * 系统提示词固定使用服务端模板（prompts/common/tool-orchestration.txt），
     * 不再接受客户端传入的 systemPrompt，防止通过参数改写模型行为绕过安全约束。
     */
    @GetMapping("/tool")
    @PreAuthorize("@ss.hasRole('admin')")
    public AjaxResult tool(@RequestParam String message) {
        String refusal = scopeGuard.hardRefusal(message);
        if (refusal != null) {
            return AjaxResult.success("操作成功", ToolConversation.reply(refusal));
        }
        ToolConversation result = toolCallingService.handle(null, message);
        return AjaxResult.success("操作成功", result);
    }

    /**
     * 写操作二次确认：凭确认令牌执行写工具，返回回执编号。
     * width 可选，用于覆盖确认卡片上调整过的作业幅宽（厘米）。
     */
    @GetMapping("/tool/confirm")
    public AjaxResult toolConfirm(@RequestParam String token,
                                  @RequestParam(required = false) Integer width,
                                  @RequestParam(required = false) String overridesJson) {
        java.util.Map<String, Object> overrides = new java.util.HashMap<>();
        if (width != null) {
            overrides.put("width", width);
        }
        // 确认卡片上编辑过的字段（JSON，如 {"operator":"农机手2","machine":"M005"}）
        if (overridesJson != null && !overridesJson.isBlank()) {
            try {
                java.util.Map<String, Object> parsed = new com.fasterxml.jackson.databind.ObjectMapper()
                        .readValue(overridesJson,
                                new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() { });
                if (parsed != null) {
                    parsed.forEach((k, v) -> {
                        if (k != null && v != null) {
                            overrides.put(k, v);
                        }
                    });
                }
            } catch (Exception e) {
                return AjaxResult.error("确认参数格式不正确，请刷新后重试");
            }
        }
        ToolConversation result = toolCallingService.confirm(token, overrides);
        if ("FAILED".equals(result.status())) {
            return AjaxResult.error(result.reply());
        }
        return AjaxResult.success("操作成功", result);
    }

    /**
     * 两类问答路由：业务数据问答走工具取数，制度知识问答走知识库，分别标注来源。
     * 传 conversationId 续接已有会话，不传则新建会话。
     */
    @GetMapping("/route")
    public AjaxResult route(@RequestParam String message,
                            @RequestParam(required = false) String side,
                            @RequestParam(required = false) Long conversationId,
                            @RequestParam(required = false) String agent) {
        // agent 指定本次由哪个智能体处理（MA-01 调度建议 / MA-02 异常研判 …），
        // 为空时走通用引擎；指定后按该智能体加载提示词并收敛可用工具。
        RoutedAnswer answer = questionRoutingService.route(message, side, conversationId, agent);
        return AjaxResult.success("操作成功", answer);
    }

    public record WorkStartRequest(String farmWorkId, int widthCm, BigDecimal reportedAreaMu) { }

    @PostMapping("/work/start/prepare")
    @PreAuthorize("isAuthenticated()")
    public AjaxResult prepareWorkStart(@RequestBody WorkStartRequest request) {
        return AjaxResult.success(questionRoutingService.prepareWorkStart(
                request.farmWorkId(), request.widthCm(), request.reportedAreaMu()));
    }

    /**
     * 按用户问题检索制度条款，组装成提示词所需的参考上下文。
     * 无命中或异常时返回明确的"未覆盖"说明，由提示词约束模型不强行作答。
     */
    private String buildRetrievedContext(String question) {
        try {
            List<KnowledgeDocument> docs = knowledgeRetrievalService.retrieve(question);
            if (docs.isEmpty()) {
                return "（未检索到与该问题相关的制度条款，请按现有资料未覆盖处理）";
            }
            return knowledgeQaService.buildContext(docs);
        } catch (Exception e) {
            return "（制度资料检索失败，请按现有资料未覆盖处理）";
        }
    }

    /**
     * 取当前登录用户昵称，取不到时用通用称呼兜底。
     */
    private String resolveDisplayName() {
        try {
            String nickName = getLoginUser().getUser().getNickName();
            return (nickName == null || nickName.isBlank()) ? "用户" : nickName;
        } catch (Exception e) {
            return "用户";
        }
    }
}
