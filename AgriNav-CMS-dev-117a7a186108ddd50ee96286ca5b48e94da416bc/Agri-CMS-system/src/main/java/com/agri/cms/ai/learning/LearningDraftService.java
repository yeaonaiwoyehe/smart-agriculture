package com.agri.cms.ai.learning;

import com.agri.cms.ai.client.LlmClient;
import com.agri.cms.ai.learning.mapper.AgentLearningPendingMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * RAG 自学习草稿生成服务。
 *
 * 对知识库未命中、处于待处理状态的问题，调用大模型把口语化提问
 * 整理成可入库的标准问答草稿（标准问题 + 标准答案 + 建议分类），
 * 回写后把状态置为待审核。大模型失败或解析失败时保留待处理状态，
 * 下次可重试，不会把兜底文案误当草稿。
 *
 * @author agrinav
 */
@Service
public class LearningDraftService {

    private static final Logger log = LoggerFactory.getLogger(LearningDraftService.class);

    /**
     * 草稿生成系统提示词：约束输出结构与分类口径，要求只返回 JSON。
     */
    private static final String DRAFT_SYSTEM_PROMPT = """
            你是「田界智航」农机作业管控平台的知识运营专家。下面会给你一个机手提出、但现有知识库未覆盖的问题，
            请把它整理成一条可入库的标准 FAQ 草稿：
            1. standardQuestion：把口语化提问改写为规范、完整、可复用的标准问题；
            2. answer：给出准确、条理清晰、通俗易懂的标准答案，只写确定的通用口径，不要编造具体数字或平台未知的政策，
               无法确定时给出稳妥处理建议（如联系管理方、人工客服）；
            3. category：从「作业规范、安全管理、结算制度、异常处理、平台使用、其他」中选择最贴近的一类。
            严格只输出一个 JSON 对象，不要输出任何解释，也不要使用 Markdown 代码块，格式：
            {"standardQuestion":"...","answer":"...","category":"..."}
            """;

    private final AgentLearningPendingMapper pendingMapper;
    private final LlmClient llmClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public LearningDraftService(AgentLearningPendingMapper pendingMapper, LlmClient llmClient) {
        this.pendingMapper = pendingMapper;
        this.llmClient = llmClient;
    }

    /**
     * 批量为待处理问题生成草稿，优先处理提问频次高的问题。
     *
     * @param limit 本次最多处理条数
     * @return 长度为 2 的数组：[成功条数, 失败条数]
     */
    public int[] generateDrafts(int limit) {
        List<AgentLearningPending> pendings = pendingMapper.selectList(
                new LambdaQueryWrapper<AgentLearningPending>()
                        .eq(AgentLearningPending::getStatus, AgentLearningPending.STATUS_PENDING)
                        .orderByDesc(AgentLearningPending::getAskCount)
                        .orderByAsc(AgentLearningPending::getCreateTime)
                        .last("limit " + Math.max(1, limit)));

        int success = 0;
        int fail = 0;
        for (AgentLearningPending pending : pendings) {
            if (generateDraft(pending)) {
                success++;
            } else {
                fail++;
            }
        }
        log.info("[自学习] 草稿生成批次完成 成功={} 失败={} 候选={}", success, fail, pendings.size());
        return new int[]{success, fail};
    }

    /**
     * 为单条待处理记录生成草稿并回写。
     *
     * @return 成功返回 true；失败保留待处理状态返回 false
     */
    public boolean generateDraft(AgentLearningPending pending) {
        try {
            String output = llmClient.chat(DRAFT_SYSTEM_PROMPT, pending.getQuestion());
            JsonNode root = objectMapper.readTree(extractJson(output));
            String standardQuestion = root.path("standardQuestion").asText();
            String answer = root.path("answer").asText();
            String category = root.path("category").asText();

            if (standardQuestion.isBlank() || answer.isBlank()) {
                log.warn("[自学习] 草稿字段不完整，保留待处理 id={}", pending.getId());
                return false;
            }

            pending.setDraftQuestion(standardQuestion);
            pending.setDraftAnswer(answer);
            pending.setDraftCategory(category.isBlank() ? "其他" : category);
            pending.setStatus(AgentLearningPending.STATUS_DRAFTED);
            pending.setUpdateTime(LocalDateTime.now());
            pendingMapper.updateById(pending);
            log.info("[自学习] 草稿已生成 id={} category={}", pending.getId(), category);
            return true;
        } catch (Exception e) {
            log.warn("[自学习] 草稿生成失败，保留待处理 id={} 原因={}", pending.getId(), e.getMessage());
            return false;
        }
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
}
