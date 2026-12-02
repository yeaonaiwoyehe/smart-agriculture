package com.agri.cms.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 阿里云智能语音交互（NLS）实时语音识别配置。
 *
 * 对应 application.yml 中以 aliyun.nls 开头的配置段。敏感的 AccessKey
 * 通过环境变量注入，不写死在代码或提交到仓库：
 * ALIYUN_ACCESS_KEY_ID、ALIYUN_ACCESS_KEY_SECRET、ALIYUN_NLS_APP_KEY。
 *
 * @author agrinav
 */
@ConfigurationProperties(prefix = "aliyun.nls")
public class NlsProperties {

    /** 阿里云 AccessKey ID，从环境变量 ALIYUN_ACCESS_KEY_ID 读取，默认空 */
    private String accessKeyId = "";

    /** 阿里云 AccessKey Secret，从环境变量 ALIYUN_ACCESS_KEY_SECRET 读取，默认空 */
    private String accessKeySecret = "";

    /** NLS 项目 AppKey，从环境变量 ALIYUN_NLS_APP_KEY 读取，默认空 */
    private String appKey = "";

    /** NLS 网关地址，默认上海地域，创建 NlsClient 时使用 */
    private String gatewayUrl = "wss://nls-gateway-cn-shanghai.aliyuncs.com/ws/v1";

    /** PCM 采样率，与 App 录音保持一致，默认 16000 */
    private int sampleRate = 16000;

    /** 音频格式，流式识别使用未压缩原始采样，默认 pcm */
    private String format = "pcm";

    /** 是否开启语音检测（静音自动断句），默认开启 */
    private boolean enableVoiceDetection = true;

    /** 静音多少毫秒后自动断句，默认 800ms */
    private int maxSentenceSilence = 800;

    /** 单句最大时长（秒），超过后自动断句，默认 60 秒 */
    private int maxSentenceSeconds = 60;

    /** 一句话识别 REST API 端点，默认上海地域 */
    private String restEndpoint = "https://nls-gateway-cn-shanghai.aliyuncs.com/stream/v1/asr";

    /** 一句话识别默认音频格式，可选 pcm/wav/opus/mp3/aac 等 */
    private String recognizeFormat = "mp3";

    /** 一句话识别默认采样率，8000 或 16000 */
    private int recognizeSampleRate = 16000;

    /** 是否开启后处理标点预测（一句话识别 REST API） */
    private boolean enablePunctuationPrediction = true;

    /** 是否开启逆文本标准化（一句话识别 REST API） */
    private boolean enableInverseTextNormalization = true;

    public String getAccessKeyId() {
        return accessKeyId;
    }

    public void setAccessKeyId(String accessKeyId) {
        this.accessKeyId = accessKeyId;
    }

    public String getAccessKeySecret() {
        return accessKeySecret;
    }

    public void setAccessKeySecret(String accessKeySecret) {
        this.accessKeySecret = accessKeySecret;
    }

    public String getAppKey() {
        return appKey;
    }

    public void setAppKey(String appKey) {
        this.appKey = appKey;
    }

    public String getGatewayUrl() {
        return gatewayUrl;
    }

    public void setGatewayUrl(String gatewayUrl) {
        this.gatewayUrl = gatewayUrl;
    }

    public int getSampleRate() {
        return sampleRate;
    }

    public void setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public boolean isEnableVoiceDetection() {
        return enableVoiceDetection;
    }

    public void setEnableVoiceDetection(boolean enableVoiceDetection) {
        this.enableVoiceDetection = enableVoiceDetection;
    }

    public int getMaxSentenceSilence() {
        return maxSentenceSilence;
    }

    public void setMaxSentenceSilence(int maxSentenceSilence) {
        this.maxSentenceSilence = maxSentenceSilence;
    }

    public int getMaxSentenceSeconds() {
        return maxSentenceSeconds;
    }

    public void setMaxSentenceSeconds(int maxSentenceSeconds) {
        this.maxSentenceSeconds = maxSentenceSeconds;
    }

    public String getRestEndpoint() {
        return restEndpoint;
    }

    public void setRestEndpoint(String restEndpoint) {
        this.restEndpoint = restEndpoint;
    }

    public String getRecognizeFormat() {
        return recognizeFormat;
    }

    public void setRecognizeFormat(String recognizeFormat) {
        this.recognizeFormat = recognizeFormat;
    }

    public int getRecognizeSampleRate() {
        return recognizeSampleRate;
    }

    public void setRecognizeSampleRate(int recognizeSampleRate) {
        this.recognizeSampleRate = recognizeSampleRate;
    }

    public boolean isEnablePunctuationPrediction() {
        return enablePunctuationPrediction;
    }

    public void setEnablePunctuationPrediction(boolean enablePunctuationPrediction) {
        this.enablePunctuationPrediction = enablePunctuationPrediction;
    }

    public boolean isEnableInverseTextNormalization() {
        return enableInverseTextNormalization;
    }

    public void setEnableInverseTextNormalization(boolean enableInverseTextNormalization) {
        this.enableInverseTextNormalization = enableInverseTextNormalization;
    }
}
