# PostGIS + pgvector 二合一镜像

## 为什么需要自建

业务表用 PostGIS 算面积，知识库向量用 pgvector 做 kNN，两者都要在同一个 PostgreSQL 里：

| 官方镜像 | PostGIS | pgvector |
| --- | --- | --- |
| `postgis/postgis:17-3.5` | ✅ | ❌ |
| `pgvector/pgvector:pg17` | ❌ | ✅ |

所以用 `pgvector/pgvector:pg17` 作基座，再从 apt 装 PostGIS。

## 为什么在 Dockerfile 里换阿里云源

服务器在国内，直连 `apt.postgresql.org` 下载 PostGIS 依赖（GDAL/GEOS/PROJ，约 300MB）
会卡在 `proj-data` 上，实测 20 分钟不结束；换成阿里云镜像后几十秒完成。

另外：`postgis/postgis` 系列的 Debian 11（bullseye）基座，PGDG 源已 **404 下线**，
所以不要再基于 `postgis/postgis:17-3.5` 去装 pgvector —— 那条路走不通。

## 构建

```bash
cd deploy/postgres
docker build -t agrinav/postgres:pg17-postgis-pgvector .
```

镜像内自带：

- `postgis.control` / `postgis-3.so`（3.7.x）
- `vector.control` / `vector.so`（1.x）

## 切换与升级

`docker-compose.yml` 中 `postgres` 服务的 `image` 指向该镜像。数据卷 `deploy_pg-data`
可直接复用（同为 PostgreSQL 17）。

首次启动后需要：

```sql
-- 1) 升级已存在的 PostGIS 扩展（数据卷里的旧版本是 3.5.2）
ALTER EXTENSION postgis UPDATE;

-- 2) Debian 11 → 13 会带来 glibc 变化，必须刷新 collation 并重建索引
ALTER DATABASE "AgriNav" REFRESH COLLATION VERSION;
REINDEX DATABASE "AgriNav";

-- 3) 安装向量扩展
CREATE EXTENSION IF NOT EXISTS vector;
```

> ⚠️ 从 Debian 11 基座切到 Debian 13 基座时，**不做第 2 步会出现 collation 版本不匹配警告**，
> 文本排序/索引可能与实际不一致。这一步不能省。

## 验证

```sql
SELECT postgis_version();                          -- 3.7 USE_GEOS=1 ...
SELECT extname, extversion FROM pg_extension
 WHERE extname IN ('postgis','vector');            -- postgis 3.7.0 / vector 1.x
SELECT count(*) FROM kb_chunk_vector;              -- 知识库向量条数
```
