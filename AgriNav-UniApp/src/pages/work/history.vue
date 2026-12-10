<script setup lang="ts">
import { computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import type { WorkOrder, WorkStatus } from '@/types'
import { useWorkStore } from '@/stores/work'
import { WORK_STATUS_TEXT } from '@/utils/constants'
import { formatArea, formatDate, formatMoney } from '@/utils/format'
import { go, goBack } from '@/utils/nav'

const store = useWorkStore()
const list = computed(() => store.history)
const loading = computed(() => store.loading)
const error = computed(() => store.error)

onShow(() => {
  void store.refreshHistory()
})

function statusClass(status: WorkStatus): string {
  if (status === 1) return 'status--doing'
  if (status === 2) return 'status--review'
  if (status === 0) return 'status--todo'
  return 'status--done'
}

function areaText(item: WorkOrder): string {
  if (item.status === 2) return '待核算'
  return item.area == null ? '—' : `${formatArea(item.area)} 亩`
}

function pointsText(item: WorkOrder): string {
  if (item.status === 2) return '待归档'
  return `${item.totalPoints} 个`
}

function amountText(item: WorkOrder): string {
  return item.amount == null ? '—' : `¥${formatMoney(item.amount)}`
}

function openDetail(item: WorkOrder) {
  go(`/pages/work/detail?id=${encodeURIComponent(item.trajectoryInfoId)}`)
}
</script>

<template>
  <view class="page-root">
    <view class="page-head">
      <view class="icon-btn" @tap="goBack('/pages/home/index')">
        <SfIcon name="back" :size="40" color="#10231b" />
      </view>
      <text class="page-title grow">作业记录</text>
      <view class="icon-btn" @tap="store.refreshHistory()">
        <SfIcon name="refresh" :size="38" color="#10231b" />
      </view>
    </view>

    <view class="record-summary">
      <text class="record-summary-title">我的作业单</text>
      <text class="record-summary-count">共 {{ list.length }} 条</text>
    </view>

    <view v-if="error" class="record-error">{{ error }}</view>

    <view class="record-list">
      <view v-if="loading && !list.length" class="card record-card">
        <view class="skeleton" style="height: 40rpx; width: 65%" />
        <view class="skeleton" style="height: 26rpx; width: 85%; margin-top: 20rpx" />
        <view class="skeleton" style="height: 70rpx; margin-top: 26rpx" />
      </view>

      <view
        v-for="item in list"
        :key="item.trajectoryInfoId"
        class="card record-card"
        @tap="openDetail(item)"
      >
        <view class="row-between">
          <view class="grow record-main">
            <view class="plot-name">{{ item.plotName }}</view>
            <view class="task-meta">
              <text>{{ item.workTypeName }}</text>
              <text>{{ formatDate(item.startTime) }}</text>
            </view>
          </view>
          <text class="status" :class="statusClass(item.status)">
            {{ WORK_STATUS_TEXT[item.status] }}
          </text>
        </view>

        <view class="record-stats">
          <view>
            <text class="record-stat-label">核算面积</text>
            <view class="record-stat-value">{{ areaText(item) }}</view>
          </view>
          <view style="text-align: center">
            <text class="record-stat-label">作业金额</text>
            <view class="record-stat-value">{{ amountText(item) }}</view>
          </view>
          <view style="text-align: right">
            <text class="record-stat-label">有效轨迹</text>
            <view class="record-stat-value">{{ pointsText(item) }}</view>
          </view>
        </view>

        <view class="record-foot">
          <text class="record-id">{{ item.trajectoryInfoId }}</text>
          <view class="record-link">
            <text>查看详情</text>
            <SfIcon name="chevron" :size="26" color="#1c6a4f" />
          </view>
        </view>
      </view>

      <view v-if="!loading && !list.length" class="card empty record-empty">
        <view class="empty-ico">
          <SfIcon name="satellite" :size="60" color="#1c6a4f" />
        </view>
        <text class="empty-title">还没有作业记录</text>
        <text class="tiny" style="display: block; margin-top: 8rpx">
          开始并完成一次作业后，可在这里查看轨迹和核算面积
        </text>
      </view>
    </view>
  </view>
</template>

<style scoped>
.record-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12rpx 36rpx 22rpx;
}

.record-summary-title {
  font-size: 30rpx;
  font-weight: 700;
  color: var(--ink);
}

.record-summary-count {
  font-size: 25rpx;
  color: var(--muted);
}

.record-error {
  margin: 0 32rpx 20rpx;
  padding: 22rpx 24rpx;
  border-radius: 24rpx;
  background: #fff1ed;
  color: #a13c2d;
  font-size: 25rpx;
  line-height: 1.5;
}

.record-list {
  padding: 0 32rpx 32rpx;
}

.record-card {
  margin-bottom: 22rpx;
  padding: 28rpx;
}

.record-main {
  min-width: 0;
}

.record-stats {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  margin-top: 26rpx;
  padding: 22rpx 24rpx;
  border-radius: 24rpx;
  background: var(--bg);
}

.record-stat-label {
  display: block;
  margin-bottom: 8rpx;
  font-size: 23rpx;
  color: var(--muted);
}

.record-stat-value {
  font-size: 34rpx;
  font-weight: 800;
  color: var(--green-800);
}

.record-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 22rpx;
  padding-top: 20rpx;
  border-top: 2rpx solid var(--line);
}

.record-id {
  min-width: 0;
  font-size: 23rpx;
  color: var(--muted);
  word-break: break-all;
}

.record-link {
  display: flex;
  align-items: center;
  flex-shrink: 0;
  gap: 4rpx;
  font-size: 25rpx;
  font-weight: 700;
  color: var(--green-700);
}

.record-empty {
  padding: 64rpx 40rpx;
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
}
</style>
