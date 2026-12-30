import type { Plot, Task, TaskStatus } from '@/types'
import { isMockEnabled } from '@/config'
import { getCachedUser } from '@/utils/storage'
import * as mockTask from '@/mock/task'
import request from './request'
import { fetchPlots, fetchPlotById } from './user'

export type TaskCounts = mockTask.TaskCounts

export class NotSupportedError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'NotSupportedError'
  }
}

export type TaskFilter = 'all' | TaskStatus

export interface ClaimResult {
  taskId: string
  receiptNo: string
  claimedAt: string
}

/**
 * 真实后端数据来源：
 * - GET  /dispatch/list      派给我的作业单（work_dispatch，后端按当前机手强制过滤）
 * - PUT  /dispatch/{id}/accept  机手自己接收任务（不经智能助手）
 * - POST /farmWork/list      农活列表（仅用于补充「已在助手中认领」的历史记录和地块/单价回填）
 * - GET  /pricingRule/list   作业单价规则（4001-4006）
 * - GET  /landPlot           地块（经 fetchPlots 解析 WKT）
 *
 * 可见性规则（2026-12 与队长确认）：后端存在农活/地块 ≠ 农机手可见；
 * 只有队长派单（work_dispatch 派给我）后，机手才能在「待接收」里看到任务并自己接收；
 * 未派单的农活一律不展示。
 */

/** work_type(2001-2008) → 单价规则类型(4001-4006)，与后端 TaskQueryService 保持一致 */
const WORK_TYPE_TO_PRICING: Record<number, number> = {
  2001: 4001,
  2002: 4002,
  2003: 4003,
  2004: 4004,
  2005: 4005,
  2006: 4006
}

/** 农活类型可能是 2001-2006，也可能直接存计价类型 4001-4006，统一归一到计价类型 */
function toPricingType(typeId: number): number {
  if (!typeId) return 0
  const mapped = WORK_TYPE_TO_PRICING[typeId]
  if (mapped) return mapped
  return typeId >= 4001 && typeId <= 4006 ? typeId : 0
}

interface FarmWorkVO {
  id: string
  name: string
  area: number
  endTime?: string
  phoneNumber?: string
  status?: number
  createTime?: string
  createBy?: string
  createByName?: string
  workTypeId?: number[]
  workTypeName?: string[]
  landPlotId?: string[]
  landPlotName?: string[]
  landAddress?: string[]
  cropName?: string[]
}

interface DispatchVO {
  id: string
  dispatchNo?: string
  farmWorkId?: string
  farmWorkName?: string
  plotId?: number | string
  workType?: string
  assigneeName?: string
  assigneeNick?: string
  deadline?: string
  status?: string
  dispatchTime?: string
  acceptTime?: string
  completeTime?: string
  remark?: string
  /** 队长派单时谈定的单价（元/亩）；有值时优先于计价规则 */
  unitPrice?: number | string
  machineName?: string
  machineId?: string
}

function toTime(value?: string | null): string {
  if (!value) return ''
  return String(value).replace('T', ' ')
}

/**
 * 后端（TZ=Asia/Shanghai）返回的 LocalDateTime 字符串不带时区标记，本身就是北京时间，
 * 不能再按 UTC 加 8 小时（否则派单时间会显示成 19:23 而实际是 11:23）。
 * 仅当字符串明确带 Z / ±HH:mm 时才按其时区换算。
 */
function toLocalText(value?: string | null): string {
  if (!value) return ''
  const raw = String(value).trim()
  const hasZone = /([zZ]|[+-]\d{2}:?\d{2})$/.test(raw)
  const d = new Date(hasZone ? raw : raw.replace(' ', 'T'))
  if (Number.isNaN(d.getTime())) return raw.replace('T', ' ')
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(
    d.getMinutes()
  )}`
}

function buildPlot(
  plotMap: Map<string, Plot>,
  plotId?: string | number,
  fallback?: {
    name?: string
    address?: string
    area?: number
    cropName?: string
  }
): Plot {
  const key = plotId === undefined || plotId === null ? '' : String(plotId)
  const hit = key ? plotMap.get(key) : undefined
  // 任务上的作物来自农活（farm_work_crop），地块接口没有作物字段（固定为 '--'）；
  // 命中地块时也要用任务自带的作物覆盖，否则任务详情永远显示 '--'
  const cropName =
    (fallback?.cropName && fallback.cropName !== '--' ? fallback.cropName : '') ||
    (hit?.cropName && hit.cropName !== '--' ? hit.cropName : '') ||
    '--'
  if (hit) {
    return {
      ...hit,
      plotNo: hit.plotNo && hit.plotNo !== '--' ? hit.plotNo : key || '--',
      cropName
    }
  }
  // fallback 兜底：别显示"未知地块"，尽量带上 ID 让用户能识别
  const fbName = fallback?.name || (key ? `地块#${key}` : '未命名地块')
  return {
    plotId: key,
    plotName: fbName,
    plotNo: key || '--',
    address: fallback?.address || '',
    area: fallback?.area || 0,
    cropName,
    boundary: [],
    center: { latitude: 0, longitude: 0 }
  }
}

async function fetchFarmWorks(): Promise<FarmWorkVO[]> {
  const res = await request<any>({
    url: '/farmWork/list',
    raw: true,
    method: 'POST',
    query: { pageNum: 1, pageSize: 50 },
    data: {},
    timeout: 30000
  })
  return res.data || []
}

async function fetchDispatches(): Promise<DispatchVO[]> {
  const res = await request<any>({
    url: '/dispatch/list',
    raw: true,
    method: 'GET',
    query: { pageNum: 1, pageSize: 50 },
    timeout: 30000
  })
  return res.rows || []
}

export async function fetchPricingUnits(): Promise<Record<number, number>> {
  const res = await request<any>({
    url: '/pricingRule/list',
    method: 'GET',
    query: { pageNum: 1, pageSize: 50 },
    timeout: 30000
  })
  const map: Record<number, number> = {}
  const rows: any[] = res.rows || []
  rows.forEach((r) => {
    if (r.status === 0) map[Number(r.workType)] = Number(r.unitPrice)
  })
  return map
}

export interface ClaimInfo {
  receiptNo: string
  claimedAt: string
}

/**
 * 本人已认领的农活。
 * 后端没有独立的认领查询接口，认领结果记录在 /agent/audit 审计日志里
 * （tool_name=claim_task、status=REPLY 且带回执号），据此还原真实认领状态，
 * 保证任务页与智能助手口径一致。
 */
async function fetchMyClaims(): Promise<Map<string, ClaimInfo>> {
  const user = getCachedUser<any>()
  const userName = user?.phoneNumber || user?.userName || ''
  const res = await request<any>({
    url: '/agent/audit/list',
    method: 'GET',
    query: { pageNum: 1, pageSize: 200, status: 'REPLY', ...(userName ? { userName } : {}) },
    timeout: 30000
  })
  const map = new Map<string, ClaimInfo>()
  ;(res.rows || []).forEach((row: any) => {
    if (row.toolName !== 'claim_task' || row.status !== 'REPLY' || !row.receiptNo) return
    let farmWorkId = ''
    try {
      farmWorkId = JSON.parse(row.toolArguments || '{}').farm_work_id || ''
    } catch (e) {
      farmWorkId = ''
    }
    if (farmWorkId && !map.has(farmWorkId)) {
      map.set(farmWorkId, { receiptNo: row.receiptNo, claimedAt: toLocalText(row.createTime) })
    }
  })
  return map
}

/** 派单状态 → 前端任务状态 */
function mapDispatchStatus(status?: string): TaskStatus | null {
  switch (status) {
    case 'DISPATCHED':
      // 取消「接收」环节：历史上待接单的派单也按待作业处理（可直接开工）
      return 'claimed'
    case 'ACCEPTED':
      // 派单即生效，还没真正开工 → 待作业（开工后由 work store 覆盖为 working）
      return 'claimed'
    case 'COMPLETED':
      return 'done'
    case 'TIMEOUT':
      return 'timeout'
    default:
      return null
  }
}

function farmWorkToTask(
  work: FarmWorkVO,
  plotMap: Map<string, Plot>,
  units: Record<number, number>,
  claim?: ClaimInfo
): Task {
  const plotId = work.landPlotId?.[0]
  const typeId = Number(work.workTypeId?.[0] || 0)
  const pricingType = toPricingType(typeId)
  const unitPrice = pricingType && units[pricingType] ? units[pricingType] : 0
  return {
    id: work.id,
    farmWorkId: work.id,
    taskNo: work.id,
    plot: buildPlot(plotMap, plotId, {
      name: work.landPlotName?.[0],
      address: work.landAddress?.[0],
      area: Number(work.area || 0),
      cropName: work.cropName?.[0]
    }),
    distanceKm: 0,
    workTypeId: typeId ? String(typeId) : '',
    workTypeName: work.workTypeName?.[0] || '--',
    area: Number(work.area || 0),
    unitPrice,
    status: claim ? 'claimed' : 'pending',
    deadline: toTime(work.endTime),
    publishTime: toLocalText(work.createTime),
    requirement: work.cropName?.[0] ? `${work.cropName[0]}地块，${work.workTypeName?.[0] || ''}` : '',
    publisher: work.createByName || work.createBy || '',
    contactPhone: work.phoneNumber || '',
    claimedAt: claim?.claimedAt,
    receiptNo: claim?.receiptNo,
    // 历史助手认领记录仅作展示（已认领待作业），不提供接单入口
    claimable: false
  }
}

function dispatchToTask(
  dispatch: DispatchVO,
  workMap: Map<string, FarmWorkVO>,
  plotMap: Map<string, Plot>,
  units: Record<number, number>,
  claim?: ClaimInfo
): Task | null {
  const status = mapDispatchStatus(dispatch.status)
  if (!status) return null
  const work = dispatch.farmWorkId ? workMap.get(dispatch.farmWorkId) : undefined
  const typeId = Number(work?.workTypeId?.[0] || 0)
  const pricingType = toPricingType(typeId)
  // 单价以「派单价」为准，与后台结算口径一致；只有派单没写单价时才回落计价规则
  const dispatchPrice = Number(dispatch.unitPrice)
  const rulePrice = pricingType && units[pricingType] ? units[pricingType] : 0
  const unitPrice = Number.isFinite(dispatchPrice) && dispatchPrice > 0 ? dispatchPrice : rulePrice
  return {
    id: String(dispatch.id),
    farmWorkId: dispatch.farmWorkId,
    taskNo: dispatch.dispatchNo || String(dispatch.id),
    plot: buildPlot(plotMap, dispatch.plotId, {
      name: work?.landPlotName?.[0],
      address: work?.landAddress?.[0],
      area: Number(work?.area || 0),
      cropName: work?.cropName?.[0]
    }),
    distanceKm: 0,
    workTypeId: typeId ? String(typeId) : '',
    workTypeName: work?.workTypeName?.[0] || dispatch.workType || '--',
    area: Number(work?.area || 0),
    unitPrice,
    status,
    deadline: toTime(dispatch.deadline),
    publishTime: toLocalText(dispatch.dispatchTime),
    requirement: dispatch.remark || '',
    publisher: work?.createByName || work?.createBy || '',
    contactPhone: work?.phoneNumber || '',
    claimedAt: toLocalText(dispatch.acceptTime) || claim?.claimedAt,
    receiptNo: claim?.receiptNo,
    finishedAt: toTime(dispatch.completeTime) || undefined,
    // 待接收的派单可以直接自己接收（PUT /dispatch/{id}/accept），不走助手
    claimable: status === 'pending'
  }
}

let cache: { at: number; tasks: Task[] } | null = null
const CACHE_TTL = 15000

async function buildAllTasks(force = false): Promise<Task[]> {
  if (!force && cache && Date.now() - cache.at < CACHE_TTL) return cache.tasks
  const [works, dispatches, plots, units, claims] = await Promise.all([
    fetchFarmWorks(),
    fetchDispatches(),
    fetchPlots().catch(() => [] as Plot[]),
    fetchPricingUnits().catch(() => ({}) as Record<number, number>),
    fetchMyClaims().catch(() => new Map<string, ClaimInfo>())
  ])
  const plotMap = new Map(plots.map((p) => [String(p.plotId), p]))

  // 任务关联的地块可能不在列表首页（前 50 条），缺哪个按 ID 单独拉取
  const neededPlotIds = new Set<string>()
  works.forEach((w) => {
    const pid = w.landPlotId?.[0]
    if (pid) neededPlotIds.add(String(pid))
  })
  dispatches.forEach((d) => {
    if (d.plotId) neededPlotIds.add(String(d.plotId))
  })
  const missingIds = [...neededPlotIds].filter((id) => !plotMap.has(id))
  if (missingIds.length) {
    const fetched = await Promise.all(missingIds.map((id) => fetchPlotById(id).catch(() => null)))
    fetched.forEach((p) => {
      if (p) plotMap.set(String(p.plotId), p)
    })
  }

  const workMap = new Map(works.map((w) => [w.id, w]))

  const tasks: Task[] = []
  const listedWorkIds = new Set<string>()
  // 1) 派单为主：/dispatch/list 后端已按当前机手过滤，只返回派给我的单。
  //    DISPATCHED → 待接收（可自己接收）；ACCEPTED → 进行中；COMPLETED/TIMEOUT → 历史。
  dispatches.forEach((d) => {
    const task = dispatchToTask(d, workMap, plotMap, units, d.farmWorkId ? claims.get(d.farmWorkId) : undefined)
    if (task) {
      tasks.push(task)
      if (d.farmWorkId) listedWorkIds.add(d.farmWorkId)
    }
  })
  // 2) 补充：仅在助手里认领过、但还没有派单记录的农活（保持与助手口径一致）
  works.forEach((w) => {
    if (listedWorkIds.has(w.id)) return
    const claim = claims.get(w.id)
    if (claim) tasks.push(farmWorkToTask(w, plotMap, units, claim))
  })
  // 3) 未派单且未认领的农活不展示：后端存在地块 ≠ 农机手可见，
  //    只有派给机手之后才会出现在「待接收」列表里。
  cache = { at: Date.now(), tasks }
  return tasks
}

export async function fetchTaskList(filter: TaskFilter = 'all'): Promise<Task[]> {
  if (isMockEnabled()) return mockTask.fetchTaskList(filter)
  const all = await buildAllTasks()
  return filter === 'all' ? all : all.filter((t) => t.status === filter)
}

export async function fetchTodayTasks(): Promise<Task[]> {
  if (isMockEnabled()) return mockTask.fetchTodayTasks()
  const all = await buildAllTasks()
  return all.filter((t) => t.status === 'claimed' || t.status === 'working')
}

export async function fetchTaskDetail(id: string, refresh = false): Promise<Task> {
  if (isMockEnabled()) return mockTask.fetchTaskDetail(id)
  const all = await buildAllTasks(refresh)
  // 助手卡片可能用农活 UUID 作为编号，这里同时按农活 ID 匹配
  const hit = all.find((t) => t.id === id || t.taskNo === id || t.farmWorkId === id)
  if (hit) return hit
  throw new NotSupportedError('任务不存在、已下架，或不属于当前账号')
}

export async function claimTask(id: string): Promise<ClaimResult> {
  if (isMockEnabled()) return mockTask.claimTask(id)
  const all = await buildAllTasks()
  const target = all.find((t) => t.id === id)
  if (!target) throw new NotSupportedError('任务不存在或已失效')
  if (!/^\d{15,}$/.test(id)) {
    throw new NotSupportedError(
      `农活 ${target.taskNo} 暂未开放接口直接接单，请在助手里说「帮我接 ${target.taskNo}」完成认领`
    )
  }
  const res = await request<any>({
    url: `/dispatch/${id}/accept`,
    method: 'PUT',
    timeout: 30000
  })
  cache = null
  if (res.code !== 200) throw new NotSupportedError(res.msg || '接单失败')
  const now = new Date()
  const claimedAt = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(
    now.getDate()
  ).padStart(2, '0')} ${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(
    2,
    '0'
  )}:${String(now.getSeconds()).padStart(2, '0')}`
  return { taskId: id, receiptNo: target.taskNo, claimedAt }
}

export async function fetchTaskCounts(): Promise<TaskCounts> {
  if (isMockEnabled()) return mockTask.fetchTaskCounts()
  const all = await buildAllTasks()
  const counts: TaskCounts = { pending: 0, claimed: 0, working: 0, done: 0, timeout: 0 }
  all.forEach((t) => {
    counts[t.status] += 1
  })
  return counts
}

export const TASK_DOMAIN_SUPPORTED_IN_MOCK = true
export const TASK_DOMAIN_SUPPORTED_IN_REAL = true
