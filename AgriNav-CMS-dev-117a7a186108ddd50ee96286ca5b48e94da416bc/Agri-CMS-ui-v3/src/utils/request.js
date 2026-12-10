/**
 * 真实后端请求封装（对应老版本 Agri-CMS-ui/src/utils/request.js）
 * 用原生 fetch 实现，无需新增 axios 依赖。
 * 保持若依约定：Bearer token、source: Web 请求头、{ code, msg, data } 响应结构。
 */

const BASE = (import.meta.env.VITE_APP_BASE_API || '/dev-api').trim().replace(/\/$/, '')

/* ============================================================================
 * UTC 时间统一转本地
 * ----------------------------------------------------------------------------
 * 现状：后端容器与 PostgreSQL 都跑在 UTC（/etc/localtime -> Etc/UTC），
 * JVM 用 LocalDateTime.now() 写入，序列化出来是 "2026-12-09T12:50:43"（不带时区）。
 * 前端 new Date() 会把它当成本地时间，导致页面上的时间比实际早 8 小时。
 *
 * 处理：在响应落地前，把「字段名以 time / date 结尾」且形如 YYYY-MM-DD HH:mm:ss 的
 * 字符串按 UTC 解析，再格式化成本地时间。
 * 只改结构化时间字段，不碰正文（回答里出现的日期是业务口径，不应偏移）。
 * 已带时区（Z / +08:00）的值不匹配该正则，天然不会被重复转换。
 * ==========================================================================*/
const UTC_DATE_RE = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,9}))?$/
const TIME_KEY_RE = /(time|date)$/i
const MAX_DEPTH = 10

/* ----------------------------------------------------------------------------
 * 例外：轨迹业务时间是「北京时间墙上时间」，不是 JVM 用 LocalDateTime.now() 写的 UTC
 * ----------------------------------------------------------------------------
 * 实测（2026-12-10，云端 AgriNav 库）：
 *  - sys_logininfor.login_time 写的是 UTC（13:07 的登录记成 05:07），需要 +8；
 *  - trajectory_info.start_time / end_time 以及轨迹点时间来自 App 上报与业务录入，
 *    库里存的就是北京时间（10:38 的单，页面原来显示 18:38），不能再 +8。
 * 之前这段逻辑对所有 time/date 字段一刀切 +8，把作业单开始时间、轨迹点时间整体推后 8 小时。
 * 因此：轨迹类接口（/effectiveTrajectory/*、/trajectory/*）里的业务时间字段原样保留，
 * 其余接口（系统、审计、农机档案等 JVM 生成时间）保持 UTC→本地换算。
 * --------------------------------------------------------------------------*/
const LOCAL_TIME_URL_PREFIXES = ['/effectiveTrajectory/', '/trajectory/']
const LOCAL_TIME_KEYS = new Set([
  'starttime', 'endtime', 'startat', 'endat',
  'time', 'lasttime', 'lastacceptedtime', 'devicetime'
])
/**
 * 业务录入的时间（截止时间、完成时限）：库里存的就是用户填的北京时间，
 * 与 JVM 用 LocalDateTime.now() 写的 UTC 时间不同，任何接口都不能再 +8，
 * 否则页面上的截止时间会比填写的晚 8 小时。
 */
const BUSINESS_INPUT_KEYS = new Set(['endtime', 'deadline'])
function isLocalTimeField(url, key) {
  const lower = String(key).toLowerCase()
  if (BUSINESS_INPUT_KEYS.has(lower)) return true
  if (!LOCAL_TIME_KEYS.has(lower)) return false
  return LOCAL_TIME_URL_PREFIXES.some((prefix) => url.startsWith(prefix))
}

function pad2(n) {
  return n < 10 ? '0' + n : String(n)
}

/** UTC 时间串 → 本地 "YYYY-MM-DD HH:mm:ss" */
function utcTextToLocal(match) {
  const millis = match[7] ? Number((match[7] + '000').slice(0, 3)) : 0
  const instant = Date.UTC(
    Number(match[1]), Number(match[2]) - 1, Number(match[3]),
    Number(match[4]), Number(match[5]), Number(match[6]), millis
  )
  const d = new Date(instant)
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} `
    + `${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

function normalizeUtcTimes(node, depth = 0, url = '') {
  if (node === null || node === undefined || depth > MAX_DEPTH) return node
  if (Array.isArray(node)) {
    for (let i = 0; i < node.length; i += 1) {
      node[i] = normalizeUtcTimes(node[i], depth + 1, url)
    }
    return node
  }
  if (typeof node === 'object') {
    const keys = Object.keys(node)
    for (let i = 0; i < keys.length; i += 1) {
      const key = keys[i]
      const value = node[key]
      if (typeof value === 'string' && TIME_KEY_RE.test(key)) {
        // 轨迹业务时间本身是北京时间墙上时间，跳过换算（见上方例外说明）
        if (isLocalTimeField(url, key)) continue
        const matched = UTC_DATE_RE.exec(value)
        if (matched) {
          node[key] = utcTextToLocal(matched)
          continue
        }
      }
      node[key] = normalizeUtcTimes(value, depth + 1, url)
    }
    return node
  }
  return node
}

const TOKEN_KEY = 'Admin-Token'

// Token 存 sessionStorage：关闭浏览器窗口/标签页后自动失效，
// 重新打开站点必定回到登录页（不再依赖 localStorage 的“7 天免登录”残留）。
// 注意：sessionStorage 按标签页隔离，同一浏览器新开标签页不会共享登录态。
const readSessionToken = () => {
  try {
    return sessionStorage.getItem(TOKEN_KEY) || ''
  } catch (e) {
    // 隐私模式等场景下 sessionStorage 可能不可用，降级为内存态
    return ''
  }
}

// 一次性清理旧版本遗留在 localStorage 的旧 Token：
// 否则旧会话仍会让用户跳过登录页，与“每次打开都进登录页”的预期不符。
let legacyTokenPurged = false
function purgeLegacyLocalToken() {
  if (legacyTokenPurged) return
  legacyTokenPurged = true
  try {
    if (localStorage.getItem(TOKEN_KEY)) localStorage.removeItem(TOKEN_KEY)
  } catch (e) {
    // 忽略：清理失败不影响主流程
  }
}

export const getToken = () => {
  purgeLegacyLocalToken()
  return readSessionToken()
}
export const setToken = (token) => {
  purgeLegacyLocalToken()
  try {
    if (token) sessionStorage.setItem(TOKEN_KEY, token)
    else sessionStorage.removeItem(TOKEN_KEY)
  } catch (e) {
    // 存储不可用时不做持久化，认证链路仍依赖内存态与后端校验
  }
}

// 401 统一出口：只清一次 Token，并通知应用层清理状态/跳转登录。
// 由 permission.js 在应用入口注册，避免在请求层直接依赖 Pinia store。
let unauthorizedHandler = null
let handlingUnauthorized = false
export const setUnauthorizedHandler = (handler) => {
  unauthorizedHandler = typeof handler === 'function' ? handler : null
}
function triggerUnauthorized(url) {
  setToken('')
  // 并发 401 只触发一次业务清理，避免重复退出/重复跳转。
  if (handlingUnauthorized) return
  handlingUnauthorized = true
  setTimeout(() => { handlingUnauthorized = false }, 0)
  if (unauthorizedHandler) unauthorizedHandler(url)
}

function buildUrl(url, params) {
  let full = url.startsWith('http') ? url : BASE + url
  if (params && Object.keys(params).length) {
    const query = Object.entries(params)
      .filter(([, v]) => v !== undefined && v !== null && v !== '')
      .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`)
      .join('&')
    if (query) full += (full.includes('?') ? '&' : '?') + query
  }
  return full
}

async function readJson(res) {
  try {
    return await res.json()
  } catch {
    // 调用方会将 null 转成明确错误；不会把 HTML、空响应或非法 JSON 当作成功。
    return null
  }
}

async function request({ url, method = 'GET', params, data, headers = {}, responseType, responseContract, timeout, withHeaders = false }) {
  const rawJson = responseContract === 'raw-json'
  if (rawJson && (method !== 'GET' || !url.startsWith('/screen/'))) {
    const err = new Error('原始 JSON 响应契约仅允许显式声明的 GET /screen/* 请求')
    err.code = 'INVALID_RESPONSE_CONTRACT'
    throw err
  }
  const opts = { method, headers: { ...headers } }

  const token = getToken()
  if (token && opts.headers.isToken !== false) opts.headers.Authorization = 'Bearer ' + token
  delete opts.headers.isToken
  opts.headers.source = 'Web'

  if (data !== undefined && data !== null) {
    if (data instanceof FormData) {
      opts.body = data
    } else {
      opts.headers['Content-Type'] = 'application/json;charset=utf-8'
      opts.body = JSON.stringify(data)
    }
  }

  // 认证初始化链路（getInfo/getRouters）默认超时（S14.29B）：
  // 刷新恢复的路由守卫串行等待这两个请求，挂起会导致白屏无限等待。
  // 仅当调用方未显式传 timeout 时生效，不覆盖任何接口已有的显式超时
  // （如 /learning/draft 180s、/captchaImage 20s、自学习审核 30s 均不受影响）。
  const AUTH_INIT_TIMEOUT = 15000
  const AUTH_INIT_URLS = ['/getInfo', '/getRouters']
  const effectiveTimeout = timeout != null
    ? timeout
    : (AUTH_INIT_URLS.includes(url) ? AUTH_INIT_TIMEOUT : undefined)

  // 可选超时：仅长耗时接口（如 /llm/route）显式传入，其余请求保持原有不超时行为
  let timer = null
  if (effectiveTimeout) {
    const controller = new AbortController()
    opts.signal = controller.signal
    timer = setTimeout(() => controller.abort(), effectiveTimeout)
  }

  let res
  try {
    res = await fetch(buildUrl(url, params), opts)
  } catch (e) {
    if (e?.name === 'AbortError') {
      const err = new Error(`请求超时（${Math.round(effectiveTimeout / 1000)} 秒）`)
      err.timeout = true
      err.raw = e
      throw err
    }
    const err = new Error('后端接口连接异常')
    err.raw = e
    throw err
  } finally {
    if (timer) clearTimeout(timer)
  }

  if (!res.ok) {
    const payload = await readJson(res)
    const message = typeof payload?.msg === 'string' && payload.msg.trim()
      ? payload.msg
      : `系统接口${res.status}异常`
    const err = new Error(message)
    err.status = res.status
    err.code = payload?.code ?? res.status
    err.msg = message
    err.payload = payload
    if (res.status === 401) triggerUnauthorized(url)
    throw err
  }

  // 当前没有声明 HTTP 204 成功契约的接口；空响应不能默认视为业务成功。
  if (res.status === 204) {
    const err = new Error('接口响应异常：HTTP 204 空响应不符合当前接口成功契约')
    err.status = res.status
    throw err
  }

  if (responseType === 'blob') {
    const blob = await res.blob()
    // 需要读取 Content-Disposition 取文件名时返回响应头
    return withHeaders ? { blob, headers: res.headers } : blob
  }

  const payload = await readJson(res)
  // 后端容器与数据库均为 UTC，JVM 生成的时间串不带时区；统一按 UTC 解析后转本地显示，
  // 否则页面上的时间会比实际早 8 小时（会话列表曾因此显示 12:50 而实际是 20:50）。
  // 轨迹业务时间例外，见 isLocalTimeField()。
  normalizeUtcTimes(payload, 0, url)
  if (rawJson && Array.isArray(payload)) return payload
  const jsonObject = payload && typeof payload === 'object' && !Array.isArray(payload) ? payload : null
  if (!jsonObject) {
    const expected = rawJson ? 'JSON 对象或数组' : 'JSON 对象'
    const err = new Error(`接口响应格式异常：未返回合法的 ${expected}`)
    err.status = res.status
    throw err
  }
  // 裸对象不默认补 code；一旦后端返回业务 code，仍按标准业务结果严格判定。
  if (rawJson && !Object.prototype.hasOwnProperty.call(jsonObject, 'code')) return jsonObject
  if (jsonObject.code === 200) return jsonObject
  const message = typeof jsonObject.msg === 'string' && jsonObject.msg.trim() ? jsonObject.msg : '接口返回异常'
  if (jsonObject.code === 401) {
    // 登录/验证码接口本身的 401 不应触发“会话过期”跳转。
    if (!['/login', '/captcha', '/register'].includes(url)) triggerUnauthorized(url)
    const err = new Error(jsonObject.msg || '登录状态已过期，请重新登录')
    err.status = res.status
    err.code = 401
    err.msg = err.message
    err.payload = jsonObject
    throw err
  }
  const err = new Error(message)
  err.status = res.status
  err.code = jsonObject.code
  err.msg = message
  err.payload = jsonObject
  throw err
}

export const get = (url, params, config = {}) => request({ url, method: 'GET', params, ...config })
export const post = (url, data, params, config = {}) => request({ url, method: 'POST', data, params, ...config })
export const put = (url, data, params, config = {}) => request({ url, method: 'PUT', data, params, ...config })
export const patch = (url, data, params, config = {}) => request({ url, method: 'PATCH', data, params, ...config })
export const del = (url, params, config = {}) => request({ url, method: 'DELETE', params, ...config })
/** 下载类接口：返回 blob，用于 /common/download、/settlement/export/{id} 等 */
export const download = (url, params, config = {}) => request({ url, method: 'GET', params, responseType: 'blob', ...config })
export default request
