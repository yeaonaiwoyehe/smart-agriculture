package com.agri.cms.ai.asr;

import com.agri.cms.ai.config.NlsProperties;
import com.alibaba.fastjson2.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 阿里云 NLS 一句话识别（REST API）服务。
 *
 * 与 {@link com.agri.cms.ai.asr.AliyunNlsStreamer} 的 WebSocket 流式识别不同，
 * 本服务通过一次 HTTP POST 将完整音频文件上传给 NLS REST API，
 * 同步返回识别结果，适用于录音完成后一次性提交的场景。
 *
 * 支持的音频格式：PCM、WAV、OPUS、SPEEX、AMR、MP3、AAC，直接透传音频二进制。
 * 采样率需 8000 或 16000 Hz，单声道。
 *
 * Token 复用 {@link NlsTokenManager}，自动处理过期刷新。
 *
 * @author agrinav
 */
@Service
public class AsrRestService {

    private static final Logger log = LoggerFactory.getLogger(AsrRestService.class);

    /** NLS REST API 成功状态码 */
    private static final int SUCCESS_STATUS = 20000000;

    /** 默认 HTTP 超时时间（秒） */
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    /** 共享 HttpClient 实例，Java 17 自带，线程安全 */
    private final HttpClient httpClient;

    private final NlsProperties properties;
    private final NlsTokenManager tokenManager;

    public AsrRestService(NlsProperties properties, NlsTokenManager tokenManager) {
        this.properties = properties;
        this.tokenManager = tokenManager;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * 调用 NLS 一句话识别 REST API。
     *
     * @param audioBytes 音频文件原始字节
     * @param format     音频格式（mp3 / wav / pcm / opus / aac），null 时用配置默认值
     * @param sampleRate 采样率（8000 / 16000），0 时用配置默认值
     * @return 识别结果，包含文本和任务 ID
     * @throws IllegalStateException 识别失败或网络异常时抛出
     */
    public RecognitionResult recognize(byte[] audioBytes, String format, int sampleRate) {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new IllegalArgumentException("音频数据为空");
        }
        if (audioBytes.length > 10 * 1024 * 1024) {
            throw new IllegalArgumentException("音频文件过大（>10MB），一句话识别限制 1 分钟音频");
        }

        String token = tokenManager.getToken();
        String resolvedFormat = (format != null && !format.isBlank()) ? format.toLowerCase() : properties.getRecognizeFormat();
        int resolvedSampleRate = (sampleRate > 0) ? sampleRate : properties.getRecognizeSampleRate();

        String url = buildUrl(resolvedFormat, resolvedSampleRate);
        log.info("调用 NLS 一句话识别 REST API，endpoint={}, format={}, sampleRate={}, size={}B",
                properties.getRestEndpoint(), resolvedFormat, resolvedSampleRate, audioBytes.length);

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(DEFAULT_TIMEOUT)
                    .header("X-NLS-Token", token)
                    .header("Content-Type", "application/octet-stream")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(audioBytes))
                    .build();

            long start = System.currentTimeMillis();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsed = System.currentTimeMillis() - start;

            String responseBody = response.body();
            log.info("NLS REST 响应耗时={}ms, statusCode={}", elapsed, response.statusCode());
            log.debug("NLS REST 响应体：{}", responseBody);

            JSONObject body = JSONObject.parseObject(responseBody);
            if (body == null) {
                throw new IllegalStateException("NLS 返回无效 JSON：" + responseBody);
            }

            int nlsStatus = body.getIntValue("status");
            String nlsMessage = body.getString("message");
            String taskId = body.getString("task_id");
            String resultText = body.getString("result");

            if (nlsStatus != SUCCESS_STATUS) {
                log.error("NLS 识别失败，taskId={}, status={}, message={}", taskId, nlsStatus, nlsMessage);
                throw new IllegalStateException("NLS 识别失败（status=" + nlsStatus + "）：" + nlsMessage);
            }

            log.info("NLS 识别成功，taskId={}, result=\"{}\"", taskId, resultText);
            return new RecognitionResult(resultText == null ? "" : resultText, taskId);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("NLS 识别请求被中断", e);
        } catch (Exception e) {
            log.error("调用 NLS REST API 异常：{}", e.getMessage());
            throw new IllegalStateException("调用 NLS 一句话识别失败：" + e.getMessage(), e);
        }
    }

    /**
     * 使用配置中的默认参数调用 NLS 一句话识别。
     */
    public RecognitionResult recognize(byte[] audioBytes) {
        return recognize(audioBytes, null, 0);
    }

    /**
     * 构造 NLS REST API 请求 URL。
     */
    private String buildUrl(String format, int sampleRate) {
        String appKey = URLEncoder.encode(properties.getAppKey(), StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(properties.getRestEndpoint());
        sb.append("?appkey=").append(appKey);
        sb.append("&format=").append(format);
        sb.append("&sample_rate=").append(sampleRate);
        sb.append("&enable_punctuation_prediction=").append(properties.isEnablePunctuationPrediction());
        sb.append("&enable_inverse_text_normalization=").append(properties.isEnableInverseTextNormalization());
        return sb.toString();
    }

    /**
     * 一句话识别结果 DTO。
     */
    public static class RecognitionResult {
        /** 识别出的文本 */
        private final String text;
        /** NLS 任务 ID，用于问题排查 */
        private final String taskId;

        public RecognitionResult(String text, String taskId) {
            this.text = text;
            this.taskId = taskId;
        }

        public String getText() {
            return text;
        }

        public String getTaskId() {
            return taskId;
        }
    }
}
