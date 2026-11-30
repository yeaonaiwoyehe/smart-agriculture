<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="统计报表"
      code="MP-05"
      group="业务管理"
      desc="数据来源：后端 /screen 聚合统计接口（全量）。后端暂未提供的维度以「暂未提供」标注，不使用本地计算或示例数据补齐。"
    >
      <template #actions>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-button type="primary" :icon="Download" @click="exportCsv">导出真实指标</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="errorList.length" type="error" :closable="false" show-icon class="mt-3" title="部分统计接口加载失败">
      <ul class="err-list">
        <li v-for="e in errorList" :key="e.label">{{ e.label }}：{{ e.error.message }}</li>
      </ul>
    </el-alert>

    <div class="grid cols-6">
      <StatCard label="地块总面积" :value="kpiText('landTotalArea')" unit="亩" icon="MapLocation" foot="全量 · /screen/getLandPlotsTotalArea" />
      <StatCard label="任务完成率" :value="kpiText('taskCompletion')" unit="%" icon="CircleCheck" tone="blue" foot="已完成 ÷ 全部作业需求 · 全量" />
      <StatCard label="用户活跃率" :value="kpiText('activeUser')" unit="%" icon="TrendCharts" foot="当日活跃用户占比 · 全量" />
      <StatCard label="Top5 作业类型面积" :value="kpiText('topWorkArea')" unit="亩" icon="Tickets" tone="amber" foot="后端仅返回前 5 个作业类型" />
      <StatCard label="平均效率" value="暂未提供" unit="" icon="Odometer" tone="red" foot="后端无农机效率统计接口" />
      <StatCard label="结算金额汇总" value="暂未提供" unit="" icon="Wallet" tone="violet" foot="后端无全量金额汇总接口" />
    </div>

    <div class="filter-bar mt-3">
      <span class="filter-hint grow">
        统计口径：/screen 聚合接口返回全量数据，暂不支持片区、机手与时间区间筛选（后端无对应参数），筛选控件已移除以避免误解。
      </span>
      <el-button @click="load">重新加载</el-button>
    </div>

    <div class="grid cols-2">
      <PanelCard title="作业类型完成面积" sub="后端 /screen/getScreenStatistics · Top5 作业类型">
        <ChartPanel v-if="report.series.workTypes.length" :option="workTypeOption" :height="240" />
        <el-empty v-else :description="emptyText('workStat')" />
      </PanelCard>
      <PanelCard title="作物作业面积分布" sub="后端 /screen/getCropSituation · 按作物汇总亩数">
        <ChartPanel v-if="report.series.crops.length" :option="cropOption" :height="240" />
        <el-empty v-else :description="emptyText('crop')" />
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3">
      <PanelCard title="每月轨迹数量" sub="后端 /screen/getTrajectoryNumByMonth · 本年度">
        <ChartPanel v-if="report.series.trajectoryByMonth.length" :option="trajOption" :height="240" />
        <el-empty v-else :description="emptyText('trajectory')" />
      </PanelCard>
      <PanelCard title="每月新增地块数量" sub="后端 /screen/getLandPlotNumByMonth · 本年度">
        <ChartPanel v-if="report.series.landPlotByMonth.length" :option="plotOption" :height="240" />
        <el-empty v-else :description="emptyText('landPlot')" />
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3">
      <PanelCard title="片区完成率与平均效率" sub="暂未提供">
        <el-empty description="后端暂无片区维度统计接口，不以其他数据替代" />
      </PanelCard>
      <PanelCard title="农机效率排行" sub="暂未提供">
        <el-empty description="后端暂无农机效率排行接口" />
      </PanelCard>
    </div>

    <PanelCard title="机手工作量排行" sub="暂未提供" class="mt-3">
      <el-empty description="后端暂无农机手档案与工作量统计接口" />
    </PanelCard>

    <div class="grid mt-3 report-bottom">
      <PanelCard title="近 7 天趋势" sub="暂未提供">
        <el-empty description="后端暂无 7 日趋势接口" />
      </PanelCard>
      <div ref="assistantRef" class="agent-col">
        <div class="quick-qs">
          <div class="qs-title"><el-icon :size="13"><MagicStick /></el-icon>向 MA-04 提问</div>
          <button v-for="q in sampleQuestions" :key="q" @click="askAgent(q)">{{ q }}</button>
        </div>
        <AgentSidePanel agent-id="MA-04" title="MA-04 数据分析 Agent" desc="仅回答后端真实可得的统计口径，缺失维度明确说明" :height="600" />
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, MagicStick, Refresh } from '@element-plus/icons-vue'
import { getReport } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import ChartPanel from '@/components/ChartPanel.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)
const report = ref({
  kpi: {},
  series: { workTypes: [], crops: [], trajectoryByMonth: [], landPlotByMonth: [] },
  errors: {},
  unavailable: []
})
const assistantRef = ref(null)
const sampleQuestions = ['当前地块总面积与任务完成率？', '作业类型完成面积 Top5 是多少？', '哪些报表指标后端暂未提供？']

const num = (n) => Number(n).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
const kpiText = (key) => {
  const item = report.value.kpi?.[key]
  if (!item) return '暂无数据'
  if (item.error) return '加载失败'
  return item.value === null || item.value === undefined ? '暂无数据' : num(item.value)
}
const errorLabels = {
  workStat: '作业类型面积',
  completion: '任务完成率',
  activeUser: '用户活跃率',
  landArea: '地块总面积',
  trajectory: '每月轨迹数量',
  landPlot: '每月地块数量',
  crop: '作物面积'
}
const errorList = computed(() =>
  Object.entries(errorLabels)
    .filter(([k]) => report.value.errors?.[k])
    .map(([k, label]) => ({ label, error: report.value.errors[k] }))
)
const emptyText = (key) => {
  const err = report.value.errors?.[key]
  return err ? err.message : '后端暂无数据'
}

async function load() {
  loading.value = true
  try {
    report.value = await getReport()
  } catch (err) {
    ElMessage.error(err?.message || '报表加载失败')
  } finally {
    loading.value = false
  }
}
onMounted(load)

function askAgent(q) {
  assistantRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  ElMessage.info(`请在右侧「MA-04 数据分析 Agent」中输入：${q}`)
}

const axisGrid = { left: 44, right: 36, top: 28, bottom: 24, containLabel: true }
const workTypeOption = computed(() => {
  const list = [...report.value.series.workTypes].sort((a, b) => a.area - b.area)
  return {
    grid: { left: 88, right: 48, top: 16, bottom: 24, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: { type: 'value', name: '亩', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
    yAxis: { type: 'category', data: list.map((d) => d.name), axisTick: { show: false }, axisLabel: { fontSize: 10.5 } },
    series: [{ name: '完成面积', type: 'bar', barWidth: 14, data: list.map((d) => d.area), itemStyle: { borderRadius: [0, 5, 5, 0], color: '#146b45' }, label: { show: true, position: 'right', fontSize: 10, color: '#56645d' } }]
  }
})
const cropOption = computed(() => ({
  tooltip: { trigger: 'item' },
  legend: { bottom: 0, itemWidth: 8, itemHeight: 8, textStyle: { fontSize: 10.5 } },
  series: [{
    name: '作物面积',
    type: 'pie',
    radius: ['48%', '70%'],
    center: ['50%', '44%'],
    itemStyle: { borderColor: '#fff', borderWidth: 2 },
    label: { show: false },
    data: report.value.series.crops.map((c) => ({ name: c.name, value: c.area }))
  }]
}))
const trajOption = computed(() => ({
  grid: axisGrid,
  tooltip: { trigger: 'axis' },
  xAxis: { type: 'category', data: report.value.series.trajectoryByMonth.map((d) => d.name), axisTick: { show: false } },
  yAxis: { type: 'value', name: '条', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
  series: [{ name: '轨迹数量', type: 'line', smooth: true, symbolSize: 6, data: report.value.series.trajectoryByMonth.map((d) => d.value), lineStyle: { width: 2.5, color: '#146b45' }, itemStyle: { color: '#146b45' }, areaStyle: { color: 'rgba(31,174,107,.12)' } }]
}))
const plotOption = computed(() => ({
  grid: axisGrid,
  tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
  xAxis: { type: 'category', data: report.value.series.landPlotByMonth.map((d) => d.name), axisTick: { show: false } },
  yAxis: { type: 'value', name: '块', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
  series: [{ name: '新增地块', type: 'bar', barWidth: 16, data: report.value.series.landPlotByMonth.map((d) => d.value), itemStyle: { borderRadius: [4, 4, 0, 0], color: '#1fae6b' } }]
}))

function downloadCsv(rows, filename) {
  const csv = '\uFEFF' + rows.map((r) => r.map((c) => `"${String(c).replace(/"/g, '""')}"`).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
function exportCsv() {
  const k = report.value.kpi || {}
  const cell = (item) => (item && !item.error && item.value !== null && item.value !== undefined ? item.value : '暂无数据')
  const rows = [
    ['指标', '数值', '数据来源'],
    ['地块总面积(亩)', cell(k.landTotalArea), '/screen/getLandPlotsTotalArea'],
    ['任务完成率(%)', cell(k.taskCompletion), '/screen/getFinishedFarmWorkPercentage'],
    ['用户活跃率(%)', cell(k.activeUser), '/screen/getActiveUserPercentage'],
    ['Top5 作业类型面积(亩)', cell(k.topWorkArea), '/screen/getScreenStatistics'],
    [],
    ['作业类型', '完成面积(亩)'],
    ...report.value.series.workTypes.map((d) => [d.name, d.area ?? '暂无数据']),
    [],
    ['作物', '作业面积(亩)'],
    ...report.value.series.crops.map((d) => [d.name, d.area ?? '暂无数据'])
  ]
  downloadCsv(rows, `统计报表_真实指标_${new Date().toISOString().slice(0, 10)}.csv`)
  ElMessage.success('已导出后端真实统计指标')
}
</script>

<style scoped>
.err-list {
  margin: 4px 0 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.7;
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
