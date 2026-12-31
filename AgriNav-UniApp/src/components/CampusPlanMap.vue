<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import type { Plot } from '@/types'
import { campusPlan, lastPlanFrame, planPathAt } from '@/utils/campusPlan'
import PlotMap from './PlotMap.vue'
import SfIcon from './SfIcon.vue'

defineProps<{ plot: Plot; heightRpx: number }>()
const frame = ref(0)
const playing = ref(false)
const path = computed(() => planPathAt(frame.value))
const percent = computed(() => Math.round(frame.value * 100 / lastPlanFrame))
let timer: ReturnType<typeof setInterval> | undefined

function pause() {
  clearInterval(timer)
  timer = undefined
  playing.value = false
}

function togglePlay() {
  if (playing.value) return pause()
  if (frame.value >= lastPlanFrame) frame.value = 0
  playing.value = true
  timer = setInterval(() => {
    frame.value++
    if (frame.value >= lastPlanFrame) pause()
  }, 80)
}

function seek(event: { detail: { value: number } }) {
  pause()
  frame.value = Number(event.detail.value)
}

defineExpose({ pause })
onUnmounted(pause)
</script>

<template>
  <view>
    <view class="task-hero-map" :style="{ height: heightRpx + 'rpx' }">
      <PlotMap
        :plot="plot"
        :trajectory="campusPlan"
        :executed="path"
        :current="path[path.length - 1]"
        :width-rpx="622"
        :height-rpx="heightRpx"
        planned
      />
    </view>
    <view class="row-between" style="margin-top: 24rpx">
      <view class="plan-play" @tap="togglePlay">
        <SfIcon :name="playing ? 'pause' : 'play'" :size="30" color="#14513d" />
        <text>{{ playing ? '暂停回放' : frame === lastPlanFrame ? '重新回放' : frame ? '继续回放' : '计划路线回放' }}</text>
      </view>
      <text class="tiny muted">演示进度 {{ percent }}%</text>
    </view>
    <slider
      :value="frame" :min="0" :max="lastPlanFrame" :step="1"
      active-color="#c8f45a" background-color="#dbe3d3" block-color="#0e3b2e"
      :block-size="20" style="margin: 12rpx 0"
      @changing="seek" @change="seek"
    />
  </view>
</template>

<style scoped>
.plan-play {
  display: flex;
  align-items: center;
  gap: 10rpx;
  min-height: 64rpx;
  color: #14513d;
  font-size: 28rpx;
  font-weight: 600;
}
</style>
