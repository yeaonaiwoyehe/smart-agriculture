<template>
  <header class="topbar">
    <button class="icon-btn" @click="store.toggleSidebar()">
      <el-icon :size="17"><component :is="collapsed ? Expand : Fold" /></el-icon>
    </button>

    <div class="crumb">
      <span>{{ route.meta.group || '工作台' }}</span>
      <span class="crumb-sep">/</span>
      <b>{{ route.meta.title || '数据总览' }}</b>
    </div>

    <div class="topbar-right">
      <span class="scope-pill" :class="`role-${roleMeta.tone}`">
        <el-icon :size="12"><User /></el-icon>
        {{ roleMeta.scope }}
      </span>
      <button class="ai-entry" @click="store.openAssistant('MA-05')">
        <el-icon :size="15"><ChatDotRound /></el-icon>
        AI 助手
      </button>
      <div class="topbar-divider" />
      <el-popover placement="bottom-end" :width="330" trigger="click">
        <template #reference>
          <button class="icon-btn">
            <el-icon :size="17"><Bell /></el-icon>
          </button>
        </template>
        <div style="padding: 2px 2px 4px">
          <div style="display: flex; align-items: center; margin-bottom: 8px">
            <b style="font-size: 12.5px">运行告警</b>
          </div>
          <div style="padding: 8px 0; border-top: 1px solid #f0f4f1; font-size: 11px; color: #8b9992">
            实时告警推送接口暂未提供；异常工单已在「Agent 运行监控」提供只读列表。
          </div>
          <el-button text size="small" style="margin-top: 4px" @click="$router.push('/agent/monitor')">查看异常工单</el-button>
        </div>
      </el-popover>
      <el-dropdown trigger="click" @command="onUserCommand">
        <div style="display: flex; align-items: center; gap: 8px; cursor: pointer; padding-left: 4px">
          <div class="role-avatar" style="width: 30px; height: 30px">{{ roleMeta.user.slice(0, 1) }}</div>
          <div style="line-height: 1.25">
            <div style="font-size: 12px; font-weight: 600">{{ roleMeta.user }}</div>
            <div style="font-size: 10px; color: #8b9992">{{ roleMeta.name }}</div>
          </div>
        </div>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item disabled>当前数据范围：{{ roleMeta.scope }}</el-dropdown-item>
            <el-dropdown-item v-if="store.canAccess('system')" command="system">权限与审计</el-dropdown-item>
            <el-dropdown-item command="logout" divided>退出演示登录</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>

  </header>
</template>

<script setup>
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { ElMessage } from 'element-plus'
import { Expand, Fold } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'

const store = useAppStore()
const userStore = useUserStore()
const permissionStore = usePermissionStore()
const route = useRoute()
const router = useRouter()
const { sidebarCollapsed: collapsed, roleMeta } = storeToRefs(store)

async function onUserCommand(cmd) {
  if (cmd === 'system') router.push('/system')
  if (cmd === 'logout') {
    // userStore.logout 内部会去重并发调用，并在接口失败时仍然清理本地态。
    await userStore.logout()
    permissionStore.resetRoutes()
    store.resetAuth()
    ElMessage.success('已退出登录')
    router.replace('/login')
  }
}
</script>

<style scoped>
</style>
