package com.agri.cms.ai.knowledge.trace;

import com.agri.cms.ai.knowledge.KnowledgeHit;
import com.agri.cms.ai.knowledge.KnowledgeRetrievalResult;
import com.agri.cms.ai.knowledge.trace.mapper.KnowledgeTraceLogMapper;
import com.agri.cms.common.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识问答检索追溯服务。
 *
 * 负责把一次问答的检索证据整理成一行记录并异步落库：命中切片（ID、文档编号、
 * 分数、名次）、被阈值丢弃的切片、模型是否判定可答、来源标注与耗时。
 * 用户信息在主线程先取好（异步线程访问不到 SecurityContext），再交给异步写入器，
 * 因此不增加用户可感知的等待时间。
 *
 * @author agrinav
 */
@Service
public class KnowledgeTraceService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeTraceService.class);

    /** 来源标注最大长度，与表字段保持一致 */
    private static final int MAX_SOURCE_LABEL = 500;

    /** 接口返回的时间格式 */
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final KnowledgeTraceAsyncWriter asyncWriter;
    private final KnowledgeTraceLogMapper traceLogMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeTraceService(KnowledgeTraceAsyncWriter asyncWriter,
                                 KnowledgeTraceLogMapper traceLogMapper) {
        this.asyncWriter = asyncWriter;
        this.traceLogMapper = traceLogMapper;
    }

    /**
     * 记录一次知识问答的检索过程。
     *
     * @param question   用户提问
     * @param result     检索结果（含命中明细与被丢弃切片）
     * @param answerable 模型判定是否可答：1 可答 / 0 不可答 / null 未走到判定
     * @param sources    回答引用的文档来源
     * @param costMs     本轮耗时（毫秒）
     */
    public void record(String question, KnowledgeRetrievalResult result,
                       Integer answerable, List<String> sources, long costMs) {
        try {
            KnowledgeTraceLog traceLog = new KnowledgeTraceLog();
            fillCurrentUser(traceLog);
            traceLog.setQuestion(question == null ? "" : question);
            traceLog.setHit(result != null && result.hit() ? 1 : 0);
            traceLog.setAnswerable(answerable);
            traceLog.setTopK(result == null ? null : result.topK());
            traceLog.setCandidateCount(result == null ? null : result.candidateCount());
            traceLog.setHitCount(result == null ? null : result.hits().size());
            traceLog.setRerankApplied(result != null && result.rerankApplied() ? 1 : 0);
            traceLog.setHitDetail(toJson(result == null ? List.of() : result.hits()));
            traceLog.setDroppedDetail(toJson(result == null ? List.of() : result.dropped()));
            traceLog.setSourceLabel(buildSourceLabel(sources));
            traceLog.setCostMs(costMs);
            traceLog.setCreateTime(LocalDateTime.now());
            asyncWriter.save(traceLog);
        } catch (Exception e) {
            // 追溯失败不影响问答返回
            log.warn("构建知识检索追溯记录失败：{}", e.getMessage());
        }
    }

    /**
     * 查询最近的检索追溯记录，供管理端核对。
     *
     * 命中明细在库里存的是 JSON 文本，这里解析成对象再返回，
     * 前端与 Swagger 调试都能直接看到切片、分数与名次。
     *
     * @param limit    条数，1~100
     * @param onlyMiss 只看未命中
     */
    public List<Map<String, Object>> latest(int limit, boolean onlyMiss) {
        int size = Math.min(Math.max(limit, 1), 100);
        LambdaQueryWrapper<KnowledgeTraceLog> wrapper = new LambdaQueryWrapper<>();
        if (onlyMiss) {
            wrapper.eq(KnowledgeTraceLog::getHit, 0);
        }
        wrapper.orderByDesc(KnowledgeTraceLog::getCreateTime).last("LIMIT " + size);
        return traceLogMapper.selectList(wrapper).stream().map(this::toView).toList();
    }

    /**
     * 把落库实体转成接口返回视图，明细字段解析为 JSON 对象。
     */
    private Map<String, Object> toView(KnowledgeTraceLog log) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", log.getId() == null ? null : String.valueOf(log.getId()));
        row.put("userId", log.getUserId());
        row.put("userName", log.getUserName());
        row.put("nickName", log.getNickName());
        row.put("question", log.getQuestion());
        row.put("hit", log.getHit());
        row.put("answerable", log.getAnswerable());
        row.put("topK", log.getTopK());
        row.put("candidateCount", log.getCandidateCount());
        row.put("hitCount", log.getHitCount());
        row.put("rerankApplied", log.getRerankApplied());
        row.put("hitDetail", parseDetail(log.getHitDetail()));
        row.put("droppedDetail", parseDetail(log.getDroppedDetail()));
        row.put("sourceLabel", log.getSourceLabel());
        row.put("costMs", log.getCostMs());
        row.put("createTime", log.getCreateTime() == null ? null
                : log.getCreateTime().format(TIME_FORMATTER));
        return row;
    }

    /**
     * 解析明细 JSON；解析失败时原样返回文本，避免整条记录不可读。
     */
    private Object parseDetail(String detail) {
        if (detail == null || detail.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readTree(detail);
        } catch (Exception e) {
            log.warn("追溯明细解析失败，按原文返回：{}", e.getMessage());
            return detail;
        }
    }

    /**
     * 捕获当前登录用户；未登录或异常时按匿名处理，不阻断记录。
     */
    private void fillCurrentUser(KnowledgeTraceLog traceLog) {
        try {
            var loginUser = SecurityUtils.getLoginUser();
            traceLog.setUserId(String.valueOf(loginUser.getUserId()));
            traceLog.setUserName(loginUser.getUsername());
            traceLog.setNickName(loginUser.getUser().getNickName());
        } catch (Exception e) {
            log.debug("知识检索追溯未获取到登录用户，按匿名处理：{}", e.getMessage());
            traceLog.setUserName("anonymous");
        }
    }

    /**
     * 把命中明细序列化成 JSON；失败时返回 null，不阻断落库。
     */
    private String toJson(List<KnowledgeHit> hits) {
        if (hits == null || hits.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(hits);
        } catch (Exception e) {
            log.warn("命中明细序列化失败：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 文档来源去重后用顿号拼接，超长截断。
     */
    private String buildSourceLabel(List<String> sources) {
        if (sources == null || sources.isEmpty()) {
            return null;
        }
        String label = String.join("、", sources.stream().distinct().toList());
        return label.length() <= MAX_SOURCE_LABEL ? label : label.substring(0, MAX_SOURCE_LABEL);
    }
}
