package com.agri.cms.ai.knowledge;

import java.util.List;

/**
 * 一次知识库检索的完整结果（含切片级溯源信息）。
 *
 * 问答环节用它既能拿到喂给大模型的切片（{@link #documents()}），也能拿到
 * 每一片的命中分数与名次（{@link #hits()}）、被相关性阈值丢弃的切片
 * （{@link #dropped()}），从而把"检索到了什么、为什么保留/丢弃"落库追溯。
 *
 * @param documents      最终保留的切片，按相关性从高到低
 * @param hits           最终保留切片的命中明细（与 documents 一一对应）
 * @param dropped        低于相关性阈值被丢弃的切片
 * @param candidateCount RRF 融合后进入重排的候选数量
 * @param topK           本次生效的返回条数上限
 * @param rerankApplied  本次是否成功应用了重排（false 表示退化为 RRF 名次）
 * @author agrinav
 */
public record KnowledgeRetrievalResult(
        List<KnowledgeDocument> documents,
        List<KnowledgeHit> hits,
        List<KnowledgeHit> dropped,
        int candidateCount,
        int topK,
        boolean rerankApplied
) {

    /**
     * 空结果：检索未执行或全部未命中时使用，保证调用方不必判空。
     */
    public static KnowledgeRetrievalResult empty() {
        return new KnowledgeRetrievalResult(List.of(), List.of(), List.of(), 0, 0, false);
    }

    /**
     * 是否命中（至少保留了一片）。
     */
    public boolean hit() {
        return documents != null && !documents.isEmpty();
    }
}
