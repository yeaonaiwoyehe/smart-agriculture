<template>
  <div class="page" v-loading="loading">
    <PageHeader title="运营总览" desc="地块 · 农机 · 作业数据概览">
      <template #actions>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-button type="primary" :icon="MagicStick" @click="store.openAssistant('MA-04')">AI 运营分析</el-button>
      </template>
    </PageHeader>

    <!-- admin：运营总览原有全局指标，保持既有行为不变 -->
    <div class="grid stat-grid" v-if="adminAll">
      <StatCard label="地块总数" :value="landCount" unit="块" icon="MapLocation" :foot="landsFoot" />
      <StatCard label="地块总面积" :value="areaText" unit="亩" icon="DataLine" :foot="areaFoot" />
      <StatCard label="农机总数" :value="machineTotalText" unit="台" icon="Van" tone="blue" :foot="machineFoot" />
      <StatCard label="已上架农机" :value="listedText" unit="台" icon="Van" tone="blue"
        foot="上架状态，非实时在线" />
      <StatCard label="作业完成率" :value="completionText" unit="%" icon="CircleCheck" tone="amber"
        :foot="completionFoot" />
      <StatCard label="用户活跃率" :value="activeText" unit="%" icon="DataLine" tone="amber" :foot="activeFoot" />
      <StatCard label="Agent 交互审计记录数" :value="agentAuditText" unit="条" icon="Tickets"
        :foot="agentAuditFoot" />
    </div>

    <!-- S15.4 队长工作台：全部数据来自后端已按片区过滤的真实接口，逐模块错误隔离 -->
    <template v-if="tlUser">
      <el-alert class="mt-3" type="info" :closable="false" show-icon
        title="片区生产工作台"
        :description="`当前展示所属片区（${districtScope}）的真实业务数据；统计范围由后端按当前账号片区过滤，全局指标与实时位置暂不可用。`" />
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

    <!-- admin 快捷入口：保持既有行为（原路径不改动，避免改变现有交互） -->
    <div class="quick-actions mt-3" v-else-if="!financeUser">
      <div class="card quick-card" @click="$router.push('/land')">
        <div class="quick-icon"><el-icon><MapLocation /></el-icon></div>
        <div><div class="quick-title">地块管理</div><div class="quick-desc">查看地块档案与测绘边界</div></div>
      </div>
      <div class="card quick-card" @click="$router.push('/machinery')">
        <div class="quick-icon blue"><el-icon><Van /></el-icon></div>
        <div><div class="quick-title">农机管理</div><div class="quick-desc">上架状态与作业能力查询</div></div>
      </div>
    </div>

    <!-- 地图：team_leader 仅加载片区地块（农机/热力已按角色门禁）；finance 整体隐藏 -->
    <div class="mt-3" v-if="!financeUser">
      <PanelCard title="地图化作业分布" :sub="mapSub" flush>
        <template #extra>
          <el-button text size="small" @click="$router.push('/monitor')">实时监控 →</el-button>
        </template>
        <div v-if="mapErrors.length" class="pad-alert">
          <el-alert type="warning" :closable="false" show-icon title="部分地图数据加载失败">
            <ul class="err-list">
              <li v-for="item in mapErrors" :key="item.key">{{ item.label }}：{{ item.error.message }}</li>
            </ul>
          </el-alert>
        </div>
        <FarmMap :lands="lands" :machines="machines" :heat="heatPoints" :height="360"
          @select-land="goLand" @select-machine="goMachine" />
        <div v-if="!mapErrors.length && !lands.length && !machines.length && !heatPoints.length" class="pad-empty">
          <el-empty description="暂无地块、农机或热力数据" />
        </div>
      </PanelCard>
    </div>

  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { MagicStick, Refresh, Promotion, Tickets, TrendCharts, ChatDotRound, View, Warning, Document } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import { getDashboard, getLeaderDashboard } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatCard from '@/components/StatCard.vue'
import FarmMap from '@/components/FarmMap.vue'

const store = useAppStore()
const router = useRouter()

/* S14.53C-6B：三角色数据范围标志（与 api.js getDashboard 内部门禁口径一致，双层防御） */
const adminAll = computed(() => isAdminUser())
const tlUser = computed(() => !adminAll.value && isTeamLeader())
const financeUser = computed(() => isFinance())
// 队长所属片区来自 /getInfo.departmentNames（真实字段），仅用于范围说明文案，不参与过滤。
const districtScope = computed(() => (store.departmentNames?.length ? store.departmentNames.join('、') : '所属片区'))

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
  const notes = {
    lands: '后端按片区 deptId 过滤',
    machines: '后端按片区成员过滤',
    tasks: '后端按片区成员过滤',
    dispatch: '本片区机手派单统计',
    review: '后端按片区手机号过滤',
    report: '后端按片区手机号过滤'
  }
  return notes[key] || ''
}

const lands = computed(() => data.value?.lands?.list || [])
const machines = computed(() => data.value?.machines?.list || [])
const heatPoints = computed(() => data.value?.heat?.points || [])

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
  return '全量农活完成率'
})

const activeText = computed(() => {
  if (data.value?.activeRate?.error) return '—'
  return fmtNumber(data.value?.activeRate?.value)
})
const activeFoot = computed(() => {
  if (data.value?.activeRate?.error) return data.value.activeRate.error.message
  if (data.value?.activeRate?.value === null) return '暂无数据'
  return '当日活跃用户占比'
})

const agentAuditText = computed(() => {
  if (data.value?.agentAudit?.error) return '—'
  return fmtNumber(data.value?.agentAudit?.total, 0)
})
const agentAuditFoot = computed(() => {
  if (data.value?.agentAudit?.error) return data.value.agentAudit.error.message
  if (data.value?.agentAudit?.total === null) return '暂无数据'
  return '审计记录数，不是工具调用次数'
})

const moduleErrors = computed(() => {
  if (!data.value) return []
  const items = [
    { key: 'lands', label: '地块', error: data.value.lands?.error },
    { key: 'landCount', label: '地块总数', error: data.value.lands?.countError },
    { key: 'machines', label: '农机', error: data.value.machines?.error },
    { key: 'heat', label: '热力', error: data.value.heat?.error },
    { key: 'area', label: '地块总面积', error: data.value.totalArea?.error },
    { key: 'completion', label: '作业完成率', error: data.value.completionRate?.error },
    { key: 'active', label: '用户活跃率', error: data.value.activeRate?.error },
    { key: 'agentAudit', label: 'Agent 审计', error: data.value.agentAudit?.error }
  ]
  return items.filter((i) => i.error)
})

const mapErrors = computed(() => moduleErrors.value.filter((i) => ['lands', 'machines', 'heat'].includes(i.key)))

const mapSub = computed(() => {
  if (!data.value) return '地图加载中'
  if (data.value?.lands?.error && data.value?.machines?.error) return '地图数据暂不可用'
  // 展示条数与总数分别声明；总数未知时明确写“未知”，不伪造数字
  const total = data.value?.lands?.total
  const totalText = (total === null || total === undefined) ? '未知' : String(total)
  // S14.53C-6B：team_leader 农机/热力按角色门禁不加载，副标题只声明地块范围，避免“0 台/0 个”误导
  if (tlUser.value) return `地图展示 ${lands.value.length} 块 / 共 ${totalText} 块（片区数据范围，农机与热力暂不展示）`
  return `地图展示 ${lands.value.length} 块 / 共 ${totalText} 块 · ${data.value?.machines?.listedCount ?? 0} 台已上架农机 · ${heatPoints.value.length} 个热力点`
})

async function load() {
  // S14.53C-6B / S15.4：finance 及未识别角色不发起任何 Dashboard 数据请求（api.js 层已同步门禁）。
  // team_leader 走 getLeaderDashboard（真实片区接口聚合），admin 走原 getDashboard（全局指标）。
  if (financeUser.value) return
  loading.value = true
  fatalError.value = null
  try {
    if (tlUser.value) {
      leaderData.value = await getLeaderDashboard()
      // 队长地图复用地块列表（后端按片区过滤）；农机/热力无片区范围，传空数组避免误导。
      data.value = {
        lands: { list: leaderData.value.lands?.list || [], total: leaderData.value.lands?.total },
        machines: { list: [] },
        heat: { points: [] }
      }
    } else {
      data.value = await getDashboard()
    }
  } catch (err) {
    fatalError.value = '运营数据加载失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

function goLand(land) {
  router.push(land?.id ? `/land?focus=${land.id}` : '/land')
}
function goMachine(machine) {
  router.push(machine?.id ? `/machinery?focus=${machine.id}` : '/machinery')
}

onMounted(load)
</script>

<style scoped>
.stat-grid { grid-template-columns: repeat(auto-fit, minmax(168px, 1fr)); }
.quick-actions { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.quick-card { display: flex; align-items: center; gap: 12px; padding: 14px 16px; cursor: pointer; transition: border-color .15s; }
.quick-card:hover { border-color: var(--brand-500); }
.quick-icon { width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; color: var(--brand-600); background: var(--brand-50); font-size: 18px; }
.quick-icon.blue { color: #2563eb; background: #eff6ff; }
.quick-title { font-size: 13px; font-weight: 600; }
.quick-desc { font-size: 11.5px; color: var(--text-2); margin-top: 2px; }
.err-list { margin: 6px 0; padding-left: 18px; font-size: 12px; line-height: 1.7; }
.pad-alert { padding: 10px 14px; }
.pad-empty { padding: 18px 14px; }
@media (max-width: 900px) {
  .quick-actions { grid-template-columns: 1fr; }
}
</style>
