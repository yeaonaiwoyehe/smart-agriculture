package com.agri.cms.ai.knowledge;

import com.agri.cms.ai.client.LlmClient;
import com.agri.cms.ai.knowledge.mapper.KnowledgeMetaMapper;
import com.agri.cms.ai.knowledge.trace.KnowledgeTraceService;
import com.agri.cms.ai.learning.LearningCollectService;
import com.agri.cms.common.utils.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/**
 * 制度知识问答服务（A-08 RAG，A-22 接入自学习未命中判定）。
 *
 * 处理流程：先检索相关文档切片，再由大模型判断参考资料是否足以回答：
 * 足以回答则生成带来源标注的答案；不足以回答（含零命中）则把问题异步
 * 收集到自学习待学习表，并返回友好兜底。任何环节失败都不向调用方抛异常。
 *
 * @author agrinav
 */
@Service
public class KnowledgeQaService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeQaService.class);

    /** 未命中时的统一兜底话术 */
    private static final String FALLBACK_TEXT =
            "抱歉，知识库里暂时没有检索到与该问题相关的制度资料，建议你换个说法，或联系管理方、人工客服确认。";

    /**
     * 知识问答系统提示词：要求模型先判断资料是否足以回答，并以严格 JSON 输出。
     */
    private static final String SYSTEM_PROMPT = """
            你是「田界智航」农机作业管控平台的知识问答助手。请严格依据下面提供的参考资料回答用户问题。
            判断与作答规则：
            1. 先判断参考资料与用户问题是否相关、能否据此给出有依据的回应：
               - 只要存在与问题主题相关的资料，且能据此回答（包括给出明确结论、解释原因或影响因素、说明原则或范围、指出正确的处理方式或咨询途径），就把 answerable 设为 true，并在 answer 中先给结论、再简要说明依据，关键结论后用括号标注来源；
               - 不要求答案必须是一个确定的数字或唯一结论。像“没有统一或固定标准，取决于若干因素，应以某规定为准或向某方确认”这类有依据的解释，同样属于有效回答，应判为 true；
               - 只有当全部资料都与问题主题无关、没有任何可用于回应的信息时，才把 answerable 设为 false，answer 必须为空字符串 ""；此时不要解释、不要给建议、也不要复述资料，系统会自动处理；
            2. 【时效与权威性约束】（重要，避免误导）
               - 涉及政策、补贴、金额、比例、时限、申报条件的问题，只回答办理路径、所需材料、
                 查询渠道和大致适用范围，**不得给出具体金额、补贴比例、兑付时限等会随政策变动的数字**；
               - 这类回答必须以固定口径收尾：“以上为办理指引，具体标准以当地当年政策文件为准，
                 建议向当地农业农村部门或省级农机购置补贴信息公开专栏核实。”；
               - 引用平台制度类资料时注明制度名称；引用农技类资料时注明“农技参考做法，
                 具体以当地农技部门指导为准”；
               - 描述政策要求时避免使用“必须”“一定”“肯定”等绝对化表述，改用“一般要求”“通常规定”；
            3. 表达准确、条理清晰、通俗易懂，保持口径统一；
            4. 严格只输出一个 JSON 对象，不要输出任何解释，也不要使用 Markdown 代码块，格式：
               {"answerable":true,"answer":"..."}
            """;

    /** 未命中判定调用的采样温度：低温让模型严格按规则输出，减少自由发挥 */
    private static final double JUDGE_TEMPERATURE = 0.2;

    private final KnowledgeRetrievalService retrievalService;
    private final LlmClient llmClient;
    private final LearningCollectService learningCollectService;
    private final KnowledgeTraceService traceService;
    private final KnowledgeMetaMapper metaMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeQaService(KnowledgeRetrievalService retrievalService,
                              LlmClient llmClient,
                              LearningCollectService learningCollectService,
                              KnowledgeTraceService traceService,
                              KnowledgeMetaMapper metaMapper) {
        this.retrievalService = retrievalService;
        this.llmClient = llmClient;
        this.learningCollectService = learningCollectService;
        this.traceService = traceService;
        this.metaMapper = metaMapper;
    }

    /**
     * 基于知识库回答问题。
     *
     * 无论命中、未命中、模型判定不可答还是异常，都会在 finally 里落一条检索追溯
     * （切片段 ID、文档编号、分数、名次、被丢弃切片），失败不影响问答返回。
     *
     * @param question 用户问题
     * @return 知识问答结果，带来源标注；未命中或异常时为兜底结果
     */
    public KnowledgeAnswer answer(String question) {
        log.info("[A-08] 知识问答：{}", question);
        long start = System.currentTimeMillis();
        KnowledgeRetrievalResult retrieval = KnowledgeRetrievalResult.empty();
        AnswerState state = new AnswerState();
        try {
            retrieval = retrievalService.retrieveWithTrace(question);
            List<KnowledgeDocument> docs = retrieval.documents();
            if (docs.isEmpty()) {
                // 零词项命中，或命中切片全部低于相关性阈值：直接收集并兜底
                state.answerable = 0;
                collectUnanswered(question);
                return new KnowledgeAnswer(FALLBACK_TEXT, List.of(), true);
            }

            String context = buildContext(docs);
            String output = llmClient.chat(SYSTEM_PROMPT + "\n【参考资料】\n" + context, question, JUDGE_TEMPERATURE);

            String answerText;
            boolean answerable;
            try {
                JsonNode root = objectMapper.readTree(extractJson(output));
                answerable = root.path("answerable").asBoolean(false);
                answerText = root.path("answer").asText();
            } catch (Exception parseError) {
                // 模型未按 JSON 输出时保守处理：把原文当答案，不阻断、不误收集
                log.warn("[A-08] 问答 JSON 解析失败，按原文返回：{}", parseError.getMessage());
                return new KnowledgeAnswer(withFreshness(output, docs), buildSources(docs), true);
            }

            if (!answerable || answerText == null || answerText.isBlank()) {
                // 模型判定资料不足以回答：收集到自学习表并兜底
                state.answerable = 0;
                collectUnanswered(question);
                return new KnowledgeAnswer(FALLBACK_TEXT, List.of(), true);
            }

            state.answerable = 1;
            return new KnowledgeAnswer(withFreshness(answerText, docs), buildSources(docs), true);
        } catch (Exception e) {
            log.error("[A-08] 知识问答处理失败", e);
            return new KnowledgeAnswer(
                    "抱歉，知识问答服务暂时不可用，请稍后再试，或联系人工客服。",
                    List.of(), false);
        } finally {
            traceService.record(question, retrieval, state.answerable,
                    retrieval.documents().isEmpty() ? List.of() : buildSources(retrieval.documents()),
                    System.currentTimeMillis() - start);
        }
    }

    /**
     * 触发一次未命中异步收集，主线程先取好用户 ID。
     */
    private void collectUnanswered(String question) {
        learningCollectService.collect(question, currentUserIdQuietly());
    }

    /**
     * 从切片中提取去重后的来源列表。
     */
    private List<String> buildSources(List<KnowledgeDocument> docs) {
        return docs.stream()
                .map(KnowledgeDocument::source)
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .toList();
    }

    /**
     * 静默获取当前用户 ID，未登录或异常时返回 null，不阻断问答。
     */
    private Long currentUserIdQuietly() {
        try {
            return SecurityUtils.getUserId();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 把检索切片整理成带编号与来源的参考上下文。
     */
    public String buildContext(List<KnowledgeDocument> docs) {
        StringBuilder sb = new StringBuilder();
        Set<String> seen = new LinkedHashSet<>();
        int index = 1;
        for (KnowledgeDocument doc : docs) {
            sb.append("【资料").append(index++).append("】")
                    .append("来源：").append(doc.source())
                    .append("；标题：").append(doc.title()).append("\n")
                    .append(doc.content()).append("\n\n");
            if (doc.source() != null) {
                seen.add(doc.source());
            }
        }
        return sb.toString().trim();
    }

    /**
     * 从大模型输出中提取 JSON 文本：剥离可能的 Markdown 代码块，截取最外层花括号内容。
     */
    private String extractJson(String output) {
        if (output == null) {
            throw new IllegalStateException("大模型输出为空");
        }
        String text = output.trim();
        int firstBrace = text.indexOf('{');
        int lastBrace = text.lastIndexOf('}');
        if (firstBrace < 0 || lastBrace < firstBrace) {
            throw new IllegalStateException("大模型输出中未找到 JSON 对象");
        }
        return text.substring(firstBrace, lastBrace + 1);
    }

    /**
     * 可变的判定状态容器：finally 里需要读到模型给出的 answerable 结论，
     * 局部变量无法跨 try/catch/finally 传递，因此用一个小持有器。
     */
    private static final class AnswerState {

        /** 1=可答，0=不可答，null=未走到判定（模型异常或输出无法解析） */
        private Integer answerable;
    }

    /**
     * 在答案末尾追加时效与权威性声明。
     *
     * 1. 取命中切片中最近的生效日期，回答"这条依据是什么时候的"；
     * 2. 若命中政策类资料，补充"政策会随年度文件调整"；
     * 3. 若某篇资料已过复核期，提示"部分资料已过复核期"；
     * 4. 查询失败时静默跳过，不影响正常回答。
     */
    private String withFreshness(String answer, List<KnowledgeDocument> docs) {
        if (answer == null || answer.isBlank() || docs == null || docs.isEmpty()) {
            return answer;
        }
        List<String> ids = docs.stream()
                .map(KnowledgeDocument::docId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return answer;
        }
        List<Map<String, Object>> metas;
        try {
            metas = metaMapper.selectMeta(ids);
        } catch (Exception e) {
            log.warn("[A-08] 时效元数据查询失败，跳过声明：{}", e.getMessage());
            return answer;
        }
        if (metas == null || metas.isEmpty()) {
            return answer;
        }

        LocalDate latest = null;
        boolean hasPolicy = false;
        boolean stale = false;
        LocalDate today = LocalDate.now();
        for (Map<String, Object> meta : metas) {
            if ("policy".equalsIgnoreCase(String.valueOf(meta.get("authority")))) {
                hasPolicy = true;
            }
            LocalDate effective = toDate(meta.get("effectiveDate"));
            if (effective != null && (latest == null || effective.isAfter(latest))) {
                latest = effective;
            }
            LocalDate reviewDue = toDate(meta.get("reviewDue"));
            if (reviewDue != null && reviewDue.isBefore(today)) {
                stale = true;
            }
        }
        if (latest == null && !hasPolicy && !stale) {
            return answer;
        }

        StringBuilder tail = new StringBuilder();
        if (latest != null) {
            tail.append("依据资料截至 ").append(latest).append("；");
        }
        if (hasPolicy) {
            tail.append("政策与补贴口径会随年度文件调整，请以当地最新文件为准；");
        }
        if (stale) {
            tail.append("其中部分资料已过复核期，建议进一步核实；");
        }
        tail.append("如需官方确认，可咨询当地农业农村部门。");
        return answer.trim() + "\n\n（" + tail + "）";
    }

    /** Map 中的日期可能是 java.sql.Date / LocalDate / String，统一转换 */
    private LocalDate toDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        try {
            return LocalDate.parse(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }
}
