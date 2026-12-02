package com.agri.cms.ai.knowledge;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.agri.cms.ai.client.EmbeddingClient;
import com.agri.cms.ai.client.RerankClient;
import com.agri.cms.ai.client.RerankResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库检索服务（召回优化三层：Query Rewrite + Hybrid 混合检索 + Rerank 重排）。
 *
 * 召回阶段并行获取两类结果：
 * 1. 关键词路——用原始问题与 {@link QueryRewriteService} 改写得到的多个规范查询，
 *    分别做 BM25 检索，每一路各自保留排名；
 * 2. 语义路——对原始问题生成向量，做 kNN 近邻检索。
 *
 * 先用 RRF（Reciprocal Rank Fusion，倒数排名融合）在应用层把各路排名融合成候选池，
 * 不依赖不同检索方式的分数尺度是否可比；再用百炼 Rerank 模型对候选按真实相关性
 * 精排，取最终结果。向量或重排接口失败时对应环节自动跳过，逐层退化为纯多路 BM25，
 * 保证可用性与向后兼容。
 *
 * @author agrinav
 */
@Service
public class KnowledgeRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetrievalService.class);

    /** 默认最终返回的切片数量 */
    private static final int DEFAULT_TOP_K = 4;

    /** 每个 BM25 查询各自召回的候选数 */
    private static final int PER_QUERY_SIZE = 10;

    /** 向量 kNN 召回的候选数 */
    private static final int VECTOR_SIZE = 10;

    /** RRF 平滑常数，经验值 60，削弱头部排名差异、避免单路主导 */
    private static final int RRF_K = 60;

    /** RRF 融合后送入重排模型的候选数量，先粗排再精排，候选越多重排价值越大 */
    private static final int RERANK_CANDIDATES = 10;

    private final ElasticsearchClient client;
    private final QueryRewriteService queryRewriteService;
    private final EmbeddingClient embeddingClient;
    private final RerankClient rerankClient;

    public KnowledgeRetrievalService(ElasticsearchClient client,
                                     QueryRewriteService queryRewriteService,
                                     EmbeddingClient embeddingClient,
                                     RerankClient rerankClient) {
        this.client = client;
        this.queryRewriteService = queryRewriteService;
        this.embeddingClient = embeddingClient;
        this.rerankClient = rerankClient;
    }

    /**
     * 按默认数量混合检索与问题最相关的切片。
     */
    public List<KnowledgeDocument> retrieve(String question) {
        return retrieve(question, DEFAULT_TOP_K);
    }

    /**
     * 混合检索并按 RRF 融合，返回最终切片。
     *
     * @param question 用户问题
     * @param topK     最终返回切片数量
     * @return 相关切片；全部检索异常时返回空列表由上层兜底
     */
    public List<KnowledgeDocument> retrieve(String question, int topK) {
        if (question == null || question.isBlank()) {
            return List.of();
        }

        List<String> queries = new ArrayList<>();
        queries.add(question);
        // 改写失败返回空列表，这里自然只剩原始问题一路，保证向后兼容
        queries.addAll(queryRewriteService.rewrite(question));

        // 每个元素是一路检索的有序结果，作为 RRF 的一个独立排名来源
        List<List<KnowledgeDocument>> rankedLists = new ArrayList<>();
        for (String query : queries) {
            rankedLists.add(searchSingle(query, PER_QUERY_SIZE));
        }
        // 语义路：仅用原始问题向量做一次 kNN，语义检索对用词不敏感，无需对改写重复向量化
        List<KnowledgeDocument> vectorHits = searchVector(question, VECTOR_SIZE);
        if (!vectorHits.isEmpty()) {
            rankedLists.add(vectorHits);
        }

        // RRF 先粗排出候选池，再由重排模型按真实相关性精排，避免直接用融合名次截断
        List<KnowledgeDocument> candidates = reciprocalRankFusion(rankedLists, RERANK_CANDIDATES);
        List<KnowledgeDocument> finalDocs = applyRerank(question, candidates, topK);
        log.info("[A-08] 检索“{}”共 {} 路排名（BM25 {} 路 + 语义 {} 路），候选 {} 个，重排返回 {} 个切片",
                question, rankedLists.size(), queries.size(), vectorHits.isEmpty() ? 0 : 1,
                candidates.size(), finalDocs.size());
        return finalDocs;
    }

    /**
     * 应用层 RRF 融合：对每个文档累加各路的 1/(RRF_K + 名次)，按总分降序返回。
     */
    private List<KnowledgeDocument> reciprocalRankFusion(List<List<KnowledgeDocument>> rankedLists, int topK) {
        Map<String, Float> scores = new LinkedHashMap<>();
        Map<String, KnowledgeDocument> docRef = new LinkedHashMap<>();

        for (List<KnowledgeDocument> ranked : rankedLists) {
            for (int rank = 0; rank < ranked.size(); rank++) {
                KnowledgeDocument doc = ranked.get(rank);
                docRef.putIfAbsent(doc.id(), doc);
                // 名次从 1 开始计，避免 rank=0 时贡献过大
                float contribution = 1f / (RRF_K + rank + 1);
                scores.merge(doc.id(), contribution, Float::sum);
            }
        }

        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Float>comparingByValue().reversed())
                .map(e -> docRef.get(e.getKey()))
                .limit(topK)
                .toList();
    }

    /**
     * 用百炼重排模型对候选切片精排，返回最终结果。
     * 重排失败或返回为空时，保持 RRF 候选顺序截断，保证主流程可用。
     */
    private List<KnowledgeDocument> applyRerank(String question,
                                                List<KnowledgeDocument> candidates,
                                                int topK) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        // 重排输入同样用标题加正文，与入库向量文本口径保持一致
        List<String> documents = candidates.stream()
                .map(d -> d.title() == null || d.title().isBlank()
                        ? d.content()
                        : d.title() + "。" + d.content())
                .toList();
        List<RerankResult> results = rerankClient.rerank(question, documents, topK);
        if (results.isEmpty()) {
            return candidates.stream().limit(topK).toList();
        }
        List<KnowledgeDocument> reranked = new ArrayList<>();
        for (RerankResult result : results) {
            int index = result.index();
            if (index >= 0 && index < candidates.size()) {
                reranked.add(candidates.get(index));
            }
        }
        return reranked;
    }

    /**
     * 单路 BM25 检索：在标题（加权）与正文中按相关性返回，单路异常不影响其他路。
     */
    private List<KnowledgeDocument> searchSingle(String query, int size) {
        try {
            SearchResponse<KnowledgeDocument> response = client.search(s -> s
                            .index(KnowledgeIndexService.INDEX)
                            .size(size)
                            .query(q -> q.multiMatch(m -> m
                                    .query(query)
                                    .fields("title^2", "content"))),
                    KnowledgeDocument.class);
            return response.hits().hits().stream()
                    .map(Hit::source)
                    .filter(d -> d != null)
                    .toList();
        } catch (IOException e) {
            log.error("[A-08] 单路 BM25 检索失败，query=“{}”，该路跳过", query, e);
            return List.of();
        }
    }

    /**
     * 单路向量 kNN 检索：把问题向量化后在 embedding 字段上找近邻。
     * 向量化或检索失败时返回空列表，由调用方退化为纯关键词检索。
     */
    private List<KnowledgeDocument> searchVector(String question, int size) {
        float[] queryVector = embeddingClient.embed(question);
        if (queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        List<Float> vectorList = toFloatList(queryVector);
        try {
            SearchResponse<KnowledgeDocument> response = client.search(s -> s
                            .index(KnowledgeIndexService.INDEX)
                            .knn(k -> k.field("embedding")
                                    .queryVector(vectorList)
                                    .numCandidates(size * 2L)
                                    .k(size))
                            .size(size),
                    KnowledgeDocument.class);
            return response.hits().hits().stream()
                    .map(Hit::source)
                    .filter(d -> d != null)
                    .toList();
        } catch (IOException e) {
            log.error("[A-08] 向量 kNN 检索失败，该路跳过", e);
            return List.of();
        }
    }

    private List<Float> toFloatList(float[] vector) {
        List<Float> list = new ArrayList<>(vector.length);
        for (float v : vector) {
            list.add(v);
        }
        return list;
    }
}
