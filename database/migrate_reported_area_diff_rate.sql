-- ============================================================================
-- 迁移：作业单（trajectory_info）增加“农户/终端上报面积”列
-- 口径：
--   area          平台按农机 GPS 轨迹 + 幅宽 + 地块边界核算的实际有效覆盖面积（亩）
--   reported_area 农户/终端开工时登记（或自算后上报）的作业面积（亩）
--   差异率 = (reported_area - area) / reported_area * 100
-- 适用：已存在 AgriNav 库的环境；新建库可直接看 agrinav_postgis_ddl.sql。
-- 执行前建议备份：pg_dump AgriNav > agrinav_before_reported_area.sql
-- ============================================================================

ALTER TABLE public.trajectory_info
    ADD COLUMN IF NOT EXISTS reported_area numeric(12, 2);

COMMENT ON COLUMN public.trajectory_info.reported_area IS '农户/终端上报的作业面积（亩），用于和 GPS 实际面积核算差异率';

-- 校验：列应存在，历史单 reported_area 为 NULL（差异率按“—”展示，不兜底成 0）
-- SELECT trajectory_info_id, area, reported_area FROM public.trajectory_info ORDER BY start_time DESC;
