// ============================================================
// 高德地图统一加载模块
// key 与安全密钥统一从环境变量读取（.env.* 中的 VITE_APP_AMAP_*）
// 各页面不再硬编码 key，统一调用 loadAMap(plugins)
// ============================================================
import AMapLoader from '@amap/amap-jsapi-loader'

// 高德 Web 端（JS API）Key
// 模板里的占位符（your_amap_js_key / 你的高德JS_API_Key）与空值统一视为「未配置」，
// 交给调用方回退内置 SVG，避免拿占位符去请求高德换回一个 INVALID_USER_KEY。
const isPlaceholder = (v) => {
  const s = String(v ?? '').trim()
  return !s || /^your_|^你的|^change_?me/i.test(s)
}
const rawKey = import.meta.env.VITE_APP_AMAP_KEY || ''
const rawSecurityCode = import.meta.env.VITE_APP_AMAP_SECURITY_CODE || ''

export const AMAP_KEY = isPlaceholder(rawKey) ? '' : rawKey
// 配套安全密钥（2021-12-02 之后申请的 key 必须配置）
export const AMAP_SECURITY_CODE = isPlaceholder(rawSecurityCode) ? '' : rawSecurityCode

/**
 * 加载高德 JS API 并返回 AMap 命名空间
 * @param {string[]} plugins 需要的插件，如 ['AMap.Polygon', 'AMap.Marker']
 * @returns {Promise<object>} AMap
 */
export function loadAMap(plugins = []) {
  // Key 缺失时快速失败，避免高德返回 INVALID_USER_KEY 后只留一片白屏
  if (!AMAP_KEY) {
    throw new Error('未配置高德地图 Key（VITE_APP_AMAP_KEY），请检查对应环境的 .env 文件')
  }
  // 安全密钥必须在 AMapLoader.load 之前配置
  window._AMapSecurityConfig = {
    securityJsCode: AMAP_SECURITY_CODE
  }
  return AMapLoader.load({
    key: AMAP_KEY,
    version: '2.0',
    plugins
  })
}

export default { loadAMap, AMAP_KEY, AMAP_SECURITY_CODE }
