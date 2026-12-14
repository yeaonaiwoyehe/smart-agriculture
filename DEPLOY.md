# **田野通**——农机作业管控智能体与管理平台部署说明

> 适用范围：本仓库全部服务（Web 管理端、业务后端、GPS 网关、Android 端）
> 线上地址：<https://agri-smart.site>
> 部署形态：单台 4 核 4G 云服务器 + Docker Compose 编排
> 数据库：**PostgreSQL 数据库**（PostGIS 空间计算 + pgvector 向量检索）

## 一、项目组成

| 模块 | 目录 | 技术栈 | 说明 |
|---|---|---|---|
| 后端服务 | `AgriNav-CMS-dev-*/` | Spring Boot 3.2.6 / Java 17 / MyBatis-Plus / RuoYi 3.8.8 | 业务接口、登录鉴权、面积核算、智能体 |
| 管理端 Web | `AgriNav-CMS-dev-*/Agri-CMS-ui-v3/` | Vue 3 + Vite 5 + Element Plus + Pinia | 后台管理页面 |
| 移动端 App | `AgriNav-UniApp/` | uni-app（Vue 3 + TypeScript + Vite） | 农机手端，运行于 Android |
| GPS 接入服务 | `AgriNav-GPS-dev-*/` | Spring Boot + JT808 | 车载终端定位接入（可选启动） |
| 部署编排 | `deploy/` | Docker Compose | 服务器一键部署，含 nginx / 数据库 / 初始化脚本 |

系统采用 **PostgreSQL 单库**架构：若依系统表与农业业务表统一存放在 `AgriNav` 库中，不再使用 MySQL。

## 二、环境要求

| 软件 | 版本要求 | 用途 |
|---|---|---|
| JDK | 17 及以上 | 编译后端（运行镜像使用 JDK 21） |
| Maven | 3.8 及以上 | 后端依赖管理与打包 |
| Node.js | 18 及以上（推荐 20/22 LTS） | 管理端与 App 端构建 |
| HBuilderX | 4.x | App 端真机运行与打包 |
| PostgreSQL | 17 + PostGIS + pgvector | 业务库（可用镜像 `agrinav/postgres:pg17-postgis-pgvector`） |
| Redis | 7 | 登录态与缓存 |
| Elasticsearch | 8.17 | 检索与知识库 |
| Docker / Docker Compose | 24+ / v2 | 服务器部署 |
| 高德地图 Key | Web 端 JS API + Android 端 | 地图与地块展示 |

说明：移动端与管理端默认直连云端后端，**本地开发不强制启动后端**；需要调试接口时再按第五节启动本地后端。

## 三、依赖安装

### 1. 后端

```bash
cd AgriNav-CMS-dev-117a7a186108ddd50ee96286ca5b48e94da416bc
mvn clean package -DskipTests
```

产物：`Agri-CMS-admin/target/Agri-CMS-admin.jar`。

### 2. 管理端 Web

```bash
cd AgriNav-CMS-dev-117a7a186108ddd50ee96286ca5b48e94da416bc/Agri-CMS-ui-v3
npm install
```

### 3. 移动端 App

```bash
cd AgriNav-UniApp
npm install
```

### 4. HBuilderX

导入 `AgriNav-UniApp` 目录，首次运行到手机时按提示安装「真机运行」插件；App 需要定位、相机、麦克风权限。

## 四、数据库初始化

1. 创建数据库并启用扩展（PostGIS 用于地块边界，pgvector 用于知识库向量检索）：

```sql
CREATE DATABASE "AgriNav";
\c "AgriNav"
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS vector;
```

2. 按编号顺序执行 `deploy/sql/pg/` 下的脚本（01 → 20），脚本包含建表、权限菜单、演示数据与业务修复：

```bash
for f in sql/pg/*.sql; do
  psql -U postgres -d AgriNav -v ON_ERROR_STOP=1 -f "$f"
done
```

> `deploy/sql/mysql/` 为历史上的若依 MySQL 脚本，单库改造后**不再执行**，仅作回滚参考。

3. 初始化完成后核对关键表：

```sql
SELECT 'land_plot' AS t, count(*) FROM land_plot
UNION ALL SELECT 'trajectory_info', count(*) FROM trajectory_info
UNION ALL SELECT 'pricing_rule', count(*) FROM pricing_rule;
```

## 五、启动后端

### 1. 环境变量

后端默认使用 `dev` 配置（`application.yml` 中 `spring.profiles.active: dev`），连接信息通过环境变量注入：

| 变量 | 本地默认值 | 说明 |
|---|---|---|
| `PG_HOST` / `PG_PORT` | `localhost` / `5432` | PostgreSQL 地址 |
| `PG_DB` / `PG_USER` / `PG_PASSWORD` | `AgriNav` / `postgres` / `agrinav` | 数据库账号 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | `localhost` / `6379` / 空 | Redis 连接 |
| `ES_HOST` / `ES_PORT` | `localhost` / `9200` | Elasticsearch 连接 |
| `DEEPSEEK_API_KEY` 等 | 空 | 智能体大模型，缺省时相关问答降级 |
| `ALIYUN_NLS_*` | 空 | 语音识别，缺省时语音输入不可用 |
| `TOKEN_SECRET` | 无 | 登录令牌签名密钥，生产必须设置 |

### 2. 启动

```bash
# 方式一：源码启动
mvn -pl Agri-CMS-admin -am spring-boot:run

# 方式二：JAR 启动
java -jar Agri-CMS-admin/target/Agri-CMS-admin.jar
```

启动成功后接口地址为 `http://localhost:8088`，用管理端账号可直接调用登录接口验证。

## 六、启动管理端 Web

1. 配置接口地址（`Agri-CMS-ui-v3/.env.development`）：

```
VITE_APP_BASE_API = /prod-api
VITE_APP_API_TARGET = https://agri-smart.site
```

- 指向云端后端时用 `https` 域名 + `/prod-api` 前缀，由 Nginx 反向代理，不要改成 IP + http（服务器已强制 HTTPS）。
- 指向本地后端时改为 `VITE_APP_API_TARGET = http://localhost:8088`，前缀仍为 `/dev-api`。

2. 启动与构建：

```bash
npm run dev      # 开发模式，http://localhost:5180
npm run build    # 生产构建，产物在 dist/
```

高德地图 Key 已内置在入库的 `.env.development` 中，一般无需修改。

## 七、启动移动端 App

1. 配置接口地址（`AgriNav-UniApp/.env.development`）：

```
VITE_API_BASE_URL = https://agri-smart.site/prod-api
VITE_USE_MOCK = false
```

2. 运行方式：

- **真机运行（推荐）**：HBuilderX 打开项目 → 运行 → 运行到手机或模拟器（USB 调试），需授予定位、相机、麦克风权限。
- **H5 预览**：`npm run dev:h5`，浏览器访问 `http://localhost:3000`（地图与定位能力弱于真机）。

3. 正式打包：

```bash
npm run build:app
```

构建后在 HBuilderX 中「发行 → 原生 App 云打包」生成 APK，Android 包名为 `com.agri.farm`，需使用与包名、签名匹配的高德 Android Key。

## 八、服务器部署（已部署）

线上地址：`https://agri-smart.site`（80 端口全部 301 跳转 HTTPS）。

### 1. 容器拓扑

| 容器 | 端口 | 说明 |
|---|---|---|
| `agrinav-nginx` | 80 / 443 | 前端静态托管 + 反向代理（唯一 Web 入口） |
| `agrinav-cms` | 8088（内网） | 后端服务 |
| `agrinav-postgres` | 5432 | PostgreSQL + PostGIS |
| `agrinav-redis` | 6379 | 缓存与登录态 |
| `agrinav-es` | 9200 | Elasticsearch |
| `agrinav-gps` | 7100 TCP/UDP | JT808 终端接入（可选） |

Nginx 路由规则：`/prod-api/` → `cms:8088`，`/profile/` → 上传文件，`/media/` → GPS 媒体，其余为前端单页应用。

### 2. 环境变量

```bash
cd /root/deploy
cp .env.example .env
vi .env
```

必填项：`PUBLIC_BASE_URL`（`https://agri-smart.site`，结尾不带斜杠）、`PG_PASSWORD`、`REDIS_PASSWORD`、`TOKEN_SECRET`（≥32 位随机串）、`DEEPSEEK_API_KEY`、阿里云语音相关 Key。

### 3. 构建与上传

本地执行一键构建（打包后端 JAR、构建前端 dist 并归集到 `deploy/`）：

```powershell
powershell -ExecutionPolicy Bypass -File deploy\build-all.ps1
```

上传到服务器：

```powershell
scp -r deploy root@82.156.224.217:/root/
```

### 4. 启动与更新

```bash
cd /root/deploy
docker compose up -d --build          # 首次全量启动
docker compose ps                     # 等待全部 healthy

# 仅更新后端
docker compose up -d --build cms
```

数据库初始化在容器 healthy 后执行（详见第四节，服务器上通过容器执行）：

```bash
docker exec -i agrinav-postgres psql -U postgres -d AgriNav -v ON_ERROR_STOP=1 < sql/pg/01_postgis_ddl.sql
# 其余脚本按编号依次执行
```

### 5. 升级与回滚

- 升级前备份：`cp app.jar app.jar.bak-$(date +%Y%m%d%H%M)`
- 替换 `deploy/cms/app.jar` 后执行 `docker compose up -d --build cms`
- 回滚：还原备份的 jar，重复上述命令
- 查看日志：`docker compose logs -f cms`

## 九、验证清单

- [ ] 管理端登录成功，地块、农机、轨迹、结算页面数据正常
- [ ] App 用农机手账号登录，首页显示派单任务
- [ ] 接单 → 开工 → 轨迹点与核算面积实时刷新
- [ ] 结束作业后，作业记录显示核算面积与作业金额
- [ ] 智能体可查询任务、确认开工、语音输入、查询地块边界
- [ ] 异常上报可提交并生成工单
- [ ] 结算中心显示待结算金额与明细
- [ ] 地图无裂图，图片地址无 `127.0.0.1` 残留

