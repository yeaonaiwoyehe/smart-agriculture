-- 行政村分组（VILLAGE）：用于地块台账按行政村筛选/统计。
-- 片区统一走 sys_dept（地块 dept_id -> 片区），不再使用 land_plot_group 的 REGION 分组。
-- 已有地块按地址归入对应行政村；未归组的新地块由后端按地址解析兜底。

INSERT INTO land_plot_group (group_type, group_code, group_name, create_by)
VALUES
  ('VILLAGE', '130130201001', '西郝庄村', '1'),
  ('VILLAGE', '130123102001', '北王庄村', '1')
ON CONFLICT (group_type, group_code) DO UPDATE SET group_name = EXCLUDED.group_name;

DELETE FROM land_plot_group_assignment
 WHERE group_type = 'VILLAGE' AND land_plot_id IN (9001, 9002, 9003, 9004, 9005);

INSERT INTO land_plot_group_assignment (land_plot_id, group_type, group_code, update_by)
VALUES
  (9001, 'VILLAGE', '130130201001', '1'),
  (9002, 'VILLAGE', '130130201001', '1'),
  (9003, 'VILLAGE', '130130201001', '1'),
  (9004, 'VILLAGE', '130123102001', '1'),
  (9005, 'VILLAGE', '130123102001', '1');
