<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import { changePassword, changePhone, fetchImageCaptcha, type ImageCaptcha } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import { maskPhone } from '@/utils/format'
import { goBack } from '@/utils/nav'
import { confirmAction, errorMessage, hideLoading, showLoading, toast } from '@/utils/ui'
import { showDialog } from '@/utils/dialog'
import SfDialog from '@/components/SfDialog.vue'

const user = useUserStore()
const newPhone = ref('')
const imgCode = ref('')
const imgUuid = ref('')
const imgCaptcha = ref<ImageCaptcha | null>(null)
const captchaLoading = ref(false)
const changing = ref(false)

const oldPwd = ref('')
const newPwd = ref('')
const confirmPwd = ref('')
const pwdChanging = ref(false)

const phoneValid = computed(() => /^1[3-9]\d{9}$/.test(newPhone.value))

onLoad(() => {
  void loadImageCaptcha()
})

/** 获取图形验证码（与登录同源，/captchaImage 匿名接口） */
async function loadImageCaptcha() {
  if (captchaLoading.value) return
  captchaLoading.value = true
  try {
    const res = await fetchImageCaptcha()
    imgCaptcha.value = res
    imgUuid.value = res.uuid
    imgCode.value = ''
  } catch (e) {
    imgCaptcha.value = null
    toast(errorMessage(e, '图形验证码加载失败'))
  } finally {
    captchaLoading.value = false
  }
}

async function handleChangePhone() {
  if (!phoneValid.value) {
    toast('请输入正确的新手机号')
    return
  }
  if (newPhone.value === user.profile?.phoneNumber) {
    toast('新手机号与当前手机号相同')
    return
  }
  if (!imgUuid.value) {
    toast('图形验证码已失效，请刷新后重试')
    void loadImageCaptcha()
    return
  }
  if (!imgCode.value.trim()) {
    toast('请输入图形验证码')
    return
  }
  const ok = await confirmAction({
    title: '确认换绑手机号',
    content: `将从 ${maskPhone(user.profile?.phoneNumber)} 换绑为 ${maskPhone(
      newPhone.value
    )}，换绑后需使用新手机号登录。`,
    confirmText: '确认换绑'
  })
  if (!ok) return
  changing.value = true
  showLoading('提交中')
  try {
    await changePhone(newPhone.value, imgCode.value.trim(), imgUuid.value)
    await user.loadProfile()
    hideLoading()
    showDialog({
      title: '换绑成功',
      content: '手机号已更新，请使用新手机号登录。',
      showCancel: false,
      confirmText: '好的'
    }).then(() => {
      user.logout()
      uni.reLaunch({ url: '/pages/login/index' })
    })
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '换绑失败'))
    // 图形验证码一次性使用，失败后需刷新
    void loadImageCaptcha()
  } finally {
    changing.value = false
  }
}

async function handleChangePassword() {
  if (oldPwd.value.length < 6 || newPwd.value.length < 6) {
    toast('密码长度不少于 6 位')
    return
  }
  if (newPwd.value !== confirmPwd.value) {
    toast('两次输入的新密码不一致')
    return
  }
  const ok = await confirmAction({
    title: '确认修改密码',
    content: '修改成功后需要用新密码登录，是否继续？',
    confirmText: '确认修改'
  })
  if (!ok) return
  pwdChanging.value = true
  showLoading('提交中')
  try {
    await changePassword(oldPwd.value, newPwd.value)
    hideLoading()
    oldPwd.value = ''
    newPwd.value = ''
    confirmPwd.value = ''
    showDialog({
      title: '修改成功',
      content: '密码已更新，请使用手机号 + 新密码登录。',
      showCancel: false,
      confirmText: '好的'
    })
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '修改失败'))
  } finally {
    pwdChanging.value = false
  }
}
</script>

<template>
  <view class="page-root">
    <view class="page-head">
      <view class="icon-btn" @tap="goBack('/pages/mine/index')">
        <SfIcon name="back" :size="40" color="#10231b" />
      </view>
      <text class="page-title grow">账号安全</text>
    </view>

    <view class="pad" style="margin-top: 24rpx">
      <view class="card" style="padding: 30rpx">
        <view class="row gap-10">
          <view class="security-ico">
            <SfIcon name="lock" :size="40" color="#14513d" />
          </view>
          <view class="grow">
            <text class="tiny muted">当前手机号</text>
            <text class="security-phone">{{ maskPhone(user.profile?.phoneNumber) }}</text>
          </view>
        </view>
        <text class="tiny muted" style="display: block; margin-top: 18rpx; line-height: 1.6">
          手机号是登录凭证，也是作业单与结算的归属依据。
        </text>
      </view>
    </view>

    <view class="section">
      <view class="section-head">
        <text class="section-title">换绑手机号</text>
      </view>
      <view class="card" style="padding: 8rpx 30rpx 30rpx">
        <view class="field" style="margin-top: 22rpx">
          <view class="field-label"><text>新手机号</text></view>
          <input
            v-model="newPhone"
            class="input"
            type="number"
            maxlength="11"
            placeholder="请输入新手机号"
            placeholder-class="ph"
          />
        </view>
        <view class="field">
          <view class="field-label"><text>图形验证码</text></view>
          <view class="code-row">
            <input
              v-model="imgCode"
              class="input grow"
              type="text"
              maxlength="4"
              placeholder="请输入 4 位验证码"
              placeholder-class="ph"
            />
            <image
              v-if="imgCaptcha"
              class="captcha-img"
              :src="'data:image/jpg;base64,' + imgCaptcha.img"
              mode="aspectFit"
              @tap="loadImageCaptcha"
            />
            <view v-else class="captcha-img captcha-img--empty" @tap="loadImageCaptcha">
              <text>{{ captchaLoading ? '加载中' : '点击刷新' }}</text>
            </view>
          </view>
        </view>
        <view
          class="btn btn--primary btn--block"
          :class="{ 'btn--disabled': changing }"
          style="margin-top: 12rpx"
          @tap="handleChangePhone"
        >
          <SfIcon name="phone" :size="32" color="#ffffff" />
          <text>{{ changing ? '提交中...' : '确认换绑' }}</text>
        </view>
      </view>
    </view>

    <view class="section">
      <view class="section-head">
        <text class="section-title">修改密码</text>
      </view>
      <view class="card" style="padding: 8rpx 30rpx 30rpx">
        <text class="tiny muted" style="display: block; margin-top: 22rpx; line-height: 1.6">
          后端当前以手机号后 8 位作为默认密码，修改后请牢记新密码。
        </text>
        <view class="field">
          <view class="field-label"><text>原密码</text></view>
          <input v-model="oldPwd" class="input" password placeholder="请输入原密码" placeholder-class="ph" />
        </view>
        <view class="field">
          <view class="field-label"><text>新密码</text></view>
          <input v-model="newPwd" class="input" password placeholder="不少于 6 位" placeholder-class="ph" />
        </view>
        <view class="field">
          <view class="field-label"><text>确认新密码</text></view>
          <input
            v-model="confirmPwd"
            class="input"
            password
            placeholder="再次输入新密码"
            placeholder-class="ph"
          />
        </view>
        <view
          class="btn btn--ghost btn--block"
          :class="{ 'btn--disabled': pwdChanging }"
          style="margin-top: 12rpx"
          @tap="handleChangePassword"
        >
          <SfIcon name="edit" :size="32" color="#10231b" />
          <text>{{ pwdChanging ? '提交中...' : '修改密码' }}</text>
        </view>
      </view>
    </view>

    <view class="notice" style="margin: 28rpx 36rpx 48rpx">
      <SfIcon name="shield" :size="28" color="#6a7b70" />
      <text>换绑手机号或修改密码后需要重新登录，敏感操作均有审计记录。</text>
    </view>
    <SfDialog />
  </view>
</template>

<style scoped>
.security-ico {
  width: 76rpx;
  height: 76rpx;
  border-radius: 22rpx;
  background: var(--surface-2);
  border: 2rpx solid var(--line);
  display: grid;
  place-items: center;
  flex: none;
}

.security-phone {
  display: block;
  margin-top: 2rpx;
  font-size: 32rpx;
  font-weight: 800;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}

.code-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.code-row .input {
  width: auto;
  min-width: 0;
  flex: 1;
}

.captcha-img {
  flex: none;
  width: 210rpx;
  height: 88rpx;
  border-radius: 18rpx;
  border: 2rpx solid var(--line);
  background: var(--surface-2);
}

.captcha-img--empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24rpx;
  color: var(--green-700);
}

.btn--disabled {
  opacity: 0.6;
}

.ph {
  color: #8d9c91;
}
</style>
