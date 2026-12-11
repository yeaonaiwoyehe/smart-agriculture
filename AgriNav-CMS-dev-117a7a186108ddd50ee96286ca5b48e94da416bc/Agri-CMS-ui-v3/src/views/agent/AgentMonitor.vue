<template>
  <div class="page">
    <PageHeader
      title="Agent 运行监控"
      desc="智能体调用审计查看"
    >
      <template #actions>
        <el-button :icon="Download" :disabled="!list.length" @click="exportCsv">导出当前页</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="!canUseMonitor" type="warning" :closable="false" show-icon class="mt-3"
      title="当前账号无权访问 Agent 运行监控"
      description="该页面仅对管理员开放；请确认账号角色配置后重新登录。" />

    <div class="grid stat-grid">
      <StatCard label="审计记录总数" :value="totalText" unit="条" icon="DataLine"
        foot="筛选条件下的后端分页 total" />
      <StatCard label="当前页失败" :value="failedCount" unit="条" icon="Warning" tone="red"
        :foot="pageFoot" />
      <StatCard label="当前页待确认" :value="confirmCount" unit="条" icon="Tickets" tone="amber"
        :foot="pageFoot" />
      <StatCard label="当前页待补充参数" :value="paramsCount" unit="条" icon="Tickets" tone="amber"
        :foot="pageFoot" />
      <StatCard label="当前页已回复" :value="replyCount" unit="条" icon="CircleCheck"
        :foot="pageFoot" />
      <StatCard label="当前页平均耗时" :value="avgCostText" unit="ms" icon="Timer" tone="blue"
        foot="仅统计有耗时字段的记录" />
    </div>

    <div class="filter-bar mt-3">
      <el-input v-model="filters.userName" placeholder="用户账号" clearable style="width: 150px"
        :prefix-icon="Search" @keyup.enter="apply" />
      <el-input v-model="filters.intent" placeholder="意图" clearable style="width: 130px"
        @keyup.enter="apply" />
      <el-select v-model="filters.status" style="width: 140px" @change="apply">
        <el-option label="全部状态" value="" />
        <el-option label="已回复" value="REPLY" />
        <el-option label="待确认" value="NEED_CONFIRM" />
        <el-option label="待补充参数" value="NEED_PARAMS" />
        <el-option label="失败" value="FAILED" />
      </el-select>
      <el-select v-model="filters.side" style="width: 120px" @change="apply">
        <el-option label="全部端" value="" />
        <el-option label="农机端" value="ag" />
        <el-option label="管理端" value="ma" />
      </el-select>
      <el-date-picker v-model="filters.dateRange" type="datetimerange" value-format="YYYY-MM-DD HH:mm:ss"
        start-placeholder="开始时间" end-placeholder="结束时间" style="width: 330px" />
      <el-button type="primary" @click="apply">查询</el-button>
      <el-button @click="reset">重置</el-button>
    </div>

    <div v-if="error" class="state-block">
      <el-alert :type="error.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon
        :title="error.message" />
      <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
    </div>

    <PanelCard v-else title="审计记录" sub="按创建时间倒序 · 只读" flush>
      <div v-loading="loading">
        <el-table v-if="list.length" :data="list" size="small" style="width: 100%">
          <el-table-column label="时间" min-width="140">
            <template #default="{ row }"><span class="mono">{{ row.createTime || '—' }}</span></template>
          </el-table-column>
          <el-table-column prop="user" label="用户" min-width="100">
            <template #default="{ row }">{{ row.user || '—' }}</template>
          </el-table-column>
          <el-table-column label="端" width="86" align="center">
            <template #default="{ row }">{{ sideText(row.side) }}</template>
          </el-table-column>
          <el-table-column prop="intent" label="意图" min-width="110">
            <template #default="{ row }">{{ row.intent || '—' }}</template>
          </el-table-column>
          <el-table-column prop="question" label="用户问题" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">{{ row.question || '—' }}</template>
          </el-table-column>
          <el-table-column label="工具" min-width="120">
            <template #default="{ row }">{{ row.toolName || '—' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="110" align="center">
            <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
          </el-table-column>
          <el-table-column label="耗时" width="90" align="right">
            <template #default="{ row }"><span class="mono">{{ row.costMs ?? '—' }}{{ row.costMs === null ? '' : ' ms' }}</span></template>
          </el-table-column>
          <el-table-column label="回执号" min-width="120">
            <template #default="{ row }"><span class="mono">{{ row.receiptNo || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="80" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!loading" description="暂无审计记录" />
      </div>
      <div v-if="total !== null" class="panel-pager">
        <el-pagination v-model:current-page="page" v-model:page-size="size"
          :page-sizes="[10, 20, 50]" :total="total"
          layout="total, sizes, prev, pager, next" size="small"
          @current-change="load" @size-change="onSize" />
      </div>
    </PanelCard>

    <!-- 意图分布 + 需要关注的问题：把审计日志变成可读的质量视图 -->
    <div class="grid mt-3 agent-insight" v-if="canUseMonitor && list.length">
      <PanelCard title="意图分布" sub="当前页 · 按识别出的意图聚合">
        <div v-if="!intentStats.length" class="hint-line">当前页没有记录到意图（旧数据未落库）</div>
        <div v-else class="intent-list">
          <div v-for="item in intentStats" :key="item.intent" class="intent-row">
            <span class="intent-name">{{ item.intent }}</span>
            <span class="intent-bar"><i :style="{ width: (item.count / list.length) * 100 + '%' }" /></span>
            <span class="intent-count">{{ item.count }}</span>
          </div>
        </div>
      </PanelCard>

      <PanelCard title="需要关注" sub="失败 / 待补参数 / 未调用工具">
        <div v-if="!problemRows.length" class="hint-line">当前页没有异常记录</div>
        <div v-else class="problem-list">
          <div v-for="row in problemRows" :key="row.id" class="problem-row" @click="openDetail(row)">
            <span class="problem-time mono">{{ (row.createTime || '').slice(11, 16) }}</span>
            <span class="problem-q">{{ row.question || '（无问题）' }}</span>
            <span class="problem-why">{{ row.status === 'FAILED' ? '失败' : row.status === 'NEED_PARAMS' ? '缺参数' : '未调工具' }}</span>
          </div>
        </div>
      </PanelCard>
    </div>
    <!-- S14.53C-7B：非 admin 不挂载告警面板，避免子组件 onMounted 独立请求 /agent/alert 绕过页面门禁 -->
    <AgentAlertPanel v-if="canUseMonitor" />

    <el-drawer v-model="detailOpen" size="520px" title="审计记录详情">
      <div v-loading="detailLoading">
        <div v-if="detailError" class="state-block">
          <el-alert :type="detailError.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon
            :title="detailError.message" />
          <el-button v-if="detailError.kind !== 'forbidden'" size="small" @click="retryDetail">重新加载</el-button>
        </div>
        <template v-else-if="detail">
          <div class="detail-row"><span class="detail-label">时间</span><span class="mono">{{ detail.createTime || '—' }}</span></div>
          <div class="detail-row"><span class="detail-label">用户</span><span>{{ detail.user || '—' }}</span></div>
          <div class="detail-row"><span class="detail-label">端类型</span><span>{{ sideText(detail.side) }}</span></div>
          <div class="detail-row"><span class="detail-label">意图</span><span>{{ detail.intent || '—' }}</span></div>
          <div class="detail-row"><span class="detail-label">状态</span><StatusTag :status="detail.statusLabel" /></div>
          <div class="detail-row"><span class="detail-label">耗时</span><span class="mono">{{ detail.costMs ?? '—' }}{{ detail.costMs === null ? '' : ' ms' }}</span></div>
          <div class="detail-row"><span class="detail-label">回执号</span><span class="mono">{{ detail.receiptNo || '—' }}</span></div>
          <div class="detail-row"><span class="detail-label">工具</span><span>{{ detail.toolName || '—' }}</span></div>
          <div class="detail-block"><span class="detail-label">用户问题</span><div class="detail-text">{{ detail.question || '—' }}</div></div>
          <div class="detail-block"><span class="detail-label">工具参数</span><pre class="detail-pre">{{ detail.toolArguments || '—' }}</pre></div>
          <div class="detail-block"><span class="detail-label">工具结果</span><pre class="detail-pre">{{ detail.toolResult || '—' }}</pre></div>
          <div class="detail-block"><span class="detail-label">回复</span><div class="detail-text">{{ detail.reply || '—' }}</div></div>
          <div class="detail-block"><span class="detail-label">错误信息</span><div class="detail-text err-text">{{ detail.error || '—' }}</div></div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Download, Refresh, Search } from '@element-plus/icons-vue'
import { listAgentAuditLogs, getAgentAuditLogDetail } from '@/services/api'
import { isAdminUser } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AgentAlertPanel from '@/components/AgentAlertPanel.vue'

const loading = ref(false)
const error = ref(null)
const list = ref([])
const total = ref(null)
const page = ref(1)
const size = ref(10)

const filters = reactive({ userName: '', intent: '', status: '', side: '', dateRange: [] })

const detailOpen = ref(false)
const detailLoading = ref(false)
const detailError = ref(null)
const detail = ref(null)
const detailId = ref('')

// S14.53C-7B（FE-3）：Agent 运行监控（审计日志）属管理性质页面，仅正式 admin 可用；
// team_leader / finance / 未知角色 / 角色未加载一律 fail-closed，不发起 /agent/audit 请求。
// 注意：AgentAudit 后端当前无权限注解（BE-15），此为前端纵深防御，不等于后端安全修复。
const canUseMonitor = isAdminUser()

function toError(err) {
  if (err?.status === 403 || err?.code === 403) {
    return { kind: 'forbidden', message: '当前账号没有访问该模块的权限。' }
  }
  if (err?.raw || /连接异常/.test(err?.message || '')) {
    return { kind: 'network', message: '网络或服务异常，请稍后重试。' }
  }
  return { kind: 'error', message: err?.payload?.msg || err?.message || '加载失败，请稍后重试。' }
}

function sideText(side) {
  return { ag: '农机端', ma: '管理端' }[side] || side || '—'
}

function buildQuery() {
  const query = { pageNum: page.value, pageSize: size.value }
  if (filters.userName.trim()) query.userName = filters.userName.trim()
  if (filters.intent.trim()) query.intent = filters.intent.trim()
  if (filters.status) query.status = filters.status
  if (filters.side) query.side = filters.side
  if (Array.isArray(filters.dateRange) && filters.dateRange.length === 2) {
    query.beginTime = filters.dateRange[0]
    query.endTime = filters.dateRange[1]
  }
  return query
}

async function load() {
  if (!canUseMonitor) return
  loading.value = true
  error.value = null
  try {
    const res = await listAgentAuditLogs(buildQuery())
    list.value = res.list
    total.value = res.total
  } catch (err) {
    list.value = []
    total.value = null
    error.value = toError(err)
  } finally {
    loading.value = false
  }
}

function apply() {
  page.value = 1
  load()
}
function reset() {
  Object.assign(filters, { userName: '', intent: '', status: '', side: '', dateRange: [] })
  page.value = 1
  load()
}
function onSize() {
  page.value = 1
  load()
}

/* 以下统计仅针对当前加载页，不代表全量口径 */
const countByStatus = (status) => list.value.filter((row) => row.status === status).length
const failedCount = computed(() => countByStatus('FAILED'))
const confirmCount = computed(() => countByStatus('NEED_CONFIRM'))
const paramsCount = computed(() => countByStatus('NEED_PARAMS'))
const replyCount = computed(() => countByStatus('REPLY'))
const totalText = computed(() => (total.value === null ? '—' : String(total.value)))
const pageFoot = computed(() => (list.value.length ? `当前页 ${list.value.length} 条` : '当前页暂无记录'))
const avgCostText = computed(() => {
  const values = list.value
    .map((row) => row.costMs)
    .filter((value) => typeof value === 'number' && Number.isFinite(value))
  if (!values.length) return '—'
  return String(Math.round(values.reduce((sum, value) => sum + value, 0) / values.length))
})

/* ---- 意图分布（当前页）：让"哪些意图最常被调用"一眼可见 ---- */
const intentStats = computed(() => {
  const map = new Map()
  for (const row of list.value) {
    const key = row.intent || '未记录'
    map.set(key, (map.get(key) || 0) + 1)
  }
  return [...map.entries()]
    .map(([intent, count]) => ({ intent, count }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 6)
})

/* ---- 需要关注的问题：失败 / 模型没调工具 / 待补充参数 ---- */
const problemRows = computed(() =>
  list.value
    .filter((row) => row.status === 'FAILED' || row.status === 'NEED_PARAMS' || !row.toolName)
    .slice(0, 5)
)

/** 导出当前页为 CSV（带 BOM，Excel 打开不乱码） */
function exportCsv() {
  if (!list.value.length) return
  const header = ['时间', '用户', '端', '智能体意图', '用户问题', '工具', '状态', '耗时(ms)', '回执号']
  const lines = list.value.map((row) => [
    row.createTime || '',
    row.user || '',
    sideText(row.side),
    row.intent || '',
    (row.question || '').replace(/[\r\n]+/g, ' '),
    row.toolName || '',
    row.statusLabel || row.status || '',
    row.costMs === null || row.costMs === undefined ? '' : row.costMs,
    row.receiptNo || ''
  ])
  const escape = (v) => `"${String(v).replace(/"/g, '""')}"`
  const csv = [header.map(escape).join(','), ...lines.map((r) => r.map(escape).join(','))].join('\r\n')
  const blob = new Blob([`\uFEFF${csv}`], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `agent-audit-${new Date().toISOString().slice(0, 10)}.csv`
  a.click()
  URL.revokeObjectURL(url)
}
async function openDetail(row) {
  if (!canUseMonitor || !row?.id) return
  detailId.value = row.id
  detailOpen.value = true
  detail.value = null
  detailError.value = null
  detailLoading.value = true
  try {
    detail.value = await getAgentAuditLogDetail(row.id)
  } catch (err) {
    detailError.value = toError(err)
  } finally {
    detailLoading.value = false
  }
}
function retryDetail() {
  if (detailId.value) openDetail({ id: detailId.value })
}

onMounted(load)
</script>

<style scoped>
/* 意图分布 / 需要关注 */
.agent-insight {
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.1fr);
  align-items: start;
}
@media (max-width: 1200px) {
  .agent-insight { grid-template-columns: 1fr; }
}
.intent-list { display: flex; flex-direction: column; gap: 8px; }
.intent-row { display: flex; align-items: center; gap: 8px; font-size: 12px; }
.intent-name { width: 150px; color: var(--text-2); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.intent-bar { flex: 1; height: 6px; border-radius: 3px; background: var(--surface-2); overflow: hidden; }
.intent-bar i { display: block; height: 100%; background: var(--brand-600); border-radius: 3px; }
.intent-count { width: 26px; text-align: right; color: var(--text-1); font-variant-numeric: tabular-nums; }
.problem-list { display: flex; flex-direction: column; gap: 6px; }
.problem-row {
  display: flex; align-items: center; gap: 8px; padding: 6px 8px;
  border-radius: 7px; cursor: pointer; border: 1px solid transparent;
}
.problem-row:hover { background: #f7fbf9; border-color: var(--border); }
.problem-time { font-size: 11px; color: var(--text-3); }
.problem-q { flex: 1; font-size: 12px; color: var(--text-2); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.problem-why { font-size: 11px; color: #b45309; background: #fef3c7; border-radius: 5px; padding: 1px 6px; }
.stat-grid { grid-template-columns: repeat(auto-fit, minmax(168px, 1fr)); }
.filter-bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-bottom: 10px; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; margin: 8px 0; }
.panel-pager { padding: 6px 14px 10px; display: flex; justify-content: flex-end; }
.detail-row { display: flex; gap: 10px; padding: 8px 0; border-bottom: 1px dashed var(--border); font-size: 12.5px; }
.detail-block { padding: 8px 0; border-bottom: 1px dashed var(--border); }
.detail-label { flex: none; width: 84px; color: var(--text-2); font-size: 12px; }
.detail-text { margin-top: 4px; font-size: 12.5px; line-height: 1.7; word-break: break-word; }
.detail-pre { margin: 4px 0 0; padding: 8px 10px; background: var(--surface-2); border-radius: 8px; font-size: 11.5px; line-height: 1.6; white-space: pre-wrap; word-break: break-all; }
.err-text { color: #c53030; font-size: 11.5px; }
.mono { font-variant-numeric: tabular-nums; }
</style>
