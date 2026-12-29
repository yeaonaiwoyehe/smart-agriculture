<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { ensureLiveReporting, stopLiveSession } from '@/utils/liveSession'
import SfIcon from '@/components/SfIcon.vue'
import PlotMap from '@/components/PlotMap.vue'
import AppTabBar from '@/components/AppTabBar.vue'
import AppDock from '@/components/AppDock.vue'
import type { Plot, Settlement, Task } from '@/types'
import type { SettlementSummary } from '@/mock/settlement'
import type { TaskCounts } from '@/mock/task'
import type { WorkStats } from '@/mock/work'
import { fetchTaskList, fetchTaskCounts } from '@/api/task'
import { fetchWorkStats } from '@/api/work'
import { fetchSettlementList, fetchSettlementSummary } from '@/api/settlement'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { useAppStore } from '@/stores/app'
import { getLiveSource } from '@/config'
import { useUserStore } from '@/stores/user'
import { useWorkStore } from '@/stores/work'
import { formatArea, formatMoney, formatDuration, formatTime } from '@/utils/format'
import SfDialog from '@/components/SfDialog.vue'
import { confirmAction, askWorkStartOptions, errorMessage, hideLoading, showLoading, toast } from '@/utils/ui'
import { showDialog } from '@/utils/dialog'
import { goAgent, go, openNavigation as openMapNavigation } from '@/utils/nav'

const app = useAppStore()
const user = useUserStore()
const work = useWorkStore()

const tasks = ref<Task[]>([])
const plots = ref<Plot[]>([])
const counts = ref<TaskCounts>({ pending: 0, claimed: 0, working: 0, done: 0, timeout: 0 })
const workStats = ref<WorkStats>({ todayArea: 0, todayOrders: 0, monthArea: 0 })
const summary = ref<SettlementSummary | null>(null)
const settlements = ref<Settlement[]>([])
const nowTs = ref(Date.now())
const loading = ref(false)
const error = ref('')
const selectedTaskId = ref('')
let timer: ReturnType<typeof setInterval> | null = null

const isWorking = computed(() => work.current?.status === 1)
/** 作业中但已暂停：作业单保留，计时冻结，可继续作业 */
const isPaused = computed(() => work.current?.status === 1 && work.current.paused === true)
/** 首页可选任务：待接收 + 待作业（进行中的作业由 work.current 展示） */
const selectableTasks = computed(() =>
  tasks.value.filter((t) => t.status === 'pending' || t.status === 'claimed')
)
const currentTask = computed(() => {
  const selected = selectableTasks.value.find((t) => t.id === selectedTaskId.value)
  return (
    selected ||
    selectableTasks.value.find((t) => t.status === 'claimed') ||
    selectableTasks.value[0] ||
    null
  )
})
const heroStatus = computed(() => {
  if (isPaused.value) return '已暂停'
  if (isWorking.value) return '作业中'
  if (!currentTask.value) return '今日空闲'
  // 取消「接收」环节：派单即待作业
  return '待作业'
})
const currentPlot = computed<Plot | null>(() => {
  const id = work.current?.plotId || currentTask.value?.plot.plotId
  return plots.value.find((p) => String(p.plotId) === String(id)) || null
})
// 待结算：只统计未付款结算单；已付款的不能再算进「待结算」
const pendingSettlements = computed(() => settlements.value.filter((s) => s.status === 'pending'))
const pendingArea = computed(
  () => Math.round(pendingSettlements.value.reduce((sum, s) => sum + (s.totalArea || 0), 0) * 100) / 100
)
const elapsed = computed(() => {
  if (!work.current || work.current.status !== 1) return 0
  const start = new Date(work.current.startTime.replace(' ', 'T')).getTime()
  const pausedMs = (work.current.pausedSeconds || 0) * 1000
  if (work.current.paused) {
    // 暂停中：计时冻结在暂停开始时刻，暂停时长不计入
    const pauseAt = work.current.pausedAt ? new Date(work.current.pausedAt.replace(' ', 'T')).getTime() : nowTs.value
    return Math.max(0, (pauseAt - start - pausedMs) / 1000)
  }
  return Math.max(0, (nowTs.value - start - pausedMs) / 1000)
})

const todayLabel = computed(() => {
  const d = new Date(nowTs.value)
  const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()]
  return `${d.getMonth() + 1} 月 ${d.getDate()} 日 · ${week}`
})

const greetingText = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '凌晨好'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const totalTasks = computed(() => Object.values(counts.value).reduce((a, b) => a + b, 0))
const heroArea = computed(() => (isWorking.value ? work.current?.area || 0 : workStats.value.todayArea))

const quick = [
  { label: '今天有啥活', q: '今天有什么任务？' },
  { label: '上报异常', q: '我要上报异常' }
]

onShow(() => {
  void ensureLiveReporting()
  void load()
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    const jobs: Array<Promise<any>> = [
      work.refresh(),
      // 首页需要展示待接收 + 待作业的任务，供用户在卡片上切换当前任务
      fetchTaskList('all')
        .then((v) => (tasks.value = v.filter((t) => t.status === 'pending' || t.status === 'claimed')))
        .catch(() => (tasks.value = [])),
      fetchTaskCounts()
        .then((v) => (counts.value = v))
        .catch(() => (counts.value = { pending: 0, claimed: 0, working: 0, done: 0, timeout: 0 })),
      fetchWorkStats().then((v) => (workStats.value = v)).catch(() => {}),
      // 下面几个都是非关键数据：单项失败不应让整页显示 request:fail、其他数据也不渲染
      fetchSettlementSummary().then((v) => (summary.value = v)).catch(() => {}),
      fetchSettlementList().then((v) => (settlements.value = v)).catch(() => {}),
      fetchPlots().then((v) => (plots.value = v)).catch(() => {})
    ]
    await Promise.all(jobs)
    // 补拉：收集所有可能用到但不在列表里的地块 ID
    const needIds = new Set<string | number>()
    if (work.current?.plotId) needIds.add(work.current.plotId)
    tasks.value.forEach((t) => needIds.add(t.plot.plotId))
    const missingIds = [...needIds].filter(
      (id) => id !== '' && id !== 0 && !plots.value.some((p) => String(p.plotId) === String(id))
    )
    if (missingIds.length) {
      const fetched = await Promise.all(missingIds.map((id) => fetchPlotById(id).catch(() => null)))
      fetched.forEach((p) => {
        if (p) plots.value.push(p)
      })
    }
    if (!user.profile || !user.profile.phoneNumber) {
      await user.loadProfile().catch(() => {})
    }
    await app.refreshUnread()
    startTick()
  } catch (e) {
    error.value = errorMessage(e, '数据加载失败')
  } finally {
    loading.value = false
  }
}

function startTick() {
  if (timer) clearInterval(timer)
  nowTs.value = Date.now()
  timer = setInterval(() => {
    nowTs.value = Date.now()
  }, 1000)
}

const taskSheetVisible = ref(false)
let taskSheetResolver: ((t: Task | null) => void) | null = null

/** 打开「选择当前任务」底部弹层；返回用户选中的任务，取消返回 null */
function openTaskSheet(): Promise<Task | null> {
  if (selectableTasks.value.length <= 1) return Promise.resolve(selectableTasks.value[0] || null)
  taskSheetVisible.value = true
  return new Promise((resolve) => {
    taskSheetResolver = resolve
  })
}

function closeTaskSheet(result: Task | null = null) {
  taskSheetVisible.value = false
  const resolve = taskSheetResolver
  taskSheetResolver = null
  resolve?.(result)
}

/** 点击首页顶部卡片切换当前任务，下方「当前作业」会同步展示所选任务 */
function pickTask() {
  if (isWorking.value || selectableTasks.value.length <= 1) return
  void openTaskSheet()
}

function selectTask(t: Task) {
  selectedTaskId.value = t.id
  closeTaskSheet(t)
}

/** 优先用地块列表里补拉到的真实地块名 */
function plotNameOf(t: Task) {
  return plots.value.find((p) => String(p.plotId) === String(t.plot.plotId))?.plotName || t.plot.plotName
}

async function handleStart() {
  let task = currentTask.value
  if (!task) {
    go('/pages/task/index')
    return
  }
  if (isWorking.value) {
    go('/pages/work/index')
    return
  }

  // 多条任务且尚未在首页选择时，先让用户明确本次开工的任务
  if (
    selectableTasks.value.length > 1 &&
    !selectableTasks.value.some((t) => t.id === selectedTaskId.value)
  ) {
    const selected = await openTaskSheet()
    if (!selected) return
    task = selected
  }
  selectedTaskId.value = task.id

  const ok = await confirmAction({
    title: '确认开始作业',
    content: `任务：${task.taskNo}\n地块：${task.plot.plotName}\n作业：${task.workTypeName}\n面积：${task.area} 亩\n单价：${task.unitPrice} 元/亩`,
    confirmText: '下一步'
  })
  if (!ok) return

  // 取消「接收」环节：派单即生效，不再自动调用接收接口
  const workOptions = await askWorkStartOptions()
  if (!workOptions) return

  showLoading('开工中')
  try {
    // 定位只用于记录开工位置，绝不能卡住开工：H5 会弹权限、被拒或超时都会让按钮一直转圈
    if (getLiveSource() !== 'route') {
      await Promise.race([app.requestGps(), new Promise((resolve) => setTimeout(resolve, 3000))])
    }
    const order = await work.start({
      taskId: task.id,
      farmWorkId: task.farmWorkId,
      plotId: task.plot.plotId,
      plotName: task.plot.plotName,
      workTypeId: task.workTypeId,
      workTypeName: task.workTypeName,
      unitPrice: task.unitPrice,
      ...workOptions
    })
    hideLoading()
    toast('开工成功')
    showDialog({
      title: '开工成功',
      content: `作业单号：${order.trajectoryInfoId}\n回执编号：${order.receiptNo || '--'}`,
      showCancel: false,
      confirmText: '好的'
    }).then(() => go('/pages/work/index'))
    void load()
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '开工失败'))
  }
}

/** 首页直接继续暂停中的作业：恢复计时与实时上报，继续累加同一张作业单 */
async function handleResume() {
  if (!work.current || !isPaused.value) return
  showLoading('继续作业中')
  try {
    await work.resume(work.current.trajectoryInfoId)
    await ensureLiveReporting()
    hideLoading()
    toast('已继续作业')
    void load()
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '继续作业失败'))
  }
}

async function handleFinish() {
  if (!work.current || work.current.status !== 1) return
  const ok = await confirmAction({
    title: '确认结束作业',
    content: `地块：${work.current.plotName}\n已作业：${formatDuration(elapsed.value)}\n\n结束后进入面积核算。`,
    confirmText: '结束作业',
    danger: true
  })
  if (!ok) return
  showLoading('提交中')
  try {
    const finished = await work.finish(work.current.trajectoryInfoId)
    // 作业结束：停止全局实时上报
    stopLiveSession()
    if (!app.mockEnabled) {
      hideLoading()
      showDialog({
        title: '作业已结束',
        content: `作业单号：${finished.trajectoryInfoId}\n\n当前为待核算。平台归档完成后，可在作业详情刷新查看有效轨迹和面积。`,
        confirmText: '查看详情',
        cancelText: '知道了'
      }).then((v) => {
        if (v === true) {
          go(`/pages/work/detail?id=${encodeURIComponent(finished.trajectoryInfoId)}`)
        }
      })
      void load()
      return
    }

    uni.showLoading({ title: '面积核算中', mask: true })
    await new Promise((r) => setTimeout(r, 1500))
    const settled = await work.settle(finished.trajectoryInfoId)
    hideLoading()
    showDialog({
      title: '作业核算完成',
      content: `面积：${formatArea(settled.area)} 亩\n金额：${formatMoney(settled.amount)} 元\n\n已写入结算单。`,
      showCancel: false,
      confirmText: '好的'
    })
    void load()
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '结束作业失败'))
  }
}

function openTask(id: string) {
  uni.navigateTo({ url: `/pages/task/detail?id=${id}` })
}

function navigateToPlot() {
  // 首页当前地块不在已加载地块列表时，直接取任务自带的地块坐标，避免点击无反应
  const plot = currentPlot.value || currentTask.value?.plot || null
  if (!plot || !plot.center) {
    toast('暂无地块位置，请稍后重试')
    return
  }
  openMapNavigation({
    latitude: plot.center.latitude,
    longitude: plot.center.longitude,
    name: plot.plotName,
    address: plot.address
  })
}

function openSync() {
  toast(app.online ? '作业数据已同步' : '离线作业中，联网后自动上传')
}
</script>

<template>
  <view class="page-root has-dock">
    <view class="head head--home">
      <view class="head-top">
        <view class="head-greet">
          <text class="head-date">{{ todayLabel }}</text>
          <text class="head-title">{{ greetingText }}，{{ user.displayName }}</text>
          <view class="head-machine">
            <SfIcon name="truck" :size="26" color="rgba(255,255,255,.55)" />
            <text class="head-machine-text">农机手</text>
            <text class="dot-sep">·</text>
            <text>{{ user.phone }}</text>
          </view>
        </view>
        <view class="avatar avatar--brand" @tap="go('/pages/mine/index')">
          田野通
        </view>
      </view>
    </view>

    <view class="home-hero">
      <view class="hero-card" @tap="pickTask">
        <view class="row-between">
          <view class="hero-status">
            <view
              class="sync-dot"
              :class="{ 'sync-dot--pending': isPaused || (!isWorking && currentTask), 'sync-dot--off': !app.online }"
            />
            <text>{{ heroStatus }}</text>
          </view>
          <view class="row gap-4">
            <view v-if="!isWorking && selectableTasks.length > 1" class="hero-switch">
              <text>切换任务</text>
              <SfIcon name="chevron" :size="22" color="#c8f45a" />
            </view>
            <text class="tiny muted">{{ isPaused ? '作业已暂停 · 计时冻结' : isWorking ? 'GPS 轨迹采集中' : '今日作业' }}</text>
          </view>
        </view>

        <view v-if="isWorking && work.current" class="hero-task">
          {{ work.current.plotName }}
          <text class="hero-task-code">{{ work.current.trajectoryInfoId }}</text>
        </view>
        <view v-else-if="currentTask" class="hero-task">
          {{ (currentPlot || currentTask.plot).plotName }}
        </view>
        <view v-else class="hero-task" style="font-size: 40rpx">今天暂时没有任务</view>

        <view class="row-between" style="margin-top: 18rpx">
          <view class="hero-meta" style="margin-top: 0">
            <template v-if="isWorking && work.current">
              <text>{{ work.current.workTypeName }}</text>
              <text>轨迹 <text class="hero-meta-strong">{{ work.current.totalPoints }}</text> 点</text>
            </template>
            <template v-else-if="currentTask">
              <text>{{ currentTask.workTypeName }}</text>
              <text>{{ currentTask.area }} 亩</text>
            </template>
            <template v-else>
              <text>有新的派单会在这里出现</text>
            </template>
          </view>
          <view v-if="isWorking" class="timer-pill">
            <SfIcon name="clock" :size="30" color="#c8f45a" />
            <text>{{ formatDuration(elapsed) }}</text>
          </view>
        </view>

        <view class="stats">
          <view class="stat">
            <view class="stat-num">
              {{ formatArea(heroArea) }}<text class="stat-num-unit">亩</text>
            </view>
            <view class="stat-label">{{ isWorking ? '已核算' : '今日作业' }}</view>
          </view>
          <view class="stat">
            <view class="stat-num">
              {{ counts.done }}<text class="stat-num-unit">/{{ totalTasks }}</text>
            </view>
            <view class="stat-label">完成 / 总任务</view>
          </view>
          <view class="stat stat--link" @tap="go('/pages/task/index?tab=todo')">
            <view class="stat-num" :style="{ color: counts.claimed > 0 ? '#b8730a' : '' }">
              {{ counts.claimed }}<text class="stat-num-unit">个</text>
            </view>
            <view class="stat-label">待作业</view>
          </view>
        </view>
      </view>
    </view>

    <view v-if="error" class="pad" style="margin-top: 20rpx">
      <view class="card" style="padding: 24rpx; color: var(--red); font-size: 24rpx">
        {{ error }}
      </view>
    </view>

    <view class="section-head" style="margin: 40rpx 36rpx 16rpx">
      <text class="section-title">有问题，直接说</text>
      <view class="section-more" @tap="goAgent()">
        <SfIcon name="spark" :size="26" color="#14513d" />
        <text>进入助手</text>
        <SfIcon name="chevron" :size="26" color="#14513d" />
      </view>
    </view>
    <scroll-view class="quick-scroll" scroll-x>
      <view class="quick-chip quick-chip--voice" @tap="goAgent()">
        <SfIcon name="mic" :size="34" color="#c8f45a" />
        <text>语音说</text>
      </view>
      <view v-for="q in quick" :key="q.label" class="quick-chip" @tap="goAgent(q.q)">
        {{ q.label }}
      </view>
    </scroll-view>

    <view class="section">
      <view class="section-head">
        <text class="section-title">当前作业</text>
        <view class="section-more" @tap="go(isWorking ? '/pages/work/index' : '/pages/task/index')">
          <text>{{ isWorking ? '作业控制台' : '全部任务' }}</text>
          <SfIcon name="chevron" :size="26" color="#14513d" />
        </view>
      </view>

      <view v-if="isWorking && work.current" class="card task-hero">
        <view class="row-between">
          <view>
            <view class="plot-name">
              {{ work.current.plotName }}
              <text class="plot-code">{{ work.current.plotId }}</text>
            </view>
            <view class="task-meta">
              <text>{{ work.current.workTypeName }}</text>
              <text>开始 {{ formatTime(work.current.startTime) }}</text>
              <text class="row gap-4" style="color: #16794a">
                <view class="sync-dot" style="width: 14rpx; height: 14rpx" />
                定位正常
              </text>
            </view>
          </view>
          <text class="status status--doing">作业中</text>
        </view>
        <view class="task-hero-map">
          <PlotMap
            :plot="currentPlot"
            :trajectory="work.current.trajectory"
            :executed="work.current.trajectory"
            :width-rpx="614"
            :height-rpx="232"
            :legend="false"
          />
        </view>
        <view class="task-actions">
          <view class="btn btn--primary grow" @tap="isPaused ? handleResume() : go('/pages/work/index')">
            <SfIcon :name="isPaused ? 'play' : 'satellite'" :size="34" color="#ffffff" />
            <text>{{ isPaused ? '继续作业' : '进入控制台' }}</text>
          </view>
          <view class="btn btn--ghost" @tap="navigateToPlot">
            <SfIcon name="navigation" :size="34" color="#10231b" />
            <text>导航</text>
          </view>
        </view>
      </view>

      <view v-else-if="currentTask" class="card task-hero">
        <view class="row-between">
          <view class="grow">
            <view class="plot-name">
              {{ (currentPlot || currentTask.plot).plotName }}
            </view>
            <view class="task-meta">
              <text>{{ currentTask.workTypeName }}</text>
              <text>{{ currentTask.area }} 亩</text>
              <text>{{ currentTask.unitPrice }} 元/亩</text>
            </view>
          </view>
          <text class="status status--todo">
            待作业
          </text>
        </view>
        <view class="task-hero-map">
          <PlotMap
            :plot="currentPlot || currentTask.plot"
            :width-rpx="614"
            :height-rpx="232"
            :legend="false"
          />
        </view>
        <view class="task-actions">
          <view class="btn btn--primary grow" @tap="openTask(currentTask.id)">查看任务详情</view>
          <view class="btn btn--ghost" @tap="navigateToPlot">
            <SfIcon name="navigation" :size="34" color="#10231b" />
            <text>导航</text>
          </view>
        </view>
      </view>

      <view v-else class="card empty" style="padding: 60rpx 40rpx">
        <view class="empty-ico">
          <SfIcon name="leaf" :size="60" color="#1c6a4f" />
        </view>
        <text>今天暂时没有派给您的任务</text>
        <text class="tiny" style="display: block; margin-top: 8rpx">
          有新的作业单，助手会第一时间提醒您。
        </text>
      </view>
    </view>

    <view class="section">
      <view class="settle-strip" @tap="go('/pages/settlement/index')">
        <view class="grow">
          <text class="settle-label">本月待结算</text>
          <view class="settle-amount">
            ¥{{ formatMoney(summary?.pendingAmount || 0) }}
          </view>
          <text class="settle-sub">
            {{ formatArea(pendingArea) }} 亩 · {{ pendingSettlements.length }} 个结算单
          </text>
        </view>
        <view style="text-align: right">
          <text class="settle-last">累计已到账</text>
          <text class="settle-last-amount">¥{{ formatMoney(summary?.paidAmount || 0) }}</text>
          <view class="settle-more">
            <text>查看明细</text>
            <SfIcon name="chevron" :size="22" color="#c8f45a" />
          </view>
        </view>
      </view>
    </view>

    <view class="section">
      <view class="func-grid">
        <view class="func-tile" @tap="go('/pages/task/index')">
          <view class="ico"><SfIcon name="list" :size="42" color="#14513d" /></view>
          <text>我的任务</text>
        </view>
        <view class="func-tile func-tile--lime" @tap="go('/pages/settlement/index')">
          <view class="ico"><SfIcon name="wallet" :size="42" color="#0e3b2e" /></view>
          <text>结算中心</text>
        </view>
        <view class="func-tile" @tap="go('/pages/exception/index')">
          <view class="ico"><SfIcon name="alert" :size="42" color="#14513d" /></view>
          <text>异常上报</text>
        </view>
        <view class="func-tile" @tap="go('/pages/mine/help')">
          <view class="ico"><SfIcon name="help" :size="42" color="#14513d" /></view>
          <text>使用帮助</text>
        </view>
      </view>
    </view>

    <view class="section" style="margin-bottom: 10rpx">
      <view class="card sync-card" @tap="openSync">
        <view class="sync-dot" :class="{ 'sync-dot--off': !app.online }" />
        <view class="grow">
          <text class="sync-title">{{ app.online ? '作业数据已同步' : '离线作业中' }}</text>
          <text class="tiny muted sync-sub">
            {{ app.online ? '定位与作业数据由平台统一托管' : '轨迹缓存于本机，联网后自动上传' }}
          </text>
        </view>
        <SfIcon :name="app.online ? 'sync' : 'cloud-off'" :size="40" color="#1c6a4f" />
      </view>
    </view>

    <AppDock
      :running="isWorking"
      :can-start="!!currentTask"
      @start="handleStart"
      @end="handleFinish"
    />
    <AppTabBar active="home" :running="isWorking" />
    <SfDialog />

    <!-- 选择当前任务：底部弹层，替代原生 ActionSheet -->
    <view v-if="taskSheetVisible" class="ts-mask" @tap="closeTaskSheet(null)">
      <view class="ts-panel" @tap.stop>
        <view class="ts-handle" />
        <view class="ts-head">
          <view class="grow">
            <text class="ts-title">选择当前任务</text>
            <text class="ts-sub">共 {{ selectableTasks.length }} 个任务，选中后立即切换</text>
          </view>
          <view class="ts-close" @tap="closeTaskSheet(null)">
            <SfIcon name="close" :size="30" color="#7c8b81" />
          </view>
        </view>

        <scroll-view class="ts-list" scroll-y>
          <view
            v-for="t in selectableTasks"
            :key="t.id"
            class="ts-item"
            :class="{ 'ts-item--active': t.id === currentTask?.id }"
            @tap="selectTask(t)"
          >
            <view class="grow">
              <view class="ts-item-top">
                <text class="ts-item-name">{{ plotNameOf(t) }}</text>
                <text class="ts-chip ts-chip--ok">
                  待作业
                </text>
              </view>
              <view class="ts-item-meta">
                <text>{{ t.workTypeName }}</text>
                <text>{{ t.area }} 亩</text>
                <text>{{ t.unitPrice }} 元/亩</text>
              </view>
            </view>
            <view class="ts-check" :class="{ 'ts-check--on': t.id === currentTask?.id }">
              <SfIcon v-if="t.id === currentTask?.id" name="check" :size="26" color="#ffffff" />
            </view>
          </view>
        </scroll-view>

        <view class="ts-cancel" @tap="closeTaskSheet(null)">取消</view>
      </view>
    </view>
  </view>
</template>

<style scoped>
/* 首页统计区：数字与单位同行，避免“亩”换行导致三栏标签高度不一致 */
.stats .stat-num {
  white-space: nowrap;
  font-size: 56rpx;
}

.stats .stat-num-unit {
  font-size: 24rpx;
  margin-left: 2rpx;
}

.stats .stat-label {
  margin-top: 8rpx;
  line-height: 1.3;
  min-height: 32rpx;
}

.stat--link {
  cursor: pointer;
}
.head--home {
  background: var(--green-800);
  border-radius: 0 0 24rpx 24rpx;
  padding-bottom: 28rpx;
}

.head--home .head-tools {
  margin-top: -10rpx;
}

.avatar--brand {
  font-size: 22rpx;
  letter-spacing: 0.02em;
  font-weight: 800;
}

.head-top {
  align-items: flex-start;
}

.head-greet {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.head-greet .head-title {
  font-size: 46rpx;
  line-height: 1.3;
  margin-top: 6rpx;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.head-greet .head-date {
  letter-spacing: 0.06em;
}

.head-machine {
  display: flex;
  align-items: center;
  gap: 8rpx;
  margin-top: 14rpx;
  color: rgba(255, 255, 255, 0.58);
  font-size: 23rpx;
  white-space: nowrap;
  overflow: hidden;
}

.head-machine-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dot-sep {
  opacity: 0.4;
}

.head-top .avatar {
  margin-top: 4rpx;
  flex: none;
}

.head-tools {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 16rpx;
  margin-top: 0;
  flex-wrap: nowrap;
}

.head-tools .head-ai {
  flex: 0 0 auto;
  height: 60rpx;
  padding: 0 24rpx 0 16rpx;
  font-size: 24rpx;
  letter-spacing: 0.02em;
  white-space: nowrap;
  box-shadow: 0 8rpx 20rpx rgba(200, 244, 90, 0.18);
}

.head-tools .status-pill {
  flex: 0 0 auto;
  height: 54rpx;
  padding: 0 22rpx;
  font-size: 23rpx;
  white-space: nowrap;
}

.head-ai text,
.status-pill text {
  flex: 0 0 auto;
  white-space: nowrap;
}

.empty-ico {
  margin: 0 auto 20rpx;
  display: flex;
  justify-content: center;
}

.alert-banner-title {
  display: block;
  font-size: 28rpx;
  font-weight: 700;
}

.alert-banner-sub {
  display: block;
  margin-top: 4rpx;
  font-weight: 500;
  opacity: 0.8;
}

.settle-label {
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.6);
  letter-spacing: 0.04em;
}

.settle-sub {
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.55);
  margin-top: 6rpx;
  display: block;
}

.settle-last {
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.55);
}

.settle-last-amount {
  display: block;
  font-size: 34rpx;
  font-weight: 800;
  margin-top: 4rpx;
}

.settle-more {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6rpx;
  margin-top: 12rpx;
  font-size: 22rpx;
  color: var(--lime);
}

.hero-switch {
  display: flex;
  align-items: center;
  gap: 2rpx;
  font-size: 22rpx;
  color: var(--lime);
}

.sync-title {
  display: block;
  font-size: 28rpx;
  font-weight: 700;
}

.sync-sub {
  display: block;
  margin-top: 2rpx;
}

/* ---------- 选择当前任务底部弹层 ---------- */
.ts-mask {
  position: fixed;
  inset: 0;
  z-index: 999;
  background: rgba(9, 27, 20, 0.48);
  display: flex;
  align-items: flex-end;
  animation: ts-fade 0.18s ease-out;
}

.ts-panel {
  width: 100%;
  background: var(--surface, #ffffff);
  border-radius: 36rpx 36rpx 0 0;
  padding: 16rpx 32rpx calc(28rpx + env(safe-area-inset-bottom));
  box-shadow: 0 -12rpx 40rpx rgba(10, 43, 32, 0.18);
  animation: ts-rise 0.22s ease-out;
}

.ts-handle {
  width: 72rpx;
  height: 8rpx;
  border-radius: 8rpx;
  background: #e2e9e3;
  margin: 4rpx auto 18rpx;
}

.ts-head {
  display: flex;
  align-items: flex-start;
  gap: 16rpx;
  padding-bottom: 20rpx;
}

.ts-title {
  display: block;
  font-size: 34rpx;
  font-weight: 800;
  color: var(--ink);
  line-height: 1.3;
}

.ts-sub {
  display: block;
  margin-top: 6rpx;
  font-size: 23rpx;
  color: var(--muted);
}

.ts-close {
  width: 56rpx;
  height: 56rpx;
  border-radius: 50%;
  background: #f1f5f2;
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.ts-list {
  max-height: 52vh;
}

.ts-item {
  display: flex;
  align-items: center;
  gap: 20rpx;
  padding: 24rpx 26rpx;
  margin-bottom: 18rpx;
  border-radius: 28rpx;
  border: 2rpx solid #e8efe9;
  background: #f7faf7;
  transition: all 0.15s ease;
}

.ts-item:last-child {
  margin-bottom: 0;
}

.ts-item--active {
  border-color: #1c6a4f;
  background: #eef8f1;
  box-shadow: 0 8rpx 22rpx rgba(28, 106, 79, 0.12);
}

.ts-item-top {
  display: flex;
  align-items: center;
  gap: 14rpx;
}

.ts-item-name {
  font-size: 31rpx;
  font-weight: 700;
  color: var(--ink);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ts-chip {
  flex: none;
  padding: 4rpx 16rpx;
  border-radius: 999rpx;
  font-size: 21rpx;
  font-weight: 700;
}

.ts-chip--wait {
  color: #a4610a;
  background: #fdf1dc;
}

.ts-chip--ok {
  color: #16794a;
  background: #e4f5eb;
}

.ts-item-meta {
  display: flex;
  align-items: center;
  gap: 18rpx;
  margin-top: 10rpx;
  font-size: 23rpx;
  color: var(--muted);
}

.ts-check {
  flex: none;
  width: 44rpx;
  height: 44rpx;
  border-radius: 50%;
  border: 2rpx solid #d5e0d8;
  background: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.ts-check--on {
  border-color: #1c6a4f;
  background: #1c6a4f;
}

.ts-cancel {
  margin-top: 24rpx;
  height: 92rpx;
  line-height: 92rpx;
  text-align: center;
  border-radius: 26rpx;
  background: #f1f5f2;
  color: #54655b;
  font-size: 29rpx;
  font-weight: 600;
}

@keyframes ts-fade {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes ts-rise {
  from {
    transform: translateY(40rpx);
    opacity: 0.6;
  }
  to {
    transform: translateY(0);
    opacity: 1;
  }
}
</style>
