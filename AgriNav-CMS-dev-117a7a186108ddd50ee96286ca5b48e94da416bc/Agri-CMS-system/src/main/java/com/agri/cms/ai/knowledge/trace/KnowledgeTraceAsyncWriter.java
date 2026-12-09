package com.agri.cms.ai.knowledge.trace;

import com.agri.cms.ai.knowledge.trace.mapper.KnowledgeTraceLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 知识问答检索追溯的异步写入器。
 *
 * 独立成组件，保证 @Async 经过 Spring 代理生效；落库失败只记日志，
 * 不影响问答主链路（追溯是旁路能力，不能反过来拖垮业务）。
 *
 * @author agrinav
 */
@Component
public class KnowledgeTraceAsyncWriter {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeTraceAsyncWriter.class);

    private final KnowledgeTraceLogMapper traceLogMapper;

    public KnowledgeTraceAsyncWriter(KnowledgeTraceLogMapper traceLogMapper) {
        this.traceLogMapper = traceLogMapper;
    }

    /**
     * 异步插入追溯记录，使用公共 taskExecutor 线程池。
     */
    @Async("taskExecutor")
    public void save(KnowledgeTraceLog traceLog) {
        try {
            traceLogMapper.insert(traceLog);
            log.debug("知识检索追溯已落表：id={} hit={} hitCount={}",
                    traceLog.getId(), traceLog.getHit(), traceLog.getHitCount());
        } catch (Exception e) {
            log.error("知识检索追溯落表失败：{}，问题原文：{}", e.getMessage(), traceLog.getQuestion(), e);
        }
    }
}
