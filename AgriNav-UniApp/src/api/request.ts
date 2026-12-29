import { API_BASE_URL } from '@/config'
import { getToken, clearAuth } from '@/utils/storage'

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'DELETE'

export interface RequestOptions {
  url: string
  method?: HttpMethod
  /** JSON body */
  data?: Record<string, any>
  /** 表单参数（application/x-www-form-urlencoded） */
  form?: Record<string, any>
  /** 追加到 query string 的参数 */
  query?: Record<string, any>
  header?: Record<string, string>
  timeout?: number
  /** 是否需要登录态，默认 true */
  auth?: boolean
  /**
   * 以原始文本接收响应后再解析。
   * 用于含 19 位雪花 ID 的接口：JSON 默认解析会丢失精度（如会话 ID），
   * 开启后会把超长数字转成字符串，保证 ID 原样回传。
   */
  raw?: boolean
}

/**
 * 把超过 JS 安全整数范围的长数字文本化为字符串，避免雪花 ID 精度丢失。
 * 只处理 JSON 字符串字面量之外的数字：像 toolArguments 这种「字段值本身是一段 JSON 字符串」
 * 的情况，字符串内部是转义后的文本，再插引号会破坏转义导致整段 JSON.parse 失败
 * （表现为开工时提示「服务端返回数据解析失败」）。
 */
function parseKeepingLongIds(text: string): any {
  let out = ''
  let last = 0
  const strRe = /"(?:\\.|[^"\\])*"/g
  let m: RegExpExecArray | null
  while ((m = strRe.exec(text))) {
    out += quoteLongNumbers(text.slice(last, m.index))
    out += m[0]
    last = m.index + m[0].length
  }
  out += quoteLongNumbers(text.slice(last))
  return JSON.parse(out)
}

/** 非字符串片段里的 15 位以上整数（JSON 数值）加引号。
 * 注意不能匹配小数的小数部分：经纬度如 37.992235507723684 小数位就有 15 位，
 * 误当成 ID 加引号会把数字截断导致 JSON.parse 失败。 */
function quoteLongNumbers(segment: string): string {
  return segment.replace(/(?<![\d.])(\d{15,})(?=\s*[,\]}])/g, '"$1"')
}

let redirecting = false

function toQueryString(params?: Record<string, any>): string {
  if (!params) return ''
  return Object.keys(params)
    .filter((k) => params[k] !== undefined && params[k] !== null && params[k] !== '')
    .map((k) => `${encodeURIComponent(k)}=${encodeURIComponent(String(params[k]))}`)
    .join('&')
}

function redirectToLogin(): void {
  if (redirecting) return
  redirecting = true
  clearAuth()
  uni.reLaunch({
    url: '/pages/login/index',
    complete: () => {
      setTimeout(() => {
        redirecting = false
      }, 1200)
    }
  })
}

/**
 * 统一请求封装。
 * 说明：登录类接口使用 query / 表单参数（后端 @RequestParam），不接受 JSON。
 */
export default function request<T = any>(opt: RequestOptions): Promise<T> {
  const query = toQueryString(opt.query)
  const url = `${API_BASE_URL}${opt.url}${query ? (opt.url.includes('?') ? '&' : '?') + query : ''}`

  return new Promise<T>((resolve, reject) => {
    const header: Record<string, string> = {
      source: 'App',
      ...(opt.header || {})
    }
    if (opt.form) {
      header['Content-Type'] = 'application/x-www-form-urlencoded'
    } else if (opt.data) {
      header['Content-Type'] = 'application/json;charset=UTF-8'
    }
    const token = getToken()
    if (token && opt.auth !== false) {
      header.Authorization = token
    }

    uni.request({
      url,
      method: opt.method || 'GET',
      data: opt.form ?? opt.data,
      header,
      dataType: opt.raw ? 'text' : 'json',
      timeout: opt.timeout || 15000,
      success: (res: any) => {
        let body: any = res.data
        if (opt.raw && typeof body === 'string') {
          try {
            body = parseKeepingLongIds(body)
          } catch (e) {
            // 兜底：极少数响应结构无法做长数字文本化时，退回普通 JSON 解析（宁可个别 ID 丢精度，
            // 也不能让整条开工/确认流程因为解析失败而中断）
            try {
              body = JSON.parse(body)
            } catch (e2) {
              reject(new Error('服务端返回数据解析失败'))
              return
            }
          }
        } else if (!body) {
          body = {}
        }
        const status = res.statusCode

        if (status === 401 || body.code === 401) {
          redirectToLogin()
          reject(new Error('登录已失效，请重新登录'))
          return
        }
        if (status === 403 || body.code === 403) {
          reject(new Error(body.msg || '无权限访问'))
          return
        }
        if (status >= 400) {
          reject(new Error(body.msg || `请求失败（HTTP ${status}）`))
          return
        }
        if (typeof body.code === 'number' && body.code !== 200) {
          reject(new Error(body.msg || '请求失败'))
          return
        }
        if (import.meta.env.DEV) {
          console.log('[api]', opt.method || 'GET', opt.url, body.code)
        }
        resolve(body as T)
      },
      fail: (err: any) => {
        const raw = String(err?.errMsg || '')
        // uni.request 网络层失败时 errMsg 就是裸的 "request:fail"（偶发断网/超时/服务端抖动），
        // 直接显示对用户没有意义，换成可读提示
        if (!raw || raw.startsWith('request:fail')) {
          reject(new Error('网络异常，请检查网络后重试'))
          return
        }
        reject(new Error(raw))
      }
    })
  })
}

export function getApiBaseUrl(): string {
  return API_BASE_URL
}
