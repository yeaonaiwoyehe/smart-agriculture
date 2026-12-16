package com.agri.cms.ai.prompt;

/**
 * 智能体类型枚举（A-03）。
 *
 * 集中登记平台的全部智能体，按所属端分为两类：
 * AG：App 端智能体，面向机手（AG-01 ~ AG-05）；
 * MA：管理端智能体，面向调度与管理人员（MA-01 ~ MA-05）。
 *
 * 每个枚举值绑定：系统提示词模板、可用工具清单、所属端。
 * 调用方按编号取用即可，不需要关心文件路径与工具集合。
 *
 * 注意：枚举值必须与前端使用的编号一致（界面上的「数据分析 MA-04」「综合运营 MA-05」
 * 都在这里登记），否则 /llm/route?agent= 与 /llm/agent 按编号调用会失败。
 *
 * @author agrinav
 */
public enum AgentType {

    AG_01("AG-01", "任务助手", "ag", "prompts/ag/ag-01-task.txt",
            "query_today_tasks,claim_task,query_my_work_orders,get_current_time"),
    AG_02("AG-02", "作业助手", "ag", "prompts/ag/ag-02-work.txt",
            "start_work,end_work,check_out_of_bound,query_my_work_orders,get_current_time"),
    AG_03("AG-03", "结算助手", "ag", "prompts/ag/ag-03-settlement.txt",
            "query_settlement,query_work_order_billing,get_current_time"),
    AG_04("AG-04", "异常上报", "ag", "prompts/ag/ag-04-alert.txt",
            "submit_alert,query_my_alerts,query_alert_detail,get_current_time"),
    AG_05("AG-05", "常见问题", "ag", "prompts/ag/ag-05-faq.txt",
            "query_faq,get_current_time"),

      MA_01("MA-01", "调度建议", "ma", "prompts/ma/ma-01-dispatch.txt",
              "query_today_tasks,query_operator_tasks,get_dispatch_suggestion,query_my_work_orders,query_unfinished_works,get_current_time"),
    MA_02("MA-02", "异常研判", "ma", "prompts/ma/ma-02-insight.txt",
            "analyze_anomaly,check_out_of_bound,query_my_alerts,query_alert_detail,query_operator_tasks,get_current_time"),
    MA_03("MA-03", "制度口径问答", "ma", "prompts/ma/ma-03-policy.txt",
            "query_faq,get_current_time"),
      MA_04("MA-04", "数据分析", "ma", "prompts/ma/ma-04-analysis.txt",
              "query_settlement,query_work_order_billing,query_pricing_rule,query_today_tasks,query_operator_tasks,query_unfinished_works,get_current_time"),
    /** 综合运营：不限制工具集合（留空表示全部可用，仍受角色权限与端约束） */
    MA_05("MA-05", "综合运营", "ma", "prompts/ma/ma-05-operation.txt", "");

    /** 智能体编号，如 AG-01 */
    private final String code;

    /** 智能体显示名称，如 任务助手 */
    private final String displayName;

    /** 所属端：ag = App 端，ma = 管理端 */
    private final String side;

    /** 系统提示词模板的 classpath 路径 */
    private final String templatePath;

    /** 允许使用的工具名，逗号分隔；空字符串表示不限制 */
    private final String allowedTools;

    AgentType(String code, String displayName, String side, String templatePath, String allowedTools) {
        this.code = code;
        this.displayName = displayName;
        this.side = side;
        this.templatePath = templatePath;
        this.allowedTools = allowedTools == null ? "" : allowedTools;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getSide() {
        return side;
    }

    public String getTemplatePath() {
        return templatePath;
    }

    /** 允许的工具名（逗号分隔）；空表示不限制 */
    public String getAllowedTools() {
        return allowedTools;
    }

    /**
     * 按编号（如 AG-01、ma-03，大小写不敏感）查找智能体，找不到返回 null。
     */
    public static AgentType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (AgentType type : values()) {
            if (type.code.equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
