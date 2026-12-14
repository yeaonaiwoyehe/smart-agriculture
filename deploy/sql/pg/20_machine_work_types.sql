-- ============================================================================
-- 20_machine_work_types.sql
-- 回填农机档案「适用作业类型」(agricultural_machinery.work_type_ids)
--
-- 背景：早期演示数据没有写入 work_type_ids，导致农机列表「适用作业」全部显示「未设置」。
-- 作业类型字典为 work 表：4001 耕地 / 4002 旋耕 / 4003 播种 / 4004 植保 / 4005 收割 / 4006 秸秆还田。
--
-- 本脚本可重复执行：只补全为空的记录，已有适用作业的农机不被覆盖。
-- 口径：
--   T01 轮式拖拉机 / T02 履带式拖拉机 -> 4001,4002
--   T03 联合收割机                    -> 4005
--   T04 播种机                        -> 4003
--   T05 植保无人机                    -> 4004
--   T06 粮食运输车                    -> 4005（收粮配套转运）
-- 没有 type_id 的演示农机按名称关键词兜底：收割机/播种机/植保无人机，其余按拖拉机。
-- ============================================================================

-- 1. 先按机型字典回填
UPDATE public.agricultural_machinery
SET work_type_ids = CASE type_id
        WHEN 'T01' THEN '4001,4002'
        WHEN 'T02' THEN '4001,4002'
        WHEN 'T03' THEN '4005'
        WHEN 'T04' THEN '4003'
        WHEN 'T05' THEN '4004'
        WHEN 'T06' THEN '4005'
    END
WHERE work_type_ids IS NULL
  AND type_id IN ('T01', 'T02', 'T03', 'T04', 'T05', 'T06');

-- 2. 名称关键词兜底（type_id 为空的演示农机）
UPDATE public.agricultural_machinery SET work_type_ids = '4005'
WHERE work_type_ids IS NULL AND name LIKE '%收割机%';

UPDATE public.agricultural_machinery SET work_type_ids = '4003'
WHERE work_type_ids IS NULL AND name LIKE '%播种机%';

UPDATE public.agricultural_machinery SET work_type_ids = '4004'
WHERE work_type_ids IS NULL AND (name LIKE '%植保%' OR name LIKE '%无人机%');

-- 3. 其余未识别机型按拖拉机（耕地 / 旋耕）兜底
UPDATE public.agricultural_machinery SET work_type_ids = '4001,4002'
WHERE work_type_ids IS NULL;
