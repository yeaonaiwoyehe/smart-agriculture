<template>
  <div class="page" v-loading="loading">
    <PageHeader title="运营总览" desc="地块 · 农机 · 作业数据概览">
      <template #actions>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-button type="primary" :icon="MagicStick" @click="store.openAssistant('MA-04')">AI 运营分析</el-button>
      </template>
    </PageHeader>

    <div class="grid stat-grid">
      <StatCard label="地块总数" :value="landCount" unit="块" icon="MapLocation"
        :foot="landsFoot" />
      <StatCard label="地块总面积" :value="areaText" unit="亩" icon="DataLine" :foot="areaFoot" />
      <StatCard label="农机总数" :value="machineTotalText" unit="台" icon="Van" tone="blue"
        :foot="machineFoot" />
      <StatCard label="已上架农机" :value="listedText" unit="台" icon="Van" tone="blue"
        foot="上架状态，非实时在线" />
      <StatCard label="作业完成率" :value="completionText" unit="%" icon="CircleCheck" tone="amber"
        :foot="completionFoot" />
      <StatCard label="用户活跃率" :value="activeText" unit="%" icon="DataLine" tone="amber"
        :foot="activeFoot" />
      <StatCard label="Agent 交互审计记录数" :value="agentAuditText" unit="条" icon="Tickets"
        :foot="agentAuditFoot" />
    </div>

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

    <div class="quick-actions mt-3">
      <div class="card quick-card" @click="$router.push('/land')">
        <div class="quick-icon"><el-icon><MapLocation /></el-icon></div>
        <div><div class="quick-title">地块管理</div><div class="quick-desc">查看地块档案与测绘边界</div></div>
      </div>
      <div class="card quick-card" @click="$router.push('/machinery')">
        <div class="quick-icon blue"><el-icon><Van /></el-icon></div>
        <div><div class="quick-title">农机管理</div><div class="quick-desc">上架状态与作业能力查询</div></div>
      </div>
    </div>

    <div class="mt-3">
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
import { MagicStick, Refresh } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { getDashboard } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatCard from '@/components/StatCard.vue'
import FarmMap from '@/components/FarmMap.vue'

const store = useAppStore()
const router = useRouter()

const loading = ref(false)
const data = ref(null)
const fatalError = ref(null)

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
  return `地图展示 ${lands.value.length} 块 / 共 ${totalText} 块 · ${data.value?.machines?.listedCount ?? 0} 台已上架农机 · ${heatPoints.value.length} 个热力点`
})

async function load() {
  loading.value = true
  fatalError.value = null
  try {
    data.value = await getDashboard()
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
