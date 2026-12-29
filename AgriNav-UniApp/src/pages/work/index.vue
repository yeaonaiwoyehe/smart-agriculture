<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { onHide, onShow } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import PlotMap from '@/components/PlotMap.vue'
import { fetchLiveWorkTrack, WORK_SESSION_SUPPORTED_IN_REAL } from '@/api/work'
import type { LiveWorkTrack } from '@/api/work'
import type { Plot, WorkOrder } from '@/types'
import type { TrackPoint } from '@/mock/trajectory'
import { pointsBefore } from '@/mock/trajectory'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { fetchTaskList } from '@/api/task'
import { useAppStore } from '@/stores/app'
import { getLiveSource } from '@/config'
import { useWorkStore } from '@/stores/work'
import { WORK_STATUS_TEXT } from '@/utils/constants'
import { formatArea, formatDuration, formatMoney, formatTime } from '@/utils/format'
import { confirmAction, errorMessage, hideLoading, showLoading, toast } from '@/utils/ui'
import SfDialog from '@/components/SfDialog.vue'
import { go, goAgent, goBack, openNavigation as openMapNavigation } from '@/utils/nav'
import { liveReporter } from '@/utils/liveTracker'
import { ensureLiveReporting, stopLiveSession } from '@/utils/liveSession'

const app = useAppStore()
const store = useWorkStore()

const plots = ref<Plot[]>([])
const nowTs = ref(Date.now())
const showTrack = ref(true)
const loading = ref(false)
const ending = ref(false)
const pausing = ref(false)
const result = ref<WorkOrder | null>(null)
const pageVisible = ref(false)
const liveTrack = ref<LiveWorkTrack | null>(null)
const liveError = ref('')
let fetchingTrackFor: string | null = null
let timer: ReturnType<typeof setInterval> | null = null

const order = computed(() => store.current)
const paused = computed(() => !!order.value && order.value.status === 2)
/** 作业中但已暂停：作业单保留、计时冻结、停止上报，可继续作业 */
const isPaused = computed(() => !!order.value && order.value.status === 1 && order.value.paused === true)
const liveOrderId = computed(() => {
  const current = order.value
  return pageVisible.value && !app.mockEnabled && !ending.value && !isPaused.value &&
    current?.status === 1 && current.trajectoryInfoId.startsWith('WO-')
    ? current.trajectoryInfoId
    : null
})
const visibleTrack = computed(() => liveTrack.value?.points ?? order.value?.trajectory ?? [])
const pointCount = computed(() => liveTrack.value?.points.length ?? order.value?.totalPoints ?? 0)
// 作业中面积由后端按已上报轨迹实时试算，随轨迹增长更新
const liveArea = computed<number | null>(() => {
  if (order.value?.area) return order.value.area
  const area = liveTrack.value?.areaMu
  return area && area > 0 ? area : null
})
const receptionStatus = computed(() => {
  if (isPaused.value) return '已暂停'
  // 真实模式：手机端自己就是定位源，状态看上报结果而不是「等终端」
  if (!app.mockEnabled) {
    if (liveReporter.lastError) return liveReporter.lastError
    if (liveReporter.running && !liveReporter.acceptedPoints) return '定位上报中'
    if (liveReporter.acceptedPoints || pointCount.value) {
      const pushed = Math.max(liveReporter.acceptedPoints, pointCount.value)
      // 顶部指标只显示已推点数；「待传」在下方「轨迹接收」行展示，
      // 避免待传文案变长把指标挤成两行、让页面每上报一个点就上下抖动
      return `已推 ${pushed} 点`
    }
  }
  if (liveError.value) return '轨迹刷新失败'
  if (liveTrack.value?.truncated) return '显示最近 500 点'
  return pointCount.value ? '已收到轨迹' : '等待终端上报'
})

// 定位状态：只写来源口径，不再混上报点数
function gpsStatusText(): string {
  if (isPaused.value) return '作业已暂停'
  if (getLiveSource() === 'route') return '按地块作业路径'
  return app.gpsLabel
}

/** 作业单接口不带单价，价格来自派单：开工结果里带过来，刷新后按地块回填，取不到就显示 — */
const taskPrice = ref(0)
const priceText = computed(() => {
  const p = order.value?.unitPrice || taskPrice.value || 0
  return p > 0 ? p.toFixed(2) : '—'
})

async function fillTaskPrice() {
  if (!order.value || (order.value.unitPrice && order.value.unitPrice > 0)) return
  try {
    const tasks = await fetchTaskList()
    const plotId = order.value.plotId
    const hit =
      tasks.find((t) => String(t.plot?.plotId) === String(plotId) && t.workTypeName === order.value!.workTypeName) ||
      tasks.find((t) => String(t.plot?.plotId) === String(plotId))
    taskPrice.value = hit?.unitPrice || 0
  } catch {
    // 价格只是展示，取不到保持 —
  }
}

const currentPlot = computed<Plot | null>(() => {
  if (!order.value) return null
  return plots.value.find((p) => String(p.plotId) === String(order.value!.plotId)) || null
})

const elapsedSeconds = computed(() => {
  if (!order.value) return 0
  const startMs = parseTime(order.value.startTime)
  const pausedMs = (order.value.pausedSeconds || 0) * 1000
  if (order.value.status === 1) {
    // 暂停中：计时冻结在暂停开始时刻；已暂停时长不计入本次作业
    if (order.value.paused) {
      const pauseAt = order.value.pausedAt ? parseTime(order.value.pausedAt) : nowTs.value
      return Math.max(0, (pauseAt - startMs - pausedMs) / 1000)
    }
    return Math.max(0, (nowTs.value - startMs - pausedMs) / 1000)
  }
  return Math.max(0, (parseTime(order.value.endTime || '') - startMs - pausedMs) / 1000)
})

const executedPoints = computed<TrackPoint[]>(() => {
  if (!order.value) return []
  if (!app.mockEnabled) return visibleTrack.value
  if (order.value.status !== 1) return order.value.trajectory || []
  return pointsBefore(order.value.trajectory || [], nowTs.value)
})

onShow(() => {
  pageVisible.value = true
  void ensureLiveReporting()
  void load()
})

onHide(() => {
  pageVisible.value = false
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
  // 这里不再 stopLiveReporting()：上报已提升到全局（liveSession），
  // 离开页面 / 返回首页时轨迹要接着传，只有结束作业、退出登录才停。
})

watch(liveOrderId, async (id, _, onCleanup) => {
  liveTrack.value = null
  liveError.value = ''
  if (!id) {
    // 作业已结束或未开工：这里不负责停上报，由 liveSession 判断（页面隐藏不该停）。
    return
  }
  // 无终端模式下需要地块边界生成作业路径，先确保地块已加载（列表首页可能没有这一条）
  if (!currentPlot.value && order.value) {
    if (!plots.value.length) plots.value = await fetchPlots().catch(() => [])
    if (!plots.value.some((p) => String(p.plotId) === String(order.value!.plotId))) {
      const hit = await fetchPlotById(order.value.plotId).catch(() => null)
      if (hit) plots.value.push(hit)
    }
  }
  // 全局兜底：确保上报器在跑（幂等；地块边界由 liveSession 自己查询）
  await ensureLiveReporting()
  void refreshLiveTrack(id)
  const interval = setInterval(() => {
    // 页面在栈里持续兜底：上报器意外停止时自动拉起（健康状态下 ensure 会立即返回，不发请求）
    void ensureLiveReporting()
    void refreshLiveTrack(id)
  }, 3000)
  onCleanup(() => {
    clearInterval(interval)
    // 页面销毁不停上报
  })
})

/** 实时轨迹内容没变时不要替换对象，避免每 3 秒无意义地重绘地图/页面 */
function isSameLiveTrack(prev: LiveWorkTrack | null, next: LiveWorkTrack): boolean {
  if (!prev) return false
  if (prev.truncated !== next.truncated) return false
  if ((prev.areaMu ?? 0) !== (next.areaMu ?? 0)) return false
  const a = prev.points || []
  const b = next.points || []
  if (a.length !== b.length) return false
  if (!a.length) return true
  const al = a[a.length - 1]
  const bl = b[b.length - 1]
  return al.longitude === bl.longitude && al.latitude === bl.latitude && al.timestamp === bl.timestamp
}

async function refreshLiveTrack(id: string) {
  if (fetchingTrackFor || liveOrderId.value !== id) return
  fetchingTrackFor = id
  try {
    const track = await fetchLiveWorkTrack(id)
    if (liveOrderId.value !== id) return
    if (!isSameLiveTrack(liveTrack.value, track)) liveTrack.value = track
    liveError.value = ''
  } catch (error) {
    if (liveOrderId.value === id) liveError.value = errorMessage(error, '轨迹刷新失败')
  } finally {
    if (fetchingTrackFor === id) fetchingTrackFor = null
  }
}

function parseTime(value: string): number {
  if (!value) return Date.now()
  return new Date(value.replace(' ', 'T')).getTime()
}

async function load() {
  loading.value = true
  try {
    if (!plots.value.length) plots.value = await fetchPlots()
    await store.refresh()
    // 当前作业的地块可能不在列表首页（前 50 条），按 ID 单独补拉
    if (order.value && !plots.value.some((p) => String(p.plotId) === String(order.value!.plotId))) {
      const hit = await fetchPlotById(order.value.plotId).catch(() => null)
      if (hit) plots.value.push(hit)
    }
    startTick()
    void fillTaskPrice()
  } catch (e) {
    toast(errorMessage(e, '作业数据加载失败'))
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

function openMap() {
  if (!order.value) return
  go(
    `/pages/map/index?plotId=${order.value.plotId}&orderId=${encodeURIComponent(
      order.value.trajectoryInfoId
    )}`
  )
}

function openDetail() {
  if (!order.value) return
  go(`/pages/work/detail?id=${encodeURIComponent(order.value.trajectoryInfoId)}`)
}

function navigateToPlot() {
  const plot = currentPlot.value
  if (!plot) return
  openMapNavigation({
    latitude: plot.center.latitude,
    longitude: plot.center.longitude,
    name: plot.plotName,
    address: plot.address
  })
}

async function syncTrajectory() {
  if (!order.value) return
  if (!app.mockEnabled) {
    if (liveOrderId.value) await refreshLiveTrack(liveOrderId.value)
    else await load()
    return
  }
  showLoading('同步中')
  try {
    const count = await store.sync(order.value.trajectoryInfoId)
    hideLoading()
    toast(count ? `已同步 ${count} 个轨迹点` : '当前没有待同步轨迹点')
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '同步失败'))
  }
}

/** 暂停作业：作业单保留（不结束、不核算），停止计时与实时上报，之后可继续累加同一张单 */
async function pauseWork() {
  if (!order.value || order.value.status !== 1 || isPaused.value || pausing.value || ending.value) return
  const ok = await confirmAction({
    title: '确认暂停本次作业？',
    content: `地块：${order.value.plotName}\n已作业：${formatDuration(elapsedSeconds.value)}\n已上报轨迹点：${pointCount.value} 个\n\n暂停后不再上报轨迹点，作业单保留，可随时继续作业；暂停期间不计入作业时长。`,
    confirmText: '暂停作业'
  })
  if (!ok) return
  pausing.value = true
  showLoading('暂停中')
  try {
    await store.pause(order.value.trajectoryInfoId)
    // 暂停后停止实时上报（作业单仍保留，继续作业时会从断点续跑）
    stopLiveSession()
    hideLoading()
    toast('已暂停，可稍后继续作业')
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '暂停失败'))
  } finally {
    pausing.value = false
  }
}

/** 继续作业：扣减暂停时长后恢复计时与实时上报，继续累加同一张作业单 */
async function resumeWork() {
  if (!order.value || !isPaused.value || pausing.value || ending.value) return
  pausing.value = true
  showLoading('继续作业中')
  try {
    await store.resume(order.value.trajectoryInfoId)
    await ensureLiveReporting()
    hideLoading()
    toast('已继续作业')
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '继续作业失败'))
  } finally {
    pausing.value = false
  }
}

async function endWork() {
  if (!order.value || order.value.status !== 1) return
  const ok = await confirmAction({
    title: '确认结束本次作业？',
    content: `地块：${order.value.plotName}\n已作业：${formatDuration(elapsedSeconds.value)}\n已显示轨迹点：${pointCount.value} 个\n\n结束后由平台核算面积。`,
    confirmText: '确认结束',
    danger: true
  })
  if (!ok) return
  ending.value = true
  showLoading('提交中')
  try {
    const finished = await store.finish(order.value.trajectoryInfoId)
    // 作业结束：停止全局轨迹上报（只有这里 / 退出登录才停）
    stopLiveSession()
    if (!app.mockEnabled) {
      hideLoading()
      result.value = finished
      return
    }

    uni.showLoading({ title: '面积核算中', mask: true })
    await new Promise((r) => setTimeout(r, 1500))
    const settled = await store.settle(finished.trajectoryInfoId)
    hideLoading()
    result.value = settled
    await load()
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '结束作业失败'))
  } finally {
    ending.value = false
  }
}

function closeResult() {
  result.value = null
}

function goSettlement() {
  result.value = null
  go('/pages/settlement/index')
}

function openResultDetail() {
  if (!result.value) return
  const id = result.value.trajectoryInfoId
  result.value = null
  go(`/pages/work/detail?id=${encodeURIComponent(id)}`)
}
</script>

<template>
  <view class="page-root">
    <view class="page-head">
      <view class="icon-btn" @tap="goBack('/pages/home/index')">
        <SfIcon name="back" :size="40" color="#10231b" />
      </view>
      <text class="page-title grow">作业控制中心</text>
      <text class="status" :class="app.online ? 'status--ok' : 'status--review'">
        <view
          class="sync-dot"
          style="width: 12rpx; height: 12rpx; box-shadow: none"
          :style="{ background: app.online ? '#16794a' : '#b8730a' }"
        />
        {{ app.online ? '在线' : '离线' }}
      </text>
    </view>

    <view v-if="!WORK_SESSION_SUPPORTED_IN_REAL && !app.mockEnabled" class="real-notice">
      真实后端暂未提供开工 / 完工接口，当前仅可查看历史作业单。切换演示数据后可体验完整作业流程。
    </view>

    <view v-if="loading && !order" class="pad" style="padding-top: 32rpx">
      <view class="skeleton" style="height: 360rpx; border-radius: 48rpx" />
      <view class="skeleton" style="height: 480rpx; border-radius: 40rpx; margin-top: 28rpx" />
    </view>

    <view v-else-if="!order" class="empty" style="padding-top: 120rpx">
      <view class="empty-ico">
        <SfIcon name="satellite" :size="60" color="#1c6a4f" />
      </view>
      <text class="empty-title">当前没有进行中的作业</text>
      <text class="tiny" style="display: block; margin-top: 8rpx">
        接单后点「开始作业」，系统会自动采集 GPS 轨迹。
      </text>
      <view class="row gap-10" style="justify-content: center; margin-top: 32rpx">
        <view class="btn btn--ghost btn--sm" @tap="go('/pages/task/index')">去我的任务</view>
        <view class="btn btn--primary btn--sm" @tap="goAgent('当前作业怎么开始？')">问作业助手</view>
      </view>
    </view>

    <template v-else>
      <view class="work-hero" style="margin-top: 28rpx">
        <view class="row-between">
          <view class="work-flag" :class="{ 'work-flag--warn': paused || isPaused, 'work-flag--off': !app.online }">
            <view
              class="sync-dot"
              style="width: 12rpx; height: 12rpx; box-shadow: none; background: currentColor"
            />
            <text>{{ paused ? '待核算' : isPaused ? '已暂停' : app.online ? '作业中' : '网络离线' }}</text>
          </view>
          <text class="tiny" style="color: rgba(255, 255, 255, 0.55)">
            {{ order.trajectoryInfoId }}
          </text>
        </view>

        <view style="margin-top: 24rpx; font-size: 40rpx; font-weight: 800">
          {{ order.plotName }}
          <text class="tiny" style="color: rgba(255, 255, 255, 0.5); font-weight: 500; margin-left: 12rpx">
            {{ order.workTypeName }}
          </text>
        </view>

        <view class="work-timer">
          {{ formatDuration(elapsedSeconds) }}
          <text>{{ isPaused ? '已暂停 · 不计时' : '本次作业' }}</text>
        </view>

        <view class="work-metrics">
          <view class="work-metric">
            <text style="display: block">{{ liveArea != null ? formatArea(liveArea) : '—' }}</text>
            <text>核算面积 / 亩</text>
          </view>
          <view class="work-metric">
            <text style="display: block">{{ pointCount }}</text>
            <text>轨迹定位点</text>
          </view>
          <view class="work-metric">
            <text style="display: block; font-size: 30rpx; padding-top: 6rpx">
              {{ app.mockEnabled ? (order.pendingPoints ? '待同步' : '已同步') : receptionStatus }}
            </text>
            <text>{{ app.mockEnabled ? '数据上传' : '轨迹接收' }}</text>
          </view>
        </view>
      </view>

      <view style="padding: 28rpx 32rpx 0">
        <view class="map-box">
          <PlotMap
            :plot="currentPlot"
            :trajectory="showTrack && app.mockEnabled ? visibleTrack : []"
            :executed="showTrack ? executedPoints : []"
            :current="!app.mockEnabled && showTrack ? visibleTrack[visibleTrack.length - 1] ?? null : null"
            :width-rpx="686"
            :height-rpx="572"
          />
        </view>

        <view class="tool-row" style="padding: 0; margin-top: 20rpx">
          <view class="tool-chip" :class="{ 'tool-chip--on': showTrack }" @tap="showTrack = !showTrack">
            <SfIcon name="map" :size="32" color="#2c3f35" />
            <text>轨迹</text>
          </view>
          <view class="tool-chip" @tap="openMap">
            <SfIcon name="expand" :size="32" color="#2c3f35" />
            <text>放大地图</text>
          </view>
          <view class="tool-chip" @tap="syncTrajectory">
            <SfIcon name="sync" :size="32" color="#2c3f35" />
            <text>{{ app.mockEnabled ? '同步数据' : '刷新轨迹' }}</text>
          </view>
        </view>
        <view class="tiny muted" style="text-align: center; margin-top: 12rpx">
          {{ app.mockEnabled ? '演示轨迹' : liveError || (paused ? '完工后等待平台核算面积' : isPaused ? '作业已暂停，继续作业后恢复轨迹上报' : '每 3 秒读取终端已上报的轨迹') }}
        </view>
      </view>

      <view class="section">
        <view class="section-head"><text class="section-title">采集与上传</text></view>
        <view class="card" style="padding: 8rpx 30rpx">
          <view class="info-row">
            <text>定位状态</text>
            <text>{{ app.mockEnabled ? app.gpsLabel : gpsStatusText() }}</text>
          </view>
          <view class="info-row">
            <text>轨迹采集</text>
            <text>{{ app.mockEnabled ? `演示数据 · ${pointCount} 点` : `平台已存 · ${pointCount} 点` }}</text>
          </view>
          <view class="info-row">
            <text>{{ app.mockEnabled ? '数据上传' : '轨迹接收' }}</text>
            <text :style="{ color: isPaused || liveReporter.pendingPoints || order.pendingPoints ? '#b8730a' : '#16794a' }">
              {{
                app.mockEnabled
                  ? order.pendingPoints
                    ? `${order.pendingPoints} 条待上传`
                    : '已同步'
                  : isPaused
                    ? `已暂停 · 已推 ${Math.max(liveReporter.acceptedPoints, pointCount)} 点`
                    : `本机已推 ${Math.max(liveReporter.acceptedPoints, pointCount)} 点 · ${liveReporter.pendingPoints} 点待传`
              }}
            </text>
          </view>
          <view class="info-row">
            <text>作业数据归属</text>
            <text>仅本人账号可见</text>
          </view>
        </view>
      </view>

      <view class="section">
        <view class="section-head"><text class="section-title">作业单信息</text></view>
        <view class="card" style="padding: 8rpx 30rpx">
          <view class="info-row">
            <text>作业单号</text>
            <text>{{ order.trajectoryInfoId }}</text>
          </view>
          <view class="info-row">
            <text>作业地块</text>
            <text>{{ order.plotName }}</text>
          </view>
          <view class="info-row">
            <text>作业类型</text>
            <text>{{ order.workTypeName }}</text>
          </view>
          <view class="info-row">
            <text>作业单价</text>
            <text>{{ priceText }} 元/亩</text>
          </view>
          <view class="info-row">
            <text>开始时间</text>
            <text>{{ order.startTime }}</text>
          </view>
          <view class="info-row">
            <text>当前状态</text>
            <text>{{ WORK_STATUS_TEXT[order.status] }}</text>
          </view>
          <view v-if="order.amount" class="info-row">
            <text>核算金额</text>
            <text>¥{{ formatMoney(order.amount) }}</text>
          </view>
        </view>
      </view>

      <view class="pad" style="margin-top: 32rpx; margin-bottom: 16rpx">
        <view class="row gap-6" style="margin-bottom: 20rpx">
          <view class="btn btn--ghost grow" @tap="openDetail">作业单详情</view>
          <view class="btn btn--soft grow" @tap="navigateToPlot">
            <SfIcon name="navigation" :size="34" color="#0e3b2e" />
            <text>导航</text>
          </view>
        </view>
        <view
          v-if="order.status === 1 && !app.mockEnabled"
          class="btn btn--block"
          :class="{ 'btn--primary': isPaused, 'btn--ghost': !isPaused, 'dock-btn--disabled': pausing || ending }"
          style="margin-bottom: 16rpx"
          @tap="isPaused ? resumeWork() : pauseWork()"
        >
          <SfIcon :name="isPaused ? 'play' : 'pause'" :size="34" :color="isPaused ? '#ffffff' : '#0e3b2e'" />
          <text>{{ isPaused ? '继续作业' : '暂停作业' }}</text>
        </view>
        <view
          class="btn btn--danger btn--block"
          :class="{ 'dock-btn--disabled': order.status !== 1 || ending }"
          @tap="endWork"
        >
          <SfIcon name="stop" :size="36" color="#a92f24" />
          <text>结束本次作业</text>
        </view>
        <view class="tiny muted" style="text-align: center; margin-top: 16rpx">
          暂停不会结束本单，可跨天继续作业；结束后才由平台核算面积
        </view>
      </view>
    </template>

    <template v-if="result">
      <view class="backdrop" style="z-index: 96" @tap="closeResult" />
      <view class="sheet" style="z-index: 97">
        <view class="sheet-grip" />
        <view class="row gap-10">
          <view class="result-badge">
            <SfIcon name="check" :size="48" color="#0e3b2e" />
          </view>
          <view class="grow">
            <view class="sheet-title" style="font-size: 38rpx">
              {{ result.status === 2 ? '本次作业已结束' : '本次作业已完成' }}
            </view>
            <view class="sheet-sub">{{ result.plotName }} · {{ result.trajectoryInfoId }}</view>
          </view>
        </view>

        <view style="margin-top: 28rpx">
          <view class="tiny muted">{{ result.status === 2 ? '当前核算状态' : '平台核算面积' }}</view>
          <view v-if="result.status === 2" class="amount-big" style="font-size: 58rpx">待核算</view>
          <view v-else class="amount-big" style="font-size: 80rpx">
            {{ formatArea(result.area) }}
            <text>亩</text>
          </view>
          <view v-if="result.status === 2" class="tiny muted" style="margin-top: 10rpx">
            平台归档完成后，到作业详情刷新查看有效轨迹和面积。
          </view>
        </view>

        <view class="confirm-lines">
          <view class="confirm-line">
            <text>作业时长</text>
            <text>{{ formatDuration(elapsedSeconds) }}</text>
          </view>
          <view class="confirm-line">
            <text>轨迹点</text>
            <text>{{ result.status === 2 ? '待归档' : `${result.trajectory.length} 个` }}</text>
          </view>
          <view class="confirm-line">
            <text>核算金额</text>
            <text>{{ result.status === 2 ? '待核算' : `¥${formatMoney(result.amount)}` }}</text>
          </view>
          <view class="confirm-line">
            <text>回执编号</text>
            <text>{{ result.receiptNo || '--' }}</text>
          </view>
          <view class="confirm-line">
            <text>最近结束</text>
            <text>{{ formatTime(result.endTime) }}</text>
          </view>
        </view>

        <view class="sheet-actions">
          <view
            class="btn btn--ghost"
            @tap="result.status === 2 ? openResultDetail() : goSettlement()"
          >
            {{ result.status === 2 ? '查看详情' : '结算明细' }}
          </view>
          <view class="btn btn--primary" @tap="closeResult">完成</view>
        </view>
      </view>
    </template>
    <SfDialog />
  </view>
</template>

<style scoped>
/* 结果弹层固定在屏幕底部，不随页面滚动偏移（页面变长时也不会被顶到上方只露半截） */
.backdrop {
  position: fixed;
}

.sheet {
  position: fixed;
}

.real-notice {
  margin: 20rpx 32rpx 0;
  padding: 20rpx 24rpx;
  border-radius: 28rpx;
  background: var(--amber-soft);
  border: 2rpx solid #f7d59b;
  color: #7a4b05;
  font-size: 24rpx;
  line-height: 1.6;
}

.empty-ico {
  display: flex;
  justify-content: center;
  margin-bottom: 20rpx;
}

.empty-title {
  display: block;
  font-size: 32rpx;
  font-weight: 800;
  color: var(--ink-2);
}

.result-badge {
  width: 96rpx;
  height: 96rpx;
  border-radius: 30rpx;
  background: var(--lime-soft);
  color: var(--green-800);
  display: grid;
  place-items: center;
  flex: none;
}

.work-timer text {
  font-size: 28rpx;
  color: rgba(255, 255, 255, 0.6);
  font-weight: 600;
  margin-left: 12rpx;
  letter-spacing: 0;
}

.work-metric {
  min-width: 0;
}

.work-metric text:first-child {
  display: block;
  max-width: 100%;
  font-size: 36rpx;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
  /* 数值/状态文案变化时保持单行，避免指标行高度变化把页面上下拉扯 */
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.25;
}

.work-metric text:last-child {
  font-size: 21rpx;
  color: rgba(255, 255, 255, 0.62);
}

.amount-big text {
  font-size: 28rpx;
  font-weight: 700;
  color: var(--muted);
  margin-left: 6rpx;
}
</style>
