-- 同一农活同时只允许一条进行中派单（DISPATCHED/ACCEPTED）。
-- 数据库兜底：避免并发派单绕过“先查后写”，叠加 DispatchService 的单机派单锁与事务。
-- 批量派单是同一台农机绑定多条不同农活，不受此索引影响。
CREATE UNIQUE INDEX IF NOT EXISTS uk_work_dispatch_active_farmwork
    ON public.work_dispatch (farm_work_id)
    WHERE status IN ('DISPATCHED', 'ACCEPTED');
