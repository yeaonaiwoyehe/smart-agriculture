import { defineStore } from 'pinia'
import Cookies from 'js-cookie' // 保留同事的 Cookies 引入

import { usePermissionStore, isAdminUser, isFinance, isTeamLeader } from '@/stores/permission'

/* 展示层角色元数据（S14.53C-4A）：仅用于界面名称/头像/数据范围文案，不参与任何权限放行。
 * 三角色模型：admin（公司管理员+技术超管，全量）、team_leader（生产队长，授权片区）、
 * finance（财务人员，财务职责）。operator 为 App 业务身份，不作为 CMS Web 角色；
 * company_admin 为历史别名，并入 admin，不再单独展示。
 * 真实姓名取自 /getInfo.userInfo，真实部门取自 /getInfo.departmentNames（见 roleMeta getter），
 * 不使用硬编码姓名或片区。unassigned 仅作未加载/未知角色的中性兜底，避免空角色报错。
 * tone 仅决定 CSS 颜色。 */
const ROLE_META = {
  admin: { name: '管理员', short: '管理员', scope: '全系统范围', tone: 'admin' },
  team_leader: { name: '生产队长', short: '队长', scope: '授权片区', tone: 'leader' },
  finance: { name: '财务人员', short: '财务', scope: '财务职责范围', tone: 'finance' },
  unassigned: { name: '未分配角色', short: '未分配', scope: '—', tone: 'default' }
}

// CMS Web 角色预览下拉只列三角色；operator/company_admin/unassigned 不作为可选 CMS 角色。
const CMS_ROLE_KEYS = ['admin', 'team_leader', 'finance']

// 菜单权限以 permission store 从后端 /getRouters 派生的 allowedMenuKeys 为准；
// 原静态 MENU_ROLES 映射已无调用方，S13.12 移除，避免两套权限口径并存。

/* 精确识别后端 /getInfo 返回的真实 role_key，不从展示层角色名反推权限。
 * company_admin 历史别名统一归并为 admin；operator/未知角色归为 unassigned（非 CMS 管理角色）。
 * 兼容历史展示别名（leader/生产队长/财务），真实 key 优先。
 * 注意：这是「单一展示角色」，用于标题/预览；真实权限始终来自 userStore.roles + 后端鉴权。 */
function mapBackendRole(roles) {
  const list = Array.isArray(roles) ? roles : []
  if (list.includes('admin') || list.includes('company_admin')) return 'admin'
  if (list.includes('team_leader') || list.some((r) => ['leader', '生产队长'].includes(r))) return 'team_leader'
  if (list.includes('finance') || list.includes('财务')) return 'finance'
  return 'unassigned'
}

export const useAppStore = defineStore('app', {
  state: () => ({
    // --- 你的新 UI 状态 ---
    loggedIn: false,
    role: 'unassigned',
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
      const meta = ROLE_META[s.role] || ROLE_META.unassigned
      // 真实姓名取自 /getInfo.userInfo；无数据时用中性占位，不再回退到演示姓名。
      const realName = s.userInfo?.nickName || s.userInfo?.userName || '当前用户'
      return {
        ...meta,
        user: realName,
        // 真实部门取自 /getInfo.departmentNames；无数据时显示角色的范围描述，而非硬编码片区名。
        scope: s.departmentNames?.length ? s.departmentNames.join('、') : meta.scope
      }
    },
    // 预览下拉只暴露三个 CMS Web 角色；operator/company_admin/unassigned 不作为预览选项。
    roleOptions: () => CMS_ROLE_KEYS.map((value) => ({ value, ...ROLE_META[value] })),
    currentUser: (s) => s.userInfo || {},
    districtScope: (s) => (s.departmentNames?.length ? s.departmentNames.join('、') : '全公司范围')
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
      this.role = 'unassigned'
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
      // 财务只做核算、队长只做片区调度：都不显示运营总览
      if (key === 'dashboard') return !isFinance() && !isTeamLeader()
      // S14.53C-5E：finance 对派单零权限（PRD 正式角色口径）。路由级硬拒绝，
      // 不依赖后端 /getRouters 是否下发 dispatch 菜单，也不依赖页面内按钮显隐。
      // admin / team_leader 不受影响，仍走下方既有 canAccess 规则。
      if (key === 'dispatch' && isFinance()) return false
      // 系统管理仅管理员可用；角色或通配权限尚未加载时 isAdminUser() 返回 false。
      // 保留原菜单规则，仅将内联判断收敛到统一能力层，避免两套 admin 口径漂移。
      if (key === 'system' && !isAdminUser()) return false

      const permissionStore = usePermissionStore()
      if (!permissionStore.loaded) return false

      if (isAdminUser()) return true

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