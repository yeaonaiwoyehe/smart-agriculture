package com.agri.cms.ai.knowledge;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.CountResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch._types.mapping.FieldType;
import com.agri.cms.ai.client.EmbeddingClient;
import com.agri.cms.ai.config.DashScopeProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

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

    /** 知识库索引名 */
    public static final String INDEX = "agri_knowledge";

    /** 单个切片最大字符数 */
    private static final int MAX_CHUNK_CHARS = 400;

    /** 单次批量生成向量的最大条数，控制请求体大小 */
    private static final int EMBED_BATCH_SIZE = 10;

    private final ElasticsearchClient client;
    private final ObjectMapper objectMapper;
    private final EmbeddingClient embeddingClient;
    private final DashScopeProperties dashScopeProperties;

    public KnowledgeIndexService(ElasticsearchClient client,
                                 ObjectMapper objectMapper,
                                 EmbeddingClient embeddingClient,
                                 DashScopeProperties dashScopeProperties) {
        this.client = client;
        this.objectMapper = objectMapper;
        this.embeddingClient = embeddingClient;
        this.dashScopeProperties = dashScopeProperties;
    }

    /**
     * 启动后确保索引存在，若为空则自动初始化文档。
     */
    @PostConstruct
    public void initOnStartup() {
        try {
            ensureIndex();
            long count = count();
            if (count == 0) {
                long loaded = rebuild();
                log.info("[A-08] 知识库启动初始化完成，写入 {} 个切片", loaded);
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
    public void ensureIndex() throws IOException {
        boolean exists = client.indices().exists(e -> e.index(INDEX)).value();
        if (!exists) {
            client.indices().create(c -> c.index(INDEX)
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
                                    .similarity("cosine")))));
            log.info("[A-08] 创建知识库索引 {}", INDEX);
            return;
        }
        // 已存在的旧索引：幂等补上新向量字段，已有该字段时调用无副作用
        client.indices().putMapping(pm -> pm.index(INDEX)
                .properties("embedding", p -> p.denseVector(dv -> dv
                        .dims(dashScopeProperties.getDimension())
                        .index(true)
                        .similarity("cosine"))));
    }

    /**
     * 重建知识库：删除旧索引后重新加载并写入，返回写入的切片数。
     */
    public long rebuild() throws IOException {
        boolean exists = client.indices().exists(e -> e.index(INDEX)).value();
        if (exists) {
            client.indices().delete(d -> d.index(INDEX));
        }
        ensureIndex();

        List<KnowledgeDocument> chunks = loadAndChunk();
        return bulkIndex(chunks);
    }

    /**
     * 批量写入切片，返回写入数量。
     */
    private long bulkIndex(List<KnowledgeDocument> chunks) throws IOException {
        List<KnowledgeDocument> withVectors = fillEmbeddings(chunks);
        BulkRequest.Builder builder = new BulkRequest.Builder();
        for (KnowledgeDocument doc : withVectors) {
            builder.operations(op -> op.index(idx -> idx.index(INDEX).id(doc.id()).document(doc)));
        }
        BulkResponse response = client.bulk(builder.build());
        if (response.errors()) {
            response.items().stream()
                    .filter(item -> item.error() != null)
                    .forEach(item -> log.error("[A-08] 切片写入失败 id={} 原因={}",
                            item.id(), item.error().reason()));
        }
        client.indices().refresh(r -> r.index(INDEX));
        return chunks.size();
    }

    /**
     * 增量写入单个知识切片（用于自学习审核入库），不重建整个索引、不影响已有文档。
     *
     * @param doc 待写入的知识切片，其 id 作为 ES 文档主键
     */
    public void indexDocument(KnowledgeDocument doc) throws IOException {
        float[] vector = embeddingClient.embed(embeddingText(doc));
        KnowledgeDocument toIndex = vector == null
                ? doc
                : new KnowledgeDocument(doc.id(), doc.docId(), doc.title(), doc.category(),
                        doc.source(), doc.chunkNo(), doc.content(), vector);
        client.index(i -> i.index(INDEX).id(toIndex.id()).document(toIndex));
        client.indices().refresh(r -> r.index(INDEX));
        log.info("[自学习] 单条知识已增量写入索引 id={} docId={} 向量={}",
                toIndex.id(), toIndex.docId(), vector != null ? "已生成" : "缺失");
    }

    /**
     * 批量为切片填充语义向量，分批调用百炼接口，返回带向量的新列表。
     * 接口失败的批次对应切片保持原向量（可能为 null），不阻断整体写入。
     */
    private List<KnowledgeDocument> fillEmbeddings(List<KnowledgeDocument> chunks) {
        List<KnowledgeDocument> result = new ArrayList<>(chunks.size());
        for (int start = 0; start < chunks.size(); start += EMBED_BATCH_SIZE) {
            int end = Math.min(start + EMBED_BATCH_SIZE, chunks.size());
            List<KnowledgeDocument> batch = chunks.subList(start, end);
            List<String> texts = batch.stream().map(this::embeddingText).toList();
            List<float[]> vectors = embeddingClient.embedBatch(texts);
            for (int i = 0; i < batch.size(); i++) {
                KnowledgeDocument doc = batch.get(i);
                float[] vector = i < vectors.size() ? vectors.get(i) : null;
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
    public long backfillEmbeddings() throws IOException {
        ensureIndex();
        List<KnowledgeDocument> all = listAll();
        List<KnowledgeDocument> missing = all.stream()
                .filter(d -> d.embedding() == null || d.embedding().length == 0)
                .toList();
        if (missing.isEmpty()) {
            log.info("[A-08] 存量切片均已含向量，无需回填");
            return 0;
        }
        List<KnowledgeDocument> filled = fillEmbeddings(missing);
        BulkRequest.Builder builder = new BulkRequest.Builder();
        for (KnowledgeDocument doc : filled) {
            if (doc.embedding() != null && doc.embedding().length > 0) {
                builder.operations(op -> op.index(idx -> idx.index(INDEX).id(doc.id()).document(doc)));
            }
        }
        BulkResponse response = client.bulk(builder.build());
        if (response.errors()) {
            response.items().stream()
                    .filter(item -> item.error() != null)
                    .forEach(item -> log.error("[A-08] 向量回填失败 id={} 原因={}",
                            item.id(), item.error().reason()));
        }
        client.indices().refresh(r -> r.index(INDEX));
        log.info("[A-08] 存量向量回填完成，共更新 {} 个切片", filled.size());
        return filled.size();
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
     * 从 classpath 加载原始制度文档并切片。
     */
    private List<KnowledgeDocument> loadAndChunk() throws IOException {
        ClassPathResource resource = new ClassPathResource("knowledge/knowledge-base.json");
        SourceDoc[] sourceDocs = objectMapper.readValue(resource.getInputStream(), SourceDoc[].class);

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
