package com.agri.cms.ai.tool;

/**
 * 当前这一轮问答识别出的意图（线程内传递）。
 *
 * 与 {@link AiSideContext}、{@link AiAgentContext} 并列，用于把「端」和「意图」
 * 一并写进审计记录 —— 否则运行监控页的「端 / 意图」两列永远是空，
 * 按端、按意图筛选也筛不出任何东西。
 *
 * @author agrinav
 */
public final class AiIntentContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private AiIntentContext() {
    }

    /** 设置本轮意图编号（如 QUERY_PRICING）；传 null 清除 */
    public static void set(String intentCode) {
        if (intentCode == null || intentCode.isBlank()) {
            CURRENT.remove();
        } else {
            CURRENT.set(intentCode);
        }
    }

    /** 本轮意图编号，未识别时返回 null */
    public static String get() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
