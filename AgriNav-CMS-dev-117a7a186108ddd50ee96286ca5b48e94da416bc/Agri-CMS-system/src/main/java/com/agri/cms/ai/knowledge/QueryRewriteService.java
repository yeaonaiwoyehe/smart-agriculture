package com.agri.cms.ai.knowledge;

import com.agri.cms.ai.client.LlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 查询改写服务（召回优化第 1 层：Query Rewrite）。
 *
 * 用大模型把用户的口语化问题改写为更贴合制度文档术语的若干检索查询，
 * 缓解“用户用词”与“文档用词”不一致导致的关键词召回不足。任何环节失败
 * 都返回空列表，由检索层退回仅用原始问题检索，不阻断主流程。
 *
 * @author agrinav
 */
@Service
public class QueryRewriteService {

    private static final Logger log = LoggerFactory.getLogger(QueryRewriteService.class);

    /** 改写调用采样温度：低温保证稳定、可控 */
    private static final double REWRITE_TEMPERATURE = 0.2;

    /** 最多保留的改写条数，避免候选过多放大检索开销 */
    private static final int MAX_REWRITES = 3;

    private static final String REWRITE_PROMPT = """
            你是检索查询改写助手。用户会输入一个口语化问题，请把它改写为更适合在农机制度知识库中做关键词检索的查询。
            要求：
            1. 输出 2 到 3 个改写查询，覆盖：把口语词替换为规范术语（例如“打药”改为“植保/飞防”、“飞多久”改为“飞行时间”、“钱”改为“费用/单价”）、同义表达、必要时补全主体；
            2. 每个改写都必须与原问题语义一致，不得改变问题意图，也不要引入原问题没有的新问题；
            3. 去掉无意义的语气词、寒暄和标点，只保留检索用的核心短语；
            4. 严格只输出一个 JSON 对象，不要任何解释，也不要使用 Markdown 代码块，格式：
               {"rewrites":["改写1","改写2","改写3"]}
            """;

    private final LlmClient llmClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public QueryRewriteService(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    /**
     * 把原始问题改写为若干规范检索查询。
     *
     * @param question 用户原始问题
     * @return 改写查询列表（不含原始问题，去重、限量）；异常或无结果时返回空列表
     */
    public List<String> rewrite(String question) {
        if (question == null || question.isBlank()) {
            return List.of();
        }
        try {
            String output = llmClient.chat(REWRITE_PROMPT, question, REWRITE_TEMPERATURE);
            JsonNode root = objectMapper.readTree(extractJson(output));
            JsonNode array = root.path("rewrites");
            if (!array.isArray()) {
                return List.of();
            }

            Set<String> rewrites = new LinkedHashSet<>();
            for (JsonNode node : array) {
                String text = node.asText("").trim();
                if (!text.isBlank() && !text.equalsIgnoreCase(question.trim())) {
                    rewrites.add(text);
                }
                if (rewrites.size() >= MAX_REWRITES) {
                    break;
                }
            }
            List<String> result = new ArrayList<>(rewrites);
            log.info("[召回优化] “{}”改写为 {} 条：{}", question, result.size(), result);
            return result;
        } catch (Exception e) {
            log.warn("[召回优化] 查询改写失败，退回仅用原始问题检索：{}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 从大模型输出中截取最外层 JSON 对象，兼容可能的 Markdown 代码块。
     */
    private String extractJson(String output) {
        String text = output.trim();
        int firstBrace = text.indexOf('{');
        int lastBrace = text.lastIndexOf('}');
        if (firstBrace < 0 || lastBrace < firstBrace) {
            throw new IllegalStateException("改写输出中未找到 JSON 对象");
        }
        return text.substring(firstBrace, lastBrace + 1);
    }
}
