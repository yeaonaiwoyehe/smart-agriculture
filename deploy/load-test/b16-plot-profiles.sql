-- Run after b16-plots.sql and database/geojson_import_code_ddl.sql in the disposable B-16 database.
BEGIN;

CREATE TABLE IF NOT EXISTS public.land_plot_demo_profile (
    land_plot_id bigint PRIMARY KEY REFERENCES public.land_plot(id) ON DELETE CASCADE,
    village      varchar(64) NOT NULL,
    crop         varchar(32) NOT NULL,
    grade        varchar(16) NOT NULL,
    price        numeric(10, 2) NOT NULL,
    status       varchar(16) NOT NULL
);

CREATE TEMP TABLE b16_profile_seed ON COMMIT DROP AS
WITH source AS (
    SELECT id, (id - 901600000)::int AS n
    FROM public.land_plot
    WHERE id BETWEEN 901600001 AND 901700000 AND create_by = '1' AND is_deleted = 0
      AND land_name = 'B16-' || (id - 901600000)
), specs AS (
    SELECT id, n,
           115.0 + (n % 250) * 0.007 AS x,
           38.2 + (n / 250) * 0.007 AS y,
           2.500 + ((n * 27611::bigint) % 50021) * 0.004 AS target_mu,
           (ARRAY['河东片区', '河西片区', '南滩片区', '北塬片区'])[1 + n % 4] AS district,
           (ARRAY['新桥试验村', '柳湾试验村', '青禾试验村', '田园试验村', '丰谷试验村',
                  '金穗试验村', '长丰试验村', '秀水试验村', '青垄试验村', '百亩试验村', '平畦试验村'])[1 + n % 11] AS village,
           (ARRAY['小麦', '玉米', '大豆', '花生', '谷子', '高粱', '红薯', '马铃薯', '油菜'])[1 + n % 9] AS crop,
           (ARRAY['一级', '二级', '三级', '四级', '五级'])[1 + (n / 2) % 5] AS grade,
           (40.00 + ((n * 27127::bigint) % 65537) * 0.01)::numeric(10, 2) AS price,
           (ARRAY['待作业', '作业中', '待复核', '已完成'])[1 + (n / 3) % 4] AS status
    FROM source
), dimensions AS (
    SELECT specs.*,
           sqrt(target_mu / (ST_Area(ST_MakeEnvelope(x, y, x + 0.001, y + 0.001, 4326)::geography) * 0.0015)) * 0.001 AS side,
           0.82 + (n % 9) * 0.04 AS aspect
    FROM specs
), preliminary AS (
    SELECT dimensions.*,
           ST_MakeEnvelope(x, y, x + side * aspect, y + side / aspect, 4326) AS outline
    FROM dimensions
)
SELECT id, 'B16-DK-' || lpad(n::text, 5, '0') AS code,
       '河北省石家庄市' || district || village || '第' || n || '号田' AS address,
       village, crop, grade, price, status,
       ST_MakeEnvelope(x, y, x + side * aspect,
           y + (side / aspect) * target_mu / (ST_Area(outline::geography) * 0.0015), 4326) AS geom
FROM preliminary;

UPDATE public.land_plot plot
SET address = seed.address, land_area = ST_Area(seed.geom::geography) * 0.0015,
    boundary = seed.geom, center_point = ST_Centroid(seed.geom)
FROM b16_profile_seed seed WHERE plot.id = seed.id;

UPDATE public.boundary box
SET left_down_longitude = floor(ST_XMin(seed.geom) * 1000000),
    left_down_latitude = floor(ST_YMin(seed.geom) * 1000000),
    right_top_longitude = ceil(ST_XMax(seed.geom) * 1000000),
    right_top_latitude = ceil(ST_YMax(seed.geom) * 1000000)
FROM b16_profile_seed seed WHERE box.land_plot_id = seed.id;

INSERT INTO public.land_plot_import_code (plot_code, land_plot_id, create_by)
SELECT code, id, '1' FROM b16_profile_seed
ON CONFLICT (land_plot_id) DO NOTHING;

INSERT INTO public.land_plot_demo_profile (land_plot_id, village, crop, grade, price, status)
SELECT id, village, crop, grade, price, status FROM b16_profile_seed
ON CONFLICT (land_plot_id) DO UPDATE
SET village = EXCLUDED.village, crop = EXCLUDED.crop, grade = EXCLUDED.grade,
    price = EXCLUDED.price, status = EXCLUDED.status;

COMMIT;
ANALYZE public.land_plot;
ANALYZE public.boundary;
ANALYZE public.land_plot_import_code;
ANALYZE public.land_plot_demo_profile;
