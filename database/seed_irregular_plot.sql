-- 演示数据：不规则地块「新城铺镇北田·斜角地」（七边形，斜边/斜角，约 180.12 亩）
-- 同时生成一条派给农机手1的待作业任务「冬小麦播种·斜角地」，便于直接在 App 里开工测试。
-- 地块编号 9005；农活 ID / 派单号固定，可重复执行（不覆盖已有作业进度）。

-- 1) 不规则地块
INSERT INTO land_plot (
  id, land_name, land_type, land_area, is_deleted, address,
  create_by, create_time, update_by, update_time,
  measurement_method, boundary, center_point, owner_name, owner_phone, dept_id
) VALUES (
  9005,
  '新城铺镇北田·斜角地',
  '新增',
  180.12,
  0,
  '河北省石家庄市正定县新城铺镇北王庄村',
  '1',
  (now() AT TIME ZONE 'Asia/Shanghai'),
  '1',
  (now() AT TIME ZONE 'Asia/Shanghai'),
  '人工测绘',
  ST_SetSRID(ST_GeomFromText('POLYGON((
    114.56410 38.19895,
    114.56530 38.19975,
    114.56790 38.19992,
    114.56925 38.19885,
    114.56885 38.19725,
    114.56620 38.19672,
    114.56455 38.19745,
    114.56410 38.19895
  ))'), 4326),
  ST_SetSRID(ST_Centroid(ST_GeomFromText('POLYGON((
    114.56410 38.19895,
    114.56530 38.19975,
    114.56790 38.19992,
    114.56925 38.19885,
    114.56885 38.19725,
    114.56620 38.19672,
    114.56455 38.19745,
    114.56410 38.19895
  ))')), 4326),
  '赵满仓',
  '13800001004',
  204
)
ON CONFLICT (id) DO UPDATE SET
  land_name = EXCLUDED.land_name,
  land_type = EXCLUDED.land_type,
  land_area = EXCLUDED.land_area,
  is_deleted = 0,
  address = EXCLUDED.address,
  update_by = EXCLUDED.update_by,
  update_time = EXCLUDED.update_time,
  measurement_method = EXCLUDED.measurement_method,
  boundary = EXCLUDED.boundary,
  center_point = EXCLUDED.center_point,
  owner_name = EXCLUDED.owner_name,
  owner_phone = EXCLUDED.owner_phone,
  dept_id = EXCLUDED.dept_id;

-- 1.1) 一地一码：编码单独存在 land_plot_import_code 表（新建地块时要补 DK-{id}）
INSERT INTO land_plot_import_code (plot_code, land_plot_id, create_by, create_time)
VALUES ('DK-9005', 9005, '1', (now() AT TIME ZONE 'Asia/Shanghai'))
ON CONFLICT DO NOTHING;

-- 2) 农活任务：冬小麦播种·斜角地（status=0 可接单，已派给农机手1）
INSERT INTO farm_work (id, name, area, end_time, phone_number, create_by, create_time, status)
VALUES (
  '9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01',
  '冬小麦播种·斜角地',
  180.12,
  '2026-12-30 00:00:00',
  '13800001004',
  '1',
  (now() AT TIME ZONE 'Asia/Shanghai'),
  0
)
ON CONFLICT (id) DO NOTHING;

-- 3) 任务关联：地块 / 作物（冬小麦 1001）/ 作业类型（播种 4003）
DELETE FROM farm_work_land_plot WHERE farm_work_id = '9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01';
INSERT INTO farm_work_land_plot (farm_work_id, land_plot_id)
VALUES ('9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01', 9005);

DELETE FROM farm_work_crop WHERE farm_work_id = '9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01';
INSERT INTO farm_work_crop (farm_work_id, crop_id)
VALUES ('9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01', 1001);

DELETE FROM farm_work_type WHERE farm_work_id = '9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01';
INSERT INTO farm_work_type (farm_work_id, work_type_id)
VALUES ('9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01', 4003);

-- 4) 派单：直接生效（ACCEPTED），派给农机手1（user_id=102 / 19833129318）
INSERT INTO work_dispatch (
  id, dispatch_no, farm_work_id, farm_work_name, plot_id, work_type,
  assignee_id, assignee_name, assignee_nick, deadline, status,
  dispatch_by, dispatch_time, accept_time, remark, unit_price
) VALUES (
  2132800000000000101,
  'DP-20261216-9A5C',
  '9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01',
  '冬小麦播种·斜角地',
  9005,
  4003,
  102,
  '19833129318',
  '农机手1',
  '2026-12-30 00:00:00',
  'ACCEPTED',
  '1',
  (now() AT TIME ZONE 'Asia/Shanghai'),
  (now() AT TIME ZONE 'Asia/Shanghai'),
  '不规则斜角地演示任务',
  20.00
)
ON CONFLICT (id) DO NOTHING;

-- 5) 认领记录（与派单配套，供助手/任务口径使用）
INSERT INTO agent_task_claim (id, farm_work_id, user_id, user_name, nick_name, receipt_no, status, create_time)
VALUES (
  2132800000000000102,
  '9c1f0a2e-4b6d-4f0a-9d2e-7a5b8c3e1f01',
  102,
  '19833129318',
  '农机手1',
  'DP-20261216-9A5C',
  'CLAIMED',
  (now() AT TIME ZONE 'Asia/Shanghai')
)
ON CONFLICT (id) DO NOTHING;
