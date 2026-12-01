package com.agri.cms.ai.asr;

import com.agri.cms.ai.config.NlsProperties;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.nls.client.protocol.NlsClient;
import com.agri.cms.common.core.domain.model.LoginUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 实时语音识别 WebSocket 处理器。
 *
 * 负责对接 App 与阿里云 NLS：连接建立后为每个会话创建一个
 * {@link AliyunNlsStreamer}，把收到的二进制 PCM 帧转发给 NLS，
 * 并把 NLS 的识别结果按约定的 partial/final/error JSON 回推给 App。
 *
 * NLS 的识别回调发生在 NLS 客户端自身的 Netty IO 线程，不能在该线程里
 * 直接做阻塞式 WebSocket 发送，因此每个会话额外使用一个单线程执行器，
 * 串行负责所有回推。
 *
 * @author agrinav
 */
@Component
public class AsrWsHandler extends AbstractWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(AsrWsHandler.class);

    private static final String STREAMER_KEY = "asr.streamer";
    private static final String SESSION_KEY = "asr.session";
    private static final String EXECUTOR_KEY = "asr.executor";

    private final NlsClient nlsClient;
    private final NlsProperties properties;
    private final NlsTokenManager tokenManager;

    public AsrWsHandler(NlsClient nlsClient,
                        NlsProperties properties,
                        NlsTokenManager tokenManager) {
        this.nlsClient = nlsClient;
        this.properties = properties;
        this.tokenManager = tokenManager;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024);
        session.getAttributes().put(SESSION_KEY, safeSession);

        // 单线程执行器：串行处理本会话所有回推，避免在 NLS 的 IO 线程里阻塞发送
        ExecutorService sendExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "asr-send-" + session.getId());
            t.setDaemon(true);
            return t;
        });
        session.getAttributes().put(EXECUTOR_KEY, sendExecutor);

        LoginUser loginUser = (LoginUser) session.getAttributes().get(LoginUser.class.getName());
        log.info("ASR 连接建立，sessionId={}，用户={}", session.getId(),
                loginUser == null ? "未知" : loginUser.getUsername());

        AliyunNlsStreamer streamer = new AliyunNlsStreamer(
                nlsClient, properties, tokenManager, new SessionCallback(safeSession, sendExecutor));
        session.getAttributes().put(STREAMER_KEY, streamer);
        try {
            streamer.start();
        } catch (Exception e) {
            log.error("ASR 启动失败，sessionId={}，原因={}", session.getId(), e.getMessage());
            sendError(safeSession, sendExecutor, e.getMessage());
            safeSession.close(CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        AliyunNlsStreamer streamer = getStreamer(session);
        if (streamer == null) {
            return;
        }
        ByteBuffer payload = message.getPayload();
        byte[] data = new byte[payload.remaining()];
        payload.get(data);
        streamer.sendAudio(data);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        AliyunNlsStreamer streamer = getStreamer(session);
        if (streamer == null) {
            return;
        }
        try {
            JSONObject control = JSONObject.parseObject(message.getPayload());
            if (control != null && "end".equals(control.getString("type"))) {
                log.info("收到 end 控制帧，停止识别，sessionId={}", session.getId());
                streamer.stop();
            }
        } catch (Exception e) {
            log.warn("解析控制帧失败：{}", e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        AliyunNlsStreamer streamer = getStreamer(session);
        if (streamer != null) {
            streamer.close();
        }
        Object executorObj = session.getAttributes().get(EXECUTOR_KEY);
        if (executorObj instanceof ExecutorService) {
            ((ExecutorService) executorObj).shutdown();
        }
        log.info("ASR 连接关闭，sessionId={}，status={}", session.getId(), status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("ASR 传输异常，sessionId={}", session.getId(), exception);
        AliyunNlsStreamer streamer = getStreamer(session);
        if (streamer != null) {
            streamer.close();
        }
    }

    private AliyunNlsStreamer getStreamer(WebSocketSession session) {
        Object streamer = session.getAttributes().get(STREAMER_KEY);
        return streamer instanceof AliyunNlsStreamer ? (AliyunNlsStreamer) streamer : null;
    }

    private void sendError(WebSocketSession session, ExecutorService executor, String message) {
        JSONObject body = new JSONObject();
        body.put("type", "error");
        body.put("message", message == null ? "未知错误" : message);
        executor.submit(() -> doSend(session, body));
    }

    private void doSend(WebSocketSession session, JSONObject body) {
        try {
            session.sendMessage(new TextMessage(body.toJSONString()));
        } catch (Exception e) {
            log.error("回推 ASR 消息失败：{}", e.getMessage(), e);
        }
    }

    /**
     * 把 NLS 识别事件转成约定 JSON，通过专用单线程执行器回推。
     */
    private class SessionCallback implements AsrResultCallback {

        private final WebSocketSession session;
        private final ExecutorService executor;

        SessionCallback(WebSocketSession session, ExecutorService executor) {
            this.session = session;
            this.executor = executor;
        }

        @Override
        public void onPartial(String text, int sentenceIndex) {
            JSONObject body = new JSONObject();
            body.put("type", "partial");
            body.put("text", text);
            body.put("sentenceIndex", sentenceIndex);
            executor.submit(() -> doSend(session, body));
        }

        @Override
        public void onFinal(String text, int sentenceIndex, double confidence) {
            JSONObject body = new JSONObject();
            body.put("type", "final");
            body.put("text", text);
            body.put("sentenceIndex", sentenceIndex);
            body.put("confidence", confidence);
            executor.submit(() -> doSend(session, body));
        }

        @Override
        public void onComplete() {
            log.info("ASR 整段识别完成，sessionId={}", session.getId());
        }

        @Override
        public void onError(String message) {
            JSONObject body = new JSONObject();
            body.put("type", "error");
            body.put("message", message);
            executor.submit(() -> doSend(session, body));
        }
    }
}
