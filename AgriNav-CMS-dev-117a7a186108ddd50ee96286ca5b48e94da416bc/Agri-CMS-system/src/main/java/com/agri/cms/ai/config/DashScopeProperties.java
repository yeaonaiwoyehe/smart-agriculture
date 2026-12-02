package com.agri.cms.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 阿里云百炼（Model Studio）接入配置。
 *
 * 用于召回优化的向量（Embedding）与重排（Rerank）能力。敏感的 API Key 通过
 * 环境变量 DASHSCOPE_API_KEY 注入，不写进代码或仓库；接入地址使用业务空间
 * 专属域名，主机相同、能力路径不同，由客户端拼接完整路径。
 *
 * @author agrinav
 */
@ConfigurationProperties(prefix = "dashscope")
public class DashScopeProperties {

    /** 业务空间专属主机根地址（华北2-北京），不含能力路径 */
    private String host = "https://llm-o7ojj32jjc88ojd3.cn-beijing.maas.aliyuncs.com";

    /** API Key，从环境变量 DASHSCOPE_API_KEY 读取，默认空 */
    private String apiKey = "";

    /** 向量接口路径（OpenAI 兼容模式） */
    private String embeddingPath = "/compatible-mode/v1/embeddings";

    /** 重排接口路径（OpenAI 兼容 API，reranks 复数） */
    private String rerankPath = "/compatible-api/v1/reranks";

    /** 向量模型名称 */
    private String embeddingModel = "text-embedding-v3";

    /** 重排模型名称 */
    private String rerankModel = "qwen3-rerank";

    /** 向量维度，text-embedding-v3 支持指定 */
    private int dimension = 1024;

    /** 建立连接超时（秒） */
    private long connectTimeout = 10;

    /** 读取响应超时（秒） */
    private long readTimeout = 60;

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getEmbeddingPath() {
        return embeddingPath;
    }

    public void setEmbeddingPath(String embeddingPath) {
        this.embeddingPath = embeddingPath;
    }

    public String getRerankPath() {
        return rerankPath;
    }

    public void setRerankPath(String rerankPath) {
        this.rerankPath = rerankPath;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public String getRerankModel() {
        return rerankModel;
    }

    public void setRerankModel(String rerankModel) {
        this.rerankModel = rerankModel;
    }

    public int getDimension() {
        return dimension;
    }

    public void setDimension(int dimension) {
        this.dimension = dimension;
    }

    public long getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(long connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public long getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(long readTimeout) {
        this.readTimeout = readTimeout;
    }
}
