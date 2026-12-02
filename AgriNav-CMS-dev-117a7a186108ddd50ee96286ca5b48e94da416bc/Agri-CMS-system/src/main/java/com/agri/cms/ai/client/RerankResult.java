package com.agri.cms.ai.client;

/**
 * 重排单条结果。
 *
 * @param index           该文档在重排前候选列表中的原始下标
 * @param relevanceScore  模型给出的相关性分数，越大越相关
 * @author agrinav
 */
public record RerankResult(int index, float relevanceScore) {
}
