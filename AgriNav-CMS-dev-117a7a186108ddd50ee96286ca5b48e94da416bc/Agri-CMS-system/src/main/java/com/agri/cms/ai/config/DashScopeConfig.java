package com.agri.cms.ai.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 阿里云百炼相关 Bean 配置。
 *
 * 构建一个预填好主机根地址、认证头和超时时间的 RestClient。Embedding 与 Rerank
 * 共用同一业务空间主机，仅能力路径不同，因此 baseUrl 设到主机根，由各客户端
 * 在调用时拼接完整路径。
 *
 * @author agrinav
 */
@Configuration
@EnableConfigurationProperties(DashScopeProperties.class)
public class DashScopeConfig {

    @Bean
    public RestClient dashScopeRestClient(DashScopeProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) properties.getConnectTimeout() * 1000);
        factory.setReadTimeout((int) properties.getReadTimeout() * 1000);

        return RestClient.builder()
                .baseUrl(properties.getHost())
                .requestFactory(factory)
                .defaultHeader("Authorization", "Bearer " + properties.getApiKey())
                .defaultHeader("Content-Type", "application/json")
                .build();
    }
}
