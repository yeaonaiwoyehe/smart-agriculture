package com.agri.cms.ai.asr;

import com.agri.cms.ai.config.NlsProperties;
import com.alibaba.nls.client.AccessToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 阿里云 NLS 访问令牌（Token）管理器。
 *
 * NLS 的 Token 由 AccessKey 换取，有效期约 24 小时，并非长期有效。
 * 本类负责懒加载申请、缓存，并在临近过期时自动重新申请，业务代码
 * 只需调用 {@link #getToken()} 即可拿到一个可用 Token。
 *
 * @author agrinav
 */
@Component
public class NlsTokenManager {

    private static final Logger log = LoggerFactory.getLogger(NlsTokenManager.class);

    /** 提前 5 分钟刷新，避免在临界过期时请求被拒 */
    private static final long REFRESH_AHEAD_SECONDS = 300L;

    private final NlsProperties properties;

    /** 缓存的 Token，可见性用 volatile 保证多线程下的可见性 */
    private volatile String cachedToken;

    /** Token 过期时间，单位为秒级时间戳，与 {@link AccessToken#getExpireTime()} 保持一致 */
    private volatile long expireAtSeconds;

    public NlsTokenManager(NlsProperties properties) {
        this.properties = properties;
    }

    /**
     * 获取一个有效的 NLS Token。
     *
     * 首次调用或 Token 临近过期时会重新申请；使用双重检查锁保证并发安全，
     * 同一时刻只有一个线程真正发起申请。
     *
     * @return 可用的 NLS Token
     * @throws IllegalStateException 未配置 AccessKey 或申请失败时抛出
     */
    public String getToken() {
        long nowSeconds = System.currentTimeMillis() / 1000L;
        String token = cachedToken;
        if (token == null || nowSeconds + REFRESH_AHEAD_SECONDS >= expireAtSeconds) {
            synchronized (this) {
                nowSeconds = System.currentTimeMillis() / 1000L;
                if (cachedToken == null || nowSeconds + REFRESH_AHEAD_SECONDS >= expireAtSeconds) {
                    cachedToken = requestToken();
                }
                token = cachedToken;
            }
        }
        return token;
    }

    /**
     * 用 AccessKey 向阿里云申请新的 Token。
     *
     * @return 新 Token
     * @throws IllegalStateException 凭证缺失或网络申请失败
     */
    private String requestToken() {
        if (properties.getAccessKeyId() == null || properties.getAccessKeyId().isBlank()
                || properties.getAccessKeySecret() == null || properties.getAccessKeySecret().isBlank()) {
            throw new IllegalStateException("阿里云 NLS AccessKey 未配置，请通过环境变量设置 ALIYUN_ACCESS_KEY_ID 与 ALIYUN_ACCESS_KEY_SECRET");
        }
        try {
            AccessToken accessToken = new AccessToken(properties.getAccessKeyId(), properties.getAccessKeySecret());
            accessToken.apply();
            expireAtSeconds = accessToken.getExpireTime();
            log.info("申请阿里云 NLS Token 成功，过期时间戳（秒）={}", expireAtSeconds);
            return accessToken.getToken();
        } catch (IOException e) {
            // 失败时清空缓存，促使下次调用重新申请
            cachedToken = null;
            throw new IllegalStateException("申请阿里云 NLS Token 失败：" + e.getMessage(), e);
        }
    }
}
