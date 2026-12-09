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
 * 精排，并按 {@link KnowledgeRetrievalProperties#getMinRerankScore()} 丢弃低相关切片。
 * 向量或重排接口失败时对应环节自动跳过，逐层退化为纯多路 BM25，保证可用性与向后兼容。
 *
 * 检索参数（topK、各路召回数、RRF 常数、候选数、相关性阈值）全部来自配置，
 * 不再写死在代码里。
 *
 * {@link #retrieveWithTrace} 在返回切片的同时给出每一片的命中分数、名次与被丢弃的切片，
 * 供问答环节做切片级审计；{@link #retrieve} 只返回切片，保持原有调用方式不变。
 *
 * @author agrinav
 */
@Service
public class KnowledgeRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetrievalService.class);

    private final ElasticsearchClient client;
    private final QueryRewriteService queryRewriteService;
    private final EmbeddingClient embeddingClient;
    private final RerankClient rerankClient;
    private final KnowledgeRetrievalProperties properties;
    /** 专用向量库：语义路优先走 Qdrant，不可用时回退 ES kNN */
    private final QdrantVectorStore qdrantVectorStore;

    public KnowledgeRetrievalService(ElasticsearchClient client,
                                     QueryRewriteService queryRewriteService,
                                     EmbeddingClient embeddingClient,
                                     RerankClient rerankClient,
                                     KnowledgeRetrievalProperties properties,
                                     QdrantVectorStore qdrantVectorStore) {
        this.client = client;
        this.queryRewriteService = queryRewriteService;
        this.embeddingClient = embeddingClient;
        this.rerankClient = rerankClient;
        this.properties = properties;
        this.qdrantVectorStore = qdrantVectorStore;
    }

    /**
     * 按配置的默认数量混合检索与问题最相关的切片。
     */
    public List<KnowledgeDocument> retrieve(String question) {
        return retrieve(question, properties.getTopK());
    }

    /**
     * 混合检索并按 RRF 融合、重排，返回最终切片。
     *
     * @param question 用户问题
     * @param topK     最终返回切片数量；非正数时用配置默认值，超过配置上限时按上限截断
     * @return 相关切片；低于相关性阈值或全部检索异常时返回空列表，由上层兜底
     */
    public List<KnowledgeDocument> retrieve(String question, int topK) {
        return retrieveWithTrace(question, topK).documents();
    }

    /**
     * 按配置的默认数量检索，并返回带切片级溯源信息的完整结果。
     */
    public KnowledgeRetrievalResult retrieveWithTrace(String question) {
        return retrieveWithTrace(question, properties.getTopK());
    }

    /**
     * 混合检索并按 RRF 融合、重排，返回带切片级溯源信息的完整结果。
     *
     * @param question 用户问题
     * @param topK     最终返回切片数量；非正数时用配置默认值，超过配置上限时按上限截断
     * @return 检索结果；全部检索异常或全部低于阈值时 documents 为空，由上层兜底
     */
    public KnowledgeRetrievalResult retrieveWithTrace(String question, int topK) {
        if (question == null || question.isBlank()) {
            return KnowledgeRetrievalResult.empty();
        }
        int finalTopK = normalizeTopK(topK);

        List<String> queries = new ArrayList<>();
        queries.add(question);
        // 改写失败返回空列表，这里自然只剩原始问题一路，保证向后兼容
        queries.addAll(queryRewriteService.rewrite(question));

        // 每个元素是一路检索的有序结果，作为 RRF 的一个独立排名来源
        List<List<KnowledgeDocument>> rankedLists = new ArrayList<>();
        for (String query : queries) {
            rankedLists.add(searchSingle(query, properties.getPerQuerySize()));
        }
        // 语义路：仅用原始问题向量做一次 kNN，语义检索对用词不敏感，无需对改写重复向量化
        List<KnowledgeDocument> vectorHits = searchVector(question, properties.getVectorSize());
        if (!vectorHits.isEmpty()) {
            rankedLists.add(vectorHits);
        }

        // RRF 先粗排出候选池，再由重排模型按真实相关性精排，避免直接用融合名次截断
        List<KnowledgeDocument> candidates =
                reciprocalRankFusion(rankedLists, properties.getRerankCandidates());
        RerankOutcome outcome = applyRerank(question, candidates, finalTopK);
        log.info("[A-08] 检索“{}”共 {} 路排名（BM25 {} 路 + 语义 {} 路），候选 {} 个，最终返回 {} 个切片，丢弃 {} 个",
                question, rankedLists.size(), queries.size(), vectorHits.isEmpty() ? 0 : 1,
                candidates.size(), outcome.documents().size(), outcome.dropped().size());
        return new KnowledgeRetrievalResult(outcome.documents(), outcome.hits(), outcome.dropped(),
                candidates.size(), finalTopK, outcome.rerankApplied());
    }

    /**
     * 归一化调用方传入的 topK：非正数取配置默认值，超过上限按上限截断。
     */
    private int normalizeTopK(int topK) {
        int max = Math.max(1, properties.getMaxTopK());
        int fallback = Math.min(Math.max(1, properties.getTopK()), max);
        return topK <= 0 ? fallback : Math.min(topK, max);
    }

    /**
     * 应用层 RRF 融合：对每个文档累加各路的 1/(RRF_K + 名次)，按总分降序返回。
     */
    private List<KnowledgeDocument> reciprocalRankFusion(List<List<KnowledgeDocument>> rankedLists, int topK) {
        Map<String, Float> scores = new LinkedHashMap<>();
        Map<String, KnowledgeDocument> docRef = new LinkedHashMap<>();
        int rrfK = Math.max(1, properties.getRrfK());

        for (List<KnowledgeDocument> ranked : rankedLists) {
            for (int rank = 0; rank < ranked.size(); rank++) {
                KnowledgeDocument doc = ranked.get(rank);
                docRef.putIfAbsent(doc.id(), doc);
                // 名次从 1 开始计，避免 rank=0 时贡献过大
                float contribution = 1f / (rrfK + rank + 1);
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
     * 用百炼重排模型对候选切片精排，并按相关性阈值过滤，返回最终结果与命中明细。
     * 重排失败或返回为空时，保持 RRF 候选顺序截断，保证主流程可用；
     * 该退化路径没有可比的相关性分数，因此不做阈值过滤（命中明细里分数为 null）。
     */
    private RerankOutcome applyRerank(String question,
                                      List<KnowledgeDocument> candidates,
                                      int topK) {
        if (candidates.isEmpty()) {
            return new RerankOutcome(List.of(), List.of(), List.of(), false);
        }
        // 重排输入同样用标题加正文，与入库向量文本口径保持一致
        List<String> documents = candidates.stream()
                .map(d -> d.title() == null || d.title().isBlank()
                        ? d.content()
                        : d.title() + "。" + d.content())
                .toList();
        List<RerankResult> results = rerankClient.rerank(question, documents, topK);
        if (results.isEmpty()) {
            log.warn("[A-08] 重排不可用，退回 RRF 名次截断，本轮不应用相关性阈值");
            List<KnowledgeDocument> fallback = candidates.stream().limit(topK).toList();
            List<KnowledgeHit> hits = new ArrayList<>(fallback.size());
            for (int i = 0; i < fallback.size(); i++) {
                hits.add(KnowledgeHit.of(fallback.get(i), null, i + 1));
            }
            return new RerankOutcome(fallback, hits, List.of(), false);
        }

        double threshold = properties.getMinRerankScore();
        List<KnowledgeDocument> kept = new ArrayList<>();
        List<KnowledgeHit> hits = new ArrayList<>();
        List<KnowledgeHit> dropped = new ArrayList<>();
        for (RerankResult result : results) {
            int index = result.index();
            if (index < 0 || index >= candidates.size()) {
                continue;
            }
            KnowledgeDocument doc = candidates.get(index);
            if (result.relevanceScore() < threshold) {
                dropped.add(KnowledgeHit.of(doc, result.relevanceScore(), 0));
                continue;
            }
            kept.add(doc);
            hits.add(KnowledgeHit.of(doc, result.relevanceScore(), kept.size()));
        }

        if (kept.isEmpty()) {
            // 全部低于阈值：按"知识库未命中"处理，由上层兜底并收集自学习，不把噪声喂给大模型
            log.info("[A-08] “{}”命中切片均低于相关性阈值 {}，判为未命中，已丢弃：{}",
                    question, threshold, describe(dropped));
        } else if (!dropped.isEmpty()) {
            log.info("[A-08] “{}”按相关性阈值 {} 丢弃 {} 个低相关切片：{}",
                    question, threshold, dropped.size(), describe(dropped));
        }
        return new RerankOutcome(kept, hits, dropped, true);
    }

    /**
     * 把被丢弃的切片拼成「切片ID=分数」的日志文本，便于观察阈值是否误杀。
     */
    private String describe(List<KnowledgeHit> hits) {
        List<String> parts = new ArrayList<>(hits.size());
        for (KnowledgeHit hit : hits) {
            parts.add(hit.score() == null ? hit.id() : hit.id() + "=" + String.format("%.4f", hit.score()));
        }
        return String.join("，", parts);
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
        // 语义路优先走专用向量库 Qdrant；不可用（网络/集合缺失）时回退 ES kNN
        if (qdrantVectorStore.enabled()) {
            try {
                List<KnowledgeDocument> qdrantHits = qdrantVectorStore.search(queryVector, size);
                if (!qdrantHits.isEmpty()) {
                    return qdrantHits;
                }
                log.warn("[A-08] Qdrant 语义召回为空，回退 ES kNN（集合可能还没重建）");
            } catch (Exception e) {
                log.warn("[A-08] Qdrant 语义召回失败，回退 ES kNN：{}", e.getMessage());
            }
        }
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

    /**
     * 重排结果：保留切片、命中明细、被丢弃切片与是否真正应用了重排。
     */
    private record RerankOutcome(List<KnowledgeDocument> documents,
                                 List<KnowledgeHit> hits,
                                 List<KnowledgeHit> dropped,
                                 boolean rerankApplied) {
    }
}
