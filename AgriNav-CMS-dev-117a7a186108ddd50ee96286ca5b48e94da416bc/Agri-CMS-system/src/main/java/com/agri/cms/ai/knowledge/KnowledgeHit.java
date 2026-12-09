package com.agri.cms.ai.knowledge;

/**
 * 一条命中的知识切片（含检索分数），用于切片级追溯。
 *
 * 与 {@link KnowledgeDocument} 的区别：文档对象只保留内容，这里额外带上本次
 * 检索给出的分数与排名，便于事后核对"当时为什么命中这一片"。
 *
 * @param id      ES 切片主键，形如 KB-002-0（docId-chunkNo）
 * @param docId   源文档编号，如 KB-002
 * @param chunkNo 该文档内的切片序号，从 0 开始
 * @param title   文档标题
 * @param source  制度出处，用于回答来源标注
 * @param score   重排相关性分数；重排未生效时为 null（此时无可比分数）
 * @param rank    本次结果中的最终名次，从 1 开始
 * @author agrinav
 */
public record KnowledgeHit(
        String id,
        String docId,
        Integer chunkNo,
        String title,
        String source,
        Float score,
        int rank
) {

    /**
     * 由切片与分数构造一条命中记录。
     */
    public static KnowledgeHit of(KnowledgeDocument doc, Float score, int rank) {
        return new KnowledgeHit(doc.id(), doc.docId(), doc.chunkNo(),
                doc.title(), doc.source(), score, rank);
    }
}
