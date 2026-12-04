-- Only use in a disposable B-16 database after deploy/sql/pg.
-- Fill the test administrator's dataset to 50,000 active land plots.
BEGIN;
WITH needed AS (
  SELECT 50000 - count(*) AS quantity
  FROM land_plot WHERE is_deleted = 0 AND create_by = '1'
), previous AS (
  SELECT COALESCE(max(id) - 901600000, 0) AS last_number
  FROM land_plot WHERE id BETWEEN 901600001 AND 901700000
), shapes AS (
  SELECT 901600000 + n AS id, n,
         ST_MakeEnvelope(x, y, x + 0.0004, y + 0.0004, 4326) AS geom
  FROM needed
  CROSS JOIN previous
  CROSS JOIN LATERAL generate_series(last_number + 1, last_number + quantity) AS s(n)
  CROSS JOIN LATERAL (SELECT 115.0 + (n % 250) * 0.001 AS x,
                             38.2 + (n / 250) * 0.001 AS y) AS grid
), inserted AS (
  INSERT INTO land_plot
    (id, land_name, land_type, land_area, address, create_by, create_time, update_by, update_time, boundary, center_point)
  SELECT id, 'B16-' || n, '新增', ST_Area(geom::geography) / 666.6667,
         '河北省石家庄市', '1', CURRENT_TIMESTAMP, '1', CURRENT_TIMESTAMP, geom, ST_Centroid(geom)
  FROM shapes
  RETURNING id, boundary
)
INSERT INTO boundary (id, left_down_longitude, left_down_latitude,
                      right_top_longitude, right_top_latitude, land_plot_id, status)
SELECT id, floor(ST_XMin(boundary) * 1000000), floor(ST_YMin(boundary) * 1000000),
       ceil(ST_XMax(boundary) * 1000000), ceil(ST_YMax(boundary) * 1000000), id, 0
FROM inserted;
COMMIT;
ANALYZE land_plot;
ANALYZE boundary;
SELECT count(*) AS administrator_plots FROM land_plot WHERE is_deleted = 0 AND create_by = '1';
SELECT count(*) AS active_boundaries FROM boundary WHERE status = 0;
