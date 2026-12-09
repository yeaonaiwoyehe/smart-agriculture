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
        <el-button v-if="canLoadReport" type="primary" :icon="Download" :disabled="loading || !report.hasData" @click="exportCsv">导出报表</el-button>
      </template>
    </PageHeader>

    <!-- S14.53C-6B：角色数据范围提示 -->
    <el-alert v-if="financeUser" title="当前角色为财务人员，统计报表暂不可用" type="info" :closable="false" show-icon class="mt-3"
      description="统计报表包含作业面积、异常率、复核率、派单完成率等非财务指标，且后端数据范围尚未按财务职责收敛，按角色规则不加载、不展示。结算相关统计待后端确认数据范围后开放。" />
    <el-alert v-else-if="!canLoadReport" title="当前角色数据范围受限，统计报表暂不可用" type="info" :closable="false" show-icon class="mt-3"
      description="统计报表仅面向管理员与片区负责人开放。" />
    <el-alert v-else-if="!adminAll" title="已按片区数据范围展示报表" type="info" :closable="false" show-icon class="mt-3"
      description="主报表仅统计所属片区数据；全国省份地块分布、轨迹分析、用户活跃/位置统计为全局指标，需管理员权限，暂不可用。" />

    <el-alert v-if="canLoadReport && reportError" :title="reportError" type="error" :closable="false" show-icon class="mt-3">
      <el-button v-if="canRetry" link type="primary" @click="load">重试</el-button>
    </el-alert>
    <el-alert v-else-if="canLoadReport && report.source === 'demo'" title="当前显示演示数据" type="info" :closable="false" show-icon class="mt-3" />
    <el-alert v-else-if="canLoadReport && report.scope && !report.hasData" title="所选区间暂无可见作业、派单或结算记录" type="info" :closable="false" show-icon class="mt-3" />
    <template v-if="canLoadReport">
      <el-alert v-for="warning in report.warnings" :key="warning" :title="warning" type="warning" :closable="false" show-icon class="mt-3" />
    </template>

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
      <PanelCard title="农机效率排行" sub="所选区间 · 仅统计可唯一关联的农机与时长有效的作业">
        <ChartPanel :option="machineOption" :height="252" />
      </PanelCard>
      <PanelCard title="异常类型分布" sub="归档轨迹识别、系统剔除及仍有效的人工修正">
        <ChartPanel :option="pieOption" :height="252" />
      </PanelCard>
    </div>

    <PanelCard title="机手工作量排行" sub="所选范围内的机手作业 · 支持点击表头排序" class="mt-3" flush v-if="canLoadReport">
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
        <el-pagination v-model:current-page="opPage" :page-size="5" :total="sortedOperators.length" layout="total, prev, pager, next" size="small" />
      </div>
    </PanelCard>

    <!-- S13.30 区域统计：全国全局指标，仅管理员可见（S14.53C-6B） -->
    <div class="grid cols-2 mt-3" v-if="adminAll">
      <PanelCard title="全国省份地块分布" sub="后端 /screen/getLandPlotsWithinProvince · 裸 JSON（与 getLandPlotCountByProvice 等价，前端只调一次）">
        <ChartPanel
          v-if="region.series.provincePlots.length && !region.errors.provincePlots"
          :option="provinceOption"
          :height="260"
          @chart-click="(p) => handleProvinceClick(p.name)"
        />
        <el-alert v-else-if="region.errors.provincePlots" type="error" :closable="false" show-icon
          title="省份地块分布加载失败" :description="region.errors.provincePlots.message" />
        <el-empty v-else description="后端暂无省份地块数据" />
        <p v-if="canDrilldown && region.series.provincePlots.length" class="ss-note">
          点击柱状图中的某个省份，可下钻查看该省下级行政区划的地块数量（/screen/getLandPlotCountInDetailedProvince）。
        </p>
      </PanelCard>

      <PanelCard title="农活最多省份 & 省内下钻" sub="后端 /screen/getMostFarmWorkProvince + /screen/getLandPlotCountInDetailedProvince">
        <div class="top-work-row">
          <span class="tw-label">发布农活最多的省份：</span>
          <span v-if="region.errors.provinceTopWork" class="tw-err">加载失败：{{ region.errors.provinceTopWork.message }}</span>
          <span v-else-if="region.regionMeta?.topWorkProvince" class="tw-value">
            {{ region.regionMeta.topWorkProvince.name }}
            <small class="tw-sub"> · {{ region.regionMeta.topWorkProvince.value == null ? '—' : num(region.regionMeta.topWorkProvince.value) }} 条任务</small>
          </span>
          <span v-else class="tw-muted">后端未返回数据</span>
        </div>

        <el-alert v-if="region.regionMeta?.provincesError" type="warning" :closable="false" show-icon
          title="省份下钻暂不可用"
          :description="`未获取到行政区划编码（可能缺少 field:address:check 权限）：${region.regionMeta.provincesError.message}`" />

        <template v-else>
          <div class="drilldown-header">
            <span v-if="drilldownProvinceName">
              当前下钻：<b>{{ drilldownProvinceName }}</b>
            </span>
            <span v-else class="tw-muted">点击左图省份或在此选择，触发省内下钻</span>
            <el-select
              v-if="region.series.provincePlots.length"
              v-model="drilldownProvinceName"
              placeholder="选择省份触发下钻"
              clearable
              size="small"
              style="width: 180px"
              @change="(val) => val && handleProvinceClick(val)"
            >
              <el-option
                v-for="p in region.series.provincePlots"
                :key="p.name"
                :label="`${p.name}（${p.value == null ? '—' : num(p.value)} 块）`"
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
            :title="drilldownError.title || '下钻加载失败'" :description="drilldownError.message" />
          <el-empty v-else-if="drilldownProvinceName && !drilldownLoading" description="后端无该省行政区划地块数据（可能返回 null）" />
          <div v-else class="tw-muted" style="padding: 20px 0">等待触发下钻</div>
        </template>
      </PanelCard>
    </div>

    <!-- S14.18A 数据分析：全局轨迹/用户统计，仅管理员可见（S14.53C-6B） -->
    <div class="grid cols-2 mt-3" v-if="adminAll">
      <PanelCard title="轨迹分析（时间范围）" sub="GET /analysis/trajectory/overview（近30天）与 /time-range · 聚合统计">
        <div class="traj-toolbar">
          <el-date-picker
            v-model="trajRange"
            type="datetimerange"
            value-format="YYYY-MM-DD HH:mm:ss"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            size="small"
            style="width: 340px"
          />
          <el-button size="small" type="primary" :disabled="traj.loading || !trajRange" @click="loadTrajByRange">按时间查询</el-button>
          <el-button size="small" :disabled="traj.loading" @click="loadTrajOverview">近30天概览</el-button>
          <el-button size="small" circle :icon="Refresh" :disabled="traj.loading" aria-label="刷新轨迹分析" @click="traj.data ? loadTrajByRange() : loadTrajOverview()" />
        </div>
        <el-alert v-if="traj.error" type="error" :closable="false" show-icon :title="traj.error.title" :description="traj.error.message" class="mt-2" />
        <template v-else>
          <div v-if="traj.loading" v-loading="true" class="traj-loading" />
          <template v-else-if="traj.data">
            <div class="traj-summary">
              统计区间 <b>{{ traj.data.startTime || '—' }}</b> ~ <b>{{ traj.data.endTime || '—' }}</b>
              <span class="traj-sep">·</span>轨迹总数
              <b>{{ traj.data.totalTrajectories == null ? '—' : num(traj.data.totalTrajectories) }}</b>
            </div>
            <el-table v-if="trajPlotRows.length" :data="trajPlotRows" size="small" max-height="220" style="width: 100%">
              <el-table-column prop="plotId" label="地块ID" min-width="90" />
              <el-table-column prop="total" label="轨迹数" width="80" align="right" :formatter="cellOrDash" />
              <el-table-column prop="valid" label="有效" width="70" align="right" :formatter="cellOrDash" />
              <el-table-column prop="invalid" label="无效" width="70" align="right" :formatter="cellOrDash" />
              <el-table-column prop="score" label="质量分" width="90" align="right" :formatter="cellOrDash" />
            </el-table>
            <el-empty v-else description="所选范围内无地块轨迹质量数据" :image-size="60" />
          </template>
          <el-empty v-else description="点击「近30天概览」或选择时间范围后查询" :image-size="60" />
        </template>
      </PanelCard>

      <PanelCard title="地块轨迹质量" sub="GET /analysis/trajectory/quality/{plotId} · 仅聚合统计，不含原始轨迹点">
        <div class="traj-toolbar">
          <el-select
            v-model="plotQual.plotId"
            filterable
            clearable
            placeholder="选择地块（首页 50 条）"
            size="small"
            style="width: 240px"
            @visible-change="(v) => v && ensureLandOptions()"
            @change="loadPlotQuality"
          >
            <el-option v-for="o in landOptions" :key="o.id" :label="`${o.name}（${o.id}）`" :value="o.id">
              <span>{{ o.name }}</span>
              <span class="opt-sub">{{ o.address || '无地址' }}</span>
            </el-option>
          </el-select>
          <el-button size="small" circle :icon="Refresh" :disabled="plotQual.loading || !plotQual.plotId" aria-label="刷新地块质量" @click="loadPlotQuality" />
          <span v-if="!landOptions.length && !plotQual.loading" class="tw-muted">地块列表加载失败或为空，可稍后下拉重试</span>
        </div>
        <el-alert v-if="plotQual.error" type="error" :closable="false" show-icon :title="plotQual.error.title" :description="plotQual.error.message" class="mt-2" />
        <template v-else-if="plotQual.loading">
          <div v-loading="true" class="traj-loading" />
        </template>
        <template v-else-if="plotQual.data">
          <div class="traj-summary">
            质量分 <b>{{ plotQual.data.qualityScore == null ? '—' : plotQual.data.qualityScore }}</b>
            <span class="traj-sep">·</span>地块面积
            <b>{{ plotQual.data.plotArea == null ? '—' : num(plotQual.data.plotArea) }} 亩</b>
            <span class="traj-sep">·</span>最新轨迹
            <b>{{ plotQual.data.latestTrajectoryTime || '—' }}</b>
          </div>
          <el-table :data="plotQualityDetailRows" size="small" style="width: 100%">
            <el-table-column prop="label" label="指标" min-width="110" />
            <el-table-column label="数值" min-width="160" align="right">
              <template #default="{ row }">{{ row.value == null ? '—' : row.value }}</template>
            </el-table-column>
          </el-table>
          <template v-if="workTypeRows.length">
            <div class="wt-title">工作类型分布（轨迹数 / 平均作业面积）</div>
            <el-table :data="workTypeRows" size="small" max-height="160" style="width: 100%">
              <el-table-column prop="type" label="类型" min-width="110" />
              <el-table-column prop="count" label="轨迹数" width="90" align="right" />
              <el-table-column label="平均面积(亩)" width="120" align="right">
                <template #default="{ row }">{{ row.area == null ? '—' : row.area }}</template>
              </el-table-column>
            </el-table>
          </template>
        </template>
        <el-empty v-else description="选择地块后查看该地块的轨迹质量聚合" :image-size="60" />
      </PanelCard>
    </div>

    <div class="grid cols-2 mt-3" v-if="adminAll">
      <PanelCard title="用户活跃统计" sub="GET /static/user/dau · lc · rc · 仅聚合数值，无个体信息">
        <template #extra>
          <el-button size="small" circle :icon="Refresh" :disabled="userStats.loading" aria-label="刷新用户统计" @click="loadUserStats" />
        </template>
        <el-alert
          v-if="userStats.failed.length"
          type="warning"
          :closable="false"
          show-icon
          title="部分统计加载失败"
          :description="userStats.failed.join('；')"
          class="mt-2"
          style="margin-bottom: 10px"
        />
        <div v-loading="userStats.loading" class="us-grid">
          <div class="us-item">
            <div class="us-value">{{ userStats.dau == null ? '—' : num(userStats.dau) }}</div>
            <div class="us-label">今日活跃用户（DAU）</div>
          </div>
          <div class="us-item">
            <div class="us-value">{{ userStats.lc == null ? '—' : num(userStats.lc) }}</div>
            <div class="us-label">登录次数（累计）</div>
          </div>
          <div class="us-item">
            <div class="us-value">{{ userStats.rc == null ? '—' : num(userStats.rc) }}</div>
            <div class="us-label">注册用户数（累计）</div>
          </div>
        </div>
        <p class="ss-note">加载失败或后端未返回的指标显示为「—」，不显示为 0。</p>
      </PanelCard>

      <PanelCard title="用户位置分布" sub="GET /static/user/location · 仅聚合的地区访问次数与占比">
        <template #extra>
          <el-button size="small" circle :icon="Refresh" :disabled="locStats.loading" aria-label="刷新位置分布" @click="loadLocationStats" />
        </template>
        <el-alert v-if="locStats.error" type="error" :closable="false" show-icon title="位置分布加载失败" :description="locStats.error.message" />
        <ChartPanel v-else-if="locStats.list.length" :option="locationOption" :height="240" />
        <div v-else-if="locStats.loading" v-loading="true" class="traj-loading" />
        <el-empty v-else description="后端暂无登录位置统计数据" :image-size="60" />
      </PanelCard>
    </div>

    <div class="grid mt-3 report-bottom">
      <PanelCard v-if="canLoadReport" title="近期作业趋势" :sub="trendCutoff">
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
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, MagicStick, Refresh } from '@element-plus/icons-vue'
import {
  getReport, getRegionStats, getProvinceDetailed, classifyApiError,
  getTrajectoryAnalysisOverviewData, getTrajectoryAnalysisByTimeRange, getTrajectoryQualityByPlot,
  getStaticUserDauCount, getStaticUserLoginCount, getStaticUserRegisterCount,
  getStaticUserLocationStats, listLandOptions
} from '@/services/api'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import ChartPanel from '@/components/ChartPanel.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)

/* 报表数据范围标志（与 api.js getReport 门禁口径一致，双层防御）。
 * admin：全部报表与全局统计（含全国省份下钻）。team_leader：仅主报表（后端按片区手机号过滤）。
 * finance：主报表（后端按全量返回，与结算/单价口径一致），不加载全国省份下钻。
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

// S15.5A：只格式化后端返回的真实数值；缺失、空串、非数值统一显示「—」，
// 不把数据结构异常或空值伪装成 0（原 num(n = 0) 会把 null 显示成 0、undefined 显示成 NaN）。
const num = (n) => {
  if (n === null || n === undefined || n === '') return '—'
  const v = Number(n)
  return Number.isFinite(v) ? v.toLocaleString('zh-CN', { maximumFractionDigits: 1 }) : '—'
}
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

/* S13.30 区域统计：独立加载，不受主报表筛选影响 */
const region = ref({
  series: { provincePlots: [] },
  regionMeta: { topWorkProvince: null, provinceMap: {}, provincesError: null },
  errors: {}
})
const drilldownLoading = ref(false)
const drilldownError = ref(null)
const drilldownData = ref([])
const drilldownProvinceName = ref('')
let drilldownSeq = 0

async function loadRegion() {
  // S14.53C-6B：全国省份统计为全局指标，仅管理员加载（面板已对其他角色隐藏）
  if (!adminAll.value) return
  try {
    const result = await getRegionStats()
    if (analysisAlive.value) region.value = result
  } catch (e) {
    // S15.5A：getRegionStats 内部已分项降级；若聚合函数本身仍抛错，必须显式写入失败态，
    // 不能保持初始空 region —— 否则模板会显示「后端暂无省份地块数据」，把请求失败伪装成空数据。
    if (!analysisAlive.value) return
    const error = classifyApiError(e, '区域统计加载失败')
    region.value = {
      series: { provincePlots: [] },
      regionMeta: { topWorkProvince: null, provinceMap: {}, provincesError: error },
      errors: { provincePlots: error, provinceTopWork: error }
    }
  }
}

const canDrilldown = computed(() => Object.keys(region.value.regionMeta?.provinceMap || {}).length > 0)

async function handleProvinceClick(provinceName) {
  // S14.53C-6B：下钻为全局指标，仅管理员可触发（面板已对其他角色隐藏）
  if (!adminAll.value) return
  const provinceMap = region.value.regionMeta?.provinceMap || {}
  const code = provinceMap[provinceName]
  if (!code) {
    ElMessage.warning(`未获取到「${provinceName}」的行政区划编码，无法下钻（可能缺少 field:address:check 权限）`)
    return
  }
  // S15.5A：连续点击不同省份时，用序号丢弃过期响应，避免旧请求后返回覆盖新省份的下钻结果。
  const seq = ++drilldownSeq
  drilldownProvinceName.value = provinceName
  drilldownLoading.value = true
  drilldownError.value = null
  drilldownData.value = []
  try {
    const data = await getProvinceDetailed(code)
    if (!analysisAlive.value || seq !== drilldownSeq) return
    drilldownData.value = data
  } catch (e) {
    if (!analysisAlive.value || seq !== drilldownSeq) return
    drilldownError.value = apiErrorOf(e, '省份下钻加载失败。')
  } finally {
    if (analysisAlive.value && seq === drilldownSeq) drilldownLoading.value = false
  }
}

/* ===== S14.18A 数据分析（轨迹分析 + 用户统计）：独立加载，不随主报表筛选联动 ===== */
const analysisAlive = ref(true)
onBeforeUnmount(() => { analysisAlive.value = false })

function apiErrorOf(err, fallback) {
  const c = classifyApiError(err, fallback)
  return {
    title: c.kind === 'forbidden' ? '当前账号没有该统计权限' : (c.kind === 'network' ? '网络或服务异常' : '加载失败'),
    message: c.message
  }
}

/* --- 轨迹分析：近30天概览 / 指定时间范围（后端格式 yyyy-MM-dd HH:mm:ss） --- */
const trajRange = ref(null)
const traj = reactive({ loading: false, error: null, data: null })
let trajSeq = 0
const trajPlotRows = computed(() => {
  const map = traj.data?.plotQualityMap || {}
  // S15.5A：后端字段缺失/非数值时保留 null，由表格显示「—」，不回退成真实的 0。
  return Object.entries(map).map(([plotId, q]) => ({
    plotId,
    total: q?.totalTrajectories ?? null,
    valid: q?.validTrajectoryCount ?? null,
    invalid: q?.invalidTrajectoryCount ?? null,
    score: q?.qualityScore ?? null
  }))
})
const cellOrDash = (row, column, value) => (value == null ? '—' : value)
async function runTraj(task) {
  const seq = ++trajSeq
  traj.loading = true
  traj.error = null
  try {
    const data = await task()
    if (!analysisAlive.value || seq !== trajSeq) return
    traj.data = data && typeof data === 'object' ? data : null
    if (!traj.data) traj.error = { title: '后端未返回数据', message: '接口成功但响应为空，请稍后重试。' }
  } catch (err) {
    if (!analysisAlive.value || seq !== trajSeq) return
    traj.data = null
    traj.error = apiErrorOf(err, '轨迹分析加载失败。')
  } finally {
    if (analysisAlive.value && seq === trajSeq) traj.loading = false
  }
}
const loadTrajOverview = () => runTraj(getTrajectoryAnalysisOverviewData)
const loadTrajByRange = () => {
  // S15.5A：后端 /analysis/trajectory/time-range 用
  // @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") 解析 LocalDateTime；
  // 该格式是零填充的定长时间串，可直接按字典序比较先后。
  // 前端先拦住不完整或倒置的区间，避免把无效参数发给后端（后端空集合还会触发 SQL 异常 B11）。
  const [startTime, endTime] = trajRange.value || []
  if (!startTime || !endTime) {
    ElMessage.warning('请选择完整的开始与结束时间')
    return
  }
  if (String(startTime) > String(endTime)) {
    ElMessage.warning('开始时间不能晚于结束时间')
    return
  }
  runTraj(() => getTrajectoryAnalysisByTimeRange({ startTime, endTime }))
}

/* --- 地块轨迹质量：选择地块后查询聚合，不含原始轨迹点 --- */
const plotQual = reactive({ loading: false, error: null, data: null, plotId: '' })
let plotSeq = 0
const landOptions = ref([])
let landOptionsRequested = false
async function ensureLandOptions() {
  // S14.53C-6B：地块选项供轨迹质量分析使用（全局分析面板），仅管理员加载
  if (!adminAll.value || landOptionsRequested) return
  landOptionsRequested = true
  try {
    landOptions.value = await listLandOptions(50)
  } catch {
    // 保留空列表并在下拉旁提示；下次展开下拉时允许重试
    landOptionsRequested = false
  }
}
async function loadPlotQuality() {
  // S14.53C-6B：地块轨迹质量为全局分析，仅管理员可查询（面板已对其他角色隐藏）
  if (!adminAll.value) return
  const plotId = plotQual.plotId
  // S15.5A：清空选择也要让在途请求失效，否则旧请求返回后会把已清空的面板重新填回数据。
  const seq = ++plotSeq
  if (!plotId) {
    plotQual.data = null
    plotQual.error = null
    plotQual.loading = false
    return
  }
  plotQual.loading = true
  plotQual.error = null
  try {
    const data = await getTrajectoryQualityByPlot(plotId)
    if (!analysisAlive.value || seq !== plotSeq) return
    plotQual.data = data && typeof data === 'object' ? data : null
    if (!plotQual.data) plotQual.error = { title: '后端未返回数据', message: '接口成功但响应为空。' }
  } catch (err) {
    if (!analysisAlive.value || seq !== plotSeq) return
    plotQual.data = null
    plotQual.error = apiErrorOf(err, '地块轨迹质量加载失败。')
  } finally {
    if (analysisAlive.value && seq === plotSeq) plotQual.loading = false
  }
}
const plotQualityDetailRows = computed(() => {
  const d = plotQual.data
  if (!d) return []
  return [
    { label: '轨迹总数', value: d.totalTrajectories ?? null },
    { label: '有效轨迹数', value: d.validTrajectoryCount ?? null },
    { label: '无效轨迹数', value: d.invalidTrajectoryCount ?? null },
    { label: '平均作业面积（亩）', value: d.averageWorkArea ?? null }
  ]
})
const workTypeRows = computed(() => {
  const counts = plotQual.data?.workTypeDistribution || {}
  const areas = plotQual.data?.workTypeAreaDistribution || {}
  return Object.keys(counts).map((type) => ({ type, count: counts[type], area: areas[type] ?? null }))
})

/* --- 用户活跃统计：三项独立请求，失败项显示「—」并在告警中列出原因 --- */
const userStats = reactive({ loading: false, dau: null, lc: null, rc: null, failed: [] })
let userSeq = 0
async function loadUserStats() {
  const seq = ++userSeq
  userStats.loading = true
  userStats.failed = []
  const jobs = [
    ['今日活跃（DAU）', getStaticUserDauCount, 'dau'],
    ['登录次数（累计）', () => getStaticUserLoginCount(), 'lc'],
    ['注册用户数（累计）', () => getStaticUserRegisterCount(), 'rc']
  ]
  await Promise.all(jobs.map(async ([label, fn, key]) => {
    try {
      const v = await fn()
      if (!analysisAlive.value || seq !== userSeq) return
      const n = v == null || v === '' ? null : Number(v)
      userStats[key] = Number.isFinite(n) ? n : null
      if (userStats[key] == null) userStats.failed.push(`${label}：后端未返回数据`)
    } catch (err) {
      if (!analysisAlive.value || seq !== userSeq) return
      userStats[key] = null
      userStats.failed.push(`${label}：${classifyApiError(err, '加载失败').message}`)
    }
  }))
  if (analysisAlive.value && seq === userSeq) userStats.loading = false
}

/* --- 用户位置分布：聚合的地区访问次数与占比 --- */
const locStats = reactive({ loading: false, error: null, list: [] })
let locSeq = 0
async function loadLocationStats() {
  const seq = ++locSeq
  locStats.loading = true
  locStats.error = null
  try {
    const data = await getStaticUserLocationStats()
    if (!analysisAlive.value || seq !== locSeq) return
    // S15.5A：visitCount 缺失/非法时保留 null（图表显示缺口），不转换成真实的 0 次访问。
    locStats.list = (data || [])
      .map((r) => {
        const raw = r?.visitCount
        const n = raw == null || raw === '' ? null : Number(raw)
        return { name: r?.location || '未知', value: n !== null && Number.isFinite(n) ? n : null, pct: r?.percentage || '' }
      })
      .filter((r) => r.name)
  } catch (err) {
    if (!analysisAlive.value || seq !== locSeq) return
    locStats.list = []
    locStats.error = apiErrorOf(err, '位置分布加载失败。')
  } finally {
    if (analysisAlive.value && seq === locSeq) locStats.loading = false
  }
}
const locationOption = computed(() => {
  const list = [...locStats.list].sort((a, b) => (b.value ?? 0) - (a.value ?? 0)).slice(0, 10)
  return {
    grid: { left: 44, right: 36, top: 16, bottom: 40, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params) => {
        const p = params?.[0]
        if (!p) return ''
        const row = list[p.dataIndex]
        return `${row.name}<br/>访问次数：${row.value == null ? '—' : row.value}${row.pct ? `（${row.pct}）` : ''}`
      }
    },
    xAxis: {
      type: 'category',
      data: list.map((d) => d.name),
      axisTick: { show: false },
      axisLabel: { fontSize: 9, interval: 0, rotate: 30 }
    },
    yAxis: { type: 'value', name: '次', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
    series: [{
      name: '访问次数',
      type: 'bar',
      barWidth: 16,
      data: list.map((d) => d.value),
      itemStyle: { borderRadius: [3, 3, 0, 0], color: '#146b45' }
    }]
  }
})

function loadAnalysisAll() {
  // S14.53C-6B：轨迹分析/用户统计/位置分布均为全局指标，仅管理员加载
  if (!adminAll.value) return
  loadTrajOverview()
  loadUserStats()
  loadLocationStats()
}

onMounted(() => { if (canLoadReport.value) load(); loadRegion(); loadAnalysisAll() })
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

/* S13.30 区域统计图表 */
const provinceOption = computed(() => {
  const list = [...region.value.series.provincePlots].sort((a, b) => (b.value ?? 0) - (a.value ?? 0))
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
      data: list.map((d) => d.value),
      itemStyle: { borderRadius: [3, 3, 0, 0], color: '#146b45' }
    }]
  }
})
const provinceDetailOption = computed(() => {
  const list = [...drilldownData.value].sort((a, b) => (b.value ?? 0) - (a.value ?? 0))
  return {
    grid: { left: 80, right: 36, top: 16, bottom: 24, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: { type: 'value', name: '块', nameTextStyle: { fontSize: 10, color: '#8b9992' }, splitLine: { lineStyle: { color: '#eef3f0' } } },
    yAxis: { type: 'category', data: list.map((d) => d.name), axisTick: { show: false }, axisLabel: { fontSize: 10 } },
    series: [{
      name: '地块数量',
      type: 'bar',
      barWidth: 12,
      data: list.map((d) => d.value),
      itemStyle: { borderRadius: [0, 4, 4, 0], color: '#1fae6b' }
    }]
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
/* S13.30 区域统计样式 */
.ss-note {
  margin: 10px 0 0;
  font-size: 11px;
  line-height: 1.7;
  color: var(--text-3, #93a19a);
}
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
/* S14.18A 数据分析样式 */
.traj-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.traj-toolbar .opt-sub {
  float: right;
  margin-left: 12px;
  font-size: 11px;
  color: var(--text-3, #93a19a);
}
.traj-loading {
  min-height: 140px;
}
.traj-summary {
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: var(--surface-2);
  font-size: 12px;
  color: var(--text-2);
  margin-bottom: 10px;
}
.traj-summary b {
  color: var(--brand-700);
}
.traj-sep {
  margin: 0 6px;
  color: var(--text-3, #93a19a);
}
.wt-title {
  margin: 10px 0 6px;
  font-size: 12px;
  font-weight: 650;
  color: var(--text-2);
}
.us-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}
.us-item {
  padding: 14px 10px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--surface-2);
  text-align: center;
}
.us-value {
  font-size: 22px;
  font-weight: 700;
  color: var(--brand-700);
}
.us-label {
  margin-top: 4px;
  font-size: 11.5px;
  color: var(--text-3, #93a19a);
}
@media (max-width: 1280px) {
  .report-bottom {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
