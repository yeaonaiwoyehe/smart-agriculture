<template>
  <div class="login-page">
    <section class="login-visual" aria-label="田野通">
      <div class="visual-content">
        <div class="brand">
          <span class="brand-logo" aria-hidden="true">
            <svg viewBox="0 0 44 44" fill="none">
              <rect x="1" y="1" width="42" height="42" rx="12" fill="#8ed86a" />
              <path d="M22 33V17" stroke="#0d3d2c" stroke-width="2.8" stroke-linecap="round" />
              <path d="M22 22c-5.6 0-9.7-3.2-10.4-8.8 5.8.3 9.8 3.4 10.4 8.8Z" fill="#0d3d2c" />
              <path d="M22 27.2c5.5 0 9.6-3.3 10.3-8.7-5.8.3-9.8 3.4-10.3 8.7Z" fill="#0d3d2c" />
              <path d="M16 32.6c3.9 1.6 8.2 1.6 12 0" stroke="#0d3d2c" stroke-width="2.4" stroke-linecap="round" />
            </svg>
          </span>
          <span class="brand-name">田野通</span>
        </div>
        <div class="visual-copy">
          <h1>农机作业智能管理平台</h1>
          <p>地块管理 · 农机调度 · 作业监控 · 面积核算</p>
        </div>
      </div>
    </section>

    <section class="login-panel">
      <div class="login-card">
        <div class="login-heading">
          <h2>欢迎回来</h2>
          <p>使用手机号登录管理平台</p>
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
          <div class="preview-row">
            <span>演示环境</span>
            <button
              type="button"
              class="preview-link"
              :disabled="previewLoading || loading"
              title="一键进入演示预览"
              @click="onLocalPreview"
            >{{ previewLoading ? '进入中…' : '本地预览' }}</button>
          </div>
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
    </section>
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
const previewLoading = ref(false)
// 本地预览：使用演示管理员账号走后端演示免验证码登录（sms.login.skip-captcha 默认开启）
const PREVIEW_PHONE = '15888888888'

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

// 本地预览一键进入：不依赖密码/图形验证码，使用演示管理员账号调用 /login
async function onLocalPreview() {
  if (loading.value || previewLoading.value) return
  previewLoading.value = true
  try {
    await userStore.login(PREVIEW_PHONE, '')
    await initializeAuthState({ force: true })
    ElMessage.success('已进入本地预览')
    const fallback = isFinance() ? '/settlement' : isTeamLeader() ? '/dispatch' : '/dashboard'
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : fallback
    router.push(redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : fallback)
  } catch (err) {
    console.error('[login] 本地预览登录失败', err)
    ElMessage.error(authErrorMessage(err, '本地预览暂不可用，请使用密码登录'))
  } finally {
    previewLoading.value = false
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
  width: 100%;
  min-height: 100dvh;
  display: flex;
  align-items: stretch;
  gap: 0;
  padding: 20px;
  box-sizing: border-box;
  background:
    radial-gradient(circle at 82% 12%, rgba(211, 235, 219, 0.55), transparent 36%),
    #f4f7f2;
  font-family: var(--font-sans);
  overflow-x: hidden;
}

.login-visual {
  position: relative;
  flex: 1 1 auto;
  min-width: 0;
  border-radius: 26px;
  overflow: hidden;
  background: url('/images/login-bg.jpg') 44% 55% / cover no-repeat;
  box-shadow: 0 18px 44px rgba(12, 54, 38, 0.16);
}
.login-visual::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    linear-gradient(180deg, rgba(7, 46, 33, 0.62) 0%, rgba(7, 46, 33, 0.18) 38%, rgba(6, 36, 26, 0.84) 100%),
    linear-gradient(90deg, rgba(5, 36, 26, 0.45) 0%, rgba(5, 36, 26, 0) 55%);
}
.visual-content {
  position: relative;
  z-index: 1;
  height: 100%;
  min-height: calc(100dvh - 40px);
  box-sizing: border-box;
  padding: clamp(26px, 3vw, 44px);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.brand {
  display: flex;
  align-items: center;
  gap: 14px;
  color: #fff;
}
.brand-logo {
  width: 46px;
  height: 46px;
  display: inline-flex;
  flex: 0 0 auto;
}
.brand-logo svg {
  width: 100%;
  height: 100%;
  display: block;
  filter: drop-shadow(0 4px 10px rgba(0, 0, 0, 0.12));
}
.brand-name {
  font-size: 29px;
  font-weight: 750;
  letter-spacing: 1.5px;
  line-height: 1;
  text-shadow: 0 2px 10px rgba(0, 0, 0, 0.18);
}
.visual-copy {
  padding-bottom: clamp(10px, 2.2vh, 24px);
}
.visual-copy h1 {
  margin: 0;
  color: #fff;
  font-size: clamp(34px, 3.25vw, 52px);
  font-weight: 750;
  letter-spacing: 1.2px;
  line-height: 1.24;
  text-shadow: 0 3px 18px rgba(0, 0, 0, 0.24);
}
.visual-copy p {
  margin: 16px 0 0;
  color: rgba(255, 255, 255, 0.9);
  font-size: clamp(14px, 1.2vw, 18px);
  letter-spacing: 2.2px;
  line-height: 1.6;
  text-shadow: 0 2px 10px rgba(0, 0, 0, 0.18);
}

.login-panel {
  flex: 0 0 46%;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 26px clamp(16px, 3.6vw, 64px);
  box-sizing: border-box;
}
.login-card {
  width: min(500px, 100%);
  box-sizing: border-box;
  background: #fff;
  border: 1px solid #ebf1ec;
  border-radius: 24px;
  padding: 46px 46px 30px;
  box-shadow:
    0 24px 64px rgba(15, 60, 42, 0.08),
    0 2px 8px rgba(15, 60, 42, 0.04);
}
.login-heading {
  margin-bottom: 32px;
}
.login-heading h2 {
  margin: 0;
  font-size: clamp(28px, 2.2vw, 36px);
  line-height: 1.3;
  font-weight: 800;
  color: #0b3d2c;
  letter-spacing: 0.5px;
}
.login-heading p {
  margin: 12px 0 0;
  font-size: 14.5px;
  line-height: 1.6;
  color: #788a81;
}

.login-form :deep(.el-form-item) {
  margin-bottom: 18px;
}
.login-form :deep(.el-input__wrapper) {
  min-height: 52px;
  border-radius: 11px;
  padding: 1px 15px;
  background: #fff;
  box-shadow: 0 0 0 1px #dbe5df inset;
  transition: box-shadow 0.18s ease;
}
.login-form :deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #c8d8cf inset;
}
.login-form :deep(.el-input__wrapper.is-focus) {
  box-shadow:
    0 0 0 1.5px #1b7d57 inset,
    0 0 0 3px rgba(27, 125, 87, 0.08);
}
.login-form :deep(.el-input__inner) {
  height: 50px;
  line-height: 50px;
  font-size: 15px;
  color: #163c2d;
}
.login-form :deep(.el-input__inner::placeholder) {
  color: #9baaa2;
}
.login-form :deep(.el-form-item__error) {
  padding-top: 4px;
  font-size: 12px;
}
.input-icon {
  color: #8fa198;
  font-size: 17px;
}
.pwd-toggle {
  color: #8fa198;
  font-size: 17px;
  cursor: pointer;
}
.pwd-toggle:hover {
  color: #1b7d57;
}

.code-row {
  display: flex;
  align-items: stretch;
  gap: 12px;
  width: 100%;
}
.code-row :deep(.el-input) {
  flex: 1 1 auto;
  min-width: 0;
}
.captcha-img {
  flex: 0 0 112px;
  width: 112px;
  height: 52px;
  box-sizing: border-box;
  border-radius: 11px;
  border: 1px solid #dbe5df;
  background: #f5f8f6;
  object-fit: cover;
  cursor: pointer;
}
.captcha-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: #8fa198;
}
.captcha-placeholder.is-loading {
  cursor: default;
}

.login-btn {
  width: 100%;
  height: 52px;
  margin-top: 4px;
  border: none;
  border-radius: 11px;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 5px;
  color: #fff;
  background: linear-gradient(100deg, #0b563a 0%, #0e6f48 100%);
  box-shadow: 0 10px 24px rgba(13, 95, 64, 0.22);
}
.login-btn:hover,
.login-btn:focus {
  color: #fff;
  background: linear-gradient(100deg, #0c5e40 0%, #108052 100%);
}
.login-btn:active {
  filter: brightness(0.97);
}
.preview-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 14px;
  font-size: 12.5px;
  color: #8c9d94;
}
.preview-link {
  border: 1px solid #e1efe7;
  border-radius: 8px;
  background: #eef7f1;
  color: #14563d;
  font-family: inherit;
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1;
  padding: 6px 10px;
  cursor: pointer;
  transition: background 0.18s, border-color 0.18s;
}
.preview-link:hover:not(:disabled) {
  background: #e2f1e8;
  border-color: #cfe6da;
}
.preview-link:disabled {
  opacity: 0.65;
  cursor: default;
}

.login-footer {
  margin-top: 26px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  text-align: center;
  font-size: 12px;
  line-height: 1.5;
  color: #91a097;
}
.icp-link {
  color: #91a097;
  text-decoration: none;
}
.icp-link:hover {
  color: #1b7d57;
  text-decoration: underline;
}

@media (max-width: 1180px) {
  .login-panel {
    flex-basis: 48%;
    padding-inline: 28px;
  }
  .login-card {
    padding: 38px 34px 26px;
  }
  .login-visual {
    background-position: 40% 55%;
  }
}
@media (max-width: 960px) {
  .login-page {
    flex-direction: column;
    gap: 10px;
    padding: 12px;
    overflow-y: auto;
  }
  .login-visual {
    flex: none;
    width: 100%;
    min-height: 164px;
    max-height: 190px;
    border-radius: 18px;
  }
  .visual-content {
    min-height: 164px;
    padding: 18px 22px;
  }
  .visual-copy h1 {
    font-size: 26px;
  }
  .visual-copy p {
    margin-top: 6px;
    font-size: 12px;
    letter-spacing: 1px;
  }
  .brand-logo {
    width: 34px;
    height: 34px;
  }
  .brand-name {
    font-size: 22px;
  }
  .brand {
    gap: 10px;
  }
  .login-panel {
    flex: none;
    width: 100%;
    padding: 2px 0 0;
  }
  .login-card {
    width: min(500px, 100%);
    padding: 24px 24px 18px;
    border-radius: 20px;
  }
  .login-heading {
    margin-bottom: 18px;
  }
  .login-heading h2 {
    font-size: 26px;
  }
  .login-heading p {
    margin-top: 8px;
    font-size: 13px;
  }
  .login-form :deep(.el-form-item) {
    margin-bottom: 12px;
  }
  .login-form :deep(.el-input__wrapper) {
    min-height: 46px;
  }
  .login-form :deep(.el-input__inner) {
    height: 44px;
    line-height: 44px;
  }
  .captcha-img {
    flex-basis: 100px;
    width: 100px;
    height: 46px;
  }
  .login-btn {
    height: 46px;
  }
  .preview-row {
    margin-top: 10px;
  }
  .login-footer {
    margin-top: 16px;
  }
}
@media (max-width: 560px) {
  .login-visual {
    min-height: 132px;
    max-height: 150px;
    border-radius: 16px;
  }
  .visual-content {
    min-height: 132px;
    padding: 14px 18px;
  }
  .visual-copy h1 {
    font-size: 22px;
  }
  .visual-copy p {
    margin-top: 4px;
    font-size: 11px;
    letter-spacing: 0.6px;
  }
  .brand-logo {
    width: 30px;
    height: 30px;
  }
  .brand-name {
    font-size: 20px;
  }
  .login-page {
    background:
      radial-gradient(circle at 80% 0%, rgba(214, 236, 222, 0.8), transparent 42%),
      #f4f7f2;
  }
  .login-panel {
    min-height: 0;
    padding: 0;
  }
  .login-card {
    padding: 22px 18px 16px;
    border-radius: 18px;
  }
  .login-heading {
    margin-bottom: 14px;
  }
  .login-heading h2 {
    font-size: 24px;
  }
  .login-heading p {
    margin-top: 5px;
    font-size: 12.5px;
  }
  .captcha-img {
    flex-basis: 92px;
    width: 92px;
  }
  .login-form :deep(.el-form-item) {
    margin-bottom: 10px;
  }
  .login-footer {
    margin-top: 12px;
    gap: 4px;
    font-size: 11px;
  }
}
@media (max-width: 960px) and (max-height: 700px) {
  .login-page {
    gap: 8px;
    padding: 10px;
  }
  .login-visual {
    min-height: 104px;
    max-height: 118px;
    border-radius: 16px;
  }
  .visual-content {
    min-height: 104px;
    padding: 12px 18px;
  }
  .brand-logo {
    width: 28px;
    height: 28px;
  }
  .brand-name {
    font-size: 19px;
  }
  .visual-copy h1 {
    font-size: 21px;
  }
  .visual-copy p {
    display: none;
  }
  .login-card {
    padding: 18px 20px 14px;
  }
  .login-heading {
    margin-bottom: 12px;
  }
  .login-heading h2 {
    font-size: 23px;
  }
  .login-heading p {
    margin-top: 4px;
    font-size: 12px;
  }
  .login-form :deep(.el-form-item) {
    margin-bottom: 9px;
  }
  .login-form :deep(.el-input__wrapper) {
    min-height: 42px;
  }
  .login-form :deep(.el-input__inner) {
    height: 40px;
    line-height: 40px;
    font-size: 14px;
  }
  .captcha-img {
    height: 42px;
    flex-basis: 90px;
    width: 90px;
  }
  .login-btn {
    height: 42px;
    margin-top: 2px;
    font-size: 15px;
  }
  .preview-row {
    margin-top: 8px;
  }
  .login-footer {
    margin-top: 12px;
    gap: 4px;
    font-size: 11px;
  }
}
</style>
