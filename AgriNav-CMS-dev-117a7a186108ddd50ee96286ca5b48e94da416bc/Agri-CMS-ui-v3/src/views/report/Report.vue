<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="统计报表"
      code="MP-05"
      group="业务管理"
      desc="作业面积按核算结果统计，结算金额按结算单生成日期统计。"
    >
      <template #actions>
        <div class="seg">
          <button v-for="t in timeOptions" :key="t.value" :class="{ active: !filters.range && timeDim === t.value }" @click="selectPreset(t.value)">{{ t.label }}</button>
        </div>
        <el-button type="primary" :icon="Download" :disabled="loading || !report.hasData" @click="exportCsv">导出报表</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="reportError" :title="reportError" type="error" :closable="false" show-icon class="mt-3">
      <el-button v-if="canRetry" link type="primary" @click="load">重试</el-button>
    </el-alert>
    <el-alert v-else-if="report.source === 'demo'" title="当前显示演示数据" type="info" :closable="false" show-icon class="mt-3" />
    <el-alert v-else-if="report.scope && !report.hasData" title="所选区间暂无可见作业、派单或结算记录" type="info" :closable="false" show-icon class="mt-3" />
    <el-alert v-for="warning in report.warnings" :key="warning" :title="warning" type="warning" :closable="false" show-icon class="mt-3" />

    <div class="grid cols-6">
      <StatCard label="累计作业面积" :value="kpi.totalArea == null ? '—' : num(kpi.totalArea)" unit="亩" icon="MapLocation" foot="核算后有效面积" />
      <StatCard label="平均效率" :value="metric(kpi.avgEfficiency)" unit="亩/小时" icon="TrendCharts" foot="有效面积 ÷ 可用作业时长" />
      <StatCard label="异常率" :value="metric(kpi.abnormalRate)" unit="%" icon="Warning" tone="red" :foot="anomalyCoverage" />
      <StatCard label="复核率" :value="metric(kpi.reviewRate)" unit="%" icon="Tickets" tone="amber" foot="有复核申请的作业单占比" />
      <StatCard label="结算金额" :value="metric(kpi.settleAmount)" unit="万元" icon="Wallet" tone="violet" foot="已生成结算单金额" />
      <StatCard label="任务完成率" :value="metric(kpi.taskCompletion)" unit="%" icon="CircleCheck" tone="blue" foot="截至区间末，已完成 ÷ 未取消派单" />
    </div>

    <div class="filter-bar mt-3">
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

    <div class="grid cols-2">
      <PanelCard title="月度作业面积与结算金额" :sub="trendCutoff">
        <ChartPanel :option="comboOption" :height="240" />
      </PanelCard>
      <PanelCard title="片区派单完成率与平均效率" sub="已完成派单占比与每小时有效面积">
        <ChartPanel :option="districtOption" :height="240" />
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3">
      <PanelCard title="农机效率排行" sub="所选区间 · 仅统计可唯一关联的农机与时长有效的作业">
        <ChartPanel :option="machineOption" :height="252" />
      </PanelCard>
      <PanelCard title="异常类型分布" sub="归档轨迹识别、系统剔除及仍有效的人工修正">
        <ChartPanel :option="pieOption" :height="252" />
      </PanelCard>
    </div>

    <PanelCard title="机手工作量排行" sub="所选范围内的机手作业 · 支持点击表头排序" class="mt-3" flush>
      <el-table :data="pagedOperators" size="small" style="width: 100%" :default-sort="{ prop: 'area', order: 'descending' }" @sort-change="onOpSort">
        <el-table-column prop="name" label="机手" min-width="100">
          <template #default="{ row }"><span class="cell-main">{{ row.name }}</span></template>
        </el-table-column>
        <el-table-column prop="district" label="片区" min-width="110" />
        <el-table-column prop="area" label="作业面积（亩）" min-width="130" sortable="custom" align="right" />
        <el-table-column prop="tasks" label="任务数" width="100" sortable="custom" align="right" />
        <el-table-column prop="rate" label="无异常占比" width="150" sortable="custom" align="right">
          <template #default="{ row }">
            <div v-if="row.rate != null" class="rate-cell">
              <span class="bar-track"><span class="bar-fill" :style="{ width: row.rate + '%' }" /></span>
              <span class="num">{{ row.rate }}%</span>
            </div>
            <span v-else>—</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="panel-pager">
        <el-pagination v-model:current-page="opPage" :page-size="5" :total="sortedOperators.length" layout="total, prev, pager, next" small />
      </div>
    </PanelCard>

    <div class="grid mt-3 report-bottom">
      <PanelCard title="近期作业趋势" :sub="trendCutoff">
        <ChartPanel :option="trend7Option" :height="300" />
      </PanelCard>
      <div ref="assistantRef" class="agent-col">
        <div class="quick-qs">
          <div class="qs-title"><el-icon :size="13"><MagicStick /></el-icon>向 MA-04 提问</div>
          <button v-for="q in sampleQuestions" :key="q" @click="askAgent(q)">{{ q }}</button>
        </div>
        <AgentSidePanel agent-id="MA-04" title="MA-04 数据分析 Agent" desc="统计口径与区间可追溯，不推算缺失数据" :height="600" />
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, MagicStick } from '@element-plus/icons-vue'
import { getReport } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import ChartPanel from '@/components/ChartPanel.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)
const emptyReport = () => ({ kpi: {}, trend7: {}, trend6m: {}, district: [], machineEff: [], operator: [], anomalyRate: [], warnings: [] })
const report = ref(emptyReport())
const reportError = ref('')
const canRetry = ref(false)
let loadId = 0
const metric = (value) => value ?? '—'
const anomalyCoverage = computed(() => report.value.trajectoryCount > 0
  ? `已判定 ${report.value.anomalyChecked} / ${report.value.trajectoryCount} 张作业单`
  : '已判定作业中有异常的占比')
const trendCutoff = computed(() => report.value.endDate ? `截至 ${report.value.endDate}` : '')
const kpi = computed(() => report.value.kpi || {})
const timeDim = ref('week')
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
const assistantRef = ref(null)
const opSort = reactive({ prop: 'area', order: 'descending' })
const sampleQuestions = ['本月哪个片区作业效率最高？', '近 7 天识别到多少异常作业？', '各机手作业面积排行前 3 是谁？']

const num = (n = 0) => Number(n).toLocaleString('zh-CN', { maximumFractionDigits: 1 })
const visibleDistricts = computed(() => report.value.district || [])
const visibleOperators = computed(() => report.value.operator || [])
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
const pagedOperators = computed(() => sortedOperators.value.slice((opPage.value - 1) * 5, opPage.value * 5))

async function load() {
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
onMounted(load)
watch([timeDim, () => filters.range, () => filters.district, () => filters.workType, () => filters.operator], load)

function selectPreset(dimension) {
  filters.range = null
  timeDim.value = dimension
}

function resetFilters() {
  filters.district = ''
  filters.workType = ''
  filters.operator = ''
  selectPreset('week')
  filters.dimension = '片区'
  opPage.value = 1
}
function onOpSort({ prop, order }) {
  opSort.prop = prop || 'area'
  opSort.order = order
  opPage.value = 1
}
function askAgent(q) {
  assistantRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  ElMessage.info(`请在右侧「MA-04 数据分析 Agent」中输入：${q}`)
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
const machineOption = computed(() => {
  const list = [...(report.value.machineEff || [])].sort((a, b) => a.eff - b.eff)
  return {
    grid: { left: 64, right: 34, top: 16, bottom: 24, containLabel: true },
    tooltip: { renderMode: 'richText', trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: { type: 'value', name: '亩/小时', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
    yAxis: { type: 'category', data: list.map((m) => m.name), axisTick: { show: false }, axisLabel: { fontSize: 10.5 } },
    series: [{ name: '平均效率', type: 'bar', barWidth: 13, data: list.map((m) => m.eff), itemStyle: { borderRadius: [0, 5, 5, 0], color: '#146b45' }, label: { show: true, position: 'right', fontSize: 10, color: '#56645d' } }]
  }
})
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
    const text = typeof cell === 'string' && /^[\s\uFEFF]*[=+@-]/.test(value) ? "'" + value : value
    return `"${text.replace(/"/g, '""')}"`
  }
  const csv = '\uFEFF' + rows.map((row) => row.map(csvCell).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
function exportCsv() {
  const dim = filters.dimension
  let rows
  if (dim === '农机') {
    rows = [['农机', '类型', '平均效率(亩/小时)', '作业面积(亩)', '作业时长(小时)'], ...(report.value.machineEff || []).map((m) => [m.name, m.model, m.eff, m.area, m.hours])]
  } else if (dim === '机手') {
    rows = [['机手', '片区', '作业面积(亩)', '任务数', '无异常占比(%)'], ...visibleOperators.value.map((o) => [o.name, o.district, o.area, o.tasks, o.rate])]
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
.report-bottom {
  grid-template-columns: minmax(0, 1fr) 360px;
  align-items: start;
}
.agent-col {
  scroll-margin-top: 14px;
}
.quick-qs {
  margin-bottom: 10px;
  padding: 11px 12px;
  border-radius: var(--radius-md);
  background: var(--surface);
  border: 1px solid var(--border);
}
.qs-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 650;
  color: var(--brand-700);
  margin-bottom: 7px;
}
.quick-qs button {
  display: block;
  width: 100%;
  text-align: left;
  margin-bottom: 6px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  border-radius: 7px;
  padding: 6px 9px;
  font-size: 11.5px;
  color: var(--text-2);
  cursor: pointer;
}
.quick-qs button:last-child {
  margin-bottom: 0;
}
.quick-qs button:hover {
  border-color: var(--brand-300);
  background: var(--brand-50);
  color: var(--brand-700);
}
@media (max-width: 1280px) {
  .report-bottom {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
