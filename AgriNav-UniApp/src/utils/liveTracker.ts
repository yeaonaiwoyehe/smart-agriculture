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
/** 本地队列上限 */
const MAX_QUEUE = 300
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
/** 单次最多补多少点（后台标签最多压到 1 分钟一次，12 点足够覆盖） */
const MAX_CATCHUP_STEPS = 12

function pushPoint(point: Point) {
  queue.push(point)
  if (queue.length > MAX_QUEUE) queue = queue.slice(queue.length - MAX_QUEUE)
  liveReporter.pendingPoints = queue.length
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
  const batch = queue.slice(0, MAX_BATCH)
  try {
    const result = await reportLivePoints(liveReporter.orderId, batch)
    // 只删除本次真正提交的那批点，期间新采的点保留
    queue = queue.slice(batch.length)
    liveReporter.pendingPoints = queue.length
    liveReporter.acceptedPoints += Number(result?.accepted ?? 0)
    liveReporter.outOfPlotPoints += Number(result?.outOfPlot ?? 0)
    liveReporter.lastError = ''
    liveReporter.lastSentAt = Date.now()
  } catch (error: any) {
    liveReporter.lastError = error?.message || '上报失败'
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
    }
  }
  liveReporter.orderId = orderId
  liveReporter.running = true
  lastStamp = 0
  sampleOnce()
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
