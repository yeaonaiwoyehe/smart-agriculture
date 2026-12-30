<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="统计报表"
      desc="作业与结算数据统计"
    >
      <template #actions>
        <div class="seg">
          <button v-for="t in timeOptions" :key="t.value" :class="{ active: !filters.range && timeDim === t.value }" @click="selectPreset(t.value)">{{ t.label }}</button>
        </div>
        <el-button :icon="MagicStick" @click="openAiAnalysis">AI 分析</el-button>
        <el-button v-if="canLoadReport" type="primary" :icon="Download" :disabled="loading || !report.hasData" @click="exportCsv">导出报表</el-button>
      </template>
    </PageHeader>

    <!-- 角色数据范围提示 -->
    <el-alert v-if="!canLoadReport" title="当前角色数据范围受限，统计报表暂不可用" type="info" :closable="false" show-icon class="mt-3"
      description="统计报表仅面向管理员、片区负责人与财务开放。" />
    <el-alert v-else-if="tlUser" title="已按片区数据范围展示报表" type="info" :closable="false" show-icon class="mt-3"
      description="报表仅统计所属片区的作业、派单与结算数据。" />

    <el-alert v-if="canLoadReport && reportError" :title="reportError" type="error" :closable="false" show-icon class="mt-3">
      <el-button v-if="canRetry" link type="primary" @click="load">重试</el-button>
    </el-alert>
    <el-alert v-else-if="canLoadReport && report.source === 'demo'" title="当前显示演示数据" type="info" :closable="false" show-icon class="mt-3" />
    <el-alert v-else-if="canLoadReport && report.scope && !report.hasData" title="所选区间暂无可见作业、派单或结算记录" type="info" :closable="false" show-icon class="mt-3" />

    <div class="grid cols-6" v-if="canLoadReport">
      <StatCard label="累计作业面积" :value="kpi.totalArea == null ? '—' : num(kpi.totalArea)" unit="亩" icon="MapLocation" foot="核算后有效面积" />
      <StatCard label="平均效率" :value="metric(kpi.avgEfficiency)" unit="亩/小时" icon="TrendCharts" foot="有效面积 ÷ 可用作业时长" />
      <StatCard label="异常率" :value="metric(kpi.abnormalRate)" unit="%" icon="Warning" tone="red" :foot="anomalyCoverage" />
      <StatCard label="复核率" :value="metric(kpi.reviewRate)" unit="%" icon="Tickets" tone="amber" foot="有复核申请的作业单占比" />
      <StatCard label="结算金额" :value="metric(kpi.settleAmount)" unit="万元" icon="Wallet" tone="violet" foot="已生成结算单金额" />
      <StatCard label="任务完成率" :value="metric(kpi.taskCompletion)" unit="%" icon="CircleCheck" tone="blue" foot="截至区间末，已完成 ÷ 未取消派单" />
    </div>

    <div class="filter-bar mt-3" v-if="canLoadReport">
      <el-select v-model="filters.district" filterable clearable placeholder="全部片区" aria-label="片区" style="width: 150px">
        <el-option v-for="option in availableOptions('districts', filters.district)" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="filters.workType" filterable clearable placeholder="全部作业类型" aria-label="作业类型" style="width: 150px">
        <el-option v-for="option in availableOptions('workTypes', filters.workType)" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="filters.operator" filterable clearable placeholder="全部机手" aria-label="机手" style="width: 150px">
        <el-option v-for="option in availableOptions('operators', filters.operator)" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-date-picker v-model="filters.range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 250px" />
      <el-select v-model="filters.dimension" style="width: 118px">
        <el-option label="片区" value="片区" />
        <el-option label="农机" value="农机" />
        <el-option label="机手" value="机手" />
      </el-select>
      <span class="filter-hint grow">{{ report.scope || '统计区间待加载' }}</span>
      <el-button @click="resetFilters">重置</el-button>
    </div>

    <div class="grid cols-2" v-if="canLoadReport">
      <PanelCard title="月度作业面积与结算金额" :sub="trendCutoff">
        <ChartPanel :option="comboOption" :height="240" />
      </PanelCard>
      <PanelCard title="片区派单完成率与平均效率" sub="已完成派单占比与每小时有效面积">
        <ChartPanel :option="districtOption" :height="240" />
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3" v-if="canLoadReport">
      <PanelCard title="农机效率排行" :sub="machineSummary">
        <div v-if="machines.length" class="machine-list">
          <div v-for="(m, i) in machines" :key="i" class="machine-row">
            <span class="machine-rank">{{ m.eff == null ? '—' : i + 1 }}</span>
            <div class="machine-info">
              <div class="machine-name">{{ m.name }}</div>
              <div class="machine-meta">{{ m.measured }} / {{ m.tasks }} 单可核算<template v-if="m.eff != null"> · {{ m.area }} 亩 · {{ formatHours(m.hours) }}</template></div>
            </div>
            <div class="machine-rate">
              <template v-if="m.eff != null">
                <b>{{ m.eff }}</b> 亩/小时
                <div class="eff-track"><span :style="{ width: (machines[0].eff ? m.eff / machines[0].eff * 100 : 0) + '%' }" /></div>
              </template>
              <span v-else>暂无核算数据</span>
            </div>
          </div>
        </div>
        <el-empty v-else-if="!loading && !reportError" description="暂无可关联到农机的核算数据" :image-size="76" />
      </PanelCard>
      <PanelCard title="异常类型分布" sub="确认类与疑似类事件数（按事件计数，非作业单数）">
        <ChartPanel :option="pieOption" :height="252" />
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3" v-if="canLoadReport">
      <PanelCard title="机手工作量排行" :sub="`共 ${visibleOperators.length} 人 · ${activeOperators} 人有作业记录 · 跨片区作业合并统计`" flush>
        <el-table :data="pagedOperators" size="small" style="width: 100%" :default-sort="{ prop: 'area', order: 'descending' }" @sort-change="onOpSort">
        <el-table-column prop="name" label="机手" min-width="100">
          <template #default="{ row }"><span class="cell-main">{{ row.name }}</span></template>
        </el-table-column>
        <el-table-column prop="district" label="片区" min-width="86">
          <template #default="{ row }">
            <div v-for="part in (row.district || '—').split('、')" :key="part">{{ part }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="area" label="作业面积（亩）" min-width="130" sortable="custom" align="right" />
        <el-table-column prop="tasks" label="任务数" width="82" sortable="custom" align="right" />
        <el-table-column prop="rate" label="无确认异常占比" width="150" sortable="custom" align="right">
          <template #default="{ row }">
            <div v-if="row.rate != null" class="rate-cell">
              <span class="bar-track"><span class="bar-fill" :style="{ width: row.rate + '%' }" /></span>
              <span class="num">{{ row.rate }}%</span>
            </div>
            <span v-else>—</span>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="sortedOperators.length > opPageSize" class="panel-pager">
        <el-pagination v-model:current-page="opPage" :page-size="opPageSize" :total="sortedOperators.length" layout="total, prev, pager, next" size="small" />
      </div>
      </PanelCard>
      <PanelCard title="近期作业趋势" :sub="trendCutoff">
        <ChartPanel :option="trend7Option" :height="320" />
      </PanelCard>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useAppStore } from '@/stores/app'
import { Download, MagicStick } from '@element-plus/icons-vue'
import { getReport, classifyApiError } from '@/services/api'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import ChartPanel from '@/components/ChartPanel.vue'

const store = useAppStore()
const loading = ref(false)

/* 报表数据范围标志（与 api.js getReport 门禁口径一致，双层防御）。
 * admin：全部报表；team_leader：仅主报表（后端按片区手机号过滤）。
 * finance：主报表（后端按全量返回，与结算/单价口径一致）。
 * 其余未识别角色：不加载，fail-closed。 */
const adminAll = computed(() => isAdminUser())
const financeUser = computed(() => isFinance())
const tlUser = computed(() => !adminAll.value && isTeamLeader())
const canLoadReport = computed(() => adminAll.value || tlUser.value || financeUser.value)
const emptyReport = () => ({ kpi: {}, trend7: {}, trend6m: {}, district: [], machineEff: [], operator: [], anomalyRate: [], warnings: [] })
const report = ref(emptyReport())
const reportError = ref('')
const canRetry = ref(false)
let loadId = 0
const metric = (value) => value ?? '—'
const anomalyCoverage = computed(() => {
  const r = report.value
  if (!(r.trajectoryCount > 0)) return '已判定作业中有异常的占比'
  const parts = [`已判定 ${r.anomalyChecked} / ${r.trajectoryCount} 张`]
  if (r.anomalyAbnormal != null) parts.push(`确认类异常 ${r.anomalyAbnormal} 张`)
  if (r.anomalySuspected != null) parts.push(`疑似 ${r.anomalySuspected} 张仅提示`)
  return parts.join(' · ')
})
const trendCutoff = computed(() => report.value.endDate ? `截至 ${report.value.endDate}` : '')
const kpi = computed(() => report.value.kpi || {})
const timeDim = ref('month')
const timeOptions = [
  { value: 'week', label: '近 7 天' },
  { value: 'month', label: '本月' },
  { value: 'quarter', label: '本季度' }
]
const filters = reactive({ district: '', workType: '', operator: '', range: null, dimension: '片区' })
const filterOptions = ref({ districts: [], workTypes: [], operators: [] })
const previousLabels = new Map()

function availableOptions(key, selected) {
  const options = filterOptions.value[key] || []
  if (!selected || options.some((option) => option.value === selected)) return options
  return [...options, { value: selected, label: previousLabels.get(key + ':' + selected) || '当前区间无匹配记录' }]
}
const opPage = ref(1)
const opPageSize = 8
const opSort = reactive({ prop: 'area', order: 'descending' })

// S15.5A：只格式化后端返回的真实数值；缺失、空串、非数值统一显示「—」，
// 不把数据结构异常或空值伪装成 0（原 num(n = 0) 会把 null 显示成 0、undefined 显示成 NaN）。
const num = (n) => {
  if (n === null || n === undefined || n === '') return '—'
  const v = Number(n)
  return Number.isFinite(v) ? v.toLocaleString('zh-CN', { maximumFractionDigits: 1 }) : '—'
}
const visibleDistricts = computed(() => report.value.district || [])
const visibleOperators = computed(() => report.value.operator || [])
const activeOperators = computed(() => visibleOperators.value.filter((row) => row.tasks > 0).length)
const sortedOperators = computed(() => {
  const arr = [...visibleOperators.value]
  if (!opSort.order) return arr
  const dir = opSort.order === 'ascending' ? 1 : -1
  return arr.sort((a, b) => {
    const first = a[opSort.prop]
    const second = b[opSort.prop]
    if (first == null) return second == null ? 0 : 1
    if (second == null) return -1
    return (first - second) * dir
  })
})
const pagedOperators = computed(() => sortedOperators.value.slice((opPage.value - 1) * opPageSize, opPage.value * opPageSize))

async function load() {
  // S14.53C-6B：finance 及未识别角色不发起报表请求（api.js getReport 已同步门禁）
  if (!canLoadReport.value) return
  const id = ++loadId
  loading.value = true
  reportError.value = ''
  report.value = emptyReport()
  try {
    const result = await getReport(timeDim.value, filters.range, {
      district: filters.district, workType: filters.workType, operator: filters.operator
    })
    if (id !== loadId) return
    report.value = result
    filterOptions.value = result.filterOptions || { districts: [], workTypes: [], operators: [] }
    for (const [key, options] of Object.entries(filterOptions.value)) {
      for (const option of options) previousLabels.set(key + ':' + option.value, option.label)
    }
    opPage.value = 1
  } catch (error) {
    if (id !== loadId) return
    const forbidden = error.status === 403 || error.code === 403
    reportError.value = forbidden ? '当前账号没有统计报表权限。' : (error.message || '统计报表加载失败。')
    canRetry.value = !forbidden
  } finally {
    if (id === loadId) loading.value = false
  }
}

onMounted(() => { if (canLoadReport.value) load() })
// 角色信息可能晚于页面挂载才就绪：若挂载时 canLoadReport 还是 false，load() 会直接 return，
// 之后再没人触发加载，页面会一直空着。这里补一次「权限就绪后加载」。
watch(canLoadReport, (ready) => { if (ready) load() })
watch([timeDim, () => filters.range, () => filters.district, () => filters.workType, () => filters.operator], load)

function selectPreset(dimension) {
  filters.range = null
  timeDim.value = dimension
}

function resetFilters() {
  filters.district = ''
  filters.workType = ''
  filters.operator = ''
  selectPreset('month')
  filters.dimension = '片区'
  opPage.value = 1
}
/** 唤起右下角悬浮助手并指定 MA-04（数据分析），自动带上"当前页面：统计报表" */
function openAiAnalysis() {
  store.openAssistant('MA-04')
}
function onOpSort({ prop, order }) {
  opSort.prop = prop || 'area'
  opSort.order = order
  opPage.value = 1
}

const comboOption = computed(() => {
  const t = report.value.trend6m || {}
  return {
    grid: { left: 44, right: 44, top: 34, bottom: 24, containLabel: true },
    legend: { show: true, right: 0, top: 0, itemWidth: 9, itemHeight: 9, textStyle: { fontSize: 10.5 } },
    tooltip: { renderMode: 'richText', trigger: 'axis' },
    xAxis: { type: 'category', data: t.months || [], axisTick: { show: false } },
    yAxis: [
      { type: 'value', name: '亩', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
      { type: 'value', name: '万元', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { show: false } }
    ],
    series: [
      { name: '作业面积', type: 'bar', barWidth: 20, data: t.area || [], itemStyle: { borderRadius: [5, 5, 0, 0], color: '#146b45' } },
      { name: '结算金额', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 6, data: t.amount || [], lineStyle: { width: 2, color: '#84cc16' }, itemStyle: { color: '#84cc16' } }
    ]
  }
})
const districtOption = computed(() => {
  const list = visibleDistricts.value
  return {
    grid: { left: 44, right: 44, top: 34, bottom: 24, containLabel: true },
    legend: { show: true, right: 0, top: 0, itemWidth: 9, itemHeight: 9, textStyle: { fontSize: 10.5 } },
    tooltip: { renderMode: 'richText', trigger: 'axis' },
    xAxis: { type: 'category', data: list.map((d) => d.name), axisTick: { show: false }, axisLabel: { fontSize: 10 } },
    yAxis: [
      { type: 'value', name: '%', max: 100, nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
      { type: 'value', name: '亩/小时', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { show: false } }
    ],
    series: [
      { name: '派单完成率', type: 'bar', barWidth: 26, data: list.map((d) => d.rate), itemStyle: { borderRadius: [5, 5, 0, 0], color: '#1fae6b' } },
      { name: '平均效率', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 6, data: list.map((d) => d.eff), lineStyle: { width: 2, color: '#e08a12' }, itemStyle: { color: '#e08a12' } }
    ]
  }
})
const machines = computed(() => [...(report.value.machineEff || [])].sort((a, b) => (b.eff ?? -1) - (a.eff ?? -1)))
const machineSummary = computed(() => {
  const matched = machines.value.reduce((sum, m) => sum + m.tasks, 0)
  const unmatched = (report.value.trajectoryCount || 0) - matched
  return '按派单关联农机，短时作业的折算效率可能偏高' + (unmatched > 0 ? ` · ${unmatched} 单未匹配` : '')
})
function formatHours(hours) {
  const seconds = Math.round(hours * 3600)
  return [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
    .map((v, i) => v ? v + ['小时', '分', '秒'][i] : '').join('') || '不足1秒'
}
const pieOption = computed(() => ({
  tooltip: { renderMode: 'richText', trigger: 'item' },
  legend: { bottom: 0, itemWidth: 8, itemHeight: 8, textStyle: { fontSize: 10.5 } },
  series: [
    {
      name: '异常类型',
      type: 'pie',
      radius: ['48%', '70%'],
      center: ['50%', '44%'],
      itemStyle: { borderColor: '#fff', borderWidth: 2 },
      label: { show: false },
      data: report.value.anomalyRate || []
    }
  ],
  graphic: [
    { type: 'text', left: 'center', top: '34%', style: { text: '异常类型', fill: '#8b9992', fontSize: 11, textAlign: 'center' } },
    { type: 'text', left: 'center', top: '41%', style: { text: report.value.anomalyRate?.length ? `${report.value.anomalyRate.length} 类` : '暂无记录', fill: '#14201a', fontSize: 20, fontWeight: 700, textAlign: 'center' } }
  ]
}))
const trend7Option = computed(() => {
  const t = report.value.trend7 || {}
  return {
    grid: { left: 44, right: 40, top: 32, bottom: 24, containLabel: true },
    legend: { show: true, right: 0, top: 0, itemWidth: 9, itemHeight: 9, textStyle: { fontSize: 10.5 } },
    tooltip: { renderMode: 'richText', trigger: 'axis' },
    xAxis: { type: 'category', data: t.days || [], axisTick: { show: false } },
    yAxis: [
      { type: 'value', name: '亩', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
      { type: 'value', name: '个', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { show: false } }
    ],
    series: [
      { name: '作业面积', type: 'line', smooth: true, symbolSize: 6, data: t.area || [], lineStyle: { width: 2.5, color: '#146b45' }, itemStyle: { color: '#146b45' }, areaStyle: { color: 'rgba(31,174,107,.12)' } },
      { name: '已识别异常作业', type: 'bar', yAxisIndex: 1, barWidth: 12, data: t.abnormal || [], itemStyle: { borderRadius: [4, 4, 0, 0], color: '#e08a12' } }
    ]
  }
})

function downloadCsv(rows, filename) {
  const csvCell = (cell) => {
    const value = String(cell ?? '')
    const text = typeof cell === 'string' && /^[\s﻿]*[=+@-]/.test(value) ? "'" + value : value
    return `"${text.replace(/"/g, '""')}"`
  }
  const csv = '﻿' + rows.map((row) => row.map(csvCell).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
function exportCsv() {
  // S14.53C-6B：仅管理员与片区负责人可导出（按钮已隐藏，此处为函数级兜底）
  if (!canLoadReport.value) return
  const dim = filters.dimension
  let rows
  if (dim === '农机') {
    rows = [['农机', '类型', '平均效率(亩/小时)', '作业面积(亩)', '作业时长(小时)', '可核算单数', '关联单数'], ...machines.value.map((m) => [m.name, m.model, m.eff, m.area, m.hours, m.measured, m.tasks])]
  } else if (dim === '机手') {
    rows = [['机手', '片区', '作业面积(亩)', '任务数', '无确认异常占比(%)'], ...visibleOperators.value.map((o) => [o.name, o.district, o.area, o.tasks, o.rate])]
  } else {
    rows = [['片区', '作业面积(亩)', '派单完成率(%)', '平均效率(亩/小时)', '已识别异常数', '有复核申请数'], ...visibleDistricts.value.map((d) => [d.name, d.area, d.rate, d.eff, d.abnormal, d.review])]
  }
  const period = report.value.source === 'demo' ? '演示数据' : `${report.value.startDate}_${report.value.endDate}`
  const suffix = filters.district || filters.workType || filters.operator ? '_已筛选' : ''
  downloadCsv(rows, `统计报表_${dim}_${period}${suffix}.csv`)
  ElMessage.success(`已按「${dim}」维度导出 ${rows.length - 1} 行数据`)
}
</script>

<style scoped>
.machine-list { max-height: 310px; overflow-y: auto; }
.machine-row { display: grid; grid-template-columns: 24px minmax(0, 1fr) auto; align-items: center; gap: 10px; padding: 10px 4px; }
.machine-row + .machine-row { border-top: 1px solid var(--border); }
.machine-rank { text-align: center; color: var(--brand-700); font-size: 14px; font-weight: 700; }
.machine-name { font-size: 13px; font-weight: 600; overflow-wrap: anywhere; }
.machine-meta, .machine-rate { color: var(--text-2); font-size: 11px; font-variant-numeric: tabular-nums; }
.machine-rate { min-width: 112px; text-align: right; }
.machine-rate b { font-size: 15px; color: var(--text-1); }
.eff-track { height: 5px; margin-top: 5px; border-radius: 4px; background: var(--surface-3); }
.eff-track span { display: block; height: 100%; background: var(--brand-600); border-radius: inherit; }
@media (max-width: 1440px) {
  .grid.cols-2:has(.panel .el-table) { grid-template-columns: 1fr; }
}
.rate-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.rate-cell .bar-track {
  flex: 1;
  min-width: 40px;
}
.panel-pager {
  padding: 4px 14px 10px;
}
</style>
