/**
 * 真实后端接口集合
 * ---------------------------------------------------------------
 * 全部方法来自 src/api（依据《AgriNav接口清单.md》308 个接口生成）。
 * 这里保留旧的文件名与别名，供 services/api.js 及历史代码调用；
 * 路径、HTTP 方法与文档逐条对应，字段转换仍由 utils/adapter.js 负责。
 */
import { get, post, put, del } from '@/utils/request'
import * as api from '@/api'

/* ---------- 地块 ----------
 * 后端分页口径（S12.5 修正）：
 *   GET /landPlot        LandPlotController 只接受 current/size，且均 @NotNull；
 *   GET /landPlot/query  分页字段在 LandPlotQueryDTO 内同样为 current/size。
 * 前端全站使用 pageNum/pageSize，必须在这里映射，否则每次翻页都会请求第 1 页（重复数据 / 搜索结果被截断）。
 */
export const remoteLandList = ({ pageNum = 1, pageSize = 1000, ...rest } = {}, config) =>
  get('/landPlot', { current: pageNum, size: pageSize, ...rest }, config)
export const remoteLandLedger = ({ pageNum, pageSize, keyword, district, village }) =>
  get('/landPlot/ledger', { current: pageNum, size: pageSize, keyword, district, village })
export const remoteLandLedgerOverview = ({ keyword, district, village } = {}) =>
  get('/landPlot/ledger/overview', { keyword, district, village })
export const remoteLandLedgerSummary = () => get('/landPlot/ledger/summary')
export const remoteLandRegions = () => get('/landPlot/regions')
export const remoteLandTeamLeaders = () => get('/landPlot/regions/team-leaders')
export const remoteLandRegionCreate = (body) => post('/landPlot/regions', body)
export const remoteLandRegionUpdate = (deptId, body) => put(`/landPlot/regions/${encodeURIComponent(deptId)}`, body)
export const remoteLandRegionDelete = (deptId) => del(`/landPlot/regions/${encodeURIComponent(deptId)}`)
export const remoteLandRegionAssign = (body) => put('/landPlot/regions/assign', body)
export const remoteLandVillages = () => get('/landPlot/villages')
export const remoteLandVillageCreate = (villageName) => post('/landPlot/villages', { villageName })
export const remoteLandQuery = ({ pageNum = 1, pageSize = 1000, ...rest } = {}) =>
  api.getLandPlotQuery({ current: pageNum, size: pageSize, ...rest })
export const remoteLandGet = (id) => api.getLandPlotById(id)
export const remoteLandHeatmap = () => api.getLandPlotHeatmap()
/* GET /landPlot/area —— 参数 addressCode(Long，默认 0) + level(1省/2市/3区县/4乡镇/5村，默认 1)
 * 响应 data = Map<地址名, AddressAreaDTO{ code, name, level, pcode, category, area }>，area 单位与地块 landArea 一致（亩）
 * 暂未接入页面：地块仅保存 address 文本、无行政区划编码；且后端按 address LIKE 名称聚合、无数据归属过滤，
 * 无法保证统计准确性，故仅修正封装签名，不发起调用。
 */
export const remoteLandArea = (addressCode = 0, level = 1) =>
  api.getLandPlotArea({ addressCode, level })
/* 行政区划五级（只读，权限 field:address:check）：
 * 响应为 AjaxResult.data = LandAddress[] { code, name, level, pcode, category }
 * getCity/getDistrict/getVillage/getHamlet 均以 { code: 上级编码 } 作为请求体
 */
export const remoteProvinceList = () => api.getLandAddressGetProvince()
export const remoteCityList = (provinceCode) => api.postLandAddressGetCity({ code: provinceCode })
export const remoteDistrictList = (cityCode) => api.postLandAddressGetDistrict({ code: cityCode })
export const remoteVillageList = (districtCode) => api.postLandAddressGetVillage({ code: districtCode })
export const remoteHamletList = (villageCode) => api.postLandAddressGetHamlet({ code: villageCode })
/* 地块维护（写，页面暂无入口）：
 * POST /landPlot、PUT /landPlot 均为 multipart/form-data，
 * 必填字段为 landPlot（LandPlotVO 的 JSON 字符串）与 file（MultipartFile，源码未声明 required=false）。
 */
export const remoteLandCreate = (form) => api.postLandPlot(form)
export const remoteLandUpdate = (form) => api.putLandPlot(form)
export const remoteLandDelete = (id) => api.removeLandPlotById(id)
export const remoteLandRestore = (id) => api.putLandPlotById(id)
export const remoteLandSplitSource = (id) => get(`/landPlot/${id}/split`)
export const remoteLandSplitPreview = (id, line) => post(`/landPlot/${id}/split/preview`, line)
export const remoteLandSplit = (id, line) => post(`/landPlot/${id}/split`, line)
export const remoteLandBoundary = (id) => get(`/landPlot/${id}/boundary`)
export const remoteLandBoundaryVersions = (id, before) => get(`/landPlot/${id}/boundary/versions`, { before })
export const remoteLandBoundaryPreview = (id, change) => post(`/landPlot/${id}/boundary/preview`, change)
export const remoteLandBoundarySave = (id, change) => put(`/landPlot/${id}/boundary`, change)
export const remoteLandWorkDefaults = (id) => get(`/landPlot/${id}/work-defaults`)
export const remoteSaveLandWorkDefaults = (id, defaults) => put(`/landPlot/${id}/work-defaults`, defaults)
export const remoteLandMergePreview = (data) => post('/landPlot/merge/preview', data)
export const remoteLandMerge = (data) => post('/landPlot/merge', data)
export const remoteLandMergeSources = (id) => get(`/landPlot/merge/${id}/sources`)
/* 地块导入（写）：multipart 字段名固定为 file；dryRun=true 仅预检不写库，默认 true */
export const remoteLandImportGeoJson = (form, params) => api.postLandPlotImportGeojson(form, params)
export const remoteLandImportShapefile = (form, params) => api.postLandPlotImportShapefile(form, params)
export const remoteLandImportExcel = (form, params) => api.postLandPlotImportExcel(form, params)
/* 地块边界与分组（S14.3A）：三个接口均为只读，分组写入接口 field:square:update 未落地，不封装 */
export const remoteLandBoundaryCheck = (params) => api.getLandPlotBoundaryCheck(params)
export const remoteLandGroups = (params) => api.getLandPlotGroups(params)
export const remoteLandGroupAssignments = (params) => api.getLandPlotGroupsAssignments(params)

/* ---------- AI 问答路由 ----------
 * GET /llm/route?message&side&conversationId
 * 注意：后端每次调用都会新建/续写会话记录（QuestionRoutingService.route），属写副作用；
 * 未确认鉴权与会话归属前不要在共享/生产环境启用。
 */
export const remoteLlmRoute = (params, config) => api.getLlmRoute(params, config)
export const remoteLlmToolConfirm = (params, config) => api.getLlmToolConfirm(params, config)

/* ---------- Agent 会话留存（只读） ----------
 * GET /agent/conversation/list  分页列表（userName/nickName/side/beginTime/endTime）
 * GET /agent/conversation/{id}  会话详情（conversation + messages[]）
 * 后端未限制菜单权限，但会话归属鉴权尚未确认：默认不启用，见 Workbench 开关。
 */
export const remoteAgentConversationList = (params) => api.getAgentConversationList(params)
export const remoteAgentConversationGet = (id) => api.getAgentConversationById(id)

/* ---------- 异常工单（只读，S13.8） ----------
 * GET /agent/alert/list?status&pageNum&pageSize  TableDataInfo
 *   - 无 @PreAuthorize，仅登录即可访问；
 *   - SecurityUtils.isAdmin 以 userId==1 判定，管理员看全部，其他账号只看本人上报。
 * GET /agent/alert/{id}  详情，含归属校验（非本人/不存在返回业务错误）
 * 未接入（有副作用/写操作）：PUT /{id}/handle 处理、POST 上报、GET /insight 研判。
 */
export const remoteAgentAlertList = (params) => api.getAgentAlertList(params)
export const remoteAgentAlertGet = (id) => api.getAgentAlertById(id)

/* ---------- 农机返回 / 农机类型（S13.5） ----------
 * GET  /agriculturalMachineryType/list?pageNum&pageSize  登录即可，无权限注解
 * POST /agriculturalMachinery/add   multipart：agriculturalMachinery(JSON) + image(可选，多文件)
 * PUT  /agriculturalMachinery       multipart：同上，DTO 需带 id
 * DELETE /agriculturalMachinery/{id} 单台下架（不是 /signOut/{username} 按用户清退）
 *
 * S13.31 新增农机类型字典维护：
 * POST /agriculturalMachineryType/add   @RequestBody AgriculturalMachineryType { name, status }
 * PUT  /agriculturalMachineryType       @RequestBody AgriculturalMachineryType { id, name, status }（无路径变量）
 * DELETE /agriculturalMachineryType/{id} 后端逻辑删除 status→DELETED
 */
export const remoteMachineryTypeList = (params) => get('/agriculturalMachineryType/list', params)
export const remoteMachineryTypeAdd = (data) => post('/agriculturalMachineryType/add', data)
export const remoteMachineryTypeUpdate = (data) => put('/agriculturalMachineryType', data)
export const remoteMachineryTypeDelete = (id) => del(`/agriculturalMachineryType/${encodeURIComponent(id)}`)
export const remoteMachineryCreate = (form) => post('/agriculturalMachinery/add', form)
export const remoteMachineryUpdate = (form) => put('/agriculturalMachinery', form)
export const remoteMachineryTakeDown = (id) => del(`/agriculturalMachinery/${encodeURIComponent(id)}`)
export const remoteMachineryRelist = (id) => put(`/agriculturalMachinery/relist/${encodeURIComponent(id)}`)
export const remoteMachineryRemove = (id) => del(`/agriculturalMachinery/remove/${encodeURIComponent(id)}`)

/* ---------- 轨迹核算与回放（S13.6，均为只读接口） ----------
 * POST /trajectory/accounting/preview  Body PreviewRequest{plotId,widthCm,segments}
 * GET  /trajectory/accounting?trajectoryId  归档重算，不回填历史面积
 * GET  /trajectory/playback?type&trajectoryId&phone&startTime&endTime
 * GET  /trajectory/playback/anomalies?trajectoryId&type&startTime&endTime
 */
export const remoteAccountingPreview = (body) => post('/trajectory/accounting/preview', body)
export const remoteAccountingArchived = (trajectoryId) => get('/trajectory/accounting', { trajectoryId })
export const remoteArchiveWorkorder = (trajectoryId) => post('/trajectory/accounting/archive', undefined, { trajectoryId })
export const remoteTrajectoryPlayback = (params) => get('/trajectory/playback', params)
export const remoteTrajectoryAnomalies = (params) => get('/trajectory/playback/anomalies', params)
/* 实时监控（2026-12-10 新增后端接口）：在作业单最新定位 + 在线状态
 * Controller: TrajectoryLiveController
 *   GET  /trajectory/live/monitor  → { rows[], summary{working,online,offline,withPoint,onlineWindowSeconds,now} }
 *   POST /trajectory/live/report   （App 手机端推点，CMS 不调用）
 * 在线判定：距最近一次上报 ≤ onlineWindowSeconds（当前 20 秒）。
 */
export const remoteTrajectoryLiveMonitor = (params) => get('/trajectory/live/monitor', params)
/* 作业中暂存点轨迹（GET /trajectory/accounting/live?trajectoryId=），管理员/队长可查他人 */
export const remoteTrajectoryLiveTrack = (params) => get('/trajectory/accounting/live', params)
/* 手机实测（自由行走）：创建/清理无边界演示作业单，手机浏览器真实 GPS 上报 */
export const remoteTrajectoryWalkStart = (body = {}) => post('/trajectory/live/walk/start', body)
export const remoteTrajectoryWalkStop = (body = {}) => post('/trajectory/live/walk/stop', body)
export const remoteTrajectoryLiveReport = (body) => post('/trajectory/live/report', body)
/* S14.27E：轨迹人工修正只读查询（B-12，仅 GET） */
export const remoteTrajectoryCorrections = (params) => get('/trajectory/playback/corrections', params)
export const remoteTrajectoryCorrectionHistory = (params) => get('/trajectory/playback/corrections/history', params)
/* S14.27F-2：POST /trajectory/playback/corrections 点级修正【仅封装，本轮禁止在页面调用】
 * Controller: apply(@RequestParam String trajectoryId, @RequestBody Request request)
 * 严格遵循 post(url, data, params, config) 签名：第 2 位 data=JSON body，第 3 位 params={trajectoryId}=query。
 * 注意：trajectoryId 是 @RequestParam（query），不能写进 body；body 为 {requestId,action,reason,point}。
 * 本轮只准备封装，WorkorderList.vue 不 import 本函数，任何按钮不得触发；提交功能待后续明确授权后接入。
 */
export const remoteTrajectoryCorrectionApply = (body, params, config) =>
  post('/trajectory/playback/corrections', body, params, config)

/* ---------- 农机 / 机手 ---------- */
export const remoteMachineList = (data = {}, pageNum = 1, pageSize = 1000, config) =>
  post('/agriculturalMachinery/list', data, { pageNum, pageSize }, config)
export const remoteMachineTypeList = () => api.getAgriculturalMachineryTypeList()
export const remoteFarmWorkList = (query = {}) => {
  const { pageNum = 1, pageSize = 1000, ...rest } = query
  return post('/farmWork/list', rest, { pageNum, pageSize })
}
/**
 * 寻找农机（作业需求）真实写接口，来自 FarmWorkController.java：
 *   POST   /farmWork/add      新增，@PreAuthorize('home:farmWork:add')
 *   PUT    /farmWork          更新，@PreAuthorize('home:farmWork:update')
 *   DELETE /farmWork/{id}     下架（status 置为 NO_LONGER_AVAILABLE=1），@PreAuthorize('home:farmWork:delete')
 * 三者请求/响应契约明确，因此可直接接入，不需要 mock 兜底。
 */
export const remoteFarmWorkAdd = (data) => post('/farmWork/add', data)
export const remoteFarmWorkUpdate = (data) => put('/farmWork', data)
export const remoteFarmWorkDelete = (id) => del(`/farmWork/${encodeURIComponent(id)}`)

/* ---------- 作物字典（S13.31 补齐 CRUD） ----------
 * GET  /crop/getCrop              AjaxResult.data = Crop[]（返回可用作物）
 * POST /crop/addCrop              @RequestBody Crop { name/cropName, ... }
 * POST /crop/updateCrop           @RequestBody Crop（后端用 POST 不是 PUT）
 * DELETE /crop/deleteCrop?cropId=  query param cropId；后端同步停用 crop_work 关联
 */
export const remoteCropList = () => get('/crop/getCrop')
export const remoteCropAdd = (data) => post('/crop/addCrop', data)
export const remoteCropUpdate = (data) => post('/crop/updateCrop', data)
export const remoteCropDelete = (cropId) => del('/crop/deleteCrop', { cropId })

/* ---------- 作业项字典（S13.31 补齐 CRUD） ----------
 * GET  /fieldWork/list              AjaxResult.data = FieldWork[]（全量可用作业项字典，非唯一类型）
 * POST /fieldWork/updateWork        @RequestBody FieldWork（FieldWorkController.updateWork）
 * DELETE /fieldWork/deleteWork?workId=  query param workId；逻辑删除 is_deleted=1，同步 crop_work.is_available
 * GET  /fieldWork/listUnique        WorkType 唯一类型字典（remoteWorkTypeList）
 * POST /fieldWork/addWork           @RequestBody FieldWork（只提交作业项名称，默认关联全部可用作物）
 */
export const remoteFieldWorkDictList = () => get('/fieldWork/list')
export const remoteFieldWorkDictAdd = (data) => post('/fieldWork/addWork', data)
export const remoteFieldWorkDictUpdate = (data) => post('/fieldWork/updateWork', data)
export const remoteFieldWorkDictDelete = (workId) => del('/fieldWork/deleteWork', { workId })

/* ---------- 作业类型（唯一类型字典） ---------- */
/** GET /fieldWork/listUnique -> WorkType 列表（id / workName / createTime / updateTime / delete） */
export const remoteWorkTypeList = () => get('/fieldWork/listUnique')

/* ---------- 作业 / 轨迹 ---------- */
export const remoteWorkingLandPlot = (params = {}) => get('/workingLandPlot', { pageNum: 1, pageSize: 1000, ...params })
export const remoteEffectiveTrajectory = (data = {}, config) => {
  const { pageNum = 1, pageSize = 1000, ...body } = data
  return post('/effectiveTrajectory/conditions', body, { pageNum, pageSize }, config)
}
export const remotePlotWorkOrders = (params) => get('/effectiveTrajectory/byPlot', params)
/* 补录上报面积：POST /effectiveTrajectory/reportArea（query 参数） */
export const remoteReportArea = (trajectoryId, reportedArea) =>
  post('/effectiveTrajectory/reportArea', undefined, { trajectoryId, reportedArea })
export const remoteOriginalTrajectory = (params = {}) =>
  get('/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime', params)
/** 文档：GET /landPlot/byCoordinate（按经纬度查地块） */
export const remoteTrajectoryByCoord = (params = {}) => api.getLandPlotByCoordinate(params)
/** 文档无 /trajectoryInfo/list，改用 POST /effectiveTrajectory 查询当前用户轨迹 */
export const remoteTrajectoryInfo = (data = {}) => api.postEffectiveTrajectory(data)

/* ---------- 结算 / 复核 / 单价 ---------- */
export const remoteSettlementOperators = () => get('/settlement/operators')
export const remoteSettlementList = (params = {}) => api.getSettlementList(params)
export const remoteSettlementDetail = (id) => api.getSettlementById(String(id))
export const remoteSettlementItems = (id) => api.getSettlementItemsById(String(id))
export const remoteSettlementGenerate = (params = {}) => post('/settlement/generate', undefined, params)
export const remoteSettlementSupplement = (params = {}) => post('/settlement/supplement', undefined, params)
/**
 * 结算状态更新：后端 PUT /settlement/status 接收 @RequestParam Long id + Short status。
 * 雪花 Long 主键先转字符串防丢精度。
 */
export const remoteSettlementConfirm = (id, status) => put('/settlement/status', undefined, { id: String(id), status })
export const remoteReviewList = (params = {}) => api.getReviewRequestList(params)
export const remoteReviewSubmit = (data) => post('/reviewRequest', data)
/**
 * 复核接口后端使用 @RequestParam Long id 接收 ReviewRequest 主键。
 * 雪花 Long 需先转字符串再交给 request 层处理，避免 JS Number 丢精度。
 */
export const remoteReviewApplyArea = (id) => post(`/reviewRequest/${id}/apply-area`, {})
export const remoteReviewInitial = (id, pass, comment) => put('/reviewRequest/initial', undefined, { id: String(id), pass, comment })
export const remoteReviewFinal = (id, pass, comment) => put('/reviewRequest/final', undefined, { id: String(id), pass, comment })
export const remotePriceRuleList = (params = {}) => api.getPricingRuleList(params)
export const remotePriceRuleUpdate = (data) => put('/pricingRule', data)
/* 新增/删除单价规则：DELETE 为真实物理删除（后端 deleteByIds），不是停用 */
export const remotePriceRuleCreate = (data) => post('/pricingRule', data)
export const remotePriceRuleDelete = (ids) => del(`/pricingRule/${encodeURIComponent(ids)}`)
/* 结算单导出：后端以 Excel 流写入响应，需要 blob + Content-Disposition 文件名 */
export const remoteSettlementExport = (id) =>
  post(`/settlement/export/${encodeURIComponent(id)}`, undefined, undefined, { responseType: 'blob', withHeaders: true })

/* ---------- 知识库（A-08 RAG，KnowledgeBaseController） ----------
 * 响应结构（源码核对）：
 *   /stats       AjaxResult.data = 切片总数（数字）
 *   /list        AjaxResult.data = KnowledgeDocument[]{id,docId,title,category,source,chunkNo,content}
 *   /search      AjaxResult.data = KnowledgeDocument[]（后端不返回相似度分数）
 *   /ask         AjaxResult.data = KnowledgeAnswer{content,sources[],retrieved}
 *   /faq/list    AjaxResult.data = FaqDocument[]{id,faqId,category,question,keywords[],answer}
 * 权限：查询类接口无 @PreAuthorize；rebuild 两个接口为 @ss.hasRole('admin') 且有写副作用。
 */
export const remoteKnowledgeStats = () => get('/knowledge/stats')
export const remoteKnowledgeList = () => get('/knowledge/list')
export const remoteKnowledgeSearch = (question, topK = 4) => get('/knowledge/search', { question, topK })
export const remoteKnowledgeAsk = (question) => get('/knowledge/ask', { question })
/** 管理员上传知识文档：multipart(file, title, category, source)，解析后增量入 ES/pgvector */
export const remoteKnowledgeUpload = (form) => post('/knowledge/upload', form)
export const remoteKnowledgeFaqList = () => get('/knowledge/faq/list')
/* ---------- RAG 自学习（S14.28D 读，S14.28G 写入口） ----------
 * GET /learning/list?status=PENDING|DRAFTED|APPROVED|REJECTED
 * 响应 AjaxResult.data = AgentLearningPending[]（非分页全量，后端按 askCount 降序 + createTime 升序）
 * 权限 @ss.hasRole('admin')；approve/reject 仍不封装、不调用。
 */
export const remoteLearningList = (status) => get('/learning/list', status ? { status } : undefined)
/** 管理员专用：为待处理问题批量生成 FAQ 草稿（S14.28G；守卫加固 S14.28G-2）。
 * 真实调用 DeepSeek 大模型，产生实际 API 费用并修改记录状态；limit 放 query 参数，无请求体。
 * 后端无幂等/并发锁，重复或并发触发会重复计费并可能覆盖草稿——页面侧以 localStorage
 * 任务守卫 + 二次确认 + loading 防重降低风险，但守卫不能彻底解决后端并发问题。
 * timeout 必须由调用方显式传入（request.js 默认不超时，本接口同步阻塞整批处理完才返回）。 */
export const remoteLearningDraft = (limit = 1, config = {}) =>
  post('/learning/draft', undefined, { limit }, config)
/** 管理员专用：审核通过并入库（S14.28I）。POST /learning/approve/{id}，无请求体。
 * 真实副作用：记录置 APPROVED、分配 KB-AL-NNN 编号、写入 ES 知识切片索引（含真实 DashScope embedding 调用，可能产生少量费用）。
 * 后端状态门禁：仅 DRAFTED 可审核（重复提交返回业务错误）；APPROVED 为终态不可撤销。
 * timeout 必须由调用方显式传入（含 embedding 网络调用）；id 必须为数字字符串，严禁 Number 转换（DB bigint 超出 JS 安全整数）。 */
export const remoteLearningApprove = (id, config = {}) =>
  post(`/learning/approve/${encodeURIComponent(id)}`, undefined, undefined, config)
/** 管理员专用：驳回草稿（S14.28I）。POST /learning/reject/{id}?reason=xxx，reason 走 query（request.js 统一 encodeURIComponent 编码），无 JSON body。
 * 纯 DB 更新（REJECTED + 驳回原因 + 审核人），不写 ES、不产生 embedding 费用；仅 DRAFTED 可操作，REJECTED 为终态。 */
export const remoteLearningReject = (id, reason, config = {}) =>
  post(`/learning/reject/${encodeURIComponent(id)}`, undefined, reason ? { reason } : undefined, config)
/** 管理员专用，会重建 ES 索引（写副作用）。本轮仅封装，页面不提供触发入口。 */
export const remoteKnowledgeRebuild = () => post('/knowledge/rebuild')
/** 管理员专用，会重建 FAQ 索引（写副作用）。本轮仅封装，页面不提供触发入口。 */
export const remoteKnowledgeFaqRebuild = () => post('/knowledge/faq/rebuild')

/* ---------- 大屏统计 ---------- */
// 仅当前 Dashboard/Report 已接入的只读接口声明裸 JSON；区域统计在 S13.30 补齐。
const rawScreen = (endpoint) => endpoint(undefined, { responseContract: 'raw-json' })
/** 带 query 参数的裸 JSON /screen GET 快捷；仅用于需要 provinceCode 的下钻接口。 */
const rawScreenWith = (endpoint, params) => endpoint(params, { responseContract: 'raw-json' })
export const remoteScreen = {
  activeUser: () => rawScreen(api.getScreenGetActiveUserPercentage),
  totalArea: () => rawScreen(api.getScreenGetLandPlotsTotalArea),
  farmWork: () => rawScreen(api.getScreenGetFinishedFarmWorkPercentage),
  trajectory: () => rawScreen(api.getScreenGetTrajectoryNumByMonth),
  landPlotNum: () => rawScreen(api.getScreenGetLandPlotNumByMonth),
  statistics: () => rawScreen(api.getScreenGetScreenStatistics),
  /**
   * 全国各省地块数量 —— S13.30 启用。
   * 与 getLandPlotCountByProvice 完全等价（后端同 Service 方法），前端只调一次。
   * 返回裸 JSON 数组 ProvinceVO[]：{ name: '省份名', value: 地块数 }。
   */
  provinceWithin: () => rawScreen(api.getScreenGetLandPlotsWithinProvince),
  /** 农活最多省份 —— 返回裸 JSON 对象 ProvinceVO：{ name, value }；异常时返回空对象。 */
  mostFarmWorkProvince: () => rawScreen(api.getScreenGetMostFarmWorkProvince),
  /** 省内下钻：返回裸 JSON 数组；后端无结果时返回 null。 */
  provinceDetailed: (provinceCode) => rawScreenWith(api.getScreenGetLandPlotCountInDetailedProvince, { provinceCode }),
  biggestFieldWorkType: () => rawScreen(api.getScreenGetBiggestFieldWorkType),
  mostFieldWorkType: () => rawScreen(api.getScreenGetMostFieldWorkType),
  mostCrop: () => rawScreen(api.getScreenGetMostCrop),
  cropSituation: () => rawScreen(api.getScreenGetCropSituation),
  // 后端 SQL 异常仍按失败处理；只有成功返回的裸数组才由请求层接受。
  farmWorkInfo: () => rawScreen(api.getScreenGetFarmWorkInfo)
}

/* ---------- 地址辅助 ---------- */
/**
 * 获取省份列表，用于建立 name → code 映射以支持省内下钻。
 * 普通 AjaxResult 包装：AjaxResult.data = LandAddress[]（含 code、name）。
 */
export const remoteProvinces = () => get('/landAddress/getProvince')

/* ---------- 报表（B-13/B-14） ---------- */
/** GET /report/statistics 支持起止日期、片区、作业类型和机手 */
export const remoteReportStatistics = (params = {}) => get('/report/statistics', params)

/* ---------- 登录 ---------- */
export const remoteLogin = (username, password, code, uuid) =>
  post('/login', { username, password, code, uuid })

/* ---------- 系统字典（只读，S14.11A） ----------
 * GET /system/dict/type/list?pageNum&pageSize&dictName&dictType&status  TableDataInfo
 *   —— 实测返回 total=10，pageNum/pageSize 生效；字段 dictId/dictName/dictType/status/remark。
 * GET /system/dict/data/list?dictType&pageNum&pageSize                  TableDataInfo
 *   —— 实测 dictType 过滤与分页均生效（pageNum=2&pageSize=1 返回第二行且 total=2）。
 * 两者权限均为 system:dict:list，且都是只读列表。
 * 这里直接复用 src/api/10-system.js 既有封装，不重复定义路径；
 * 新增/编辑/删除/refreshCache（DELETE，清缓存副作用）本轮不封装。
 */
export const remoteSysDictTypeList = (params) => api.getSystemDictTypeList(params)
export const remoteSysDictDataList = (params) => api.getSystemDictDataList(params)

/* ---------- 部门（只读，S14.11B） ----------
 * GET /system/dept/list?deptName&status&deptId&parentId
 *   —— 实测 AjaxResult.data = SysDept[]（扁平数组，children 恒为 []、parentName 恒为 null），
 *      SQL 排序为 parent_id, order_num；权限 system:dept:list；
 *      Service 层有 @DataScope(deptAlias = "d")，非管理员按角色数据范围收窄
 *      （「仅本人」范围因缺少 userAlias 会拼 dept_id = 0，属于 fail-closed，返回空）。
 * 只读封装；新增/修改/删除本轮不接入。
 */
export const remoteSysDeptList = (params) => api.getSystemDeptList(params)

/* ---------- 岗位（只读，S14.11C） ----------
 * GET /system/post/list?pageNum&pageSize&postCode&postName&status   TableDataInfo（Controller 调用 startPage，实测分页生效）
 *   —— 权限 system:post:list；
 *      Service 层 selectPostList 无 @DataScope，且 SysPostMapper.xml 的 selectPostVo
 *      只查 post_id/post_code/post_name/post_sort/status/create_by/create_time/remark，
 *      sys_post 表不存在部门列，数据范围过滤在物理上不适用；
 *      返回字段不含手机号等个人敏感信息。
 * GET /system/post/optionselect —— Controller 无 @PreAuthorize，任意登录用户即可读取全量岗位，
 *   存在越权读取面，本轮不接入（仅记录为后端待办）。
 * 只读封装；新增/修改/删除/启停不接入。
 */
export const remoteSysPostList = (params) => api.getSystemPostList(params)

/* ---------- 通知公告（只读，S14.11D） ----------
 * GET /system/notice/list?pageNum&pageSize&noticeTitle&noticeType&createBy   TableDataInfo
 *   —— 权限 system:notice:list；Controller 调用 startPage，实测分页生效（total=2）。
 *      注意：SysNoticeMapper.xml 的 selectNoticeList 只实现了 noticeTitle/noticeType/createBy
 *      三个条件，**status 参数会被静默忽略**（实测 status=1 仍返回 total=2），因此前端不提供状态筛选。
 * GET /system/notice/{noticeId}   AjaxResult，权限 system:notice:query，用于查看正文。
 * 与 /system/notification/**（SpEL 500）完全无关，不接入。
 * 只读封装；新增/修改/删除不接入。
 */
export const remoteSysNoticeList = (params) => api.getSystemNoticeList(params)
export const remoteSysNoticeGet = (id) => api.getSystemNoticeByNoticeId(id)

/* ---------- 个人中心（只读，S14.11E） ----------
 * GET /system/user/profile
 *   —— 无权限注解，仅要求登录；响应为 AjaxResult + 顶层 roleGroup/postGroup/departmentName，
 *      data 是完整 SysUser（实测含 password/delFlag/admin 等内部字段），必须白名单适配。
 * 未接入（本轮只审计，不开放写操作）：
 *   PUT /system/user/profile            修改昵称/邮箱/手机号/性别，userId 取自登录态，含唯一性校验与缓存刷新；
 *   PUT /system/user/profile/updatePwd  旧密码校验 + BCrypt 加密，更新缓存，不强制其他会话失效；
 *   POST /system/user/profile/avatar    multipart avatarfile → MinIO，写库并更新缓存，返回 imgUrl；
 *   PUT /system/user/profile/phoneNumber 需短信验证码，会删除当前 token 并以新手机号重新登录，
 *                                       且默认密码取手机号后 N 位（高风险副作用）。
 */
export const remoteSysProfile = () => api.getSystemUserProfile()

/* ---------- 用户详情 / 部门筛选树（只读，S14.11F） ----------
 * GET /system/user/{userId}   AjaxResult：data=完整 SysUser，另有顶层 roles/posts（全量候选）
 *                            与 roleIds/postIds（该用户已分配），已分配关系按 ID 精确匹配。
 *                             权限 system:user:query + checkUserDataScope，非管理员越权访问他人会报错。
 * GET /system/user/deptTree   部门筛选树 [{ id, label, children }]，权限 system:user:list。
 * 只读封装；新增/修改/删除/重置密码/授权角色等写接口不接入。
 */
export const remoteSysUserGet = (id) => api.getSystemUserByUserId(id)
export const remoteSysUserDeptTree = () => api.getSystemUserDeptTree()

/* ---------- 角色详情 / 已分配用户（只读，S14.11G） ----------
 * GET /system/role/{roleId}               权限 system:role:query + checkRoleDataScope；
 *   data 含 menuIds/deptIds/permissions 等，前端仅取展示字段。
 * GET /system/role/authUser/allocatedList 权限 system:role:list + @DataScope；
 *   返回 TableDataInfo，rows 为完整 SysUser（含 password），必须复用 sysUserFromBackend 白名单。
 * 未接入：unallocatedList（授权前置，展示价值低且易与写操作混淆）、
 *        deptTree/{roleId}（自定义数据权限的写前置）、optionselect（与列表重复）、
 *        POST/PUT/DELETE、dataScope、changeStatus、authUser/cancel|cancelAll|selectAll（写）。
 */
export const remoteSysRoleGet = (id) => api.getSystemRoleByRoleId(id)
export const remoteSysRoleAllocatedUsers = (params) => api.getSystemRoleAuthUserAllocatedList(params)
