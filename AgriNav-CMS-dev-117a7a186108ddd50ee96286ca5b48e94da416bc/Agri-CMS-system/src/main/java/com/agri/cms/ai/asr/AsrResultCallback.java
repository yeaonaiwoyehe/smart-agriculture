package com.agri.cms.ai.asr;

/**
 * 实时语音识别结果回调。
 *
 * 由上层 WebSocket Handler 实现，把阿里云 NLS 的识别事件转成约定的
 * JSON 消息回推给 App。Streamer 只负责产生事件，不关心消息如何发送，
 * 从而与具体的连接方式解耦。
 *
 * @author agrinav
 */
public interface AsrResultCallback {

    /**
     * 中间结果（边说边出字，同一句话内可能被反复修正）。
     *
     * @param text          当前识别文本
     * @param sentenceIndex 句子序号
     */
    void onPartial(String text, int sentenceIndex);

    /**
     * 一句话的最终结果（已稳定，不再变化）。
     *
     * @param text          最终文本
     * @param sentenceIndex 句子序号
     * @param confidence    置信度，0~1
     */
    void onFinal(String text, int sentenceIndex, double confidence);

    /**
     * 整段识别正常结束（客户端主动 stop 且云端确认完成）。
     */
    void onComplete();

    /**
     * 识别过程中发生错误。
     *
     * @param message 错误描述
     */
    void onError(String message);
}
