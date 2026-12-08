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
 * - POST /farmWork/list      可认领的农活（farm_work）
 * - GET  /dispatch/list      派给我的作业单（work_dispatch）
 * - PUT  /dispatch/{id}/accept  机手接单
 * - GET  /dispatch/{id}      派单详情
 * - GET  /pricingRule/list   作业单价规则（4001-4006）
 * - GET  /landPlot           地块（经 fetchPlots 解析 WKT）
 *
 * 说明：农活（F00x）本身没有 REST 接单接口，认领需通过智能助手「帮我接 F00x」；
 * 派单（work_dispatch）有真实接单接口。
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

interface FarmWorkVO {
  id: string
  name: string
  area: number
  endTime?: string
  phoneNumber?: string
  status?: number
  createTime?: string
  createBy?: string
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
  plotId?: number
  workType?: string
  assigneeName?: string
  assigneeNick?: string
  deadline?: string
  status?: string
  dispatchTime?: string
  acceptTime?: string
  completeTime?: string
  remark?: string
}

function toTime(value?: string | null): string {
  if (!value) return ''
  return String(value).replace('T', ' ')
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
  if (hit) return hit
  return {
    plotId: Number(key) || 0,
    plotName: fallback?.name || '未知地块',
    plotNo: key || '--',
    address: fallback?.address || '',
    area: fallback?.area || 0,
    cropName: fallback?.cropName || '',
    boundary: [],
    center: { latitude: 0, longitude: 0 }
  }
}

async function fetchFarmWorks(): Promise<FarmWorkVO[]> {
  const res = await request<any>({
    url: '/farmWork/list',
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
    method: 'GET',
    query: { pageNum: 1, pageSize: 50 },
    timeout: 30000
  })
  return res.rows || []
}

async function fetchPricingUnits(): Promise<Record<number, number>> {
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
      map.set(farmWorkId, { receiptNo: row.receiptNo, claimedAt: toTime(row.createTime) })
    }
  })
  return map
}

/** 派单状态 → 前端任务状态 */
function mapDispatchStatus(status?: string): TaskStatus | null {
  switch (status) {
    case 'DISPATCHED':
      return 'claimed'
    case 'ACCEPTED':
      return 'working'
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
  const pricingType = WORK_TYPE_TO_PRICING[typeId]
  const unitPrice = pricingType && units[pricingType] ? units[pricingType] : 0
  return {
    id: work.id,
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
    publishTime: toTime(work.createTime),
    requirement: work.cropName?.[0] ? `${work.cropName[0]}地块，${work.workTypeName?.[0] || ''}` : '',
    publisher: work.createBy || '',
    contactPhone: work.phoneNumber || '',
    claimedAt: claim?.claimedAt,
    receiptNo: claim?.receiptNo,
    // 农活没有 REST 接单接口，接单入口走智能助手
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
  const pricingType = WORK_TYPE_TO_PRICING[typeId]
  const unitPrice = pricingType && units[pricingType] ? units[pricingType] : 0
  return {
    id: String(dispatch.id),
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
    publishTime: toTime(dispatch.dispatchTime),
    requirement: dispatch.remark || '',
    publisher: dispatch.assigneeNick || dispatch.assigneeName || '',
    contactPhone: work?.phoneNumber || '',
    claimedAt: toTime(dispatch.acceptTime) || claim?.claimedAt,
    receiptNo: claim?.receiptNo,
    finishedAt: toTime(dispatch.completeTime) || undefined,
    // 已在助手中认领过的，不再提供重复接单入口
    claimable: status === 'claimed' && !claim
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
  works.forEach((w) => {
    const claim = claims.get(w.id)
    if (claim) {
      listedWorkIds.add(w.id)
      tasks.push(farmWorkToTask(w, plotMap, units, claim))
      return
    }
    if (w.status === undefined || w.status === 0) {
      listedWorkIds.add(w.id)
      tasks.push(farmWorkToTask(w, plotMap, units))
    }
  })
  // 派单只补充「已完成 / 已超时」这两类农活列表里看不到的历史记录；
  // 进行中的派单与农活本身重复，跳过以免同一任务出现两次、口径与助手不一致。
  dispatches.forEach((d) => {
    if (d.status !== 'COMPLETED' && d.status !== 'TIMEOUT') return
    if (d.farmWorkId && listedWorkIds.has(d.farmWorkId)) return
    const task = dispatchToTask(d, workMap, plotMap, units)
    if (task) tasks.push(task)
  })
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

export async function fetchTaskDetail(id: string): Promise<Task> {
  if (isMockEnabled()) return mockTask.fetchTaskDetail(id)
  const all = await buildAllTasks()
  const hit = all.find((t) => t.id === id || t.taskNo === id)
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
