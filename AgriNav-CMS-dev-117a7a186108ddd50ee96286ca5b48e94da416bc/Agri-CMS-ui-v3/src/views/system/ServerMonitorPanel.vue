<template>
  <div class="server-monitor">
    <el-alert class="mb-2" type="warning" :closable="false" show-icon title="服务器监控 · 只读 · 仅授权管理员可见"
      description="数据来源：GET /monitor/server（权限 monitor:server:list）与 GET /monitor/cache（权限 monitor:cache:list）。服务器内部信息仅供授权管理员查看，勿截图外传。本面板不提供缓存键浏览、缓存值查看与任何清理操作；手动刷新，无自动轮询。" />

    <!-- ==================== 服务器状态 ==================== -->
    <PanelCard title="服务器状态" :sub="serverSub" flush>
      <template #extra>
        <el-button size="small" :icon="Refresh" :loading="server.loading" @click="loadServer">刷新</el-button>
      </template>
      <div v-if="server.error" class="state-block pad">
        <el-alert :type="server.error.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon
          :title="server.error.kind === 'forbidden'
            ? '当前账号没有查看服务器监控的权限（monitor:server:list）'
            : server.error.message" />
        <el-button v-if="server.error.kind !== 'forbidden'" size="small" @click="loadServer">重新加载</el-button>
      </div>
      <div v-else v-loading="server.loading">
        <template v-if="server.data">
          <div class="metric-grid pad">
            <div class="metric-block">
              <p class="metric-title">CPU（{{ server.data.cpu?.cpuNum ?? '—' }} 逻辑核心）</p>
              <div class="bar-row">
                <span class="bar-label">系统</span>
                <el-progress class="bar" :percentage="barPct(cpuDirect(server.data.cpu?.sys))"
                  :stroke-width="10" :color="barColor" />
                <span class="bar-text">{{ fmtPct(cpuDirect(server.data.cpu?.sys)) }}</span>
              </div>
              <div class="bar-row">
                <span class="bar-label">用户</span>
                <el-progress class="bar" :percentage="barPct(cpuDirect(server.data.cpu?.used))"
                  :stroke-width="10" :color="barColor" />
                <span class="bar-text">{{ fmtPct(cpuDirect(server.data.cpu?.used)) }}</span>
              </div>
              <div class="bar-row">
                <span class="bar-label">等待</span>
                <el-progress class="bar" :percentage="barPct(cpuDirect(server.data.cpu?.wait))"
                  :stroke-width="10" :color="barColor" />
                <span class="bar-text">{{ fmtPct(cpuDirect(server.data.cpu?.wait)) }}</span>
              </div>
              <div class="bar-row">
                <span class="bar-label">空闲</span>
                <el-progress class="bar" :percentage="barPct(cpuDirect(server.data.cpu?.free))"
                  :stroke-width="10" :color="barColor" />
                <span class="bar-text">{{ fmtPct(cpuDirect(server.data.cpu?.free)) }}</span>
              </div>
              <p class="metric-foot">CPU 各项为后端约 1 秒采样窗口（OSHI 双次采样）内的使用率占比，已由后端换算为百分数；四项为采样窗口分项占比，不要求加总为 100%</p>
            </div>
            <div class="metric-block">
              <p class="metric-title">内存</p>
              <div class="bar-row">
                <span class="bar-label">已用</span>
                <el-progress class="bar" :percentage="barPct(pct(server.data.mem?.used, server.data.mem?.total))"
                  :stroke-width="10" :color="barColor" />
                <span class="bar-text">{{ fmtPct(pct(server.data.mem?.used, server.data.mem?.total)) }}</span>
              </div>
              <p class="metric-foot">
                总量 {{ formatBytes(server.data.mem?.total) }} · 已用 {{ formatBytes(server.data.mem?.used) }} · 剩余 {{ formatBytes(server.data.mem?.free) }}
              </p>
            </div>
            <div class="metric-block">
              <p class="metric-title">JVM 堆内存（Java {{ server.data.jvm?.version || '—' }}）</p>
              <div class="bar-row">
                <span class="bar-label">已用</span>
                <el-progress class="bar" :percentage="barPct(pct(jvmUsed, server.data.jvm?.max))"
                  :stroke-width="10" :color="barColor" />
                <span class="bar-text">{{ fmtPct(pct(jvmUsed, server.data.jvm?.max)) }}</span>
              </div>
              <p class="metric-foot">
                已用 {{ formatBytes(jvmUsed) }} · 已分配 {{ formatBytes(server.data.jvm?.total) }} · 空闲 {{ formatBytes(server.data.jvm?.free) }} · 最大 {{ formatBytes(server.data.jvm?.max) }}
              </p>
            </div>
            <div class="metric-block">
              <p class="metric-title">系统信息</p>
              <p class="kv"><span>操作系统</span><b>{{ server.data.sys?.osName || '—' }}（{{ server.data.sys?.osArch || '—' }}）</b></p>
              <p class="kv"><span>主机名 / IP</span><b class="mono">{{ server.data.sys?.computerName || '—' }} / {{ server.data.sys?.computerIp || '—' }}</b></p>
              <p class="kv"><span>部署目录</span><b class="mono">{{ server.data.sys?.userDir || '—' }}</b></p>
            </div>
          </div>
          <el-table v-if="server.data.sysFiles?.length" :data="server.data.sysFiles" size="small" style="width: 100%">
            <el-table-column prop="dirName" label="挂载点" min-width="110" show-overflow-tooltip />
            <el-table-column prop="sysTypeName" label="文件系统" min-width="100" show-overflow-tooltip />
            <el-table-column prop="total" label="总量" min-width="90" />
            <el-table-column prop="used" label="已用" min-width="90" />
            <el-table-column prop="free" label="剩余" min-width="90" />
            <el-table-column label="使用率" min-width="200">
              <template #default="{ row }">
                <div class="bar-row disk-bar">
                  <el-progress class="bar" :percentage="barPct(diskPct(row.usage))"
                    :stroke-width="10" :color="dangerColor" />
                  <span class="bar-text" :class="{ 'disk-danger': diskDanger(row.usage) }">{{ diskText(row.usage) }}</span>
                </div>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-else-if="!server.loading" description="后端未返回磁盘分区数据" />
        </template>
        <el-empty v-else-if="!server.loading" description="暂无服务器状态数据" />
      </div>
    </PanelCard>

    <!-- ==================== Redis 缓存概览 ==================== -->
    <PanelCard title="Redis 缓存概览" :sub="redisSub" flush class="mt-3">
      <template #extra>
        <el-button size="small" :icon="Refresh" :loading="redis.loading" @click="loadRedis">刷新</el-button>
      </template>
      <div v-if="redis.error" class="state-block pad">
        <el-alert :type="redis.error.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon
          :title="redis.error.kind === 'forbidden'
            ? '当前账号没有查看缓存监控的权限（monitor:cache:list）'
            : redis.error.message" />
        <el-button v-if="redis.error.kind !== 'forbidden'" size="small" @click="loadRedis">重新加载</el-button>
      </div>
      <div v-else v-loading="redis.loading">
        <div class="metric-grid pad">
          <div class="metric-block">
            <p class="metric-title">实例概览</p>
            <p class="kv"><span>Redis 版本</span><b class="mono">{{ redis.info?.redis_version || '—' }}</b></p>
            <p class="kv"><span>数据库键数量</span><b class="mono">{{ formatNum(redis.dbSize) }}</b></p>
            <p class="kv"><span>已用内存</span><b class="mono">{{ formatBytes(redis.info?.used_memory) }}</b></p>
          </div>
          <div class="metric-block wide">
            <p class="metric-title">命令调用统计 Top {{ topCommands.length }}（按调用次数降序）</p>
            <el-table v-if="topCommands.length" :data="topCommands" size="small">
              <el-table-column prop="name" label="命令" min-width="120" />
              <el-table-column label="调用次数" min-width="140">
                <template #default="{ row }"><span class="mono">{{ formatNum(row.calls) }}</span></template>
              </el-table-column>
            </el-table>
            <el-empty v-else-if="!redis.loading" description="后端未返回命令统计" />
          </div>
        </div>
        <div class="pad cache-names">
          <p class="metric-title">缓存分类（共 {{ cacheNames.length }} 类，不提供键浏览与值查看）</p>
          <p v-if="redis.namesError" class="names-error">{{ redis.namesError }}</p>
          <el-table v-else-if="cacheNames.length" :data="cacheNames" size="small">
            <el-table-column prop="cacheName" label="缓存前缀" min-width="180" show-overflow-tooltip />
            <el-table-column prop="remark" label="用途说明" min-width="160" />
          </el-table>
          <el-empty v-else-if="!redis.loading && !redis.namesError" description="暂无缓存分类数据" />
        </div>
      </div>
    </PanelCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getMonitorServer, getMonitorCache, getMonitorCacheGetNames } from '@/api/11-monitor.js'
import { classifyApiError } from '@/services/api'
import { isAdminUser } from '@/stores/permission'
import PanelCard from '@/components/PanelCard.vue'

/* S14.50B 服务器监控只读面板：复用 api/11-monitor.js 现有封装，不新增请求层。
 * S14.50F 响应解析修复：请求层 get() 在业务 code===200 时 resolve 完整 AjaxResult{code,msg,data}，
 * 不自动解包——面板必须自行取 res.data 数据层，并对结构异常明确报错（不得当空数据展示）。
 * /monitor/server AjaxResult.data = {cpu,mem,jvm,sys,sysFiles[]}：
 *   cpu 各项（sys/used/wait/free/total）后端 Cpu.java getter 已换算为百分数（field/total*100 保留 2 位），前端直接使用，不再除以 total；
 *   mem/jvm 单位为字节；sysFiles 容量字段后端已格式化字符串（如 "49.9 GB"），不得再按字节换算，usage 已是百分数。
 * /monitor/cache AjaxResult.data = {info(Redis info 全量键值), dbSize, commandStats[{name,value=calls}]}（CacheController.getInfo 已核实）；
 * /monitor/cache/getNames AjaxResult.data = 固定 7 类 SysCache[{cacheName,remark}] 数组（CacheController.cache 已核实）。
 * 空值约定：null/undefined/NaN/Infinity/非法字符串一律显示 —，只有真实数值 0 才显示 0。
 * 安全约束：不接 getKeys/getValue（会话凭证枚举/敏感值泄露），不接 DELETE 清缓存。
 * 刷新互斥：loading 期间重复点击直接忽略；服务器状态与 Redis 概览独立加载、独立报错，互不阻塞。
 * 超管门禁（S14.50B）：面板自身再做 isAdminUser() fail-closed 守卫（页签门禁之外的第二道），
 * 非超管不发起任何请求，直接展示权限提示。 */
const server = reactive({ loading: false, error: null, data: null })
const redis = reactive({ loading: false, error: null, info: null, dbSize: null, commands: [], names: [], namesError: '' })

const serverSub = computed(() => (server.loading ? '正在采集（后端 CPU 采样约需 1 秒）' : '来源 /monitor/server · 手动刷新'))
const redisSub = computed(() => (redis.loading ? '正在加载' : '来源 /monitor/cache · getNames · 手动刷新'))

async function loadServer() {
  if (server.loading) return
  if (!isAdminUser()) {
    server.error = { kind: 'forbidden', message: '服务器监控仅超级管理员可见' }
    return
  }
  server.loading = true
  server.error = null
  try {
    const res = await getMonitorServer()
    // 请求层已保证业务 code===200 才 resolve；此处只负责校验 AjaxResult.data 数据层结构
    const payload = res?.data
    if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
      throw new Error('服务器状态响应结构异常：缺少 data 数据层')
    }
    // 核心数据块缺失视为结构异常，明确报错而不是当成空数据展示
    for (const key of ['cpu', 'mem', 'jvm', 'sys']) {
      const block = payload[key]
      if (!block || typeof block !== 'object' || Array.isArray(block)) {
        throw new Error(`服务器状态响应结构异常：data.${key} 缺失或类型不符`)
      }
    }
    if (!Array.isArray(payload.sysFiles)) {
      throw new Error('服务器状态响应结构异常：data.sysFiles 缺失或不是数组')
    }
    server.data = payload
  } catch (err) {
    server.data = null
    server.error = classifyApiError(err, '服务器状态加载失败，请稍后重试。')
  } finally {
    server.loading = false
  }
}

async function loadRedis() {
  if (redis.loading) return
  if (!isAdminUser()) {
    redis.error = { kind: 'forbidden', message: 'Redis 缓存概览仅超级管理员可见' }
    return
  }
  redis.loading = true
  redis.error = null
  // 概览与缓存分类各自请求、各自容错：任一失败不隐藏另一部分（Promise.allSettled）
  const [cacheRes, namesRes] = await Promise.allSettled([
    getMonitorCache(),
    getMonitorCacheGetNames()
  ])
  if (cacheRes.status === 'fulfilled') {
    // /monitor/cache 结构已核实（CacheController.getInfo）：AjaxResult.data = {info, dbSize, commandStats}
    const payload = cacheRes.value?.data
    if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
      redis.info = null
      redis.dbSize = null
      redis.commands = []
      redis.error = { kind: 'structure', message: 'Redis 概览响应结构异常：缺少 data 数据层' }
    } else {
      redis.info = payload.info && typeof payload.info === 'object' ? payload.info : null
      // dbSize 缺失显示 —（null），不把缺失当作 0 个键
      redis.dbSize = payload.dbSize === null || payload.dbSize === undefined
        ? null
        : (Number.isFinite(Number(payload.dbSize)) ? Number(payload.dbSize) : null)
      redis.commands = Array.isArray(payload.commandStats)
        ? payload.commandStats
          .map((c) => ({ name: c?.name ?? '—', calls: Number(c?.value) }))
          .filter((c) => Number.isFinite(c.calls))
          .sort((a, b) => b.calls - a.calls)
          .slice(0, 10)
        : []
    }
  } else {
    redis.info = null
    redis.dbSize = null
    redis.commands = []
    redis.error = classifyApiError(cacheRes.reason, 'Redis 概览加载失败，请稍后重试。')
  }
  if (namesRes.status === 'fulfilled') {
    // getNames 结构已核实（CacheController.cache）：AjaxResult.data = SysCache 数组
    const payload = namesRes.value?.data
    if (Array.isArray(payload)) {
      redis.names = payload
      redis.namesError = ''
    } else {
      // 结构异常必须明确提示，不得静默显示“共 0 类”
      redis.names = []
      redis.namesError = '缓存分类响应结构异常：data 缺失或不是数组'
    }
  } else {
    redis.names = []
    // 缓存分类失败只降级提示，不影响概览展示
    redis.namesError = `缓存分类加载失败：${namesRes.reason?.message || '未知错误'}`
  }
  redis.loading = false
}

/* CPU：sys/used/wait/free 后端 Cpu.java getter 已换算为百分数（S14.50C 审计结论），前端直接使用，不再除以 total；
 * 非有限数值（缺失/NaN/Infinity）返回 null 显示 —，不编造 0% */
function cpuDirect(v) {
  const n = Number(v)
  return Number.isFinite(n) ? Math.min(100, Math.max(0, n)) : null
}
/* 内存/JVM：真实字节比例，除数非法或为 0 时返回 null（显示 —，不编造 0%） */
function ratio(part, total) {
  const p = Number(part)
  const t = Number(total)
  if (!Number.isFinite(p) || !Number.isFinite(t) || t <= 0) return null
  return Math.min(100, Math.max(0, (p / t) * 100))
}
const pct = (part, total) => ratio(part, total)
/* 磁盘 usage 后端已是百分数（0-100 数值），不得再当字节换算 */
function diskPct(usage) {
  const n = Number(usage)
  return Number.isFinite(n) ? Math.min(100, Math.max(0, n)) : null
}
const diskDanger = (usage) => {
  const n = diskPct(usage)
  return n !== null && n > 85
}
/* el-progress 需要确定数值：未知占比按 0 绘制，文本显示 — 区分 */
const barPct = (v) => (v === null ? 0 : v)
const barColor = (p) => (p > 85 ? '#c53030' : '#409eff')
const dangerColor = (p) => (p > 85 ? '#c53030' : '#409eff')
const fmtPct = (v) => (v === null ? '—' : `${v.toFixed(1)}%`)
const diskText = (usage) => {
  const n = diskPct(usage)
  return n === null ? '—' : `${n.toFixed(1)}%`
}
/* JVM 已用堆 = total - free（字节）；无效字段返回 null */
const jvmUsed = computed(() => {
  const total = Number(server.data?.jvm?.total)
  const free = Number(server.data?.jvm?.free)
  if (!Number.isFinite(total) || !Number.isFinite(free)) return null
  return Math.max(0, total - free)
})
const topCommands = computed(() => redis.commands)

/* 空值约定：null/undefined/空白字符串/NaN/Infinity/负数一律显示 —，只有真实数值 0 才显示 0 */
function formatBytes(value) {
  if (value === null || value === undefined) return '—'
  if (typeof value === 'string' && !value.trim()) return '—'
  const n = Number(value)
  if (!Number.isFinite(n) || n < 0) return '—'
  const units = ['B', 'KB', 'MB', 'GB', 'TB', 'PB']
  let size = n
  let i = 0
  while (size >= 1024 && i < units.length - 1) {
    size /= 1024
    i += 1
  }
  return `${size >= 100 || i === 0 ? Math.round(size) : size.toFixed(1)} ${units[i]}`
}
function formatNum(value) {
  if (value === null || value === undefined) return '—'
  if (typeof value === 'string' && !value.trim()) return '—'
  const n = Number(value)
  return Number.isFinite(n) ? n.toLocaleString('en-US') : '—'
}
const cacheNames = computed(() => redis.names)

onMounted(() => {
  loadServer()
  loadRedis()
})
defineExpose({
  reloadAll: () => {
    loadServer()
    loadRedis()
  }
})
</script>

<style scoped>
.metric-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px 24px; }
.metric-grid .wide { grid-column: 1 / -1; }
.metric-title { font-size: 12.5px; font-weight: 600; color: var(--text, #2d4538); margin-bottom: 8px; }
.metric-foot { font-size: 11px; color: var(--text-2, #6b7d73); margin-top: 4px; }
.bar-row { display: flex; align-items: center; gap: 8px; padding: 2px 0; }
.bar-label { width: 34px; flex: 0 0 auto; font-size: 12px; color: var(--text-2, #6b7d73); }
.bar { flex: 1 1 auto; }
.bar-text { width: 52px; flex: 0 0 auto; text-align: right; font-size: 11.5px; font-variant-numeric: tabular-nums; }
.disk-bar { min-width: 170px; }
.disk-danger { color: #c53030; font-weight: 600; }
.kv { display: flex; justify-content: space-between; gap: 12px; font-size: 12px; padding: 2px 0; }
.kv span { color: var(--text-2, #6b7d73); }
.kv b { font-weight: 600; text-align: right; word-break: break-all; }
.mono { font-variant-numeric: tabular-nums; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
.pad { padding: 12px 14px; }
.cache-names .names-error { font-size: 12px; color: #b7791f; margin-bottom: 6px; }
@media (max-width: 900px) { .metric-grid { grid-template-columns: 1fr; } }
</style>
