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
 * 百炼向量（Embedding）客户端。
 *
 * 把文本转成固定维度的浮点向量，供语义检索与混合检索使用。所有网络异常均做
 * 兜底处理：单条失败返回 null、批量失败返回空列表，绝不向上抛出，保证调用方
 * 能平滑退回纯 BM25 检索。
 *
 * @author agrinav
 */
@Component
public class EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingClient.class);

    private final RestClient restClient;
    private final DashScopeProperties properties;

    public EmbeddingClient(@Qualifier("dashScopeRestClient") RestClient restClient,
                           DashScopeProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * 生成单条文本的向量。
     *
     * @param text 待向量化文本
     * @return 向量；失败时返回 null
     */
    public float[] embed(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<float[]> vectors = embedBatch(List.of(text));
        return vectors.isEmpty() ? null : vectors.get(0);
    }

    /**
     * 批量生成向量。
     *
     * @param texts 待向量化文本列表
     * @return 与输入顺序一致的向量列表；失败时返回空列表
     */
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        Map<String, Object> request = Map.of(
                "model", properties.getEmbeddingModel(),
                "input", texts,
                "dimensions", properties.getDimension(),
                "encoding_format", "float");
        try {
            Map<?, ?> response = restClient.post()
                    .uri(properties.getEmbeddingPath())
                    .body(request)
                    .retrieve()
                    .body(Map.class);
            return extractVectors(response);
        } catch (Exception e) {
            log.warn("百炼 Embedding 调用失败，将退回纯关键词检索: {}", e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<float[]> extractVectors(Map<?, ?> response) {
        if (response == null) {
            return List.of();
        }
        Object dataObj = response.get("data");
        if (!(dataObj instanceof List<?> dataList)) {
            return List.of();
        }
        List<float[]> result = new ArrayList<>(dataList.size());
        for (Object item : dataList) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Object embObj = map.get("embedding");
            if (!(embObj instanceof List<?> numbers)) {
                continue;
            }
            float[] vector = new float[numbers.size()];
            for (int i = 0; i < numbers.size(); i++) {
                vector[i] = ((Number) numbers.get(i)).floatValue();
            }
            result.add(vector);
        }
        return result;
    }
}
