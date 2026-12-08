package com.agri.cms.ai.learning;

import com.agri.cms.ai.knowledge.KbDocument;
import com.agri.cms.ai.knowledge.KnowledgeIndexService;
import com.agri.cms.ai.knowledge.mapper.KbDocumentMapper;
import com.agri.cms.ai.learning.mapper.AgentLearningPendingMapper;
import com.agri.cms.common.exception.ServiceException;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class LearningApprovalStoreTest {
    private final AgentLearningPendingMapper pending = mock(AgentLearningPendingMapper.class);
    private final KbDocumentMapper documents = mock(KbDocumentMapper.class);
    private final LearningApprovalStore store = new LearningApprovalStore(pending, documents);

    @Test
    public void savesTheSourceBeforeMarkingTheApprovalComplete() {
        AgentLearningPending draft = new AgentLearningPending();
        draft.setStatus(AgentLearningPending.STATUS_DRAFTED);
        draft.setDraftQuestion("测试问题");
        draft.setDraftAnswer("测试答案");
        draft.setDraftCategory("平台使用");
        when(pending.selectOne(any())).thenReturn(draft);
        when(documents.insert(any(KbDocument.class))).thenReturn(1);
        when(pending.updateById(draft)).thenReturn(1);

        KbDocument doc = store.approve(100L, "reviewer");
        assertEquals("KB-AL-N2s", doc.getDocId());
        assertEquals("测试答案", doc.getContent());
        assertEquals(doc.getDocId(), draft.getDocId());
        assertEquals(AgentLearningPending.STATUS_APPROVED, draft.getStatus());
        var writes = inOrder(documents, pending);
        writes.verify(documents).insert(doc);
        writes.verify(pending).updateById(draft);
    }

    @Test
    public void retryAfterIndexFailureReusesTheSavedSource() throws IOException {
        AgentLearningPending approved = new AgentLearningPending();
        approved.setStatus(AgentLearningPending.STATUS_APPROVED);
        approved.setDocId("KB-AL-N2s");
        KbDocument saved = new KbDocument();
        saved.setDocId(approved.getDocId());
        when(pending.selectOne(any())).thenReturn(approved);
        when(documents.selectById(approved.getDocId())).thenReturn(saved);
        KnowledgeIndexService index = mock(KnowledgeIndexService.class);
        doThrow(new IOException("索引不可用")).doNothing().when(index).indexDocument(saved);
        var review = new LearningReviewService(pending, store, index);

        assertThrows(ServiceException.class, () -> review.approve(100L));
        assertTrue(review.approve(100L));
        verify(documents, never()).insert(any(KbDocument.class));
        verify(pending, never()).updateById(any(AgentLearningPending.class));
        verify(index, times(2)).indexDocument(saved);
    }
}
