import { defineStore } from 'pinia'
import Cookies from 'js-cookie' // 保留同事的 Cookies 引入

import { useUserStore } from '@/stores/user'
import { usePermissionStore, isAdminUser } from '@/stores/permission'

const ROLE_META = {
  admin: { name: '公司管理员', short: '管理员', scope: '全公司数据', tone: 'admin', user: '王建民' },
  leader: { name: '片区生产队长', short: '生产队长', scope: '河东片区', tone: 'leader', user: '王强' },
  finance: { name: '财务人员', short: '财务', scope: '结算与单价', tone: 'finance', user: '刘敏' },
  operator: { name: '农机手', short: '农机手', scope: '仅本人数据', tone: 'operator', user: '陈立新' }
}

// 菜单权限以 permission store 从后端 /getRouters 派生的 allowedMenuKeys 为准；
// 原静态 MENU_ROLES 映射已无调用方，S13.12 移除，避免两套权限口径并存。

function mapBackendRole(roles) {
  if (roles.includes('admin')) return 'admin'
  if (roles.some((role) => ['leader', '生产队长'].includes(role))) return 'leader'
  if (roles.some((role) => ['finance', '财务'].includes(role))) return 'finance'
  return 'operator'
}

export const useAppStore = defineStore('app', {
  state: () => ({
    // --- 你的新 UI 状态 ---
    loggedIn: false,
    role: 'operator',
    userInfo: null,
    departmentNames: [],
    backendReady: false,
    sidebarCollapsed: false,
    searchOpen: false,
    assistantOpen: false,
    assistantAgent: 'MA-05',
    // 侧边栏不展示待办数字：后端暂无对应统计接口，避免使用硬编码假数据

    // --- 应用启动（刷新恢复）状态（S14.29B） ---
    // 仅记录「瞬时失败」（初始化请求超时/网络异常/服务端 5xx）：保留 Token 与目标路由，
    // 由 App.vue 展示错误与重试入口；真实 401 走 clearSession 原有流程，不会进入此状态。
    bootFailed: false,
    bootError: '',
    bootRedirectTo: '',

    // --- 兼容同事的旧框架基础状态 ---
    device: 'desktop',
    size: Cookies.get('size') || 'default',
    sidebar: {
      opened: Cookies.get('sidebarStatus') ? !!+Cookies.get('sidebarStatus') : true,
      withoutAnimation: false,
      hide: false
    }
  }),
  getters: {
    roleMeta: (s) => {
      const meta = ROLE_META[s.role] || ROLE_META.operator
      return {
        ...meta,
        user: s.userInfo?.userName || s.userInfo?.nickName || meta.user,
        scope: s.departmentNames?.length ? s.departmentNames.join('、') : meta.scope
      }
    },
    roleOptions: () => Object.entries(ROLE_META).map(([value, v]) => ({ value, ...v })),
    currentUser: (s) => s.userInfo || {},
    districtScope: (s) => (s.role === 'leader' ? '河东片区' : '全公司')
  },
  actions: {
    // --- 你的新 UI Actions ---
    applyUserInfo(user, roles, departments) {
      this.userInfo = user || null
      this.departmentNames = Array.isArray(departments) ? departments : []
      this.role = mapBackendRole(Array.isArray(roles) ? roles : [])
      this.backendReady = true
    },
    markAuthenticated() {
      this.loggedIn = true
    },
    // --- 应用启动（刷新恢复）状态（S14.29B） ---
    markBootFailed(message, redirectTo) {
      this.bootFailed = true
      this.bootError = message || '初始化请求失败'
      if (redirectTo) this.bootRedirectTo = redirectTo
    },
    clearBootFailure() {
      this.bootFailed = false
      this.bootError = ''
      this.bootRedirectTo = ''
    },
    resetAuth() {
      this.loggedIn = false
      this.role = 'operator'
      this.userInfo = null
      this.departmentNames = []
      this.backendReady = false
      // 会话被清理（真实 401 / 登录失效）时同步清理启动失败状态（S14.29B）
      this.bootFailed = false
      this.bootError = ''
      this.bootRedirectTo = ''
    },
    login() {
      this.loggedIn = true
    },
    logout() {
      this.resetAuth()
    },
    setRole(role) {
      // 角色切换器仅影响展示；真实权限始终来自后端。
      if (ROLE_META[role]) this.role = role
    },
    canAccess(key) {
      if (key === 'dashboard') return true
      // 系统管理仅管理员可用；角色或通配权限尚未加载时 isAdminUser() 返回 false。
      if (key === 'system' && !isAdminUser()) return false

      const permissionStore = usePermissionStore()
      const userStore = useUserStore()
      if (!permissionStore.loaded) return false

      const isAdmin = userStore.roles.includes('admin') || userStore.permissions.includes('*:*:*')
      if (isAdmin) return true

      return permissionStore.allowedMenuKeys.includes(key)
    },
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
    },
    openAssistant(agent = 'MA-05') {
      this.assistantAgent = agent
      this.assistantOpen = true
    },

    // --- 兼容同事的旧框架基础 Actions ---
    toggleSideBar() {
      if (this.sidebar.hide) return false
      this.sidebar.opened = !this.sidebar.opened
      this.sidebar.withoutAnimation = false
      Cookies.set('sidebarStatus', this.sidebar.opened ? 1 : 0)
    },
    closeSideBar(withoutAnimation) {
      Cookies.set('sidebarStatus', 0)
      this.sidebar.opened = false
      this.sidebar.withoutAnimation = withoutAnimation
    },
    toggleDevice(device) {
      this.device = device
    },
    setSize(size) {
      this.size = size
      Cookies.set('size', size)
    },
    toggleSideBarHide(status) {
      this.sidebar.hide = status
    }
  }
})