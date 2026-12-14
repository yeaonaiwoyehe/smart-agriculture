/**
 * 异常识别结果缓存（模块级单例）。
 *
 * 作业单列表的「异常」列需要显示「有几项异常」还是「未识别」，
 * 而异常识别是逐单调用 GET /trajectory/playback/anomalies 的只读查询。
 * 这里只缓存「已经识别过的作业单」的结果，跨路由切换复用，避免重复请求；
 * 浏览器刷新后清空——重新识别一次即可，不把旧结论当成本次结论展示。
 */
const anomalyCounts = new Map()

export function setAnomalyCount(trajectoryId, count) {
  if (trajectoryId) anomalyCounts.set(String(trajectoryId), count)
}

export function getAnomalyCount(trajectoryId) {
  if (!trajectoryId) return null
  const key = String(trajectoryId)
  return anomalyCounts.has(key) ? anomalyCounts.get(key) : null
}
