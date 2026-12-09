-- ============================================================================
-- 业务数据重置脚本（reset_business_data.sql）
--
-- 用途：清空地块与业务单据，保留系统账号、菜单、字典与知识库，便于从零造测试数据。
--
-- ⚠️ 执行前必须先备份：
--   pg_dump -h <host> -p 5432 -U postgres -d AgriNav -F c -f agrinav_backup_YYYYMMDD.dump
--   pg_restore -l agrinav_backup_YYYYMMDD.dump | find /c "TABLE DATA"   -- 确认条目数不为 0
--
-- 2026-12-09 已对云端 AgriNav 执行过一次（备份：agrinav_cloud_20261209_1110.dump，4.09 MB）。
--
-- 清空范围（25 张业务表）：
--   地块与边界：land_plot / boundary / land_plot_exclude / land_plot_merge_source /
--               land_plot_split / land_plot_boundary_version / land_plot_demo_profile /
--               land_plot_import_code / land_plot_group_assignment / land_plot_work_defaults
--   任务与作业：farm_work / farm_work_crop / farm_work_land_plot / farm_work_type / work_dispatch
--   轨迹：      trajectory_info / trajectory_points / trajectory_exclude / effective_point_buffer
--   结算与复核：settlement / settlement_item / review_request
--   其他业务：  agricultural_machinery_location（农机实时位置）/ screen_statistics（统计缓存）
--   异常工单：  agent_alert
--
-- 保留范围：
--   sys_*（用户/角色/菜单/部门/字典）、pricing_rule、crop、work、crop_work、
--   work_type、agricultural_machinery_type、address、agricultural_machinery（农机主体）、kb_document
--
-- ⚠️ 命名陷阱（2026-12-09 踩过）：
--   work        → 作业类型字典（4001 耕地 / 4002 旋耕 / … / 4006 秸秆还田），开工时按 ID 校验，
--                 清掉会导致"作业类型不存在"，开工直接失败；
--   crop_work   → 作物与作业类型的可用性映射字典，不是作业记录；
--   真正的作业单在 trajectory_info（一笔作业一行）。
--
-- 注意：land_plot 被 10 张表通过外键引用（其中 land_plot_work_defaults 容易被漏掉），
--       必须把它们放进同一条 TRUNCATE，否则会报 "cannot truncate a table referenced in a foreign key constraint"。
--
-- 执行：
--   psql -h <host> -p 5432 -U postgres -d AgriNav -f reset_business_data.sql
-- ============================================================================

BEGIN;

DO $$
DECLARE
    targets text[] := ARRAY[
        -- 轨迹
        'trajectory_points', 'trajectory_info', 'trajectory_exclude', 'effective_point_buffer',
        -- 结算 / 复核
        'settlement_item', 'settlement', 'review_request',
        -- 派单（作业单本身在 trajectory_info；work 是作业类型字典，切记不能清）
        'work_dispatch',
        -- 任务
        'farm_work_crop', 'farm_work_land_plot', 'farm_work_type', 'farm_work',
        -- 地块与边界（含自引用与被引用关系，必须一起处理）
        'land_plot_merge_source', 'land_plot_split', 'land_plot_exclude',
        'land_plot_boundary_version', 'land_plot_demo_profile', 'land_plot_import_code',
        'land_plot_group_assignment', 'land_plot_work_defaults',
        'boundary', 'land_plot',
        -- 其他业务数据
        'agricultural_machinery_location', 'screen_statistics',
        -- 异常工单
        'agent_alert'
    ];
    existing text[];
    stmt text;
BEGIN
    -- 只处理当前库里真实存在的表，避免因某张表未建而整段失败
    SELECT array_agg(t) INTO existing
      FROM unnest(targets) AS t
     WHERE to_regclass('public.' || t) IS NOT NULL;

    IF existing IS NULL THEN
        RAISE NOTICE '目标表均不存在，未做任何修改';
        RETURN;
    END IF;

    SELECT 'TRUNCATE TABLE '
           || string_agg(format('public.%I', x), ', ')
           || ' RESTART IDENTITY'
      INTO stmt
      FROM unnest(existing) AS x;

    RAISE NOTICE '本次清空 % 张表', array_length(existing, 1);
    EXECUTE stmt;
END $$;

COMMIT;

-- ============================================================================
-- 验证：以下行数应全为 0
-- ============================================================================
SELECT 'land_plot'  AS tbl, count(*) FROM public.land_plot
UNION ALL SELECT 'boundary',   count(*) FROM public.boundary
UNION ALL SELECT 'farm_work',  count(*) FROM public.farm_work
UNION ALL SELECT 'work',       count(*) FROM public.work
UNION ALL SELECT 'trajectory_info', count(*) FROM public.trajectory_info
UNION ALL SELECT 'settlement', count(*) FROM public.settlement;

-- ============================================================================
-- 恢复（只恢复某几张业务表，不动系统表）：
--   pg_restore -h <host> -p 5432 -U postgres -d AgriNav --data-only --no-owner ^
--     -t land_plot -t boundary -t land_plot_demo_profile -t land_plot_import_code ^
--     agrinav_cloud_20261209_1110.dump
-- ============================================================================

-- ============================================================================
-- 可选：连农机主体一起清（默认不执行）
-- ----------------------------------------------------------------------------
-- BEGIN;
-- TRUNCATE TABLE public.agricultural_machinery_crop,
--                public.agricultural_machinery_image,
--                public.agricultural_machinery
--   RESTART IDENTITY;
-- COMMIT;
-- ============================================================================

-- ============================================================================
-- 可选：清 Agent 侧会话/审计（默认不执行）
-- ----------------------------------------------------------------------------
-- BEGIN;
-- DO $$
-- DECLARE
--     targets text[] := ARRAY[
--         'agent_conversation_message', 'agent_conversation',
--         'agent_audit_log', 'agent_knowledge_log', 'agent_learning_pending'
--     ];
--     existing text[];
--     stmt text;
-- BEGIN
--     SELECT array_agg(t) INTO existing
--       FROM unnest(targets) AS t
--      WHERE to_regclass('public.' || t) IS NOT NULL;
--     IF existing IS NULL THEN RETURN; END IF;
--     SELECT 'TRUNCATE TABLE ' || string_agg(format('public.%I', x), ', ')
--       INTO stmt FROM unnest(existing) AS x;
--     EXECUTE stmt;
-- END $$;
-- COMMIT;
-- ============================================================================
