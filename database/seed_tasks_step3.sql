-- ============================================================================
-- 第三步：地块归属调整 + 生成 3 个可认领任务
--
-- 归属调整（一人一块，便于三个机手各自测试）：
--   9002 → create_by=101（田野通2338）
--   9003 → create_by=102（田野通9318）
--   9004 → create_by=305（队长代录，仍属河东片区 204）
--
-- 任务归属：App 的 POST /farmWork/list 对机手按 create_by=本人 过滤，
--   因此三个任务分别挂到 100 / 101 / 102 名下，机手登录才能看到自己那条。
--
-- ⚠️ 两套作业类型 ID，不要混用：
--   work_type.id（2001~2006，如 2002 旋耕整地）—— farm_work_type 关联、任务卡片显示用
--   work.id     （4001~4006，如 4002 旋耕）     —— 开工 start_work、pricing_rule 单价用
--   映射关系：2001→4001、2002→4002、2003→4003、2004→4004、2005→4005、2006→4006
--   填错会直接 500：WorkTypeMapper.selectById(...) 返回 null 后 NPE
--
-- 幂等：先删后插，可重复执行
-- 执行：psql -h <host> -p 5432 -U postgres -d AgriNav -f seed_tasks_step3.sql
-- ============================================================================

BEGIN;

-- 1) 地块归属调整
UPDATE public.land_plot SET create_by = '101', update_by = '1', update_time = now() WHERE id = 9002;
UPDATE public.land_plot SET create_by = '102', update_by = '1', update_time = now() WHERE id = 9003;
UPDATE public.land_plot SET create_by = '305', update_by = '1', update_time = now() WHERE id = 9004;

-- 2) 清理旧任务（仅这三条，重复执行安全）
DELETE FROM public.farm_work_land_plot WHERE farm_work_id IN ('FW-9001', 'FW-9002', 'FW-9003');
DELETE FROM public.farm_work_type       WHERE farm_work_id IN ('FW-9001', 'FW-9002', 'FW-9003');
DELETE FROM public.farm_work_crop       WHERE farm_work_id IN ('FW-9001', 'FW-9002', 'FW-9003');
DELETE FROM public.farm_work            WHERE id IN ('FW-9001', 'FW-9002', 'FW-9003');

-- 3) 任务主体：status=0 可认领、截止 7 天后、未指派 phone_number
INSERT INTO public.farm_work
    (id, name, area, end_time, phone_number, create_by, create_time, status, update_by, update_time)
VALUES
    ('FW-9001', '廉州镇东一号田·旋耕', 429.81, now() + interval '7 days', NULL, '100', now(), 0, NULL, NULL),
    ('FW-9002', '廉州镇东二号田·播种', 429.81, now() + interval '7 days', NULL, '101', now(), 0, NULL, NULL),
    ('FW-9003', '兴安镇合作农田A·收割', 362.53, now() + interval '7 days', NULL, '102', now(), 0, NULL, NULL);

-- 4) 任务 ↔ 地块
INSERT INTO public.farm_work_land_plot (farm_work_id, land_plot_id) VALUES
    ('FW-9001', 9001),
    ('FW-9002', 9002),
    ('FW-9003', 9003);

-- 5) 任务 ↔ 作业类型（work_type 字典 2001~2006）
INSERT INTO public.farm_work_type (farm_work_id, work_type_id) VALUES
    ('FW-9001', 2002),   -- 旋耕整地 → 单价规则 4002（38 元/亩）
    ('FW-9002', 2003),   -- 精量播种 → 单价规则 4003（30 元/亩）
    ('FW-9003', 2005);   -- 联合收割 → 单价规则 4005（55 元/亩）

COMMIT;

-- ============================================================================
-- 验证：任务、地块、作业类型（显示名 + 计价 ID）、单价
-- ============================================================================
SELECT fw.id,
       fw.name,
       fw.status,
       fw.create_by                        AS task_owner,
       round(fw.area::numeric, 2)          AS area_mu,
       to_char(fw.end_time, 'YYYY-MM-DD')  AS deadline,
       lp.id                               AS plot_id,
       lp.land_name,
       wt.work_type_id                     AS work_type_dict_id,
       wtd.work_name                       AS work_type_name,
       wt.work_type_id + 2000              AS pricing_work_id,
       pr.unit_price
FROM public.farm_work fw
JOIN public.farm_work_land_plot lp2 ON lp2.farm_work_id = fw.id
JOIN public.land_plot lp            ON lp.id = lp2.land_plot_id
LEFT JOIN public.farm_work_type wt  ON wt.farm_work_id = fw.id
LEFT JOIN public.work_type wtd      ON wtd.id = wt.work_type_id
LEFT JOIN public.pricing_rule pr    ON pr.work_type = wt.work_type_id + 2000
WHERE fw.id IN ('FW-9001', 'FW-9002', 'FW-9003')
ORDER BY fw.id;
