package com.agri.cms.ai.routing;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 面向用户的智能体回复兜底清洗。
 *
 * 模型或历史数据偶尔会把英文工具名、代码围栏带进回答；这里统一替换为中文业务说法，
 * 并移除代码围栏，避免普通用户看到内部实现细节。
 */
public final class UserFacingTextSanitizer {

    private static final Map<String, String> TOOL_LABELS = Map.ofEntries(
            Map.entry("query_today_tasks", "今日任务查询"),
            Map.entry("claim_task", "领取任务"),
            Map.entry("start_work", "开工"),
            Map.entry("end_work", "完工"),
            Map.entry("query_my_work_orders", "我的作业单查询"),
            Map.entry("query_work_order_billing", "作业单计费查询"),
            Map.entry("query_settlement", "结算查询"),
            Map.entry("query_my_alerts", "我的异常查询"),
            Map.entry("query_alert_detail", "异常详情查询"),
            Map.entry("submit_alert", "异常上报"),
            Map.entry("query_faq", "帮助查询"),
            Map.entry("check_out_of_bound", "越界检查"),
            Map.entry("analyze_anomaly", "异常分析"),
            Map.entry("get_dispatch_suggestion", "派单建议"),
            Map.entry("query_pricing_rule", "单价规则查询"),
            Map.entry("dispatch_work", "派单"),
            Map.entry("manage_records", "数据维护"),
            Map.entry("query_records", "业务数据查询"),
            Map.entry("query_operator_tasks", "机手任务查询"),
            Map.entry("query_unfinished_works", "未完成作业查询"),
            Map.entry("get_current_time", "时间查询")
    );

    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile(
            "(?<![A-Za-z0-9_])(?:" + String.join("|", TOOL_LABELS.keySet()) + ")(?![A-Za-z0-9_])");
    private static final Pattern FENCED_CODE = Pattern.compile("(?s)```.*?```");

    private UserFacingTextSanitizer() {
    }

    public static String clean(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String cleaned = FENCED_CODE.matcher(text).replaceAll("");
        cleaned = cleaned.replace("`", "");
        // 取消「接收」环节后，旧口径不再出现；兜底替换历史叫法
        cleaned = cleaned.replace("可接单", "待派单").replace("待接单", "进行中")
                .replace("已认领", "已派单").replace("待认领", "待派单");
        Matcher matcher = TOOL_NAME_PATTERN.matcher(cleaned);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(
                    TOOL_LABELS.getOrDefault(matcher.group(), "业务系统")));
        }
        matcher.appendTail(out);
        return out.toString().replaceAll("\\n{3,}", "\n\n").trim();
    }
}
