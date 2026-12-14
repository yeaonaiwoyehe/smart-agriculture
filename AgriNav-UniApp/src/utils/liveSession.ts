import { isMockEnabled } from '@/config'
import { getToken } from '@/utils/storage'
import * as workApi from '@/api/work'
import { fetchPlotById, fetchPlots } from '@/api/user'
import { startLiveReporting, stopLiveReporting } from '@/utils/liveTracker'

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
 */

let boundOrderId = ''
let inflight = false

/** 当前由全局会话绑定的作业单号（调试/排查用） */
export function currentLiveOrderId(): string {
  return boundOrderId
}

/**
 * 检查当前是否有进行中的作业，有就确保上报器在跑。
 * 幂等：重复调用不会重复起定时器，也不会重置路径游标。
 */
export async function ensureLiveReporting(): Promise<void> {
  if (isMockEnabled() || !getToken()) {
    return
  }
  if (inflight) return
  inflight = true
  try {
    const current = await workApi.fetchCurrentWork()
    const orderId = current?.status === 1 && current.trajectoryInfoId?.startsWith('WO-')
      ? current.trajectoryInfoId
      : ''
    if (!orderId) {
      // 没有进行中作业：如果之前绑过单号，停掉并解绑
      if (boundOrderId) {
        stopLiveReporting()
        boundOrderId = ''
      }
      return
    }
    if (boundOrderId === orderId) {
      // 同一单已经在跑（startLiveReporting 本身也幂等，这里省掉一次边界查询）
      return
    }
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
    startLiveReporting(orderId, {
      boundary,
      widthMetres: current.width
    })
    boundOrderId = orderId
  } catch {
    // 网络抖动时保持现状：下一次 onShow/回到首页会再尝试
  } finally {
    inflight = false
  }
}

/** 结束作业 / 退出登录 / 切换演示模式时调用：停止并解绑 */
export function stopLiveSession(): void {
  stopLiveReporting()
  boundOrderId = ''
}
