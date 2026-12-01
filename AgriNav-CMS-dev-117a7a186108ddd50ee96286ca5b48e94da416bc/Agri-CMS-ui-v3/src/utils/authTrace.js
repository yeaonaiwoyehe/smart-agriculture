/**
 * 登录链路调试输出（AUTH-TRACE）。
 * 生产构建下 authTrace 为 null，调用处统一写成 `if (authTrace) authTrace(...)`，
 * 便于构建阶段整体摇树，避免日志字符串与调试分支进入产物。
 */
export const authTrace = import.meta.env.DEV
  ? (...args) => console.debug(...args)
  : null
