package com.agri.cms.ai.learning;

import com.agri.cms.ai.knowledge.KbDocument;
import com.agri.cms.ai.knowledge.mapper.KbDocumentMapper;
import com.agri.cms.ai.learning.mapper.AgentLearningPendingMapper;
import com.agri.cms.common.exception.ServiceException;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.dynamic.datasource.annotation.DSTransactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@DS("pg")
public class LearningApprovalStore {
    private final AgentLearningPendingMapper pendingMapper;
    private final KbDocumentMapper documents;

    public LearningApprovalStore(AgentLearningPendingMapper pendingMapper, KbDocumentMapper documents) {
        this.pendingMapper = pendingMapper;
        this.documents = documents;
    }

    @DSTransactional(rollbackFor = Exception.class)
    public KbDocument approve(Long id, String reviewer) {
        AgentLearningPending pending = lock(id);
        if (AgentLearningPending.STATUS_APPROVED.equals(pending.getStatus())) {
            KbDocument existing = pending.getDocId() == null ? null : documents.selectById(pending.getDocId());
            if (existing == null) {
                throw new ServiceException("已通过的历史记录缺少知识文档，请先补录");
            }
            return existing;
        }
        requireDrafted(pending);
        if (pending.getDraftQuestion() == null || pending.getDraftQuestion().isBlank()
                || pending.getDraftAnswer() == null || pending.getDraftAnswer().isBlank()
                || pending.getDraftCategory() == null || pending.getDraftCategory().isBlank()) {
            throw new ServiceException("草稿内容不完整，无法入库");
        }
        KbDocument document = new KbDocument();
        // 新编号由待审核记录确定，并与历史 KB-AL-001 等编号区分。
        document.setDocId("KB-AL-N" + Long.toString(id, 36));
        document.setTitle(pending.getDraftQuestion());
        document.setCategory(pending.getDraftCategory());
        document.setSource("自学习入库");
        document.setContent(pending.getDraftAnswer());
        document.setSortOrder(1000);
        document.setEnabled((short) 1);
        if (documents.insert(document) != 1) {
            throw new ServiceException("知识文档保存失败");
        }
        pending.setDocId(document.getDocId());
        finish(pending, AgentLearningPending.STATUS_APPROVED, reviewer);
        return document;
    }

    @DSTransactional(rollbackFor = Exception.class)
    public void reject(Long id, String reason, String reviewer) {
        AgentLearningPending pending = lock(id);
        requireDrafted(pending);
        pending.setReviewRemark(reason);
        finish(pending, AgentLearningPending.STATUS_REJECTED, reviewer);
    }

    private AgentLearningPending lock(Long id) {
        AgentLearningPending pending = pendingMapper.selectOne(new LambdaQueryWrapper<AgentLearningPending>()
                .eq(AgentLearningPending::getId, id).last("FOR UPDATE"));
        if (pending == null) {
            throw new ServiceException("待学习记录不存在");
        }
        return pending;
    }

    private void requireDrafted(AgentLearningPending pending) {
        if (!AgentLearningPending.STATUS_DRAFTED.equals(pending.getStatus())) {
            throw new ServiceException("仅待审核状态的记录可以执行审核操作");
        }
    }

    private void finish(AgentLearningPending pending, String status, String reviewer) {
        LocalDateTime now = LocalDateTime.now();
        pending.setStatus(status);
        pending.setReviewBy(reviewer);
        pending.setReviewTime(now);
        pending.setUpdateTime(now);
        if (pendingMapper.updateById(pending) != 1) {
            throw new ServiceException("审核状态保存失败");
        }
    }
}
