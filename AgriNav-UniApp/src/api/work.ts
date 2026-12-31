import type { AjaxResult, Task, WorkOrder, WorkStatus } from '@/types'
import { isMockEnabled } from '@/config'
import request from './request'
import * as mockWork from '@/mock/work'
import type { TrackPoint } from '@/mock/trajectory'
import { fetchPricingUnits } from './task'

export type WorkStats = mockWork.WorkStats

/**
 * 后端没有「开始作业 / 结束作业」的独立 REST 接口，能力封装在智能体工具里
 * （start_work / end_work → WorkOrderService）。
 * 这里改走同一套后端链路：GET /llm/route 生成待确认令牌 → GET /llm/tool/confirm 执行，
 * 因此普通作业页的开工/完工按钮在真实模式下也能用。
 */
export const WORK_SESSION_SUPPORTED_IN_REAL = true
const REAL_UNSUPPORTED = '该任务缺少地块或作业类型，无法开工，请在作业助手中说明后再试'

/** 作业单接口返回的 workType 是简称（work 表 4001-4006），这里换算成计价编码 */
const WORK_NAME_TO_PRICING: Record<string, number> = {
  耕地: 4001,
  旋耕: 4002,
  播种: 4003,
  植保: 4004,
  收割: 4005,
  秸秆还田: 4006
}

function pricingCodeOf(raw: string): number {
  const text = String(raw || '').trim()
  if (!text) return 0
  const numeric = Number(text)
  if (Number.isFinite(numeric) && numeric > 0) {
    // 2001-2008 是农活类型表，对应计价类型 4001-4006 的同类业务
    return numeric >= 2001 && numeric <= 2008 ? numeric - 2000 + 4000 : numeric
  }
  return WORK_NAME_TO_PRICING[text] || 0
}

/* =========================== 公共辅助 =========================== */

function asRows<T = any>(res: any): T[] {
  if (!res) return []
  if (Array.isArray(res.data)) return res.data
  if (Array.isArray(res.rows)) return res.rows
  if (Array.isArray(res.data?.records)) return res.data.records
  return []
}

// 只核对当前机手的已结束作业，不触发历史列表中的逐单核算请求。
export async function taskHasCompletedOrder(task: Task, orderId: string): Promise<boolean> {
  if (task.status !== 'done' || !task.farmWorkId || !orderId || isMockEnabled()) return false
  const pageSize = 20
  for (let pageNum = 1; ; pageNum++) {
    const result = await request<AjaxResult>({
      url: '/effectiveTrajectory', method: 'POST', raw: true,
      query: { pageNum, pageSize }, data: {}
    })
    const rows = asRows(result)
    const order = rows.find(row => row.trajectoryInfoId === orderId)
    if (order) {
      return !!order.endTime && String(order.farmWorkId) === String(task.farmWorkId)
        && String(order.plotId) === String(task.plot.plotId)
    }
    if (!rows.length || pageNum * pageSize >= Number(result.total || 0)) return false
  }
}

function parseTime(value: unknown): number {
  if (!value) return 0
  return new Date(String(value).replace(' ', 'T')).getTime() || 0
}

/**
 * 后端时间统一转成本地展示时间。
 * WorkOrderService 用 Asia/Shanghai 生成 LocalDateTime，序列化后不带时区标记，
 * 因此无时区字符串必须按 +08:00 解析，不能按 UTC（否则开始时间会落到未来 8 小时）。
 * 已带 Z / ±HH:mm 的时间则尊重原时区。
 */
function fmtTime(value: unknown): string {
  if (!value) return ''
  const raw = String(value).trim()
  if (!raw) return ''

  const hasZone = /[zZ]$|[+-]\d{2}:?\d{2}$/.test(raw)
  const normalized = raw.replace(' ', 'T').replace(/(\.\d{3})\d+/, '$1')
  const date = new Date(hasZone ? normalized : `${normalized}+08:00`)

  if (isNaN(date.getTime())) return raw.replace('T', ' ').slice(0, 19)

  const p = (n: number) => String(n).padStart(2, '0')
  return (
    `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())} ` +
    `${p(date.getHours())}:${p(date.getMinutes())}:${p(date.getSeconds())}`
  )
}

// trajectory_info.status 的真实语义是「0 进行中 / 1 已结束」，不是 App 的 0..3。
// 1 不能直接当成「作业中」，必须结合 endTime / area 再判断是「待核算」还是「已完成」。
function mapRealStatus(status: unknown, endedStatus: WorkStatus = 2): WorkStatus {
  if (status === 3 || status === '3' || status === 'finished') return 3
  if (status === 2 || status === '2') return 2
  if (status === 1 || status === '1' || status === 'working') return endedStatus
  if (status === 0 || status === '0') return 1
  return 0
}

/* =========================== 字典回填 =========================== */

/**
 * 作业类型字典：GET /fieldWork/list
 * 返回 data: [{ id: 4001, workName: "耕地", ... }]
 */
let _workTypeCache: Record<string, string> | null = null
async function resolveWorkTypeNames(): Promise<Record<string, string>> {
  if (_workTypeCache) return _workTypeCache
  try {
    const res = await request<AjaxResult>({ url: '/fieldWork/list', method: 'GET' })
    const map: Record<string, string> = {}
    for (const w of asRows(res)) {
      if (w.id !== undefined && w.workName) map[String(w.id)] = String(w.workName)
    }
    _workTypeCache = map
    return map
  } catch {
    _workTypeCache = {}
    return {}
  }
}

/**
 * 地块名回填：先批量 /landPlot，不够的再逐个查 /landPlot/{id}
 * 实测 /landPlot 返回所有登录用户有权限的地块（current=1 仅本人创建）。
 */
async function resolvePlotNames(
  plotIds: Array<number | string>
): Promise<Record<string, { plotName: string; address: string }>> {
  if (!plotIds.length) return {}
  const result: Record<string, { plotName: string; address: string }> = {}
  const uniqueIds = Array.from(new Set(plotIds.map((id) => String(id))))

  // 先拉全量（current=0 可看到有权限的全部），再用 id 回填
  try {
    const res = await request<AjaxResult>({ url: '/landPlot', method: 'GET', query: { size: 500 } })
    for (const p of asRows(res)) {
      const key = String(p.id ?? p.plotId ?? '')
      result[key] = {
        plotName: p.landName || '未命名地块',
        address: p.address || ''
      }
    }
  } catch {
    // 忽略，再逐个补
  }

  const missingIds = uniqueIds.filter((id) => !result[id])
  if (missingIds.length <= 15) {
    for (const id of missingIds) {
      try {
        const res = await request<AjaxResult>({ url: `/landPlot/${id}`, method: 'GET' })
        const data = ((res.data || {}) as any) || {}
        result[id] = {
          plotName: data.landName || '未命名地块',
          address: data.address || ''
        }
      } catch {
        result[id] = { plotName: '--', address: '--' }
      }
    }
  } else {
    for (const id of missingIds) {
      result[id] = { plotName: '--', address: '--' }
    }
  }
  return result
}

/* =========================== 轨迹回放 / 面积核算 =========================== */

/**
 * 轨迹回放：GET /trajectory/playback
 * type=ORIGINAL 原始点 / EFFECTIVE 已归档有效轨迹
 * 返回 data.Result：{ type, tracks: [{ trajectoryId, plotId, segments: [[Point]], pointCount }], ... }
 */
export async function fetchTrajectoryPlayback(
  trajectoryId: string,
  type: 'ORIGINAL' | 'EFFECTIVE' = 'EFFECTIVE'
): Promise<{
  points: Array<{ latitude: number; longitude: number; timestamp: number }>
  pointCount: number
  startTime: string
  endTime: string
  plotId: string | number
}> {
  const res = await request<any>({
    url: '/trajectory/playback',
    method: 'GET',
    query: { type, trajectoryId },
    raw: true,
    timeout: 30000
  })
  const data = res.data || {}
  const tracks: any[] = data.tracks || []
  const allRawPoints: any[] = []
  for (const track of tracks) {
    const segments: any[] = Array.isArray(track.segments) ? track.segments : []
    for (const seg of segments) {
      if (Array.isArray(seg)) allRawPoints.push(...seg)
    }
  }
  const points = allRawPoints.map((p, idx) => ({
    latitude: Number(p.latitude ?? p.lat ?? p.y ?? 0),
    longitude: Number(p.longitude ?? p.lng ?? p.x ?? 0),
    timestamp: parseTime(p.time) || Date.now() + idx
  }))
  return {
    points,
    pointCount: Number(data.pointCount ?? allRawPoints.length),
    startTime: fmtTime(data.startTime),
    endTime: fmtTime(data.endTime),
    plotId: tracks[0]?.plotId != null ? String(tracks[0].plotId) : ''
  }
}

export interface LiveWorkTrack {
  points: TrackPoint[]
  truncated: boolean
  /** 后端按当前轨迹实时试算的核算面积（亩） */
  areaMu?: number
}

export async function fetchLiveWorkTrack(trajectoryId: string): Promise<LiveWorkTrack> {
  const response = await request<AjaxResult<LiveWorkTrack>>({
    url: '/trajectory/accounting/live',
    query: { trajectoryId },
    timeout: 8000
  })
  if (!response.data || Array.isArray(response.data)) throw new Error('服务端未返回作业轨迹')
  return response.data
}

/** 作业中实时定位上报：POST /trajectory/live/report（批量，最多 100 点/次） */
export async function reportLivePoints(
  trajectoryId: string,
  points: Array<{ longitude: number; latitude: number; time: number }>
): Promise<{ accepted: number; rejected: number; outOfPlot: number; boundaryVerified: boolean }> {
  if (isMockEnabled()) {
    return { accepted: points.length, rejected: 0, outOfPlot: 0, boundaryVerified: true }
  }
  const res = await request<any>({
    url: '/trajectory/live/report',
    method: 'POST',
    data: { trajectoryId, points },
    timeout: 12000
  })
  return {
    accepted: Number(res?.data?.accepted ?? 0),
    rejected: Number(res?.data?.rejected ?? 0),
    outOfPlot: Number(res?.data?.outOfPlot ?? 0),
    boundaryVerified: res?.data?.boundaryVerified !== false
  }
}

/**
 * 面积核算（只读重算）：GET /trajectory/accounting?trajectoryId=WO-xxx
 * 返回 Result：{ trajectoryId, widthCm, calculation: CoverageBreakdown, recordedAreaMu, ... }
 * CoverageBreakdown 字段：travelLengthMetres / grossAreaSquareMetres / uniqueAreaSquareMetres /
 *   inBoundaryAreaSquareMetres / overlapDeductionSquareMetres / outsideDeductionSquareMetres /
 *   exclusionDeductionSquareMetres / effectiveAreaSquareMetres / effectiveAreaMu
 *
 * 额外：recordedAreaMu（归档面积，BigDecimal），differenceFromRecordedAreaMu（重算与归档差）
 */
export async function fetchTrajectoryAccounting(
  trajectoryId: string
): Promise<{
  areaMu: number
  widthCm: number
  travelLengthMetres: number
  recordedAreaMu: number
  differenceMu: number
  warnings: string[]
}> {
  const res = await request<any>({
    url: '/trajectory/accounting',
    method: 'GET',
    query: { trajectoryId },
    raw: true,
    timeout: 30000
  })
  const data = res.data || {}
  const calc = data.calculation || {}
  return {
    areaMu: Number(calc.effectiveAreaMu ?? 0),
    widthCm: Number(data.widthCm ?? 0),
    travelLengthMetres: Number(calc.travelLengthMetres ?? 0),
    recordedAreaMu: Number(data.recordedAreaMu ?? 0),
    differenceMu: Number(data.differenceFromRecordedAreaMu ?? 0),
    warnings: Array.isArray(data.warnings) ? data.warnings : []
  }
}

/* =========================== 作业单主接口 =========================== */

type PlotNameMap = Record<string, { plotName: string; address: string }>

/** 把后端 trajectory_info 行转成前端 WorkOrder */
function mapTrajectoryRow(
  r: any,
  plotMap: PlotNameMap,
  workTypeMap: Record<string, string>
): WorkOrder {
  const points = Array.isArray(r.points) ? r.points : []
  const plotIdKey = String(r.plotId ?? '')
  const plotInfo = plotMap[plotIdKey] || { plotName: '--', address: r.location || '--' }
  const workTypeCode = String(r.workType ?? '').trim()
  const workTypeName = workTypeMap[workTypeCode] || workTypeCode || '--'

  // 后端 trajectory_info.status：0=进行中 1=已完成；有结束时间但面积未回填时仍是待核算
  const fallbackStatus = !r.endTime ? 1 : r.area == null ? 2 : 3
  const status = mapRealStatus(r.status ?? fallbackStatus, fallbackStatus)

  return {
    trajectoryInfoId: String(r.trajectoryInfoId ?? ''),
    taskId: String(r.farmWorkId ?? ''), // 农活 ID，用于从任务详情直达作业单
    plotId: String(r.plotId ?? ''),
    plotName: plotInfo.plotName,
    address: plotInfo.address,
    workType: workTypeCode,
    workTypeName,
    phoneNumber: r.phoneNumber || '',
    status,
    paused: r.paused === true || r.paused === 'true' || Number(r.paused) === 1,
    pausedAt: fmtTime(r.pausedAt),
    pausedSeconds: Number(r.pausedSeconds ?? 0) || 0,
    startTime: fmtTime(r.startTime),
    endTime: fmtTime(r.endTime),
    area: Number(r.area ?? 0),
    reportedArea: r.reportedArea != null ? Number(r.reportedArea) : undefined,
    width: r.width ? Number((Number(r.width) / 100).toFixed(2)) : 0, // 后端为厘米，前端展示米
    totalPoints: points.length,
    pendingPoints: 0,
    trajectory: points.map((p: any, idx: number) => ({
      latitude: Number(p.latitude ?? p.lat ?? p.y ?? 0),
      longitude: Number(p.longitude ?? p.lng ?? p.x ?? 0),
      timestamp: parseTime(p.time ?? p.timeStamp) || Date.now() + idx
    }))
  }
}

/**
 * 当前进行中作业单：
 * 后端没有「查询进行中作业」的独立 REST，这里从 POST /effectiveTrajectory 的第一页里
 * 找 status=0 / 没有结束时间的记录（trajectory_info 里进行中的单也会有记录）。
 */
export async function fetchCurrentWork(strict = false): Promise<WorkOrder | null> {
  if (isMockEnabled()) return mockWork.fetchCurrentWork()

  try {
    const res = await request<AjaxResult>({
      url: '/effectiveTrajectory',
      method: 'POST',
      query: { pageNum: 1, pageSize: 20 },
      data: {}
    })
    const rows: any[] = asRows(res)
    if (!rows.length) return null

    const hasNoEnd = (r: any) => {
      const end = fmtTime(r.endTime)
      return !end || end.startsWith('1970') || end.startsWith('0000')
    }
    const active =
      rows.find((r) => r.status !== null && r.status !== undefined && Number(r.status) === 0) ||
      rows.find((r) => hasNoEnd(r) && mapRealStatus(r.status) !== 3)
    if (!active) return null

    const plotId = String(active.plotId ?? '')
    const [plotMap, workTypeMap] = await Promise.all([
      plotId ? resolvePlotNames([plotId]) : Promise.resolve({} as PlotNameMap),
      resolveWorkTypeNames()
    ])
    return mapTrajectoryRow(active, plotMap, workTypeMap)
  } catch (e) {
    // strict 模式：网络/接口失败要抛出来，让上报兜底不要把「查询失败」当成「没有作业」而停掉上报
    if (strict) throw e
    // 查询失败不影响页面其它数据，当作没有进行中作业
    return null
  }
}

/**
 * 历史作业单：POST /effectiveTrajectory
 * 后端 Trajectory VO 字段：
 *   trajectoryInfoId / phoneNumber / workType(编码) / width / plotId / area /
 *   startTime / endTime / points / location(crop location)
 * 缺失 plotName、workTypeName、address——这里批量回填。
 */
export async function fetchWorkHistory(): Promise<WorkOrder[]> {
  if (isMockEnabled()) return mockWork.fetchWorkHistory()

  const res = await request<AjaxResult>({
    url: '/effectiveTrajectory',
    method: 'POST',
    query: { pageNum: 1, pageSize: 50 },
    data: {}
  })
  const rows: any[] = asRows(res)
  if (!rows.length) return []

  // 收集 plotId / workTypeId
  const plotIds: string[] = rows
    .map((r) => (r.plotId != null ? String(r.plotId) : ''))
    .filter((id) => !!id)
  const workTypeIds = rows
    .map((r) => String(r.workType ?? '').trim())
    .filter(Boolean)
    .map((t) => String(t))

  const [plotMap, workTypeMap] = await Promise.all([
    resolvePlotNames(plotIds),
    resolveWorkTypeNames(),
    // 额外兜底：如果 workTypeIds 是纯数字，resolveWorkTypeNames 已经返回了 name，
    // 但原始后端 workType 字段存的就是数字编码
    Promise.resolve({} as Record<string, string>)
  ])

  // workTypeMap key 统一为字符串
  const finalWorkTypeMap = workTypeMap

  const items = rows.map((r) => mapTrajectoryRow(r, plotMap, finalWorkTypeMap))
  // 与作业单详情同一口径：已完成单改用归档核算面积（recordedAreaMu/areaMu），
  // trajectory_info.area 是上报的原始面积，和核算结果可能有差异
  await Promise.all(
    items.map(async (item) => {
      if (item.status !== 3) return
      try {
        const acc = await fetchTrajectoryAccounting(item.trajectoryInfoId)
        const mu = acc.recordedAreaMu || acc.areaMu
        if (mu > 0) item.area = mu
      } catch {
        // 归档尚未完成时保持原始面积
      }
    })
  )
  // 作业金额 = 核算面积 × 该作业类型单价（真实单价来自 /pricingRule/list）
  const units = await fetchPricingUnits().catch(() => ({} as Record<number, number>))
  items.forEach((item) => {
    const unitPrice = units[pricingCodeOf(item.workType)] || 0
    if (item.area && unitPrice > 0) {
      item.amount = Number((item.area * unitPrice).toFixed(2))
    }
  })
  return items.sort((a, b) => {
    const ta = a.startTime ? new Date(a.startTime).getTime() : 0
    const tb = b.startTime ? new Date(b.startTime).getTime() : 0
    return tb - ta
  })
}

/**
 * 作业单详情（真实模式）：
 *   1. 轨迹回放 EFFECTIVE → 轨迹点 + 起止时间
 *   2. 面积核算 → 面积 + 幅宽 + 轨迹总长
 *   3. 批量回填 plotName / workTypeName / address
 *
 * 后端无独立查询 trajectory_info 的 REST（仅有 /trajectoryInfo POST 上传 / GET create 生成），
 * 因此详情数据完全由 playback + accounting 两条链路组装。
 */
function isPendingAccounting(error: unknown): boolean {
  const message = error instanceof Error ? error.message : String(error || '')
  return message.includes('尚无可核算') || message.includes('尚无已保存的有效轨迹')
}

export async function fetchWorkDetail(
  trajectoryInfoId: string,
  statusHint?: WorkStatus
): Promise<WorkOrder> {
  if (isMockEnabled()) return mockWork.fetchWorkDetail(trajectoryInfoId)

  // 回放失败直接抛错，不能把网络/权限异常伪装成 0 点、0 亩
  const [playback, orderResult] = await Promise.all([
    fetchTrajectoryPlayback(trajectoryInfoId, 'EFFECTIVE'),
    request<AjaxResult>({
      url: '/effectiveTrajectory',
      method: 'POST',
      raw: true,
      query: { pageNum: 1, pageSize: 50 },
      data: {}
    }).catch(() => null)
  ])
  const orderRow = orderResult
    ? asRows(orderResult).find((r) => String(r.trajectoryInfoId || '') === trajectoryInfoId)
    : undefined

  let accounting: Awaited<ReturnType<typeof fetchTrajectoryAccounting>> | null = null
  try {
    accounting = await fetchTrajectoryAccounting(trajectoryInfoId)
  } catch (error) {
    // 归档尚未完成是正常业务状态；其它异常必须让页面显示失败原因
    if (!isPendingAccounting(error)) throw error
  }

  const plotId = playback.plotId || (orderRow?.plotId != null ? String(orderRow.plotId) : '')
  let plotName = '--'
  let address = String(orderRow?.location || '--')
  if (plotId) {
    const plotMap = await resolvePlotNames([plotId])
    const info = plotMap[String(plotId)]
    if (info) {
      plotName = info.plotName
      address = info.address
    }
  }

  const workTypeMap = await resolveWorkTypeNames()
  const workTypeCode = String(orderRow?.workType ?? '').trim()
  const workTypeName = workTypeMap[workTypeCode] || workTypeCode || '--'
  const status: WorkStatus = accounting
    ? 3
    : statusHint ?? (orderRow?.endTime ? 2 : orderRow ? 1 : 2)
  const startTime = fmtTime(orderRow?.startTime) || playback.startTime
  const endTime = orderRow
    ? fmtTime(orderRow.endTime)
    : status === 1
      ? ''
      : playback.endTime
  const buffered = !accounting && !playback.points.length && trajectoryInfoId.startsWith('WO-')
    ? await fetchLiveWorkTrack(trajectoryInfoId)
    : null
  const trajectory = buffered?.points ?? playback.points

  const area = accounting
    ? accounting.recordedAreaMu || accounting.areaMu
    : orderRow?.area == null
      ? undefined
      : Number(orderRow.area)
  // 作业金额 = 核算面积 × 该作业类型单价（/pricingRule/list 真实单价）
  let amount: number | undefined
  if (area != null && area > 0) {
    const units = await fetchPricingUnits().catch(() => ({} as Record<number, number>))
    const unitPrice = units[pricingCodeOf(workTypeCode)] || 0
    if (unitPrice > 0) amount = Number((area * unitPrice).toFixed(2))
  }

  return {
    trajectoryInfoId,
    taskId: '',
    plotId,
    plotName,
    address,
    workType: workTypeCode,
    workTypeName,
    phoneNumber: orderRow?.phoneNumber || '',
    status,
    startTime,
    endTime,
    area,
    amount,
    // 后端 width 单位：厘米；前端统一转米
    width: Number(
      (((accounting?.widthCm || Number(orderRow?.width || 0)) || 0) / 100).toFixed(2)
    ),
    totalPoints: buffered ? trajectory.length : playback.pointCount || trajectory.length,
    pendingPoints: 0,
    trajectory
  }
}

/* =========================== 开工 / 完工 / 结算 =========================== */

export interface StartWorkInput {
  farmWorkId?: string
  /** 任务/农活编号（可选，仅用于页面上下文） */
  taskId?: string
  plotId: string | number
  plotName?: string
  /** 作业类型编号 4001-4006 */
  workTypeId?: string
  workTypeName?: string
  /** 作业幅宽（厘米） */
  widthCm?: number
  /** 农户/终端上报的作业面积（亩，可选，用于和 GPS 实际面积核算差异率） */
  reportedAreaMu?: number
  /** 派单单价（元/亩）：作业单接口不返回价格，开工时把任务卡上的派单价带进来 */
  unitPrice?: number
}

function nowText(): string {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(
    d.getMinutes()
  )}:${p(d.getSeconds())}`
}

/**
 * 走智能体链路执行写操作：
 * 1. /llm/route 让后端识别并生成待确认令牌（NEED_CONFIRM）
 * 2. /llm/tool/confirm 凭令牌执行，返回 reply / receiptNo
 * 页面弹窗已做二次确认，这里直接提交后端确认令牌，不再重复弹窗。
 */
async function runAgentWrite(message: string): Promise<any> {
  const routed = await request<any>({
    url: '/llm/route',
    method: 'GET',
    query: { message, side: 'ag' },
    raw: true,
    timeout: 90000
  })
  const routeData = routed.data || {}
  if (routeData.status !== 'NEED_CONFIRM' || !routeData.confirmToken) {
    throw new Error(
      String(routeData.answer || '').trim() ||
        '助手未能生成开工/完工确认，请在「作业助手」里用自然语言操作'
    )
  }
  const confirmed = await request<any>({
    url: '/llm/tool/confirm',
    method: 'GET',
    query: { token: routeData.confirmToken },
    raw: true,
    timeout: 90000
  })
  return confirmed.data || {}
}

/** 从返回话术里取业务作业单号 WO-yyyyMMdd-XXXXXX */
function pickWorkOrderNo(text: string): string {
  const hit = String(text || '').match(/\bWO-\d{8}-[A-Za-z0-9]{6}\b/)
  return hit ? hit[0] : ''
}

/** 作业类型名称 → 后端编号（field_work 4001-4006），任务里没给编号时兜底推断 */
const WORK_TYPE_BY_NAME: Array<[RegExp, string]> = [
  [/秸秆|还田/, '4006'],
  [/收割|收获/, '4005'],
  [/植保|飞防|喷药|打药/, '4004'],
  [/播种|精量|直播/, '4003'],
  [/旋耕/, '4002'],
  [/耕地|翻耕|犁地/, '4001']
]

/**
 * 作业类型 → 标准编号 4001-4006。
 * 注意：任务列表里的 workTypeId 可能是旧编码（如 2002），不能直接透传给开工工具，
 * 只有落在 4001-4006 内才认为有效，否则按名称推断。
 */
function resolveWorkTypeId(input: StartWorkInput): string {
  const raw = String(input.workTypeId || '').trim()
  const num = Number(raw)
  if (Number.isInteger(num) && num >= 4001 && num <= 4006) return raw
  const name = String(input.workTypeName || '')
  for (const [pattern, id] of WORK_TYPE_BY_NAME) {
    if (pattern.test(name)) return id
  }
  return ''
}

/** 调 /llm/route，返回后端路由结果（可能 NEED_CONFIRM / NEED_PARAMS / REPLY） */
async function routeMessage(message: string, conversationId?: string): Promise<any> {
  const res = await request<any>({
    url: '/llm/route',
    method: 'GET',
    query: { message, side: 'ag', conversationId },
    raw: true,
    timeout: 90000
  })
  return res.data || {}
}

/** 凭确认令牌执行写操作 */
async function confirmByToken(token: string): Promise<any> {
  const res = await request<any>({
    url: '/llm/tool/confirm',
    method: 'GET',
    query: { token },
    raw: true,
    timeout: 90000
  })
  return res.data || {}
}

export async function startWork(
  taskIdOrInput: string | StartWorkInput
): Promise<WorkOrder> {
  const input: StartWorkInput =
    typeof taskIdOrInput === 'string' ? { taskId: taskIdOrInput, plotId: 0 } : taskIdOrInput

  if (isMockEnabled()) return mockWork.startWork(input.taskId || '', input)

  if (!input.plotId) {
    throw new Error(REAL_UNSUPPORTED)
  }
  const workTypeId = resolveWorkTypeId(input)
  const typeName = input.workTypeName && input.workTypeName !== '--' ? input.workTypeName : ''
  if (!workTypeId && !typeName) {
    throw new Error('该任务没有可识别的作业类型，请在作业助手中说明作业类型后再开工')
  }

  const widthPart = input.widthCm ? `，作业幅宽 ${input.widthCm} 厘米` : ''
  const areaPart =
    input.reportedAreaMu != null && Number(input.reportedAreaMu) > 0
      ? `，上报作业面积 ${Number(input.reportedAreaMu)} 亩`
      : ''
  // 优先用作业名称（后端提示词里已有 旋耕→4002 的映射），避免旧编码被当成参数
  const message = typeName
    ? `在地块编号 ${input.plotId} 开始${typeName}${widthPart}${areaPart}`
    : `在地块编号 ${input.plotId} 开始作业，作业类型编号 ${workTypeId}${widthPart}${areaPart}`

  let route
  if (input.farmWorkId) {
    const response = await request<any>({
      url: '/llm/work/start/prepare',
      method: 'POST',
      data: {
        farmWorkId: input.farmWorkId,
        widthCm: input.widthCm ?? 200,
        reportedAreaMu: input.reportedAreaMu
      }
    })
    route = response.data
  } else {
    route = await routeMessage(message)
  }
  if (!input.farmWorkId && (route.status !== 'NEED_CONFIRM' || !route.confirmToken)) {
    // 后端追问（参数不合规/需要确认）时，带同一会话再确认一次
    const conversationId = route.conversationId ? String(route.conversationId) : undefined
    const retryMessage = typeName
      ? `确认，就按${typeName}在地块 ${input.plotId} 开始作业${widthPart}${areaPart}`
      : `确认在地块 ${input.plotId} 开始作业，作业类型编号 ${workTypeId}${widthPart}${areaPart}`
    const retry = await routeMessage(retryMessage, conversationId)
    if (retry.status === 'NEED_CONFIRM' && retry.confirmToken) {
      route = retry
    } else {
      throw new Error(
        String(retry.answer || route.answer || '').trim() ||
          '开工未成功，请在「作业助手」里用自然语言说明地块和作业类型'
      )
    }
  }

  if (route?.status !== 'NEED_CONFIRM' || !route.confirmToken) {
    throw new Error(route?.answer || '开工未成功，请检查任务状态后重试')
  }
  if (areaPart && Number(route.confirmDetail?.reportedArea) !== input.reportedAreaMu) {
    throw new Error('开工确认未保留上报面积，请确认已连接新版后端后重试')
  }
  const data = await confirmByToken(String(route.confirmToken))
  const replyText = String(data.reply || '')
  const workOrderNo = pickWorkOrderNo(replyText)
  if (!workOrderNo) {
    throw new Error(replyText || '开工失败，未返回作业单号')
  }

  return {
    trajectoryInfoId: workOrderNo,
    taskId: input.taskId || '',
    plotId: input.plotId,
    plotName: input.plotName || '--',
    address: '',
    workType: workTypeId,
    workTypeName: input.workTypeName || '--',
    phoneNumber: '',
    status: 1,
    startTime: nowText(),
    reportedArea: input.reportedAreaMu != null ? Number(input.reportedAreaMu) : undefined,
    unitPrice: input.unitPrice && input.unitPrice > 0 ? Number(input.unitPrice) : undefined,
    width: input.widthCm ? Number((input.widthCm / 100).toFixed(2)) : 0,
    totalPoints: 0,
    pendingPoints: 0,
    trajectory: [],
    receiptNo: data.receiptNo || undefined
  }
}

/** 暂停作业：作业单保持进行中，停止上报与计时，可继续作业累加同一张单 */
export async function pauseWork(trajectoryInfoId: string): Promise<void> {
  if (!trajectoryInfoId) throw new Error('缺少作业单号，无法暂停')
  if (isMockEnabled()) return
  await request<AjaxResult>({
    url: `/trajectoryInfo/${encodeURIComponent(trajectoryInfoId)}/pause`,
    method: 'POST'
  })
}

/** 继续作业：扣减暂停时长后恢复计时与实时轨迹上报 */
export async function resumeWork(trajectoryInfoId: string): Promise<void> {
  if (!trajectoryInfoId) throw new Error('缺少作业单号，无法继续作业')
  if (isMockEnabled()) return
  await request<AjaxResult>({
    url: `/trajectoryInfo/${encodeURIComponent(trajectoryInfoId)}/resume`,
    method: 'POST'
  })
}

export async function finishWork(trajectoryInfoId: string): Promise<WorkOrder> {
  if (isMockEnabled()) return mockWork.finishWork(trajectoryInfoId)
  if (!trajectoryInfoId) throw new Error('缺少作业单号，无法完工')

  const data = await runAgentWrite(`结束作业单 ${trajectoryInfoId}`)

  // 后端已结束该单；再拉一次轨迹详情补全地块/面积等字段
  try {
    const detail = await fetchWorkDetail(trajectoryInfoId, 2)
    return {
      ...detail,
      status: 2, // 待核算
      endTime: detail.endTime || nowText(),
      receiptNo: data.receiptNo || detail.receiptNo
    }
  } catch {
    return {
      trajectoryInfoId,
      taskId: '',
      plotId: 0,
      plotName: '--',
      address: '--',
      workType: '',
      workTypeName: '--',
      phoneNumber: '',
      status: 2,
      startTime: '',
      endTime: nowText(),
      width: 0,
      totalPoints: 0,
      pendingPoints: 0,
      trajectory: [],
      receiptNo: data.receiptNo || undefined
    }
  }
}

export async function confirmSettlement(trajectoryInfoId: string): Promise<WorkOrder> {
  if (isMockEnabled()) return mockWork.confirmSettlement(trajectoryInfoId)
  // 真实模式下：作业结束后面积已由后台轨迹核算自动回填，
  // 结算列表由 SettlementController 提供（api/settlement.ts 已接好），
  // 无需前端再调 confirmSettlement。这里返回一条刷新后的轨迹回放数据即可。
  return fetchWorkDetail(trajectoryInfoId)
}

export async function syncPendingPoints(trajectoryInfoId: string): Promise<number> {
  if (isMockEnabled()) return mockWork.syncPendingPoints(trajectoryInfoId)
  // 真实模式下 GPS 定位由终端直接上报至服务器轨迹通道，不经过前端手动补传。
  // 这里返回 0 表示已同步（无可补传）。
  void trajectoryInfoId
  return 0
}

export async function fetchWorkStats(): Promise<mockWork.WorkStats> {
  if (isMockEnabled()) return mockWork.fetchWorkStats()
  // 后端暂缺"当日作业统计"接口，返回 0；概览页真实数据已由 fetchOverviewStats 从结算列表聚合。
  return { todayArea: 0, todayOrders: 0, monthArea: 0 }
}

/* =========================== 面积复核（机手异议） =========================== */

export interface WorkReviewInfo {
  reviewNo: string
  /** 0 待初核 / 1 初核通过 / 2 初核驳回 / 3 终审通过 / 4 终审驳回 */
  status: number
  claimedArea: number | null
  systemArea: number | null
  reason: string
  initialComment: string
  finalComment: string
  createTime: string
}

function emptyReview(raw: any): WorkReviewInfo {
  return {
    reviewNo: String(raw?.reviewNo ?? ''),
    status: Number(raw?.status ?? 0),
    claimedArea: raw?.claimedArea === null || raw?.claimedArea === undefined ? null : Number(raw.claimedArea),
    systemArea: raw?.systemArea === null || raw?.systemArea === undefined ? null : Number(raw.systemArea),
    reason: String(raw?.reason ?? ''),
    initialComment: String(raw?.initialComment ?? ''),
    finalComment: String(raw?.finalComment ?? ''),
    createTime: String(raw?.createTime ?? '')
  }
}

/** 查询某作业单的复核申请（取最新一条）；没有则返回 null */
export async function fetchWorkReview(trajectoryInfoId: string): Promise<WorkReviewInfo | null> {
  if (isMockEnabled() || !trajectoryInfoId) return null
  try {
    const res = await request<any>({
      url: '/reviewRequest/list',
      method: 'GET',
      query: { pageNum: 1, pageSize: 100 },
      timeout: 8000
    })
    const rows = asRows<any>(res)
    const hit = rows.find((r: any) => String(r.trajectoryInfoId ?? '') === String(trajectoryInfoId))
    return hit ? emptyReview(hit) : null
  } catch {
    return null
  }
}

/** 提交面积复核申请：POST /reviewRequest（机手只能为本人作业单提交） */
export async function submitWorkReview(
  trajectoryInfoId: string,
  claimedArea: number,
  reason: string
): Promise<void> {
  if (isMockEnabled()) {
    throw new Error('演示模式暂不支持提交面积复核，请切换真实后端')
  }
  await request<any>({
    url: '/reviewRequest',
    method: 'POST',
    data: { trajectoryInfoId, claimedArea, reason },
    timeout: 10000
  })
}

