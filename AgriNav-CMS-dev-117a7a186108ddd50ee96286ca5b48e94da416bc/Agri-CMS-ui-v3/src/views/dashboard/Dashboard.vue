<template>
  <div class="page overview" v-loading="loading">
    <section class="overview-hero">
      <header class="overview-head">
        <div class="overview-title">
          <h1>运营总览</h1>
          <template v-if="updatedAt">
            <i class="overview-divider" aria-hidden="true" />
            <span class="overview-update">{{ todayLabel }} <em>更新于 {{ updatedAt }}</em></span>
          </template>
        </div>
        <div class="overview-actions">
          <button type="button" :disabled="loading" @click="load"><el-icon><Refresh /></el-icon>刷新</button>
          <button type="button" class="analyse" @click="store.openAssistant('MA-04')"><el-icon><MagicStick /></el-icon>AI 运营分析</button>
        </div>
      </header>
      <div v-if="adminAll" class="ops-strip">
        <button v-for="o in opsItems" :key="o.path" type="button" class="ops-item" :title="o.hint" @click="router.push(o.path)">
          <span class="ops-label"><i :class="o.tone" />{{ o.label }}</span>
          <span class="ops-total">{{ o.value }}<small>{{ o.unit }}</small></span>
          <el-icon class="ops-arrow"><ArrowRight /></el-icon>
        </button>
      </div>
    </section>

    <section v-if="adminAll" class="metric-groups" aria-label="运营指标">
      <div v-for="group in metricGroups" :key="group.title" class="metric-group card" :class="group.tone">
        <div class="metric-title">
          <el-icon><component :is="group.icon" /></el-icon>{{ group.title }}
        </div>
        <div class="metric-pair">
          <div v-for="item in group.items" :key="item.label" class="metric" :title="item.hint">
            <span>{{ item.label }}</span>
            <div class="metric-value">{{ item.value }}<small>{{ item.unit }}</small></div>
          </div>
        </div>
      </div>
    </section>

    <!-- S15.4 队长工作台：全部数据来自后端已按片区过滤的真实接口，逐模块错误隔离 -->
    <template v-if="tlUser">
      <div class="grid stat-grid mt-3">
        <StatCard label="本片区地块" :value="leaderLandCount" unit="块" icon="MapLocation"
          :foot="leaderFoot('lands')" />
        <StatCard label="本片区农机" :value="leaderMachineTotal" unit="台" icon="Van" tone="blue"
          :foot="leaderFoot('machines')" />
        <StatCard label="本片区作业需求" :value="leaderTaskTotal" unit="项" icon="Document" tone="blue"
          :foot="leaderFoot('tasks')" />
        <StatCard label="派单完成率" :value="leaderCompletion" unit="%" icon="CircleCheck" tone="amber"
          :foot="leaderFoot('dispatch')" />
        <StatCard label="待初核复核" :value="leaderReviewPending" unit="单" icon="View" tone="amber"
          :foot="leaderFoot('review')" />
        <StatCard label="作业异常率" :value="leaderAbnormalRate" unit="%" icon="Warning" tone="red"
          :foot="leaderFoot('report')" />
      </div>
      <el-alert v-if="leaderModuleErrors.length" class="mt-3" type="warning" :closable="false" show-icon
        title="部分片区数据加载失败">
        <ul class="err-list">
          <li v-for="item in leaderModuleErrors" :key="item.key">{{ item.label }}：{{ item.error.message }}</li>
        </ul>
      </el-alert>
    </template>

    <!-- S14.53C-6B：finance 与未识别角色——Dashboard 全部为非财务/未确认数据范围指标，暂不可用 -->
    <el-alert v-if="financeUser" class="mt-3" type="info" :closable="false" show-icon
      title="当前角色为财务人员，运营总览暂不可用"
      description="运营总览包含地块、农机、作业等非财务业务数据，按角色数据范围规则不向财务人员展示，也不发起相关数据请求。结算相关统计请使用「统计报表」。" />

    <div v-if="fatalError" class="mt-3">
      <el-alert type="error" :closable="false" show-icon :title="fatalError">
        <el-button size="small" @click="load">重新加载</el-button>
      </el-alert>
    </div>

    <div v-if="moduleErrors.length" class="mt-3">
      <el-alert type="error" :closable="false" show-icon title="部分数据模块加载失败">
        <ul class="err-list">
          <li v-for="item in moduleErrors" :key="item.key">{{ item.label }}：{{ item.error.message }}</li>
        </ul>
        <el-button size="small" @click="load">重新加载</el-button>
      </el-alert>
    </div>

    <!-- S15.4 队长业务快捷入口：均为队长授权页面，路由与 router/index.js 保持一致 -->
    <div class="quick-actions mt-3" v-if="tlUser">
      <div class="card quick-card" @click="$router.push('/lands')">
        <div class="quick-icon"><el-icon><MapLocation /></el-icon></div>
        <div><div class="quick-title">本片区地块</div><div class="quick-desc">查看片区地块档案与边界</div></div>
      </div>
      <div class="card quick-card" @click="$router.push('/machines')">
        <div class="quick-icon blue"><el-icon><Van /></el-icon></div>
        <div><div class="quick-title">本片区农机</div><div class="quick-desc">上架状态与作业能力查询</div></div>
      </div>
      <div class="card quick-card" @click="$router.push('/dispatch')">
        <div class="quick-icon"><el-icon><Promotion /></el-icon></div>
        <div><div class="quick-title">派单调度</div><div class="quick-desc">本片区作业派发与跟踪</div></div>
      </div>
      <div class="card quick-card" @click="$router.push('/workorders')">
        <div class="quick-icon"><el-icon><Tickets /></el-icon></div>
        <div><div class="quick-title">核算复核</div><div class="quick-desc">作业记录初核与异常处理</div></div>
      </div>
      <div class="card quick-card" @click="$router.push('/reports')">
        <div class="quick-icon"><el-icon><TrendCharts /></el-icon></div>
        <div><div class="quick-title">片区报表</div><div class="quick-desc">作业进度与效率分析</div></div>
      </div>
      <div class="card quick-card" @click="store.openAssistant('MA-01')">
        <div class="quick-icon"><el-icon><ChatDotRound /></el-icon></div>
        <div><div class="quick-title">调度建议</div><div class="quick-desc">MA-01 智能体辅助决策</div></div>
      </div>
    </div>

    <div v-if="adminAll || tlUser" class="mt-3 dash-split" :class="{ 'map-only': tlUser }">
      <PanelCard class="map-card" title="作业分布" :sub="mapSub">
        <template #extra>
          <button class="panel-link" type="button" @click="router.push(tlUser ? '/lands' : '/monitor')">
            {{ tlUser ? '查看地块' : '实时监控' }}<el-icon><ArrowRight /></el-icon>
          </button>
        </template>
        <FarmMap v-if="lands.length || locatedMachines.length" :lands="lands" :machines="locatedMachines" :height="318"
          @select-land="goLand" @select-machine="goMachine" />
        <el-empty v-else-if="!loading" description="暂无可展示的地块或农机" :image-size="80" />
      </PanelCard>

      <PanelCard v-if="adminAll" class="jobs-card" title="作业动态" :sub="workingSub">
        <template #extra>
          <button type="button" class="panel-link" @click="router.push('/dispatch')">作业调度<el-icon><ArrowRight /></el-icon></button>
        </template>
        <div class="jobs-tabs">
          <button v-for="tab in jobTabs" :key="tab.status" type="button" :aria-pressed="tab.status === jobStatus"
            @click="jobStatus = tab.status">{{ tab.label }}</button>
        </div>
        <el-alert v-if="currentJobs.error" type="warning" :closable="false" show-icon :title="currentJobs.error" />
        <ul v-else-if="currentJobs.list.length" class="jobs-list">
          <li v-for="w in currentJobs.list" :key="w.id">
            <span class="job-symbol"><el-icon><component :is="jobStatus === 'ACCEPTED' ? Timer : CircleCheck" /></el-icon></span>
            <div class="job-main">
              <strong :title="w.farmWorkName">{{ w.farmWorkName || w.workTypeName || w.dispatchNo || '未命名作业' }}</strong>
              <span :title="w.machineName">{{ w.assigneeNick || w.assigneeName || '未指定机手' }} · {{ w.machineName || '未指定农机' }}</span>
            </div>
            <div class="job-time" :title="'派单时间 ' + (w.dispatchTime || '—')">
              <span>{{ jobStatus === 'ACCEPTED' ? '截止时间' : '完成时间' }}</span>
              <time>{{ jobTime(w) }}</time>
            </div>
          </li>
        </ul>
        <el-empty v-else-if="!loading" :description="jobStatus === 'ACCEPTED' ? '当前没有进行中的派单' : '暂无已完成派单'" :image-size="72" />
      </PanelCard>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { MagicStick, Refresh, Promotion, Tickets, TrendCharts, ChatDotRound, ArrowRight, Timer, CircleCheck, MapLocation, Van } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import { getDashboard, getLeaderDashboard, getDispatchStats, listAgentAlerts, listReviewRequests, listDispatches } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatCard from '@/components/StatCard.vue'
import FarmMap from '@/components/FarmMap.vue'

const store = useAppStore()
const router = useRouter()

/* S14.53C-6B：三角色数据范围标志（与 api.js getDashboard 内部门禁口径一致，双层防御） */
const adminAll = computed(() => isAdminUser())
const tlUser = computed(() => !adminAll.value && isTeamLeader())
const financeUser = computed(() => isFinance())
const loading = ref(false)
const data = ref(null)
const fatalError = ref(null)

/* S15.4 队长工作台真实片区数据（来自 getLeaderDashboard 聚合的真实接口） */
const leaderData = ref(null)
const numOrDash = (v) => (v === null || v === undefined ? '—' : String(v))
const pctOrDash = (v) => (v === null || v === undefined || !Number.isFinite(Number(v)) ? '—' : Number(v).toFixed(1))
// 地块总数只用后端 ledger/summary 的 total，不用地图已加载条数冒充总数（与 admin 口径一致）
const leaderLandCount = computed(() => numOrDash(leaderData.value?.lands?.total))
const leaderMachineTotal = computed(() => numOrDash(leaderData.value?.machines?.total))
const leaderTaskTotal = computed(() => numOrDash(leaderData.value?.tasks?.total))
const leaderCompletion = computed(() => pctOrDash(leaderData.value?.dispatch?.stats?.completionRate))
const leaderReviewPending = computed(() => numOrDash(leaderData.value?.review?.pending))
const leaderAbnormalRate = computed(() => pctOrDash(leaderData.value?.report?.kpi?.abnormalRate))
const leaderModuleErrors = computed(() => {
  const d = leaderData.value
  if (!d) return []
  return [
    { key: 'lands', label: '本片区地块', error: d.lands?.error },
    { key: 'machines', label: '本片区农机', error: d.machines?.error },
    { key: 'tasks', label: '作业需求', error: d.tasks?.error },
    { key: 'dispatch', label: '派单统计', error: d.dispatch?.error },
    { key: 'review', label: '复核申请', error: d.review?.error },
    { key: 'report', label: '生产统计', error: d.report?.error }
  ].filter((i) => i.error)
})
function leaderFoot(key) {
  const errors = {
    lands: leaderData.value?.lands?.error,
    machines: leaderData.value?.machines?.error,
    tasks: leaderData.value?.tasks?.error,
    dispatch: leaderData.value?.dispatch?.error,
    review: leaderData.value?.review?.error,
    report: leaderData.value?.report?.error
  }
  if (errors[key]) return '接口不可用'
  return ''
}

const lands = computed(() => data.value?.lands?.list || [])
const machines = computed(() => data.value?.machines?.list || [])
const locatedMachines = computed(() => machines.value.filter((m) => m.pos || m.lnglat))

function fmtNumber(value, digits = 1) {
  if (value === null || value === undefined || value === '') return '—'
  const n = Number(value)
  if (!Number.isFinite(n)) return '—'
  return n.toLocaleString('zh-CN', { maximumFractionDigits: digits })
}

// 地块总数来自独立统计接口（ledger total 优先、summary 回退），未知时明确显示“未知”，
// 禁止用地图已加载条数（lands.length）代替总数
const landCount = computed(() => {
  if (data.value?.lands?.error) return '—'
  const total = data.value?.lands?.total
  if (total === null || total === undefined) return '未知'
  return String(total)
})
const landsFoot = computed(() => {
  if (data.value?.lands?.error) return '不可用'
  const total = data.value?.lands?.total
  if (total === null || total === undefined) {
    return data.value?.lands?.countError?.message || '地块总数暂不可用'
  }
  return '数据范围：当前账号可见地块'
})

const areaText = computed(() => (data.value?.totalArea?.error ? '—' : fmtNumber(data.value?.totalArea?.value)))
const areaFoot = computed(() => {
  if (data.value?.totalArea?.error) return data.value.totalArea.error.message
  if (data.value?.totalArea?.value === null) return '暂无数据'
  return '全量地块面积统计'
})

const machineTotalText = computed(() => (data.value?.machines?.error ? '—' : fmtNumber(data.value?.machines?.total, 0)))
const listedText = computed(() => (data.value?.machines?.error ? '—' : fmtNumber(data.value?.machines?.listedCount, 0)))
const machineFoot = computed(() => {
  if (data.value?.machines?.error) return data.value.machines.error.message
  if (data.value?.machines?.truncated) return '数据未完整加载，实际可能更多'
  return '管理员全量 / 其他账号本人'
})

const completionText = computed(() => {
  if (data.value?.completionRate?.error) return '—'
  return fmtNumber(data.value?.completionRate?.value)
})
const completionFoot = computed(() => {
  if (data.value?.completionRate?.error) return data.value.completionRate.error.message
  if (data.value?.completionRate?.value === null) return '暂无数据'
  const d = data.value?.completionRate
  // 状态口径：3 = 已完成，1 = 已下架（不计入分子）
  const counts = d?.total
    ? `已完成 ${d.finished} / ${d.total} 单`
    : '已完成 / 全部（不含已删除）'
  return counts
})

const moduleErrors = computed(() => {
  if (!data.value) return []
  const items = [
    { key: 'lands', label: '地块', error: data.value.lands?.error },
    { key: 'landCount', label: '地块总数', error: data.value.lands?.countError },
    { key: 'machines', label: '农机', error: data.value.machines?.error },
    { key: 'area', label: '地块总面积', error: data.value.totalArea?.error },
    { key: 'completion', label: '作业完成率', error: data.value.completionRate?.error },
  ]
  return items.filter((i) => i.error)
})

const mapSub = computed(() => {
  if (!data.value) return '地图加载中'
  if (data.value?.lands?.error && data.value?.machines?.error) return '地图数据暂不可用'
  // 展示条数与总数分别声明；总数未知时明确写“未知”，不伪造数字
  const total = data.value?.lands?.total
  const totalText = (total === null || total === undefined) ? '未知' : String(total)
  // S14.53C-6B：team_leader 农机按角色门禁不加载，副标题只声明地块范围，避免“0 台”误导
  if (tlUser.value) return `地图展示 ${lands.value.length} 块 / 共 ${totalText} 块`
  const location = data.value.machines?.error ? '农机数据暂不可用'
    : locatedMachines.value.length ? `${locatedMachines.value.length} 台农机有定位` : '暂无农机定位'
  return `已展示 ${lands.value.length} / ${totalText} 块地块 · ${location}`
})

const updatedAt = ref('')
const todayLabel = computed(() => {
  const now = new Date()
  const weekdays = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']
  return `${now.getMonth() + 1}月${now.getDate()}日${weekdays[now.getDay()]}`
})
const ops = ref({})
const opsItems = computed(() => [
  { label: '进行中作业', value: ops.value.working ?? '—', unit: '单', tone: 'green', path: '/monitor', hint: '查看实时作业监控' },
  { label: '超时未完成', value: ops.value.timeout ?? '—', unit: '单', tone: 'amber', path: '/dispatch', hint: '查看作业调度' },
  { label: '待处理异常', value: ops.value.alertPending ?? '—', unit: '条', tone: 'red', path: '/agent/alerts', hint: '查看异常工单' },
  { label: '待复核', value: ops.value.reviewPending ?? '—', unit: '单', tone: 'blue', path: '/workorders', hint: '待初核和待终审的复核申请' }
])
const metricGroups = computed(() => [
  { title: '地块资源', icon: MapLocation, tone: 'land', items: [
    { label: '地块总数', value: landCount.value, unit: '块', hint: landsFoot.value },
    { label: '地块总面积', value: areaText.value, unit: '亩', hint: areaFoot.value }
  ] },
  { title: '农机资源', icon: Van, tone: 'fleet', items: [
    { label: '农机总数', value: machineTotalText.value, unit: '台', hint: machineFoot.value },
    { label: '已上架农机', value: listedText.value, unit: '台', hint: '按农机档案的上架状态统计' }
  ] },
  { title: '任务进度', icon: TrendCharts, tone: 'progress', items: [
    { label: '农活完成率', value: completionText.value, unit: '%', hint: completionFoot.value },
    { label: '派单完成率', value: pctOrDash(ops.value.dispatchRate), unit: '%', hint: '已完成派单占全部派单的比例' }
  ] }
])

const jobTabs = [
  { status: 'ACCEPTED', label: '进行中' },
  { status: 'COMPLETED', label: '已完成' }
]
const jobStatus = ref('ACCEPTED')
const jobs = ref({})
const currentJobs = computed(() => jobs.value[jobStatus.value] || { list: [] })
const workingSub = computed(() => {
  const count = currentJobs.value.total
  return count == null ? '' : count > 4 ? `共 ${count} 单 · 按派单时间展示最近 4 单` : `共 ${count} 单`
})
function jobTime(row) {
  const value = jobStatus.value === 'ACCEPTED' ? row.deadline : row.completeTime
  return value ? value.slice(5, 16).replace('T', ' ') : '—'
}

async function loadOps() {
  const [dispatch, alerts, reviews, ...pages] = await Promise.all([
    getDispatchStats().catch(() => null),
    listAgentAlerts({ pageNum: 1, pageSize: 1, status: 'PENDING' }).catch(() => null),
    listReviewRequests({ pageNum: 1, pageSize: 1000 }).catch(() => null),
    ...jobTabs.map(({ status }) => listDispatches({ status, pageNum: 1, pageSize: 4 })
      .catch(() => ({ list: [], error: '派单加载失败，请刷新重试' })))
  ])
  ops.value = {
    working: dispatch?.accepted,
    timeout: dispatch?.timeout,
    alertPending: alerts?.total,
    reviewPending: reviews?.filter((r) => r.status === 0 || r.status === 1).length,
    dispatchRate: dispatch?.completionRate
  }
  jobs.value = Object.fromEntries(jobTabs.map(({ status }, i) => [status, pages[i]]))
  if (!updatedAt.value && !pages[0].error && !pages[0].list.length && pages[1].list.length) jobStatus.value = 'COMPLETED'
}

async function load() {
  // S14.53C-6B / S15.4：finance 及未识别角色不发起任何 Dashboard 数据请求（api.js 层已同步门禁）。
  // team_leader 走 getLeaderDashboard（真实片区接口聚合），admin 走原 getDashboard（全局指标）。
  if (loading.value || (!adminAll.value && !tlUser.value)) return
  loading.value = true
  fatalError.value = null
  try {
    if (tlUser.value) {
      leaderData.value = await getLeaderDashboard()
      // 队长地图复用地块列表（后端按片区过滤）；农机无片区范围，传空数组避免误导。
      data.value = {
        lands: { list: leaderData.value.lands?.list || [], total: leaderData.value.lands?.total },
        machines: { list: [] }
      }
    } else {
      const [summary] = await Promise.all([getDashboard(), loadOps()])
      data.value = summary
    }
    updatedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
  } catch (err) {
    fatalError.value = '运营数据加载失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

function goLand(land) {
  router.push(land?.id ? `/lands?focus=${land.id}` : '/lands')
}
function goMachine() {
  router.push('/machines')
}

onMounted(load)
</script>

<style scoped>
.overview { container-type: inline-size; }
.overview-hero {
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  min-height: 210px;
  border-radius: 20px;
  padding: 22px 28px 19px;
  box-sizing: border-box;
  color: #fff;
  background:
    linear-gradient(90deg, rgba(4, 38, 28, 0.96) 0%, rgba(5, 45, 32, 0.86) 26%, rgba(6, 48, 34, 0.5) 56%, rgba(6, 42, 30, 0.24) 100%),
    linear-gradient(180deg, rgba(3, 28, 20, 0.06) 0%, rgba(3, 28, 20, 0.28) 100%),
    url('/images/login-bg.jpg') 38% 38% / cover no-repeat;
  box-shadow: 0 8px 24px rgba(11, 52, 37, 0.14);
}
.overview-head, .overview-title, .overview-actions, .ops-label, .overview-actions button, .metric-title, .panel-link, .jobs-tabs {
  display: flex;
  align-items: center;
  gap: 8px;
}
.overview-head { position: relative; justify-content: space-between; flex-wrap: wrap; }
.overview-title { gap: 14px; flex-wrap: wrap; }
.overview-title h1 { color: white; font-size: 24px; letter-spacing: .5px; line-height: 1.35; }
.overview-divider { width: 1px; height: 16px; background: rgba(255, 255, 255, 0.38); }
.overview-update { display: inline-flex; align-items: center; gap: 9px; font-size: 13px; color: #d9ebe2; }
.overview-update em { font-style: normal; color: #c1ddd0; }
.overview button { cursor: pointer; font-family: inherit; border: 0; }
.overview-actions button { padding: 8px 13px; border-radius: 9px; background: #ffffff18; color: white; font-size: 13px; font-weight: 550; }
.overview-actions .analyse { background: #e0f9db; color: #0a4932; }
.overview-actions button:hover { background: #fff; color: #0a4932; }
.ops-strip { position: relative; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); margin-top: 20px; padding-top: 16px; border-top: 1px solid #ffffff2b; }
.ops-item { position: relative; display: grid; gap: 7px; color: #fff; text-align: left; padding: 5px 28px; background: transparent; }
.ops-item:first-child { padding-left: 0; }
.ops-item + .ops-item { border-left: 1px solid #ffffff29; }
.ops-item:hover { background: #ffffff09; }
.ops-label { color: #e2f1e9; font-size: 13px; }
.ops-label i { width: 7px; height: 7px; border-radius: 50%; background: #88e3a9; }
.ops-label .red { background: #ff998a; }
.ops-label .amber { background: #ffcc79; }
.ops-label .blue { background: #99cefc; }
.ops-total, .metric-value { font-weight: 650; font-size: 28px; line-height: 1.18; font-variant-numeric: tabular-nums; letter-spacing: -.6px; }
.ops-total small, .metric-value small { font-size: 12px; font-weight: 400; margin-left: 5px; letter-spacing: 0; color: #c4e0d4; }
.ops-arrow { position: absolute; top: calc(50% - 7px); right: 20px; color: #b2d8c7; }
.ops-item:hover .ops-arrow { transform: translateX(3px); color: white; }
.metric-groups, .dash-split { display: grid; gap: 14px; margin-top: 14px; }
.metric-groups { grid-template-columns: repeat(3, minmax(0, 1fr)); }
.metric-group { padding: 16px 19px 18px; min-width: 0; }
.metric-title { color: var(--text-1); font-weight: 650; font-size: 14px; }
.metric-title .el-icon, .quick-icon { display: grid; place-items: center; width: 29px; height: 29px; border-radius: 9px; font-size: 17px; color: var(--brand-700); background: #e7f6ed; }
.fleet .el-icon, .quick-icon.blue { color: #315fac; background: #edf3ff; }
.progress .el-icon { color: #aa6514; background: #fff3dd; }
.metric-pair { display: grid; grid-template-columns: .94fr 1.06fr; margin-top: 12px; }
.metric { color: var(--text-2); font-size: 12px; }
.metric + .metric { border-left: 1px solid var(--border); padding-left: clamp(12px, 1.7cqw, 28px); }
.metric-value { color: var(--text-1); font-size: clamp(19px, 2cqw, 27px); margin-top: 5px; overflow-wrap: anywhere; }
.metric-value small { color: var(--text-2); }
.dash-split { grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr); }
.dash-split.map-only { grid-template-columns: minmax(0, 1fr); }
.dash-split :deep(.panel-head) { padding: 17px 19px 0; }
.dash-split :deep(.panel-title) { font-size: 16px; gap: 9px; }
.dash-split :deep(.panel-title .dot) { height: 15px; width: 4px; border-radius: 3px; background: var(--brand-600); }
.dash-split :deep(.panel-sub) { font-size: 12px; margin-top: 4px; color: var(--text-2); }
.dash-split :deep(.panel-body) { padding: 14px 19px 18px; }
.panel-link { color: var(--brand-700); font-size: 13px; white-space: nowrap; font-weight: 550; background: none; padding: 6px 0; gap: 4px; }
.panel-link:hover { color: var(--brand-500); }
.jobs-tabs { padding: 3px; background: var(--surface-3); border-radius: 9px; }
.jobs-tabs button { flex: 1; padding: 7px; font-size: 12px; border-radius: 7px; background: none; color: var(--text-2); }
.jobs-tabs button[aria-pressed=true] { background: #fff; color: var(--brand-700); box-shadow: 0 1px 4px #153e2b19; font-weight: 650; }
.jobs-list { list-style: none; margin: 6px 0 0; padding: 0; }
.jobs-list li { display: flex; align-items: center; gap: 12px; min-height: 68px; }
.jobs-list li + li { border-top: 1px solid var(--border); }
.job-symbol { display: grid; place-items: center; flex: 0 0 32px; height: 32px; background: var(--brand-50); color: var(--brand-600); border-radius: 50%; font-size: 17px; }
.job-main, .job-time { display: grid; gap: 3px; font-size: 12px; color: var(--text-2); }
.job-main { min-width: 0; flex: 1; }
.job-main > * { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.job-main strong { color: var(--text-1); font-size: 13px; font-weight: 600; }
.job-time { text-align: right; color: #718078; font-size: 11px; }
.job-time time { font-variant-numeric: tabular-nums; font-size: 12px; color: var(--text-2); }
.stat-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
.quick-actions { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.quick-card { display: flex; align-items: center; gap: 12px; padding: 14px 16px; cursor: pointer; }
.quick-card:hover { border-color: var(--brand-500); }
.quick-title { font-size: 13px; font-weight: 600; }
.quick-desc { font-size: 11.5px; color: var(--text-2); margin-top: 2px; }
.err-list { margin: 6px 0; padding-left: 18px; font-size: 12px; line-height: 1.7; }
@container (max-width: 920px) {
  .dash-split { grid-template-columns: minmax(0, 1fr); }
  .metric-group { padding: 13px; }
  .ops-item { padding-left: 14px; }
  .ops-arrow { right: 10px; }
}
@container (max-width: 775px) {
  .metric-groups { grid-template-columns: 1fr; gap: 9px; }
  .metric-group { display: grid; grid-template-columns: 1fr 2fr; align-items: center; }
  .metric-pair { margin-top: 0; }
  .ops-strip, .quick-actions, .stat-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); row-gap: 14px; }
  .ops-item:nth-child(odd) { border: 0; padding-left: 0; }
  .overview-hero { padding: 16px; }
}
@container (max-width: 480px) {
  .metric-group, .quick-actions { grid-template-columns: 1fr; }
  .metric-pair { margin-top: 10px; }
  .ops-arrow, .job-symbol { display: none; }
  .overview-title { gap: 8px; }
  .ops-item { padding-right: 0; }
  .dash-split :deep(.panel-head) { flex-wrap: wrap; }
}
</style>
