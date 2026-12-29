<template>
  <div class="login-page">
    <div class="login-bg" />
    <div class="login-overlay" />

    <div class="login-wrap">
      <div class="login-card">
        <div class="login-title">
          <div class="brand-mark">
            <span class="brand-icon" aria-hidden="true">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" width="22" height="22">
                <path d="M3 21h18" />
                <path d="M5 21V11l7-5 7 5v10" />
                <path d="M9 21v-6h6v6" />
              </svg>
            </span>
            <span class="brand-name">田野通</span>
          </div>
          <h1 class="title">农机作业管控智能管理平台</h1>
          <p class="subtitle">AgriNav · 基于轨迹数据与 AI 智能体的作业全流程管理</p>
        </div>

        <el-form ref="formRef" :model="form" :rules="rules" class="login-form" @keyup.enter="onSubmit">
          <el-form-item prop="phone">
            <el-input
              v-model="form.phone"
              placeholder="请输入手机号"
              size="large"
              maxlength="11"
              clearable
            >
              <template #prefix>
                <el-icon class="input-icon"><Iphone /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="password">
            <el-input
              v-model="form.password"
              :type="showPassword ? 'text' : 'password'"
              placeholder="请输入密码"
              size="large"
              maxlength="20"
            >
              <template #prefix>
                <el-icon class="input-icon"><Lock /></el-icon>
              </template>
              <template #suffix>
                <el-icon class="pwd-toggle" @click="showPassword = !showPassword">
                  <View v-if="!showPassword" />
                  <Hide v-else />
                </el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="code">
            <div class="code-row">
              <el-input
                v-model="form.code"
                placeholder="请输入图形验证码"
                size="large"
                maxlength="4"
              >
                <template #prefix>
                  <el-icon class="input-icon"><Key /></el-icon>
                </template>
              </el-input>
              <img
                v-if="captchaUrl"
                :src="captchaUrl"
                class="captcha-img"
                alt="图形验证码"
                title="点击刷新"
                @click="refreshCaptcha"
                @error="onCaptchaError"
              />
              <div
                v-else
                class="captcha-img captcha-placeholder"
                :class="{ 'is-loading': captchaLoading }"
                @click="refreshCaptcha"
              >
                {{ captchaLoading ? '加载中...' : '点击获取' }}
              </div>
            </div>
          </el-form-item>

          <el-button
            class="login-btn"
            type="primary"
            size="large"
            :loading="loading"
            @click="onSubmit"
          >
            登 录
          </el-button>
        </el-form>

        <div class="login-footer">
          <span>© {{ year }} 田野通 · 智慧农业作业管控平台</span>
          <a
            class="icp-link"
            href="https://beian.miit.gov.cn"
            target="_blank"
            rel="noopener noreferrer"
          >冀ICP备2026054930号</a>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Iphone, Lock, Key, View, Hide } from '@element-plus/icons-vue'
import { getCodeImg } from '@/api/login'
import { authErrorMessage, initializeAuthState } from '@/permission'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { usePermissionStore, isFinance, isTeamLeader } from '@/stores/permission'
const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()
const permissionStore = usePermissionStore()

const formRef = ref(null)
const loading = ref(false)
const showPassword = ref(false)
const captchaUrl = ref('')
const captchaUuid = ref('')
const captchaLoading = ref(false)

const form = reactive({ phone: '', password: '', code: '' })
const rules = {
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 5, max: 20, message: '密码长度为 5-20 位', trigger: 'blur' }
  ],
  code: [
    { required: true, message: '请输入图形验证码', trigger: 'blur' },
    { len: 4, message: '图形验证码为 4 位字符', trigger: 'blur' }
  ]
}

const year = computed(() => new Date().getFullYear())

// 图形验证码图片校验：后端 /captchaImage 返回 { uuid, img }，img 为 JPG 的 base64 文本。
// 只有拿到非空且形态合法的 base64 才拼 data URL，避免生成非法地址显示破图。
const BASE64_BODY = /^[A-Za-z0-9+/]+={0,2}$/

function toCaptchaDataUrl(raw) {
  if (typeof raw !== 'string') return ''
  // 兼容后端若已带 data URI 前缀或 base64 内含换行的情况
  const body = raw.trim().replace(/^data:image\/[a-z0-9.+-]+;base64,/i, '').replace(/\s+/g, '')
  if (body.length < 32 || !BASE64_BODY.test(body)) return ''
  return `data:image/jpeg;base64,${body}`
}

// 清掉当前验证码：图片、uuid、已输入的旧验证码一起失效，避免拿过期验证码提交
function clearCaptcha() {
  captchaUrl.value = ''
  captchaUuid.value = ''
  form.code = ''
}

// 图片元素自身加载失败（base64 校验通过但解码失败、或浏览器拒绝渲染）
function onCaptchaError() {
  clearCaptcha()
  ElMessage.error('验证码图片加载失败，请点击重新获取')
}

// 拉取图形验证码：返回 base64 图片与 uuid，uuid 随登录请求上送后端校验
// 不加并发锁：登录失败后的自动刷新必须始终能取到新验证码，不能被用户手点触发的请求挡掉
async function refreshCaptcha() {
  captchaLoading.value = true
  try {
    const res = await getCodeImg()
    const url = toCaptchaDataUrl(res?.img)
    const uuid = typeof res?.uuid === 'string' ? res.uuid.trim() : ''
    if (!url || !uuid) {
      // 业务成功但缺少图片或 uuid：属于异常响应，清空旧图并提示，保留点击重取入口
      clearCaptcha()
      ElMessage.error('图形验证码返回异常，请点击右侧重新获取')
      return
    }
    captchaUuid.value = uuid
    captchaUrl.value = url
    form.code = ''
  } catch (err) {
    console.error('[login] 图形验证码获取失败', err)
    // 失败时不能继续显示上一张已失效的验证码
    clearCaptcha()
    ElMessage.error('图形验证码获取失败，请点击右侧图片重试')
  } finally {
    captchaLoading.value = false
  }
}

async function onSubmit() {
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    await userStore.loginByPassword(form.phone, form.password, form.code, captchaUuid.value)
    await initializeAuthState({ force: true })

    ElMessage.success('登录成功，欢迎回来')
    // 财务只做核算、队长只做片区调度，各自落到业务首页；其他角色回运营总览
    const fallback = isFinance() ? '/settlement' : isTeamLeader() ? '/dispatch' : '/dashboard'
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : fallback
    router.push(redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : fallback)
  } catch (err) {
    console.error('[login] 登录链路失败', err)
    ElMessage.error(authErrorMessage(err, '登录失败，请稍后重试'))
    await userStore.fedLogout()
    permissionStore.resetRoutes()
    appStore.resetAuth()
    // 图形验证码一次性，登录失败后自动刷新一张
    await refreshCaptcha()
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  refreshCaptcha()
})
</script>

<style scoped>
.login-page {
  position: relative;
  width: 100vw;
  height: 100vh;
  overflow: hidden;
  background: #0d3a2a;
  font-family: var(--font-sans);
}

.login-bg {
  position: absolute;
  inset: 0;
  background: url('/images/login-bg.jpg') center/cover no-repeat;
}

.login-overlay {
  position: absolute;
  inset: 0;
  background:
    linear-gradient(135deg, rgba(6, 32, 23, 0.55) 0%, rgba(14, 58, 41, 0.25) 45%, rgba(20, 107, 69, 0.18) 100%),
    linear-gradient(90deg, rgba(6, 32, 23, 0.35) 0%, rgba(6, 32, 23, 0) 55%);
}

.login-wrap {
  position: relative;
  z-index: 1;
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 clamp(24px, 6vw, 10vw);
}

.login-card {
  flex-shrink: 0;
  width: min(440px, 92vw);
  background: rgba(255, 255, 255, 0.72);
  backdrop-filter: blur(18px) saturate(160%);
  -webkit-backdrop-filter: blur(18px) saturate(160%);
  border: 1px solid rgba(255, 255, 255, 0.55);
  border-radius: var(--radius-lg);
  box-shadow:
    0 24px 48px rgba(6, 32, 23, 0.22),
    0 8px 16px rgba(6, 32, 23, 0.08);
  padding: 40px 44px 32px;
  color: var(--text-1);
}

.login-title {
  margin-bottom: 28px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  background: rgba(27, 134, 85, 0.1);
  border-radius: 999px;
  color: var(--brand-700);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  margin-bottom: 16px;
}
.brand-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--brand-600);
}

.title {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.35;
  color: var(--brand-950);
  letter-spacing: 0.3px;
}

.subtitle {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-2);
  line-height: 1.6;
}

.login-form :deep(.el-form-item) {
  margin-bottom: 18px;
}

.input-icon {
  color: var(--text-3);
  font-size: 16px;
}

.pwd-toggle {
  cursor: pointer;
  color: var(--text-3);
  font-size: 16px;
}
.pwd-toggle:hover {
  color: var(--brand-600);
}

.code-row {
  display: flex;
  gap: 12px;
  width: 100%;
  align-items: center;
}
.code-row :deep(.el-input) {
  flex: 1;
}
.captcha-img {
  flex-shrink: 0;
  width: 120px;
  height: 40px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border);
  cursor: pointer;
  object-fit: cover;
  background: #f5f7f6;
}
.captcha-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: var(--text-3);
}
.captcha-placeholder.is-loading {
  cursor: default;
}

.login-btn {
  width: 100%;
  height: 44px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 4px;
  border: none;
  border-radius: var(--radius-sm);
  background: var(--ai-gradient);
  box-shadow: var(--ai-glow);
  color: #fff;
}
.login-btn:hover {
  filter: brightness(1.06);
  box-shadow: 0 14px 32px rgba(31, 174, 107, 0.34);
}
.login-btn:active { filter: brightness(0.98); }

.login-footer {
  margin-top: 22px;
  text-align: center;
  font-size: 12px;
  color: var(--text-3);
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: center;
}

.icp-link {
  color: var(--text-3);
  text-decoration: none;
}

.icp-link:hover {
  color: var(--brand-600);
  text-decoration: underline;
}

@media (max-width: 480px) {
  .login-card { padding: 28px 22px 24px; }
  .title { font-size: 18px; }
}
</style>
