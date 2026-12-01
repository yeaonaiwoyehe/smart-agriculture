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

    <!-- S13.30 区域统计：省份分布 + 农活最多省份 + 下钻 -->
    <div class="grid cols-2 mt-3">
      <PanelCard title="全国省份地块分布" sub="后端 /screen/getLandPlotsWithinProvince · 裸 JSON（与 getLandPlotCountByProvice 等价，前端只调一次）">
        <ChartPanel
          v-if="report.series.provincePlots.length && !report.errors.provincePlots"
          :option="provinceOption"
          :height="260"
          @chart-click="(p) => handleProvinceClick(p.name)"
        />
        <el-alert v-else-if="report.errors.provincePlots" type="error" :closable="false" show-icon
          title="省份地块分布加载失败" :description="report.errors.provincePlots.message" />
        <el-empty v-else description="后端暂无省份地块数据" />
        <p v-if="canDrilldown && report.series.provincePlots.length" class="ss-note">
          点击柱状图中的某个省份，可下钻查看该省下级行政区划的地块数量（/screen/getLandPlotCountInDetailedProvince）。
        </p>
      </PanelCard>

      <PanelCard title="农活最多省份 & 省内下钻" sub="后端 /screen/getMostFarmWorkProvince + /screen/getLandPlotCountInDetailedProvince">
        <!-- 农活最多省份（单指标） -->
        <div class="top-work-row">
          <span class="tw-label">发布农活最多的省份：</span>
          <span v-if="report.errors.provinceTopWork" class="tw-err">加载失败：{{ report.errors.provinceTopWork.message }}</span>
          <span v-else-if="report.regionMeta?.topWorkProvince" class="tw-value">
            {{ report.regionMeta.topWorkProvince.name }}
            <small class="tw-sub"> · {{ num(report.regionMeta.topWorkProvince.value) }} 条任务</small>
          </span>
          <span v-else class="tw-muted">后端未返回数据</span>
        </div>

        <el-alert v-if="report.regionMeta?.provincesError" type="warning" :closable="false" show-icon
          title="省份下钻暂不可用"
          :description="`未获取到行政区划编码（可能缺少 field:address:check 权限）：${report.regionMeta.provincesError.message}`" />

        <template v-else>
          <div class="drilldown-header">
            <span v-if="drilldownProvinceName">
              当前下钻：<b>{{ drilldownProvinceName }}</b>
            </span>
            <span v-else class="tw-muted">点击左图省份或在此选择，触发省内下钻</span>
            <el-select
              v-if="report.series.provincePlots.length"
              v-model="drilldownProvinceName"
              placeholder="选择省份触发下钻"
              clearable
              size="small"
              style="width: 180px"
              @change="(val) => val && handleProvinceClick(val)"
            >
              <el-option
                v-for="p in report.series.provincePlots"
                :key="p.name"
                :label="`${p.name}（${p.value ?? 0} 块）`"
                :value="p.name"
              />
            </el-select>
          </div>

          <ChartPanel
            v-if="drilldownProvinceName && !drilldownError && drilldownData.length && !drilldownLoading"
            :option="provinceDetailOption"
            :height="220"
          />
          <div v-else-if="drilldownLoading" class="drilldown-loading">加载中…</div>
          <el-alert v-else-if="drilldownError" type="error" :closable="false" show-icon
            title="下钻加载失败" :description="drilldownError.message" />
          <el-empty v-else-if="drilldownProvinceName && !drilldownLoading" description="后端无该省行政区划地块数据（可能返回 null）" />
          <div v-else class="tw-muted" style="padding: 20px 0">等待触发下钻</div>
        </template>
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3">
      <PanelCard title="后端单指标统计" sub="三个接口口径不同，逐项独立展示，不做合并">
        <div class="single-stats">
          <div v-for="row in singleStatRows" :key="row.key" class="ss-row">
            <span class="ss-label">{{ row.label }}<small>{{ row.source }}</small></span>
            <span v-if="row.error" class="ss-err">加载失败：{{ row.error.message }}</span>
            <span v-else-if="row.value" class="ss-value">
              {{ row.value.name }}
              <small v-if="row.value.area !== null && row.value.area !== undefined"> · {{ num(row.value.area) }} {{ row.unit }}</small>
              <small v-else> · 数值未返回</small>
            </span>
            <span v-else class="ss-muted">后端未返回数据</span>
          </div>
        </div>
        <p class="ss-note">
          三项均为后端的单条统计结果（ScreenStatisticsVO：workName + totalArea），口径互不相同：面积最大 / 出现次数最多 / 作物作业面积最大。
          其中「次数最多作业类型」后端把次数写在 totalArea 字段，本页按「次」展示，不当作亩；「最热门作物」的 workName 为作物名称。前端不改写、不交叉换算。
        </p>
      </PanelCard>
      <PanelCard title="作业任务统计（后端原始返回）" sub="按后端返回顺序展示前 8 条，未做前端排序">
        <el-alert v-if="report.errors?.farmWorkInfo" type="error" :closable="false" show-icon
          title="作业任务列表加载失败（后端接口异常或无 system:screen:display 权限）"
          :description="emptyText('farmWorkInfo')" />
        <el-table v-else-if="report.farmTasks.length" :data="report.farmTasks.slice(0, 8)" size="small" max-height="248">
          <el-table-column prop="taskName" label="任务" min-width="110" show-overflow-tooltip />
          <el-table-column prop="taskAddress" label="地块地址" min-width="130" show-overflow-tooltip />
          <el-table-column prop="createTime" label="日期" width="98" />
          <el-table-column prop="status" label="状态" width="90" show-overflow-tooltip />
        </el-table>
        <el-empty v-else description="后端暂无数据" />
        <p v-if="!report.errors?.farmWorkInfo && report.farmTasks.length > 8" class="ss-note">
          后端共返回 {{ report.farmTasks.length }} 条，此处仅展示前 8 条（未分页，接口无分页参数）。
        </p>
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
import { getReport, getProvinceDetailed } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import ChartPanel from '@/components/ChartPanel.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)
const report = ref({
  kpi: {},
  series: { workTypes: [], crops: [], trajectoryByMonth: [], landPlotByMonth: [], provincePlots: [] },
  singleStats: {},
  farmTasks: [],
  errors: {},
  unavailable: [],
  regionMeta: { topWorkProvince: null, provinceMap: {}, provincesError: null }
})
const assistantRef = ref(null)
const sampleQuestions = ['当前地块总面积与任务完成率？', '作业类型完成面积 Top5 是多少？', '哪些报表指标后端暂未提供？']

// S13.30：省份下钻状态
const drilldownLoading = ref(false)
const drilldownError = ref(null)
const drilldownData = ref([])
const drilldownProvinceName = ref('')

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
  crop: '作物面积',
  biggestWorkType: '面积最大作业类型',
  mostWorkType: '次数最多作业类型',
  mostCrop: '最热门作物',
  farmWorkInfo: '作业任务列表',
  provincePlots: '省份地块分布',
  provinceTopWork: '农活最多省份'
}
const singleStatRows = computed(() => [
  { key: 'biggestWorkType', label: '面积最大作业类型', unit: '亩', source: '/screen/getBiggestFieldWorkType', value: report.value.singleStats?.biggestWorkType, error: report.value.errors?.biggestWorkType },
  // 后端该接口把「作业次数」写入 totalArea 字段，单位是次，不能标成亩
  { key: 'mostWorkType', label: '次数最多作业类型', unit: '次', source: '/screen/getMostFieldWorkType', value: report.value.singleStats?.mostWorkType, error: report.value.errors?.mostWorkType },
  { key: 'mostCrop', label: '最热门作物', unit: '亩', source: '/screen/getMostCrop', value: report.value.singleStats?.mostCrop, error: report.value.errors?.mostCrop }
])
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
    ElMessage.error('报表加载失败，请稍后重试。')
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

/* S13.30 区域统计图表与下钻 */

/** 省份地块分布：按地块数降序排列，全部省份展示 */
const provinceOption = computed(() => {
  const list = [...report.value.series.provincePlots].sort((a, b) => (b.value || 0) - (a.value || 0))
  return {
    grid: { left: 44, right: 36, top: 16, bottom: 64, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: {
      type: 'category',
      data: list.map((d) => d.name),
      axisTick: { show: false },
      axisLabel: { fontSize: 9, interval: 0, rotate: 40 }
    },
    yAxis: { type: 'value', name: '块', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
    series: [{
      name: '地块数量',
      type: 'bar',
      barWidth: 14,
      data: list.map((d) => d.value ?? 0),
      itemStyle: { borderRadius: [3, 3, 0, 0], color: '#146b45' }
    }]
  }
})

/** 下钻图表：省内行政区划地块数量 */
const provinceDetailOption = computed(() => {
  const list = [...drilldownData.value].sort((a, b) => (b.value || 0) - (a.value || 0))
  return {
    grid: { left: 80, right: 36, top: 16, bottom: 24, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: { type: 'value', name: '块', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
    yAxis: { type: 'category', data: list.map((d) => d.name), axisTick: { show: false }, axisLabel: { fontSize: 10 } },
    series: [{
      name: '地块数量',
      type: 'bar',
      barWidth: 12,
      data: list.map((d) => d.value ?? 0),
      itemStyle: { borderRadius: [0, 4, 4, 0], color: '#1fae6b' }
    }]
  }
})

/** 当前下钻面板是否可用（需要省份编码映射） */
const canDrilldown = computed(() =>
  Object.keys(report.value.regionMeta?.provinceMap || {}).length > 0
)

/**
 * 触发省内行政区划下钻。
 * @param {string} provinceName 省份中文名（来自图表点击或用户选择）
 */
async function handleProvinceClick(provinceName) {
  const provinceMap = report.value.regionMeta?.provinceMap || {}
  const code = provinceMap[provinceName]
  if (!code) {
    ElMessage.warning(`未获取到「${provinceName}」的行政区划编码，无法下钻（可能缺少 field:address:check 权限）`)
    return
  }
  drilldownProvinceName.value = provinceName
  drilldownLoading.value = true
  drilldownError.value = null
  drilldownData.value = []
  try {
    const data = await getProvinceDetailed(code)
    drilldownData.value = data
  } catch (e) {
    drilldownError.value = e
  } finally {
    drilldownLoading.value = false
  }
}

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
    ['作物', '作业面积(亩)'],
    ...report.value.series.crops.map((d) => [d.name, d.area ?? '暂无数据']),
    [],
    ['省份', '地块数量'],
    ...[...report.value.series.provincePlots]
      .sort((a, b) => (b.value || 0) - (a.value || 0))
      .map((d) => [d.name, d.value ?? '暂无数据']),
    [],
    ['农活最多省份', '任务数'],
    ...(report.value.regionMeta?.topWorkProvince
      ? [[report.value.regionMeta.topWorkProvince.name, report.value.regionMeta.topWorkProvince.value ?? '暂无数据']]
      : [['暂无数据', '']]),
    [],
    ['单指标统计（口径不同，分别展示）', '名称', '数值', '单位', '数据来源'],
    ...singleStatRows.value.map((r) => [
      r.label,
      r.error ? '加载失败' : (r.value?.name ?? '暂无数据'),
      r.error ? '加载失败' : (r.value?.area ?? '暂无数据'),
      r.unit,
      r.source
    ])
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
.single-stats {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 132px;
}
.ss-row {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: var(--surface-2);
  font-size: 12px;
}
.ss-label {
  flex: 0 0 130px;
  font-weight: 650;
  color: var(--text-2);
}
.ss-label small {
  display: block;
  font-weight: 400;
  font-size: 10px;
  color: var(--text-3, #93a19a);
}
.ss-value {
  color: var(--brand-700);
  font-weight: 650;
}
.ss-value small {
  font-weight: 400;
  color: var(--text-2);
}
.ss-err {
  color: #c0392b;
}
.ss-muted {
  color: var(--text-3, #93a19a);
}
.ss-note {
  margin: 10px 0 0;
  font-size: 11px;
  line-height: 1.7;
  color: var(--text-3, #93a19a);
}
/* S13.30 区域统计样式 */
.top-work-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: var(--surface-2);
  font-size: 12px;
  margin-bottom: 12px;
}
.tw-label {
  flex: 0 0 140px;
  font-weight: 650;
  color: var(--text-2);
}
.tw-value {
  color: var(--brand-700);
  font-weight: 650;
  font-size: 13px;
}
.tw-sub {
  font-weight: 400;
  color: var(--text-2);
}
.tw-err { color: #c0392b; }
.tw-muted { color: var(--text-3, #93a19a); }
.drilldown-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--text-2);
  flex-wrap: wrap;
}
.drilldown-header b {
  color: var(--brand-700);
}
.drilldown-loading {
  padding: 20px 0;
  text-align: center;
  color: var(--text-3, #93a19a);
  font-size: 12px;
}
@media (max-width: 1280px) {
  .report-bottom {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
