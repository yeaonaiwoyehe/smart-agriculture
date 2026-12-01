import router from '@/router'
import { ElMessage } from 'element-plus'
import { getToken } from '@/utils/auth'
import { setUnauthorizedHandler } from '@/utils/request'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'
import { useAppStore } from '@/stores/app'
import { authTrace } from '@/utils/authTrace'

// 无权限提示节流：同一路径 5 秒内只提示一次，避免重复弹窗
let lastDeniedPath = ''
let lastDeniedAt = 0

const whiteList = ['/login']
let initPromise = null
// 会话代数：每次清理会话后自增，用于丢弃“清理过程中仍在飞行”的旧初始化结果。
let initGeneration = 0

// 统一错误文案：request.js 的业务异常把后端 msg 放在 err.payload.msg，
// 401/网络异常只有 err.message，两种情况都要能取到。
export function authErrorMessage(err, fallback) {
  return err?.payload?.msg || err?.message || fallback
}

/**
 * 登录提交与刷新恢复共用的唯一初始化入口。
 * 顺序固定：getInfo 验证 Token → getRouters 注册动态路由 → 全部成功后才标记完整认证。
 * 任一步失败都会抛出，由调用方清理会话；不在这里吞异常、也不写成功状态。
 * @param {object} options force=true 时忽略已加载标志，强制重新验证（用于新 Token 登录）。
 */
export function initializeAuthState({ force = false } = {}) {
  const userStore = useUserStore()
  const permissionStore = usePermissionStore()
  const appStore = useAppStore()

  if (authTrace) authTrace('[AUTH-TRACE] initializeAuthState: ENTER', 'force=', force, 'hasToken=', !!getToken(), 'userLoaded=', userStore.loaded, 'permLoaded=', permissionStore.loaded, 'loggedIn=', appStore.loggedIn, 'initPromiseActive=', !!initPromise)

  if (!getToken()) {
    if (authTrace) authTrace('[AUTH-TRACE] initializeAuthState: ABORT no token')
    return Promise.reject(new Error('未获取到登录凭证'))
  }

  // Token 存在不等于认证成功：三段状态（用户信息、权限路由、认证标志）都就绪才短路。
  if (!force && userStore.loaded && permissionStore.loaded && appStore.loggedIn) {
    if (authTrace) authTrace('[AUTH-TRACE] initializeAuthState: SHORT-CIRCUIT all loaded')
    return Promise.resolve()
  }

  if (!initPromise) {
    if (authTrace) authTrace('[AUTH-TRACE] initializeAuthState: create new initPromise')
    const generation = initGeneration
    const verifyNotCleared = () => {
      if (generation !== initGeneration) throw new Error('登录状态已变更，请重新登录')
    }

    initPromise = (async () => {
      // 1) getInfo 验证 Token；失败时 userStore.getInfo 不会置 loaded=true。
      if (authTrace) authTrace('[AUTH-TRACE] init step1: BEFORE getInfo', 'force=', force, 'userLoaded=', userStore.loaded)
      if (force || !userStore.loaded) {
        await userStore.getInfo()
        if (authTrace) authTrace('[AUTH-TRACE] init step1: AFTER getInfo', 'userLoaded=', userStore.loaded)
        verifyNotCleared()
      } else {
        if (authTrace) authTrace('[AUTH-TRACE] init step1: SKIP getInfo (already loaded)')
      }
      // 2) getRouters 成功并完成路由注册后，permissionStore 才会置 loaded=true。
      if (authTrace) authTrace('[AUTH-TRACE] init step2: BEFORE generateRoutes', 'force=', force, 'permLoaded=', permissionStore.loaded)
      if (force || !permissionStore.loaded) {
        await permissionStore.generateRoutes()
        if (authTrace) authTrace('[AUTH-TRACE] init step2: AFTER generateRoutes', 'permLoaded=', permissionStore.loaded)
        verifyNotCleared()
      } else {
        if (authTrace) authTrace('[AUTH-TRACE] init step2: SKIP generateRoutes (already loaded)')
      }
      // 3) 以上都成功，才落地展示信息并标记完整认证成功。
      appStore.applyUserInfo(userStore.user, userStore.roles, userStore.departmentNames)
      appStore.markAuthenticated()
      if (authTrace) authTrace('[AUTH-TRACE] init step3: DONE markAuthenticated', 'loggedIn=', appStore.loggedIn)
    })().finally(() => {
      initPromise = null
      if (authTrace) authTrace('[AUTH-TRACE] init: FINALLY initPromise cleared')
    })
  } else {
    if (authTrace) authTrace('[AUTH-TRACE] initializeAuthState: REUSE existing initPromise (skip new run)')
  }
  return initPromise
}

async function clearSession(message, doRedirect = true) {
  if (authTrace) authTrace('[AUTH-TRACE] clearSession: ENTER', 'doRedirect=', doRedirect, 'hasMessage=', !!message, 'path=', router.currentRoute.value.path)
  const userStore = useUserStore()
  const permissionStore = usePermissionStore()
  const appStore = useAppStore()

  // Token 只在 request.js 的 setToken('') 一处清理；这里清理 Pinia 与动态路由。
  // 代数自增使仍在飞行的 initializeAuthState 结果作废，避免清理后又被标记认证。
  initGeneration += 1
  await userStore.fedLogout()
  permissionStore.resetRoutes()
  appStore.resetAuth()

  if (message && !router.currentRoute.value.path.startsWith('/login')) {
    ElMessage.warning(message)
  }
  if (doRedirect && !router.currentRoute.value.path.startsWith('/login')) {
    const fullPath = router.currentRoute.value.fullPath
    router.replace({ path: '/login', query: fullPath && fullPath !== '/' ? { redirect: fullPath } : {} })
  }
}

// request.js 收到 401 时只回调一次，这里统一清理状态并跳转登录。
setUnauthorizedHandler(() => {
  if (authTrace) authTrace('[AUTH-TRACE] clearSession SOURCE: 401 unauthorized handler')
  clearSession('登录状态已过期，请重新登录')
})

router.beforeEach(async (to, _from, next) => {
  const token = getToken()
  if (authTrace) authTrace('[AUTH-TRACE] beforeEach: ENTER', 'to=', to.path, 'hasToken=', !!token)

  if (to.path === '/login') {
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach branch: /login', 'hasToken=', !!token)
    if (!token) {
      if (authTrace) authTrace('[AUTH-TRACE] beforeEach: /login no token -> next()')
      next()
      return
    }
    try {
      if (authTrace) authTrace('[AUTH-TRACE] beforeEach(/login): BEFORE initializeAuthState')
      await initializeAuthState()
      if (authTrace) authTrace('[AUTH-TRACE] beforeEach(/login): AFTER initializeAuthState')
      // P11：优先回到用户原本要访问的目标路由，避免一律回到首页。
      const target = typeof to.query.redirect === 'string' && to.query.redirect.startsWith('/') && !to.query.redirect.startsWith('//')
        ? to.query.redirect
        : '/dashboard'
      if (authTrace) authTrace('[AUTH-TRACE] beforeEach(/login): redirect', 'hasRedirectParam=', typeof to.query.redirect === 'string', 'targetIsDashboard=', target === '/dashboard')
      next({ path: target, replace: true })
    } catch (err) {
      if (authTrace) authTrace('[AUTH-TRACE] beforeEach(/login): CATCH -> clearSession')
      console.error('[permission] 已登录态恢复失败', err)
      await clearSession(authErrorMessage(err, '登录状态已失效，请重新登录'), false)
      next()
    }
    return
  }

  if (whiteList.includes(to.path)) {
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach branch: whitelist -> next()', 'to=', to.path)
    next()
    return
  }

  if (!token) {
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach branch: no token -> /login', 'to=', to.path)
    next({ path: '/login', query: { redirect: to.fullPath }, replace: true })
    return
  }

  if (authTrace) authTrace('[AUTH-TRACE] beforeEach: guarded route with token -> initializeAuthState', 'to=', to.path)
  try {
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach(guarded): BEFORE initializeAuthState')
    await initializeAuthState()
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach(guarded): AFTER initializeAuthState')
    const appStore = useAppStore()
    const permissionStore = usePermissionStore()
    const key = to.meta?.menuKey
    // permissionStore.loaded=false（getRouters 失败）时 canAccess 返回 false，
    // 非白名单业务页一律不放行，防止在无权限数据下进入业务页面。
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach(guarded): canAccess check', 'hasMenuKey=', !!key)
    if (key && !appStore.canAccess(key)) {
      // 无权限：明确提示后回落首页（fail-closed），同路径 5 秒内只提示一次。
      // 路由不存在由 catch-all 展示 NotFound；接口 403 由请求层/页面错误态处理，三者互不混淆。
      const now = Date.now()
      if (lastDeniedPath !== to.fullPath || now - lastDeniedAt > 5000) {
        // 区分“确实无权限”与“权限数据未加载成功”，避免把加载失败误报成无权限
        ElMessage.warning(permissionStore.loaded
          ? '当前账号没有访问该页面的权限'
          : '权限数据未加载，暂时无法访问该页面，请稍后重试')
        lastDeniedPath = to.fullPath
        lastDeniedAt = now
      }
      if (authTrace) authTrace('[AUTH-TRACE] beforeEach(guarded): canAccess FALSE -> /dashboard')
      next({ path: '/dashboard', replace: true })
      return
    }
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach(guarded): PASS -> next()')
    next()
  } catch (err) {
    if (authTrace) authTrace('[AUTH-TRACE] beforeEach(guarded): CATCH -> clearSession')
    console.error('[permission] 登录态初始化失败', err)
    await clearSession(authErrorMessage(err, '登录状态失效，请重新登录'), false)
    next({ path: '/login', query: { redirect: to.fullPath }, replace: true })
  }
})
