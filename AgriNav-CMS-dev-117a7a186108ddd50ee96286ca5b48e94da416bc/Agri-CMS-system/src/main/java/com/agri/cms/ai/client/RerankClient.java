package com.agri.cms.ai.client;

import com.agri.cms.ai.config.DashScopeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 百炼重排（Rerank）客户端。
 *
 * 对初始检索召回的候选文档按与查询的真实相关性重新打分排序。网络异常时返回空
 * 列表，由调用方保持召回原顺序，保证重排失败不影响主流程可用性。
 *
 * @author agrinav
 */
@Component
public class RerankClient {

    private static final Logger log = LoggerFactory.getLogger(RerankClient.class);

    private final RestClient restClient;
    private final DashScopeProperties properties;

    public RerankClient(@Qualifier("dashScopeRestClient") RestClient restClient,
                        DashScopeProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * 对候选文档重排。
     *
     * @param query     用户原始问题
     * @param documents 待重排的候选文本列表
     * @param topN      只返回相关性最高的前 N 条
     * @return 按相关性降序的结果（含原始下标与分数）；失败时返回空列表
     */
    public List<RerankResult> rerank(String query, List<String> documents, int topN) {
        if (query == null || query.isBlank() || documents == null || documents.isEmpty()) {
            return List.of();
        }
        Map<String, Object> request = Map.of(
                "model", properties.getRerankModel(),
                "query", query,
                "documents", documents,
                "top_n", topN);
        try {
            Map<?, ?> response = restClient.post()
                    .uri(properties.getRerankPath())
                    .body(request)
                    .retrieve()
                    .body(Map.class);
            return extractResults(response);
        } catch (Exception e) {
            log.warn("百炼 Rerank 调用失败，将保持召回原顺序: {}", e.getMessage());
            return List.of();
        }
    }

    private List<RerankResult> extractResults(Map<?, ?> response) {
        if (response == null) {
            return List.of();
        }
        Object resultsObj = response.get("results");
        if (!(resultsObj instanceof List<?> resultsList)) {
            return List.of();
        }
        List<RerankResult> result = new ArrayList<>(resultsList.size());
        for (Object item : resultsList) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Object indexObj = map.get("index");
            Object scoreObj = map.get("relevance_score");
            if (indexObj instanceof Number index && scoreObj instanceof Number score) {
                result.add(new RerankResult(index.intValue(), score.floatValue()));
            }
        }
        return result;
    }
}
