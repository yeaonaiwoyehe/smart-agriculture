<script setup lang="ts">
import { dialogState, settleDialog } from '@/utils/dialog'

const state = dialogState()

function onConfirm() {
  settleDialog(state.editable ? String(state.inputValue ?? '').trim() : true)
}

function onCancel() {
  settleDialog(state.editable ? null : false)
}

function onMaskTap() {
  // 无取消按钮的信息弹窗：点蒙层视为确认，避免流程卡住
  if (state.showCancel) onCancel()
  else onConfirm()
}
</script>

<template>
  <view v-if="state.open" class="dialog-mask" @tap="onMaskTap">
    <view class="dialog-card" @tap.stop>
      <text class="dialog-title">{{ state.title }}</text>
      <text v-if="state.content" class="dialog-content">{{ state.content }}</text>
      <input
        v-if="state.editable"
        v-model="state.inputValue"
        class="dialog-input"
        :type="state.inputType"
        :placeholder="state.placeholder"
        placeholder-class="dialog-placeholder"
      />
      <view class="dialog-actions">
        <view v-if="state.showCancel" class="dialog-btn dialog-btn--ghost" @tap="onCancel">
          {{ state.cancelText }}
        </view>
        <view
          class="dialog-btn dialog-btn--primary"
          :class="{ 'dialog-btn--danger': state.danger }"
          @tap="onConfirm"
        >
          {{ state.confirmText }}
        </view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.dialog-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 1200;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 64rpx;
  background: rgba(8, 24, 18, 0.45);
  animation: dialog-fade 0.18s ease-out;
}

.dialog-card {
  width: 640rpx;
  max-width: 100%;
  padding: 44rpx 40rpx 36rpx;
  border-radius: 44rpx;
  background: #ffffff;
  box-shadow: 0 24rpx 64rpx rgba(8, 24, 18, 0.24);
  animation: dialog-pop 0.2s cubic-bezier(0.34, 1.4, 0.64, 1);
}

.dialog-title {
  display: block;
  font-size: 34rpx;
  font-weight: 800;
  color: #10231b;
  line-height: 1.4;
}

.dialog-content {
  display: block;
  margin-top: 20rpx;
  font-size: 28rpx;
  line-height: 1.65;
  color: #5b6b62;
  white-space: pre-line;
}

.dialog-input {
  margin-top: 28rpx;
  height: 92rpx;
  padding: 0 28rpx;
  border-radius: 24rpx;
  background: #f0f6f1;
  border: 2rpx solid #dbe7de;
  font-size: 32rpx;
  font-weight: 700;
  color: #10231b;
}

.dialog-placeholder {
  color: #9aaea3;
  font-weight: 400;
}

.dialog-actions {
  display: flex;
  gap: 20rpx;
  margin-top: 40rpx;
}

.dialog-btn {
  flex: 1;
  height: 84rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 999rpx;
  font-size: 30rpx;
  font-weight: 700;
}

.dialog-btn--ghost {
  background: #eef4ef;
  color: #14513d;
}

.dialog-btn--primary {
  background: linear-gradient(135deg, #1c6a4f, #2b8f63);
  color: #ffffff;
  box-shadow: 0 10rpx 24rpx rgba(28, 106, 79, 0.28);
}

.dialog-btn--danger {
  background: linear-gradient(135deg, #c0392b, #d9534f);
  box-shadow: 0 10rpx 24rpx rgba(192, 57, 43, 0.26);
}

@keyframes dialog-fade {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes dialog-pop {
  from {
    opacity: 0;
    transform: translateY(24rpx) scale(0.94);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}
</style>
