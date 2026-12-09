package com.agri.cms.ai.knowledge;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.CountRequest;
import co.elastic.clients.elasticsearch.core.CountResponse;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import co.elastic.clients.elasticsearch.indices.CreateIndexResponse;
import co.elastic.clients.elasticsearch.indices.DeleteIndexRequest;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import co.elastic.clients.elasticsearch.indices.ExistsAliasRequest;
import co.elastic.clients.elasticsearch.indices.GetAliasRequest;
import co.elastic.clients.elasticsearch.indices.GetAliasResponse;
import co.elastic.clients.elasticsearch.indices.UpdateAliasesRequest;
import co.elastic.clients.elasticsearch.indices.UpdateAliasesResponse;
import co.elastic.clients.transport.endpoints.BooleanResponse;
import com.agri.cms.ai.client.EmbeddingClient;
import com.agri.cms.ai.config.DashScopeProperties;
import com.agri.cms.ai.knowledge.mapper.KbDocumentMapper;
import com.agri.cms.common.exception.ServiceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * B-18 制度文档加载来源测试：
 * kb_document 表有数据时优先用表内容切片；空表或读取异常时回退 classpath。
 */
public class KnowledgeIndexDbSourceTest {

    private KnowledgeIndexService service(KbDocumentMapper mapper) {
        return new KnowledgeIndexService(mock(ElasticsearchClient.class), new ObjectMapper(),
                mock(EmbeddingClient.class), new DashScopeProperties(), mapper, mock(PgVectorStore.class));
    }

    @SuppressWarnings("unchecked")
    private List<KnowledgeDocument> loadAndChunk(KnowledgeIndexService service) throws Exception {
        Method m = KnowledgeIndexService.class.getDeclaredMethod("loadAndChunk");
        m.setAccessible(true);
        return (List<KnowledgeDocument>) m.invoke(service);
    }

    private KbDocument row(String docId, String content) {
        KbDocument row = new KbDocument();
        row.setDocId(docId);
        row.setTitle("表内制度-" + docId);
        row.setCategory("作业规范");
        row.setSource("《测试制度》第一章");
        row.setContent(content);
        row.setEnabled((short) 1);
        return row;
    }

    @Test
    public void dbRowsArePreferredSource() throws Exception {
        KbDocumentMapper mapper = mock(KbDocumentMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(
                row("KB-901", "第一条制度内容。"),
                row("KB-902", "第二条制度内容。")));
        List<KnowledgeDocument> chunks = loadAndChunk(service(mapper));
        assertEquals(2, chunks.size());
        assertEquals("KB-901-0", chunks.get(0).id());
        assertEquals("表内制度-KB-901", chunks.get(0).title());
        assertTrue(chunks.stream().noneMatch(c -> c.docId().equals("KB-001")));
    }

    @Test
    public void emptyTableFallsBackToClasspath() throws Exception {
        KbDocumentMapper mapper = mock(KbDocumentMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        List<KnowledgeDocument> chunks = loadAndChunk(service(mapper));
        assertFalse(chunks.isEmpty());
        assertTrue(chunks.stream().anyMatch(c -> c.docId().equals("KB-001")));
    }

    @Test
    public void dbFailureFallsBackToClasspath() throws Exception {
        KbDocumentMapper mapper = mock(KbDocumentMapper.class);
        when(mapper.selectList(any())).thenThrow(new RuntimeException("db down"));
        List<KnowledgeDocument> chunks = loadAndChunk(service(mapper));
        assertFalse(chunks.isEmpty());
        assertTrue(chunks.stream().anyMatch(c -> c.docId().equals("KB-001")));
    }

    @Test
    public void disabledDocsDoNotFallBackToClasspath() throws Exception {
        KbDocumentMapper mapper = mock(KbDocumentMapper.class);
        KbDocument disabled = row("KB-901", "停用内容。");
        disabled.setEnabled((short) 0);
        when(mapper.selectList(any())).thenReturn(List.of(disabled));
        assertTrue(loadAndChunk(service(mapper)).isEmpty());
    }

    @Test
    public void restartKeepsAnIntentionallyEmptyRebuiltIndex() throws IOException {
        var fixture = new RebuildFixture();
        fixture.stubExistingIndex();
        GetAliasResponse empty = GetAliasResponse.of(a -> a.result("agri_knowledge_v_empty",
                i -> i.aliases(KnowledgeIndexService.INDEX, alias -> alias.isWriteIndex(true))));
        when(fixture.indices.getAlias(any(GetAliasRequest.class))).thenReturn(empty);
        fixture.service.initOnStartup();
        verifyNoInteractions(fixture.mapper, fixture.embedding);
        verify(fixture.es, never()).bulk(any(BulkRequest.class));
    }

    @Test
    public void rebuildWithoutKeyDoesNotContactElasticsearch() {
        ElasticsearchClient es = mock(ElasticsearchClient.class);
        KbDocumentMapper mapper = mock(KbDocumentMapper.class);
        KnowledgeIndexService service = new KnowledgeIndexService(es, new ObjectMapper(),
                mock(EmbeddingClient.class), new DashScopeProperties(), mapper, mock(PgVectorStore.class));
        assertThrows(ServiceException.class, service::rebuild);
        verifyNoInteractions(es, mapper);
    }

    @Test
    public void rebuildWithMissingVectorsDoesNotContactElasticsearch() {
        var fixture = new RebuildFixture();
        when(fixture.embedding.embedBatch(anyList())).thenReturn(List.of());
        assertThrows(ServiceException.class, fixture.service::rebuild);
        verifyNoInteractions(fixture.es);
    }

    @Test
    public void rebuildWithWriteFailureDoesNotSwitchAlias() throws IOException {
        var fixture = new RebuildFixture();
        fixture.stubExistingIndex();
        BulkResponse failed = BulkResponse.of(b -> b.errors(true).took(1).items(List.of()));
        when(fixture.es.bulk(any(BulkRequest.class))).thenReturn(failed);
        assertThrows(IOException.class, fixture.service::rebuild);
        verify(fixture.indices, never()).updateAliases(any(UpdateAliasesRequest.class));
    }

    @Test
    public void rebuildSwitchesAliasOnlyAfterVerifyingCompleteNewIndex() throws IOException {
        var fixture = new RebuildFixture();
        fixture.stubExistingIndex();
        CountResponse noMissingDocs = count(0);
        CountResponse oneIndexedDoc = count(1);
        when(fixture.es.count(any(CountRequest.class))).thenReturn(noMissingDocs, oneIndexedDoc, oneIndexedDoc);
        when(fixture.indices.updateAliases(any(UpdateAliasesRequest.class))).thenAnswer(call -> {
            UpdateAliasesRequest request = call.getArgument(0);
            assertEquals("agri_knowledge", request.actions().get(0).remove().index());
            assertTrue(request.actions().get(0).remove().mustExist());
            assertTrue(request.actions().get(1).add().index().startsWith("agri_knowledge_v_"));
            assertEquals(KnowledgeIndexService.INDEX, request.actions().get(1).add().alias());
            return new UpdateAliasesResponse.Builder().acknowledged(true).build();
        });
        assertEquals(1, fixture.service.rebuild());
        var order = inOrder(fixture.es, fixture.indices);
        order.verify(fixture.es).bulk(any(BulkRequest.class));
        order.verify(fixture.es, times(2)).count(any(CountRequest.class));
        order.verify(fixture.indices).updateAliases(any(UpdateAliasesRequest.class));
        verify(fixture.indices, never()).delete(any(DeleteIndexRequest.class));
    }

    private static CountResponse count(long count) {
        return CountResponse.of(c -> c.count(count).shards(s -> s.total(1).successful(1).failed(0).skipped(0)));
    }

    private static class RebuildFixture {
        private final ElasticsearchClient es = mock(ElasticsearchClient.class);
        private final ElasticsearchIndicesClient indices = mock(ElasticsearchIndicesClient.class);
        private final EmbeddingClient embedding = mock(EmbeddingClient.class);
        private final KbDocumentMapper mapper = mock(KbDocumentMapper.class);
        private final KnowledgeIndexService service;

        private RebuildFixture() {
            DashScopeProperties properties = new DashScopeProperties();
            properties.setApiKey("test-key");
            properties.setDimension(2);
            KbDocument document = new KbDocument();
            document.setDocId("KB-901");
            document.setEnabled((short) 1);
            document.setContent("制度内容。");
            when(mapper.selectList(any())).thenReturn(List.of(document));
            when(embedding.embedBatch(anyList())).thenReturn(List.of(new float[]{0.5f, 0.5f}));
            service = new KnowledgeIndexService(es, new ObjectMapper(), embedding, properties, mapper, mock(PgVectorStore.class));
        }

        private void stubExistingIndex() throws IOException {
            when(es.indices()).thenReturn(indices);
            when(indices.existsAlias(any(ExistsAliasRequest.class))).thenReturn(new BooleanResponse(true));
            GetAliasResponse aliases = GetAliasResponse.of(a -> a.result("agri_knowledge",
                    i -> i.aliases(KnowledgeIndexService.INDEX, alias -> alias.isWriteIndex(true))));
            when(indices.getAlias(any(GetAliasRequest.class))).thenReturn(aliases);
            CountResponse noMissingDocs = count(0);
            when(es.count(any(CountRequest.class))).thenReturn(noMissingDocs);
            CreateIndexResponse created = CreateIndexResponse.of(c -> c.index("candidate")
                    .acknowledged(true).shardsAcknowledged(true));
            when(indices.create(any(CreateIndexRequest.class))).thenReturn(created);
            BulkResponse bulk = BulkResponse.of(b -> b.errors(false).took(1).items(List.of()));
            when(es.bulk(any(BulkRequest.class))).thenReturn(bulk);
        }
    }
}
