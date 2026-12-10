package com.agri.cms.ai.tool;

import com.agri.cms.ai.prompt.AgentType;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 当前会话所属智能体的上下文（线程内传递）。
 *
 * 与 {@link AiSideContext} 并列：前者记录 App/管理端，本类记录具体是哪个智能体
 * （MA-01 调度建议 / MA-02 异常研判 …），用于按智能体加载提示词与收敛工具集合。
 *
 * 未指定智能体时 get() 返回 null，相关逻辑退化为「不限制」，保持旧行为。
 *
 * @author agrinav
 */
public final class AiAgentContext {

    private static final ThreadLocal<AgentType> CURRENT = new ThreadLocal<>();

    private AiAgentContext() {
    }

    /** 设置当前智能体；传 null 表示清除 */
    public static void set(AgentType agent) {
        if (agent == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(agent);
        }
    }

    /** 当前智能体，未指定返回 null */
    public static AgentType get() {
        return CURRENT.get();
    }

    /** 当前智能体编号，未指定返回 null */
    public static String code() {
        AgentType agent = CURRENT.get();
        return agent == null ? null : agent.getCode();
    }

    /**
     * 当前智能体允许的工具名集合。
     *
     * @return null 表示不限制（未指定智能体，或该智能体未声明工具集合）
     */
    public static Set<String> allowedTools() {
        AgentType agent = CURRENT.get();
        if (agent == null) {
            return null;
        }
        String csv = agent.getAllowedTools();
        if (csv == null || csv.isBlank()) {
            return null;
        }
        Set<String> names = new LinkedHashSet<>();
        Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(names::add);
        return names;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
