package com.agri.cms.ai.learning;

import com.agri.cms.ai.knowledge.KnowledgeIndexService;
import com.agri.cms.ai.learning.mapper.AgentLearningPendingMapper;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * RAG 自学习审核服务。
 *
 * 审核通过时先在 PostgreSQL 提交制度文档和审核状态，再尝试同步 Elasticsearch。
 *
 * @author agrinav
 */
@Service
public class LearningReviewService {

    private static final Logger log = LoggerFactory.getLogger(LearningReviewService.class);

    private final AgentLearningPendingMapper pendingMapper;
    private final LearningApprovalStore approvals;
    private final KnowledgeIndexService indexService;

    public LearningReviewService(AgentLearningPendingMapper pendingMapper,
                                 LearningApprovalStore approvals,
                                 KnowledgeIndexService indexService) {
        this.pendingMapper = pendingMapper;
        this.approvals = approvals;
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
        var document = approvals.approve(id, currentReviewer());
        try {
            indexService.indexDocument(document);
        } catch (Exception e) {
            log.error("[自学习] 文档已保存，索引同步待重试 id={} docId={}", id, document.getDocId(), e);
            throw new ServiceException("审核已通过且文档已保存，索引同步失败，请重试审核或重建知识库");
        }
        log.info("[自学习] 审核通过并入库 id={} docId={}", id, document.getDocId());
        return true;
    }

    /**
     * 审核驳回：记录驳回原因，不写入知识库。
     */
    public boolean reject(Long id, String reason) {
        approvals.reject(id, reason, currentReviewer());
        log.info("[自学习] 审核驳回 id={} reason={}", id, reason);
        return true;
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
