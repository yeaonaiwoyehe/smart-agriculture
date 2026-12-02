import type { AjaxResult, WorkOrder, WorkStatus } from '@/types'
import { isMockEnabled } from '@/config'
import request from './request'
import * as mockWork from '@/mock/work'
import { NotSupportedError } from './task'

export type WorkStats = mockWork.WorkStats

/**
 * 后端暂未暴露"开始作业 / 结束作业"独立 REST 接口。
 * 开工/完工当前走 Agent 对话 → /llm/tool/confirm 确认链路，
 * 普通作业按钮暂不支持真实模式下的开工/完工。
 *
 * 轨迹查询、面积核算、历史列表、轨迹回放——这四条数据链路已全部接入真实后端。
 */
export const WORK_SESSION_SUPPORTED_IN_REAL = false
const REAL_UNSUPPORTED = '后端暂未提供开工/完工独立 REST 接口，需走 AI 助手确认流程'

/* =========================== 公共辅助 =========================== */

function asRows<T = any>(res: any): T[] {
  if (!res) return []
  if (Array.isArray(res.data)) return res.data
  if (Array.isArray(res.rows)) return res.rows
  if (Array.isArray(res.data?.records)) return res.data.records
  return []
}

function parseTime(value: unknown): number {
  if (!value) return 0
  return new Date(String(value).replace(' ', 'T')).getTime() || 0
}

function fmtTime(value: unknown): string {
  if (!value) return ''
  // LocalDateTime 序列化格式，原样返回即可，不再二次格式化
  return String(value).replace('T', ' ').slice(0, 19)
}

function mapRealStatus(status: unknown): WorkStatus {
  if (status === 3 || status === '3' || status === 'finished') return 3
  if (status === 2 || status === '2') return 2
  if (status === 1 || status === '1' || status === 'working') return 1
  // trajectory_info.status：0 进行中 / 1 已完成（业务层语义）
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
    endTime: fmtTime(data.endTime)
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
  try {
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
  } catch {
    return { areaMu: 0, widthCm: 0, travelLengthMetres: 0, recordedAreaMu: 0, differenceMu: 0, warnings: [] }
  }
}

/* =========================== 作业单主接口 =========================== */

/**
 * 当前进行中作业单：后端未暴露独立 REST，真实模式返回 null，
 * 由 Agent 对话 query_my_work_orders 提供（Agent 端走 WorkOrderService.findActiveWorkOrder）。
 */
export async function fetchCurrentWork(): Promise<WorkOrder | null> {
  if (isMockEnabled()) return mockWork.fetchCurrentWork()
  return null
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
  const plotIds: number[] = rows
    .map((r) => Number(r.plotId ?? 0))
    .filter((id) => id > 0)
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

  return rows.map((r) => {
    const points = Array.isArray(r.points) ? r.points : []
    const plotIdKey = String(r.plotId ?? '')
    const plotInfo = plotMap[plotIdKey] || { plotName: '--', address: r.location || '--' }
    const workTypeCode = String(r.workType ?? '').trim()
    const workTypeName = finalWorkTypeMap[workTypeCode] || workTypeCode || '--'

    // 后端 trajectory_info.status：0=进行中 1=已完成；startTime/endTime 由轨迹链路决定
    const status = mapRealStatus(r.status ?? (r.endTime ? 3 : 1))

    return {
      trajectoryInfoId: String(r.trajectoryInfoId ?? ''),
      taskId: '',
      plotId: Number(r.plotId ?? 0),
      plotName: plotInfo.plotName,
      address: plotInfo.address,
      workType: workTypeCode,
      workTypeName,
      phoneNumber: r.phoneNumber || '',
      status,
      startTime: fmtTime(r.startTime),
      endTime: fmtTime(r.endTime),
      area: Number(r.area ?? 0),
      width: r.width ? Number((Number(r.width) / 100).toFixed(2)) : 0, // 后端为厘米，前端展示米
      totalPoints: points.length,
      pendingPoints: 0,
      trajectory: points.map((p: any, idx: number) => ({
        latitude: Number(p.latitude ?? p.lat ?? p.y ?? 0),
        longitude: Number(p.longitude ?? p.lng ?? p.x ?? 0),
        timestamp: parseTime(p.time ?? p.timeStamp) || Date.now() + idx
      }))
    }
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
export async function fetchWorkDetail(trajectoryInfoId: string): Promise<WorkOrder> {
  if (isMockEnabled()) return mockWork.fetchWorkDetail(trajectoryInfoId)

  const [playback, accounting] = await Promise.all([
    fetchTrajectoryPlayback(trajectoryInfoId, 'EFFECTIVE').catch(() => ({
      points: [],
      pointCount: 0,
      startTime: '',
      endTime: ''
    })),
    fetchTrajectoryAccounting(trajectoryInfoId).catch(() => ({
      areaMu: 0,
      widthCm: 0,
      travelLengthMetres: 0,
      recordedAreaMu: 0,
      differenceMu: 0,
      warnings: []
    }))
  ])

  // 回填地块名 / 作业类型名
  let plotName = '--'
  let address = '--'
  let workTypeName = '--'

  // 尝试从 playback.tracks 取 plotId
  try {
    const res = await request<any>({
      url: '/trajectory/playback',
      method: 'GET',
      query: { type: 'EFFECTIVE', trajectoryId: trajectoryInfoId },
      raw: true,
      timeout: 30000
    })
    const track: any = (res.data?.tracks || [])[0]
    if (track?.plotId) {
      const plotMap = await resolvePlotNames([Number(track.plotId)])
      const info = plotMap[String(track.plotId)]
      if (info) {
        plotName = info.plotName
        address = info.address
      }
    }
  } catch {
    // 忽略
  }

  const workTypeMap = await resolveWorkTypeNames()
  // workTypeCode 从 trajectoryInfoController 拿不到，先返回占位 --
  // 历史列表 fetchWorkHistory 里会从 effectiveTrajectory 取 workType，但详情接口无此字段
  // 让前端传过来更合理，这里保持 workTypeName 为占位
  void workTypeMap

  const endTime = playback.endTime || ''
  const startTime = playback.startTime || ''
  const status: WorkStatus = endTime ? 3 : 1 // 有结束时间即已完成

  return {
    trajectoryInfoId,
    taskId: '',
    plotId: 0, // 详情接口暂拿不到
    plotName,
    address,
    workType: '',
    workTypeName,
    phoneNumber: '',
    status,
    startTime,
    endTime,
    area: accounting.recordedAreaMu || accounting.areaMu,
    // 后端 width 单位：厘米；前端 detail.vue 展示为 "X m"，这里转米
    width: accounting.widthCm ? Number((accounting.widthCm / 100).toFixed(2)) : 0,
    totalPoints: playback.pointCount || playback.points.length,
    pendingPoints: 0,
    trajectory: playback.points
  }
}

/* =========================== 开工 / 完工 / 结算 =========================== */

export async function startWork(taskId: string): Promise<WorkOrder> {
  if (isMockEnabled()) return mockWork.startWork(taskId)
  throw new NotSupportedError(REAL_UNSUPPORTED)
}

export async function finishWork(trajectoryInfoId: string): Promise<WorkOrder> {
  if (isMockEnabled()) return mockWork.finishWork(trajectoryInfoId)
  throw new NotSupportedError(REAL_UNSUPPORTED)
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
