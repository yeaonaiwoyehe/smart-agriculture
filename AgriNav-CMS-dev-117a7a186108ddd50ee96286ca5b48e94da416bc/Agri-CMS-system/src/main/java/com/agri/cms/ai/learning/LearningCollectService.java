package com.agri.cms.ai.learning;

import com.agri.cms.ai.learning.mapper.AgentLearningPendingMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * RAG 自学习收集服务。
 *
 * 在知识问答未命中时被调用：把问题归一化后按问题键去重，相同问题
 * 累加提问频次，新问题则插入一条待处理记录。整个过程异步执行，
 * 落库失败只记日志，不影响给机手的兜底回答。
 *
 * @author agrinav
 */
@Service
public class LearningCollectService {

    private static final Logger log = LoggerFactory.getLogger(LearningCollectService.class);

    private final AgentLearningPendingMapper pendingMapper;

    public LearningCollectService(AgentLearningPendingMapper pendingMapper) {
        this.pendingMapper = pendingMapper;
    }

    /**
     * 异步收集一次未命中问题。
     *
     * @param question 机手提问原文
     * @param userId   提问用户编号，在调用方主线程先取好再传入（异步线程读不到登录上下文），可为 null
     */
    @Async("taskExecutor")
    public void collect(String question, Long userId) {
        try {
            if (question == null || question.isBlank()) {
                return;
            }
            String key = buildKey(question);
            LocalDateTime now = LocalDateTime.now();
            String userValue = userId == null ? null : String.valueOf(userId);

            AgentLearningPending existing = pendingMapper.selectOne(
                    new LambdaQueryWrapper<AgentLearningPending>()
                            .eq(AgentLearningPending::getQuestionKey, key)
                            .last("limit 1"));
            if (existing != null) {
                int base = existing.getAskCount() == null ? 0 : existing.getAskCount();
                existing.setAskCount(base + 1);
                existing.setLastUserId(userValue);
                existing.setUpdateTime(now);
                pendingMapper.updateById(existing);
                log.info("[自学习] 未命中问题频次累加 key={} askCount={}", key, existing.getAskCount());
                return;
            }

            AgentLearningPending record = new AgentLearningPending();
            record.setQuestion(question.trim());
            record.setQuestionKey(key);
            record.setAskCount(1);
            record.setStatus(AgentLearningPending.STATUS_PENDING);
            record.setLastUserId(userValue);
            record.setCreateTime(now);
            record.setUpdateTime(now);
            pendingMapper.insert(record);
            log.info("[自学习] 新未命中问题已收集 key={} question={}", key, question.trim());
        } catch (DuplicateKeyException e) {
            // 并发下两个线程同时插入同一问题，唯一索引拦下其中一个：改为补偿累加
            handleConcurrentInsert(question, userId);
        } catch (Exception e) {
            log.error("[自学习] 未命中问题收集失败：{}", e.getMessage(), e);
        }
    }

    /**
     * 唯一索引冲突后的补偿：重新查询并累加一次频次。
     */
    private void handleConcurrentInsert(String question, Long userId) {
        try {
            String key = buildKey(question);
            AgentLearningPending existing = pendingMapper.selectOne(
                    new LambdaQueryWrapper<AgentLearningPending>()
                            .eq(AgentLearningPending::getQuestionKey, key));
            if (existing == null) {
                return;
            }
            int base = existing.getAskCount() == null ? 0 : existing.getAskCount();
            existing.setAskCount(base + 1);
            existing.setLastUserId(userId == null ? null : String.valueOf(userId));
            existing.setUpdateTime(LocalDateTime.now());
            pendingMapper.updateById(existing);
        } catch (Exception ex) {
            log.error("[自学习] 并发冲突补偿失败：{}", ex.getMessage(), ex);
        }
    }

    /**
     * 归一化并计算问题键：先去空白、转小写、移除标点/符号/空白，
     * 让「怎么收费？」「怎么收费」「怎么 收费」归为同一问题，再做 MD5。
     */
    private String buildKey(String question) {
        String normalized = question.trim().toLowerCase()
                .replaceAll("[\\p{P}\\p{S}\\s]+", "");
        return DigestUtils.md5DigestAsHex(normalized.getBytes(StandardCharsets.UTF_8));
    }
}
