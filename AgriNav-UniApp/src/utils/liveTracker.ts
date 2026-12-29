import { reactive } from 'vue'
import { reportLivePoints } from '@/api/work'
import { getLiveSource } from '@/config'
import { planSerpentineRoute, type LatLngPoint } from '@/utils/routePlan'

/**
 * 作业中实时定位上报。
 *
 * 手机端在「作业中」按固定间隔取定位并批量推给平台
 * （POST /trajectory/live/report），平台监控页据此显示机手当前位置与在线状态。
 * 与车载终端（jtt808 网关）互不冲突：两条链路最终写入同一张 effective_point_buffer，
 * 归档核算、轨迹回放、面积预估都复用同一套逻辑。
 *
 * 失败不丢点：点先进本地队列，下一个周期重试；队列上限 300 点，超出丢弃最旧的。
 */
export const liveReporter = reactive({
  /** 当前正在上报的作业单号，空表示未上报 */
  orderId: '',
  running: false,
  /** 平台已确认入库的点数 */
  acceptedPoints: 0,
  /** 本地待上传点数 */
  pendingPoints: 0,
  /** 最近一次上报失败原因，成功后清空 */
  lastError: '',
  /** 最近一次成功上报时间（毫秒） */
  lastSentAt: 0,
  /** 因落在地块外被平台丢弃的点数 */
  outOfPlotPoints: 0
})

/** 取定位间隔：5 秒一个点，平台把 20 秒无点判为离线 */
const SAMPLE_INTERVAL_MS = 5000
/** 攒够多少点发一次：1 = 采到立刻发，平台的 5 秒实时面板才不会滞后 10 秒以上 */
const FLUSH_SIZE = 1
/** 单次最多上报点数，与后端 MAX_REPORT_POINTS 对齐 */
const MAX_BATCH = 100
/** 本地队列上限（允许后台切换后一次补齐较长时间的路线点） */
const MAX_QUEUE = 2000
/** 路线模式的默认行进速度（米/秒）：18 km/h，仍压在 20 km/h 超速阈值下，演示时看得出机车在走 */
const ROUTE_SPEED_MPS = 5

type Point = { longitude: number; latitude: number; time: number }

let sampleTimer: ReturnType<typeof setInterval> | null = null
let flushTimer: ReturnType<typeof setInterval> | null = null
let queue: Point[] = []
let flushing = false
let sampling = false
/** 路线模式：预生成的作业点序列与当前下标；为空表示走设备定位 */
let route: LatLngPoint[] = []
let routeCursor = 0
/** 上一个路线采样点的时间戳，用于后台节流后补点 */
let lastStamp = 0
/** 单次最多补多少点：浏览器后台标签会被节流（甚至暂停），切回时按实际间隔补齐，
    2 小时以内都能补全（1440 = 2h / 5s）；超过 2 小时的部分不再补，避免一次灌入过多历史点。 */
const MAX_CATCHUP_STEPS = 1440
/**
 * 路线模式下判定「异常跨步」的阈值（米）。
 * 蛇形路径相邻两行之间，行尾到下一行行首的距离可能是几十米（斜边地块实测 86m），
 * 不能按采样间距的 3 倍（75m）一刀切，否则会一直把正常换行当成跨步而卡在第二个点不动。
 */
let routeJumpLimit = 0
/** 根据已生成路线里的最大相邻点间距计算阈值 */
function computeRouteJumpLimit(stepMetres: number): number {
  let maxGap = 0
  for (let i = 1; i < route.length; i += 1) {
    const d = metresBetween(route[i - 1], route[i])
    if (d > maxGap) maxGap = d
  }
  return Math.max(stepMetres * 3, maxGap * 1.5)
}
/**
 * 上一次推出去的坐标与单号。
 * H5 端页面来回切换会重建上报器，如果每次都从路径第一个点重新出发，
 * 平台看到的轨迹会从地里瞬移回起点（表现为一条 150m 的假超速），
 * 所以重开时按最后坐标就近接上，并在推进时挡住异常大跨步。
 */
let lastPushed: { longitude: number; latitude: number } | null = null
let lastOrderId = ''

/** 刷新页面后内存变量会丢，用本地缓存记住「这台机器走到哪了」，重开后接着走而不是回到起点 */
const CURSOR_KEY = 'app.liveCursor'
function saveCursor(orderId: string, point: { longitude: number; latitude: number }) {
  // #ifdef H5
  try {
    if (orderId && typeof uni !== 'undefined') {
      uni.setStorageSync(CURSOR_KEY, { orderId, longitude: point.longitude, latitude: point.latitude })
    }
  } catch (e) { /* 缓存失败不影响上报 */ }
  // #endif
}
function loadCursor(orderId: string): { longitude: number; latitude: number } | null {
  // #ifdef H5
  try {
    if (typeof uni === 'undefined') return null
    const saved = uni.getStorageSync(CURSOR_KEY) as any
    if (saved && saved.orderId === orderId && Number.isFinite(saved.longitude) && Number.isFinite(saved.latitude)) {
      return { longitude: Number(saved.longitude), latitude: Number(saved.latitude) }
    }
  } catch (e) { /* ignore */ }
  // #endif
  return null
}

const M_PER_DEG_LAT = 110540
function metresBetween(a: { longitude: number; latitude: number }, b: { longitude: number; latitude: number }) {
  const kx = 111320 * Math.cos((a.latitude * Math.PI) / 180)
  return Math.hypot((b.longitude - a.longitude) * kx, (b.latitude - a.latitude) * M_PER_DEG_LAT)
}

function pushPoint(point: Point) {
  queue.push(point)
  if (queue.length > MAX_QUEUE) queue = queue.slice(queue.length - MAX_QUEUE)
  liveReporter.pendingPoints = queue.length
  lastPushed = { longitude: point.longitude, latitude: point.latitude }
  saveCursor(liveReporter.orderId, lastPushed)
}

function sampleOnce() {
  if (sampling) return
  // 路线模式：按预生成作业点依次推进，点时间取当前时间戳，与设备采集同格式
  if (route.length) {
    // 浏览器后台标签会把定时器压到 1 分钟一次，切回来时必须补点：
    // 按「距上一点过去了几个采样周期」一次推进同样数量的点（时间戳按间隔回填），
    // 否则演示时切到后台再切回来，大屏上会看到数据长时间停住。
    const now = Date.now()
    const elapsed = lastStamp ? now - lastStamp : SAMPLE_INTERVAL_MS
    const steps = Math.min(MAX_CATCHUP_STEPS, Math.max(1, Math.round(elapsed / SAMPLE_INTERVAL_MS)))
    for (let i = steps; i >= 1; i -= 1) {
      if (routeCursor >= route.length) {
        // 走完一遍后原路折返（不跳回起点）：轨迹连续、不产生跳点，覆盖面积也不再增加
        route = route.slice().reverse()
        routeCursor = 1
      }
      const next = route[routeCursor++]
      // 跨步太大说明路径/游标被重置过：就近重新接上（按路线自身最大间距判定，换行不算异常）
      const stepMetres = ROUTE_SPEED_MPS * (SAMPLE_INTERVAL_MS / 1000)
      const jumpLimit = routeJumpLimit || stepMetres * 3
      if (lastPushed && metresBetween(lastPushed, next) > jumpLimit) {
        let best = routeCursor
        let bestD = Infinity
        for (let k = 0; k < route.length; k += 1) {
          const d = metresBetween(lastPushed, route[k])
          if (d < bestD) {
            bestD = d
            best = k
          }
        }
        routeCursor = Math.min(route.length - 1, best + 1)
        // 记录游标为「最近点」，下一拍从相邻点继续；不能只 continue，
        // 否则每一拍都算出同一跨步，永远卡住不再推点
        lastPushed = { longitude: route[best].longitude, latitude: route[best].latitude }
        continue
      }
      pushPoint({
        longitude: next.longitude,
        latitude: next.latitude,
        time: now - (i - 1) * SAMPLE_INTERVAL_MS
      })
    }
    lastStamp = now
    if (queue.length) void flush()
    return
  }
  sampling = true
  uni.getLocation({
    // 后端与地块边界都用 WGS84；H5 端浏览器只能拿 GCJ02，仅供演示，正式以 App 端为准
    type: 'wgs84',
    isHighAccuracy: true,
    highAccuracyExpireTime: 4000,
    success: (res: any) => {
      const longitude = Number(res?.longitude)
      const latitude = Number(res?.latitude)
      sampling = false
      if (!Number.isFinite(longitude) || !Number.isFinite(latitude)) return
      // 设备时间用手机当前时间；后端会按作业开始时间与服务器时间双重校验
      pushPoint({ longitude, latitude, time: Date.now() })
    },
    fail: (err: any) => {
      sampling = false
      liveReporter.lastError = err?.errMsg ? `定位失败：${err.errMsg}` : '定位失败'
    }
  })
}

async function flush() {
  if (flushing || !liveReporter.orderId || !queue.length) return
  flushing = true
  try {
    // 一次把队列发完：后台补点后可能有几百个点，单次只能发 100 个，
    // 只发一批会让页面长时间显示「待上传」且结束作业时容易漏点。
    while (liveReporter.orderId && queue.length) {
      const batch = queue.slice(0, MAX_BATCH)
      const result = await reportLivePoints(liveReporter.orderId, batch)
      // 只删除本次真正提交的那批点，期间新采的点保留
      queue = queue.slice(batch.length)
      liveReporter.pendingPoints = queue.length
      liveReporter.acceptedPoints += Number(result?.accepted ?? 0)
      liveReporter.outOfPlotPoints += Number(result?.outOfPlot ?? 0)
      liveReporter.lastError = ''
      liveReporter.lastSentAt = Date.now()
    }
  } catch (error: any) {
    const message = error?.message || '上报失败'
    liveReporter.lastError = message
    // 作业已结束/不存在：后端明确拒绝，停止上报并丢弃无法接收的点，避免队列越积越多
    if (/作业已结束|不能再上报实时定位|作业单不存在/.test(message)) {
      queue = []
      liveReporter.pendingPoints = 0
      stopLiveReporting()
    }
  } finally {
    flushing = false
  }
}

export interface LiveStartOptions {
  /** 地块边界（WGS84）：提供后可在「路线」来源下生成贴地作业路径 */
  boundary?: LatLngPoint[]
  /** 作业幅宽（米，与作业单 order.width 同单位），决定行距 */
  widthMetres?: number
}

/** 开始上报：重复调用同一单号不会重复起定时器 */
export function startLiveReporting(orderId: string, options: LiveStartOptions = {}) {
  if (!orderId) return
  if (liveReporter.running && liveReporter.orderId === orderId) return
  stopLiveReporting()
  // 来源选择：设备定位（默认）或地块内作业路径
  const source = getLiveSource()
  route = []
  routeCursor = 0
  if (source === 'route') {
    // 注意单位：作业单 order.width 是「米」（api/work.ts 已把后端厘米除以 100），这里不再换算
    const widthMetres = options.widthMetres && options.widthMetres > 0 ? options.widthMetres : 6
    route = planSerpentineRoute(options.boundary || [], {
      widthMetres,
      stepMetres: ROUTE_SPEED_MPS * (SAMPLE_INTERVAL_MS / 1000)
    })
    if (!route.length) {
      liveReporter.lastError = '该任务缺少地块边界，已改用设备定位上报'
      routeJumpLimit = 0
    } else {
      routeJumpLimit = computeRouteJumpLimit(ROUTE_SPEED_MPS * (SAMPLE_INTERVAL_MS / 1000))
    }
    if (route.length && (lastPushed || loadCursor(orderId))) {
      // 同一单重开（页面切换 / 刷新重建上报器）：按最后坐标就近接上，别从第一个点重新出发
      const resumeAt = lastPushed || loadCursor(orderId)!
      let best = 0
      let bestD = Infinity
      for (let i = 0; i < route.length; i += 1) {
        const d = metresBetween(resumeAt, route[i])
        if (d < bestD) {
          bestD = d
          best = i
        }
      }
      routeCursor = Math.min(route.length - 1, best + 1)
      lastPushed = resumeAt
    }
  }
  liveReporter.orderId = orderId
  liveReporter.running = true
  lastOrderId = orderId
  // 续跑时不要立刻补点：上一单最后一点可能才过了 1～2 秒，
  // 这时再推一个 25m 外的点会被判成 30km/h 的假超速；等一个采样周期再走。
  const resumed = route.length > 1 && routeCursor > 0
  lastStamp = resumed ? Date.now() : 0
  if (!resumed) sampleOnce()
  sampleTimer = setInterval(sampleOnce, SAMPLE_INTERVAL_MS)
  flushTimer = setInterval(() => {
    if (queue.length >= FLUSH_SIZE || queue.length >= MAX_BATCH) void flush()
  }, SAMPLE_INTERVAL_MS)
  // 切回前台立即补点：后台标签的定时器会被浏览器压到每分钟一次
  // #ifdef H5
  if (typeof document !== 'undefined') {
    document.addEventListener('visibilitychange', onVisible)
  }
  // #endif
}

function onVisible() {
  if (typeof document === 'undefined' || document.visibilityState !== 'visible') return
  if (liveReporter.running) sampleOnce()
}

/** 停止上报（作业结束、单号变化或退出真实模式时调用），保留统计值供页面展示 */
export function stopLiveReporting() {
  if (sampleTimer) clearInterval(sampleTimer)
  if (flushTimer) clearInterval(flushTimer)
  sampleTimer = null
  flushTimer = null
  route = []
  routeCursor = 0
  routeJumpLimit = 0
  lastStamp = 0
  // #ifdef H5
  if (typeof document !== 'undefined') {
    document.removeEventListener('visibilitychange', onVisible)
  }
  // #endif
  // 停止前把剩余点尽力发一次，失败就留在队列里等下次开工
  if (liveReporter.orderId && queue.length) void flush()
  liveReporter.running = false
  liveReporter.orderId = ''
}

/** 页面展示用的一句话状态 */
export function liveReporterText(): string {
  if (!liveReporter.running) return '未上报'
  if (liveReporter.lastError) return liveReporter.lastError
  if (!liveReporter.acceptedPoints) return '等待首次定位'
  return `上传中 · 已推 ${liveReporter.acceptedPoints} 点`
}
