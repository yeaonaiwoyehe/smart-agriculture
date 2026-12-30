import { defineStore } from 'pinia'
import router, { businessRoutes, notFoundRoute } from '@/router'
import { getRouters } from '@/api/menu'
import { useUserStore } from '@/stores/user'
import { authTrace } from '@/utils/authTrace'

// 后端 sys_menu 里仍保留老若依菜单（system/xxx、monitor/xxx、tool/xxx），
// 与新版页面不是一一对应。这里只把“可明确识别”的菜单映射为新版 menuKey，
// 不做猜测式全量替换；管理员则保留全部新版页面入口。
const SYSTEM_MENU_PATTERN = /system\/|monitor\/|tool\/|系统管理|系统监控|系统工具|用户管理|角色管理|菜单管理|部门管理|岗位管理|字典管理|参数设置|通知公告|日志管理|在线用户|定时任务|服务监控|数据监控/

const ROUTE_ALIASES = {
  lands: ['/lands', 'landplot', '地块'],
  machines: ['/machines', 'agriculturalmachinery', '农机'],
  operators: ['/operators', 'operatorlist', '机手管理'],
  // 农田作业管理（农户发布作业需求）：只匹配农田作业自身语义，
  // 刻意不含「作业」这种宽泛词，避免与作业调度/作业单/轨迹核算混淆。
  farmwork: ['/farmwork', 'farmwork', 'farm-work', '农田作业'],
  dispatch: ['/dispatch', '作业调度', '派单'],
  monitor: ['/monitor', 'realtime', '实时监控'],
  agentAlerts: ['/agent/alert', '异常上报管理', '异常工单'],
  workorders: ['/workorders', 'workorder', 'effectivetrajectory', '作业单', '轨迹'],
  settlement: ['/settlement', '结算'],
  reports: ['/reports', 'report', '报表', '统计'],
  workbench: ['/agent/workbench', 'agent-workbench', '工作台'],
  agentKnowledge: ['/agent/knowledge', '知识库'],
  agentMonitor: ['/agent/monitor', 'agent监控']
}

function collectAllowedMenuKeys(routers) {
  const keys = new Set()
  const walk = (list) => {
    ;(list || []).forEach((item) => {
      const haystack = [item.path, item.name, item.component, item.meta?.title, item.meta?.path]
        .filter(Boolean)
        .join(' ')
        .toLowerCase()

      // 老若依系统类菜单统一归到新版“权限与审计”，避免误开实时监控等业务页。
      if (SYSTEM_MENU_PATTERN.test(haystack)) keys.add('system')
      else {
        Object.entries(ROUTE_ALIASES).forEach(([key, aliases]) => {
          if (aliases.some((alias) => haystack.includes(alias.toLowerCase()))) keys.add(key)
        })
      }

      if (Array.isArray(item.children)) walk(item.children)
    })
  }
  walk(routers)
  return Array.from(keys)
}

/* ================= 统一角色能力层（S14.53C-4A 定义 / S14.53C-4C 收敛） =================
 * 口径：只基于 /getInfo 返回的真实字段——roles=sys_role.role_key、permissions、userId；
 *       展示层角色名（appStore.role）不参与任何权限判断。
 *
 * 最终 CMS Web 角色（三角色）：
 *   - admin        公司管理员 + 技术超管，全部 CMS 功能、全量数据（含结算生成/导出）
 *   - team_leader  生产队长，仅限授权片区与职责范围
 *   - finance      财务人员，仅限财务职责与授权数据
 * 非 CMS Web 身份（不参与 CMS 权限放行）：
 *   - operator     App 农机手业务身份，仅供展示层识别
 *   - company_admin 历史 role_key，S14.53C-4C 起不再并入 ADMIN_ROLE_KEYS，不作为独立 CMS 授权角色
 *
 * 适用场景（不得混用，避免把全量数据范围误用于技术超管门禁）：
 *   1) 技术超管专属门禁（服务器监控、基础设施类入口）……… isSuperAdmin()
 *   2) admin 业务角色判断（终审、AI 知识写入等 admin 专属业务）… isAdminRole()
 *   3) 全量数据范围（列表是否查全部、是否强制 assigneeId=本人）… isFullScope()
 *   4) 业务角色识别 ……………………………………………………… isTeamLeader() / isFinance()
 *   5) 历史兼容入口 isAdminUser()：仅供下方列明的既有调用点维持原行为，
 *      新代码禁止新增使用，应按上述场景选择语义化函数并逐步迁移。
 *
 * 注意：这些函数只描述“当前账号属于哪类角色/范围”，不代表接口一定可调用——
 *       后端鉴权 + 数据范围才是安全边界，前端仅做入口显隐。
 */
// 仅正式 admin 角色。company_admin 已移除（S14.53C-4C）：该函数无业务调用点，
// 收敛不影响任何现有页面；存量 company_admin 账号仍由 isAdminUser 兼容口径决定其可达范围。
const ADMIN_ROLE_KEYS = ['admin']

function currentRoles() {
  const userStore = useUserStore()
  return Array.isArray(userStore.roles) ? userStore.roles : []
}

function currentPermissions() {
  const userStore = useUserStore()
  return Array.isArray(userStore.permissions) ? userStore.permissions : []
}

// 1) 技术超管身份：RuoYi userId===1 或通配权限 *:*:*。
//    适用：技术超管专属门禁（服务器监控、基础设施入口），不与业务角色混用。
//    userId 兼容数字 1 与字符串 "1"（后端 Long 序列化差异），null/undefined 均不命中。
//    后端口径：SysUser.isAdmin()=userId==1；userId=1 时 /getInfo 强制返回 admin 角色 + *:*:*。
export function isSuperAdmin() {
  const userStore = useUserStore()
  const uid = userStore.userId
  return uid === 1 || String(uid) === '1' || currentPermissions().includes('*:*:*')
}

// 2) admin 业务角色：仅正式 role_key='admin'（S14.53C-4C 起不再并入 company_admin）。
//    适用：admin 专属业务入口（终审、AI 知识写入等）。不含通配权限分支——
//    判断“业务角色”用本函数；判断“技术超管身份”用 isSuperAdmin()。
export function isAdminRole() {
  return hasAnyRole(ADMIN_ROLE_KEYS)
}

// 3) 全量数据范围：技术超管 或 admin 业务角色。
//    适用：数据层范围判断（列表是否查全部、是否强制 assigneeId=本人）。
//    不代表可进入系统管理/监控——那是 isSuperAdmin()/isAdminRole() 的场景。
export function isFullScope() {
  return isSuperAdmin() || isAdminRole()
}

// 4) 业务角色识别
export function isTeamLeader() {
  return currentRoles().includes('team_leader')
}

export function isFinance() {
  return currentRoles().includes('finance')
}

export function hasAnyRole(roles) {
  const own = currentRoles()
  return Array.isArray(roles) ? roles.some((role) => own.includes(role)) : false
}

// 是否持有 App 农机手身份：仅供展示层识别，不参与 CMS 权限。
export function isOperator() {
  return currentRoles().includes('operator')
}

/* 历史兼容识别：company_admin 不再作为独立 CMS 授权判断（S14.53C-4C）。
 * 当前前端无任何调用点，保留仅防未知引用；禁止新代码用它放行任何权限。
 * 存量 company_admin 账号若需管理员能力，应迁移为正式 admin 角色后再判断，
 * 不得通过本函数或恢复 ADMIN_ROLE_KEYS 旧值来扩大权限。 */
export function isCompanyAdmin() {
  return currentRoles().includes('company_admin')
}

/* 历史兼容入口（行为与 S14.53C-4A 之前完全一致）：roles 含 'admin' 或 permissions 含 *:*:*。
 * 语义 = “全量菜单/超管视图”；不含 company_admin——存量 company_admin 账号在此返回 false（fail-closed）。
 * 既有调用点（依赖原行为，本轮不改其调用方）：
 *   permission.js:generateRoutes、app.js:canAccess、
 *   api.js:listDispatches/getDispatchStats/getPermissionAuditSnapshot、
 *   SystemManage / ServerMonitorPanel / MachineList / FarmWorkList / KnowledgeBase / DispatchBoard。
 * 兼容约束：新代码禁止新增使用本函数；按头部“适用场景”选择
 *   isSuperAdmin（技术超管门禁）/ isAdminRole（admin 业务角色）/ isFullScope（全量数据范围）。 */
export function isAdminUser() {
  return currentRoles().includes('admin') || currentPermissions().includes('*:*:*')
}

export const usePermissionStore = defineStore('permission', {
  state: () => ({
    backendRouters: [],
    allowedMenuKeys: [],
    addedRouteNames: [],
    loaded: false
  }),
  actions: {
    async generateRoutes() {
      if (authTrace) authTrace('[AUTH-TRACE] permissionStore.generateRoutes: ENTER', 'loadedBefore=', this.loaded)
      // 先把已加载标志置回 false：重试或强制刷新时，即使中途失败也不会残留“已就绪”状态。
      this.loaded = false
      // 第一阶段登录/权限链路必须真实请求，禁止 Mock 回退。
      if (authTrace) authTrace('[AUTH-TRACE] generateRoutes: BEFORE getRouters')
      const res = await getRouters()
      if (authTrace) authTrace('[AUTH-TRACE] generateRoutes: AFTER getRouters', 'hasRes=', !!res, 'dataIsArray=', Array.isArray(res?.data), 'dataLen=', Array.isArray(res?.data) ? res.data.length : -1)
      const backendRouters = Array.isArray(res?.data) ? res.data : []
      const isAdmin = isAdminUser()
      if (authTrace) authTrace('[AUTH-TRACE] generateRoutes: isAdmin=', isAdmin)

      const allowedMenuKeys = isAdmin
        ? businessRoutes.map((route) => route.meta.menuKey)
        : collectAllowedMenuKeys(backendRouters)

      const routesToAdd = isAdmin
        ? businessRoutes
        : businessRoutes.filter((route) => allowedMenuKeys.includes(route.meta.menuKey))

      this.addToRouter(routesToAdd)
      this.backendRouters = backendRouters
      this.allowedMenuKeys = allowedMenuKeys
      this.loaded = true
      if (authTrace) authTrace('[AUTH-TRACE] generateRoutes: DONE routesRegistered', 'loaded=', this.loaded, 'routesToAddLen=', routesToAdd.length, 'addedRouteNamesLen=', this.addedRouteNames.length)
      return routesToAdd
    },

    addToRouter(routes) {
      routes.forEach((route) => {
        if (!router.hasRoute(route.name)) router.addRoute('RootLayout', route)
        if (!this.addedRouteNames.includes(route.name)) this.addedRouteNames.push(route.name)
      })
      if (!router.hasRoute(notFoundRoute.name)) router.addRoute('RootLayout', notFoundRoute)
      if (!this.addedRouteNames.includes(notFoundRoute.name)) this.addedRouteNames.push(notFoundRoute.name)
    },

    resetRoutes() {
      this.addedRouteNames.forEach((name) => {
        if (router.hasRoute(name)) router.removeRoute(name)
      })
      this.addedRouteNames = []
      this.backendRouters = []
      this.allowedMenuKeys = []
      this.loaded = false
    }
  }
})
