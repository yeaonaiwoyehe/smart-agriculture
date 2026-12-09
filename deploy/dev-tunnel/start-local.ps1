<#
.SYNOPSIS
  AgriNav 本地一键启动：CMS 后端（jar，8088）+ CMS 前端（Vite，5180）。

.DESCRIPTION
  与 run-cms.bat / run-ui.bat 的区别：
    - 直接跑已经打好的 Agri-CMS-admin.jar，不再每次 mvn install，启动只要几十秒；
    - 一个窗口同时拉起前后端，日志分别写到 logs\cms-backend.log、logs\cms-ui.log；
    - 关窗口或按 Ctrl+C 会同时停掉两个服务。

  环境变量仍然读 deploy\dev-tunnel\dev-local.env（云端数据库地址与密码）。
  jar 不存在时会先执行一次 mvn package。

.PARAMETER Target
  all（默认）/ backend / frontend

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File deploy\dev-tunnel\start-local.ps1
  powershell -ExecutionPolicy Bypass -File deploy\dev-tunnel\start-local.ps1 -Target frontend
#>
param(
  [ValidateSet('all', 'backend', 'frontend')]
  [string]$Target = 'all'
)

$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$root = Split-Path -Parent (Split-Path -Parent $here)
$logDir = Join-Path $root 'logs'
$null = New-Item -ItemType Directory -Force -Path $logDir

function Test-Port([int]$Port) {
  return [bool](Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue)
}

function Wait-Port([int]$Port, [int]$Seconds) {
  for ($i = 0; $i -lt $Seconds; $i++) {
    if (Test-Port $Port) { return $true }
    Start-Sleep -Seconds 1
  }
  return $false
}

# ---------- 读取 dev-local.env ----------
$envFile = Join-Path $here 'dev-local.env'
if (-not (Test-Path $envFile)) {
  Write-Host "[ERROR] 找不到 $envFile" -ForegroundColor Red
  Write-Host "        请先把 dev-local.env.example 复制成 dev-local.env 并填好密码。" -ForegroundColor Yellow
  exit 1
}
Get-Content $envFile | ForEach-Object {
  if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
    Set-Item -Path "env:$($matches[1])" -Value $matches[2]
  }
}
# 上传目录：避免默认 D:\ruoyi\uploadPath 不存在
if (-not $env:AGRI_PROFILE) { $env:AGRI_PROFILE = Join-Path $root 'tmp\uploadPath' }
$null = New-Item -ItemType Directory -Force -Path $env:AGRI_PROFILE

$children = New-Object System.Collections.ArrayList
$started = @()

try {
  # ---------- 后端 ----------
  if ($Target -eq 'all' -or $Target -eq 'backend') {
    if (Test-Port 8088) {
      Write-Host '[跳过] 8088 已被占用，后端应该已经在跑了。' -ForegroundColor Yellow
    }
    else {
      $cms = Get-ChildItem (Join-Path $root 'AgriNav-CMS-dev-*') -Directory | Select-Object -First 1
      if (-not $cms) { throw '找不到 AgriNav-CMS-dev-* 目录' }
      $jar = Join-Path $cms.FullName 'Agri-CMS-admin\target\Agri-CMS-admin.jar'
      if (-not (Test-Path $jar)) {
        Write-Host "[构建] 未找到 jar，先执行 mvn package ..." -ForegroundColor Cyan
        Push-Location $cms.FullName
        & mvn -q package -DskipTests
        $mvnExit = $LASTEXITCODE
        Pop-Location
        if ($mvnExit -ne 0) { throw 'mvn package 失败' }
      }
      Write-Host '[启动] CMS 后端 (8088) ...' -ForegroundColor Cyan
      $javaArgs = @('-Dfile.encoding=UTF-8', '-Duser.timezone=Asia/Shanghai', '-jar', ('"' + $jar + '"'))
      $outLog = Join-Path $logDir 'cms-backend.log'
      $errLog = Join-Path $logDir 'cms-backend.err.log'
      $p = Start-Process -FilePath 'java' -ArgumentList $javaArgs -WorkingDirectory $cms.FullName -NoNewWindow -PassThru -RedirectStandardOutput $outLog -RedirectStandardError $errLog
      $null = $children.Add($p)
      $started += 'backend'
    }
  }

  # ---------- 前端 ----------
  if ($Target -eq 'all' -or $Target -eq 'frontend') {
    if (Test-Port 5180) {
      Write-Host '[跳过] 5180 已被占用，前端应该已经在跑了。' -ForegroundColor Yellow
    }
    else {
      $ui = Get-ChildItem (Join-Path $root 'AgriNav-CMS-dev-*\Agri-CMS-ui-v3') -Directory | Select-Object -First 1
      if (-not $ui) { throw '找不到 Agri-CMS-ui-v3 目录' }
      if (-not (Test-Path (Join-Path $ui.FullName 'node_modules'))) {
        Write-Host '[安装] 首次运行，正在 npm install ...' -ForegroundColor Cyan
        Push-Location $ui.FullName
        & npm install
        $npmExit = $LASTEXITCODE
        Pop-Location
        if ($npmExit -ne 0) { throw 'npm install 失败' }
      }
      Write-Host '[启动] CMS 前端 (5180) ...' -ForegroundColor Cyan
      $uiOut = Join-Path $logDir 'cms-ui.log'
      $uiErr = Join-Path $logDir 'cms-ui.err.log'
      $p = Start-Process -FilePath 'npm.cmd' -ArgumentList @('run', 'dev') -WorkingDirectory $ui.FullName -NoNewWindow -PassThru -RedirectStandardOutput $uiOut -RedirectStandardError $uiErr
      $null = $children.Add($p)
      $started += 'frontend'
    }
  }

  # ---------- 等待就绪 ----------
  if ($started -contains 'backend') {
    if (Wait-Port 8088 180) {
      Write-Host '  [OK] 后端已就绪  http://localhost:8088' -ForegroundColor Green
      Write-Host '       日志 logs\cms-backend.log' -ForegroundColor DarkGray
    }
    else {
      Write-Host '  [警告] 180 秒内 8088 未监听，请看 logs\cms-backend.log' -ForegroundColor Red
    }
  }
  if ($started -contains 'frontend') {
    if (Wait-Port 5180 120) {
      Write-Host '  [OK] 前端已就绪  http://localhost:5180' -ForegroundColor Green
      Write-Host '       日志 logs\cms-ui.log' -ForegroundColor DarkGray
    }
    else {
      Write-Host '  [警告] 120 秒内 5180 未监听，请看 logs\cms-ui.log' -ForegroundColor Red
    }
  }

  if ($started.Count -gt 0) {
    Write-Host ''
    Write-Host '浏览器打开 http://localhost:5180 ，账号 15888888888 / 密码 88888888' -ForegroundColor White
    Write-Host '按 Ctrl+C 或关闭本窗口即停止本次启动的服务。' -ForegroundColor DarkGray
    $children | Wait-Process
  }
}
finally {
  foreach ($p in $children) {
    if ($p -and -not $p.HasExited) {
      try { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue } catch { }
    }
  }
  # npm.cmd 会再派生 node，按端口兜底清理（只清本次启动过的端口）
  if ($started -contains 'backend') {
    Get-NetTCPConnection -State Listen -LocalPort 8088 -ErrorAction SilentlyContinue |
      ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
  }
  if ($started -contains 'frontend') {
    Get-NetTCPConnection -State Listen -LocalPort 5180 -ErrorAction SilentlyContinue |
      ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
  }
}
