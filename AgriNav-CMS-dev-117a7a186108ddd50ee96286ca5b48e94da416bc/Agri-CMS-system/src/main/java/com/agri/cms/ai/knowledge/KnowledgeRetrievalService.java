package com.agri.cms.ai.knowledge;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库检索服务（A-08 RAG，召回优化第 1 层接入 Query Rewrite）。
 *
 * 先用 {@link QueryRewriteService} 把口语问题改写为若干规范查询，再用原始问题
 * 与各改写查询分别做 BM25 检索，按文档主键合并去重后返回，缓解“用户用词”
 * 与“文档用词”不一致导致的召回不足。改写失败或为空时自动退化为仅用原始问题
 * 单路检索，行为与改造前一致。
 *
 * @author agrinav
 */
@Service
public class KnowledgeRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetrievalService.class);

    /** 默认返回的切片数量 */
    private static final int DEFAULT_TOP_K = 4;

    private final ElasticsearchClient client;
    private final QueryRewriteService queryRewriteService;

    public KnowledgeRetrievalService(ElasticsearchClient client,
                                     QueryRewriteService queryRewriteService) {
        this.client = client;
        this.queryRewriteService = queryRewriteService;
    }

    /**
     * 按默认数量多路检索与问题最相关的切片。
     */
    public List<KnowledgeDocument> retrieve(String question) {
        return retrieve(question, DEFAULT_TOP_K);
    }

    /**
     * 多路检索与问题最相关的切片：原始问题 + 改写查询分别检索，按文档 id 合并去重。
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

        // 用 LinkedHashMap 按文档主键去重并保留首次出现顺序（原始问题优先）
        Map<String, KnowledgeDocument> merged = new LinkedHashMap<>();
        for (String query : queries) {
            for (KnowledgeDocument doc : searchSingle(query, topK)) {
                merged.putIfAbsent(doc.id(), doc);
            }
        }

        List<KnowledgeDocument> docs = merged.values().stream()
                .limit(topK)
                .toList();
        log.info("[A-08] 检索“{}”共 {} 路查询，合并命中 {} 个切片",
                question, queries.size(), docs.size());
        return docs;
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
            log.error("[A-08] 单路检索失败，query=“{}”，该路跳过", query, e);
            return List.of();
        }
    }
}
