<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import PlotMap from '@/components/PlotMap.vue'
import type { Plot, WorkOrder } from '@/types'
import type { TrackPoint } from '@/mock/trajectory'
import { fetchCurrentWork, fetchWorkDetail } from '@/api/work'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { trackLength } from '@/mock/trajectory'
import { formatArea, formatMoney } from '@/utils/format'
import { errorMessage, toast } from '@/utils/ui'
import { go, goBack, openNavigation as openMapNavigation } from '@/utils/nav'

const plots = ref<Plot[]>([])
const plot = ref<Plot | null>(null)
const order = ref<WorkOrder | null>(null)
const ratio = ref(100)
const playing = ref(false)
const loading = ref(true)
const error = ref('')
let playTimer: ReturnType<typeof setInterval> | null = null

const trajectory = computed<TrackPoint[]>(() => order.value?.trajectory || [])

const executed = computed<TrackPoint[]>(() => {
  if (!trajectory.value.length) return []
  const count = Math.max(1, Math.floor((trajectory.value.length * ratio.value) / 100))
  return trajectory.value.slice(0, count)
})

const lengthKm = computed(() => {
  const meters = trackLength(trajectory.value)
  return meters > 0 ? (meters / 1000).toFixed(2) : '0'
})

onLoad(async (query) => {
  const plotId = query?.plotId != null ? String(query.plotId) : ''
  const orderId = String(query?.orderId || '')
  try {
    plots.value = await fetchPlots()
    // 后端暂无作业会话/轨迹详情接口时，不影响地块地图展示
    try {
      order.value = orderId ? await fetchWorkDetail(orderId) : await fetchCurrentWork()
    } catch {
      order.value = null
    }
    const targetId = plotId || order.value?.plotId || plots.value[0]?.plotId
    plot.value = plots.value.find((p) => String(p.plotId) === String(targetId)) || null
    // 地块可能不在地块列表首页（前 50 条），按 ID 单独补拉
    if (!plot.value && targetId) {
      plot.value = await fetchPlotById(targetId).catch(() => null)
    }
    if (plot.value && trajectory.value.length) {
      ratio.value = 0
    }
    // 从作业单详情点「轨迹回放」进入时自动开始回放
    if (String(query?.replay || '') === '1' && trajectory.value.length) {
      setTimeout(() => togglePlay(), 300)
    }
  } catch (e) {
    error.value = errorMessage(e, '地块数据加载失败')
  } finally {
    loading.value = false
  }
})

onUnmounted(() => {
  if (playTimer) clearInterval(playTimer)
})

function onRatioChange(e: any) {
  ratio.value = Number(e.detail.value)
}

function togglePlay() {
  if (!trajectory.value.length) {
    toast('当前没有可回放轨迹')
    return
  }
  if (playing.value) {
    playing.value = false
    if (playTimer) clearInterval(playTimer)
    playTimer = null
    return
  }
  playing.value = true
  if (ratio.value >= 100) ratio.value = 0
  playTimer = setInterval(() => {
    ratio.value = Math.min(100, ratio.value + 2)
    if (ratio.value >= 100 && playTimer) {
      clearInterval(playTimer)
      playTimer = null
      playing.value = false
    }
  }, 160)
}

function openNavigation() {
  if (!plot.value) return
  openMapNavigation({
    latitude: plot.value.center.latitude,
    longitude: plot.value.center.longitude,
    name: plot.value.plotName,
    address: plot.value.address
  })
}

function openWork() {
  if (!order.value) return
  go(`/pages/work/detail?id=${encodeURIComponent(order.value.trajectoryInfoId)}`)
}
</script>

<template>
  <view class="page-root">
    <view class="page-head">
      <view class="icon-btn" @tap="goBack('/pages/task/index')">
        <SfIcon name="back" :size="40" color="#10231b" />
      </view>
      <text class="page-title grow">地块档案</text>
    </view>

    <view v-if="loading" class="pad" style="padding-top: 32rpx">
      <view class="skeleton" style="height: 380rpx; border-radius: 44rpx" />
      <view class="skeleton" style="height: 200rpx; border-radius: 36rpx; margin-top: 24rpx" />
    </view>

    <view v-else-if="error" class="card empty" style="margin: 40rpx 32rpx; padding: 60rpx 40rpx">
      <view class="empty-ico"><SfIcon name="alert" :size="56" color="#c47a0a" /></view>
      <text class="empty-title">{{ error }}</text>
    </view>

    <template v-else-if="plot">
      <view class="pad" style="padding-top: 8rpx">
        <view class="card" style="padding: 30rpx">
          <view class="row-between">
            <view class="plot-name">
              {{ plot.plotName }}
            </view>
            <text class="status status--done">本人地块</text>
          </view>
          <view class="task-meta">
            <text>{{ formatArea(plot.area) }} 亩</text>
            <text>{{ plot.address }}</text>
          </view>
          <view class="plot-map-wrap" style="margin-top: 22rpx">
            <PlotMap
              :plot="plot"
              :trajectory="trajectory"
              :executed="executed"
              :width-rpx="622"
              :height-rpx="304"
              :legend="!!trajectory.length"
            />
          </view>
          <view class="task-actions">
            <view class="btn btn--primary btn--block" @tap="openNavigation">
              <SfIcon name="navigation" :size="34" color="#ffffff" />
              <text>导航到地块</text>
            </view>
          </view>
        </view>

        <view v-if="order" class="card" style="padding: 30rpx; margin-top: 20rpx">
          <view class="row-between">
            <text class="section-title" style="font-size: 30rpx">作业轨迹</text>
            <text class="tiny muted">{{ trajectory.length }} 点 · {{ lengthKm }} km</text>
          </view>
          <view class="row-between" style="margin-top: 24rpx">
            <text class="strong">轨迹回放</text>
            <text class="tiny muted">{{ ratio }}%</text>
          </view>
          <slider
            :value="ratio"
            min="0"
            max="100"
            step="1"
            active-color="#c8f45a"
            background-color="#dbe3d3"
            block-color="#0e3b2e"
            block-size="22"
            style="margin: 12rpx 0"
            @changing="onRatioChange"
            @change="onRatioChange"
          />
          <view class="task-actions" style="margin-top: 8rpx">
            <view class="btn btn--ghost grow" @tap="togglePlay">
              <SfIcon :name="playing ? 'pause' : 'play'" :size="32" color="#10231b" />
              <text>{{ playing ? '暂停回放' : '开始回放' }}</text>
            </view>
            <view class="btn btn--primary grow" @tap="openWork">作业单详情</view>
          </view>
        </view>

        <view v-if="order" class="card track-card" @tap="openWork">
          <view class="track-main">
            <text class="track-no">{{ order.trajectoryInfoId }}</text>
            <view class="track-meta">
              <text>{{ order.workTypeName }}</text>
              <text class="track-dot">·</text>
              <text>{{ order.totalPoints }} 轨迹点</text>
            </view>
          </view>
          <view class="track-side">
            <text class="track-money">{{ order.amount != null ? '¥' + formatMoney(order.amount) : '—' }}</text>
            <text class="track-state">
              {{ order.status === 3 ? '已完成' : order.status === 1 ? '作业中' : '待核算' }}
            </text>
          </view>
        </view>
      </view>

      <view class="tiny muted footnote">
        地块边界、作业轨迹与核算面积均由平台按 GPS 数据生成。
      </view>
    </template>
  </view>
</template>

<style scoped>
.empty-ico {
  display: flex;
  justify-content: center;
  margin-bottom: 20rpx;
}

.empty-title {
  display: block;
  font-size: 30rpx;
  font-weight: 700;
  color: var(--ink-2);
}

.track-card {
  display: flex;
  align-items: center;
  gap: 24rpx;
  margin-top: 24rpx;
  padding: 30rpx 32rpx;
}

.track-main {
  flex: 1;
  min-width: 0;
}

.track-no {
  display: block;
  font-size: 28rpx;
  font-weight: 700;
  line-height: 1.4;
  color: var(--ink-2);
  word-break: break-all;
}

.track-meta {
  display: flex;
  align-items: center;
  gap: 10rpx;
  margin-top: 12rpx;
  font-size: 23rpx;
  color: var(--muted);
}

.track-dot {
  opacity: 0.6;
}

.track-side {
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 10rpx;
}

.track-money {
  font-size: 36rpx;
  font-weight: 800;
  line-height: 1.1;
  color: var(--green-700);
  font-variant-numeric: tabular-nums;
}

.track-state {
  font-size: 21rpx;
  line-height: 1;
  color: var(--green-700);
  background: rgba(28, 106, 79, 0.08);
  border-radius: 999rpx;
  padding: 8rpx 16rpx;
}

.footnote {
  text-align: center;
  margin: 32rpx 48rpx 20rpx;
  line-height: 1.7;
}
</style>
