# B-16 并发压测

使用真实 GPS 服务、CMS 和数据存储，在本机模拟 200 台 JT/T 808 终端。终端依次分批注册，在 3 分钟内保持连接，每台每 5 秒上报一次，共 7,200 条。压测同时查地块台账接口，检查当前账号可见地块总量为 50,000。以 GPS 服务报告的会话数验证在线数，以终端编号和定位时间逐条核对两套存储。

## 准备隔离环境

安装 Docker Compose 和 Node.js 22 或以上版本，准备 CMS 与 GPS 服务的 JAR。GPS JAR 应包含 `ESConfig` 的 Elasticsearch 8 兼容设置。容器配置共享逻辑 CPU 0–3，内存限制合计 4,090 MiB。确认 Docker 可使用这 4 个逻辑 CPU。

在工作目录外创建一个测试环境变量文件，定义 `B16_MYSQL`、`B16_PG`、`B16_REDIS`、`B16_TOKEN` 四个测试专用值，以及 `B16_CMS_JAR` 和 `B16_GPS_JAR` 两个 JAR 的绝对路径。容器端口绑定到本机回环地址。数据库初始脚本创建演示账号，整个环境用于本地测试。

从仓库根目录运行以下 PowerShell 命令，先启动数据库，再按文件名顺序导入基础 SQL 和压测数据。

```powershell
$testEnv = 'F:\CodexWork\work\agrinav-b16\.env'
$compose = @('--env-file', $testEnv, '-f', 'deploy/load-test/compose.yaml', '-p', 'agrinav-b16')
docker compose @compose up -d mysql postgres redis elasticsearch
```

等待 MySQL 和 PostgreSQL 就绪，再初始化空数据库。每个 SQL 文件的执行必须成功后才能继续。

```powershell
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$mysqlFiles = @(Get-ChildItem deploy/sql/mysql/*.sql | Sort-Object Name)
$mysqlFiles += Get-Item deploy/load-test/b16-devices.sql
foreach ($file in $mysqlFiles) {
    Get-Content -LiteralPath $file.FullName -Raw -Encoding utf8 |
        docker compose @compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --default-character-set=utf8mb4 -uroot ry-vue'
    if ($LASTEXITCODE -ne 0) { throw "MySQL 导入失败：$($file.Name)" }
}
$pgFiles = @(Get-ChildItem deploy/sql/pg/*.sql | Sort-Object Name)
$pgFiles += Get-Item deploy/load-test/b16-plots.sql
$pgFiles += Get-Item database/geojson_import_code_ddl.sql
$pgFiles += Get-Item deploy/load-test/b16-plot-profiles.sql
foreach ($file in $pgFiles) {
    Get-Content -LiteralPath $file.FullName -Raw -Encoding utf8 |
        docker compose @compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d AgriNav
    if ($LASTEXITCODE -ne 0) { throw "PostgreSQL 导入失败：$($file.Name)" }
}
docker compose @compose up -d cms gps
```

## 运行并核对

等 CMS 和 GPS 启动成功后，从本地 CMS 正常登录接口获取演示管理员 Token。运行每场测试时重新选一个未使用的 `--group`（0–9），以便按终端编号核对本轮数据。

```powershell
$login = Invoke-RestMethod -Method Post 'http://127.0.0.1:18016/login?phoneNumber=15888888888'
if ($login.code -ne 200 -or -not $login.token) { throw '测试账号登录失败' }
$env:B16_CMS_TOKEN = $login.token
$output = 'F:\CodexWork\outputs\agrinav-b16'
New-Item -ItemType Directory -Path $output -Force | Out-Null
node deploy/load-test/b16-jt808.mjs --devices 200 --seconds 180 --group 1 --plots-url 'http://127.0.0.1:18016/landPlot/ledger?current=1&size=8' |
    Set-Content -LiteralPath "$output\b16-group1.json" -Encoding utf8
if ($LASTEXITCODE -ne 0) { throw '压测未通过，查看输出 JSON' }
node deploy/load-test/b16-verify.mjs "$output\b16-group1.json" |
    Set-Content -LiteralPath "$output\b16-group1-persistence.json" -Encoding utf8
if ($LASTEXITCODE -ne 0) { throw '落库校验未通过，查看输出 JSON' }
```

冒烟测试可用 `--devices 5 --seconds 10 --group 0`。压测程序报告注册和定位应答时延、在线采样、地块接口时延以及错误。落库校验以 PostgreSQL `effective_point_buffer` 与 Elasticsearch `original_point` 为准。若异步落库仍在进行，可在写入完成后重跑校验。测试期间提交后台作业可能清理有效定位缓冲，影响逐条比较。

## 核对地块管理页

将 Web 管理端的 API 指向隔离 CMS。在压测期间查询 `http://127.0.0.1:18116/device/option`，按本轮终端编号前缀 `990016` 加组号统计在线数。达到 200 台后打开「地块管理」，记录首屏、第二页、最后一页和搜索结果。搜索测试名称 `B16-40000`，确认返回该地块。打开浏览器的网络面板，记录台账接口的 `current`、返回条数和 `total`。检查翻页和搜索期间 GPS 服务仍报告 200 台在线。

测试后可执行 `docker compose @compose stop` 停止隔离容器并保留数据。
