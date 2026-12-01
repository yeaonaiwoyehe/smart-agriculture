package com.agri.cms.ai.config;

import com.agri.cms.ai.asr.AsrHandshakeInterceptor;
import com.agri.cms.ai.asr.AsrWsHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 实时语音识别 WebSocket 配置。
 *
 * 采用 Spring 原生 WebSocket 方式，把 {@link AsrWsHandler} 注册到
 * 路径 /llm/asr/ws，并挂上 JWT 握手鉴权拦截器。与框架中已有的
 * JSR-356 {@code @ServerEndpoint} 端点互不影响，可共存。
 *
 * @author agrinav
 */
@Configuration
@EnableWebSocket
public class AsrWebSocketConfig implements WebSocketConfigurer {

    private final AsrWsHandler asrWsHandler;
    private final AsrHandshakeInterceptor handshakeInterceptor;

    public AsrWebSocketConfig(AsrWsHandler asrWsHandler,
                              AsrHandshakeInterceptor handshakeInterceptor) {
        this.asrWsHandler = asrWsHandler;
        this.handshakeInterceptor = handshakeInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(asrWsHandler, "/llm/asr/ws")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }
}
