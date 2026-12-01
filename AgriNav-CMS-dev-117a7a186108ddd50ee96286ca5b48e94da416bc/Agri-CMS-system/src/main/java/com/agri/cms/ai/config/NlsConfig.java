package com.agri.cms.ai.config;

import com.alibaba.nls.client.protocol.NlsClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 阿里云智能语音交互（NLS）相关 Bean 配置。
 *
 * 注册 {@link NlsProperties}，并创建一个全局共享的 {@link NlsClient}。
 * NlsClient 内部维护到 NLS 网关的网络客户端，应作为单例复用，每条
 * 识别会话只需在其上创建独立的 SpeechTranscriber。
 *
 * 这里初始 Token 留空，避免应用启动时强依赖阿里云凭证；真正开始识别前，
 * 由流式识别封装类通过 NlsTokenManager 取最新 Token 并调用 setToken 注入。
 *
 * @author agrinav
 */
@Configuration
@EnableConfigurationProperties(NlsProperties.class)
public class NlsConfig {

    /**
     * 全局共享的 NLS 客户端，容器销毁时调用 shutdown 释放底层网络资源。
     *
     * @param properties NLS 配置
     * @return 预填网关地址的 NlsClient
     */
    @Bean(destroyMethod = "shutdown")
    public NlsClient nlsClient(NlsProperties properties) {
        return new NlsClient(properties.getGatewayUrl(), "");
    }
}
