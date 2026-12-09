package com.agri.cms.ai.knowledge;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.CountResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch._types.mapping.FieldType;
import co.elastic.clients.elasticsearch._types.FieldValue;
import com.agri.cms.ai.client.EmbeddingClient;
import com.agri.cms.ai.config.DashScopeProperties;
import com.agri.cms.ai.knowledge.mapper.KbDocumentMapper;
import com.agri.cms.common.exception.ServiceException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 知识库索引服务（A-08 RAG）。
 *
 * 负责知识库索引的创建、制度文档的加载与切片、批量写入与重建。
 * 索引采用 Elasticsearch 默认 standard 分词，配合 BM25 相关性排序；
 * 应用启动时若索引为空会自动从 classpath 初始化，保证开箱即用。
 *
 * @author agrinav
 */
@Service
public class KnowledgeIndexService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIndexService.class);

    private static final String LEGACY_INDEX = "agri_knowledge";
    public static final String INDEX = "agri_knowledge_current";

    /** 单个切片最大字符数 */
    private static final int MAX_CHUNK_CHARS = 400;

    /** 单次批量生成向量的最大条数，控制请求体大小 */
    private static final int EMBED_BATCH_SIZE = 10;

    private final ElasticsearchClient client;
    private final ObjectMapper objectMapper;
    private final EmbeddingClient embeddingClient;
    private final DashScopeProperties dashScopeProperties;
    private final KbDocumentMapper kbDocumentMapper;
    /** 专用向量库：ES 重建成功后同步重灌切片向量；失败只告警，不影响关键词检索 */
    private final QdrantVectorStore qdrantVectorStore;
    @Value("${knowledge.rebuild-on-startup:false}")
    private boolean rebuildOnStartup;

    public KnowledgeIndexService(ElasticsearchClient client,
                                 ObjectMapper objectMapper,
                                 EmbeddingClient embeddingClient,
                                 DashScopeProperties dashScopeProperties,
                                 KbDocumentMapper kbDocumentMapper,
                                 QdrantVectorStore qdrantVectorStore) {
        this.client = client;
        this.objectMapper = objectMapper;
        this.embeddingClient = embeddingClient;
        this.dashScopeProperties = dashScopeProperties;
        this.kbDocumentMapper = kbDocumentMapper;
        this.qdrantVectorStore = qdrantVectorStore;
    }

    /**
     * 启动后确保索引存在，若为空则自动初始化文档。
     */
    @PostConstruct
    public synchronized void initOnStartup() {
        try {
            ensureIndex();
            if (rebuildOnStartup) {
                log.info("[B-18] 部署重建完成，写入 {} 个切片", rebuild());
                return;
            }
            long count = count();
            if (count == 0) {
                if (LEGACY_INDEX.equals(activeIndex())) {
                    List<KnowledgeDocument> chunks = loadAndChunk();
                    long loaded = bulkIndex(INDEX, fillEmbeddings(chunks));
                    log.info("[A-08] 知识库启动初始化完成，写入 {} 个切片", loaded);
                }
            } else {
                log.info("[A-08] 知识库已存在 {} 个切片，跳过初始化", count);
                // 召回优化：为缺少向量的存量切片自动补全语义向量，已全部具备时直接返回
                long backfilled = backfillEmbeddings();
                if (backfilled > 0) {
                    log.info("[A-08] 启动时自动回填向量 {} 个切片", backfilled);
                }
            }
        } catch (Exception e) {
            // 知识库初始化失败不阻断主流程，检索时会走兜底
            log.error("[A-08] 知识库启动初始化失败，将使用兜底回答", e);
        }
    }

    /**
     * 确保索引与映射存在，不存在则创建。
     */
    private void ensureIndex() throws IOException {
        if (client.indices().existsAlias(e -> e.name(INDEX)).value()) {
            return;
        }
        if (client.indices().exists(e -> e.index(LEGACY_INDEX)).value()) {
            client.indices().putMapping(pm -> pm.index(LEGACY_INDEX)
                    .properties("embedding", p -> p.denseVector(dv -> dv
                            .dims(dashScopeProperties.getDimension()).index(true).similarity("cosine"))));
            if (!client.indices().putAlias(a -> a.index(LEGACY_INDEX).name(INDEX)).acknowledged()) {
                throw new IOException("未能设置知识库索引别名");
            }
            return;
        }
        createIndex(LEGACY_INDEX, true);
    }

    private void createIndex(String index, boolean attachAlias) throws IOException {
        var response = client.indices().create(c -> {
            c.index(index)
                    .mappings(m -> m
                            .properties("docId", p -> p.keyword(k -> k))
                            .properties("title", p -> p.text(t -> t))
                            .properties("category", p -> p.keyword(k -> k))
                            .properties("source", p -> p.keyword(k -> k))
                            .properties("chunkNo", p -> p.integer(i -> i))
                            .properties("content", p -> p.text(t -> t))
                            .properties("embedding", p -> p.denseVector(dv -> dv
                                    .dims(dashScopeProperties.getDimension())
                                    .index(true)
                                    .similarity("cosine"))));
            if (attachAlias) {
                c.aliases(INDEX, a -> a.isWriteIndex(true));
            }
            return c;
        });
        if (!response.acknowledged()) {
            throw new IOException("未能确认知识库索引创建成功");
        }
    }

    /**
     * 重建知识库：独立构建并验证新索引，再原子切换读写别名。
     */
    public synchronized long rebuild() throws IOException {
        if (!embeddingConfigured()) {
            throw new ServiceException("缺少 DASHSCOPE_API_KEY，无法生成完整的语义向量");
        }
        List<KbDocument> rows = loadDatabaseDocs();
        if (rows.isEmpty()) {
            throw new ServiceException("制度文档表还没有数据，请先完成入库");
        }
        List<KnowledgeDocument> chunks = fillEmbeddings(chunk(enabledDocs(rows)));
        if (chunks.stream().anyMatch(doc -> doc.embedding() == null
                || doc.embedding().length != dashScopeProperties.getDimension())) {
            throw new ServiceException("语义向量生成不完整，请检查百炼配置或稍后重试");
        }

        ensureIndex();
        String previous = activeIndex();
        checkLearnedDocuments(previous, rows);
        String candidate = LEGACY_INDEX + "_v_" + UUID.randomUUID();

        try {
            createIndex(candidate, false);
            bulkIndex(candidate, chunks);
            // 同步写入专用向量库（Qdrant）：失败不阻断 ES 重建，向量路会退化为 ES kNN
            try {
                qdrantVectorStore.replaceAll(chunks, dashScopeProperties.getDimension());
            } catch (Exception qdrantFailure) {
                log.warn("[A-08] Qdrant 向量库同步失败，语义路将回退到 ES kNN：{}", qdrantFailure.getMessage());
            }
            long total = client.count(c -> c.index(candidate)).count();
            long vectors = client.count(c -> c.index(candidate)
                    .query(q -> q.exists(e -> e.field("embedding")))).count();
            if (total != chunks.size() || vectors != total) {
                throw new IOException("新索引的文档或向量数量校验失败");
            }
        } catch (IOException | RuntimeException failure) {
            try {
                client.indices().delete(d -> d.index(candidate).ignoreUnavailable(true));
            } catch (IOException | RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }

        // 切换请求超时时结果可能已生效，因此提交切换后保留两个实体索引。
        var switched = client.indices().updateAliases(a -> a
                .actions(action -> action.remove(r -> r.index(previous).alias(INDEX).mustExist(true)))
                .actions(action -> action.add(add -> add.index(candidate).alias(INDEX).isWriteIndex(true))));
        if (!switched.acknowledged()) {
            throw new IOException("未能确认知识库索引切换，请检查当前别名指向");
        }
        log.info("[A-08] 知识库切换到 {}，原索引 {} 保留", candidate, previous);
        return chunks.size();
    }

    private String activeIndex() throws IOException {
        var active = client.indices().getAlias(a -> a.name(INDEX)).result().keySet();
        if (active.size() != 1) {
            throw new IOException("知识库别名须指向一个索引");
        }
        return active.iterator().next();
    }

    private void checkLearnedDocuments(String index, List<KbDocument> rows) throws IOException {
        List<FieldValue> sourceIds = rows.stream().map(row -> FieldValue.of(row.getDocId())).toList();
        long missing = client.count(c -> c.index(index).query(q -> q.bool(b -> b
                .filter(f -> f.prefix(p -> p.field("docId").value("KB-AL-")))
                .mustNot(f -> f.terms(t -> t.field("docId").terms(v -> v.value(sourceIds))))))).count();
        if (missing != 0) {
            throw new ServiceException("原索引中仍有自学习文档未入制度文档表，请补录后再重建");
        }
    }

    private boolean embeddingConfigured() {
        String key = dashScopeProperties.getApiKey();
        return key != null && !key.isBlank();
    }

    /**
     * 批量写入切片，返回写入数量。
     */
    private long bulkIndex(String index, List<KnowledgeDocument> chunks) throws IOException {
        if (chunks.isEmpty()) {
            return 0;
        }
        BulkRequest.Builder builder = new BulkRequest.Builder();
        for (KnowledgeDocument doc : chunks) {
            builder.operations(op -> op.index(idx -> idx.index(index).id(doc.id()).document(doc)));
        }
        BulkResponse response = client.bulk(builder.build());
        if (response.errors()) {
            response.items().stream()
                    .filter(item -> item.error() != null)
                    .forEach(item -> log.error("[A-08] 切片写入失败 id={} 原因={}",
                            item.id(), item.error().reason()));
            throw new IOException("知识库批量写入失败");
        }
        client.indices().refresh(r -> r.index(index));
        return chunks.size();
    }

    /**
     * 增量写入单个知识切片（用于自学习审核入库），不重建整个索引、不影响已有文档。
     *
     * @param document 已提交到 PostgreSQL 的源文档
     */
    public synchronized void indexDocument(KbDocument document) throws IOException {
        ensureIndex();
        bulkIndex(INDEX, fillEmbeddings(chunk(enabledDocs(List.of(document)))));
    }

    /**
     * 批量为切片填充语义向量，分批调用百炼接口，返回带向量的新列表。
     * 接口失败的批次对应切片保持原向量（可能为 null），不阻断整体写入。
     */
    private List<KnowledgeDocument> fillEmbeddings(List<KnowledgeDocument> chunks) {
        if (!embeddingConfigured()) {
            return chunks;
        }
        List<KnowledgeDocument> result = new ArrayList<>(chunks.size());
        for (int start = 0; start < chunks.size(); start += EMBED_BATCH_SIZE) {
            int end = Math.min(start + EMBED_BATCH_SIZE, chunks.size());
            List<KnowledgeDocument> batch = chunks.subList(start, end);
            List<String> texts = batch.stream().map(this::embeddingText).toList();
            List<float[]> vectors = embeddingClient.embedBatch(texts);
            for (int i = 0; i < batch.size(); i++) {
                KnowledgeDocument doc = batch.get(i);
                float[] vector = vectors.size() == batch.size() ? vectors.get(i) : null;
                if (vector == null) {
                    result.add(doc);
                } else {
                    result.add(new KnowledgeDocument(doc.id(), doc.docId(), doc.title(),
                            doc.category(), doc.source(), doc.chunkNo(), doc.content(), vector));
                }
            }
        }
        return result;
    }

    /**
     * 生成用于向量化的文本：标题加正文，让语义同时覆盖两者。
     */
    private String embeddingText(KnowledgeDocument doc) {
        String title = doc.title() == null ? "" : doc.title();
        String content = doc.content() == null ? "" : doc.content();
        return title.isBlank() ? content : title + "。" + content;
    }

    /**
     * 存量数据回填：为缺少向量的切片补生成向量并更新，返回本次回填条数。
     * 不删除、不重建索引，已有向量的切片保持不变。
     */
    public synchronized long backfillEmbeddings() throws IOException {
        if (!embeddingConfigured()) {
            return 0;
        }
        List<KnowledgeDocument> all = listAll();
        List<KnowledgeDocument> missing = all.stream()
                .filter(d -> d.embedding() == null || d.embedding().length == 0)
                .toList();
        if (missing.isEmpty()) {
            log.info("[A-08] 存量切片均已含向量，无需回填");
            return 0;
        }
        List<KnowledgeDocument> filled = fillEmbeddings(missing).stream()
                .filter(doc -> doc.embedding() != null && doc.embedding().length == dashScopeProperties.getDimension())
                .toList();
        return bulkIndex(INDEX, filled);
    }

    /**
     * 统计索引中的切片数量。
     */
    public long count() throws IOException {
        CountResponse response = client.count(c -> c.index(INDEX));
        return response.count();
    }

    /**
     * 列出全部切片（按 docId、chunkNo 排序），用于管理端查看。
     */
    public List<KnowledgeDocument> listAll() throws IOException {
        SearchResponse<KnowledgeDocument> response = client.search(s -> s
                .index(INDEX)
                .size(500)
                .sort(so -> so.field(f -> f.field("docId").unmappedType(FieldType.Keyword)))
                .sort(so -> so.field(f -> f.field("chunkNo"))),
                KnowledgeDocument.class);
        return response.hits().hits().stream().map(Hit::source).toList();
    }

    /**
     * 加载原始制度文档并切片（B-18）。
     * 优先读 PG 制度文档表 kb_document（enabled=1，按 sort_order、doc_id 排序），
     * 表为空或读取失败时回退 classpath 的 knowledge-base.json，保证开箱即用。
     */
    private List<KnowledgeDocument> loadAndChunk() throws IOException {
        return chunk(loadSourceDocs());
    }

    private List<KnowledgeDocument> chunk(List<SourceDoc> sourceDocs) {
        List<KnowledgeDocument> result = new ArrayList<>();
        for (SourceDoc src : sourceDocs) {
            List<String> pieces = splitContent(src.content == null ? "" : src.content.trim());
            for (int i = 0; i < pieces.size(); i++) {
                String id = src.docId + "-" + i;
                result.add(new KnowledgeDocument(id, src.docId, src.title, src.category,
                        src.source, i, pieces.get(i), null));
            }
        }
        return result;
    }

    /**
     * 数据库优先加载源文档；异常或空表时回退 classpath。
     */
    private List<SourceDoc> loadSourceDocs() throws IOException {
        try {
            List<KbDocument> rows = loadDatabaseDocs();
            if (!rows.isEmpty()) {
                log.info("[B-18] 制度文档从 kb_document 表加载 {} 篇", rows.size());
                return enabledDocs(rows);
            }
            log.info("[B-18] kb_document 表为空，回退 classpath 制度文档");
        } catch (Exception e) {
            log.warn("[B-18] kb_document 表读取失败，回退 classpath 制度文档：{}", e.getMessage());
        }
        ClassPathResource resource = new ClassPathResource("knowledge/knowledge-base.json");
        try (var stream = resource.getInputStream()) {
            return List.of(objectMapper.readValue(stream, SourceDoc[].class));
        }
    }

    private List<KbDocument> loadDatabaseDocs() {
        return kbDocumentMapper.selectList(new LambdaQueryWrapper<KbDocument>()
                .orderByAsc(KbDocument::getSortOrder).orderByAsc(KbDocument::getDocId));
    }

    private List<SourceDoc> enabledDocs(List<KbDocument> rows) {
        return rows.stream().filter(row -> Short.valueOf((short) 1).equals(row.getEnabled())).map(row -> {
            SourceDoc doc = new SourceDoc();
            doc.docId = row.getDocId();
            doc.title = row.getTitle();
            doc.category = row.getCategory();
            doc.source = row.getSource();
            doc.content = row.getContent();
            return doc;
        }).toList();
    }

    /**
     * 按中文句号、换行切分长文本，尽量使每片不超过 {@link #MAX_CHUNK_CHARS}。
     */
    private List<String> splitContent(String content) {
        List<String> pieces = new ArrayList<>();
        if (content.length() <= MAX_CHUNK_CHARS) {
            pieces.add(content);
            return pieces;
        }

        String[] sentences = content.split("(?<=[。！？；\\n])");
        StringBuilder buffer = new StringBuilder();
        for (String sentence : sentences) {
            if (buffer.length() + sentence.length() > MAX_CHUNK_CHARS && buffer.length() > 0) {
                pieces.add(buffer.toString().trim());
                buffer.setLength(0);
            }
            buffer.append(sentence);
        }
        if (buffer.length() > 0) {
            pieces.add(buffer.toString().trim());
        }
        return pieces;
    }

    /**
     * classpath 原始文档结构（仅用于反序列化）。
     */
    private static class SourceDoc {
        public String docId;
        public String title;
        public String category;
        public String source;
        public String content;
    }
}
