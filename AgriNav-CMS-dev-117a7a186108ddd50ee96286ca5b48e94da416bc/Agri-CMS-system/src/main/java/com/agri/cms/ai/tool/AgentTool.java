package com.agri.cms.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * 可被大模型调用的业务工具抽象（A-05）。
 *
 * 每个工具声明自己的名称、用途、参数 JSON Schema、必填参数与是否为写操作；
 * 实现类交给 Spring 管理后，会被 {@link ToolRegistry} 自动收集注册。
 *
 * 工具本身不做权限放行，执行前由框架统一校验参数，写操作还需经过一次二次确认。
 *
 * @author agrinav
 */
public interface AgentTool {

    /**
     * 工具名，全局唯一，需符合 a-z A-Z 0-9 下划线/短横线。
     */
    String name();

    /**
     * 工具用途说明，供大模型判断何时调用。
     */
    String description();

    /**
     * 必填参数名，框架据此校验，缺失则不执行。
     */
    List<String> requiredParams();

    /**
     * 参数的 JSON Schema，用于生成请求中的 tools 定义。
     */
    JsonNode parametersSchema();

    /**
     * 是否为写操作；写操作必须经过用户二次确认后才执行。
     */
    boolean isWriteOperation();

    /**
     * 调用该工具所需的权限标识（复用菜单 perms 体系，如 agri:settlement:generate）。
     * 返回 null 或空表示登录即可使用，不做额外权限限制。A-09 引入。
     */
    default String requiredPermission() {
        return null;
    }

    /**
     * 是否仅管理员可调用。默认 false；管理类工具（如派单）置为 true。A-09 引入。
     */
    default boolean isAdminOnly() {
        return false;
    }

    /**
     * 该工具适用的端：ag=App 机手端，ma=管理端 Web。
     *
     * 默认两端都可用。涉及查看他人数据的工具应只声明 ma，
     * App 端提问时会因工具不存在而只能回答本人数据。
     */
    default java.util.List<String> sides() {
        return java.util.List.of(AiSideContext.APP, AiSideContext.ADMIN);
    }

    /**
     * 写操作登记确认前的预校验：返回非空字符串表示不能发起本次写操作，
     * 框架会把它作为失败结果回给模型/用户（不登记确认令牌、不写入）。
     * 适用于「目标对象不存在/无可派任务」这类需要提前拦下的语义校验。
     */
    default String validateForWrite(Map<String, Object> arguments) {
        return null;
    }

    /**
     * 写操作的确认摘要，面向农机手的口语化文案（如"确认开始作业？地块：XX，类型：旋耕。"）。
     * 返回 null 时框架使用通用格式。
     */
    default String buildSummary(Map<String, Object> arguments) {
        return null;
    }

    /**
     * 写操作的确认卡片数据（结构化字段），供前端渲染成可编辑的小卡片。
     * 返回 null 时前端退化为纯文本确认摘要。
     */
    default Map<String, Object> buildConfirmDetail(Map<String, Object> arguments) {
        return null;
    }

    /**
     * 读工具的执行结果是否直接作为最终回复，不再交给大模型改写。
     * 置为 true 时由工具输出固定格式（如统一的任务卡片），保证前端渲染样式稳定一致。
     */
    default boolean usesRawResult() {
        return false;
    }

    /**
     * 执行工具，参数已通过框架校验。
     *
     * @param arguments 调用参数
     * @return 执行结果，包含回传文本或回执编号
     */
    ToolResult execute(Map<String, Object> arguments);
}
