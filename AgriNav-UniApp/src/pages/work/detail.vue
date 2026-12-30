<script setup lang="ts">
import { computed, ref } from 'vue'
import { onHide, onLoad, onShow } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import PlotMap from '@/components/PlotMap.vue'
import CampusPlanMap from '@/components/CampusPlanMap.vue'
import { campusOrderId, isCampusPlot } from '@/utils/campusPlan'
import type { Plot, WorkOrder } from '@/types'
import { fetchWorkDetail, fetchWorkReview, submitWorkReview } from '@/api/work'
import SfDialog from '@/components/SfDialog.vue'
import { showDialog } from '@/utils/dialog'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { WORK_STATUS_TEXT } from '@/utils/constants'
import { formatArea, formatDuration, formatMoney } from '@/utils/format'
import { errorMessage, showLoading, hideLoading, toast } from '@/utils/ui'
import { go, goBack } from '@/utils/nav'
import { useWorkStore } from '@/stores/work'

const store = useWorkStore()
const order = ref<WorkOrder | null>(null)
const plot = ref<Plot | null>(null)
const planMap = ref<InstanceType<typeof CampusPlanMap> | null>(null)
const showPlan = computed(() => isCampusPlot(plot.value?.plotId) && !!plot.value?.boundary.length
  && order.value?.trajectoryInfoId === campusOrderId && !!order.value.endTime
  && String(order.value.plotId) === String(plot.value?.plotId) && order.value.status !== 1)
onHide(() => planMap.value?.pause())
const loading = ref(true)
const refreshing = ref(false)
const error = ref('')
const orderId = ref('')
const review = ref<Awaited<ReturnType<typeof fetchWorkReview>>>(null)
const reviewSubmitting = ref(false)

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
    let hit = plots.find((p) => String(p.plotId) === String(detail.plotId)) || null
    if (!hit && detail.plotId) {
      hit = await fetchPlotById(detail.plotId).catch(() => null)
    }
    plot.value = hit
    review.value = await fetchWorkReview(detail.trajectoryInfoId).catch(() => null)
  } catch (e) {
    error.value = errorMessage(e, '作业单加载失败')
    if (order.value) toast(error.value)
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

const REVIEW_STATUS_TEXT: Record<number, string> = {
  0: '待队长初核',
  1: '初核通过（待管理员终审）',
  2: '初核驳回',
  3: '终审通过',
  4: '终审驳回'
}
const reviewStatusText = computed(() => {
  if (!review.value) return '未申请'
  return REVIEW_STATUS_TEXT[review.value.status] || '处理中'
})
// 已核算 + 没有进行中的复核（未申请 / 被驳回）才允许申请
const canReview = computed(() => {
  const o = order.value
  if (!o || o.area == null || o.area <= 0) return false
  if (!review.value) return true
  return review.value.status === 2 || review.value.status === 4
})
async function openReview() {
  const o = order.value
  if (!o || reviewSubmitting.value) return
  const areaText = await showDialog({
    title: '主张面积（亩）',
    content: `当前系统核算面积 ${o.area} 亩，请填写你认为的实际有效面积，供队长与管理员复核。`,
    editable: true,
    inputType: 'digit',
    defaultValue: String(o.area),
    placeholder: '如 40',
    confirmText: '下一步'
  })
  if (typeof areaText !== 'string' || !areaText) return
  const claimed = Number(areaText)
  if (!Number.isFinite(claimed) || claimed <= 0) {
    toast('请输入大于 0 的面积')
    return
  }
  const reasonText = await showDialog({
    title: '申请原因',
    content: '说明面积差异的原因，方便队长核实（至少 2 个字）。',
    editable: true,
    inputType: 'text',
    placeholder: '如：GPS 轨迹漏采，实际作业约 40 亩',
    confirmText: '提交申请'
  })
  if (typeof reasonText !== 'string') return
  const reason = reasonText.trim()
  if (reason.length < 2) {
    toast('请填写复核原因')
    return
  }
  reviewSubmitting.value = true
  showLoading('提交复核申请')
  try {
    await submitWorkReview(o.trajectoryInfoId, claimed, reason)
    hideLoading()
    toast('复核申请已提交，等待队长初核')
    review.value = await fetchWorkReview(o.trajectoryInfoId).catch(() => null)
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '提交复核申请失败'))
  } finally {
    reviewSubmitting.value = false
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

          <CampusPlanMap v-if="showPlan && plot" ref="planMap" :plot="plot" :height-rpx="440" />
          <view v-else class="task-hero-map" style="height: 440rpx">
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
              <text>{{ showPlan ? '归档轨迹回放' : '轨迹回放' }}</text>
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

      <view class="section" v-if="order.area != null">
        <view class="section-head"><text class="section-title">面积复核</text></view>
        <view class="card" style="padding: 8rpx 30rpx">
          <view class="info-row"><text>当前状态</text><text>{{ reviewStatusText }}</text></view>
          <view v-if="review" class="info-row"><text>复核单号</text><text>{{ review.reviewNo }}</text></view>
          <view v-if="review && review.claimedArea != null" class="info-row">
            <text>主张面积</text><text>{{ review.claimedArea }} 亩</text>
          </view>
          <view v-if="review && review.reason" class="info-row">
            <text>申请原因</text><text style="max-width: 420rpx">{{ review.reason }}</text>
          </view>
          <view v-if="review && review.initialComment" class="info-row">
            <text>初核意见</text><text style="max-width: 420rpx">{{ review.initialComment }}</text>
          </view>
          <view v-if="review && review.finalComment" class="info-row">
            <text>终审意见</text><text style="max-width: 420rpx">{{ review.finalComment }}</text>
          </view>
        </view>
        <view v-if="canReview" class="task-actions" style="padding: 0 32rpx; margin-top: 20rpx">
          <view class="btn btn--soft btn--block" @tap="openReview">申请面积复核</view>
        </view>
        <view class="tiny muted footnote" v-if="!review">
          对核算面积有异议可提交复核，由队长初核、管理员终审。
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
    <SfDialog />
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
