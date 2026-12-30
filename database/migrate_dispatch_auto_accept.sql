-- 取消「接收」环节：历史「待接单」(DISPATCHED) 派单统一视为已生效
-- 适用数据库：PostgreSQL（AgriNav）
-- 说明：
--   1) 新派单由 DispatchService 直接写 ACCEPTED（accept_time = dispatch_time），不再有「接收」步骤；
--   2) 历史仍在 DISPATCHED 的派单一次性转为 ACCEPTED，accept_time 缺失时补为 dispatch_time；
--   3) 已完成/已取消/已超时的派单不动。
--   4) 对应应用层改动：Agri-CMS-system DispatchService、App 任务列表/首页、Web 调度页去掉接单入口。

BEGIN;
UPDATE work_dispatch
SET status = 'ACCEPTED',
    accept_time = COALESCE(accept_time, dispatch_time)
WHERE status = 'DISPATCHED';
COMMIT;
