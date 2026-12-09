package com.agri.cms.ai.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Qdrant 向量库客户端（A-08 RAG 的专用向量存储）。
 *
 * 与 Elasticsearch 的分工：
 * <ul>
 *   <li>Elasticsearch：BM25 关键词召回 + 制度文档原文存储；</li>
 *   <li>Qdrant：切片语义向量存储与 kNN 召回（dedicated vector database）。</li>
 * </ul>
 *
 * 两路结果在 {@link KnowledgeRetrievalService} 里用 RRF 融合，再交给 Rerank 精排。
 *
 * 地址与集合名通过环境变量配置（不写死）：
 * <pre>
 *   QDRANT_URL       默认 http://agrinav-qdrant:6333（容器网络内）
 *   QDRANT_COLLECTION 默认 agri_knowledge_chunks
 * </pre>
 * 未配置/不可达时 {@link #enabled()} 为真但调用会抛异常，上层按"该路跳过"处理，
 * 保证向量库故障不影响关键词检索。
 *
 * @author agrinav
 */
@Component
public class QdrantVectorStore {

    private static final Logger log = LoggerFactory.getLogger(QdrantVectorStore.class);
    private static final String DEFAULT_URL = "http://agrinav-qdrant:6333";
    private static final int UPSERT_BATCH = 64;

    private final String baseUrl;
    private final String collection;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    public QdrantVectorStore() {
        this.baseUrl = trimSlash(System.getenv().getOrDefault("QDRANT_URL", DEFAULT_URL));
        this.collection = System.getenv().getOrDefault("QDRANT_COLLECTION", "agri_knowledge_chunks").trim();
    }

    public boolean enabled() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    public String getCollection() {
        return collection;
    }

    public long count() {
        try {
            var res = get("/collections/" + collection);
            var node = mapper.readTree(res);
            return node.path("result").path("points_count").asLong(0);
        } catch (Exception e) {
            log.warn("[A-08] 读取 Qdrant 集合 {} 统计失败：{}", collection, e.getMessage());
            return 0;
        }
    }

    /**
     * 全量重建：删除旧集合并按当前切片重灌，保证与 ES 索引内容一致。
     */
    public void replaceAll(List<KnowledgeDocument> docs, int dim) throws Exception {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        delete("/collections/" + collection);
        ensureCollection(dim);

        long pointId = 1;
        for (int from = 0; from < docs.size(); from += UPSERT_BATCH) {
            int to = Math.min(from + UPSERT_BATCH, docs.size());
            ObjectNode body = mapper.createObjectNode();
            ArrayNode points = body.putArray("points");
            for (int i = from; i < to; i++) {
                KnowledgeDocument doc = docs.get(i);
                ObjectNode point = points.addObject();
                point.put("id", pointId++);
                ArrayNode v = point.putArray("vector");
                for (float f : doc.embedding()) {
                    v.add(f);
                }
                ObjectNode payload = point.putObject("payload");
                payload.put("id", doc.id());
                payload.put("docId", doc.docId());
                payload.put("title", doc.title());
                payload.put("category", doc.category());
                payload.put("source", doc.source());
                payload.put("chunkNo", doc.chunkNo());
                payload.put("content", doc.content());
            }
            put("/collections/" + collection + "/points?wait=true", body.toString());
        }
        log.info("[A-08] Qdrant 集合 {} 重建完成，共 {} 个切片向量", collection, docs.size());
    }

    /**
     * 语义召回：返回与查询向量最相近的切片，payload 还原成 KnowledgeDocument（embedding 不回传）。
     */
    public List<KnowledgeDocument> search(float[] queryVector, int limit) throws Exception {
        ObjectNode body = mapper.createObjectNode();
        ArrayNode vector = body.putArray("vector");
        for (float f : queryVector) {
            vector.add(f);
        }
        body.put("limit", limit);
        body.put("with_payload", true);
        String response = post("/collections/" + collection + "/points/search", body.toString());
        var root = mapper.readTree(response);
        List<KnowledgeDocument> docs = new ArrayList<>();
        for (var point : root.path("result")) {
            var payload = point.path("payload");
            docs.add(new KnowledgeDocument(
                    payload.path("id").asText(),
                    payload.path("docId").asText(),
                    payload.path("title").asText(),
                    payload.path("category").asText(),
                    payload.path("source").asText(),
                    payload.path("chunkNo").asInt(0),
                    payload.path("content").asText(),
                    null));
        }
        return docs;
    }

    private void ensureCollection(int dim) throws Exception {
        ObjectNode body = mapper.createObjectNode();
        ObjectNode vectors = body.putObject("vectors");
        vectors.put("size", dim);
        vectors.put("distance", "Cosine");
        put("/collections/" + collection, body.toString());
    }

    private String get(String path) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET());
    }

    private String put(String path, String json) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json)));
    }

    private String post(String path, String json) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    private void delete(String path) {
        try {
            send(HttpRequest.newBuilder(URI.create(baseUrl + path)).DELETE());
        } catch (Exception e) {
            // 集合不存在时 Qdrant 返回 404，忽略
            log.debug("[A-08] 删除 Qdrant 集合 {} 返回：{}", collection, e.getMessage());
        }
    }

    private String send(HttpRequest.Builder builder) throws Exception {
        HttpResponse<String> response = http.send(builder.timeout(Duration.ofSeconds(20)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("Qdrant " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }

    private static String trimSlash(String url) {
        if (url == null) {
            return DEFAULT_URL;
        }
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
