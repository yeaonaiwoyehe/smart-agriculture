import { isMockEnabled } from '@/config'
import { getToken } from '@/utils/storage'
import * as workApi from '@/api/work'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { liveReporter, startLiveReporting, stopLiveReporting } from '@/utils/liveTracker'

/**
 * 全局轨迹上报兜底。
 *
 * 原来上报只挂在「作业控制中心」页面：页面一旦销毁（返回首页会 reLaunch），
 * 就会执行 stopLiveReporting()，机手离开页面期间轨迹全部丢失。
 * 这里把「是否存在进行中作业」的判断放到应用级，只要作业还在跑就保持上报，
 * 页面只负责展示，不再决定 start / stop。
 *
 * 复用队友的 liveTracker（路径规划、补点、游标续跑、批量上报都不变），
 * 只是把调用时机从页面生命周期提升到应用生命周期。
 *
 * 2026-12-15：修复运行中上报"停在某个点数"的问题——
 *   - 原先 fetchCurrentWork 网络失败会返回 null，被当成「没有作业」直接停掉上报；
 *     现在用 strict 模式区分失败，失败时保持现状并重试；
 *   - 连续两次确认无进行中作业才真正停止，避免接口瞬时返回空把上报误停；
 *   - 增加 5 秒看门狗：已绑定作业但上报器停了，会自动重新拉起（断点续跑）。
 */

let boundOrderId = ''
let inflight = false
/** 连续确认「没有进行中作业」的次数 */
let missCount = 0
let watchdog: ReturnType<typeof setInterval> | null = null
let lastAttemptAt = 0

/** 当前由全局会话绑定的作业单号（调试/排查用） */
export function currentLiveOrderId(): string {
  return boundOrderId
}

/** 已绑定作业但上报器停了时，5 秒后自动重新拉起 */
function startWatchdog(): void {
  if (watchdog) return
  watchdog = setInterval(() => {
    if (boundOrderId && !liveReporter.running) {
      void ensureLiveReporting(true)
    }
  }, 5000)
}

/**
 * 检查当前是否有进行中的作业，有就确保上报器在跑。
 * 幂等：重复调用不会重复起定时器，也不会重置路径游标。
 *
 * @param force 忽略「已绑定且上报器运行中」的快速返回，强制校验一次（看门狗/重试用）
 */
export async function ensureLiveReporting(force = false): Promise<void> {
  if (isMockEnabled() || !getToken()) {
    return
  }
  if (inflight) return
  // 正常上报期间无需反复查当前作业（结束会上报失败兜底 / 结束动作显式停止）
  if (!force && boundOrderId && liveReporter.running) return
  const now = Date.now()
  // 未绑定作业时避免每次页面计时都请求接口
  if (!force && !boundOrderId && now - lastAttemptAt < 5000) return
  lastAttemptAt = now
  inflight = true
  try {
    // strict：网络失败抛异常，不能当成「没有进行中作业」把上报停掉
    const current = await workApi.fetchCurrentWork(true)
    const orderId = current?.status === 1 && current.trajectoryInfoId?.startsWith('WO-')
      ? current.trajectoryInfoId
      : ''
    // 作业已暂停：不上报，停掉当前上报器；继续作业后会重新走这里拉起（按游标续跑）
    if (current?.paused) {
      if (boundOrderId || liveReporter.running) {
        stopLiveReporting()
        boundOrderId = ''
      }
      missCount = 0
      return
    }
    if (!orderId) {
      missCount += 1
      // 连续两次确认才停，避免接口抖动误停
      if (missCount >= 2) {
        if (boundOrderId) {
          stopLiveReporting()
          boundOrderId = ''
        }
        missCount = 0
      }
      return
    }
    missCount = 0
    if (boundOrderId === orderId && liveReporter.running) return
    // 取地块边界：路线来源需要它生成贴地路径；拿不到时 liveTracker 会自动退回设备定位
    let boundary: Array<{ latitude: number; longitude: number }> | undefined
    try {
      const plots = await fetchPlots()
      let plot = plots.find((p) => String(p.plotId) === String(current.plotId)) || null
      if (!plot) {
        plot = await fetchPlotById(current.plotId).catch(() => null)
      }
      boundary = plot?.boundary
    } catch {
      // 边界取不到不影响上报（设备定位模式不需要边界）
    }
    // 重新拉起前清掉上一段（如暂停期间被后端拒绝）的错误提示，再让 startLiveReporting 记录新的错误
    liveReporter.lastError = ''
    startLiveReporting(orderId, {
      boundary,
      widthMetres: current.width
    })
    boundOrderId = orderId
    startWatchdog()
  } catch {
    // 网络抖动/接口失败时保持现状：不要停掉正在运行的上报，等下一次触发重试
  } finally {
    inflight = false
  }
}

/** 结束作业 / 退出登录 / 切换演示模式时调用：停止并解绑 */
export function stopLiveSession(): void {
  stopLiveReporting()
  boundOrderId = ''
  missCount = 0
}
