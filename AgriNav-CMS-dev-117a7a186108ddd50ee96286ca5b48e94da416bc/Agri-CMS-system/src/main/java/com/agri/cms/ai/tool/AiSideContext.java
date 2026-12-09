package com.agri.cms.ai.tool;

/**
 * 当前请求所属端（ag=App 机手端，ma=管理端 Web）的线程上下文。
 *
 * 为什么需要它：同一个工具注册表服务两个端，但两端的数据可见范围不同——
 * App 端只能查本人数据，Web 端才允许在权限内查他人。
 * 路由层在进入工具调用前写入端标识，工具筛选时据此剔除不适用于该端的工具。
 *
 * 使用约束：仅在单次请求的同步链路内使用，进入前 set、finally 中 clear，
 * 不要跨线程传递（异步场景需显式传参）。
 *
 * @author agrinav
 */
public final class AiSideContext {

    /** App 机手端 */
    public static final String APP = "ag";

    /** 管理端 Web */
    public static final String ADMIN = "ma";

    private static final ThreadLocal<String> SIDE = new ThreadLocal<>();

    private AiSideContext() {
    }

    public static void set(String side) {
        if (side == null || side.isBlank()) {
            SIDE.remove();
        } else {
            SIDE.set(side.trim().toLowerCase());
        }
    }

    /**
     * 当前端标识；未设置时按管理端处理（后台任务、测试调用等默认走完整工具集）。
     */
    public static String get() {
        String side = SIDE.get();
        return (side == null || side.isBlank()) ? ADMIN : side;
    }

    public static void clear() {
        SIDE.remove();
    }
}
