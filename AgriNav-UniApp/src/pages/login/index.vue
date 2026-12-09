<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import { fetchImageCaptcha, registerByCaptcha, type ImageCaptcha } from '@/api/auth'
import { isMockEnabled } from '@/config'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { errorMessage, toast } from '@/utils/ui'
import { getToken } from '@/utils/storage'

const user = useUserStore()
const app = useAppStore()

const phone = ref('')
const password = ref('')
const regConfirm = ref('')
const mode = ref<'login' | 'register'>('login')
const showPwd = ref(false)
const imgCode = ref('')
const imgCaptcha = ref<ImageCaptcha | null>(null)
const captchaLoading = ref(false)
const logging = ref(false)
const registering = ref(false)
const error = ref('')
const mock = isMockEnabled()

const phoneValid = computed(() => /^1[3-9]\d{9}$/.test(phone.value))

onLoad(() => {
  // 以本地存储为准：登录失效时请求层会清除存储，避免用内存中的旧 token 反复跳首页造成死循环
  if (getToken()) {
    uni.reLaunch({ url: '/pages/home/index' })
    return
  }
  if (!mock) void loadImageCaptcha()
})

onUnmounted(() => {
  imgCaptcha.value = null
})

async function loadImageCaptcha() {
  if (captchaLoading.value) return
  captchaLoading.value = true
  error.value = ''
  try {
    imgCaptcha.value = await fetchImageCaptcha()
    imgCode.value = ''
  } catch (e) {
    error.value = errorMessage(e, '图形验证码加载失败')
  } finally {
    captchaLoading.value = false
  }
}

async function handleLogin() {
  if (!phoneValid.value) {
    error.value = '请输入正确的手机号'
    return
  }
  if (!password.value) {
    error.value = '请输入登录密码'
    return
  }
  if (!mock) {
    if (!imgCode.value.trim()) {
      error.value = '请输入图形验证码'
      return
    }
    if (!imgCaptcha.value?.uuid) {
      error.value = '图形验证码未加载，请点击图片刷新'
      return
    }
  }
  logging.value = true
  error.value = ''
  try {
    if (mock) {
      await user.loginByPhone(phone.value)
    } else {
      await user.loginByPassword(phone.value, password.value, imgCode.value.trim(), imgCaptcha.value!.uuid)
    }
    await app.refreshUnread()
    toast('登录成功')
    uni.reLaunch({ url: '/pages/home/index' })
  } catch (e) {
    error.value = errorMessage(e, '登录失败')
    // 密码或验证码输错后验证码已失效，刷新重来
    if (!mock) await loadImageCaptcha()
  } finally {
    logging.value = false
  }
}

function fillDemo() {
  phone.value = '13800001234'
  password.value = '123456'
  imgCode.value = '1234'
}

function switchMode(m: 'login' | 'register') {
  if (mode.value === m) return
  mode.value = m
  error.value = ''
  password.value = ''
  regConfirm.value = ''
  showPwd.value = false
}

/** 注册农机手：手机号 + 密码 + 确认密码 + 图形验证码（username 即手机号） */
async function handleRegister() {
  if (!phoneValid.value) {
    error.value = '请输入正确的手机号'
    return
  }
  if (password.value.length < 5 || password.value.length > 20) {
    error.value = '密码长度需在5到20位之间'
    return
  }
  if (regConfirm.value !== password.value) {
    error.value = '两次输入的密码不一致'
    return
  }
  if (mock) {
    toast('演示模式：注册成功，请登录')
    switchMode('login')
    return
  }
  if (!imgCode.value.trim()) {
    error.value = '请输入图形验证码'
    return
  }
  if (!imgCaptcha.value?.uuid) {
    error.value = '图形验证码未加载，请点击图片刷新'
    return
  }
  registering.value = true
  error.value = ''
  try {
    await registerByCaptcha(phone.value, password.value, imgCode.value.trim(), imgCaptcha.value!.uuid)
    // 注册成功后切回登录表单，保留手机号方便直接登录
    toast('注册成功，请登录')
    switchMode('login')
    // 注册已消费验证码，刷新一张新的
    await loadImageCaptcha()
  } catch (e) {
    error.value = errorMessage(e, '注册失败')
    await loadImageCaptcha()
  } finally {
    registering.value = false
  }
}
</script>

<template>
  <view class="login">
    <view class="login-brand">
      <view class="login-logo">
        <SfIcon name="leaf" :size="46" color="#082a21" />
      </view>
      <view>
        <text class="login-brand-name">田野通</text>
        <text class="login-brand-en">AGRI PILOT</text>
      </view>
    </view>

    <text class="login-title">一句话，<text class="login-title-em">把地干明白。</text></text>
    <text class="login-sub">
      农机手的智能作业助手。查任务、接单、开工、报异常、看结算，说一句就行。
    </text>

    <view class="login-status">
      <view class="sync-dot" :class="{ 'sync-dot--off': !app.online }" />
      <text>{{ app.online ? '服务在线 · Agent 工具已连接' : '网络不可用 · 仅本地指令可用' }}</text>
    </view>

    <text class="login-label">{{ mode === 'login' ? '手机号登录' : '注册农机手账号' }}</text>

    <view class="login-form">
      <view class="login-field" :class="{ 'login-field--error': !!error && !phoneValid }">
        <SfIcon name="user" :size="36" color="rgba(255,255,255,0.6)" />
        <input
          v-model="phone"
          class="login-input"
          type="number"
          maxlength="11"
          placeholder="请输入手机号"
          placeholder-class="login-ph"
        />
      </view>

      <view class="login-field">
        <SfIcon name="lock" :size="36" color="rgba(255,255,255,0.6)" />
        <input
          v-model="password"
          class="login-input"
          :type="showPwd ? 'text' : 'password'"
          :password="!showPwd"
          maxlength="20"
          :placeholder="mode === 'login' ? '请输入登录密码' : '请输入密码（5-20位）'"
          placeholder-class="login-ph"
        />
        <text class="pwd-eye" @tap="showPwd = !showPwd">{{ showPwd ? '隐藏' : '显示' }}</text>
      </view>

      <view v-if="mode === 'register'" class="login-field">
        <SfIcon name="lock" :size="36" color="rgba(255,255,255,0.6)" />
        <input
          v-model="regConfirm"
          class="login-input"
          :type="showPwd ? 'text' : 'password'"
          :password="!showPwd"
          maxlength="20"
          placeholder="请再次输入密码"
          placeholder-class="login-ph"
        />
      </view>

      <view class="login-field">
        <SfIcon name="shield" :size="36" color="rgba(255,255,255,0.6)" />
        <input
          v-model="imgCode"
          class="login-input"
          type="text"
          maxlength="4"
          placeholder="请输入图形验证码"
          placeholder-class="login-ph"
          @confirm="mode === 'login' ? handleLogin() : handleRegister()"
        />
        <text v-if="mock" class="pwd-eye">演示随意填</text>
        <image
          v-else-if="imgCaptcha"
          class="login-captcha-img"
          :src="'data:image/jpg;base64,' + imgCaptcha.img"
          mode="aspectFill"
          @tap="loadImageCaptcha"
        />
        <text v-else class="pwd-eye" @tap="loadImageCaptcha">
          {{ captchaLoading ? '加载中' : '点击刷新' }}
        </text>
      </view>

      <text v-if="error" class="login-err">{{ error }}</text>

      <button
        class="btn btn--lime login-submit"
        :disabled="mode === 'login' ? logging : registering"
        @tap="mode === 'login' ? handleLogin() : handleRegister()"
      >
        {{ mode === 'login' ? (logging ? '登录中…' : '登 录') : (registering ? '注册中…' : '注 册') }}
      </button>

      <text
        class="login-switch"
        @tap="mode === 'login' ? switchMode('register') : switchMode('login')"
      >
        {{ mode === 'login' ? '没有账号？注册农机手账号' : '已有账号？返回登录' }}
      </text>

      <text v-if="mock && mode === 'login'" class="login-demo" @tap="fillDemo">
        演示模式：点击这里一键填入演示账号<br />
        图形验证码可随意填写
      </text>
      <text v-else-if="!mock" class="login-demo">
        看不清验证码？点击图片即可刷新
      </text>
    </view>

    <view class="login-foot">
      <text class="login-foot-line">每个账号只能查看和操作本人的任务、作业单、轨迹与结算数据。</text>
      <text class="login-foot-line">所有关键操作均记录操作人、定位、指令与回执编号。</text>
    </view>
  </view>
</template>

<style scoped>
.login-input {
  flex: 1;
  min-width: 0;
  height: 100%;
  background: transparent;
  border: none;
  color: #fff;
  font-size: 30rpx;
}

.login-ph {
  color: rgba(255, 255, 255, 0.38);
}

.login-captcha-img {
  width: 176rpx;
  height: 64rpx;
  border-radius: 10rpx;
  flex-shrink: 0;
}

.login-switch {
  margin-top: 24rpx;
  color: var(--lime);
  font-size: 26rpx;
  text-align: center;
}
</style>
