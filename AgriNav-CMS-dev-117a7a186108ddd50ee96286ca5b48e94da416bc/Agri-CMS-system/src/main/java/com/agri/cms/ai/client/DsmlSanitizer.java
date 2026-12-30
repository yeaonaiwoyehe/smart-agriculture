package com.agri.cms.ai.client;

import java.util.regex.Pattern;

/**
 * 清理大模型偶发吐到正文里的 DSML 工具调用标记。
 *
 * DeepSeek 新版模型的原生工具调用格式基于 ｜DSML｜ 标记（如
 * {@code <｜DSML｜function_calls>...</｜DSML｜function_calls>}）。
 * 正常情况下工具调用由接口的结构化 tool_calls 字段返回；但在未携带 tools 的后续请求里，
 * 模型可能把这种标记直接写进 content。这里做兜底过滤，避免把标记展示给用户。
 *
 * @author agrinav
 */
public final class DsmlSanitizer {

    /** 完整 DSML 块：从第一个 DSML 开标签到最后一个 DSML 闭标签（含嵌套的 invoke/parameter） */
    private static final Pattern DSML_BLOCK = Pattern.compile(
            "(?s)<[^>]*DSML[^>]*>.*</[^>]*DSML[^>]*>");

    /** 未闭合的 DSML 片段：从标记位置删到末尾 */
    private static final Pattern UNCLOSED_DSML = Pattern.compile(
            "(?s)<[^>]*DSML[^>]*>.*$");

    /** 残留的单个 DSML 标签 */
    private static final Pattern DSML_TAG = Pattern.compile(
            "(?is)<[^>]*DSML[^>]*>");

    private DsmlSanitizer() {
    }

    /**
     * 去掉文本中的 DSML 工具调用标记；不含标记时原样返回。
     */
    public static String clean(String content) {
        if (content == null || content.isEmpty() || !content.contains("DSML")) {
            return content;
        }
        String cleaned = DSML_BLOCK.matcher(content).replaceAll("");
        cleaned = UNCLOSED_DSML.matcher(cleaned).replaceAll("");
        cleaned = DSML_TAG.matcher(cleaned).replaceAll("");
        return cleaned.trim();
    }
}
