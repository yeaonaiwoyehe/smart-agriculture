-- ============================================================================
-- 第一步：生成测试地块（4 块）
--
-- 坐标：藁城区廉州镇（3 块，城东片区 dept=201）、正定县新城铺镇（1 块，河东片区 dept=204）
-- 坐标系：WGS84 / EPSG:4326
-- id 使用 9001~9004，便于后续造任务时直接引用（不影响 App 端雪花 ID）
-- 面积由 PostGIS 按 WGS84 椭球计算：ST_Area(boundary::geography) / 666.6667 → 亩
--
-- 归属说明：
--   9001~9003 create_by='100'（田野通0001 / 13900000001，农机手，数据权限"仅本人"）
--   9004      create_by='1'  （陈有福 / 15888888888，超级管理员，可见全部）
--
-- 幂等：ON CONFLICT (id) DO NOTHING，可重复执行
-- 执行：psql -h <host> -p 5432 -U postgres -d AgriNav -f seed_plots_step1.sql
-- ============================================================================

BEGIN;

INSERT INTO public.land_plot (
    id, land_name, land_type, land_area, is_deleted, address,
    create_by, create_time, update_by, update_time,
    image, measurement_method, boundary, center_point,
    owner_name, owner_phone, dept_id
)
SELECT
    v.id,
    v.land_name,
    v.land_type,
    round((ST_Area(v.geom::geography) / 666.6667)::numeric, 2)::real AS land_area,
    0,
    v.address,
    v.create_by,
    now(),
    v.create_by,
    now(),
    NULL,
    v.method,
    v.geom,
    ST_Centroid(v.geom),
    v.owner_name,
    v.owner_phone,
    v.dept_id
FROM (VALUES
    -- 1. 藁城区廉州镇东街村，约 428 亩（矩形）
    (9001::bigint, '廉州镇东一号田', '新增',
     '河北省石家庄市藁城区廉州镇东街村', '100', '人工测绘', '张建国', '13800001001', 201::bigint,
     ST_GeomFromText('POLYGON((114.8460 38.0200, 114.8530 38.0200, 114.8530 38.0242, 114.8460 38.0242, 114.8460 38.0200))', 4326)),

    -- 2. 藁城区廉州镇郭庄村，约 400 亩（五边形，模拟不规则地块）
    (9002::bigint, '廉州镇东二号田', '新增',
     '河北省石家庄市藁城区廉州镇郭庄村', '100', 'GPS轨迹测绘', '李茂才', '13800001002', 201::bigint,
     ST_GeomFromText('POLYGON((114.8540 38.0200, 114.8610 38.0200, 114.8610 38.0238, 114.8575 38.0246, 114.8540 38.0238, 114.8540 38.0200))', 4326)),

    -- 3. 藁城区兴安镇贾村，约 350 亩（矩形，纵向）
    (9003::bigint, '兴安镇合作农田A', '新增',
     '河北省石家庄市藁城区兴安镇贾村', '100', '人工测绘', '王秀兰', '13800001003', 201::bigint,
     ST_GeomFromText('POLYGON((114.8460 38.0252, 114.8522 38.0252, 114.8522 38.0292, 114.8460 38.0292, 114.8460 38.0252))', 4326)),

    -- 4. 正定县新城铺镇北王庄村，约 458 亩（管理员名下，河东片区）
    (9004::bigint, '新城铺镇北田', '新增',
     '河北省石家庄市正定县新城铺镇北王庄村', '1', '人工测绘', '赵满仓', '13800001004', 204::bigint,
     ST_GeomFromText('POLYGON((114.5660 38.1400, 114.5732 38.1400, 114.5732 38.1446, 114.5660 38.1446, 114.5660 38.1400))', 4326))
) AS v(id, land_name, land_type, address, create_by, method, owner_name, owner_phone, dept_id, geom)
ON CONFLICT (id) DO NOTHING;

COMMIT;

-- ============================================================================
-- 验证：应看到 4 行，area_mu 与 calc_mu 一致，srid=4326，type=POLYGON
-- ============================================================================
SELECT
    id,
    land_name,
    round(land_area::numeric, 2)                          AS area_mu,
    round((ST_Area(boundary::geography) / 666.6667)::numeric, 2) AS calc_mu,
    ST_GeometryType(boundary)                             AS geom_type,
    ST_SRID(boundary)                                     AS srid,
    ST_NPoints(boundary)                                  AS points,
    dept_id,
    create_by,
    owner_name,
    round(ST_X(center_point)::numeric, 5)                 AS lon,
    round(ST_Y(center_point)::numeric, 5)                 AS lat
FROM public.land_plot
ORDER BY id;
