package com.agri.cms.ai.asr;

import com.agri.cms.common.constant.CacheConstants;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.core.domain.model.LoginUser;
import com.agri.cms.common.core.redis.RedisCache;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/**
 * ASR WebSocket 握手鉴权拦截器。
 *
 * 浏览器/小程序建立 WebSocket 时无法自定义请求头，因此 JWT 通过 URL 查询
 * 参数 token 传递：{@code /llm/asr/ws?token=<JWT>}。本拦截器在握手阶段
 * 解析 JWT，取出其中的登录标识并到 Redis 校验登录态，校验通过才放行，
 * 同时把 {@link LoginUser} 放入会话属性供后续 Handler 使用。
 *
 * @author agrinav
 */
@Component
public class AsrHandshakeInterceptor implements HandshakeInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AsrHandshakeInterceptor.class);

    private final RedisCache redisCache;

    /** JWT 签名密钥，与 TokenService 使用同一配置项 token.secret */
    @Value("${token.secret}")
    private String secret;

    public AsrHandshakeInterceptor(RedisCache redisCache) {
        this.redisCache = redisCache;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request,
                                   ServerHttpResponse response,
                                   WebSocketHandler wsHandler,
                                   Map<String, Object> attributes) {
        String token = resolveToken(request);
        if (token == null || token.isBlank()) {
            log.warn("ASR 握手拒绝：缺少 token");
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        try {
            Claims claims = Jwts.parser()
                    .setSigningKey(secret)
                    .parseClaimsJws(token)
                    .getBody();
            String uuid = (String) claims.get(Constants.LOGIN_USER_KEY);
            LoginUser loginUser = redisCache.getCacheObject(CacheConstants.LOGIN_TOKEN_KEY + uuid);
            if (loginUser == null) {
                log.warn("ASR 握手拒绝：登录态已失效或不存在，uuid={}", uuid);
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            // 传递登录用户到 WebSocket 会话
            attributes.put(LoginUser.class.getName(), loginUser);
            log.info("ASR 握手通过，用户={}", loginUser.getUsername());
            return true;
        } catch (Exception e) {
            log.warn("ASR 握手拒绝：token 校验失败，{}", e.getMessage());
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request,
                               ServerHttpResponse response,
                               WebSocketHandler wsHandler,
                               Exception exception) {
        // 握手后的处理无需额外操作
    }

    /**
     * 从查询参数中提取 token，并兼容可能携带的 Bearer 前缀。
     */
    private String resolveToken(ServerHttpRequest request) {
        String token = null;
        if (request instanceof ServletServerHttpRequest servletRequest) {
            token = servletRequest.getServletRequest().getParameter("token");
        }
        if (token == null || token.isBlank()) {
            token = UriComponentsBuilder.fromUri(request.getURI()).build()
                    .getQueryParams().getFirst("token");
        }
        if (token != null && token.startsWith(Constants.TOKEN_PREFIX)) {
            token = token.substring(Constants.TOKEN_PREFIX.length());
        }
        return token;
    }
}
