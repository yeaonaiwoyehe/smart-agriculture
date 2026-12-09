package com.agri.cms.ai.knowledge;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 知识库检索参数（A-08）。
 *
 * 对应 application-dev.yml 中的 knowledge.retrieval 配置段。原先这些参数是
 * {@link KnowledgeRetrievalService} 里的常量，调整必须改代码重新发版；外置后
 * 可以在不改包的情况下按真实语料调参、灰度验证。
 *
 * 相关性阈值说明：{@code minRerankScore} 作用在重排（Rerank）给出的相关性分数上，
 * 低于该分数的切片会被丢弃；全部被丢弃时上层按"知识库未命中"处理（走兜底话术
 * 并收集到自学习表），而不是把不相关资料硬塞给大模型。重排接口不可用时退回
 * RRF 名次，此时没有可比的相关性分数，不做阈值过滤。0 表示不启用过滤。
 *
 * @author agrinav
 */
@Component
@ConfigurationProperties(prefix = "knowledge.retrieval")
public class KnowledgeRetrievalProperties {

    /** 最终返回给问答环节的切片数量 */
    private int topK = 4;

    /** 单次请求允许的上限，防止调用方传入过大的 topK 放大模型调用成本 */
    private int maxTopK = 20;

    /** 每个 BM25 查询各自召回的候选数 */
    private int perQuerySize = 10;

    /** 向量 kNN 召回的候选数 */
    private int vectorSize = 10;

    /** RRF 平滑常数，经验值 60，削弱头部排名差异、避免单路主导 */
    private int rrfK = 60;

    /** RRF 融合后送入重排模型的候选数量，先粗排再精排，候选越多重排价值越大 */
    private int rerankCandidates = 10;

    /**
     * 重排相关性阈值，分数低于该值的切片判为不相关并丢弃；0 表示不启用。
     * qwen3-rerank 的相关文档通常明显高于 0.1，初期可先用日志观察再微调。
     */
    private double minRerankScore = 0.1;

    public int getTopK() {
        return topK;
    }

    public void setTopK(int topK) {
        this.topK = topK;
    }

    public int getMaxTopK() {
        return maxTopK;
    }

    public void setMaxTopK(int maxTopK) {
        this.maxTopK = maxTopK;
    }

    public int getPerQuerySize() {
        return perQuerySize;
    }

    public void setPerQuerySize(int perQuerySize) {
        this.perQuerySize = perQuerySize;
    }

    public int getVectorSize() {
        return vectorSize;
    }

    public void setVectorSize(int vectorSize) {
        this.vectorSize = vectorSize;
    }

    public int getRrfK() {
        return rrfK;
    }

    public void setRrfK(int rrfK) {
        this.rrfK = rrfK;
    }

    public int getRerankCandidates() {
        return rerankCandidates;
    }

    public void setRerankCandidates(int rerankCandidates) {
        this.rerankCandidates = rerankCandidates;
    }

    public double getMinRerankScore() {
        return minRerankScore;
    }

    public void setMinRerankScore(double minRerankScore) {
        this.minRerankScore = minRerankScore;
    }
}
