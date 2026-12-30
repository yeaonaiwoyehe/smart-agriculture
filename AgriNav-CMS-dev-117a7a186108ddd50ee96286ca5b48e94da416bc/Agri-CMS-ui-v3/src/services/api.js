/**
 * 统一数据访问层
 * ---------------------------------------------------------------
 * 真实数据（地块 / 农机 / 作业 / 结算 / 报表 / 大屏 / 系统权限 / Agent 审计 / 知识库）-> 若依后端
 * 后端未提供的配置能力（Agent / 工具 / 工作流配置）统一返回空列表或显式失败，
 * 不使用 mock 预设数据冒充真实配置。
 *
 * 所有函数的名称、参数、返回结构都与原版保持一致，页面无需任何改动。
 * 开关：VITE_APP_USE_REAL_API=false 时个别列表返回空数组，用于纯前端演示。
 */
import { useUserStore } from '@/stores/user'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import dispatchApi from '@/api/07-dispatch'
import { listUser as listUserApi } from '@/api/system/user'
import { listRole as listRoleApi } from '@/api/system/role'
import { list as listLogininforApi } from '@/api/monitor/logininfor'
import { list as listOperlogApi } from '@/api/monitor/operlog'
import { getPermissionAudit } from '@/api/system/permissionAudit'
import { getAgentAuditList, getAgentAuditById, getAgentAlertList, getAgentAlertById, postAgentAlert, putAgentAlertHandle, updateAgentConversation, deleteAgentConversation } from '@/api/09-agent'
import { getSystemConfigList } from '@/api/10-system'
import {
  getAnalysisTrajectoryOverview,
  getAnalysisTrajectoryTimeRange,
  getAnalysisTrajectoryQualityByPlotId,
  getStaticUserDau,
  getStaticUserLc,
  getStaticUserRc,
  getStaticUserLocation
} from '@/api/12-analysis'
import * as remote from './remote'
import {
  landFromBackend, machineFromBackend, workorderFromBackend,
  statementFromBackend, priceRuleFromBackend, farmWorkTaskFromBackend,
  settlementItemFromBackend, knowledgeDocFromBackend, knowledgeFaqFromBackend,
  reviewRequestFromBackend, workDispatchFromBackend, num, optionalNum,
  rowsOf, pageOf, toStringId, toStringIdList, toLongIdList, trajectoryPointsFromBackend,
  sysUserFromBackend, sysRoleFromBackend, sysDictTypeFromBackend, sysDictDataFromBackend,
  sysDeptFromBackend, sysPostFromBackend, sysNoticeFromBackend, sysProfileFromBackend,
  sysUserDetailFromBackend, sysRoleDetailFromBackend, sysConfigFromBackend,
  loginLogFromBackend,
  operationLogFromBackend, permissionAuditFromBackend, agentAuditLogFromBackend,
  agentAlertFromBackend,
  conversationFromBackend, conversationToChatMessages
} from '@/utils/adapter'

const str = (v, d = '') => (v === undefined || v === null ? d : String(v))

/** Dashboard 地图地块单页加载上限（S14.26B-6B：按需加载，禁止全量抓取） */
const DASHBOARD_LAND_LIMIT = 200

const matchText = (v, k) => String(v ?? '').includes(k)

/** 为列表附加非枚举的 total / truncated 元信息，不改变现有数组调用方式 */
function withListMeta(list, total, truncated) {
  Object.defineProperty(list, '__total', { value: total, enumerable: false })
  Object.defineProperty(list, '__truncated', { value: truncated, enumerable: false })
  return list
}

/**
 * 按后端分页能力全量抓取（每页 pageSize，最多 maxPages 页）。
 * - 仅当后端返回 total 且大于已取数量时继续翻页；
 * - total 缺失（接口未分页）时视为一次取回，不宣称“已截断”；
 * - 达到 maxPages 仍未取满时标记 truncated，由页面提示“仅展示部分数据”。
 */
async function fetchAllRows(fetchPage, { pageSize = 500, maxPages = 20, pageUntilShort = false } = {}) {
  const first = await fetchPage(1, pageSize)
  let rows = rowsOf(first)
  const totalNum = Number(first?.total)
  const hasTotal = Number.isFinite(totalNum) && totalNum >= 0
  if (hasTotal && rows.length && totalNum > rows.length) {
    const pages = Math.min(Math.ceil(totalNum / pageSize), maxPages)
    for (let p = 2; p <= pages; p++) {
      const nextRows = rowsOf(await fetchPage(p, pageSize))
      if (!nextRows.length) break
      rows = rows.concat(nextRows)
      if (rows.length >= totalNum) break
    }
  } else if (!hasTotal && pageUntilShort) {
    // GET /landPlot 只接受 current/size 且不返回 total：以“整页返回”为继续条件逐页取，
    // 直到出现短页或达到 maxPages，避免固定单页导致统计与地图缺数据。
    let pageNo = 1
    while (rows.length === pageNo * pageSize && pageNo < maxPages) {
      pageNo++
      const nextRows = rowsOf(await fetchPage(pageNo, pageSize))
      if (!nextRows.length) break
      rows = rows.concat(nextRows)
    }
    return withListMeta(rows, rows.length, rows.length > 0 && rows.length === maxPages * pageSize)
  }
  const total = hasTotal ? totalNum : rows.length
  return withListMeta(rows, total, hasTotal && rows.length < totalNum)
}

/* ================= 驾驶舱 ================= */

/**
 * 接口异常 -> 可展示状态分类（不回退 mock）。
 * 复用范围：Dashboard 模块隔离、列表页错误态等。
 * kind: forbidden(403) / network(连接异常) / error(其他业务错误)
 */
export function classifyApiError(err, fallbackMessage = '') {
  if (err?.status === 403 || err?.code === 403) {
    return { kind: 'forbidden', message: '当前账号没有访问该功能的权限。' }
  }
  if (err?.raw || /连接异常/.test(err?.message || '')) {
    return { kind: 'network', message: '网络或服务异常，请稍后重试。' }
  }
  return { kind: 'error', message: fallbackMessage || err?.payload?.msg || err?.message || '加载失败，请稍后重试。' }
}

/** 单模块请求隔离：一个模块失败不影响其他模块，但不吞掉错误原因。 */
async function dashboardCall(fn) {
  try {
    return { value: await fn(), error: null }
  } catch (err) {
    return { value: null, error: classifyApiError(err, '数据加载失败，请稍后重试。') }
  }
}

function dashboardNumber(value) {
  if (value === null || value === undefined || value === '') return null
  const n = Number(value)
  return Number.isFinite(n) ? n : null
}

/**
 * 驾驶舱真实数据（S11.2-a / S14.26B-6B 按需加载改造）
 * 仅接入已有真实接口，全部移除 mock 打底与演示角色过滤：
 *   - 地块地图明细：GET /landPlot 仅第一页（≤200 条），不再走 fetchAllRows 的 20 页串行
 *   - 地块总数：独立于地图数组，优先 /landPlot/ledger?current=1&size=1 的真实 total
 *   - 农机：POST /agriculturalMachinery/list（管理员全量，其他账号本人）
 *   - 热力：GET /landPlot/heatmap（独立接口，不截断）
 *   - 地块总面积：GET /screen/getLandPlotsTotalArea
 *   - 作业完成率：GET /screen/getFinishedFarmWorkPercentage
 *   - 用户活跃率：GET /screen/getActiveUserPercentage
 * 各模块独立返回 { value/list, error }，页面据此展示 loading/空/403/错误。
 */
function dashboardGated() {
  return { gated: true, value: null }
}

/**
 * 实时计算农活完成率：已完成 / 全部（不含逻辑删除）。
 *
 * 后端 /screen/getFinishedFarmWorkPercentage 读的是 Redis 日更缓存，
 * 数据一改首页就是旧值（实测页面 22.2%，实际 20.0%），因此改为前端按列表 total 现算。
 * 只用 pageSize=1 取 total，不拉明细。
 *
 * @returns {Promise<{percent: number|null}>}
 */
async function fetchFarmWorkCompletion() {
  // 状态取值（与 FarmWorkList 的文案映射一致）：0 可接单 / 1 已下架 / 2 已删除 / 3 已完成。
  // 注意：后端 Constants.AGRICULTURAL_MACHINERY_FINISHED_STATUS 曾写成 "1"，
  // 于是大屏完成率实际按"已下架"统计，把 8/10 算成了 2/10。
  const res = await listTasks({ pageNum: 1, pageSize: 500 })
  const list = res?.list || []
  const valid = list.filter((t) => Number(t.status) !== 2)
  const finished = valid.filter((t) => Number(t.status) === 3)
  if (!valid.length) return { percent: null, finished: 0, total: 0 }
  return {
    percent: Number(((finished.length / valid.length) * 100).toFixed(2)),
    finished: finished.length,
    total: valid.length
  }
}
export async function getDashboard() {
  const admin = isAdminUser()
  const tlOnly = !admin && isTeamLeader()
  const landsAllowed = admin || tlOnly
  const [landRes, countRes, machineRes, areaRes, completionRes, activeRes, agentAuditRes] = await Promise.all([
    landsAllowed ? dashboardCall(() => listLandsForDashboard()) : Promise.resolve(dashboardGated()),
    landsAllowed ? dashboardCall(() => getDashboardLandCount()) : Promise.resolve(dashboardGated()),
    admin ? dashboardCall(() => listMachines()) : Promise.resolve(dashboardGated()),
    admin ? dashboardCall(() => remote.remoteScreen.totalArea()) : Promise.resolve(dashboardGated()),
    // 完成率改为实时统计（原 /screen 接口读 Redis 日更缓存，数据变化后页面上是旧值）
    admin ? dashboardCall(() => fetchFarmWorkCompletion()) : Promise.resolve(dashboardGated()),
    admin ? dashboardCall(() => remote.remoteScreen.activeUser()) : Promise.resolve(dashboardGated()),
    // 仅取真实分页总数，pageSize=1 避免拉取无用明细；total 为后端 TableDataInfo 原值
    admin ? dashboardCall(() => listAgentAuditLogs({ pageNum: 1, pageSize: 1 })) : Promise.resolve(dashboardGated())
  ])

  const lands = Array.isArray(landRes.value) ? landRes.value : []
  const machines = Array.isArray(machineRes.value) ? machineRes.value : []
  const machineTotal = dashboardNumber(machineRes.value?.__total)
  const listedCount = machines.filter((m) => m.available).length

  // 地块总数与地图数组彻底分离：count 为 null 表示未知，禁止用 lands.length 充当总数
  const countValue = countRes.value || {}
  return {
    lands: {
      list: lands,
      // map 展示条数与总数分别管理
      shown: lands.length,
      total: dashboardNumber(countValue.total),
      totalSource: countValue.source || null,
      error: landRes.error,
      countError: countRes.error || (countValue.source ? null : classifyApiError(new Error('地块总数统计接口均不可用'))),
      gated: !landsAllowed
    },
    machines: {
      list: machines,
      total: machineTotal ?? machines.length,
      listedCount,
      truncated: !!machineRes.value?.__truncated,
      error: machineRes.error,
      gated: !admin
    },
    totalArea: { value: dashboardNumber(areaRes.value?.landArea), error: areaRes.error, gated: !admin },
    completionRate: {
      value: dashboardNumber(completionRes.value?.percent),
      finished: completionRes.value?.finished ?? null,
      total: completionRes.value?.total ?? null,
      error: completionRes.error,
      gated: !admin
    },
    activeRate: { value: dashboardNumber(activeRes.value?.percent), error: activeRes.error, gated: !admin },
    // Agent 交互审计记录数（分页 total，不是工具调用次数/tokens）
    agentAudit: { total: dashboardNumber(agentAuditRes.value?.total), error: agentAuditRes.error, gated: !admin }
  }
}

/**
 * S15.4 队长工作台聚合：只接入“后端已按 LoginScope.applyDataScope 片区过滤 +
 * Controller 注解放行 team_leader”的真实接口，逐模块错误隔离（一个模块失败不影响其他模块）。
 *
 * 数据来源与片区边界（均为后端保证，前端不传片区 ID、不本地伪造过滤）：
 *   - 地块概况：GET /landPlot + /landPlot/ledger（LandPlotServiceImpl 按 deptId 过滤）
 *   - 农机情况：POST /agriculturalMachinery/list（AgriculturalMachineryServiceImpl.applyDataScope）
 *   - 作业任务：POST /farmWork/list（FarmWorkServiceImpl.applyDataScope）
 *   - 派单统计：GET /dispatch/stats（DispatchService.completionStats.applyDataScope）
 *   - 待初核记录：GET /reviewRequest/list（ReviewRequestServiceImpl.applyDataScope，按片区手机号）
 *   - 生产统计：GET /report/statistics（ReportServiceImpl.deptScoped，按片区手机号/用户）
 *
 * 不接入：轨迹回放/异常（Service 无片区过滤）、有效轨迹全量列表（无片区范围）、
 *        农机实时位置（后端无实时 GPS 接口）、screen 全局统计、知识库（注解不含 team_leader）。
 * 这些属于“后端无对应能力/无片区范围”，前端不编造、不展示假数据。
 */
export async function getLeaderDashboard() {
  // 仅 team_leader；admin 走 getDashboard，finance/未识别角色 fail-closed 零请求。
  if (!isTeamLeader() || isAdminUser()) {
    throw new Error('队长工作台仅片区负责人可用')
  }
  const [landListRes, landCountRes, machineRes, taskRes, dispatchRes, reviewRes, reportRes] = await Promise.all([
    dashboardCall(() => listLandsForDashboard()),
    dashboardCall(() => getDashboardLandCount()),
    dashboardCall(() => listMachines()),
    dashboardCall(() => listTasks()),
    dashboardCall(() => getDispatchStats()),
    dashboardCall(() => listReviewRequests({ pageNum: 1, pageSize: 1000 })),
    dashboardCall(() => getReport('week'))
  ])

  const reviewRows = Array.isArray(reviewRes.value) ? reviewRes.value : []
  // 复核状态口径与 WorkorderList 一致：0=待初核、1=初核通过、2=初核驳回（含终审驳回展示态）
  const reviewPending = reviewRows.filter((r) => String(r.status) === '0').length
  const reviewRejected = reviewRows.filter((r) => String(r.status) === '2').length

  const machineList = Array.isArray(machineRes.value) ? machineRes.value : []
  // listTasks 返回 { list, total }（与 listMachines 的带 __total 数组不同），按对象取数
  const taskResult = taskRes.value && !Array.isArray(taskRes.value) ? taskRes.value : {}
  const taskList = Array.isArray(taskResult.list) ? taskResult.list : []
  const landList = Array.isArray(landListRes.value) ? landListRes.value : []

  return {
    lands: {
      list: landList,
      total: dashboardNumber(landCountRes.value?.total),
      error: landListRes.error || landCountRes.error || (landCountRes.value?.source ? null : classifyApiError(new Error('地块总数接口均不可用'))),
      totalSource: landCountRes.value?.source || null
    },
    machines: {
      list: machineList,
      total: dashboardNumber(machineRes.value?.__total) ?? machineList.length,
      listedCount: machineList.filter((m) => m.available).length,
      error: machineRes.error
    },
    tasks: {
      list: taskList,
      total: dashboardNumber(taskResult.total) ?? taskList.length,
      error: taskRes.error
    },
    dispatch: {
      stats: dispatchRes.error ? null : (dispatchRes.value || null),
      error: dispatchRes.error
    },
    review: {
      total: reviewRows.length,
      pending: reviewPending,
      rejected: reviewRejected,
      error: reviewRes.error
    },
    report: {
      kpi: reportRes.error ? null : (reportRes.value?.kpi || null),
      hasData: reportRes.value?.hasData ?? null,
      scope: reportRes.value?.scope || null,
      error: reportRes.error
    }
  }
}

/* ================= 地块 ================= */
export async function listLands(params = {}, opts = {}) {
  // S14.53C-7A（FE-1）：finance/未识别角色 fail-closed，不发起地块请求（后端 BE-13 全量分支）
  assertLandListAllowed('查询地块列表')
  const query = {}
  // opts.timeout：调用方可为全量抓取的每一页传入请求超时（S14.40B），不传则保持原行为
  const cfg = opts.timeout != null ? { timeout: opts.timeout } : undefined
  // district 不是后端参数：片区/行政村属于分组能力，须走 /landPlot/groups，不能当地址查询
  // GET /landPlot/query 在运行环境返回 code=500（Cannot parse null string，疑为后端对空 createBy 直接 parseLong），
  // 因此关键字改为在当前账号可见的全量结果内本地匹配，不再调用不可用接口。
  // 按后端分页全量抓取，避免固定单页导致地块统计与地图缺数据
  const raw = await fetchAllRows(
    (pageNum, pageSize) => remote.remoteLandList({ ...query, pageNum, pageSize }, cfg),
    { pageUntilShort: true }
  )
  const total = raw.__total
  const truncated = raw.__truncated
  let list = raw.map(landFromBackend)
  if (params.keyword) {
    const k = params.keyword
    list = list.filter((l) => matchText(l.name, k) || matchText(l.code, k) || matchText(l.address, k))
  }
  if (params.status && params.status !== '全部') list = list.filter((l) => l.status === params.status)
  // 后端 LandPlotVO 无 crop/cropId 字段，地块不提供作物筛选
  // 真实数据范围以后端权限为准，前端不再按演示角色（leader→河东片区）本地过滤
  return withListMeta(list, total, truncated)
}

export async function getLand(id) {
  // S14.53C-7A（FE-2）：地块详情与列表同口径（后端 queryById 无所有权校验，BE-17 待后端修复）
  assertLandListAllowed('查询地块详情')
  const land = unwrapData(await remote.remoteLandGet(id))
  if (land?.id == null) throw new Error('未找到该地块')
  return landFromBackend(land, 0)
}

export async function getPlotWorkOrders(plotId, pageNum, pageSize) {
  const { list, total } = pageOf(await remote.remotePlotWorkOrders({ plotId, pageNum, pageSize }))
  return { rows: list, total }
}

export async function getLandLedgerPage(params) {
  const { list, total } = pageOf(await remote.remoteLandLedger(params))
  if (!Number.isSafeInteger(total) || total < 0) throw new Error('地块台账接口缺少有效的分页总数')
  return { rows: list.map(landFromBackend), total }
}

// 轨迹只返回 plotId。按当前账号可见的地块台账关联片区，保留长整型 ID 的精度。
export async function getLandDistrictIndex() {
  assertLandListAllowed('查询地块片区')
  const rows = await fetchAllRows(
    (pageNum, pageSize) => remote.remoteLandLedger({ pageNum, pageSize }),
    { pageSize: 100, pageUntilShort: true }
  )
  if (rows.__truncated) throw new Error('地块台账未完整加载')
  const index = new Map()
  for (const row of rows) {
    const id = toStringId(row.id)
    if (id && row.district) index.set(id, row.district)
  }
  return index
}

export async function getLandLedgerSummary() {
  const districts = rowsOf(await remote.remoteLandLedgerSummary())
  return {
    districts: districts.map(row => row.district),
    total: districts.reduce((sum, row) => sum + Number(row.plotCount), 0),
    area: districts.reduce((sum, row) => sum + Number(row.area), 0),
    codedCount: districts.reduce((sum, row) => sum + Number(row.codedCount ?? 0), 0),
    demoCount: districts.reduce((sum, row) => sum + Number(row.demoCount ?? 0), 0),
    pendingCount: districts.reduce((sum, row) => sum + Number(row.pendingCount ?? 0), 0)
  }
}

/**
 * 地块台账概览：当前筛选条件（关键字/片区/行政村）下的块数、面积、编码与演示状态汇总，
 * 以及可选的行政村、片区列表（供筛选下拉）。
 * 片区=地块所属部门（sys_dept），行政村=VILLAGE 分组（缺失时后端按地址解析兜底）。
 */
export async function getLandLedgerOverview(params = {}) {
  const data = unwrapData(await remote.remoteLandLedgerOverview(params)) || {}
  const toStats = (list) => (Array.isArray(list) ? list : []).map((item) => ({
    name: String(item?.name ?? ''),
    plotCount: Number(item?.plotCount ?? item?.plot_count ?? 0),
    area: Number(item?.area ?? 0)
  }))
  return {
    total: Number(data.total ?? 0),
    area: Number(data.area ?? 0),
    codedCount: Number(data.codedCount ?? 0),
    demoCount: Number(data.demoCount ?? 0),
    pendingCount: Number(data.pendingCount ?? 0),
    villages: toStats(data.villages),
    districts: toStats(data.districts)
  }
}

/** 片区管理：片区统一为田野通下的二级部门（与地块/账号数据权限同一口径） */
export async function listLandRegions() {
  const data = unwrapData(await remote.remoteLandRegions())
  const rows = Array.isArray(data) ? data : []
  return rows.map((r) => ({
    deptId: String(r?.deptId ?? r?.dept_id ?? ''),
    deptName: String(r?.deptName ?? r?.dept_name ?? ''),
    leader: String(r?.leader ?? ''),
    phone: String(r?.phone ?? ''),
    orderNum: Number(r?.orderNum ?? r?.order_num ?? 0),
    status: String(r?.status ?? '0'),
    plotCount: Number(r?.plotCount ?? r?.plot_count ?? 0),
    plotArea: Number(r?.plotArea ?? r?.plot_area ?? 0),
    userCount: Number(r?.userCount ?? r?.user_count ?? 0)
  }))
}

/** 片区负责人下拉：仅队长角色账号，联系电话由账号带出 */
export async function listLandTeamLeaders() {
  const data = unwrapData(await remote.remoteLandTeamLeaders())
  const rows = Array.isArray(data) ? data : []
  return rows.map((u) => ({
    userId: String(u?.userId ?? ''),
    name: String(u?.name ?? ''),
    phone: String(u?.phone ?? ''),
    deptName: String(u?.deptName ?? '')
  }))
}
export async function createLandRegion(payload) {
  await remote.remoteLandRegionCreate(payload)
}
export async function updateLandRegion(deptId, payload) {
  await remote.remoteLandRegionUpdate(deptId, payload)
}
export async function deleteLandRegion(deptId) {
  await remote.remoteLandRegionDelete(deptId)
}
export async function assignLandRegion(deptId, plotIds) {
  await remote.remoteLandRegionAssign({ deptId, plotIds })
}

/** 行政村字典（VILLAGE 分组）：供地块表单选择所属行政村 */
export async function listLandVillages() {
  const data = unwrapData(await remote.remoteLandVillages())
  const rows = Array.isArray(data) ? data : []
  return rows.map((v) => ({
    code: String(v?.code ?? v?.groupCode ?? ''),
    name: String(v?.name ?? v?.groupName ?? ''),
    plotCount: Number(v?.plotCount ?? 0),
    area: Number(v?.area ?? 0)
  }))
}
/** 新增行政村（自动生成 12 位村编码） */
export async function createLandVillage(villageName) {
  const data = unwrapData(await remote.remoteLandVillageCreate(villageName)) || {}
  return { code: String(data.code ?? ''), name: String(data.name ?? villageName) }
}

/**
 * Dashboard 专用：地块地图明细只取第一页（≤DASHBOARD_LAND_LIMIT），不走 fetchAllRows 的 20 页串行。
 * 仅做字段适配，不附带 __total —— 展示条数不能充当总数；总数由 getDashboardLandCount() 单独提供。
 * 后端 /landPlot 按 create_time DESC 排序（无次级键），这里不假设“最近 N 块”的稳定语义。
 */
export async function listLandsForDashboard(opts = {}) {
  // opts.timeout：调用方可为本次请求传入超时（S14.43B），不传保持原行为
  const config = opts.timeout != null ? { timeout: opts.timeout } : undefined
  const raw = await remote.remoteLandList({ pageNum: 1, pageSize: DASHBOARD_LAND_LIMIT }, config)
  return rowsOf(raw).map(landFromBackend)
}

/**
 * 地块地图共享数据源：与 Dashboard 完全复用同一接口、分页上限和字段适配。
 * 供地块管理页独立加载，避免地图与台账当前页数据耦合。
 */
export async function listLandsForMap(opts = {}) {
  return listLandsForDashboard(opts)
}

/**
 * Dashboard 专用：独立获取地块总数。
 * 优先使用 /landPlot/ledger?current=1&size=1 的后端真实 total；
 * 仅当该接口失败或返回无效 total（非安全整数、负数）时，才回退 /landPlot/ledger/summary；
 * 两条路径都失败时 total 为 null（未知），由页面明确显示“未知”，绝不把请求失败伪装成 0。
 * 返回 { total: number|null, source: 'ledger'|'summary'|null }，不吞掉失败原因（source=null 即失败）。
 */
export async function getDashboardLandCount() {
  try {
    const { total } = await getLandLedgerPage({ pageNum: 1, pageSize: 1 })
    if (Number.isSafeInteger(total) && total >= 0) {
      return { total, source: 'ledger' }
    }
  } catch (err) {
    // ledger 失败：落到 summary 兜底，不伪装成 0
  }
  try {
    const summary = await getLandLedgerSummary()
    if (Number.isSafeInteger(summary.total) && summary.total >= 0) {
      return { total: summary.total, source: 'summary' }
    }
  } catch (err) {
    // summary 也失败：total 保持 null
  }
  return { total: null, source: null }
}

/* ================= 地块边界与分组（S14.3A） =================
 * 仅接入后端已有的只读接口，失败直接抛错，不返回任何兜底假数据。
 * 分组写入接口（POST /landPlot/groups、PUT /landPlot/groups/assignment）依赖
 * field:square:update，该权限串未在 sys_menu 中落地，非管理员无法被授权，本轮不接入。
 */
const BOUNDARY_POSITION_LABELS = {
  INSIDE: '地块内',
  BOUNDARY: '边界上',
  OUTSIDE: '地块外',
  EXCLUDED: '插花地排除区',
  UNAVAILABLE: '边界数据不可用'
}

/** GET /landPlot/boundary/check?plotId&longitude&latitude —— 只读定位判断，后端按归属鉴权 */
export async function checkLandBoundary(plotId, longitude, latitude) {
  if (!plotId) throw new Error('请选择要检查的地块')
  const lng = Number(longitude)
  const lat = Number(latitude)
  if (!Number.isFinite(lng) || !Number.isFinite(lat)) throw new Error('请填写有效的经纬度')
  const payload = await remote.remoteLandBoundaryCheck({ plotId: String(plotId), longitude: lng, latitude: lat })
  // 后端响应为 AjaxResult.data = { plotId, position, inBounds }
  const data = payload?.data || {}
  const position = data?.position || 'UNAVAILABLE'
  return {
    plotId: String(data?.plotId ?? plotId),
    position,
    label: BOUNDARY_POSITION_LABELS[position] || position,
    inBounds: data?.inBounds ?? null
  }
}

/** GET /landPlot/groups?type=VILLAGE|REGION —— 只统计当前账号名下未删除地块 */
export async function listLandGroups(type = 'VILLAGE') {
  const data = unwrapData(await remote.remoteLandGroups({ type }))
  const groups = Array.isArray(data?.groups) ? data.groups : []
  return {
    available: data?.available === true,
    groups: groups.map((g) => ({
      groupType: g.groupType || type,
      // 未分组行的 group_code 为 null
      groupCode: g.groupCode || '',
      groupName: g.groupName || '未分组',
      plotCount: g.plotCount === null || g.plotCount === undefined ? null : Number(g.plotCount),
      totalArea: g.totalArea === null || g.totalArea === undefined ? null : Number(g.totalArea)
    }))
  }
}

/** GET /landPlot/groups/assignments?plotIds=1,2 —— 后端为 @RequestParam List<String> */
export async function listLandGroupAssignments(plotIds = []) {
  const ids = (plotIds || []).map((id) => String(id)).filter(Boolean)
  if (!ids.length) return []
  // axios 默认把数组序列化成 plotIds[]=1，Spring 的 @RequestParam List<String> 无法绑定；
  // 后端支持逗号分隔单值转换为 List，故显式拼接，且地块编号均为数字，不存在逗号歧义。
  const data = unwrapData(await remote.remoteLandGroupAssignments({ plotIds: ids.join(',') }))
  if (!Array.isArray(data)) return []
  return data.map((a) => ({
    plotId: String(a.plotId ?? ''),
    groupType: a.groupType || '',
    groupCode: a.groupCode || '',
    groupName: a.groupName || ''
  }))
}

/**
 * 行政区划五级（真实接口，S14.4A）
 * 后端 LandAddressController：GET /landAddress/getProvince、POST /getCity|getDistrict|getVillage|getHamlet
 * 子级接口请求体为 { code: 上级编码 }，响应 data 为 LandAddress[] { code, name, level, pcode, category }
 * 权限：field:address:check，前端不做任何绕过；失败直接抛错，不返回兜底数据。
 */
export const ADDRESS_LEVELS = ['province', 'city', 'district', 'village', 'hamlet']
const ADDRESS_LEVEL_API = {
  province: () => remote.remoteProvinceList(),
  city: (code) => remote.remoteCityList(code),
  district: (code) => remote.remoteDistrictList(code),
  village: (code) => remote.remoteVillageList(code),
  hamlet: (code) => remote.remoteHamletList(code)
}
// 同层级 + 同上级的结果在一次会话内复用，避免每次打开表单重复请求
const addressOptionCache = new Map()

export async function listAddressLevel(level, parentCode = '') {
  if (!ADDRESS_LEVELS.includes(level)) throw new Error(`不支持的行政区划层级：${level}`)
  if (level !== 'province' && !parentCode) return []
  const cacheKey = `${level}:${parentCode || 'root'}`
  if (addressOptionCache.has(cacheKey)) return addressOptionCache.get(cacheKey)
  const payload = await ADDRESS_LEVEL_API[level](parentCode)
  const rows = (Array.isArray(payload) ? payload : payload?.data) || []
  const options = rows
    .map((row) => ({
      code: row?.code == null ? '' : String(row.code),
      name: row?.name || '',
      level: row?.level,
      pcode: row?.pcode == null ? '' : String(row.pcode)
    }))
    .filter((row) => row.code && row.name)
  addressOptionCache.set(cacheKey, options)
  return options
}
/**
 * 地块矢量导入（真实接口，S12.7）
 * 后端：
 *   POST /landPlot/import/geojson   multipart，file=.geojson/.json，dryRun 默认 true
 *   POST /landPlot/import/shapefile multipart，file=.zip，dryRun 默认 true，encoding 默认 UTF-8
 *   POST /landPlot/import/excel multipart，file=.xlsx/.xls，dryRun 默认 true（Excel 一行一块地，推荐普通用户）
 * 权限：field:square:save；文件上限 10MB（GeoJsonPlotParser.MAX_BYTES）。
 * 响应：AjaxResult.data = { dryRun, databaseChecked, importedCount, totalCount, validCount,
 *        invalidCount, items[{index,plotCode,landName,status,message,plotId}], warnings[] }
 * 存在无效地块时后端返回 code=500 且 data 仍带逐条校验结果，这里透传 result 供页面展示。
 */
export function importLands(file, options = {}) {
  if (!file) return Promise.reject(new Error('请选择要导入的地块文件'))
  const { dryRun = true, encoding = 'UTF-8' } = options
  const isZip = /\.zip$/i.test(file.name)
  const isGeoJson = /\.(geojson|json)$/i.test(file.name)
  const isExcel = /\.(xlsx|xls)$/i.test(file.name)
  if (!isZip && !isGeoJson && !isExcel) {
    return Promise.reject(new Error('仅支持 Excel(.xlsx/.xls)、GeoJSON(.geojson/.json) 或 Shapefile ZIP(.zip) 文件；KML 后端未提供解析'))
  }
  if (file.size > 10 * 1024 * 1024) {
    return Promise.reject(new Error('文件不能超过 10MB'))
  }
  const form = new FormData()
  form.append('file', file)
  const params = isZip ? { dryRun, encoding } : { dryRun }
  const call = isExcel
    ? remote.remoteLandImportExcel(form, params)
    : (isZip ? remote.remoteLandImportShapefile(form, params) : remote.remoteLandImportGeoJson(form, params))
  return call.then(
    (payload) => ({ message: payload.msg, result: payload.data }),
    (err) => {
      const wrapped = new Error(err?.message || '地块导入失败')
      wrapped.code = err?.code
      wrapped.result = err?.payload?.data || null
      throw wrapped
    }
  )
}

/**
 * 地块新增/编辑/删除（S12.7 补齐封装）
 * 后端 POST/PUT /landPlot 为 multipart：landPlot=LandPlotVO 的 JSON 字符串，file=MultipartFile（必填）。
 * 权限：field:square:save / field:square:update（PUT 方法上未见 @PreAuthorize，需后端确认）/ field:square:delete。
 * 注意：页面当前没有新增/编辑/删除入口，本轮仅提供封装，调用方接入前需确认 file 必填与 LandPlotVO 校验规则。
 */
export async function createLand(landPlot, file) {
  const form = new FormData()
  form.append('landPlot', JSON.stringify(landPlot || {}))
  if (file) form.append('file', file)
  return (await remote.remoteLandCreate(form)).msg
}

export async function updateLand(landPlot, file) {
  const form = new FormData()
  form.append('landPlot', JSON.stringify(landPlot || {}))
  if (file) form.append('file', file)
  return (await remote.remoteLandUpdate(form)).msg
}

export async function removeLand(id) {
  return (await remote.remoteLandDelete(id)).msg
}

export async function restoreLand(id) {
  return (await remote.remoteLandRestore(id)).msg
}

/* 地块拆分与合并：预览后按版本确认保存。 */
export async function getLandSplitSource(id) {
  const source = unwrapData(await remote.remoteLandSplitSource(id))
  return { ...source, geometry: JSON.parse(source.geometry) }
}
export async function previewLandSplit(id, line) {
  const preview = unwrapData(await remote.remoteLandSplitPreview(id, line))
  return { ...preview, parts: preview.parts.map(part => ({ ...part, geometry: JSON.parse(part.geometry) })) }
}
export async function splitLand(id, line) {
  return unwrapData(await remote.remoteLandSplit(id, line))
}
export async function getLandBoundary(id) {
  const source = unwrapData(await remote.remoteLandBoundary(id))
  return { ...source, geometry: JSON.parse(source.geometry) }
}
export async function getLandBoundaryVersions(id, before) {
  const versions = unwrapData(await remote.remoteLandBoundaryVersions(id, before))
  return versions.map(version => ({ ...version, geometry: JSON.parse(version.geometry) }))
}
export async function previewLandBoundary(id, change) {
  return unwrapData(await remote.remoteLandBoundaryPreview(id, change))
}
export async function saveLandBoundary(id, change) {
  return unwrapData(await remote.remoteLandBoundarySave(id, change))
}
export async function getLandWorkDefaults(id) {
  return unwrapData(await remote.remoteLandWorkDefaults(id))
}
export async function saveLandWorkDefaults(id, defaults) {
  return unwrapData(await remote.remoteSaveLandWorkDefaults(id, defaults))
}
export async function previewLandMerge(ids) {
  const data = unwrapData(await remote.remoteLandMergePreview({ ids }))
  return { ...data, originals: JSON.parse(data.originals), geometry: JSON.parse(data.geometry) }
}
export async function mergeLands(ids, name, revision) {
  return unwrapData(await remote.remoteLandMerge({ ids, name, revision }))
}
export async function getLandMergeSources(id) {
  return rowsOf(await remote.remoteLandMergeSources(id)).map(row => ({
    ...row, snapshot: JSON.parse(row.snapshot)
  }))
}

/* ================= 农机 / 机手 ================= */
export async function listMachines(params = {}, opts = {}) {
  // opts.timeout：调用方可为全量抓取的每一页传入请求超时（S14.40B），不传则保持原行为
  const cfg = opts.timeout != null ? { timeout: opts.timeout } : undefined
  // 后端 POST /agriculturalMachinery/list 接受的筛选：name / typeId / status(0|1) /
  // phoneNumber / location / cropId / havingGrainCarrier / myAgriculturalMachinery。
  // 注意：前端 type 是“拖拉机/收割机”文案，后端 typeId 是类型表主键，语义不同不可直传；
  //       前端 workStatus 是作业态文案，后端 status 只有 0(上架)/1(下架)，也不可直传。
  // 因此这里只把「关键字」下推为后端 name 模糊查询，其余仍在结果集内前端过滤。
  const body = {}
  if (params.keyword) body.name = params.keyword
  // 分页参数：remoteMachineList(data, pageNum, pageSize) 是位置参数包装，
  // 不能把 { pageNum, pageSize } 对象当第二个参数传入，否则后端收到 pageNum=[object Object]。
  const raw = await fetchAllRows((pageNum, pageSize) => remote.remoteMachineList(body, pageNum, pageSize, cfg))
  const total = raw.__total
  const truncated = raw.__truncated
  let list = raw.map(machineFromBackend)
  if (params.type && params.type !== '全部') list = list.filter((m) => m.type === params.type)
  // 后端无在线/作业状态字段，不支持下推该筛选；上架状态由页面按 available 本地过滤。
  if (params.keyword) {
    const k = params.keyword
    list = list.filter((m) => matchText(m.id, k) || matchText(m.name, k))
  }
  // 真实数据范围以后端权限为准，前端不再按演示角色本地过滤
  return withListMeta(list, total, truncated)
}

export async function getMachine(id) {
  // 后端 AgriculturalMachineryController 无任何 @GetMapping，不存在 GET /agriculturalMachinery/{id}。
  // 复用分页全量抓取后的农机列表按 id 匹配，避免默认单页导致详情找不到
  const list = await listMachines()
  const machine = list.find((m) => str(m.id) === str(id))
  if (!machine) return null
  // 后端无 machineId 关联字段（TrajectoryInfo 只存 phoneNumber），历史作业无真实来源
  return { ...machine, records: [] }
}

/* ================= 作业需求（/farmWork） =================
 *
 * 本段只负责“作业需求”（FarmWork）的查询与发布，数据源为 FarmWorkController（/farmWork）：
 *       POST   /farmWork/list   查询（body=FarmWorkDTO，query=pageNum/pageSize，返回 {rows,total}）
 *       POST   /farmWork/add    新增（@Valid FarmWorkDTO）
 *       PUT    /farmWork        更新（@Valid FarmWorkDTO）
 *       DELETE /farmWork/{id}   下架（status -> NO_LONGER_AVAILABLE=1）
 *   - FarmWorkVO 中【没有】machineId / operatorId / progress / priority 等调度字段。
 *   - 派单能力在 DispatchController（/dispatch，共 10 个端点），封装见本文件下方
 *     “作业调度（/dispatch）”段与 src/api/07-dispatch.js，与作业需求是两套独立数据。
 */

/** 后端 FarmWork status 常量（Constants.AVAILABLE / NO_LONGER_AVAILABLE；list 已排除 DELETE=2） */
export const FARM_WORK_STATUS = {
  AVAILABLE: 0,          // 可接单
  NO_LONGER_AVAILABLE: 1 // 已结束（到期自动结束，或被撤回下架）
}

/** 把页面/其他模块传来的 status 归一成后端 Integer；无法识别时返回 undefined（不下发） */
function toFarmWorkStatus(status) {
  if (status === undefined || status === null || status === '' || status === '全部') return undefined
  const n = Number(status)
  if (Number.isFinite(n) && (n === 0 || n === 1 || n === 2)) return n
  // 兼容旧文案
  if (status === '可接单' || status === '待接单') return FARM_WORK_STATUS.AVAILABLE
  if (status === '已结束' || status === '已完成') return FARM_WORK_STATUS.NO_LONGER_AVAILABLE
  return undefined
}

/**
 * 列表参数 -> FarmWorkDTO。
 * 后端只支持这些条件：name(like) / status(eq) / minArea(ge) / maxArea(le) /
 * endTime(le) / myFarmWork(eq createBy) / orderByCreateTimeDesc /
 * landPlotId[] / cropId[] / workTypeId[] / location[]。
 * 注意：后端【没有】关键字搜索多字段、也没有 machineId/operatorId 过滤，不能凭空构造。
 */
function buildFarmWorkQuery(params = {}) {
  const body = {
    orderByCreateTimeDesc: params.orderByCreateTimeDesc === undefined ? true : !!params.orderByCreateTimeDesc
  }
  // 关键字只能下推到 name（后端唯一支持模糊匹配的文本字段）
  if (params.keyword && String(params.keyword).trim()) body.name = String(params.keyword).trim()
  if (params.name && String(params.name).trim()) body.name = String(params.name).trim()
  const status = toFarmWorkStatus(params.status)
  if (status !== undefined) body.status = status
  if (params.minArea !== undefined && params.minArea !== null && params.minArea !== '') body.minArea = params.minArea
  if (params.maxArea !== undefined && params.maxArea !== null && params.maxArea !== '') body.maxArea = params.maxArea
  if (params.endTime) body.endTime = params.endTime
  if (params.myFarmWork !== undefined && params.myFarmWork !== null) body.myFarmWork = !!params.myFarmWork
  // 查询条件仅在数组非空时下发；ID 类型与非法值在统一适配层处理。
  const pushArray = (key, normalize) => {
    const values = normalize(params[key])
    if (values.length) body[key] = values
  }
  pushArray('landPlotId', toStringIdList)
  pushArray('cropId', toLongIdList)
  pushArray('workTypeId', toLongIdList)
  if (Array.isArray(params.location) && params.location.length) body.location = params.location
  return body
}

/**
 * 查询调度任务列表（真实数据源：POST /farmWork/list）
 * 返回 { list, total }；total 只在后端真的给了 total 时才是数字，否则为 null。
 */
export async function listTasks(params = {}) {
  // S14.53C-7A（FE-1）：finance/未识别角色 fail-closed，不发起农事列表请求（后端 BE-10 无范围）
  assertFarmWorkListAllowed('查询作业需求列表')
  const pageNum = Number(params.pageNum) > 0 ? Number(params.pageNum) : 1
  // 页面未显式分页时取一个足够大的页，保持“一次拿全量”的既有行为
  const pageSize = Number(params.pageSize) > 0 ? Number(params.pageSize) : 1000
  const body = buildFarmWorkQuery(params)
  const payload = await remote.remoteFarmWorkList({ ...body, pageNum, pageSize })
  const { list, total } = pageOf(payload)
  // name/status/workTypeId 等条件均已下推后端，total 与筛选后的服务端分页结果一致。
  return { list: list.map(farmWorkTaskFromBackend), total }
}

/**
 * 列表查询的兼容包装：返回数组。
 * 助手 assistantEngine.js 等历史调用方按数组消费，这里提供数组版本。
 */
export async function listTaskRows(params = {}) {
  const { list } = await listTasks(params)
  return list
}

/**
 * 撤回 / 下架任务 -> DELETE /farmWork/{id}
 * 后端行为：status 置为 NO_LONGER_AVAILABLE(1)，是软下架，不做物理删除。
 * 因此这里明确返回“已下架”语义，不再说“已撤销并通知农机手”（后端没有通知能力）。
 */
export async function revokeTask(id) {
  const taskId = toStringId(id)
  if (!taskId) throw new Error('撤回任务失败：缺少合法的任务 id')
  await remote.remoteFarmWorkDelete(taskId)
  return { id: taskId, message: '任务已下架：状态置为「已结束」，列表不再可接单' }
}

/* ================= 作业调度（/dispatch，10 个真实端点） =================
 * 注意（读触发写）：GET /dispatch/list 与 GET /dispatch/stats 在后端会先执行 markTimeout()，
 * 可能更新派单超时状态，禁止轮询，也不要把它当成纯只读接口。
 * 权限：派单/批量/取消/建议仅 admin；接单/完成由后端校验 assigneeId 本人；
 * 前端按钮显隐不构成权限保障，403 与业务异常必须原样提示后端 msg。
 */

/** 当前登录用户 id（雪花值，按字符串返回） */
function currentDispatchUserId() {
  const userStore = useUserStore()
  return toStringId(userStore.userId ?? userStore.user?.userId)
}

/** 机手 userId 校验：只接受数字字符串，禁止 Number 转换以避免雪花精度丢失 */
function normalizeAssigneeId(value) {
  const raw = value === null || value === undefined ? '' : String(value).trim()
  if (!/^\d+$/.test(raw)) throw new Error('派单失败：机手 userId 非法')
  return raw
}

function normalizeDeadline(value) {
  const raw = value === null || value === undefined ? '' : String(value).trim()
  if (!raw) throw new Error('派单失败：请选择截止时间（格式 yyyy-MM-dd HH:mm:ss）')
  return raw
}

/** 统一取 AjaxResult.data，兼容后端直接返回实体的情况 */
function unwrapData(payload) {
  return payload && typeof payload === 'object' && 'data' in payload ? payload.data : payload
}

/**
 * S14.53C-5E：派单链路 finance 零权限统一门禁（fail-closed）。
 * PRD 正式角色口径：finance 无派单页面、列表、详情、统计及操作权限。
 * 所有 /dispatch 封装在发起真实请求前统一拒绝 finance，不依赖页面按钮显隐或后端菜单下发；
 * admin / team_leader 的既有行为（全量 / 本片区 / 本人过滤）完全不变。
 * 说明：roles 未加载时 isFinance() 返回 false，不改变原有“未加载不额外放行”的行为。
 */
function assertDispatchNotFinance(action) {
  if (isFinance()) {
    throw new Error(`财务人员无权访问派单功能${action ? `：${action}` : ''}`)
  }
}

/* ---------- S14.53C-7A：业务数据读取统一门禁（fail-closed，双层防御的 API 层） ----------
 * 页面级门禁（DispatchBoard / WorkorderList）之外，在数据访问层再拦一次，
 * 防止其他调用方（含未来新增入口）绕过页面直接取全量业务数据。
 * 判断口径与 stores/permission 能力层一致：isAdminUser / isTeamLeader 在角色未加载时
 * 均返回 false，天然 fail-closed；admin / team_leader 的既有行为完全不变。
 * 注意：这是前端入口收敛，不代表后端数据范围已经安全（BE-10/BE-13/轨迹无范围仍待后端修复）。 */

/** 农事作业列表读取门禁：后端 POST /farmWork/list 注解被注释、无数据范围（BE-10），
 *  finance 与未识别角色不加载；team_leader 的片区收敛属后端待办，前端不本地伪造过滤。 */
function assertFarmWorkListAllowed(action) {
  if (isAdminUser() || isTeamLeader()) return
  throw new Error(`当前角色无权访问农事作业数据${action ? `：${action}` : ''}`)
}

/** 地块数据读取门禁：后端地块查询当前对 finance 并入全量分支（BE-13），
 *  finance 与未识别角色不加载；admin / team_leader 保留既有行为（TL 由后端 deptId 过滤）。 */
function assertLandListAllowed(action) {
  if (isAdminUser() || isTeamLeader()) return
  throw new Error(`当前角色无权访问地块数据${action ? `：${action}` : ''}`)
}

/** 有效轨迹列表读取门禁：后端 POST /effectiveTrajectory/conditions 仅 hasPermi、无数据范围，
 *  finance 与未识别角色不加载全量轨迹；admin / team_leader 保留既有行为。 */
function assertTrajectoryListAllowed(action) {
  if (isAdminUser() || isTeamLeader()) return
  throw new Error(`当前角色无权访问有效轨迹数据${action ? `：${action}` : ''}`)
}

/** 复核申请列表读取门禁：与轨迹查询分属不同权限——轨迹查询 trajectory:effective:search，
 *  复核写操作 agri:reviewRequest:review（初核，admin/team_leader）与 agri:reviewRequest:final
 *  （终审，admin），两者不混用；后端 /reviewRequest/list 当前无注解（BE），
 *  finance 与未识别角色不加载复核数据。写操作门禁仍由调用方与后端注解保证。 */
function assertReviewListAllowed(action) {
  if (isAdminUser() || isTeamLeader()) return
  throw new Error(`当前角色无权访问复核申请数据${action ? `：${action}` : ''}`)
}

/* ---------- S14.53C-8B：结算域统一门禁（fail-closed，补齐 C-8A 审计的 FE-1） ----------
 * 口径（PRD 已确认）：
 *   读取   listStatements / getStatement / getStatementItems / listPriceRules …… admin + team_leader + finance
 *   写入   generateStatements / confirmStatement / exportSettlementFile ………………… admin + finance
 *   改价   createPriceRule / updatePriceRule / removePriceRules …………………… 仅 admin
 * 说明：
 *  - team_leader 可查看后端按片区返回的结算数据（SettlementServiceImpl.applyDataScope），
 *    但不得生成、确认、标记付款、导出；后端 assertSettlementWritable 为第二道边界。
 *  - company_admin / operator 不加入任何允许名单（与 permission.js ADMIN_ROLE_KEYS 一致）；
 *    角色未加载时三个判断均返回 false，天然 fail-closed。
 *  - 本门禁只拦前端入口，不代表后端数据范围已安全（BE-13/14/16 仍待后端修复）。 */
function assertSettlementReadAllowed(action) {
  if (isAdminUser() || isTeamLeader() || isFinance()) return
  throw new Error(`当前角色无权访问结算数据${action ? `：${action}` : ''}`)
}

function assertSettlementWriteAllowed(action) {
  if (isAdminUser() || isFinance()) return
  throw new Error(`团队负责人无权执行结算写操作${action ? `：${action}` : ''}`)
}

function assertPriceRuleWriteAllowed(action) {
  if (isAdminUser()) return
  throw new Error(`当前角色无权维护单价规则${action ? `：${action}` : ''}`)
}

/**
 * 派单列表：GET /dispatch/list
 * 数据范围依据（S14.53C-5C，后端 DispatchService.applyDataScope 已只读核实）：
 * - 全量角色（admin / 技术超管，isAdminUser）：不注入本人 assigneeId，可传 assigneeId 精确过滤或不传查全部。
 * - 生产队长（team_leader，isTeamLeader）：不注入本人 assigneeId，数据范围交给后端 Service 的
 *   in(assignee_id, 本片区机手 id) 条件；页面显式传入的 assigneeId 仍作为过滤，与片区条件求交集后不会越片区。
 *   （历史缺陷：前端曾对非 admin 一律注入本人 id，与后端片区条件求交集后只剩本人，导致队长看不到片区派单。）
 * - finance：S14.53C-5E 起由 assertDispatchNotFinance() 在函数入口直接拒绝，不再走到本人过滤分支；
 *   后端 applyDataScope 对 finance 直接 return（不加范围），前端必须 fail-closed，绝不放行任何派单查询。
 * - operator / 其他非管理角色：保留注入本人 assigneeId（fail-closed），不因缺少管理角色扩大数据范围。
 * - 需注入本人时缺少 userId 直接抛错，绝不发起无条件查询。
 */
export async function listDispatches(params = {}) {
  assertDispatchNotFinance('查询派单列表')
  const query = {
    pageNum: Number(params.pageNum) > 0 ? Number(params.pageNum) : 1,
    pageSize: Number(params.pageSize) > 0 ? Number(params.pageSize) : 10
  }
  if (params.status) query.status = params.status
  if (params.farmWorkId) query.farmWorkId = toStringId(params.farmWorkId)
  if (isAdminUser() || isTeamLeader()) {
    // admin 全量 / team_leader 本片区：均不注入本人 id。
    // team_leader 的片区边界由后端 applyDataScope 保证，前端不重复、不覆盖其数据范围。
    if (params.assigneeId) query.assigneeId = toStringId(params.assigneeId)
  } else {
    // operator / 其他非管理角色：本人过滤，fail-closed。
    // finance 已在函数入口 assertDispatchNotFinance() 直接拒绝，不会进入此分支。
    const userId = currentDispatchUserId()
    if (!userId) throw new Error('未获取到当前登录用户，无法查询个人派单')
    query.assigneeId = userId
  }
  const payload = await dispatchApi.getDispatchList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(workDispatchFromBackend), total }
}

/** 派单详情：GET /dispatch/{id} */
export async function getDispatch(id) {
  assertDispatchNotFinance('查询派单详情')
  const dispatchId = toStringId(id)
  if (!dispatchId) throw new Error('查询派单详情失败：缺少合法的派单 id')
  const data = unwrapData(await dispatchApi.getDispatchById(dispatchId))
  // 后端 selectById 找不到时抛业务异常；这里防御 data 为 null 时适配器读属性报错
  if (!data || typeof data !== 'object') throw new Error('查询派单详情失败：后端未返回派单记录')
  return workDispatchFromBackend(data)
}

/** 单选派单：POST /dispatch（仅 admin） */
export async function dispatchOne(payload = {}) {
  assertDispatchNotFinance('新建派单')
  const farmWorkId = toStringId(payload.farmWorkId)
  if (!farmWorkId) throw new Error('派单失败：请选择作业需求')
  const body = {
    farmWorkId,
    assigneeId: normalizeAssigneeId(payload.assigneeId),
    deadline: normalizeDeadline(payload.deadline)
  }
  // 指定农机与派单单价必须随单提交，否则结算拿不到议价、也无法追溯是哪台车作业
  const machineId = toStringId(payload.machineId)
  if (machineId) body.machineId = machineId
  const unitPrice = optionalNum(payload.unitPrice)
  if (unitPrice !== null && unitPrice > 0) body.unitPrice = unitPrice
  if (payload.remark) body.remark = String(payload.remark)
  const res = await dispatchApi.postDispatch(body)
  return { ...workDispatchFromBackend(unwrapData(res)), message: res?.msg || '' }
}

/**
 * 批量派单：POST /dispatch/batch（仅 admin）
 * 后端任一子单失败会整体报错，且已成功的子单不回滚，
 * 调用方必须提示“可能已部分成功，请刷新列表核对”并重新加载列表与统计。
 */
export async function dispatchBatch(payload = {}) {
  assertDispatchNotFinance('批量派单')
  const farmWorkIds = toStringIdList(payload.farmWorkIds)
  if (!farmWorkIds.length) throw new Error('批量派单失败：请至少选择一条作业需求')
  const body = {
    farmWorkIds,
    assigneeId: normalizeAssigneeId(payload.assigneeId),
    deadline: normalizeDeadline(payload.deadline)
  }
  const machineId = toStringId(payload.machineId)
  if (machineId) body.machineId = machineId
  const unitPrice = optionalNum(payload.unitPrice)
  if (unitPrice !== null && unitPrice > 0) body.unitPrice = unitPrice
  if (payload.remark) body.remark = String(payload.remark)
  const res = await dispatchApi.postDispatchBatch(body)
  const list = rowsOf(unwrapData(res)).map(workDispatchFromBackend)
  return { list, count: list.length, message: res?.msg || '' }
}

/** 接单：PUT /dispatch/{id}/accept（仅 assigneeId 本人） */
export async function acceptDispatch(id) {
  assertDispatchNotFinance('接单')
  const dispatchId = toStringId(id)
  if (!dispatchId) throw new Error('接单失败：缺少合法的派单 id')
  await dispatchApi.putDispatchAcceptById(dispatchId)
  return { id: dispatchId }
}

/** 完成：PUT /dispatch/{id}/complete（仅 assigneeId 本人，须先接单） */
export async function completeDispatch(id) {
  assertDispatchNotFinance('完成派单')
  const dispatchId = toStringId(id)
  if (!dispatchId) throw new Error('完成派单失败：缺少合法的派单 id')
  await dispatchApi.putDispatchCompleteById(dispatchId)
  return { id: dispatchId }
}

/** 取消：PUT /dispatch/{id}/cancel（仅 admin） */
export async function cancelDispatch(id) {
  assertDispatchNotFinance('取消派单')
  const dispatchId = toStringId(id)
  if (!dispatchId) throw new Error('取消派单失败：缺少合法的派单 id')
  await dispatchApi.putDispatchCancelById(dispatchId)
  return { id: dispatchId }
}

/** 刷新超时：POST /dispatch/timeout（后端允许登录用户调用，前端仅向 admin 展示入口） */
export async function refreshDispatchTimeout() {
  assertDispatchNotFinance('刷新超时状态')
  const res = await dispatchApi.postDispatchTimeout()
  const count = Number(unwrapData(res))
  return { count: Number.isFinite(count) ? count : 0, message: res?.msg || '' }
}

/**
 * 派单完成率统计：GET /dispatch/stats（S15.4 队长对接）
 * 后端 DispatchController.stats() 注解为 hasAnyRoles('admin,company_admin,team_leader,operator')，
 * 且 DispatchService.completionStats() 已按 LoginScope.applyDataScope 过滤：
 *   - admin/全量角色：全平台统计；
 *   - team_leader：仅本片区机手（assigneeId in 本片区用户）的派单统计；
 *   - 其他角色（operator）：后端按本人过滤。
 * 因此该接口返回的是“当前账号数据范围内的真实统计”，不是不可细分的全局口径。
 * 前端仅对 finance（assertDispatchNotFinance）与 operator/未识别角色 fail-closed；
 * admin 与 team_leader 放行，队长的片区边界由后端 applyDataScope 保证，前端不本地伪造过滤。
 */
export async function getDispatchStats() {
  assertDispatchNotFinance('查询派单统计')
  if (!isAdminUser() && !isTeamLeader()) {
    throw new Error('派单统计仅管理员与片区负责人可用')
  }
  const data = unwrapData(await dispatchApi.getDispatchStats()) || {}
  return {
    total: Number(data.total) || 0,
    completed: Number(data.completed) || 0,
    accepted: Number(data.accepted) || 0,
    dispatched: Number(data.dispatched) || 0,
    timeout: Number(data.timeout) || 0,
    cancelled: Number(data.cancelled) || 0,
    completionRate: optionalNum(data.completionRate),
    timeoutRate: optionalNum(data.timeoutRate)
  }
}

/**
 * 调度建议：GET /dispatch/suggestion（仅 admin）
 * operatorCandidates 是后端基于全量用户的评估结果，未按机手角色过滤：
 * 原样返回，调用方必须标注说明，不得前端过滤或伪造机手数据。
 */
export async function getDispatchSuggestions() {
  assertDispatchNotFinance('查询调度建议')
  const data = unwrapData(await dispatchApi.getDispatchSuggestion()) || {}
  const strList = (v) => (Array.isArray(v) ? v.filter((x) => x !== null && x !== undefined && x !== '') : [])
  const pendingTasks = (Array.isArray(data.pendingTasks) ? data.pendingTasks : []).map((t) => ({
    ...t,
    farmWorkId: toStringId(t.farmWorkId),
    plotId: toStringId(t.plotId)
  }))
  const operatorCandidates = (Array.isArray(data.operatorCandidates) ? data.operatorCandidates : []).map((o) => ({
    ...o,
    userId: toStringId(o.userId)
  }))
  return {
    pendingTasks,
    operatorCandidates,
    machineryOptions: Array.isArray(data.machineryOptions) ? data.machineryOptions : [],
    recommendations: strList(data.recommendations),
    dataGaps: strList(data.dataGaps)
  }
}

/**
 * 派单可选农机：GET /dispatch/machine-options
 * 仅返回上架农机，并带 occupied/dispatchNo/assigneeNick；占用项前端禁用。
 */
export async function listDispatchMachineOptions(assigneeId) {
  assertDispatchNotFinance('查询派单可选农机')
  // 片区规则：传了机手就只返回该机手所在片区的农机
  const data = unwrapData(await dispatchApi.getDispatchMachineOptions(assigneeId ? { assigneeId } : undefined))
  const rows = Array.isArray(data) ? data : (Array.isArray(data?.rows) ? data.rows : [])
  return rows.map((m) => ({
    id: toStringId(m.id),
    name: m.name || m.id || '',
    typeId: toStringId(m.typeId),
    occupied: m.occupied === true || m.occupied === 1 || m.occupied === 'true',
    dispatchNo: m.dispatchNo || '',
    assigneeNick: m.assigneeNick || '',
    deadline: m.deadline || ''
  })).filter((m) => m.id)
}

/**
 * 批量派单：后端 batch 接口仅支持 farmWorkIds，不支持地块 id 数组；
 * 前端无调用方（Agent 对话审批已切跳转业务页），死导出保留位置以便后端接口补齐后接入。
 */

/**
 * 新建调度任务 -> POST /farmWork/add
 * 必填（后端 @Valid）：name / area / endTime / phoneNumber
 * 后端还有一条业务校验：endTime 必须晚于当前时间，否则返回 code=500「截止时间不得小于当前时间」。
 * 注意：后端不接收 machineId / operatorId / priority / note，提交它们不会报错但也不会被保存，
 * 因此这里显式不发送，避免“看起来派了农机其实没存”。
 */
export async function createTask(payload = {}) {
  const body = {
    name: payload.name,
    area: payload.area,
    endTime: payload.endTime,
    phoneNumber: payload.phoneNumber,
    landPlotId: toStringIdList(payload.landPlotId),
    cropId: toLongIdList(payload.cropId),
    workTypeId: toLongIdList(payload.workTypeId)
  }
  // 后端 add 只返回 AjaxResult.success()，不回传新 id；新增后需重新查询列表才能拿到真实 id
  await remote.remoteFarmWorkAdd(body)
  return { ok: true, message: '作业需求已发布' }
}

/**
 * 修改调度任务 -> PUT /farmWork
 * 同样要求 name / area / endTime / phoneNumber 齐全，并带上 id。
 * 用于“调整截止时间 / 面积 / 联系方式”等后端真实支持的字段。
 */
export async function updateTask(payload = {}) {
  const id = toStringId(payload.id)
  if (!id) throw new Error('修改任务失败：缺少合法的任务 id')
  const body = {
    id,
    name: payload.name,
    area: payload.area,
    endTime: payload.endTime,
    phoneNumber: payload.phoneNumber,
    // 更新会删除并重建关联，空数组必须保留，既支持清空关联，也避免 DTO 对 null 执行 forEach。
    landPlotId: toStringIdList(payload.landPlotId),
    cropId: toLongIdList(payload.cropId),
    workTypeId: toLongIdList(payload.workTypeId)
  }
  await remote.remoteFarmWorkUpdate(body)
  return { ok: true, message: '作业需求已更新' }
}

/**
 * 作业类型字典 -> GET /fieldWork/listUnique（WorkType：id / workName）
 * 页面原先从 @/mock 的 org.workTypes 取 5 个写死的文案，本次改为真实字典。
 * 该接口带 @PreAuthorize('field:work:check')，无权限时后端返回 code=403，页面需给出空态提示。
 */
export async function listWorkTypes() {
  const payload = await remote.remoteWorkTypeList()
  return rowsOf(payload).map((r) => ({
    id: toStringId(r.id),
    name: r.workName || r.name || ''
  })).filter((w) => w.id && w.name)
}

/* ================= 作业单 / 轨迹 =================
 * 口径说明：后端没有作业单（WorkOrder）表与接口。本函数返回的是
 * POST /effectiveTrajectory/conditions 的有效轨迹记录，经 workorderFromBackend
 * 映射成页面所需的视图字段（id 由轨迹 id 派生）。它只能作为“有效作业轨迹”展示，
 * 不得用于作业单数量、完成率等业务统计，也不代表已结算作业单。
 */
export async function listWorkorders(params = {}, opts = {}) {
  // S14.53C-7A（FE-2）：finance/未识别角色 fail-closed，不发起有效轨迹请求（后端仅 hasPermi 无范围）
  assertTrajectoryListAllowed('查询有效轨迹列表')
  const query = {}
  // opts.timeout：调用方可为全量抓取的每一页传入请求超时（S14.40B），不传则保持原行为
  const cfg = opts.timeout != null ? { timeout: opts.timeout } : undefined
  for (const key of ['localDate', 'beginTime', 'endTime', 'workType', 'address', 'phone']) {
    if (params[key] !== undefined && params[key] !== null && params[key] !== '') query[key] = params[key]
  }
  // 按后端分页全量抓取，避免固定 pageSize=1000 截断后被当作完整统计
  const raw = await fetchAllRows((pageNum, pageSize) => remote.remoteEffectiveTrajectory({ ...query, pageNum, pageSize }, cfg))
  const total = raw.__total
  const truncated = raw.__truncated
  let list = raw.map(workorderFromBackend)
  if (params.status && params.status !== '全部') list = list.filter((w) => w.status === params.status)
  // 片区由核算页按地块台账关联，避免按地址推断。
  if (params.keyword) list = list.filter((w) => matchText(w.id, params.keyword) || matchText(w.location, params.keyword))
  // 真实数据范围以后端权限为准，前端不再按演示角色本地过滤
  return withListMeta(list, total, truncated)
}

export async function getWorkorder(id, preloadedList = null) {
  if (preloadedList && Array.isArray(preloadedList)) {
    const hit = preloadedList.find((w) => w.id === id)
    if (hit) return hit
  }
  // 与 listWorkorders 相同：数据源为有效轨迹，不是独立作业单详情接口。
  const list = await listWorkorders()
  return list.find((w) => w.id === id) || null
}

/* ================= 农机最近作业位置（S14.44C） =================
 * 依据 S14.44A / S14.44B-1 只读源码审计结论：
 *  - 轨迹表 trajectory_info.phoneNumber 就是 App 登录账号 user_name；
 *    农机侧唯一可靠关联键是 AgriculturalMachineryVO.createBy（后端由 userId 转成的 user_name），
 *    自填联系人 phoneNumber 不能作为关联键。
 *  - POST /effectiveTrajectory/conditions：phone 为单值等值过滤、无批量接口；
 *    phone 非空时仅 admin 可查他人（Controller 403 门禁）；权限 trajectory:effective:search
 *    对超管由通配权限 *:*:* 覆盖。
 *  - 后端固定 orderByDesc(createdTime)（轨迹“生成”时间倒序）。
 *    因此 pageSize 只覆盖生成时间最新的 N 条，调用方不得声称拿到“全局最新轨迹”；
 *    最新作业位置必须由调用方按轨迹点自身 time 判断 —— 轨迹的 startTime/endTime
 *    是生成轨迹时的查询窗口、createdTime 是生成时刻，均不代表作业发生时间（S14.44A）。
 */
export async function listRecentTrajectoriesByPhone(phone, opts = {}) {
  const account = str(phone).trim()
  if (!account) throw new Error('缺少发布账号，无法关联作业轨迹')
  // opts.timeout：调用方为每个账号的请求传入超时（S14.43B 起的逐请求超时口径），不传保持原行为
  const cfg = opts.timeout != null ? { timeout: opts.timeout } : undefined
  const payload = await remote.remoteEffectiveTrajectory(
    { phone: account, pageNum: opts.pageNum ?? 1, pageSize: opts.pageSize ?? 3 },
    cfg
  )
  // 后端 total==0 时返回 AjaxResult.success("没查询到数据")，无 data 字段 → rowsOf 得空数组
  return rowsOf(payload).map((row) => {
    // 复用既有轨迹点解析：过滤非法经纬度，输出 track=[[lng,lat]] 与 trackTimes（一一对应，WGS84 原始坐标）
    const parsed = trajectoryPointsFromBackend(row.points)
    return {
      trajectoryInfoId: toStringId(row.trajectoryInfoId),
      phoneNumber: str(row.phoneNumber),
      // 以下三个时间字段仅原样保留备查，禁止用于判断作业位置新旧（见上方说明）
      startTime: row.startTime ?? '',
      endTime: row.endTime ?? '',
      createdTime: row.createdTime ?? '',
      track: parsed.track,
      trackTimes: parsed.trackTimes
    }
  })
}

/* ================= 复核申请 ================= */
export async function listReviewRequests(params = {}) {
  // S14.53C-7A（FE-2）：复核列表读取与轨迹查询分属不同权限，单独门禁（见 assertReviewListAllowed 注释）
  assertReviewListAllowed('查询复核申请列表')
  const realFn = async () => {
    const payload = await remote.remoteReviewList(params)
    return rowsOf(payload).map(reviewRequestFromBackend)
  }
  // 复核无 mock 兜底；空数组代表无复核申请。
  if (String(import.meta.env.VITE_APP_USE_REAL_API ?? 'true') === 'false') return []
  return realFn()
}

/**
 * 对指定轨迹完整走复核流程。
 * 后端流程（ReviewRequestServiceImpl）：
 *   1. POST /reviewRequest 提交申请（body 带 trajectoryInfoId，后端自动回填轨迹信息）
 *   2. PUT  /reviewRequest/initial  队长初核（param: ReviewRequest.id / pass / comment）
 *   3. PUT  /reviewRequest/final    管理员终审（同上）
 *
 * 当前页面定位为"队长初核通过"与"驳回退回"两个动作，因此默认走 initial 分支。
 * 若该轨迹尚未存在复核申请，则先提交一条初核申请，再立即执行初核。
 */
/**
 * 提交轨迹面积复核申请（机手异议 → 队长初核 → 管理员终审 的第一步）。
 *
 * 后端 POST /reviewRequest：body 传 trajectoryInfoId，后端自动回填
 * phoneNumber / plotId / workType / systemArea；claimedArea 为机手主张的面积，
 * reason 为异议原因。返回成功后需重新拉取 /reviewRequest/list 才能看到新复核单。
 */
/**
 * 终审通过后采纳机手主张面积：POST /reviewRequest/{id}/apply-area（仅 admin）。
 * 把作业单有效面积改写为主张面积；不改动已生成的历史结算单。
 */
export async function applyReviewClaimedArea(reviewId) {
  if (!reviewId) throw new Error('缺少复核单号')
  await remote.remoteReviewApplyArea(reviewId)
  return { ok: true }
}
export async function submitReviewRequest(trajectoryInfoId, claimedArea, reason) {
  const payload = { trajectoryInfoId }
  if (claimedArea !== null && claimedArea !== undefined && claimedArea !== '') {
    payload.claimedArea = Number(claimedArea)
  }
  if (reason) payload.reason = String(reason).trim()
  await remote.remoteReviewSubmit(payload)
  return { ok: true }
}
export async function reviewWorkorder(trajectoryInfoId, action, note = '') {
  const pass = action === 'pass'
  // 先查复核单是否已存在
  let reviewId = null
  let reviewList = []
  try { reviewList = await listReviewRequests({ pageNum: 1, pageSize: 1000 }) } catch { reviewList = [] }
  const hit = reviewList.find((r) => r.trajectoryInfoId === trajectoryInfoId)
  if (hit) {
    reviewId = hit.id
  } else {
    // 不存在 → 提交初核申请
    const submitPayload = await remote.remoteReviewSubmit({
      trajectoryInfoId,
      reason: note || (pass ? '队长审核通过' : '队长审核驳回')
    })
    // 后端 submit 返回空 success，没有直接返回复核单主键；重新查一次
    reviewList = await listReviewRequests({ pageNum: 1, pageSize: 1000 })
    const fresh = reviewList.find((r) => r.trajectoryInfoId === trajectoryInfoId)
    if (!fresh) throw new Error('复核申请已提交但未查询到对应复核单')
    reviewId = fresh.id
  }
  // 执行初核（队长角色）
  await remote.remoteReviewInitial(reviewId, pass, note || (pass ? '队长审核通过' : '队长审核驳回'))
  return { id: trajectoryInfoId, reviewId, action, note, message: pass ? '初核通过，已进入终审队列' : '已驳回并退回片区重新处理' }
}

/** 原始轨迹只使用真实接口；无数据返回空轨迹，不生成模拟点位。 */
export async function getOriginalTrajectory({ phone, startTime, endTime } = {}) {
  if (!phone || !startTime || !endTime) {
    throw new Error('查询原始轨迹需要手机号、开始时间和结束时间')
  }
  const payload = await remote.remoteOriginalTrajectory({ phone, startTime, endTime })
  return trajectoryPointsFromBackend(rowsOf(payload))
}

/* ================= 结算 ================= */
/**
 * 结算列表筛选：后端 SettlementServiceImpl.selectList 支持
 *   settlementNo LIKE、phoneNumber EQ、periodType EQ、status EQ。
 * 返回 TableDataInfo (List + total)；periodType=1 月 / 2 季；status 0 已生成 / 1 已确认 / 2 已付款。
 */
/**
 * 机手下拉选项（生成结算单用）：GET /settlement/operators，
 * 返回全部机手（不按片区过滤），包含 userName（手机号）和 nickName。
 */
export async function listSettlementOperators() {
  const payload = await remote.remoteSettlementOperators()
  const rows = Array.isArray(payload?.data) ? payload.data : (Array.isArray(payload) ? payload : [])
  return rows.map((r) => ({
    userId: r.userId != null ? String(r.userId) : '',
    userName: r.userName || '',
    nickName: r.nickName || '',
    phoneNumber: r.phoneNumber || r.userName || ''
  }))
}

export async function listStatements(params = {}) {
  // S14.53C-8B（FE-1）：结算读取门禁（admin/TL/finance），未知角色 fail-closed
  assertSettlementReadAllowed('查询结算单列表')
  const query = { ...pageQuery(params) }
  if (params.settlementNo) query.settlementNo = params.settlementNo
  if (params.phoneNumber) query.phoneNumber = params.phoneNumber
  if (params.periodType !== undefined && params.periodType !== null && params.periodType !== '') query.periodType = Number(params.periodType)
  if (params.status !== undefined && params.status !== null && params.status !== '') query.status = Number(params.status)
  const payload = await remote.remoteSettlementList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(statementFromBackend), total }
}

/** 结算单详情：后端 GET /settlement/{id}，参数为结算单 Long 主键（已序列化为字符串） */
export async function getStatement(id, preloadedList = null) {
  // S14.53C-8B（FE-1）：结算详情读取与列表同口径
  assertSettlementReadAllowed('查询结算单详情')
  if (preloadedList && Array.isArray(preloadedList)) {
    // 优先用已经加载的列表数据；避免每次重扫一遍全量
    const hit = preloadedList.find((s) => s.id === id || String(s.raw?.id) === String(id))
    if (hit) return hit
  }
  // 兜底走独立详情接口；调用方须传结算单 Long 主键（VM 的 settlementId / raw.id），不能传业务单号 settlementNo
  const payload = await remote.remoteSettlementDetail(id)
  const item = rowsOf(payload)[0] || (payload && typeof payload === 'object' && !Array.isArray(payload) ? payload : null)
  return item ? statementFromBackend(item) : null
}

/** 结算明细：后端 GET /settlement/items/{id}，参数结算单 Long 主键 */
export async function getStatementItems(id) {
  // S14.53C-8B（FE-1）：结算明细读取同口径（assistantEngine T08 已先过工具门禁）
  assertSettlementReadAllowed('查询结算单明细')
  const payload = await remote.remoteSettlementItems(id)
  return rowsOf(payload).map(settlementItemFromBackend)
}

/**
 * 生成结算单：后端 POST /settlement/generate
 *   4 个 RequestParam 都是必填：
 *     periodType(Short: 1 月 / 2 季)
 *     periodStart(LocalDate ISO 格式 yyyy-MM-dd)
 *     periodEnd(LocalDate)
 *     phoneNumber(机手手机号)
 * 后端会：
 *   1. 校验周期 + 手机号，可随时开单（不限制同周期只能一张）
 *   2. 查周期内该机手 status=1 的已完成轨迹 TrajectoryInfo，排除已进入任意结算单的作业
 *   3. 按轨迹 workType + 启用 PricingRule 匹配单价
 *   4. 生成本次 Settlement + 多条 SettlementItem；没有未结清作业时拒绝且不落空单
 * 返回生成后的 Settlement 实体。
 */
export async function generateStatements({ periodType, periodStart, periodEnd, phoneNumber } = {}) {
  // S14.53C-8B（FE-1）：结算生成仅 admin/finance，team_leader 与未知角色拒绝
  assertSettlementWriteAllowed('生成结算单')
  if (!phoneNumber) throw new Error('机手手机号必填')
  if (!periodType) throw new Error('结算周期类型必填')
  if (!periodStart || !periodEnd) throw new Error('结算周期起止日期必填')
  const payload = await remote.remoteSettlementGenerate({ periodType: Number(periodType), periodStart, periodEnd, phoneNumber })
  const result = payload?.data || payload
  const period = `${periodStart} ~ ${periodEnd}`
  const count = 1
  const amount = result?.totalAmount ?? 0
  return { period, periodType, periodStart, periodEnd, phoneNumber, count, amount, message: `已为 ${phoneNumber} 生成 ${period} 结算单` }
}

/**
 * 补差结算：按当前有效面积与已结算金额的差额生成一张补差结算单。
 * 只新增，不修改原有结算单（含已付款单据）。
 */
export async function generateSupplementStatement({ periodType, periodStart, periodEnd, phoneNumber } = {}) {
  assertSettlementWriteAllowed('生成补差结算单')
  if (!phoneNumber) throw new Error('机手手机号必填')
  if (!periodStart || !periodEnd) throw new Error('结算周期起止日期必填')
  const payload = await remote.remoteSettlementSupplement({ periodType: Number(periodType || 1), periodStart, periodEnd, phoneNumber })
  const result = payload?.data || payload
  const amount = result?.totalAmount ?? 0
  const area = result?.totalArea ?? 0
  return {
    period: `${periodStart} ~ ${periodEnd}`,
    phoneNumber,
    amount,
    area,
    settlementNo: result?.settlementNo || '',
    message: `已生成补差结算单：面积差 ${area} 亩，金额差 ${amount} 元`
  }
}

/**
 * 结算状态更新：后端 PUT /settlement/status
 *   RequestParam id(结算单 Long 主键) + status(Short: 0=已生成 / 1=已确认 / 2=已付款)
 */
export async function confirmStatement(id, status) {
  // S14.53C-8B（FE-1）：确认/标记付款仅 admin/finance（后端 assertSettlementWritable 为第二道）
  assertSettlementWriteAllowed(Number(status) === 2 ? '标记结算单已付款' : '确认结算单')
  await remote.remoteSettlementConfirm(id, Number(status))
  return { id, status }
}

/**
 * 单价规则列表：后端 GET /pricingRule/list
 * 扣减规则后端无对应表与接口，S14.41B 已删除前端占位页签，不再返回 deductions 字段。
 */
export async function listPriceRules(params = {}) {
  // S14.53C-8B（FE-1）：单价规则读取属结算只读范围
  assertSettlementReadAllowed('查询单价规则')
  const payload = await remote.remotePriceRuleList(pageQuery(params))
  const { list, total } = pageOf(payload)
  return { rules: list.map(priceRuleFromBackend), total }
}

/**
 * 更新单价规则：后端 PUT /pricingRule @RequestBody PricingRule
 * PricingRule 真实字段（PricingRule.java / pricing_rule 表）：
 *   id / ruleName / workType(Long) / unitPrice(BigDecimal) / minArea / maxArea / status(0 启用 1 停用)
 * 后端没有 price、grade、effectiveDate：请求体必须携带 ruleName 与 unitPrice，否则单价不会更新。
 * 本轮只做契约修复，不主动调用该接口验证（不执行真实写操作）。
 */
export async function updatePriceRule(rule = {}) {
  // S14.53C-8B（FE-1）：单价规则维护属管理职责，仅 admin（页面 canManagePriceRule 同口径）
  assertPriceRuleWriteAllowed('修改单价规则')
  const body = {
    id: rule.id,
    ruleName: rule.ruleName ?? rule.name ?? '',
    workType: rule.workType === '' || rule.workType === null || rule.workType === undefined ? null : Number(rule.workType),
    unitPrice: optionalNum(rule.unitPrice ?? rule.price),
    minArea: optionalNum(rule.minArea),
    maxArea: rule.maxArea === null || rule.maxArea === undefined || rule.maxArea === '' ? null : optionalNum(rule.maxArea),
    status: Number(rule.status === '停用' ? 1 : rule.status === '启用' ? 0 : rule.status)
  }
  await remote.remotePriceRuleUpdate(body)
  return { id: body.id, message: '单价规则已更新，已记录审计日志' }
}

/**
 * 新增单价规则（S13.3）
 * POST /pricingRule，Body = PricingRule：ruleName / workType / unitPrice / minArea / maxArea / status
 * 权限：agri:pricingRule:add（后端强制，前端按钮不构成绕过）
 */
export async function createPriceRule(rule = {}) {
  // S14.53C-8B（FE-1）：新增单价规则仅 admin
  assertPriceRuleWriteAllowed('新增单价规则')
  const body = {
    ruleName: String(rule.ruleName ?? rule.name ?? '').trim(),
    workType: rule.workType === '' || rule.workType === null || rule.workType === undefined ? null : Number(rule.workType),
    unitPrice: optionalNum(rule.unitPrice ?? rule.price),
    minArea: optionalNum(rule.minArea),
    maxArea: rule.maxArea === null || rule.maxArea === undefined || rule.maxArea === '' ? null : optionalNum(rule.maxArea),
    status: Number(rule.status === '停用' ? 1 : rule.status === '启用' ? 0 : (rule.status ?? 0))
  }
  const payload = await remote.remotePriceRuleCreate(body)
  return { message: payload?.msg || '单价规则已创建' }
}

/* ================= 报表（B-13/B-14 主报表） ================= */
export async function getReport(dimension = 'week', range, filters = {}) {
  // 报表数据范围门禁。后端 /report/statistics 的口径：
  //   admin / company_admin → 全平台；team_leader → 本片区手机号集合；
  //   finance → 全平台（与 sys_role.data_scope=1 及结算/单价口径一致，方案 A 已确认）；
  //   其余未识别角色 fail-closed。财务按 PRD「报表与效率分析：受限」可见主报表，
  //   但 Report.vue 的全国省份下钻仍仅 admin 加载。
  if (!isAdminUser() && !isTeamLeader() && !isFinance()) {
    throw new Error('当前角色没有统计报表数据权限（仅管理员、片区负责人与财务可用）')
  }
  // S14.23B：已删除原演示兜底分支。该分支在 VITE_APP_USE_REAL_API=false 时执行，
  // 引用了未定义的 wait/scope/db（clone 虽存在但整体不可达）；
  // 该开关在 .env.development 显式为 true，.env.production 未定义时经 ?? 'true' 亦恒为 true，
  // 分支在所有构建模式下均不可达（S14.23A 审计确认），调用方（Report.vue / agentEngine.js）
  // 均运行在真实 API 模式。真实链路如下：GET /report/statistics。
  const params = { dimension }
  if (range?.length === 2) {
    params.start = range[0]
    params.end = range[1]
  }
  for (const name of ['district', 'workType', 'operator']) {
    if (filters[name]) params[name] = filters[name]
  }
  const { data } = await remote.remoteReportStatistics(params)
  if (!data?.startDate || !data?.endDate || !data.kpi || typeof data.hasData !== 'boolean') {
    throw new Error('报表接口未返回完整数据')
  }
  return { ...data, dimension, source: 'real' }
}

/**
 * 删除单价规则（S13.3）
 * DELETE /pricingRule/{ids}，后端为物理删除（deleteByIds），不是停用
 * 权限：agri:pricingRule:remove
 */
export async function removePriceRules(ids) {
  // S14.53C-8B（FE-1）：删除单价规则仅 admin
  assertPriceRuleWriteAllowed('删除单价规则')
  const list = (Array.isArray(ids) ? ids : [ids]).filter((v) => v !== null && v !== undefined && v !== '')
  if (!list.length) throw new Error('缺少要删除的单价规则 ID')
  const payload = await remote.remotePriceRuleDelete(list.join(','))
  return { message: payload?.msg || `已删除 ${list.length} 条单价规则` }
}

/** 从 Content-Disposition 解析文件名（兼容 filename*=utf-8'' 与 filename="..."） */
function filenameFromDisposition(cd) {
  if (!cd) return ''
  const star = /filename\*=utf-8''([^;]+)/i.exec(cd)
  if (star) {
    try { return decodeURIComponent(star[1].trim()) } catch { return star[1].trim() }
  }
  const plain = /filename="?([^";]+)"?/i.exec(cd)
  return plain ? plain[1].trim() : ''
}

/**
 * 结算单导出（S13.3）
 * POST /settlement/export/{id}，后端直接写 Excel 流；权限：agri:settlement:export
 * 失败时后端可能返回 JSON 错误体（blob 内），这里解析后抛出真实 msg。
 */
export async function exportSettlementFile(id) {
  // S14.53C-8B（FE-1）：导出仅 admin/finance（C-7B-1 页面门禁之外的 API 层兜底）
  assertSettlementWriteAllowed('导出结算单')
  if (id === null || id === undefined || id === '') throw new Error('缺少结算单号')
  const { blob, headers } = await remote.remoteSettlementExport(id)
  if (!blob || !blob.size) throw new Error('后端未返回结算单文件')
  if (blob.type && blob.type.includes('application/json')) {
    let msg = '结算单导出失败'
    try { msg = JSON.parse(await blob.text())?.msg || msg } catch { /* 非 JSON 时保留默认文案 */ }
    throw new Error(msg)
  }
  return {
    blob,
    filename: filenameFromDisposition(headers?.get?.('content-disposition')) || `结算单-${id}.xlsx`
  }
}

/**
 * 复核终审（S13.3）
 * PUT /reviewRequest/final?id&pass&comment（均为 RequestParam），权限：agri:reviewRequest:review
 * 后端只允许 status=1（初核通过）的复核单进入终审。
 */
export async function finalReviewWorkorder(reviewId, pass, comment = '') {
  if (reviewId === null || reviewId === undefined || reviewId === '') throw new Error('缺少复核单 ID')
  await remote.remoteReviewFinal(reviewId, !!pass, comment || (pass ? '终审通过' : '终审驳回'))
  return { message: pass ? '终审通过，已进入结算候选' : '终审驳回，已退回片区' }
}

/* ================= 报表 =================
 * S11.7：报表只使用后端 /screen/* 聚合接口，禁止 mock 兜底。
 * 真实可得：地块总面积、任务完成率、用户活跃率、Top5 作业类型面积、
 *           作物面积分布、每月轨迹数量、每月地块数量。
 * 后端未提供：片区排行、农机效率排行、机手工作量、7 日/6 月趋势、
 *           异常率与异常类型、复核率、全量结算金额汇总 —— 统一在 unavailable 标注。
 */
/** /screen/* 列表接口可能直接返回数组，也可能包在 { data } 中 */
function screenList(payload) {
  if (Array.isArray(payload)) return payload
  const data = payload?.data
  return Array.isArray(data) ? data : []
}
/** /screen/* 单对象接口（percent / landArea）可能是裸对象或 { data } */
function screenObject(payload) {
  const data = payload?.data
  return data && typeof data === 'object' && !Array.isArray(data) ? data : payload
}
function monthSeries(payload) {
  return screenList(payload)
    .map((r) => ({ name: r.name || '', value: optionalNum(r.value) }))
    .filter((r) => r.name)
}
function nameAreaSeries(payload, nameKey, valueKey) {
  return screenList(payload)
    .map((r) => ({ name: r[nameKey] || r.name || '', area: optionalNum(r[valueKey] ?? r.value) }))
    .filter((r) => r.name)
}

/**
 * S13.30 区域统计（独立于 B-13/B-14 主报表 /report/statistics）。
 * 仅拉取省份地块分布、农活最多省份与省份编码映射，不重复请求主报表数据。
 */
export async function getRegionStats() {
  const call = async (fn) => {
    try { return { value: await fn(), error: null } }
    catch (e) { return { value: null, error: classifyApiError(e, '区域统计加载失败，请稍后重试。') } }
  }
  const [provinceListRes, mostWorkRes, provincesRes] = await Promise.all([
    // S13.30 区域统计：raw-json 裸 JSON
    call(() => remote.remoteScreen.provinceWithin()),
    call(() => remote.remoteScreen.mostFarmWorkProvince()),
    // 省份编码映射：普通 AjaxResult（需 field:address:check 权限，失败不影响主要统计）
    call(() => remote.remoteProvinces())
  ])

  // 省份地块分布：raw-json 裸数组 ProvinceVO[] → { name, value }
  const provincePlots = screenList(provinceListRes.value)
    .map((r) => ({ name: r.name || '', value: optionalNum(r.value) }))
    .filter((r) => r.name)

  // 农活最多省份：raw-json 裸 ProvinceVO；后端异常时返回 new ProvinceVO() → name/value 全 null
  const topWorkRaw = screenObject(mostWorkRes.value)
  const topWorkProvince = (topWorkRaw && topWorkRaw.name)
    ? { name: topWorkRaw.name, value: optionalNum(topWorkRaw.value) }
    : null

  // 省份名→编码映射：普通 AjaxResult.data = LandAddress[]{ code, name }
  const provinceMap = {}
  const provincesPayload = provincesRes.value?.data ?? provincesRes.value
  if (Array.isArray(provincesPayload)) {
    provincesPayload.forEach((p) => {
      if (p?.name && p?.code) provinceMap[p.name] = String(p.code)
    })
  }

  return {
    series: { provincePlots },
    regionMeta: {
      topWorkProvince,
      provinceMap,
      provincesError: provincesRes.error
    },
    errors: {
      provincePlots: provinceListRes.error,
      provinceTopWork: mostWorkRes.error
    }
  }
}

/**
 * S13.30：省内行政区划下钻 —— 懒加载，仅用户点击某省份时调用。
 *
 * 契约：GET /screen/getLandPlotCountInDetailedProvince?provinceCode=XXX
 *   返回裸 JSON ProvinceVO[]{ name, value }；后端无结果时返回 null。
 *   普通异常（权限/网络/SQL）走 classifyApiError。
 *
 * @param {string} provinceCode 省份编码（来自 getRegionStats().regionMeta.provinceMap[name]）
 * @returns {Promise<Array<{name: string, value: number|null}>>} 安全数组，已过滤空 name
 */
export async function getProvinceDetailed(provinceCode) {
  if (!provinceCode) {
    const err = new Error('缺少省份编码，无法执行下钻查询')
    err.kind = 'param'
    throw err
  }
  try {
    const result = await remote.remoteScreen.provinceDetailed(provinceCode)
    // 后端显式返回 null 表示无数据；安全兜底为空数组
    if (result === null) return []
    return screenList(result)
      .map((r) => ({ name: r.name || '', value: optionalNum(r.value) }))
      .filter((r) => r.name)
  } catch (e) {
    throw classifyApiError(e, '省份下钻数据加载失败')
  }
}

/* ================= Agent 中心 =================
 * 后端现状（源码核对）：AI 包仅有 /agent/conversation、/agent/audit、/agent/alert、
 * /knowledge、/learning、/permission/audit 六类接口；不存在 Agent / 工具 / 工作流的配置接口。
 * S14.2 / S14.3A 已删除 getAgents、saveAgent、getWorkflows、saveWorkflow、getTools、testTool
 * 及其页面入口，不再保留返回空数组或抛错的占位封装。
 */

/**
 * 真实 AI 问答路由（S12.10，主链路）
 * 契约：GET /llm/route?message&side&conversationId → AjaxResult.data = RoutedAnswer
 *   { routeType, routeName, status(REPLY|NEED_CONFIRM|NEED_PARAMS|FAILED), answer, source,
 *     confirmToken, receiptNo, toolName, costMs, conversationId }
 * 注意：
 * 1. side 取值 ag / ma（QuestionRoutingService 注释），CMS 传 ma；
 * 2. 后端每轮都会新建/续写会话记录，属写副作用，未确认鉴权与会话归属前不得在共享/生产环境启用；
 * 3. NEED_CONFIRM 时由聊天里的「确认执行」按钮调用 confirmLlmTool 消费确认令牌；未确认不写入。
 */
export async function routeQuestion({ message, side = 'ma', conversationId, agentId } = {}) {
  // agentId：告诉后端本次由哪个智能体处理（MA-01/MA-02…），后端据此加载对应提示词
  // 并收敛可用工具；不传则走通用引擎，兼容旧调用。
  const payload = await remote.remoteLlmRoute(
    { message, side, conversationId: conversationId || undefined, agent: agentId || undefined },
    { timeout: 60000 }
  )
  const d = payload?.data || {}
  return {
    routeType: d.routeType || '',
    routeName: d.routeName || '',
    status: d.status || '',
    answer: typeof d.answer === 'string' ? d.answer : '',
    source: d.source || '',
    confirmToken: d.confirmToken || null,
    confirmDetail: d.confirmDetail || null,
    receiptNo: d.receiptNo || null,
    toolName: d.toolName || null,
    costMs: d.costMs ?? null,
    // 会话 ID 为雪花 ID：后端已按字符串下发，这里再兜底转字符串，禁止 Number 化丢精度
    conversationId: d.conversationId === null || d.conversationId === undefined || d.conversationId === ''
      ? null : String(d.conversationId)
  }
}

/**
 * 消费写操作的确认令牌（GET /llm/tool/confirm?token=）。
 * 智能体对话里「确认执行」按钮调用：后端执行派单等写工具并返回回执。
 */
export async function confirmLlmTool(token, overrides) {
  if (!token) throw new Error('缺少确认令牌')
  const params = { token }
  if (overrides && Object.keys(overrides).length) {
    params.overridesJson = JSON.stringify(overrides)
  }
  const payload = await remote.remoteLlmToolConfirm(params, { timeout: 60000 })
  const d = payload?.data || {}
  return {
    status: d.status || '',
    reply: typeof d.reply === 'string' ? d.reply : '',
    receiptNo: d.receiptNo || null,
    toolName: d.toolName || null
  }
}

/**
 * Agent 会话历史（S12.11，只读）
 * GET /agent/conversation/list?userName&nickName&side&beginTime&endTime&pageNum&pageSize
 *   → TableDataInfo{ rows: AgentConversation[], total }
 * 后端未声明菜单权限，但会话归属鉴权尚未确认，调用方需默认关闭开关。
 */
export async function listAgentConversations(params = {}) {
  const query = { pageNum: params.pageNum || 1, pageSize: params.pageSize || 10 }
  if (params.side) query.side = params.side
  if (params.userName) query.userName = params.userName
  if (params.nickName) query.nickName = params.nickName
  if (params.beginTime) query.beginTime = params.beginTime
  if (params.endTime) query.endTime = params.endTime
  const payload = await remote.remoteAgentConversationList(query)
  const rows = (payload?.rows || []).map(conversationFromBackend)
  const total = payload?.total === undefined || payload?.total === null ? rows.length : Number(payload.total)
  return { rows, total }
}

/**
 * 会话详情（含全部消息，按时间升序）
 * GET /agent/conversation/{id} → { conversation, messages[] }
 * 会话不存在时后端返回 code=500“会话不存在或已被清理”，这里原样抛出由页面提示。
 */
export async function getAgentConversation(id) {
  const payload = await remote.remoteAgentConversationGet(id)
  const data = payload?.data || {}
  return {
    conversation: data.conversation ? conversationFromBackend(data.conversation) : null,
    messages: conversationToChatMessages(data.messages || []),
    rawCount: Array.isArray(data.messages) ? data.messages.length : 0
  }
}

/** 重命名会话 */
export async function renameAgentConversation(id, title) {
  const payload = await updateAgentConversation(id, title)
  return payload?.code === 200 || payload?.code === undefined
}

/** 删除会话（含消息） */
export async function removeAgentConversation(id) {
  const payload = await deleteAgentConversation(id)
  return payload?.code === 200 || payload?.code === undefined
}
export async function listMachineTypes(params = {}) {
  const query = {
    pageNum: params.pageNum || 1,
    pageSize: params.pageSize || 100,
    ...(params.includeDisabled ? { includeDisabled: true } : {})
  }
  const payload = await remote.remoteMachineryTypeList(query)
  const rows = (payload?.data || []).map((t) => ({
    id: toStringId(t.id),
    name: t.name || '',
    status: t.status
  }))
  const total = payload?.total === undefined || payload?.total === null ? rows.length : Number(payload.total)
  return { rows, total }
}

/* ---------- S13.31 农机类型字典 CRUD ---------- */
/** 后端 Constants：NOT_DELETED=0（启用）、DELETED=1（停用），Entity.status 为 Integer */
export const MACHINE_TYPE_STATUS = { NOT_DELETED: 0, DELETED: 1 }
/**
 * 新增农机类型 —— POST /agriculturalMachineryType/add
 * 后端 add 强制 setStatus(NOT_DELETED)，前端仅提交 name，不传 status（Integer 反序列化不接受字符串）。
 */
export async function addMachineType(name) {
  if (!name?.trim()) throw new Error('请填写农机类型名称')
  const payload = await remote.remoteMachineryTypeAdd({ name: name.trim() })
  return payload?.msg || '农机类型已新增'
}
/**
 * 编辑农机类型 —— PUT /agriculturalMachineryType（无路径变量，id 在 body）
 * status 必须是后端 Integer：0=启用（NOT_DELETED）、1=停用（DELETED）。
 */
export async function updateMachineType(id, name, status) {
  if (!id) throw new Error('缺少农机类型 ID')
  if (!name?.trim()) throw new Error('请填写农机类型名称')
  const numStatus = Number(status)
  if (numStatus !== MACHINE_TYPE_STATUS.NOT_DELETED && numStatus !== MACHINE_TYPE_STATUS.DELETED) {
    throw new Error('农机类型状态非法（仅允许 0 启用 / 1 停用）')
  }
  const payload = await remote.remoteMachineryTypeUpdate({ id, name: name.trim(), status: numStatus })
  return payload?.msg || '农机类型已更新'
}
/**
 * 删除（逻辑停用）农机类型 —— DELETE /agriculturalMachineryType/{id}
 * 后端 Service 执行 status→DELETED(1)，不是物理删除。
 */
export async function deleteMachineType(id) {
  if (!id) throw new Error('缺少农机类型 ID')
  const payload = await remote.remoteMachineryTypeDelete(id)
  return payload?.msg || '农机类型已停用'
}

/* ---------- 作物字典 CRUD ----------
 * 后端已统一：crop.is_deleted = false 表示可用，true 表示已删除；getCrop 仅返回可用作物。
 */
/** 作物列表（普通字典，无分页）—— GET /crop/getCrop */
export async function listCropsFull() {
  const payload = await remote.remoteCropList()
  return (payload?.data || []).map((c) => ({
    id: toStringId(c.id),
    name: c.cropName || c.name || '',
    cropName: c.cropName || c.name || '',
    status: c.status,
    isDeleted: c.isDeleted
  }))
}
/** 新增作物 —— POST /crop/addCrop */
export async function addCrop(name, extra = {}) {
  if (!name?.trim()) throw new Error('请填写作物名称')
  const payload = await remote.remoteCropAdd({ cropName: name.trim(), ...extra })
  return payload?.msg || '作物已新增'
}
/** 编辑作物 —— POST /crop/updateCrop（后端用 POST 不是 PUT） */
export async function updateCrop(id, name, extra = {}) {
  if (!id) throw new Error('缺少作物 ID')
  if (!name?.trim()) throw new Error('请填写作物名称')
  const payload = await remote.remoteCropUpdate({ id, cropName: name.trim(), ...extra })
  return payload?.msg || '作物已更新'
}
/** 删除作物 —— DELETE /crop/deleteCrop?cropId=；后端同步停用 crop_work 关联 */
export async function deleteCropDict(cropId) {
  if (!cropId) throw new Error('缺少作物 ID')
  const payload = await remote.remoteCropDelete(cropId)
  return payload?.msg || '作物已停用（关联作业项同步停用）'
}

/* ---------- 作业项字典 CRUD ---------- */
/**
 * 作业项字典列表 —— GET /fieldWork/list
 * 与 /fieldWork/listUnique 不同：list 返回全量可用作业项（含 cropId 关联），
 * listUnique 返回唯一 WorkType 类型（仅 workName）。
 */
export async function listFieldWorkDict() {
  const payload = await remote.remoteFieldWorkDictList()
  return (payload?.data || []).map((w) => ({
    id: toStringId(w.id),
    workName: w.workName || w.name || '',
    cropId: w.cropId ?? null,
    status: w.status,
    isDeleted: w.isDeleted
  }))
}
/** 修改作业项 —— POST /fieldWork/updateWork；仅改名称，不再停用 crop_work 关联 */
export async function updateFieldWorkDict(id, workName) {
  if (!id) throw new Error('缺少作业项 ID')
  if (!workName?.trim()) throw new Error('请填写作业项名称')
  const payload = await remote.remoteFieldWorkDictUpdate({ id, workName: workName.trim() })
  return payload?.msg || '作业项已更新'
}
/** 删除作业项 —— DELETE /fieldWork/deleteWork?workId=；逻辑删除 is_deleted=true，同步停用 crop_work */
export async function deleteFieldWorkDict(workId) {
  if (!workId) throw new Error('缺少作业项 ID')
  const payload = await remote.remoteFieldWorkDictDelete(workId)
  return payload?.msg || '作业项已停用'
}
/** 新增作业项 —— POST /fieldWork/addWork；只提交名称，后端默认关联全部可用作物 */
export async function addFieldWorkDict(workName) {
  if (!workName?.trim()) throw new Error('请填写作业项名称')
  const payload = await remote.remoteFieldWorkDictAdd({ workName: workName.trim() })
  return payload?.msg || '作业项已新增'
}

/**
 * 新增农机（multipart：agriculturalMachinery JSON + image 多文件）
 * 注意：Controller 的 image 为 required=false，但 Service 会校验「图片不得为空」，
 * 因此实际业务契约是至少 1 张图片，页面必须在上传前拦截。
 */
export async function createMachine(dto, images = []) {
  const form = new FormData()
  form.append('agriculturalMachinery', JSON.stringify(dto || {}))
  ;(images || []).forEach((file) => form.append('image', file))
  const payload = await remote.remoteMachineryCreate(form)
  return payload?.msg || '农机已新增'
}

/**
 * 编辑农机（DTO 必须含 id）
 * 后端 PUT 会按 DTO.image 重建影像记录：调用方必须把已有图片 URL 放回 dto.image，
 * 否则该农机的图片记录会被全部删除。
 */
export async function updateMachine(dto, images = []) {
  if (!dto?.id) throw new Error('缺少农机 ID')
  const form = new FormData()
  form.append('agriculturalMachinery', JSON.stringify(dto))
  ;(images || []).forEach((file) => form.append('image', file))
  const payload = await remote.remoteMachineryUpdate(form)
  return payload?.msg || '农机已更新'
}

/** 单台下架：DELETE /agriculturalMachinery/{id}，后端置为下架状态 */
export async function takeDownMachine(id) {
  if (!id) throw new Error('缺少农机 ID')
  const payload = await remote.remoteMachineryTakeDown(id)
  return payload?.msg || '农机已下架'
}
/** 重新上架：PUT /agriculturalMachinery/relist/{id}（有效期已过/已注销会被后端拒绝） */
export async function relistMachine(id) {
  if (!id) throw new Error('缺少农机 ID')
  const payload = await remote.remoteMachineryRelist(id)
  return payload?.msg || '农机已重新上架'
}
/** 物理删除农机档案：DELETE /agriculturalMachinery/remove/{id}（有派单历史会被后端拒绝） */
export async function removeMachine(id) {
  if (!id) throw new Error('缺少农机 ID')
  const payload = await remote.remoteMachineryRemove(id)
  return payload?.msg || '农机已删除'
}

function accountingResultFromBackend(data = {}, asPreview) {
  const calc = data.calculation || {}
  return {
    preview: asPreview,
    trajectoryId: data.trajectoryId || '',
    plotId: data.plotId || '',
    source: data.source || '',
    coordinateSystem: data.coordinateSystem || '',
    widthCm: num(data.widthCm),
    segmentCount: num(data.segmentCount),
    pointCount: num(data.pointCount),
    effectiveAreaMu: optionalNum(calc.effectiveAreaMu),
    effectiveAreaSquareMetres: optionalNum(calc.effectiveAreaSquareMetres),
    grossAreaSquareMetres: optionalNum(calc.grossAreaSquareMetres),
    uniqueAreaSquareMetres: optionalNum(calc.uniqueAreaSquareMetres),
    inBoundaryAreaSquareMetres: optionalNum(calc.inBoundaryAreaSquareMetres),
    overlapDeductionSquareMetres: optionalNum(calc.overlapDeductionSquareMetres),
    outsideDeductionSquareMetres: optionalNum(calc.outsideDeductionSquareMetres),
    exclusionDeductionSquareMetres: optionalNum(calc.exclusionDeductionSquareMetres),
    travelLengthMetres: optionalNum(calc.travelLengthMetres),
    recordedAreaMu: optionalNum(data.recordedAreaMu),
    differenceFromRecordedAreaMu: optionalNum(data.differenceFromRecordedAreaMu),
    warnings: Array.isArray(data.warnings) ? data.warnings : []
  }
}

/** 幅宽面积只读试算：segments 由前端按真实轨迹点构造，不生成任何坐标 */
export async function previewAccounting({ plotId, widthCm, segments }) {
  if (!plotId) throw new Error('缺少地块 ID，无法试算')
  if (!segments?.length) throw new Error('当前作业单没有可用的轨迹分段，无法试算')
  const body = {
    plotId,
    widthCm: Number(widthCm) || 300,
    segments: segments.map((seg) => seg.map((p) => ({ longitude: Number(p.longitude), latitude: Number(p.latitude) })))
  }
  const payload = await remote.remoteAccountingPreview(body)
  return accountingResultFromBackend(payload?.data || {}, true)
}

/** 归档重算：只读，不回填历史面积 */
export async function archivedAccounting(trajectoryId) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  const payload = await remote.remoteAccountingArchived(trajectoryId)
  return accountingResultFromBackend(payload?.data || {}, false)
}

export async function archiveWorkorder(trajectoryId) {
  const payload = await remote.remoteArchiveWorkorder(trajectoryId)
  return payload.data
}

/** 补录上报面积：POST /effectiveTrajectory/reportArea */
export async function recordReportArea(trajectoryId, reportedArea) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  const area = Number(reportedArea)
  if (!Number.isFinite(area) || area <= 0) throw new Error('上报面积无效')
  return remote.remoteReportArea(trajectoryId, area)
}

/**
 * 轨迹回放：type = ORIGINAL | EFFECTIVE（GET /trajectory/playback）
 *
 * 后端契约（TrajectoryPlaybackController + TrajectoryPlaybackService，S14.61B 源码核实）：
 *   query  : type（必填，仅 ORIGINAL/EFFECTIVE）、trajectoryId、phone、startTime、endTime（ISO DATE_TIME）
 *   传 trajectoryId 时：后端用作业单的 phoneNumber/startTime/endTime，并夹紧到作业单时间窗；
 *     非管理员还需 owned(order)（createdBy 或 phoneNumber 本人），管理员可查任意作业单。
 *   只传 phone 时：非管理员只能查本人手机号（403），时间窗必须 ≤24 小时。
 *   响应 Result{ type, coordinateSystem, timeZone, phone, startTime, endTime,
 *              tracks[ Track{trajectoryId, plotId, source, segments[Point[]], pointCount} ],
 *              pointCount, removedDuplicates, skippedInvalid, warnings[] }
 *   Point{longitude, latitude, time}，time 为带 +08:00 偏移的 ISO 串；
 *   分段语义：相邻点时间间隔 >5 分钟、或同一时刻存在不同位置点处强制断开（不连假线）。
 *   限制：单次 ≤50000 点；EFFECTIVE 按 phone 查询时作业单 >200 条直接报错。
 * 注意：这里只做字段映射，不推断缺失字段；segments 是后端真实归档分段，调用方不得自行补点或连线。
 */
export async function getTrajectoryPlayback({ type = 'EFFECTIVE', trajectoryId, phone, startTime, endTime }) {
  const params = { type }
  if (trajectoryId) params.trajectoryId = trajectoryId
  if (phone) params.phone = phone
  if (startTime) params.startTime = startTime
  if (endTime) params.endTime = endTime
  const payload = await remote.remoteTrajectoryPlayback(params)
  const data = payload?.data || {}
  const tracks = (data.tracks || []).map((t) => ({
    trajectoryId: t.trajectoryId || '',
    plotId: toStringId(t.plotId),
    source: t.source || '',
    pointCount: num(t.pointCount),
    segments: (t.segments || []).map((seg) => (seg || []).map((p) => ({ lng: Number(p.longitude), lat: Number(p.latitude), time: p.time || '' })))
  }))
  return {
    type: data.type || type,
    coordinateSystem: data.coordinateSystem || '',
    // 后端 Result 自带的时间窗与时区：仅原样展示，用于说明本次回放的实际查询范围
    timeZone: data.timeZone || '',
    phone: data.phone || '',
    startTime: data.startTime || '',
    endTime: data.endTime || '',
    pointCount: num(data.pointCount),
    removedDuplicates: num(data.removedDuplicates),
    skippedInvalid: num(data.skippedInvalid),
    warnings: Array.isArray(data.warnings) ? data.warnings : [],
    tracks
  }
}

/** 实时作业监控：在作业单的最新定位与在线状态（GET /trajectory/live/monitor）
 *
 * 后端契约（TrajectoryLiveController + TrajectoryLiveService，2026-12-10 新增）：
 *   rows[]  : { trajectoryId, phoneNumber, operatorName, workType, plotId, plotName, width,
 *               startTime, longitude, latitude, lastTime, pointCount, online, idleSeconds }
 *   summary : { working, online, offline, withPoint, onlineWindowSeconds, now }
 * 数据源是「作业中（status=0 且未归档）」作业单在 effective_point_buffer 里的暂存点，
 * 由 App 手机端在作业中每 5 秒上报（POST /trajectory/live/report）；
 * online = 距最近一次上报 ≤ onlineWindowSeconds（当前 20 秒）。
 * rows 为空表示当前没有人开工，不代表接口异常。
 */
export async function getLiveMonitor() {
  const payload = await remote.remoteTrajectoryLiveMonitor()
  const data = payload?.data || {}
  const rows = (data.rows || []).map((r) => {
    const lng = Number(r.longitude)
    const lat = Number(r.latitude)
    const hasFix = Number.isFinite(lng) && Number.isFinite(lat) && Math.abs(lng) <= 180 && Math.abs(lat) <= 90 && !(lng === 0 && lat === 0)
    return {
      trajectoryId: r.trajectoryId || '',
      phoneNumber: r.phoneNumber || '',
      operatorName: r.operatorName || '',
      workType: r.workType || '',
      plotId: toStringId(r.plotId),
      plotName: r.plotName || '',
      width: num(r.width),
      startTime: r.startTime || '',
      lastTime: r.lastTime || '',
      pointCount: num(r.pointCount),
      online: r.online === true,
      idleSeconds: r.idleSeconds === null || r.idleSeconds === undefined ? null : num(r.idleSeconds),
      lnglat: hasFix ? [lng, lat] : null
    }
  })
  const s = data.summary || {}
  return {
    rows,
    summary: {
      working: num(s.working),
      online: num(s.online),
      offline: num(s.offline),
      withPoint: num(s.withPoint),
      windowSeconds: num(s.onlineWindowSeconds) || 20,
      now: s.now || ''
    }
  }
}

/** 作业中实时轨迹点（GET /trajectory/accounting/live?trajectoryId=WO-xxx）
 * 返回 points[{longitude,latitude,timestamp}]（WGS84），estimateAreaMu 是按幅宽推的预估，不是归档面积 */
export async function getLiveTrack(trajectoryId) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  const payload = await remote.remoteTrajectoryLiveTrack({ trajectoryId })
  const data = payload?.data || {}
  const points = (data.points || [])
    .map((p) => [Number(p?.longitude), Number(p?.latitude)])
    .filter(([lng, lat]) => Number.isFinite(lng) && Number.isFinite(lat) && Math.abs(lng) <= 180 && Math.abs(lat) <= 90 && !(lng === 0 && lat === 0))
  return {
    points,
    pointCount: num(data.pointCount) || points.length,
    truncated: data.truncated === true,
    estimateAreaMu: data.estimateAreaMu === null || data.estimateAreaMu === undefined ? null : num(data.estimateAreaMu)
  }
}

/**
 * 手机实测（自由行走）开始：POST /trajectory/live/walk/start
 * 后端创建无边界演示地块 + 进行中作业单，用于手机浏览器真实 GPS 上报；仅管理端演示使用。
 */
export async function startPhoneWalk(plotId = '') {
  const body = plotId ? { plotId: toStringId(plotId) } : {}
  const data = unwrapData(await remote.remoteTrajectoryWalkStart(body)) || {}
  const trajectoryId = toStringId(data.trajectoryId)
  if (!trajectoryId) throw new Error('开始实测失败：后端未返回实测作业单号')
  return {
    trajectoryId,
    plotId: toStringId(data.plotId),
    plotName: data.plotName || '【手机实测】自由行走',
    width: num(data.width) || 200,
    workType: String(data.workType || '4001'),
    startedAt: data.startedAt || '',
    boundaryVerified: data.boundaryVerified === true,
    demoPlot: data.demoPlot === true
  }
}

/** 结束手机实测并清理演示数据：POST /trajectory/live/walk/stop */
export async function stopPhoneWalk() {
  const data = unwrapData(await remote.remoteTrajectoryWalkStop()) || {}
  return {
    orders: num(data.orders) || 0,
    points: num(data.points) || 0,
    plots: num(data.plots) || 0
  }
}

/** 手机实测定位点上报：POST /trajectory/live/report（真实 GPS，WGS84） */
export async function reportPhoneWalkPoints(trajectoryId, points = []) {
  const id = toStringId(trajectoryId)
  if (!id) throw new Error('上报失败：缺少实测作业单号')
  const body = {
    trajectoryId: id,
    points: (Array.isArray(points) ? points : []).map((p) => ({
      longitude: Number(p.longitude),
      latitude: Number(p.latitude),
      time: Number(p.time)
    }))
  }
  const data = unwrapData(await remote.remoteTrajectoryLiveReport(body)) || {}
  return {
    received: num(data.received) || 0,
    accepted: num(data.accepted) || 0,
    rejected: num(data.rejected) || 0,
    outOfPlot: num(data.outOfPlot) || 0,
    boundaryVerified: data.boundaryVerified === true,
    lastAcceptedTime: data.lastAcceptedTime || ''
  }
}

const ANOMALY_LABELS = {
  GAP: '疑似漏采',
  ARCHIVE_GAP: '归档断点',
  STOP: '异常停留',
  OVERSPEED: '推断超速',
  GPS_SPIKE: '定位跳点',
  TRANSFER_CANDIDATE: '疑似转场'
}

/** 轨迹异常识别：只读，基于有效轨迹（GET /trajectory/playback/anomalies）
 *
 * 后端契约（TrajectoryAnomalyController + TrajectoryAnomalyService，S14.61B 源码核实）：
 *   query  : trajectoryId（必填）、type（必填）、startTime、endTime；内部复用 playback.query，
 *            因此归属校验、时间窗夹紧、24 小时限制、50000 点限制与 /trajectory/playback 完全一致。
 *   响应 Analysis{ trajectoryId, plotId, type, source, coordinateSystem, startTime, endTime, pointCount,
 *                  transferChecked, rules{...}, events[ Event ], warnings[] }
 *   Event{ kind(GAP|ARCHIVE_GAP|STOP|OVERSPEED|GPS_SPIKE|TRANSFER_CANDIDATE),
 *          start/end(PointRef{segmentIndex, pointIndex, point}),
 *          durationSeconds, displacementMetres, inferredSpeedKmh, maxDisplacementMetres, spikePoint }
 *   - events 是后端按固定规则从采样点推断的结果，不写库、不修改核算；
 *     空数组表示「按当前规则未识别到异常」，不代表证明无异常。
 *   - segmentIndex/pointIndex 指向本次同参数回放返回的 segments 下标（S14.61B 用它在图上定位）。
 */
export async function getTrajectoryAnomalies({ trajectoryId, type = 'EFFECTIVE', startTime, endTime }) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  const params = { trajectoryId, type }
  if (startTime) params.startTime = startTime
  if (endTime) params.endTime = endTime
  const payload = await remote.remoteTrajectoryAnomalies(params)
  const data = payload?.data || {}
  // PointRef -> {segmentIndex, pointIndex}；字段缺失返回 null，调用方据此放弃定位，不猜下标
  const ref = (value) => {
    if (!value || typeof value !== 'object') return null
    const segmentIndex = Number(value.segmentIndex)
    const pointIndex = Number(value.pointIndex)
    if (!Number.isInteger(segmentIndex) || !Number.isInteger(pointIndex)) return null
    return {
      segmentIndex,
      pointIndex,
      time: value.point?.time || '',
      longitude: optionalNum(value.point?.longitude),
      latitude: optionalNum(value.point?.latitude)
    }
  }
  return {
    trajectoryId: data.trajectoryId || trajectoryId,
    plotId: data.plotId == null ? null : String(data.plotId),
    type: data.type || type,
    source: data.source || '',
    coordinateSystem: data.coordinateSystem || '',
    startTime: data.startTime || '',
    endTime: data.endTime || '',
    pointCount: num(data.pointCount),
    transferChecked: !!data.transferChecked,
    rules: data.rules && typeof data.rules === 'object' ? data.rules : null,
    warnings: Array.isArray(data.warnings) ? data.warnings : [],
    events: (data.events || []).map((e, i) => {
      const start = ref(e.start)
      const end = ref(e.end)
      const spike = ref(e.spikePoint)
      return {
        key: `${e.kind || 'EVENT'}-${i}`,
        kind: e.kind || '',
        label: ANOMALY_LABELS[e.kind] || e.kind || '未知异常',
        startTime: start?.time || '',
        endTime: end?.time || '',
        startSegmentIndex: start?.segmentIndex ?? null,
        startPointIndex: start?.pointIndex ?? null,
        // 事件自带坐标：地图按坐标落点，不依赖当前回放轨迹的分段下标（换模式也不会标错）
        startLongitude: start?.longitude ?? null,
        startLatitude: start?.latitude ?? null,
        endSegmentIndex: end?.segmentIndex ?? null,
        endPointIndex: end?.pointIndex ?? null,
        spikeLongitude: spike?.longitude ?? null,
        spikeLatitude: spike?.latitude ?? null,
        // GPS_SPIKE 的落点是被怀疑的跳点本身，其余事件用 start 作为定位点
        spikeSegmentIndex: spike?.segmentIndex ?? null,
        spikePointIndex: spike?.pointIndex ?? null,
        durationSeconds: optionalNum(e.durationSeconds),
        displacementMetres: optionalNum(e.displacementMetres),
        inferredSpeedKmh: optionalNum(e.inferredSpeedKmh),
        maxDisplacementMetres: optionalNum(e.maxDisplacementMetres)
      }
    })
  }
}

/* ---------- 轨迹人工修正只读查询（S14.27E，B-12） ----------
 * GET /trajectory/playback/corrections?trajectoryId      修正状态（ReviewTrack）
 * GET /trajectory/playback/corrections/history?trajectoryId&before  修正日志（History，游标分页）
 * 两者均为纯只读；写接口 POST /trajectory/playback/corrections 本轮不接入。
 * 权限：类级 @ss.hasPermi('agri:reviewRequest:review')；数据归属由后端 requireOrder 校验。
 */
const CORRECTION_ACTION_LABELS = { MARK: '标记', EXCLUDE: '剔除', RESTORE: '恢复' }

/**
 * 修正状态（S14.27F-2 数据模型修正）：
 * - archiveSegments 完整保留后端分段结构，逐点 { point:{longitude,latitude,time}, action, ... }，
 *   包含全部原始归档点（action=null 表示未修正），不再只保留已修正点。
 * - 每个点的 `point` 是【POST /trajectory/playback/corrections 提交时的唯一合法来源】：
 *   直接引用后端原始值，不做 Number() / toFixed / 日期格式化 / 字符串化。
 *   后端 pointKey = SHA256(time|Double.toHexString(lng)|Double.toHexString(lat))，
 *   位级不一致会被判为「归档中没有对应的轨迹点」(409)。
 * - 地图展示点（detail.track / 抽稀 / 格式化坐标）一律不得作为提交来源。
 * - correctedSegments 为后端「剔除后回放片段」，原样保留仅供只读展示，不是提交来源。
 */
export async function getTrajectoryCorrections(trajectoryId) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  const payload = await remote.remoteTrajectoryCorrections({ trajectoryId })
  const data = payload?.data || {}
  const rawSegments = Array.isArray(data.archiveSegments) ? data.archiveSegments : []
  const archiveSegments = []
  const archivePoints = [] // 扁平化的全部原始归档点（含未修正），供点位选择与表格展示
  let total = 0
  let marked = 0
  let restored = 0
  let excludedDerived = 0
  for (let si = 0; si < rawSegments.length; si++) {
    const seg = Array.isArray(rawSegments[si]) ? rawSegments[si] : []
    const mapped = []
    for (let pi = 0; pi < seg.length; pi++) {
      const rp = seg[pi] || {}
      const p = rp.point || {}
      const action = rp.action || null
      total += 1
      if (action === 'MARK') marked += 1
      else if (action === 'EXCLUDE') excludedDerived += 1
      else if (action === 'RESTORE') restored += 1
      // 原始点对象：坐标/时间位级原样，POST 提交时直接取这份数据，禁止任何转换
      const rawPoint = { longitude: p.longitude, latitude: p.latitude, time: p.time }
      const item = {
        key: `${si}:${pi}`, // 仅前端点位选择用的定位键，不是后端 pointKey
        segmentIndex: si,
        pointIndex: pi,
        point: rawPoint, // 唯一提交来源（原始归档点）
        longitude: p.longitude, // 原样，仅用于展示
        latitude: p.latitude,
        time: p.time,
        action,
        actionLabel: action ? (CORRECTION_ACTION_LABELS[action] || action) : '未修正'
      }
      mapped.push(item)
      archivePoints.push(item)
    }
    archiveSegments.push(mapped)
  }
  // correctedSegments 原样保留（不转换、不作为 POST 来源），统计口径沿用
  const correctedSegments = Array.isArray(data.correctedSegments) ? data.correctedSegments : []
  let correctedPointCount = 0
  let correctedSegmentCount = 0
  for (const seg of correctedSegments) {
    if (Array.isArray(seg) && seg.length) { correctedSegmentCount += 1; correctedPointCount += seg.length }
  }
  const excludedCount = Number(data.excludedCount)
  return {
    trajectoryId: data.trajectoryId || trajectoryId,
    plotId: data.plotId == null ? null : String(data.plotId),
    archivePointCount: total,
    markedCount: marked,
    excludedCount: Number.isFinite(excludedCount) ? excludedCount : excludedDerived,
    restoredCount: restored,
    correctedPointCount,
    correctedSegmentCount,
    archiveSegments, // 完整分段结构（含全部原始点）
    archivePoints, // 扁平化全部原始点（含未修正）
    correctedSegments, // 后端修正后回放片段（只读展示）
    warnings: Array.isArray(data.warnings) ? data.warnings : []
  }
}

/** 修正日志：后端每页最多 100 条，nextBefore 为下一页游标（null=已到末页），不伪造完整历史 */
export async function getTrajectoryCorrectionHistory(trajectoryId, before) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  const params = { trajectoryId }
  const cursor = Number(before)
  if (Number.isFinite(cursor) && cursor > 0) params.before = cursor
  const payload = await remote.remoteTrajectoryCorrectionHistory(params)
  const data = payload?.data || {}
  const events = (Array.isArray(data.events) ? data.events : []).map((e) => ({
    id: e.id == null ? null : String(e.id),
    // S14.27F-7E：后端 Event 无 trajectory_id 列，history 接口按 trajectory_id 过滤，
    // 返回事件必属本次查询的 trajectoryId；标注查询范围供前端五要素（trajectoryId/requestId/pointKey/action/reason）比对。
    trajectoryId,
    // S14.27F-7C：供 TIMEOUT_UNKNOWN 通过 GET 日志核对 requestId/pointKey，不新增接口。
    requestId: e.requestId || '',
    pointKey: e.pointKey || '',
    action: e.action || '',
    actionLabel: CORRECTION_ACTION_LABELS[e.action] || e.action || '未知',
    reason: e.reason || '',
    actorId: e.actorId == null ? '' : String(e.actorId),
    pointTime: e.pointTime || '',
    longitude: optionalNum(e.longitude),
    latitude: optionalNum(e.latitude),
    createdAt: e.createdAt || ''
  }))
  const nextBefore = Number(data.nextBefore)
  return {
    events,
    nextBefore: Number.isFinite(nextBefore) && nextBefore > 0 ? nextBefore : null
  }
}

/** S14.27F-7C：仅为点级修正 POST 增加显式超时，不改变 request.js 无 timeout 即不超时的全局契约。 */
const CORRECTION_SUBMIT_TIMEOUT_MS = 15000

/**
 * POST /trajectory/playback/corrections —— 轨迹点级修正【真实写操作，页面门控默认关闭】
 * 契约（S14.27F-1 源码审计）：
 *   query : trajectoryId（必填，后端 @RequestParam）
 *   body  : { requestId(UUID36), action('MARK'|'EXCLUDE'|'RESTORE'), reason(1-500), point{longitude,latitude,time} }
 *   point 必须来自 getTrajectoryCorrections().archivePoints[].point（原始归档点位级原样），
 *   禁止用地图展示点 / 抽稀点 / 格式化坐标，否则后端 409。
 *   响应 : AjaxResult { code:200, msg, data: Event }；403/409/503 等由 request.js 按 body.code 抛出，不吞、不伪造成功。
 * 幂等：同一 (trajectoryId, requestId) 重放返回原 Event；requestId 生命周期由页面管理（见 WorkorderList）。
 * 本函数只做参数组装与响应字段映射；页面是否调用由 WorkorderList.vue 的 CORRECTION_SUBMIT_ENABLED 硬门控决定。
 */
export async function applyTrajectoryCorrection({ trajectoryId, requestId, action, reason, point }) {
  if (!trajectoryId) throw new Error('缺少作业单 ID')
  if (!requestId) throw new Error('缺少 requestId')
  if (!['MARK', 'EXCLUDE', 'RESTORE'].includes(action)) throw new Error('不支持的修正动作')
  if (!point) throw new Error('缺少原始归档点')
  const body = {
    requestId,
    action,
    reason,
    // point 位级原样透传，不做数值转换或格式化
    point: { longitude: point.longitude, latitude: point.latitude, time: point.time }
  }
  const payload = await remote.remoteTrajectoryCorrectionApply(body, { trajectoryId }, { timeout: CORRECTION_SUBMIT_TIMEOUT_MS })
  const e = payload?.data || {}
  return {
    id: e.id == null ? null : String(e.id),
    // 不回退到本次提交值，避免后端缺字段时误判响应实体校验通过。
    requestId: e.requestId || '',
    pointKey: e.pointKey || '',
    longitude: e.longitude,
    latitude: e.latitude,
    pointTime: e.pointTime || '',
    action: e.action || action,
    reason: e.reason || reason,
    actorId: e.actorId == null ? '' : String(e.actorId),
    createdAt: e.createdAt || ''
  }
}

/* ================= 管理端 Agent / 工具配置（前端只读注册表） =================
 * 后端暂未提供 Agent / 工具配置的 CRUD 接口，这里依据 agentEngine.js 已落地的
 * MA-01 ~ MA-05 与 T01 ~ T10 维护一份只读注册表，供工作台 / 管理页 / 工具页展示。
 * 实际对话与工具调用仍走 /llm/route 及各业务接口；在线增删改（saveAgent 等）仍未开放。
 * 返回深拷贝，避免调用方修改污染注册表。
 */
const TOOL_REGISTRY = [
  { id: 'T01', name: '查询地块', module: '地块管理', method: 'GET', endpoint: '/landPlot/list', params: 'pageNum / pageSize / plotName', scope: '本片区' },
  { id: 'T02', name: '查询农机信息', module: '农机管理', method: 'GET', endpoint: '/agriculturalMachinery/list', params: 'pageNum / pageSize / machineryName', scope: '本片区' },
  // S14.59B：T03 数据源 /farmWork/list 的 @PreAuthorize 被注释、Service 无 LoginScope 数据范围，
  // 实际是「登录即可全量」，不是「本片区」，故按后端真实行为标注（仅管理员经 Agent 调用）。
  { id: 'T03', name: '查询待作业任务', module: '农活管理', method: 'GET', endpoint: '/farmWork/list', params: 'pageNum / pageSize / status', scope: '全量（仅管理员）' },
  { id: 'T04', name: '查询历史作业效率', module: '统计分析', method: 'GET', endpoint: '/analysis/trajectory', params: 'phoneNumber / startTime / endTime', scope: '本片区' },
  { id: 'T05', name: '创建调度建议', module: '调度管理', method: 'POST', endpoint: '/dispatch', params: 'workId / machineryId / operatorPhone', scope: '本片区' },
  { id: 'T06', name: '查询作业单', module: '轨迹核算', method: 'GET', endpoint: '/effectiveTrajectory/list', params: 'pageNum / pageSize / phoneNumber', scope: '本片区' },
  // S14.61B：anomalies 必填 trajectoryId + type（后端无 phoneNumber 参数），时间窗可选
  { id: 'T07', name: '查询异常记录', module: '轨迹核算', method: 'GET', endpoint: '/trajectory/playback/anomalies', params: 'trajectoryId / type / startTime / endTime', scope: '本片区' },
  { id: 'T08', name: '查询结算单', module: '结算管理', method: 'GET', endpoint: '/settlement/list', params: 'pageNum / pageSize / status', scope: '结算范围' },
  { id: 'T09', name: '查询统计报表', module: '统计报表', method: 'GET', endpoint: '/report', params: 'dimension / range / filters', scope: '报表范围' },
  { id: 'T10', name: '检索制度知识库', module: '知识库', method: 'GET', endpoint: '/knowledge/search', params: 'question / topK', scope: '知识域' }
]

const AGENT_REGISTRY = [
  {
    id: 'MA-01', name: '调度建议 Agent', type: '业务决策辅助', status: '就绪',
    desc: '列出可接单作业需求，结合农机与机手信息给出调度建议；农机实时位置、历史效率等后端接口待补充，不伪造匹配方案。',
    tools: ['T02', 'T03'], model: 'deepseek-chat', scope: '全公司（按用户角色收敛）', temperature: 0.2, maxTurns: 6,
    prompt: '你是调度建议 Agent，面向调度与管理人员。仅基于业务库真实数据回答可接单作业需求，派单需人工确认；后端未提供的农机位置、效率等信息不得臆造。'
  },
  {
    id: 'MA-02', name: '异常研判 Agent', type: '风险研判', status: '就绪',
    desc: '基于轨迹点位、边界与核算结果解释异常，对比 GPS 面积与有效作业面积；不估算面积、不直接修改复核状态。',
    tools: ['T06', 'T07'], model: 'deepseek-chat', scope: '本片区 / 全公司', temperature: 0.2, maxTurns: 6,
    prompt: '你是异常研判 Agent。仅依据轨迹点、地块边界与后端异常判定结果进行可追溯说明，不直接修改任何业务数据，复核操作由用户在业务页面完成。'
  },
  {
    id: 'MA-03', name: '制度与口径问答 Agent', type: '知识问答', status: '就绪',
    desc: '围绕制度与口径问答，制度切片检索由后端 /knowledge/search 提供；回答可追溯至制度条款，不自动调用模型生成。',
    tools: ['T10'], model: 'Qwen2.5-32B', scope: '按知识域权限过滤', temperature: 0.1, maxTurns: 4,
    prompt: '你是制度与口径问答 Agent。回答必须基于知识库检索到的制度切片，引用可追溯来源；检索不到时明确说明，不编造制度条款。'
  },
  {
    id: 'MA-04', name: '数据分析 Agent', type: '数据分析', status: '就绪',
    desc: '展示后端统计接口真实返回的作业面积、完成率、活跃率等指标；片区排行、7 日趋势等未提供维度明确标注暂不可用。',
    tools: ['T09'], model: 'deepseek-chat', scope: '全公司（按用户角色收敛）', temperature: 0.3, maxTurns: 6,
    prompt: '你是数据分析 Agent。只展示后端统计接口真实返回的指标，不估算、不补全；后端未提供的维度需明确标注暂不可用。'
  },
  {
    id: 'MA-05', name: '综合运营 Agent', type: '多工具编排', status: '就绪',
    desc: '汇总有效轨迹、复核申请与结算待确认项，协同编排多个工具；异常与待复核判定以后端为准，不估算。',
    tools: ['T06', 'T07', 'T08'], model: 'deepseek-chat', scope: '全公司（按用户角色收敛）', temperature: 0.2, maxTurns: 8,
    prompt: '你是综合运营 Agent，负责编排多个业务工具汇总待办。所有结论以业务库为准，写操作与结算确认必须由人工完成，不伪造异常或待复核判定。'
  }
]

const clone = (v) => JSON.parse(JSON.stringify(v))
export async function getAgents() { return clone(AGENT_REGISTRY) }
export async function getTools() { return clone(TOOL_REGISTRY) }
export async function getWorkflows() { return [] }
export async function saveAgent() { throw unsupported('保存 Agent 配置') }
export async function testTool() { throw unsupported('工具调用测试') }
export async function saveWorkflow() { throw unsupported('保存并发布工作流') }

/* ================= 知识库（真实接口，S12.5） =================
 * 对应 KnowledgeBaseController.java：
 *   GET  /knowledge/list    全部切片（无分页参数）
 *   GET  /knowledge/stats   切片总数
 *   GET  /knowledge/search  检索命中切片（后端不返回相似度分数）
 *   GET  /knowledge/ask     检索 + 生成回答 -> { content, sources[], retrieved }
 * 权限：均为查询接口，源码中无 @PreAuthorize；重建索引接口为 admin 且有写副作用，本轮不提供入口。
 */
export async function getKnowledge() {
  const payload = await remote.remoteKnowledgeList()
  const list = rowsOf(payload).map(knowledgeDocFromBackend)
  let statsTotal = null
  try {
    statsTotal = optionalNum((await remote.remoteKnowledgeStats())?.data)
  } catch {
    // 统计接口失败不影响列表展示，但不伪造数量
    statsTotal = null
  }
  return { list, statsTotal }
}

export async function searchKnowledge(question, topK = 4) {
  const payload = await remote.remoteKnowledgeSearch(question, topK)
  return rowsOf(payload).map(knowledgeDocFromBackend)
}

/**
 * 上传知识文档（管理员）：POST /knowledge/upload multipart。
 * 后端支持 .txt/.md/.docx/.doc/.pdf，解析正文后写入 kb_document 并增量切片入索引；
 * 返回 { docId,title,category,source,chars,format,fileName }。
 */
export async function uploadKnowledgeDocument({ file, title, category, source }) {
  if (!file) throw new Error('请选择要上传的文档')
  const form = new FormData()
  form.append('file', file)
  if (title) form.append('title', title)
  if (category) form.append('category', category)
  if (source) form.append('source', source)
  const payload = await remote.remoteKnowledgeUpload(form)
  return payload?.data || null
}

/**
 * 常见问题标准话术（只读）
 * 后端：GET /knowledge/faq/list -> AjaxResult.data = FaqDocument[]{id,faqId,category,question,keywords[],answer}
 * 契约限制（源码核对）：
 *   - 无分页参数，服务端固定 size=500 且按 faqId 排序，超出部分前端无法获取；
 *   - 后端只有列表与 admin 重建两个接口，没有详情、编辑、发布、启用/停用接口；
 *   - 重建 POST /knowledge/faq/rebuild 为 @ss.hasRole('admin') 且有写副作用，本函数不调用。
 */
export async function getKnowledgeFaqs() {
  const payload = await remote.remoteKnowledgeFaqList()
  return rowsOf(payload).map(knowledgeFaqFromBackend)
}

/**
 * RAG 自学习队列（只读，S14.28D）
 * 后端：GET /learning/list?status -> AjaxResult.data = AgentLearningPending[]
 * 契约（源码核对 LearningController.java / AgentLearningPending.java）：
 *   - 无分页参数，非分页全量返回；后端已按 askCount 降序 + createTime 升序排序；
 *   - status 可选：PENDING（待生成草稿）/ DRAFTED（待审核）/ APPROVED（已入库）/ REJECTED（已驳回）；
 *   - id 为 Long，后端经 ToStringSerializer 序列化为字符串；
 *   - createTime / reviewTime 格式 yyyy-MM-dd HH:mm:ss。
 * 业务边界：审核通过的知识写入知识切片索引（/knowledge/list 可见），
 * 不进入常见问题话术（静态 faq-base.json）；两条链路在前端分开展示。
 * draft/approve/reject 写接口本轮不接入，本函数不调用它们。
 */
export async function getLearningQueue(status) {
  const payload = await remote.remoteLearningList(status)
  return rowsOf(payload).map((row) => ({
    id: row?.id == null ? '' : String(row.id),
    question: row?.question || '',
    askCount: optionalNum(row?.askCount) ?? 0,
    status: row?.status || '',
    draftQuestion: row?.draftQuestion || '',
    draftAnswer: row?.draftAnswer || '',
    draftCategory: row?.draftCategory || '',
    docId: row?.docId || '',
    reviewBy: row?.reviewBy || '',
    reviewTime: row?.reviewTime || '',
    createTime: row?.createTime || ''
  }))
}

/**
 * RAG 自学习人工审核（S14.28I，管理员专用）。契约源码核对 LearningController.java / LearningReviewService.java：
 *   - approve：POST /learning/approve/{id}，无请求体，响应仅 success msg 无 data；
 *     副作用：记录置 APPROVED、分配 KB-AL-NNN 编号、写入 ES 知识切片索引（真实 DashScope embedding 调用，可能产生少量费用）；
 *     仅 DRAFTED 可审核；APPROVED 为终态，不可撤销。
 *   - reject：POST /learning/reject/{id}?reason=xxx，reason 走 query（request.js 统一 encodeURIComponent），无 JSON body；
 *     副作用：记录置 REJECTED + 驳回原因，不写 ES、不产生费用。
 * ID 全程数字字符串透传（DB bigint 超出 JS 安全整数，严禁 Number 转换）；approve 显式 timeout 30s（含 embedding 网络调用）。
 * 本层不自动重试、不重发请求；错误语义（结果待确认 / 明确失败）由页面区分。
 */
function requireLearningId(id) {
  const idText = String(id ?? '').trim()
  if (!/^\d+$/.test(idText)) {
    throw new Error('记录 ID 无效（应为数字字符串，禁止数值转换）')
  }
  return idText
}

export async function approveLearningDraft(id) {
  const idText = requireLearningId(id)
  const payload = await remote.remoteLearningApprove(idText, { timeout: 30000 })
  return { message: payload?.msg || '已审核通过并写入知识库' }
}

export async function rejectLearningDraft(id, reason) {
  const idText = requireLearningId(id)
  const reasonText = String(reason ?? '').trim()
  if (!reasonText) {
    throw new Error('驳回原因不能为空')
  }
  const payload = await remote.remoteLearningReject(idText, reasonText, { timeout: 30000 })
  return { message: payload?.msg || '已驳回该条草稿' }
}

/**
 * RAG 自学习 AI 草稿生成（S14.28G；守卫加固 S14.28G-2，管理员专用）
 * 后端：POST /learning/draft?limit=N -> AjaxResult.data = int[]{成功条数, 失败条数}
 * 契约（源码核对 LearningController.java / LearningDraftService.java / LlmClient.java）：
 *   - 每条 PENDING 记录触发一次真实 DeepSeek 调用，产生实际 API 费用（运行态尚未验证）；
 *   - 成功：草稿回写并置 DRAFTED；LLM 失败/解析失败：保留 PENDING，可重试；
 *   - 后端无幂等/无并发锁：重复或并发触发会重复计费并可能覆盖草稿，
 *     前端以 localStorage 任务守卫（页面侧）降低风险，但守卫不能彻底解决后端并发问题；
 *   - limit 暂时限制为 1 条（后端整批同步串行执行，每条最坏 ≈182s，批量会显著放大
 *     前端超时误报与重复提交风险）；timeout 固定 180s，不自动重试、不擅自延长。
 * 异常语义由页面区分：timeout/网络异常/HTTP 5xx/业务 500 属"结果待确认"（后端可能已执行），
 * 403/401/400 属执行前失败可安全解除；本层不自动重试、不重发请求。
 */
export async function generateLearningDrafts(limit = 1) {
  // S14.28G-2：单次数量暂时固定为 1 条，忽略调用方传入的其他档位
  const n = 1
  const payload = await remote.remoteLearningDraft(n, { timeout: 180000 })
  const data = Array.isArray(payload?.data) ? payload.data : null
  if (!data || !Number.isFinite(Number(data[0])) || !Number.isFinite(Number(data[1]))) {
    const err = new Error('草稿生成响应格式异常：未返回 [成功条数, 失败条数]')
    err.code = 'INVALID_DRAFT_RESULT'
    throw err
  }
  return {
    success: Number(data[0]),
    fail: Number(data[1]),
    message: typeof payload?.msg === 'string' && payload.msg.trim() ? payload.msg : ''
  }
}

export async function askKnowledge() {
  // 权限、数据范围、计费与限流契约未确认前统一 fail-closed，任何页面确认框都不能放行。
  const err = new Error('知识库模型生成暂不可用：权限、计费和限流契约尚未确认')
  err.code = 403
  throw err
}

/* ==========================================================================
 * 系统管理真实数据访问层（S10.2）
 * --------------------------------------------------------------------------
 * 约束：
 *   - 仅新增真实 Service；getSystemData()/getAgentMonitor() 等纯 mock 聚合接口已移除；
 *   - 列表统一返回 { list, total }，total 为 null 表示后端未提供总数（不伪造）；
 *   - 服务端分页：把 pageNum/pageSize 原样交给后端，不在前端 slice 模拟；
 *   - 保留原始请求错误，不把 403 转成功，不 catch 后返回 mock；
 *   - 管理员判断统一复用 isAdminUser()，未加载时其返回 false，天然 fail-closed。
 * ========================================================================== */

const SYS_USER_FILTERS = ['userName', 'phonenumber', 'status', 'deptId']
const SYS_ROLE_FILTERS = ['roleName', 'roleKey', 'status']
const SYS_DICT_TYPE_FILTERS = ['dictName', 'dictType', 'status']
const SYS_CONFIG_FILTERS = ['configName', 'configKey', 'configType']
const LOGIN_LOG_FILTERS = ['userName', 'status', 'ipaddr']
const OPER_LOG_FILTERS = ['title', 'operName', 'businessType', 'status']
const AGENT_AUDIT_FILTERS = ['userName', 'intent', 'status', 'side']

/** 统一分页参数，未传时给后端约定的默认值（pageNum=1/pageSize=10）。 */
function pageQuery(params = {}) {
  const pageNum = Number(params.pageNum) > 0 ? Number(params.pageNum) : 1
  const pageSize = Number(params.pageSize) > 0 ? Number(params.pageSize) : 10
  return { pageNum, pageSize }
}

/** 只透传契约允许的筛选条件，空值不发送。 */
function pickFilters(params = {}, allowed = []) {
  const query = {}
  allowed.forEach((key) => {
    const value = params[key]
    if (value !== undefined && value !== null && value !== '') query[key] = value
  })
  return query
}

/**
 * 若依 BaseEntity.params 日期区间。
 * 后端参数名形如 params.beginTime / params.endTime，自定义 request 层按扁平查询串序列化，
 * 因此使用 Spring Map 绑定语法 params[beginTime] / params[endTime]。
 */
function dateRangeQuery(params = {}) {
  const query = {}
  if (params.beginTime) query['params[beginTime]'] = params.beginTime
  if (params.endTime) query['params[endTime]'] = params.endTime
  return query
}

/**
 * 用户列表：GET /system/user/list
 * @param {object} params pageNum / pageSize / userName / phonenumber / status / deptId
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listSysUsers(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, SYS_USER_FILTERS) }
  const payload = await listUserApi(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysUserFromBackend), total }
}

/**
 * 角色列表：GET /system/role/list
 * @param {object} params pageNum / pageSize / roleName / roleKey / status
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
/**
 * 角色详情：GET /system/role/{roleId}
 * 权限 system:role:query + checkRoleDataScope；仅输出展示用白名单字段（不含 delFlag/admin/permissions）。
 * @param {string|number} id
 * @returns {Promise<object>}
 */
export async function getSysRoleDetail(id) {
  const roleId = String(id ?? '').trim()
  if (!roleId) throw new Error('缺少角色ID，无法查询角色详情')
  const payload = await remote.remoteSysRoleGet(roleId)
  return sysRoleDetailFromBackend(payload || {})
}

/**
 * 角色已分配用户：GET /system/role/authUser/allocatedList
 * 后端 TableDataInfo，受 @DataScope 约束；rows 为完整 SysUser（含 password），
 * 这里复用 sysUserFromBackend 白名单映射。
 * @param {object} params roleId（必填）/ pageNum / pageSize / userName / phonenumber
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listRoleAllocatedUsers(params = {}) {
  const roleId = String(params.roleId ?? '').trim()
  if (!roleId) throw new Error('缺少角色ID，无法查询已分配用户')
  const query = {
    roleId,
    ...pageQuery(params),
    ...pickFilters(params, ['userName', 'phonenumber'])
  }
  const payload = await remote.remoteSysRoleAllocatedUsers(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysUserFromBackend), total }
}

/**
 * 用户详情：GET /system/user/{userId}
 * 后端返回 data=SysUser + 顶层 roles/posts（全量候选）与 roleIds/postIds（已分配），
 * 已分配角色/岗位由适配层按 ID 精确匹配，不按名称推断；password/delFlag 等内部字段不透出。
 * 权限 system:user:query + checkUserDataScope。
 * @param {string|number} id
 * @returns {Promise<object>}
 */
export async function getSysUserDetail(id) {
  const userId = String(id ?? '').trim()
  if (!userId) throw new Error('缺少用户ID，无法查询用户详情')
  const payload = await remote.remoteSysUserGet(userId)
  return sysUserDetailFromBackend(payload || {})
}

/**
 * 用户部门筛选树：GET /system/user/deptTree
 * 后端返回 [{ id, label, children }]，仅用于筛选，不参与任何组织关系推断。
 * 权限 system:user:list。
 * @returns {Promise<object[]>}
 */
export async function listSysUserDeptTree() {
  const payload = await remote.remoteSysUserDeptTree()
  const nodes = unwrapData(payload)
  return Array.isArray(nodes) ? nodes : []
}

export async function listSysRoles(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, SYS_ROLE_FILTERS) }
  const payload = await listRoleApi(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysRoleFromBackend), total }
}

/**
 * 部门列表：GET /system/dept/list
 * 后端返回 AjaxResult.data = SysDept[]，是扁平数组而非 TableDataInfo：
 *   - 不返回 total，前端不做伪造分页；
 *   - children 恒为 []、parentName 恒为 null，层级只能由页面按真实 parentId 组装；
 *   - 权限 system:dept:list，Service 层 @DataScope(deptAlias="d") 按角色数据范围收窄。
 * @param {object} params deptName / status（均可选）
 * @returns {Promise<object[]>} 部门数组（未组装树）
 */
export async function listSysDepts(params = {}) {
  const query = pickFilters(params, ['deptName', 'status'])
  const payload = await remote.remoteSysDeptList(query)
  const rows = unwrapData(payload)
  return (Array.isArray(rows) ? rows : []).map(sysDeptFromBackend)
}

/**
 * 岗位列表：GET /system/post/list
 * 后端为 TableDataInfo（Controller 调用 startPage），实测 pageNum/pageSize 生效并返回 total；
 * 权限 system:post:list。后端不返回所属部门，前端不做任何部门推断。
 * @param {object} params pageNum / pageSize / postCode / postName / status
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listSysPosts(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, ['postCode', 'postName', 'status']) }
  const payload = await remote.remoteSysPostList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysPostFromBackend), total }
}

/**
 * 当前登录用户个人资料：GET /system/user/profile
 * 响应为 AjaxResult + 顶层 roleGroup/postGroup/departmentName，因此整包交给适配层白名单映射；
 * 后端返回的完整 SysUser 含 password/delFlag 等内部字段，绝不透传到页面。
 * @returns {Promise<object>}
 */
export async function getSysProfile() {
  const payload = await remote.remoteSysProfile()
  return sysProfileFromBackend(payload || {})
}

/**
 * 通知公告列表：GET /system/notice/list
 * 后端为 TableDataInfo，实测分页生效；仅支持 noticeTitle / noticeType / createBy 三个筛选，
 * status 参数会被 Mapper 静默忽略，前端不传也不提供状态筛选。
 * 权限 system:notice:list。
 * @param {object} params pageNum / pageSize / noticeTitle / noticeType / createBy
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listSysNotices(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, ['noticeTitle', 'noticeType', 'createBy']) }
  const payload = await remote.remoteSysNoticeList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysNoticeFromBackend), total }
}

/**
 * 通知公告详情：GET /system/notice/{noticeId}
 * 权限 system:notice:query；用于查看正文，正文以纯文本渲染，不做 HTML 注入。
 * @param {string|number} id
 * @returns {Promise<object>}
 */
export async function getSysNotice(id) {
  const noticeId = String(id ?? '').trim()
  if (!noticeId) throw new Error('缺少公告编号，无法查询正文')
  const payload = await remote.remoteSysNoticeGet(noticeId)
  return sysNoticeFromBackend(unwrapData(payload) || {})
}

/**
 * 系统字典类型：GET /system/dict/type/list
 * 后端为 TableDataInfo，实测支持 pageNum/pageSize 并返回 total；
 * 权限 system:dict:list，只读。
 * @param {object} params pageNum / pageSize / dictName / dictType / status
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listSysDictTypes(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, SYS_DICT_TYPE_FILTERS) }
  const payload = await remote.remoteSysDictTypeList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysDictTypeFromBackend), total }
}

/**
 * 系统字典数据：GET /system/dict/data/list?dictType=…
 * dictType 为后端必需过滤条件；分页实测生效（total 为后端原值）。
 * 权限 system:dict:list，只读。
 * @param {object} params dictType（必填）/ pageNum / pageSize
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listSysDictData(params = {}) {
  const dictType = String(params.dictType || '').trim()
  if (!dictType) throw new Error('缺少字典类型编码（dictType），无法查询字典数据')
  const query = { dictType, ...pageQuery(params) }
  const payload = await remote.remoteSysDictDataList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysDictDataFromBackend), total }
}

/**
 * 系统参数配置列表：GET /system/config/list（S14.16A，只读）
 * 复用 api/10-system.js 已有 getSystemConfigList，不重复封装 HTTP 请求。
 * 后端为 TableDataInfo，startPage() 分页，total 为后端原值；
 * 权限 system:config:list，只读；不接入任何 config 写接口，也不调用 configKey/{key} 查询。
 * configValue 在 adapter 层做敏感键脱敏（fail-closed），原始值不透出到页面。
 * @param {object} params pageNum / pageSize / configName / configKey / configType
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function getSysConfigList(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, SYS_CONFIG_FILTERS) }
  const payload = await getSystemConfigList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(sysConfigFromBackend), total }
}

/**
 * 登录日志：GET /monitor/logininfor/list
 * @param {object} params pageNum / pageSize / userName / status / ipaddr / beginTime / endTime
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listLoginLogs(params = {}) {
  const query = {
    ...pageQuery(params),
    ...pickFilters(params, LOGIN_LOG_FILTERS),
    ...dateRangeQuery(params)
  }
  const payload = await listLogininforApi(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(loginLogFromBackend), total }
}

/**
 * 操作日志：GET /monitor/operlog/list
 * @param {object} params pageNum / pageSize / title / operName / businessType / status / beginTime / endTime
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listOperationLogs(params = {}) {
  const query = {
    ...pageQuery(params),
    ...pickFilters(params, OPER_LOG_FILTERS),
    ...dateRangeQuery(params)
  }
  const payload = await listOperlogApi(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(operationLogFromBackend), total }
}

/**
 * 权限审计快照：GET /permission/audit
 * 仅管理员可用；非管理员或登录信息未加载时直接拒绝，不发送请求。
 * @returns {Promise<object>} permissionAuditFromBackend 转换后的单一审计对象
 */
export async function getPermissionAuditSnapshot() {
  if (!isAdminUser()) {
    const err = new Error('仅管理员可查看权限审计')
    err.code = 403
    throw err
  }
  const payload = await getPermissionAudit()
  return permissionAuditFromBackend(unwrapData(payload))
}

/**
 * Agent 调用日志：GET /agent/audit/list
 * 该接口的 beginTime / endTime 为顶层参数，不是 params[]。
 * @param {object} params pageNum / pageSize / userName / intent / status / side / beginTime / endTime
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listAgentAuditLogs(params = {}) {
  const query = { ...pageQuery(params), ...pickFilters(params, AGENT_AUDIT_FILTERS) }
  if (params.beginTime) query.beginTime = params.beginTime
  if (params.endTime) query.endTime = params.endTime
  const payload = await getAgentAuditList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(agentAuditLogFromBackend), total }
}

/**
 * Agent 调用日志详情：GET /agent/audit/{id}
 * @param {string|number} id 审计记录 id（雪花值按字符串处理）
 * @returns {Promise<object>} agentAuditLogFromBackend 转换后的单条记录
 */
export async function getAgentAuditLogDetail(id) {
  const auditId = toStringId(id)
  if (!auditId) throw new Error('查询 Agent 审计详情失败：缺少合法的记录 id')
  const payload = await getAgentAuditById(auditId)
  return agentAuditLogFromBackend(unwrapData(payload))
}

/* ================= 异常工单（S13.8，只读） =================
 * GET /agent/alert/list?status&pageNum&pageSize -> TableDataInfo
 *   - 无 @PreAuthorize：仅要求登录；
 *   - SecurityUtils.isAdmin(userId==1)：管理员看全部，其他账号只看本人上报；
 *   - status 仅支持 PENDING / PROCESSING / RESOLVED / CLOSED。
 * GET /agent/alert/{id} -> AjaxResult.data=AgentAlert（含归属校验）
 * 不提供处理（PUT /{id}/handle，写 + role=admin）、上报（POST）与研判（GET /insight，
 * 内部先执行 dispatchService.markTimeout() 写库）入口，避免产生副作用。
 */
const AGENT_ALERT_STATUSES = ['PENDING', 'PROCESSING', 'RESOLVED', 'CLOSED']

/**
 * 异常工单分页列表。
 * @param {object} params pageNum / pageSize / status
 * @returns {Promise<{ list: object[], total: number|null }>}
 */
export async function listAgentAlerts(params = {}) {
  const query = pageQuery(params)
  if (AGENT_ALERT_STATUSES.includes(params.status)) query.status = params.status
  const payload = await getAgentAlertList(query)
  const { list, total } = pageOf(payload)
  return { list: list.map(agentAlertFromBackend), total }
}

/**
 * 异常工单详情。
 * @param {string|number} id 工单 id（雪花值按字符串处理）
 * @returns {Promise<object>} agentAlertFromBackend 转换后的单条记录
 */
export async function getAgentAlertDetail(id) {
  const alertId = toStringId(id)
  if (!alertId) throw new Error('查询异常工单详情失败：缺少合法的工单 id')
  return agentAlertFromBackend(unwrapData(await getAgentAlertById(alertId)))
}

/**
 * 上报异常工单：POST /agent/alert。
 * @param {{alertType?: string, description: string, workOrderId?: string, plotId?: string|number, occurTime?: string}} payload
 * @returns {Promise<{success?: boolean, message?: string, alertNo?: string, handlerName?: string, deadline?: string}>}
 */
export async function submitAgentAlert(payload = {}) {
  const description = String(payload.description || '').trim()
  if (!description) throw new Error('请填写异常现象描述')
  const body = {
    alertType: payload.alertType || '其他',
    description
  }
  if (payload.workOrderId) body.workOrderId = String(payload.workOrderId).trim()
  if (payload.plotId !== undefined && payload.plotId !== null && payload.plotId !== '') {
    body.plotId = payload.plotId
  }
  if (payload.occurTime) body.occurTime = payload.occurTime
  return unwrapData(await postAgentAlert(body)) || {}
}

/**
 * 处理异常工单：PUT /agent/alert/{id}/handle?status&handleResult（仅 admin）。
 */
export async function handleAgentAlert(id, { status, handleResult } = {}) {
  const alertId = toStringId(id)
  if (!alertId) throw new Error('处理异常工单失败：缺少合法的工单 id')
  if (!status) throw new Error('请选择处理状态')
  return putAgentAlertHandle(alertId, { status, handleResult: handleResult || '' })
}

/* ==================== S14.18A 数据分析（轨迹分析 + 用户统计，7 条只读接口） ====================
 * 后端依据（S14.17.1 逐条复核）：
 *   TrajectoryAnalysisController  /analysis/trajectory/**  无权限注解（登录即可），Service 纯读聚合，无写路径；
 *   UserStaticController          /static/user/**          无权限注解（登录即可），纯读 Redis/登录记录聚合，
 *                                                          /location 仅返回聚合的地区访问次数与占比，无个体信息。
 * 响应均为 AjaxResult { code, msg, data }；request.js 在 code=200 时返回整个 body。
 * 任何接口失败时由调用方区分 error/empty 状态，禁止把失败渲染成统计值 0。
 */

/** 近 30 天轨迹分析概览。@returns {Promise<object|null>} TrajectoryAnalysisDTO { startTime, endTime, totalTrajectories, plotQualityMap } */
export async function getTrajectoryAnalysisOverviewData() {
  return unwrapData(await getAnalysisTrajectoryOverview())
}

/**
 * 指定时间范围的轨迹分析。
 * 后端 @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")，参数缺失由前端显式报错，不代填默认值。
 */
export async function getTrajectoryAnalysisByTimeRange({ startTime, endTime } = {}) {
  if (!startTime || !endTime) throw new Error('请选择完整的开始与结束时间（yyyy-MM-dd HH:mm:ss）')
  return unwrapData(await getAnalysisTrajectoryTimeRange({ startTime, endTime }))
}

/** 指定地块的轨迹质量聚合。@returns {Promise<object|null>} TrajectoryQualityDTO（含 qualityScore / workTypeDistribution 等，不含原始轨迹点） */
export async function getTrajectoryQualityByPlot(plotId) {
  if (plotId === undefined || plotId === null || plotId === '') throw new Error('请先选择地块')
  return unwrapData(await getAnalysisTrajectoryQualityByPlotId(plotId))
}

/** 今日活跃用户数（DAU，Redis HyperLogLog 聚合）。@returns {Promise<number|null>} */
export async function getStaticUserDauCount() {
  return unwrapData(await getStaticUserDau())
}

/**
 * 登录次数统计：报表页为无参调用，后端返回累计值。
 * S15.5A 契约核对：/static/user/lc 的 startTime/endTime 是 LocalDateTime 且后端未标注
 * @DateTimeFormat，Spring 默认按 ISO（yyyy-MM-ddTHH:mm:ss）解析；若将来要做区间查询，
 * 必须先由后端补注解，前端不能按 yyyy-MM-dd HH:mm:ss 直接传参（会 400）。
 * 当前无参调用不存在该问题，此处仅纠正文档，不改变请求行为。
 */
export async function getStaticUserLoginCount(params = {}) {
  return unwrapData(await getStaticUserLc(params))
}

/** 注册用户数统计：报表页为无参调用，后端返回累计值；区间参数限制同 getStaticUserLoginCount。 */
export async function getStaticUserRegisterCount(params = {}) {
  return unwrapData(await getStaticUserRc(params))
}

/** 用户位置分布（聚合：location / visitCount / percentage）。@returns {Promise<Array|null>} */
export async function getStaticUserLocationStats() {
  const data = unwrapData(await getStaticUserLocation())
  return Array.isArray(data) ? data : null
}

/**
 * 地块选项（轨迹质量分析的选择器数据源）：复用 remoteLandList 首页分页结果，
 * 不重复建 API、不做全量抓取；仅取 id/name/address 供选择展示。
 */
export async function listLandOptions(pageSize = 50) {
  const payload = await remote.remoteLandList({ pageNum: 1, pageSize })
  const rows = rowsOf(payload)
  return rows.map(landFromBackend).map((l) => ({ id: l.id, name: l.name, address: l.address }))
}
