<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import PlotMap from '@/components/PlotMap.vue'
import type { Plot, WorkOrder } from '@/types'
import { fetchWorkDetail } from '@/api/work'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { WORK_STATUS_TEXT } from '@/utils/constants'
import { formatArea, formatDuration, formatMoney } from '@/utils/format'
import { errorMessage, toast } from '@/utils/ui'
import { go, goBack } from '@/utils/nav'
import { useWorkStore } from '@/stores/work'

const store = useWorkStore()
const order = ref<WorkOrder | null>(null)
const plot = ref<Plot | null>(null)
const loading = ref(true)
const refreshing = ref(false)
const error = ref('')
const orderId = ref('')

const duration = computed(() => {
  if (!order.value) return 0
  const start = new Date(order.value.startTime.replace(' ', 'T')).getTime()
  const end = order.value.endTime
    ? new Date(order.value.endTime.replace(' ', 'T')).getTime()
    : Date.now()
  return Math.max(0, (end - start) / 1000)
})

const statusClass = computed(() => {
  if (!order.value) return 'status--done'
  if (order.value.status === 1) return 'status--doing'
  if (order.value.status === 2) return 'status--review'
  if (order.value.status === 0) return 'status--todo'
  return 'status--done'
})

onLoad((query) => {
  orderId.value = String(query?.id || '')
  if (!orderId.value) {
    error.value = '缺少作业单号'
    loading.value = false
  }
})

// 每次返回本页都重新请求，平台手动归档后无需杀掉 App 才能看到面积
onShow(() => {
  if (orderId.value) void load()
})

async function load() {
  if (!orderId.value || refreshing.value) return
  if (order.value) refreshing.value = true
  else loading.value = true
  error.value = ''
  try {
    const statusHint =
      store.current?.trajectoryInfoId === orderId.value ? store.current.status : undefined
    const [detail, plots] = await Promise.all([
      fetchWorkDetail(orderId.value, statusHint),
      fetchPlots().catch(() => [])
    ])
    order.value = detail
    // 地块可能不在地块列表首页（前 50 条），按 ID 单独补拉，保证地图能画出边界
    let hit = plots.find((p) => p.plotId === detail.plotId) || null
    if (!hit && detail.plotId) {
      hit = await fetchPlotById(detail.plotId).catch(() => null)
    }
    plot.value = hit
  } catch (e) {
    error.value = errorMessage(e, '作业单加载失败')
    if (order.value) toast(error.value)
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

function openMap() {
  if (!order.value) return
  go(
    `/pages/map/index?plotId=${order.value.plotId}&orderId=${encodeURIComponent(
      order.value.trajectoryInfoId
    )}&replay=1`
  )
}

async function handleSync() {
  if (!order.value) return
  try {
    const count = await store.sync(order.value.trajectoryInfoId)
    toast(count > 0 ? `已同步 ${count} 个轨迹点` : '没有待同步数据')
  } catch (e) {
    toast(errorMessage(e, '同步失败'))
  }
}
</script>

<template>
  <view class="page-root">
    <view class="page-head">
      <view class="icon-btn" @tap="goBack('/pages/work/index')">
        <SfIcon name="back" :size="40" color="#10231b" />
      </view>
      <text class="page-title grow">作业单详情</text>
      <view class="icon-btn" @tap="load">
        <SfIcon name="sync" :size="36" color="#10231b" />
      </view>
      <view class="icon-btn" @tap="openMap">
        <SfIcon name="map" :size="38" color="#10231b" />
      </view>
    </view>

    <view v-if="loading" class="pad" style="padding-top: 32rpx">
      <view class="skeleton" style="height: 420rpx; border-radius: 44rpx" />
      <view class="skeleton" style="height: 460rpx; border-radius: 40rpx; margin-top: 24rpx" />
    </view>

    <view v-else-if="error && !order" class="card empty" style="margin: 40rpx 32rpx; padding: 60rpx 40rpx">
      <view class="empty-ico"><SfIcon name="alert" :size="56" color="#c47a0a" /></view>
      <text class="empty-title">{{ error }}</text>
      <view style="margin-top: 24rpx">
        <view class="btn btn--ghost btn--sm" @tap="goBack('/pages/work/index')">返回</view>
      </view>
    </view>

    <template v-else-if="order">
      <view v-if="error" class="detail-error">
        <text class="grow">{{ error }}</text>
        <text class="detail-retry" @tap="load">重试</text>
      </view>
      <view style="padding: 32rpx 32rpx 0">
        <view class="card" style="padding: 30rpx">
          <view class="row-between">
            <view class="grow">
              <view class="plot-name" style="font-size: 42rpx">
                {{ order.plotName }}
                <text class="plot-code">{{ order.workTypeName }}</text>
              </view>
              <view class="task-meta">
                <text>{{ order.address }}</text>
              </view>
            </view>
            <text class="status" :class="statusClass">{{ WORK_STATUS_TEXT[order.status] }}</text>
          </view>

          <view class="stats stats--detail">
            <view class="stat">
              <view class="stat-num">
                {{ order.area ? formatArea(order.area) : '—' }}<text class="stat-num-unit">亩</text>
              </view>
              <view class="stat-label">核算面积</view>
            </view>
            <view class="stat">
              <view class="stat-num">
                {{ order.amount != null ? formatMoney(order.amount) : '—' }}<text class="stat-num-unit">元</text>
              </view>
              <view class="stat-label">作业金额</view>
            </view>
            <view class="stat">
              <view class="stat-num stat-num--time">{{ formatDuration(duration) }}</view>
              <view class="stat-label">作业时长</view>
            </view>
          </view>

          <view class="task-hero-map" style="height: 440rpx">
            <PlotMap
              :plot="plot"
              :trajectory="order.trajectory"
              :executed="order.trajectory"
              :width-rpx="622"
              :height-rpx="440"
            />
          </view>
          <view class="task-actions">
            <view class="btn btn--ghost btn--block" @tap="openMap">
              <SfIcon name="play" :size="30" color="#10231b" />
              <text>轨迹回放</text>
            </view>
          </view>
        </view>
      </view>

      <view class="section">
        <view class="section-head"><text class="section-title">作业单信息</text></view>
        <view class="card" style="padding: 8rpx 30rpx">
          <view class="info-row"><text>作业单号</text><text>{{ order.trajectoryInfoId }}</text></view>
          <view class="info-row"><text>地块</text><text>{{ order.plotName }}</text></view>
          <view class="info-row"><text>地址</text><text>{{ order.address }}</text></view>
          <view class="info-row"><text>作业类型</text><text>{{ order.workTypeName }}</text></view>
          <view class="info-row"><text>作业手机号</text><text>{{ order.phoneNumber }}</text></view>
          <view class="info-row"><text>开始时间</text><text>{{ order.startTime }}</text></view>
          <view class="info-row"><text>结束时间</text><text>{{ order.endTime || '--' }}</text></view>
          <view class="info-row"><text>作业幅宽</text><text>{{ order.width ? `${order.width} m` : '--' }}</text></view>
          <view class="info-row">
            <text>轨迹点数</text>
            <text>{{ order.status === 2 ? '待归档' : order.totalPoints }}</text>
          </view>
          <view class="info-row"><text>待同步点数</text><text>{{ order.pendingPoints }}</text></view>
          <view class="info-row"><text>回执编号</text><text>{{ order.receiptNo || '--' }}</text></view>
        </view>
      </view>

      <view class="task-actions" style="padding: 0 32rpx; margin-top: 32rpx">
        <view
          class="btn btn--soft grow"
          :class="{ 'dock-btn--disabled': order.pendingPoints === 0 }"
          @tap="handleSync"
        >
          同步轨迹
        </view>
        <view v-if="order.status === 1" class="btn btn--primary grow" @tap="go('/pages/work/index')">
          前往作业控制台
        </view>
        <view v-else-if="order.status === 2" class="btn btn--primary grow" @tap="load">
          {{ refreshing ? '刷新中…' : '刷新核算结果' }}
        </view>
      </view>

      <view class="tiny muted footnote">
        {{
          order.status === 2
            ? '平台尚未完成有效轨迹归档，面积和轨迹点数暂不显示；归档完成后点击刷新。'
            : '作业轨迹与核算结果由平台统一生成，助手不会自行计算。'
        }}
      </view>
    </template>
  </view>
</template>

<style scoped>
.detail-error {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin: 24rpx 32rpx 0;
  padding: 20rpx 24rpx;
  border-radius: 24rpx;
  background: #fff1ed;
  color: #a13c2d;
  font-size: 25rpx;
  line-height: 1.5;
}

.detail-retry {
  flex-shrink: 0;
  color: #14513d;
  font-weight: 700;
}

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

.stats--detail {
  margin-top: 32rpx;
}

.stats--detail .stat {
  padding: 30rpx 12rpx;
}

.stats--detail .stat-num {
  font-size: 44rpx;
  line-height: 1.15;
  letter-spacing: -0.01em;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.stats--detail .stat-num--time {
  font-size: 34rpx;
}

.stats--detail .stat-num-unit {
  font-size: 24rpx;
}

.stats--detail .stat-label {
  margin-top: 10rpx;
}

.footnote {
  text-align: center;
  margin: 36rpx 48rpx 20rpx;
  line-height: 1.7;
}
</style>
