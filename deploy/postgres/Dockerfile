# PostGIS + pgvector 二合一镜像
#
# 基座用 pgvector/pgvector:pg17（已内置 vector 扩展），再装 PostGIS。
# 服务器在国内，apt.postgresql.org 下载 PostGIS 依赖会卡住，这里统一换成阿里云源。
#
# 构建：docker build -t agrinav/postgres:pg17-postgis-pgvector deploy/postgres
FROM pgvector/pgvector:pg17

RUN set -eux; \
    # Debian 源换阿里云
    for f in /etc/apt/sources.list.d/debian.sources /etc/apt/sources.list; do \
      if [ -f "$f" ]; then \
        sed -i 's|http://deb.debian.org|https://mirrors.aliyun.com|g; s|http://security.debian.org|https://mirrors.aliyun.com|g' "$f"; \
      fi; \
    done; \
    # PGDG 源换阿里云
    for f in /etc/apt/sources.list.d/*.list; do \
      if [ -f "$f" ]; then \
        sed -i 's|http://apt.postgresql.org/pub/repos/apt|https://mirrors.aliyun.com/postgresql/repos/apt|g' "$f"; \
      fi; \
    done; \
    apt-get update; \
    apt-get install -y --no-install-recommends postgresql-17-postgis-3; \
    rm -rf /var/lib/apt/lists/*

# 校验两个扩展都在（构建期失败好过运行期找不到）
RUN test -f /usr/share/postgresql/17/extension/postgis.control \
 && test -f /usr/share/postgresql/17/extension/vector.control \
 && test -f /usr/lib/postgresql/17/lib/postgis-3.so \
 && test -f /usr/lib/postgresql/17/lib/vector.so
