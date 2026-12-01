package com.agri.cms.ai.asr;

import com.agri.cms.ai.config.NlsProperties;
import com.alibaba.nls.client.protocol.InputFormatEnum;
import com.alibaba.nls.client.protocol.NlsClient;
import com.alibaba.nls.client.protocol.SampleRateEnum;
import com.alibaba.nls.client.protocol.asr.SpeechTranscriber;
import com.alibaba.nls.client.protocol.asr.SpeechTranscriberListener;
import com.alibaba.nls.client.protocol.asr.SpeechTranscriberResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 阿里云 NLS 流式识别会话封装。
 *
 * 每个 WebSocket 连接对应一个本类实例，代表一次完整的实时语音识别会话：
 * 启动后可不断喂入 PCM 音频，识别过程通过 {@link AsrResultCallback} 实时
 * 抛出中间结果、最终结果与错误，结束时关闭释放连接。
 *
 * 本类不是 Spring Bean，由 Handler 在连接建立时创建；共享的 NlsClient、
 * NlsTokenManager 与配置由 Handler 注入。
 *
 * @author agrinav
 */
public class AliyunNlsStreamer {

    private static final Logger log = LoggerFactory.getLogger(AliyunNlsStreamer.class);

    private final NlsClient nlsClient;
    private final NlsProperties properties;
    private final NlsTokenManager tokenManager;
    private final AsrResultCallback callback;

    private SpeechTranscriber transcriber;

    /** 是否已启动，避免重复 start */
    private final AtomicBoolean started = new AtomicBoolean(false);

    /** 是否已关闭，保证 close 幂等 */
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public AliyunNlsStreamer(NlsClient nlsClient,
                             NlsProperties properties,
                             NlsTokenManager tokenManager,
                             AsrResultCallback callback) {
        this.nlsClient = nlsClient;
        this.properties = properties;
        this.tokenManager = tokenManager;
        this.callback = callback;
    }

    /**
     * 建立与 NLS 的识别连接并开始识别。
     *
     * @throws IllegalStateException 重复启动或参数不合法
     */
    public void start() {
        if (!started.compareAndSet(false, true)) {
            throw new IllegalStateException("识别会话已启动，不能重复 start");
        }
        try {
            // 每次开始前刷新并注入最新 Token，避免使用过期 Token
            nlsClient.setToken(tokenManager.getToken());

            SpeechTranscriberListener listener = new SpeechTranscriberListener() {
                @Override
                public void onTranscriberStart(SpeechTranscriberResponse response) {
                    log.info("NLS 识别器启动，taskId={}", response.getTaskId());
                }

                @Override
                public void onSentenceBegin(SpeechTranscriberResponse response) {
                    log.debug("句子开始，index={}", response.getTransSentenceIndex());
                }

                @Override
                public void onTranscriptionResultChange(SpeechTranscriberResponse response) {
                    if (closed.get()) {
                        return;
                    }
                    String text = safeText(response.getTransSentenceText());
                    int index = response.getTransSentenceIndex() == null ? 0 : response.getTransSentenceIndex();
                    callback.onPartial(text, index);
                }

                @Override
                public void onSentenceEnd(SpeechTranscriberResponse response) {
                    if (closed.get()) {
                        return;
                    }
                    String text = safeText(response.getTransSentenceText());
                    int index = response.getTransSentenceIndex() == null ? 0 : response.getTransSentenceIndex();
                    double confidence = response.getConfidence() == null ? 0.0 : response.getConfidence();
                    callback.onFinal(text, index, confidence);
                }

                @Override
                public void onTranscriptionComplete(SpeechTranscriberResponse response) {
                    log.info("NLS 整段识别完成，taskId={}", response.getTaskId());
                    if (!closed.get()) {
                        callback.onComplete();
                    }
                }

                @Override
                public void onFail(SpeechTranscriberResponse response) {
                    String message = "NLS 识别失败，状态码=" + response.getStatus()
                            + "，原因=" + response.getStatusText();
                    log.error(message);
                    if (!closed.get()) {
                        callback.onError(message);
                    }
                }

                @Override
                public void onClose(int code, String reason) {
                    log.info("NLS 连接关闭，code={}，reason={}", code, reason);
                }
            };

            transcriber = new SpeechTranscriber(nlsClient, listener);
            transcriber.setAppKey(properties.getAppKey());
            transcriber.setFormat(resolveFormat());
            transcriber.setSampleRate(resolveSampleRate());
            // 开启中间结果，实现“边说边出字”
            transcriber.setEnableIntermediateResult(true);
            // 开启自动标点与逆文本规整（口语数字、日期转成规范写法）
            transcriber.setEnablePunctuation(true);
            transcriber.setEnableITN(true);
            // 静音检测与自动断句
            transcriber.addCustomedParam("enable_voice_detection", properties.isEnableVoiceDetection());
            transcriber.addCustomedParam("max_sentence_silence", properties.getMaxSentenceSilence());

            transcriber.start();
            log.info("NLS 流式识别会话已启动");
        } catch (Exception e) {
            started.set(false);
            close();
            throw new IllegalStateException("启动 NLS 识别会话失败：" + e.getMessage(), e);
        }
    }

    /**
     * 发送一帧 PCM 音频数据。
     *
     * @param data PCM 字节帧
     */
    public void sendAudio(byte[] data) {
        if (closed.get() || !started.get() || transcriber == null) {
            return;
        }
        try {
            // 同一 session 的音频帧串行发送，加锁防止并发写入
            synchronized (this) {
                transcriber.send(data);
            }
        } catch (Exception e) {
            log.error("发送音频帧失败：{}", e.getMessage());
            callback.onError("发送音频失败：" + e.getMessage());
        }
    }

    /**
     * 主动停止识别，云端会回传剩余结果并触发完成回调。
     */
    public void stop() {
        if (closed.get() || transcriber == null) {
            return;
        }
        try {
            transcriber.stop();
        } catch (Exception e) {
            log.error("停止 NLS 识别失败：{}", e.getMessage());
            callback.onError("停止识别失败：" + e.getMessage());
        }
    }

    /**
     * 关闭识别会话并释放底层连接，可重复调用。
     */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        if (transcriber != null) {
            try {
                transcriber.close();
            } catch (Exception e) {
                log.warn("关闭 NLS 连接时出现异常：{}", e.getMessage());
            }
        }
    }

    private InputFormatEnum resolveFormat() {
        try {
            return InputFormatEnum.valueOf(properties.getFormat().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            log.warn("不支持的音频格式 {}，回退为 PCM", properties.getFormat());
            return InputFormatEnum.PCM;
        }
    }

    private SampleRateEnum resolveSampleRate() {
        return properties.getSampleRate() >= 16000
                ? SampleRateEnum.SAMPLE_RATE_16K
                : SampleRateEnum.SAMPLE_RATE_8K;
    }

    private String safeText(String text) {
        return text == null ? "" : text;
    }
}
