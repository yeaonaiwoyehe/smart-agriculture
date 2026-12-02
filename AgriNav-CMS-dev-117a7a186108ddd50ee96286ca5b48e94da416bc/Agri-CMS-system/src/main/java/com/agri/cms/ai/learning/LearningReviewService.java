package com.agri.cms.ai.learning;

import com.agri.cms.ai.knowledge.KnowledgeDocument;
import com.agri.cms.ai.knowledge.KnowledgeIndexService;
import com.agri.cms.ai.learning.mapper.AgentLearningPendingMapper;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * RAG 自学习审核服务。
 *
 * 管理员对大模型生成的问答草稿进行人工审核：通过则分配自学习知识编号、
 * 构造知识切片增量写入 Elasticsearch 并置为已入库；驳回则记录原因、
 * 不入库。审核动作在同步 HTTP 线程执行，审核人从登录上下文获取。
 *
 * @author agrinav
 */
@Service
public class LearningReviewService {

    private static final Logger log = LoggerFactory.getLogger(LearningReviewService.class);

    /** 自学习知识编号前缀 */
    private static final String DOC_ID_PREFIX = "KB-AL-";

    /** 入库切片的来源标注，回答中可体现其来自自学习 */
    private static final String SOURCE_TAG = "自学习入库";

    private final AgentLearningPendingMapper pendingMapper;
    private final KnowledgeIndexService indexService;

    public LearningReviewService(AgentLearningPendingMapper pendingMapper,
                                 KnowledgeIndexService indexService) {
        this.pendingMapper = pendingMapper;
        this.indexService = indexService;
    }

    /**
     * 按状态查询待学习记录；status 为 null 时查询全部，按频次降序、首次收集时间升序。
     */
    public List<AgentLearningPending> listByStatus(String status) {
        return pendingMapper.selectList(new LambdaQueryWrapper<AgentLearningPending>()
                .eq(status != null && !status.isBlank(), AgentLearningPending::getStatus, status)
                .orderByDesc(AgentLearningPending::getAskCount)
                .orderByAsc(AgentLearningPending::getCreateTime));
    }

    /**
     * 审核通过：把草稿作为新知识增量写入知识库，并更新记录为已入库。
     */
    public boolean approve(Long id) {
        AgentLearningPending pending = requireDrafted(id);
        if (pending.getDraftQuestion() == null || pending.getDraftQuestion().isBlank()
                || pending.getDraftAnswer() == null || pending.getDraftAnswer().isBlank()) {
            throw new ServiceException("草稿内容不完整，无法入库");
        }

        String docId = nextDocId();
        KnowledgeDocument document = new KnowledgeDocument(
                docId + "-0",
                docId,
                pending.getDraftQuestion(),
                pending.getDraftCategory(),
                SOURCE_TAG,
                0,
                pending.getDraftAnswer(),
                null);
        try {
            indexService.indexDocument(document);
        } catch (Exception e) {
            log.error("[自学习] 写入知识库失败 id={} 原因={}", id, e.getMessage(), e);
            throw new ServiceException("写入知识库失败，请稍后重试");
        }

        pending.setStatus(AgentLearningPending.STATUS_APPROVED);
        pending.setDocId(docId);
        pending.setReviewBy(currentReviewer());
        pending.setReviewTime(LocalDateTime.now());
        pending.setUpdateTime(LocalDateTime.now());
        pendingMapper.updateById(pending);
        log.info("[自学习] 审核通过并入库 id={} docId={}", id, docId);
        return true;
    }

    /**
     * 审核驳回：记录驳回原因，不写入知识库。
     */
    public boolean reject(Long id, String reason) {
        AgentLearningPending pending = requireDrafted(id);
        pending.setStatus(AgentLearningPending.STATUS_REJECTED);
        pending.setReviewRemark(reason);
        pending.setReviewBy(currentReviewer());
        pending.setReviewTime(LocalDateTime.now());
        pending.setUpdateTime(LocalDateTime.now());
        pendingMapper.updateById(pending);
        log.info("[自学习] 审核驳回 id={} reason={}", id, reason);
        return true;
    }

    /**
     * 取出记录并校验其处于待审核状态，否则抛出业务异常。
     */
    private AgentLearningPending requireDrafted(Long id) {
        AgentLearningPending pending = pendingMapper.selectById(id);
        if (pending == null) {
            throw new ServiceException("待学习记录不存在");
        }
        if (!AgentLearningPending.STATUS_DRAFTED.equals(pending.getStatus())) {
            throw new ServiceException("仅待审核状态的记录可以执行审核操作");
        }
        return pending;
    }

    /**
     * 生成下一个自学习知识编号：按已入库自学习条数 +1，形如 KB-AL-001。
     */
    private String nextDocId() {
        long approved = pendingMapper.selectCount(new LambdaQueryWrapper<AgentLearningPending>()
                .eq(AgentLearningPending::getStatus, AgentLearningPending.STATUS_APPROVED)
                .likeRight(AgentLearningPending::getDocId, DOC_ID_PREFIX));
        return String.format(DOC_ID_PREFIX + "%03d", approved + 1);
    }

    /**
     * 获取当前审核人用户名；未登录时兜底为 anonymous。
     */
    private String currentReviewer() {
        try {
            return SecurityUtils.getUsername();
        } catch (Exception e) {
            return "anonymous";
        }
    }
}
