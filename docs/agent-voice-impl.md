# Agent 实时语音识别完整实现方案

> 目标：点击 App Agent 页底部 🎤 按钮 → 进入"正在听，请说…"状态 → 用户说话的同时**实时出字**（中间结果同步显示）→ 说完自动判停或按钮结束 → 最终文字发到 `/llm/route` → 助手正常回复。

---

## 一、实时流式 vs 一句话文件上传（这次要做的是前者）

| 对比项 | ❌ 一句话文件上传（之前的方案） | ✅ 实时流式识别（这次要做的） |
|--------|-------------------------------|------------------------------|
| 前端采集 | 录音 → 生成整文件 → uploadFile | 边录边发 PCM 小块，几十毫秒一块 |
| 传输协议 | HTTP POST multipart/form-data | **WebSocket 双向长连接** |
| 用户体验 | 说完→等上传→等识别（1–3 秒后才能看到结果） | **说话的同时就有字出来**（~300ms 级延迟） |
| 数据格式 | mp3 / m4a 压缩文件 | **PCM 16kHz 16bit mono**（无压缩原始采样） |
| 云厂商 SDK | `SpeechTranscriber`（一次性） | `SpeechTranscriber` **streaming 模式**（持续推流） |
| 后端架构 | 一个普通 Controller | 一个 **WebSocket 端点** + 云 ASR 客户端 |

---

## 二、整体架构图

```
┌───────────────────────────────────────────────────────────────────────┐
│  App Agent 页 (uniapp)                                                │
│                                                                       │
│  [用户点 🎤 按钮]                                                     │
│       │                                                               │
│       ▼                                                               │
│  ① 建立 WebSocket: ws://host/llm/asr/ws?token=xxx                    │
│       │                                                               │
│  ② 打开录音器 (PCM 16kHz 16bit mono)                                  │
│       │                                                               │
│       ├── onFrameRecorded(chunk) ──► ws.send(chunk) ──┐              │
│       │  (每 160ms 一块 = 2560 bytes)                  │              │
│       │                                                │              │
│  ③ ws.onmessage ──► 收到部分/最终文字                  │              │
│       │        ├── isPartial=true  → 实时气泡显示中…    │              │
│       │        └── isPartial=false → 最终文字 → 自动发送│              │
│       │                                                │              │
│  [用户说完 或 静音超时]                                  │              │
│       │                                                │              │
│       ▼                                                │              │
│  recorder.stop()  +  ws.close()                        │              │
│                                                        │              │
└───────────────────────────────────────────────────────────────────────┘
       │  PCM 音频二进制流 + JSON 控制帧  │  JSON 识别结果帧
       │                                │
       ▼ WebSocket                      ▼ WebSocket
┌───────────────────────────────────────────────────────────────────────┐
│  后端 Agri-CMS (Spring Boot)                                          │
│                                                                       │
│  /llm/asr/ws (WebSocketEndpoint)                                      │
│       │                                                               │
│       ├── 鉴权 (JWT token query 参数)                                  │
│       ├── 建立会话 → 创建 AliyunNlsStreamer                           │
│       │       │                                                       │
│       │       │  ┌── 阿里云 NLS SpeechTranscriber (流式)            │
│       │       │  │   ├── Cloud → onTranscriptionResult (部分)       │
│       │       │  │   ├── Cloud → onSentenceBegin                    │
│       │       │  │   └── Cloud → onTranscriberComplete (最终)       │
│       │       │  └───────────────────────────────────────────────    │
│       │       │                                                       │
│       │       ▼                                                       │
│       │  Cloud ASR 返回结果 ──► 转发 JSON 给 App（同一 WebSocket）      │
│       │                                                               │
│       └── App → PCM chunks → 转发给 Cloud ASR                         │
│                                                                       │
│  [连接关闭] ──► Cloud stream stop ──► 释放资源                         │
└───────────────────────────────────────────────────────────────────────┘
       │
       │ 最终文字 (isPartial=false)
       ▼
  前端 askRoute(finalText) ── GET /llm/route ── 后端路由 → LLM → 回复
```

---

## 三、后端需要新增的东西

### 3.1 pom.xml 新增依赖

```xml
<!-- 阿里云 NLS 语音识别（流式 + 一句话都在同一个 SDK 里） -->
<dependency>
    <groupId>com.aliyun</groupId>
    <artifactId>aliyun-nls</artifactId>
    <version>1.1.0</version>
</dependency>
<!-- WebSocket（Spring Boot 自带，一般不用额外加，只需启用配置） -->
```

### 3.2 application.yml

```yaml
aliyun:
  nls:
    access-key-id: ${ALIYUN_ACCESS_KEY_ID:xxx}
    access-key-secret: ${ALIYUN_ACCESS_KEY_SECRET:xxx}
    app-key: ${ALIYUN_NLS_APP_KEY:xxx}
    # 流式识别参数
    sample-rate: 16000          # PCM 采样率
    format: pcm                 # 必须是 pcm
    max-sentence-seconds: 60    # 单句最大时长（超过自动断句）

spring:
  ai:
    llm:
      # （已有的 LLM 配置保持不动）
```

### 3.3 Spring Boot 启用 WebSocket（可能需要，检查一下）

如果项目之前没有用过 WebSocket，需要一个配置类：

```java
// com.agri.cms.ai.config.WebSocketConfig
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    @Autowired private AsrWsHandler asrWsHandler;

    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(asrWsHandler, "/llm/asr/ws")
                .setAllowedOriginPatterns("*");
    }
}
```

### 3.4 新增文件清单

```
ai/
├── config/
│   ├── NlsProperties.java          (新建) — yml 读取
│   └── WebSocketConfig.java        (新建) — WebSocket 端点注册
├── asr/
│   ├── AsrWsHandler.java           (新建) — ⭐ WebSocket 核心入口
│   ├── AliyunNlsStreamer.java      (新建) — ⭐ 阿里云流式识别客户端
│   └── AsrResultDispatcher.java    (新建) — 把云结果封装成 JSON 发回前端
└── controller/
    └── LlmTestController.java       (已有)
```

### 3.5 AsrWsHandler.java（WebSocket 核心）

```java
package com.agri.cms.ai.asr;

import com.agri.cms.common.utils.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /llm/asr/ws  —— 实时语音识别 WebSocket 端点
 *
 * App 连接时带 query 参数:
 *   ws://host/llm/asr/ws?token=<JWT>&format=pcm&sampleRate=16000
 *
 * App → 后端消息类型：
 *   - Binary payload: PCM 音频块 (160ms × 16000Hz × 16bit × mono = 5120 bytes)
 *   - Text JSON:  { "type": "end" }   // 主动结束
 *
 * 后端 → App 消息类型（一律 JSON）：
 *   { "type": "partial", "text": "我要开",  "sentenceId": 1 }
 *   { "type": "final",   "text": "我要开始作业", "sentenceId": 1 }
 *   { "type": "error",   "msg": "...", "code": 500 }
 */
@Slf4j
@Component
public class AsrWsHandler extends BinaryWebSocketHandler {

    private final AliyunNlsStreamer.Factory streamerFactory;
    private final ObjectMapper om = new ObjectMapper();

    /** 每个 WebSocket 会话 → 一个云流式客户端 */
    private final Map<String, AliyunNlsStreamer> sessions = new ConcurrentHashMap<>();

    public AsrWsHandler(AliyunNlsStreamer.Factory streamerFactory) {
        this.streamerFactory = streamerFactory;
    }

    // ====== 连接建立 ======
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        // 1. 从 URL query 取 token，做 JWT 鉴权（这里简化写，实际走项目现有 JWT 校验）
        URI uri = session.getUri();
        String token = UriComponentsBuilder.fromUri(uri).build().getQueryParams()
                .getFirst("token");
        if (token == null || !validJwt(token)) {
            session.close(CloseStatus.NOT_ACCEPTABLE.withReason("missing or invalid token"));
            return;
        }

        // 2. 创建阿里云流式识别客户端
        AliyunNlsStreamer streamer = streamerFactory.create(session);
        streamer.start();  // 开始云端会话

        // 3. 绑定
        sessions.put(session.getId(), streamer);
        log.info("[ASR] ws connected, session={}", session.getId());
    }

    // ====== 收到音频块 ======
    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) throws Exception {
        AliyunNlsStreamer streamer = sessions.get(session.getId());
        if (streamer != null) {
            streamer.sendAudio(message.getPayload().array());
        }
    }

    // ====== 收到 JSON 控制帧 ======
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        try {
            JsonNode node = om.readTree(message.getPayload());
            String type = node.path("type").asText();
            if ("end".equals(type)) {
                closeGracefully(session);
            }
        } catch (Exception e) {
            log.warn("[ASR] invalid ctrl: {}", message.getPayload());
        }
    }

    // ====== 连接断开 ======
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        AliyunNlsStreamer s = sessions.remove(session.getId());
        if (s != null) s.stop();
        log.info("[ASR] ws closed, session={}, status={}", session.getId(), status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("[ASR] transport err, session={}", session.getId(), exception);
        sessions.remove(session.getId());
    }

    private void closeGracefully(WebSocketSession session) throws Exception {
        AliyunNlsStreamer s = sessions.remove(session.getId());
        if (s != null) s.stop();
        if (session.isOpen()) session.close(CloseStatus.NORMAL);
    }

    /** JWT 校验：接入项目现成的 SecurityUtils 或 JwtTokenService */
    private boolean validJwt(String token) {
        try {
            // 这里替换成你项目已有的 JWT 校验逻辑
            // SecurityUtils.validateToken(token);
            return token != null && token.length() > 20;
        } catch (Exception e) {
            return false;
        }
    }
}
```

### 3.6 AliyunNlsStreamer.java（阿里云流式客户端）

```java
package com.agri.cms.ai.asr;

import com.agri.cms.ai.config.NlsProperties;
import com.alibaba.nls.client.protocol.InputFormatEnum;
import com.alibaba.nls.client.protocol.SampleRateEnum;
import com.alibaba.nls.client.protocol.asr.SpeechTranscriber;
import com.alibaba.nls.client.protocol.asr.SpeechTranscriberListener;
import com.alibaba.nls.client.protocol.asr.SpeechTranscriberResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * 阿里云 NLS 流式语音识别（SpeechTranscriber streaming mode）
 * 文档：https://help.aliyun.com/zh/isi/developer-reference/stream-realtime-speech-recognition
 */
@Slf4j
public class AliyunNlsStreamer {

    private final NlsProperties props;
    private final WebSocketSession appSession;   // 回写给 App 的 WebSocket
    private final ObjectMapper om = new ObjectMapper();
    private SpeechTranscriber transcriber;

    private AliyunNlsStreamer(NlsProperties props, WebSocketSession appSession) {
        this.props = props;
        this.appSession = appSession;
    }

    /** 工厂：每个 WebSocket 会话创建一个独立实例 */
    @Component
    public static class Factory {
        private final NlsProperties props;
        // （NlsClient 建议单例 + AccessToken 24h 刷新，此处简化）
        private final com.alibaba.nls.client.AccessToken accessToken;

        public Factory(NlsProperties props) throws Exception {
            this.props = props;
            this.accessToken = new com.alibaba.nls.client.AccessToken(
                    props.getAccessKeyId(), props.getAccessKeySecret(), props.getAppKey());
            this.accessToken.apply();
        }

        public AliyunNlsStreamer create(WebSocketSession session) {
            return new AliyunNlsStreamer(props, session);
        }
    }

    // ====== 开始云端会话 ======
    public void start() throws Exception {
        // 简化：每次 new SpeechTranscriber。生产建议 NlsClient 单例
        transcriber = new SpeechTranscriber(
                new com.alibaba.nls.client.NlsClient(accessToken.getToken()),
                props.getAppKey()
        );
        transcriber.setFormat(InputFormatEnum.valueOf(props.getFormat().toUpperCase()));
        transcriber.setSampleRate(SampleRateEnum.getByValue(props.getSampleRate()));
        transcriber.setEnableVoiceDetection(true);           // 开启静音自动断句
        transcriber.setMaxSentenceSilence(800);              // 静音 800ms → 断句

        transcriber.setListener(new SpeechTranscriberListener() {
            @Override public void onTranscriberStart(SpeechTranscriberResponse resp) { }
            @Override public void onSentenceBegin(SpeechTranscriberResponse resp) { }

            /** 部分识别结果 —— 流式实时回写 */
            @Override
            public void onTranscriptionResult(SpeechTranscriberResponse resp) {
                try {
                    boolean isFinal = resp.getStatus() == 20000000;
                    pushToApp(Map.of(
                            "type", isFinal ? "final" : "partial",
                            "text", resp.getTransSentenceText(),
                            "sentenceId", resp.getSentenceId()
                    ));
                } catch (Exception e) { log.error("push partial err", e); }
            }

            /** 整个识别结束 */
            @Override
            public void onTranscriberComplete(SpeechTranscriberResponse resp) {
                log.info("[ASR] cloud complete, status={}", resp.getStatus());
            }

            @Override
            public void onFail(SpeechTranscriberResponse resp) {
                log.error("[ASR] cloud fail: code={}, msg={}", resp.getStatus(), resp.getMessage());
                try {
                    pushToApp(Map.of("type", "error", "code", resp.getStatus(),
                                     "msg", resp.getMessage()));
                } catch (Exception ignored) {}
            }
        });

        transcriber.start();
        log.info("[ASR] cloud stream started");
    }

    // ====== 推音频块到云端 ======
    public void sendAudio(byte[] chunk) throws Exception {
        if (transcriber != null) transcriber.send(chunk);
    }

    // ====== 结束云端会话 ======
    public void stop() {
        if (transcriber != null) {
            try { transcriber.stop(); transcriber.close(); } catch (Exception ignored) {}
        }
    }

    // ====== 工具：把云识别结果 JSON 回写给 App ======
    private void pushToApp(Object payload) throws Exception {
        if (!appSession.isOpen()) return;
        appSession.sendMessage(new TextMessage(om.writeValueAsString(payload)));
    }
}
```

### 3.7 NlsProperties.java

```java
package com.agri.cms.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "aliyun.nls")
public class NlsProperties {
    private String accessKeyId;
    private String accessKeySecret;
    private String appKey;
    private int sampleRate = 16000;
    private String format = "pcm";
}
```

---

## 四、前端需要改的地方

### 4.1 新增 `src/api/asr.ts` —— 实时 WebSocket 客户端

```typescript
// src/api/asr.ts
import { getApiBaseUrl } from '@/api/request'

export interface AsrPartialResult { type: 'partial'; text: string; sentenceId: number }
export interface AsrFinalResult   { type: 'final';   text: string; sentenceId: number }
export interface AsrError         { type: 'error';   code: number; msg: string }
export type AsrResult = AsrPartialResult | AsrFinalResult | AsrError

/**
 * 建立到后端 /llm/asr/ws 的实时语音识别连接
 * 返回一个可控对象：
 *   .start()          —— 打开 ws + 开启录音（PCM 流式推送）
 *   .stop()           —— 结束录音 + 发 {type:'end'} + 关 ws
 *   .onResult(cb)     —— 注册识别结果回调（部分 / 最终 / 错误）
 */
export function createAsrSession(): {
  start(): Promise<void>
  stop(): void
  onResult(cb: (r: AsrResult) => void): void
} {
  const token = uni.getStorageSync('Authorization') || ''
  const base = getApiBaseUrl().replace(/^http/, 'ws').replace(/\/$/, '')
  const wsUrl = `${base}/llm/asr/ws?token=${encodeURIComponent(token)}`

  let ws: UniApp.SocketTask | null = null
  let recorder: UniApp.RecorderManager | null = null
  let running = false
  const resultCbs: ((r: AsrResult) => void)[] = []

  function onResult(cb: (r: AsrResult) => void) { resultCbs.push(cb) }

  function start(): Promise<void> {
    return new Promise((resolve, reject) => {
      ws = uni.connectSocket({ url: wsUrl, complete: () => {} })

      ws.onOpen(() => {
        // ws 通了 → 开录音
        recorder = uni.getRecorderManager()

        // 💡 PCM 流式：onFrameRecorded 在 H5 + App 端返回 PCM 帧
        recorder.onFrameRecorded((res) => {
          if (res.frameBuffer && ws && running) {
            ws.send({ data: res.frameBuffer as unknown as ArrayBuffer })
          }
        })

        recorder.onError((e) => { running = false; reject(e); })
        recorder.onStop(() => { running = false; })

        recorder.start({
          duration: 60000,            // 最长 60 秒
          sampleRate: 16000,
          numberOfChannels: 1,
          encodeBitRate: 16000,
          format: 'PCM',              // 关键：PCM 原始采样
          frameSize: 1                 // 每帧即发（App 端生效）
        })
        running = true
        resolve()
      })

      ws.onMessage((res) => {
        try {
          const payload: AsrResult = JSON.parse(res.data as string)
          resultCbs.forEach((cb) => cb(payload))
        } catch { /* ignore */ }
      })

      ws.onError((err) => { running = false; reject(err) })
      ws.onClose(() => { running = false })
    })
  }

  function stop() {
    running = false
    try { recorder?.stop() } catch {}
    if (ws) {
      ws.send({ data: JSON.stringify({ type: 'end' }) })
      setTimeout(() => { try { ws?.close() } catch {} }, 300)
    }
  }

  return { start, stop, onResult }
}
```

### 4.2 改 `src/pages/agent/index.vue` 的麦克风按钮

**之前**（L95-113）：录音 → mock → toast → send
**现在**：
```typescript
// 新的实时识别逻辑
let currentAsr: ReturnType<typeof createAsrSession> | null = null
let liveText = ref('')       // 实时显示中的文字气泡

async function handleVoice() {
  if (recording.value) {
    // 第二次点击 → 结束
    recording.value = false
    currentAsr?.stop()
    return
  }
  recording.value = true
  liveText.value = ''

  const asr = createAsrSession()
  currentAsr = asr

  asr.onResult((r) => {
    if (r.type === 'partial') {
      liveText.value = r.text          // 🟢 实时更新 UI 中的识别气泡
    } else if (r.type === 'final') {
      liveText.value = r.text
      recording.value = false
      asr.stop()
      currentAsr = null
      // 自动发给 Agent
      void handleSend(r.text)
    } else if (r.type === 'error') {
      recording.value = false
      toast('识别失败：' + r.msg)
    }
  })

  try {
    await asr.start()                   // 建立 ws + 开录音
    toast('正在听，请说…')
  } catch (e: any) {
    recording.value = false
    toast('麦克风启动失败：' + (e?.errMsg || '未知错误'))
    currentAsr = null
  }
}
```

### 4.3 UI 上实时显示识别中的文字

在 `<template>` 的消息列表里插入一条"识别中"的占位气泡（类似 partial live bubble）：

```html
<view v-if="liveText && recording" class="msg msg--user">
  <view class="msg-avatar"><text class="msg-avatar-text">我</text></view>
  <view class="msg-col">
    <view class="bubble bubble--live">
      {{ liveText }}<text class="blink">▎</text>   <!-- 闪烁光标 -->
    </view>
  </view>
</view>
```

### 4.4 composer-hint 改掉

之前：
```html
<text class="composer-hint">语音为演示识别 · 数字均来自业务系统…</text>
```

改成：
```html
<text class="composer-hint">{{ recording ? '正在聆听… 点击按钮结束' : '按住/点击麦克风说话即可' }}</text>
```

---

## 五、WebSocket 协议规范

### 5.1 连接

```
ws://{host}/llm/asr/ws?token={JWT}&format=pcm&sampleRate=16000
```

| 参数 | 必填 | 说明 |
|------|------|------|
| token | ✅ | App 登录 JWT，后端做鉴权 |
| format | ❌ | 固定 `pcm` |
| sampleRate | ❌ | 固定 `16000` |

### 5.2 App → 后端

| 类型 | 格式 | 说明 |
|------|------|------|
| 音频帧 | **Binary** | PCM 16kHz 16bit mono，每帧 ~5120 bytes（160ms） |
| 控制帧 | Text JSON | `{ "type": "end" }` 主动结束 |

### 5.3 后端 → App（一律 Text JSON）

| type | 示例 | 说明 |
|------|------|------|
| `partial` | `{ "type":"partial","text":"我要开","sentenceId":1 }` | 流式部分结果，实时出字用 |
| `final`   | `{ "type":"final","text":"我要开始作业","sentenceId":1 }` | 最终句子，发送给 Agent 用 |
| `error`   | `{ "type":"error","code":50000,"msg":"鉴权失败" }` | 错误 |

---

## 六、云厂商选择

| 厂商 | 流式识别 SDK | 推荐度 | 备注 |
|------|-------------|--------|------|
| **阿里云 NLS SpeechTranscriber** | `aliyun-nls` 1.1.0 | ⭐⭐⭐⭐⭐ | 项目已在阿里云，流式最成熟 |
| 腾讯云 ASR | `tencentcloud-sdk-java-speech` | ⭐⭐⭐⭐ | 有 StreamingRecognition |
| 讯飞 WebAPI | `iFlytekCloud` | ⭐⭐⭐ | 实时转写 |

**推荐阿里云**，文档里的代码就是阿里云实现。

---

## 七、验收清单

### 后端
- [ ] `pom.xml` 加了 `aliyun-nls` 依赖
- [ ] `application.yml` 加了 `aliyun.nls.*` 配置（AccessKey 不入库）
- [ ] `WebSocketConfig` 能注册 `/llm/asr/ws`
- [ ] `AsrWsHandler` + `AliyunNlsStreamer` 编译通过
- [ ] 单元测试：模拟 ws 连接 → 发 PCM 假数据 → 能收到 partial/final JSON
- [ ] 鉴权走项目现有 JWT

### 前端
- [ ] 录音格式 = PCM 16kHz 16bit mono
- [ ] 每帧录音实时通过 ws.send 推送（不是攒一包再发）
- [ ] `partial` 结果实时渲染气泡
- [ ] `final` 结果自动发 Agent
- [ ] 静音自动断句（后端 `setMaxSentenceSilence(800)`）
- [ ] 用户手动再点一次按钮能主动结束

### 端到端
- [ ] App H5 / App 真机 / 小程序 三端都能录音（注意 PCM 在小程序端的支持差异）
- [ ] 首字延迟 ≤ 500ms（从开口到看到第一个 partial 文字）
- [ ] 说话中 UI 持续更新
- [ ] 静音 800ms 后自动 final 一句
- [ ] 最终文字正确发到 `/llm/route` 并收到助手回复

---

## 八、附录：关键坑

| 坑 | 解法 |
|----|------|
| **小程序不支持 PCM 流式** | `RecorderManager` 在微信小程序端不返回 `onFrameRecorded`，只能整文件上传。小程序端可以退化：整文件传 `POST /llm/asr`（回退到一句话识别） |
| **阿里云 AccessToken 24 小时过期** | 后端启动时申请，定时刷新（不要每次 ws 连接都 apply） |
| **PCM 字节序** | 阿里云要求 little-endian，uni-app 录出来默认就是，一般没问题 |
| **浏览器麦克风权限** | H5 端首次进入需要弹权限请求，要优雅处理拒绝场景 |
| **WebSocket 被代理拦截** | 如果走 nginx，要加 `proxy_read_timeout 3600s;` 和 `Upgrade/Connection` 头 |
