<template>
  <div id="app">
    <!-- 应用启动加载壳（S14.29B）：mount 后初始导航完成前显示加载提示，避免纯白屏 -->
    <div v-if="!routerReady && !appStore.bootFailed" class="boot-loading">
      <div class="boot-loading__spinner"></div>
      <div>田界智航 · 正在加载</div>
    </div>

    <!-- 初始化瞬时失败（超时/网络异常/服务端 5xx）：保留 Token 与目标路由，提供手动重试 -->
    <div v-else-if="appStore.bootFailed" class="boot-error">
      <div class="boot-error__title">页面初始化失败</div>
      <div class="boot-error__msg">{{ appStore.bootError }}</div>
      <div class="boot-error__hint">登录状态已保留，无需重新登录；点击重试将恢复到您原本访问的页面。</div>
      <button class="boot-error__retry" :disabled="bootRetrying" @click="retryBoot">
        {{ bootRetrying ? '正在重试…' : '重试' }}
      </button>
    </div>

    <router-view v-else />
    <theme-picker />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import ThemePicker from '@/components/ThemePicker/index.vue'
import router from '@/router'
import { useAppStore } from '@/stores/app'
import { initializeAuthState, authErrorMessage } from '@/permission'

const appStore = useAppStore()
// 初始导航确认后才渲染 router-view：mount 与导航确认之间的空窗期由加载壳填充
const routerReady = ref(false)
const bootRetrying = ref(false)

onMounted(() => {
  router.isReady().then(() => {
    // 初始导航被 next(false) 中止时 bootFailed 已置位，由错误 UI 接管，不进入就绪态
    if (!appStore.bootFailed) routerReady.value = true
  })
})

/**
 * 启动失败重试：复用现有认证初始化机制（S14.29B）。
 * - initializeAuthState 内部以 initPromise 复用 + initGeneration 代数校验防重复初始化竞态；
 *   失败时 initPromise 已在 finally 中清空，重试会发起新一轮初始化，不会复用已失败的 Promise。
 * - 瞬时失败路径未调用 clearSession：Token、userStore/permissionStore 的部分加载状态均保留，
 *   已完成的步骤（如 getInfo 成功）在重试时自动跳过，只补跑未完成的部分。
 * - 成功后回到 markBootFailed 记录的原目标路由（bootRedirectTo）。
 */
async function retryBoot() {
  if (bootRetrying.value) return
  bootRetrying.value = true
  try {
    await initializeAuthState()
    // 先取目标路由再清理失败状态（clearBootFailure 会重置 bootRedirectTo）
    const target = appStore.bootRedirectTo || router.currentRoute.value.fullPath
    appStore.clearBootFailure()
    await router.replace(target)
    routerReady.value = true
  } catch (err) {
    // 重试仍失败：刷新失败信息，继续停留在错误 UI（不吞异常、不伪造成功）
    console.error('[App] 启动重试失败', err)
    appStore.markBootFailed(authErrorMessage(err, '初始化请求失败，请检查网络后重试'))
  } finally {
    bootRetrying.value = false
  }
}
</script>

<style scoped>
/* 启动加载壳与错误 UI：样式与 index.html 首屏占位保持一致 */
/* 隐藏失效会导致 ThemePicker 显示：它是文档流内 26px 内联块（S14.29B-2 排查），
   显示时会把文档高度推到 100vh+30px，造成登录页底部白条与纵向滚动条 */
#app :deep(.theme-picker) {
  display: none;
}

#app :deep(.boot-loading),
.boot-loading,
.boot-error {
  position: fixed;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  background: #f2f5f3;
  color: #6b7a72;
  font: 13px/1.6 system-ui, -apple-system, 'PingFang SC', 'Microsoft YaHei', sans-serif;
}

.boot-loading__spinner {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 3px solid #d8e9e0;
  border-top-color: #1fae6b;
  animation: boot-spin 0.8s linear infinite;
}

@keyframes boot-spin {
  to { transform: rotate(360deg); }
}

.boot-error {
  gap: 8px;
  text-align: center;
}

.boot-error__title {
  font-size: 16px;
  font-weight: 600;
  color: #3d4a43;
}

.boot-error__msg {
  max-width: 420px;
  color: #b0623c;
}

.boot-error__hint {
  max-width: 420px;
  font-size: 12px;
  color: #8a9790;
}

.boot-error__retry {
  margin-top: 10px;
  padding: 7px 28px;
  border: none;
  border-radius: 6px;
  background: #1fae6b;
  color: #fff;
  font-size: 13px;
  cursor: pointer;
}

.boot-error__retry:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>
