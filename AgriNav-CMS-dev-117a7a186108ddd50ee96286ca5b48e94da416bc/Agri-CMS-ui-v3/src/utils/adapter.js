/**
 * 数据契约适配层
 * 把老版本若依后端的真实数据（WKT 边界、字符串 ID、Short 状态、经纬度）
 * 转换成新 web 视图模型所需的结构，保证页面零改动。
 */

/** 解析 PostGIS WKT：POLYGON ((lng lat, lng lat, ...)) -> [[lng, lat], ...] */
export function parseWktPoints(wkt) {
  if (!wkt || typeof wkt !== 'string') return []
  const inner = wkt.match(/\(\((.*?)\)\)/s) || wkt.match(/\((.*?)\)/s)
  if (!inner) return []
  return inner[1]
    .split(',')
    .map((pair) => pair.trim().split(/[\s,]+/).map(Number))
    .filter((p) => p.length >= 2 && p.every((n) => !Number.isNaN(n)))
    .map((p) => [p[0], p[1]])
}

/** 解析 WKT POINT -> [lng, lat] */
export function parseWktPoint(wkt) {
  if (!wkt || typeof wkt !== 'string') return null
  const inner = wkt.match(/POINT\s*\(\s*([^)]+)\)/i)
  if (!inner) return null
  const nums = inner[1].trim().split(/[\s,]+/).map(Number)
  return nums.length >= 2 ? [nums[0], nums[1]] : null
}

/** 后端 Point[] / 已有坐标数组 / WKT 统一转换为地图轨迹及逐点时间。 */
export function trajectoryPointsFromBackend(points) {
  if (typeof points === 'string') return { track: parseWktPoints(points), trackTimes: [] }
  const track = []
  const trackTimes = []
  for (const point of Array.isArray(points) ? points : []) {
    const lng = Array.isArray(point) ? point[0] : point?.longitude ?? point?.lng ?? point?.lon
    const lat = Array.isArray(point) ? point[1] : point?.latitude ?? point?.lat
    const x = Number(lng)
    const y = Number(lat)
    if (!Number.isFinite(x) || !Number.isFinite(y)) continue
    track.push([x, y])
    trackTimes.push(Array.isArray(point) ? point[2] || '' : point?.time || '')
  }
  return { track, trackTimes }
}

/**
 * 后端 LocalDateTime 序列化成 "2026-12-09T20:36:14.600591"（6 位微秒、无时区）。
 * 这种字符串不符合 ECMAScript 日期格式（小数位只能是 3 位），浏览器会回退成按 UTC 解析，
 * 再按本地时区输出就整体偏 +8 小时（20:36 显示成次日 04:36）。
 * 业务时间列本来就存北京时间墙上时间，这里统一裁成 "YYYY-MM-DD HH:mm:ss" 的墙上时间，
 * 既消除解析歧义，也不再让下游任何 new Date() 做出时区换算。
 */
export function wallClockTime(value) {
  const text = str(value).trim()
  if (!text) return ''
  const m = text.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})[T ](\d{1,2}):(\d{2})(?::(\d{2}))?/)
  if (!m) return text
  const pad = (v) => String(v).padStart(2, '0')
  return `${m[1]}-${pad(m[2])}-${pad(m[3])} ${pad(m[4])}:${m[5]}:${pad(m[6] || '0')}`
}

export const num = (v, d = 0) => {
  const n = Number(v)
  return Number.isFinite(n) ? n : d
}
export const optionalNum = (v) => {
  if (v === undefined || v === null || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
const str = (v, d = '') => (v === undefined || v === null ? d : String(v))

/** ID 在视图模型中统一使用字符串；已经丢失精度的 Number 不继续传播。 */
export function toStringId(value) {
  if (!['string', 'number', 'bigint'].includes(typeof value)) return ''
  if (typeof value === 'number' && !Number.isSafeInteger(value)) return ''
  const text = String(value).trim()
  return /^(?:NaN|Infinity|null|undefined)$/i.test(text) ? '' : text
}

/** List<String> 始终保留字符串，并过滤空值及非法 ID。 */
export function toStringIdList(list) {
  return (Array.isArray(list) ? list : []).map(toStringId).filter(Boolean)
}

/** List<Long>：安全整数提交 Number，超出安全范围的数字字符串原样提交。 */
export function toLongIdList(list) {
  return toStringIdList(list)
    .filter((id) => /^\d+$/.test(id))
    .map((id) => {
      const value = Number(id)
      return Number.isSafeInteger(value) ? value : id
    })
}

/** 后端图片字段 -> 可访问 URL。后端返回相对路径 /profile/... 时自动拼接 API 前缀 */
export function imageUrl(value, fallback = '') {
  if (!value || typeof value !== 'string') return fallback
  if (/^(https?:|data:|blob:)/.test(value)) return value
  if (value.startsWith('/')) {
    // /profile/ 是后端的静态资源路径（老版本由 Nginx /profile -> cms:8088）
    const base = (import.meta.env.VITE_APP_BASE_API || '/dev-api').trim().replace(/\/$/, '')
    return value.startsWith('/profile') ? base + value : value
  }
  return value
}

/** 地块照片由后端关联到地块。 */
export function landImage(row = {}) {
  return imageUrl(row.image)
}

/** 用农机 id 分配本地农机实拍图 */
export function machineImage(row = {}, index = 0) {
  const fromBackend = imageUrl(row.image || row.machineImage)
  if (fromBackend) return fromBackend
  const key = String(row.id ?? index)
  const m = key.match(/(\d+)/)
  const n = m ? Number(m[1]) : index + 1
  return `/images/M${String(((n - 1) % 8) + 1).padStart(3, '0')}_1.jpg`
}

/** 注意：后端不存在片区字段，禁止用地址文本推断片区；地块/农机的真实分组由分组接口提供。 */


/** 后端 LandPlot -> web 地块视图模型 */
export function landFromBackend(row = {}, index = 0) {
  const points = parseWktPoints(row.boundary)
  const center = parseWktPoint(row.centerPoint) || (points.length
    ? [
        points.reduce((s, p) => s + p[0], 0) / points.length,
        points.reduce((s, p) => s + p[1], 0) / points.length
      ]
    : [0, 0])
  const id = str(row.id)
  return {
    id,
    code: row.landCode || row.plotCode || '',
    name: row.landName || '未命名地块',
    // 片区统一取地块所属部门（dept_id -> sys_dept），台账接口返回 district；
    // 地块详情接口（/landPlot/{id}）无该字段时保持空，页面用台账行的值回填。
    district: row.district || '',
    // 行政村：台账接口按 VILLAGE 分组（缺失时按地址解析兜底）返回 village
    village: row.village || '',
    address: row.address || '',
    // 后端 landType 是地块性质分类（"插花地" / "新增"），不是作物，不能映射到 crop
    landType: row.landType || '',
    // 后端 LandPlotVO 无 crop / cropId 字段；作物属于农机与工单的业务字段，地块不得复制或臆造
    area: optionalNum(row.landArea),
    // 后端无作业状态字段：不再默认“待作业”，留空由页面显示“—”
    status: row.status || '',
    // 后端无地块单价字段：保持 null，页面显示“—”，不显示 0
    price: row.price === null || row.price === undefined ? null : optionalNum(row.price),
    width: optionalNum(row.width),
    // 后端无地力等级字段：不再默认“一类”
    grade: row.grade || '',
    owner: row.ownerName || '',
    // 户主电话：建农活时用作「现场联系人电话」的默认值
    ownerPhone: row.ownerPhone || '',
    soil: row.soil || '',
    slope: row.slope || '',
    demo: row.demo === true,
    points,
    center,
    // 真实经纬度单独保留，供高德地图使用
    lnglat: points,
    centerLngLat: center,
    // 后端无版本号字段：不再默认 V1.0
    version: row.version || '',
    updatedAt: row.updateTime || row.createTime || '',
    lastWork: row.lastWork || '',
    workCount: optionalNum(row.workCount),
    quality: row.quality || '',
    boundaryWkt: row.boundary || '',
    image: landImage(row),
    raw: row
  }
}

/**
 * 后端 AgriculturalMachinery（语义为“农机找活”发布信息）-> web 农机视图模型
 *
 * 重要：后端实体仅含 id / name / typeId / phoneNumber / status / createBy / createTime /
 * updateBy / updateTime / havingGrainCarrier / endTime / addressPrefix。
 * status 取值仅为 Constants.AVAILABLE=0（上架/有效）与 NO_LONGER_AVAILABLE=1（已下架），
 * 不是“作业中/待机/离线/维修”作业态；后者后端无字段，不得伪造。
 */
/**
 * 解析后端在线字段：仅识别 boolean 与明确的 0/1、true/false 字符串。
 * 注意 "0"/"false" 绝不能被当作在线；无法识别的值返回 null（按“暂无在线状态”处理）。
 */
function parseOnlineFlag(raw) {
  if (raw === true || raw === 1) return true
  if (raw === false || raw === 0) return false
  if (typeof raw === 'string') {
    const v = raw.trim().toLowerCase()
    if (['1', 'true', 'online', 'yes', 'on'].includes(v)) return true
    if (['0', 'false', 'offline', 'no', 'off'].includes(v)) return false
  }
  return null
}

export function machineFromBackend(row = {}, index = 0) {
  const id = str(row.id)
  // 后端 AgriculturalMachineryVO.image 是 List<String>，旧实现按字符串传给 imageUrl 会恒为空，
  // 导致有真实档案图片时仍回退本地示意图。这里统一按列表解析，保留全部图片 URL。
  const backendImages = (Array.isArray(row.image) ? row.image : (row.image ? [row.image] : []))
    .map((v) => imageUrl(v))
    .filter(Boolean)
  const backendImage = backendImages[0] || imageUrl(row.machineImage)
  const status = num(row.status, 0)
  const available = status === 0
  // 后端无农机定位字段：仅接受后端真实返回的像素位（当前不存在），绝不按索引生成假坐标
  const pos = Array.isArray(row.pos) && row.pos.length >= 2 ? row.pos : null
  const lng = num(row.longitude ?? row.lng, NaN)
  const lat = num(row.latitude ?? row.lat, NaN)
  // 后端农机实体只有上架/下架（status），没有真实在线字段。
  // 仅当后端明确返回 online 时才允许展示在线状态；不得由上架/作业态推算。
  const onlineValue = parseOnlineFlag(row.online)
  const hasOnlineStatus = onlineValue !== null
  return {
    id,
    // 后端 name 是「农机找活名称」，不是型号；型号由 typeName（农机类型字典）表达
    name: row.name || '未命名',
    // 后端无农机编号字段；id 是数据库主键，页面只能标注为「记录ID」
    type: row.typeName || row.type || '农机',
    // 后端农机实体只有 addressPrefix（地址前缀），无片区/分组字段，禁止按地址文本推断片区
    district: '',
    address: row.addressPrefix || '',
    // 后端 location 是真实「作业区域」字段（List<String>），用于表单预设与回显
    location: Array.isArray(row.location) ? row.location : [],
    // 后端无农机-机手关联表，不提供 operatorId/operatorName，页面不得展示“关联机手”
    // phoneNumber 是后端「联系方式」字段，不能当作机手电话或机手姓名
    phone: row.phoneNumber || '',
    // 在线状态：仅后端明确字段可用，否则为 null（页面显示“暂无在线状态数据”）
    online: onlineValue,
    hasOnlineStatus,
    // 上架/下架是独立业务状态，与在线状态无关
    available,
    // 后端无真实作业态来源时保持 null，页面显示“暂无作业状态”，不做推算
    workStatus: row.workStatus || null,
    // 后端无作业统计字段：缺失即为 null，禁止用 num() 兜底成 0
    totalArea: optionalNum(row.totalArea),
    efficiency: optionalNum(row.efficiency),
    todayArea: optionalNum(row.todayArea),
    speed: optionalNum(row.speed),
    fuel: optionalNum(row.fuel),
    pos,
    lnglat: Number.isFinite(lng) && Number.isFinite(lat) ? [lng, lat] : null,
    landId: str(row.landId),
    // 后端农机无地块/名称字段，不臆造 landName
    // endTime 是截止日期（有效期至），不得当作最后上报时间
    endTime: row.endTime || '',
    havingGrainCarrier: !!row.havingGrainCarrier,
    purchase: row.purchase || '',
    maintainAt: row.maintainAt || '',
    image: backendImage || machineImage(row, index),
    // 后端返回的全部图片 URL（后端无图片时为空数组，页面按示意图标注处理）
    images: backendImages,
    imageSource: backendImage ? 'backend' : 'local',
    // 适用作业类型（work 表 ID，逗号分隔）与作业量统计：后端有值才展示，缺省为 null/空，不造假
    workTypeIds: row.workTypeIds || '',
    workTypeNames: row.workTypeNames || '',
    // 农机所属片区 / 机手（后端按联系方式匹配机手账号）
    deptId: row.deptId != null ? String(row.deptId) : '',
    deptName: row.deptName || '',
    operatorName: row.operatorName || '',
    workStatus: row.workStatus || '',
    todayArea: row.todayArea ?? null,
    efficiency: row.efficiency ?? null,
    totalArea: row.totalArea ?? null,
    raw: row
  }
}

/**
 * 后端 FarmWorkVO（POST /farmWork/list，业务语义为“发布找农机的作业需求”）-> 调度任务视图模型
 *
 * 这是后端唯一能够承载“待派单作业任务”的真实数据源。必须严格按 FarmWorkVO 实际字段映射：
 *   id(String) / name / area(BigDecimal) / endTime(LocalDateTime) / phoneNumber /
 *   createTime / createBy(用户名) / status(Integer) / updateTime / updateBy /
 *   cropId(List<Long>) / workTypeId(List<Long>) / landPlotId(List<String>) /
 *   cropName / workTypeName / landPlotName / landPlotImage / landAddress（后 5 个为 List<String>）
 *
 * 后端【不存在】的字段一律不得伪造：
 *   machineId / machineName / landName / operatorId / operatorName / progress / priority / distance / efficiency / score
 * 页面据此展示“未分配”或显式空态，而不是给出看似真实的假值。
 *
 * status 语义（Constants：AVAILABLE=0、NO_LONGER_AVAILABLE=1；FarmWorkServiceImpl.DELETE=2 已被 list 排除）：
 *   0 -> 可接单（待接单）
 *   1 -> 已结束（可能是到期自动结束，也可能是被撤回下架）
 * 后端没有“待派单/待执行/作业中/超时”这些状态，前端不得凭空映射。
 */
export function farmWorkTaskFromBackend(row = {}) {
  const statusNum = row.status === null || row.status === undefined || row.status === ''
    ? null
    : Number(row.status)
  const landPlotId = toStringIdList(row.landPlotId)
  const landPlotName = Array.isArray(row.landPlotName) ? row.landPlotName.filter(Boolean) : []
  return {
    id: toStringId(row.id),
    name: row.name || '',
    // 后端 area 是 BigDecimal 可为 null（作业亩数）；S14.25B 改为缺失即 null，
    // 页面（FarmWorkList formatArea / DispatchBoard ?? '—'）按缺失态显示，真实 0 仍显示 0
    area: optionalNum(row.area),
    // 实际完成面积：该农活下已归档作业单 GPS 核算面积合计，未核算前为 null
    actualArea: optionalNum(row.actualArea),
    endTime: row.endTime || '',
    deadline: row.endTime || '',
    phoneNumber: row.phoneNumber || '',
    createTime: row.createTime || '',
    createdAt: row.createTime || '',
    createBy: row.createBy || '',
    updateTime: row.updateTime || '',
    updateBy: row.updateBy || '',
    status: statusNum,
    // 进行中的派单（DISPATCHED/ACCEPTED）：status 仍是 0（可接单）时用它判断真实状态、隐藏派单入口
    dispatchStatus: row.dispatchStatus || '',
    dispatchId: row.dispatchId != null ? toStringId(row.dispatchId) : '',
    dispatchAssigneeNick: row.dispatchAssigneeNick || '',
    // 关联：作业需求 - 地块 是多对多，列表语义上是数组，不能塌缩成单个 landId
    landPlotId,
    landPlotName,
    landAddress: Array.isArray(row.landAddress) ? row.landAddress.filter(Boolean) : [],
    landPlotImage: Array.isArray(row.landPlotImage) ? row.landPlotImage.filter(Boolean) : [],
    cropId: toStringIdList(row.cropId),
    cropName: Array.isArray(row.cropName) ? row.cropName.filter(Boolean) : [],
    workTypeId: toStringIdList(row.workTypeId),
    workTypeName: Array.isArray(row.workTypeName) ? row.workTypeName.filter(Boolean) : [],
    /* ---- 以下三个是「派生的便捷字段」，仅取首元素，不代表后端只有一个地块 ---- */
    // 首个关联地块 id：仅为兼容按单地块检索的历史调用方（如 monitor 的 activeTask 匹配）
    landId: landPlotId[0] || '',
    landName: landPlotName[0] || '',
    type: (Array.isArray(row.workTypeName) ? row.workTypeName.filter(Boolean)[0] : '') || '',
    raw: row
  }
}

/** 后端 ReviewRequest -> web 复核申请视图模型。用于轨迹与复核流程关联。 */
export function reviewRequestFromBackend(row = {}) {
  return {
    id: toStringId(row.id),
    reviewNo: row.reviewNo || '',
    trajectoryInfoId: row.trajectoryInfoId || '',
    phoneNumber: row.phoneNumber || '',
    plotId: toStringId(row.plotId),
    workType: row.workType || '',
    systemArea: optionalNum(row.systemArea),
    claimedArea: optionalNum(row.claimedArea),
    reason: row.reason || '',
    status: row.status === null || row.status === undefined ? null : Number(row.status),
    statusLabel: reviewStatusToLabel(row.status),
    initialReviewer: row.initialReviewer || '',
    initialComment: row.initialComment || '',
    initialTime: row.initialTime || '',
    finalReviewer: row.finalReviewer || '',
    finalComment: row.finalComment || '',
    finalTime: row.finalTime || '',
    createBy: row.createBy || '',
    createTime: row.createTime || '',
    updateTime: row.updateTime || '',
    raw: row
  }
}
const REVIEW_STATUS = { 0: '待初核', 1: '初核通过', 2: '初核驳回', 3: '终审通过', 4: '终审驳回' }
const reviewStatusToLabel = (s) => REVIEW_STATUS[Number(s)] || ''

/** 后端 Trajectory VO -> web 作业单视图模型。缺失业务字段保留为空，不伪造核算结果。 */
export function workorderFromBackend(row = {}) {
  const id = toStringId(row.trajectoryInfoId ?? row.id)
  const parsed = trajectoryPointsFromBackend(row.points ?? row.boundary)
  const track = Array.isArray(row.track) ? row.track : parsed.track
  const trackTimes = Array.isArray(row.trackTimes) ? row.trackTimes : parsed.trackTimes
  const startAt = wallClockTime(row.startAt || row.startTime || row.createTime || '')
  const endAt = wallClockTime(row.endAt || row.endTime || '')
  const startText = String(startAt)
  const endText = String(endAt)
  const start = startAt ? new Date(startText.includes('T') ? startText : startText.replace(/-/g, '/')).getTime() : NaN
  const end = endAt ? new Date(endText.includes('T') ? endText : endText.replace(/-/g, '/')).getTime() : NaN
  const derivedDuration = Number.isFinite(start) && Number.isFinite(end) && end >= start
    ? Math.round((end - start) / 60000)
    : null
  return {
    id,
    taskId: toStringId(row.taskId),
    // 后端 Trajectory.checkNull 在无地块时把 plotId 置为 -1（缺省 long 还可能为 0），
    // 这些都不是真实地块主键，必须归一为空，避免详情高亮/幅宽试算提交非法 plotId。
    landId: (() => {
      const value = toStringId(row.plotId ?? row.landId)
      return /^\d+$/.test(value) && Number(value) > 0 ? value : ''
    })(),
    // location 是作业地点/地址，不是地块名称；后端 Trajectory 没有 landName 字段
    location: row.location || '',
    // 后端 Trajectory 无片区字段（仅有 location 地址与 plotId），禁止按地址文本推断片区
    district: '',
    crop: row.crop || '',
    machineId: toStringId(row.machineId),
    // 后端 Trajectory 没有 operatorId；operatorName 由后端按 phoneNumber 反查系统用户昵称补齐
    phoneNumber: row.phoneNumber || '',
    operatorName: row.operatorName || '',
    type: row.workType || row.type || '',
    width: num(row.width),
    status: row.statusText || '',
    // 作业中但已暂停：作业单保留、不计工时，App 可继续作业
    paused: row.paused === true,
    pausedAt: row.pausedAt || '',
    pausedSeconds: optionalNum(row.pausedSeconds) ?? 0,
    startAt,
    endAt,
    duration: optionalNum(row.duration) ?? derivedDuration,
    pointCount: optionalNum(row.pointCount) ?? track.length,
    // 农户/终端上报面积（后端 reportedArea）；effectiveArea 为平台按 GPS 轨迹核算的实际面积（后端 area）
    gpsArea: optionalNum(row.gpsArea),
    reportedArea: optionalNum(row.reportedArea),
    effectiveArea: optionalNum(row.area ?? row.effectiveArea),
    // 正式归档标记与暂存预估面积（后端 archived/estimateArea），预估不等于已核算
    archived: row.archived === true,
    estimateArea: optionalNum(row.estimateArea),
    landArea: optionalNum(row.landArea),
    diffRate: optionalNum(row.diffRate),
    anomalies: Array.isArray(row.anomalies) ? row.anomalies : [],
    track,
    trackTimes,
    landPoints: row.landPoints || [],
    reviewedBy: row.reviewedBy || '',
    reviewedAt: row.reviewedAt || '',
    reviewNote: row.reviewNote || '',
    logs: row.logs || [],
    lnglatTrack: track,
    raw: row
  }
}

/**
 * 后端 Settlement -> web 结算单视图模型
 *
 * 后端 Settlement 实体真实字段：
 *   id(雪花Long, 序列化为字符串), settlementNo,
 *   periodType(Short: 1=月 2=季), periodStart(LocalDate), periodEnd(LocalDate),
 *   phoneNumber(String),
 *   totalArea(BigDecimal), totalAmount(BigDecimal),
 *   status(Short: 0=已生成 1=已确认 2=已付款),
 *   createBy, createTime, updateTime
 *
 * 后端不存在的字段（前端不得伪造）：operatorName / operatorId / district / deduction / operator。
 */
export function statementFromBackend(row = {}) {
  // 业务单号 settlementNo 与数据库主键 id 是两套标识：id 仅用于页面展示，接口一律用 settlementId
  const id = str(row.settlementNo ?? row.id)
  const statusMap = { 0: '已生成', 1: '已确认', 2: '已付款' }
  return {
    id,
    settlementId: str(row.id),
    // 周期：前后端都没有"半月"概念，后端只有 periodType(1/2) + periodStart/periodEnd
    periodType: optionalNum(row.periodType),
    periodStart: row.periodStart || '',
    periodEnd: row.periodEnd || '',
    period: row.periodStart && row.periodEnd ? `${row.periodStart} ~ ${row.periodEnd}` : '',
    cycle: '', // 后端无"半月/自然月"展示字段，前端不伪造
    phoneNumber: row.phoneNumber || '',
    // 后端 Settlement 只有 phoneNumber（联系方式），没有操作人姓名/ID；不得把手机号当姓名或用户 ID
    district: '', // 后端无片区
    area: optionalNum(row.totalArea),
    amount: optionalNum(row.totalAmount),
    deduction: null, // 后端无扣减概念，生成时 totalAmount = Σ(area × unitPrice)
    status: row.statusText || statusMap[num(row.status, -1)] || '',
    statusRaw: row.status === null || row.status === undefined ? null : Number(row.status),
    // 补差结算单：settlementType=1，sourceSettlementId 指向原结算单
    settlementType: optionalNum(row.settlementType) ?? 0,
    sourceSettlementId: str(row.sourceSettlementId),
    remark: row.remark || '',
    createdAt: row.createTime || '',
    updatedAt: row.updateTime || '',
    createBy: row.createBy || '',
    raw: row
  }
}

/** SettlementItem 明细（列表 API 不带地块名称等信息，需额外 join 或用 plotId 关联） */
export function settlementItemFromBackend(row = {}) {
  return {
    id: str(row.id),
    settlementId: str(row.settlementId),
    trajectoryInfoId: row.trajectoryInfoId || '',
    plotId: str(row.plotId),
    type: row.workType || '',
    area: optionalNum(row.area),
    price: optionalNum(row.unitPrice),
    amount: optionalNum(row.amount),
    deduction: null, // SettlementItem 无扣减
    reason: '', // 无扣减原因
    createTime: row.createTime || '',
    raw: row
  }
}

/**
 * 后端 PricingRule -> web 单价规则视图模型（S12.5 契约修正）
 * 后端真实字段（PricingRule.java / pricing_rule 表）：
 *   id / ruleName / workType(Long) / unitPrice(BigDecimal) / minArea / maxArea / status(0 启用 1 停用)
 * 后端不存在 price、grade（地块等级）、effectiveDate（生效日期）字段，
 * 因此前端不再生成等级与生效日期，也不从其它字段推算单价。
 * unit 仅为界面展示单位（元/亩），非后端字段。
 */
export function priceRuleFromBackend(row = {}) {
  const maxArea = row.maxArea === null || row.maxArea === undefined ? null : optionalNum(row.maxArea)
  return {
    id: str(row.id),
    name: row.ruleName || '',
    workType: row.workType === null || row.workType === undefined ? '' : row.workType,
    unitPrice: optionalNum(row.unitPrice),
    minArea: optionalNum(row.minArea),
    maxArea,
    status: num(row.status, 0) === 1 ? '停用' : '启用',
    unit: '元/亩',
    raw: row
  }
}

/** 后端 KnowledgeDocument(record) -> web 知识切片视图模型 */
export function knowledgeDocFromBackend(row = {}) {
  const content = row.content || ''
  return {
    id: str(row.id),
    docId: str(row.docId),
    title: row.title || row.docId || '未命名文档',
    category: row.category || '未分类',
    source: row.source || '',
    chunkNo: optionalNum(row.chunkNo),
    content,
    contentSize: content.length,
    raw: row
  }
}

/**
 * 后端 FaqDocument(record) -> web 常见问题话术视图模型
 *
 * 真实字段（FaqDocument.java，索引 agri_faq，来源 classpath:faq/faq-base.json）：
 *   id / faqId / category / question / keywords(List<String>) / answer
 * 后端不提供话术的版本、生效状态、适用角色与命中统计，这里不补造。
 */
export function knowledgeFaqFromBackend(row = {}) {
  const answer = row.answer || ''
  return {
    id: str(row.id),
    faqId: str(row.faqId || row.id),
    category: row.category || '未分类',
    question: row.question || '未填写标准问题',
    keywords: Array.isArray(row.keywords) ? row.keywords.filter((k) => k !== null && k !== undefined).map((k) => String(k)) : [],
    answer,
    answerSize: answer.length,
    raw: row
  }
}

/**
 * 后端 WorkDispatch（/dispatch/list、/dispatch/{id}、派单接口返回值）-> 调度视图模型
 *
 * 真实字段（WorkDispatch.java）：
 *   id(Long→ToStringSerializer→字符串) / dispatchNo / farmWorkId(String) / farmWorkName /
 *   plotId(Long，未做字符串序列化) / workType / assigneeId(String) / assigneeName / assigneeNick /
 *   deadline / status / dispatchBy / dispatchTime / acceptTime / completeTime / remark
 *
 * 约定：
 *   - 所有 ID 一律字符串化，页面禁止对 ID 做数值运算；
 *   - status 为后端字符串枚举，中文文案只做展示映射，不改写原值；
 *   - workType 是后端 work_dispatch.work_type 的原始值：新派单（doDispatch）未赋值，
 *     历史/导入数据中可能是作业类型编码（如实测的 "4002"），前端原样展示，
 *     不猜测名称；作业类型字典接口 /workType/list 当前返回 500，无法翻译成名称；
 */
const DISPATCH_STATUS_LABEL = {
  DISPATCHED: '待接单',
  ACCEPTED: '进行中',
  COMPLETED: '已完成',
  TIMEOUT: '已超时',
  CANCELLED: '已取消'
}

export function workDispatchFromBackend(row = {}) {
  const status = row.status || ''
  return {
    id: toStringId(row.id),
    dispatchNo: row.dispatchNo || '',
    farmWorkId: toStringId(row.farmWorkId),
    farmWorkName: row.farmWorkName || '',
    plotId: toStringId(row.plotId),
    workType: row.workType || '',
    // 作业类型名称：后端填 workTypeName，旧数据只有编码时退回编码展示
    workTypeName: row.workTypeName || '',
    machineId: toStringId(row.machineId),
    machineName: row.machineName || '',
    // 派单单价（元/亩）：可为空，null 表示未约定单价，由价格规则兜底
    unitPrice: optionalNum(row.unitPrice),
    assigneeId: toStringId(row.assigneeId),
    assigneeName: row.assigneeName || '',
    assigneeNick: row.assigneeNick || '',
    deadline: row.deadline || '',
    status,
    statusLabel: DISPATCH_STATUS_LABEL[status] || status,
    dispatchBy: toStringId(row.dispatchBy),
    dispatchTime: row.dispatchTime || '',
    acceptTime: row.acceptTime || '',
    completeTime: row.completeTime || '',
    remark: row.remark || '',
    raw: row
  }
}

/** 后端通用分页响应 -> 数组 */
export function rowsOf(payload) {
  if (!payload) return []
  if (Array.isArray(payload)) return payload
  const data = payload.data
  if (Array.isArray(data)) return data
  return payload.rows || data?.rows || payload.list || data?.list || []
}

/**
 * 后端通用分页响应 -> { list, total }
 * 只有在后端确实返回 total 时才给出数字；后端未返回 total 时 total 为 null，
 * 由调用方按“后端未提供总数”处理，不得用 list.length 冒充。
 */
export function pageOf(payload) {
  const list = rowsOf(payload)
  const raw = payload?.total
  const total = raw === undefined || raw === null || raw === '' ? null : num(raw, 0)
  return { list, total }
}

/* ==========================================================================
 * 系统管理（S10.2）数据契约适配
 * --------------------------------------------------------------------------
 * 约束：
 *   - 仅做字段白名单转换，禁止把后端对象整体透传给页面；
 *   - 严禁返回 password / delFlag 等敏感字段；
 *   - ID 一律按字符串安全处理；
 *   - 后端不存在的字段不补造，不用 mock 默认值填充业务信息。
 * ========================================================================== */

const asObject = (value) => (value && typeof value === 'object' ? value : {})
const asList = (value) => (Array.isArray(value) ? value : [])

/** 数据权限码值（来源：DataScopeAspect 常量 / SysRole 字段注释 / PermissionAuditService） */
const DATA_SCOPE_LABEL = {
  '1': '全部数据',
  '2': '自定义数据',
  '3': '本部门数据',
  '4': '本部门及以下数据',
  '5': '仅本人数据'
}

/** dataScope 码值 -> 中文标签；未知码值显式返回“未知数据范围”，不做猜测归类。 */
export function dataScopeLabel(code) {
  const key = str(code).trim()
  return DATA_SCOPE_LABEL[key] || '未知数据范围'
}

/** 通用启用状态：0 正常 / 1 停用（sys_normal_disable） */
const sysStatusLabel = (value) => ({ '0': '正常', '1': '停用' }[str(value).trim()] || '未知状态')

/** 登录结果：0 成功 / 1 失败 */
const loginResultLabel = (value) => ({ '0': '成功', '1': '失败' }[str(value).trim()] || '未知结果')

/** 操作日志状态：0 正常 / 1 异常 */
const operationStatusLabel = (value) => ({ '0': '正常', '1': '异常' }[str(value).trim()] || '未知状态')

/**
 * 后端 SysUser -> 系统用户视图模型（严格白名单）
 *
 * 真实字段：userId / userName / nickName / email / phonenumber / status /
 *          loginIp / loginDate / deptId / dept.deptName
 * 禁止输出：password / delFlag / roles 等未展示字段。
 */
export function sysUserFromBackend(row = {}) {
  const source = asObject(row)
  const dept = asObject(source.dept)
  return {
    id: toStringId(source.userId),
    userName: str(source.userName),
    nickName: str(source.nickName),
    phone: str(source.phonenumber),
    email: str(source.email),
    deptId: toStringId(source.deptId),
    deptName: dept.deptName ? str(dept.deptName) : '',
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status),
    loginDate: str(source.loginDate),
    loginIp: str(source.loginIp)
  }
}

/**
 * 后端 SysRole -> 系统角色视图模型
 *
 * 真实字段：roleId / roleName / roleKey / roleSort / dataScope / status
 * 角色权限菜单集合必须由菜单树接口单独获取，不能假设列表已含完整 permissions。
 */
export function sysRoleFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.roleId),
    roleName: str(source.roleName),
    roleKey: str(source.roleKey),
    roleSort: optionalNum(source.roleSort),
    dataScope: str(source.dataScope),
    dataScopeLabel: dataScopeLabel(source.dataScope),
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status)
  }
}

/**
 * 后端 SysDictType -> 系统字典类型视图模型（S14.11A，只读）
 *
 * 真实字段：dictId / dictName / dictType / status / remark / createTime
 * 后端该接口不返回字典数据明细，也不返回 dictType 的用途描述，禁止补造。
 */
export function sysDictTypeFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.dictId),
    dictName: str(source.dictName),
    dictType: str(source.dictType),
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status),
    remark: str(source.remark),
    createTime: str(source.createTime)
  }
}

/**
 * 后端 SysDictData -> 系统字典数据视图模型（S14.11A，只读）
 *
 * 真实字段：dictCode / dictSort / dictLabel / dictValue / dictType /
 *          cssClass / listClass / isDefault / status / remark / createTime
 * isDefault 为后端原始 'Y'/'N'，由页面决定展示文案，不在适配层臆断。
 */
export function sysDictDataFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.dictCode),
    dictSort: optionalNum(source.dictSort),
    dictLabel: str(source.dictLabel),
    dictValue: str(source.dictValue),
    dictType: str(source.dictType),
    cssClass: str(source.cssClass),
    listClass: str(source.listClass),
    isDefault: str(source.isDefault),
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status),
    remark: str(source.remark),
    createTime: str(source.createTime)
  }
}

/* ---------------- 系统参数配置（S14.16A，只读） ---------------- */

/** 敏感配置键关键词（大小写不敏感）：键名命中即整体脱敏，不看值的内容。 */
const SYS_CONFIG_SENSITIVE_KEY = /password|passwd|pwd|token|secret|accesskey|privatekey|credential|apikey|appkey|authkey|signature/i

/** 常见凭据值形态：JWT、云厂商 AK/SK 前缀、Bearer、长 base64/hex、带凭据的连接串。 */
const SYS_CONFIG_SENSITIVE_VALUE = [
  /^(eyJ|AKIA|LTAI|sk-|ghp_|github_pat_|xox[bap]-)/,
  /^bearer\s+\S+/i,
  /^[A-Za-z0-9+/_=-]{40,}$/,
  /(jdbc|mongodb|redis|mysql):\/\/[^\s/@]+:[^\s/@]+@/i
]

/**
 * 经后端源码与业务语义确认、可明文展示的配置键（精确匹配，非种子数据推断）：
 * - sys.account.captchaEnabled：SysConfigServiceImpl#selectCaptchaEnabled 以 Convert.toBool 读为布尔开关；
 * - sys.account.registerUser：SysRegisterController 以 "true".equals(...) 读为布尔开关。
 * 两键值域均为 true/false，不含凭据。其余键（含 skinName/sideTheme 等无源码引用佐证者）不在白名单。
 */
const SYS_CONFIG_PLAIN_KEYS = new Set([
  'sys.account.captchaEnabled',
  'sys.account.registerUser'
])

/**
 * 系统参数值脱敏（fail-closed，S14.16B/S14.16B-1）：
 * 1. 默认所有配置值一律脱敏；
 * 2. 仅当配置键精确命中源码确认的布尔白名单，且值 trim 后严格为 true/false（大小写不敏感）时，
 *    才允许展示该值（返回 trim 后的布尔字面量）；null、空串、数字、任意文本等一律脱敏；
 * 3. 敏感关键词（键名）或凭据形态（值）命中时强制脱敏，优先级最高，不可被白名单覆盖；
 * 4. 原始值在适配层即被丢弃，不进入页面、日志、错误提示或调试输出。
 */
export function maskSysConfigValue(configKey, configValue) {
  const key = String(configKey || '').trim()
  const value = str(configValue)
  if (SYS_CONFIG_SENSITIVE_KEY.test(key)) return '******'
  if (value && SYS_CONFIG_SENSITIVE_VALUE.some((re) => re.test(value))) return '******'
  if (SYS_CONFIG_PLAIN_KEYS.has(key) && /^(true|false)$/i.test(value.trim())) return value.trim()
  return '******'
}

/**
 * 后端 SysConfig -> 系统参数配置视图模型（S14.16A，只读）
 *
 * 真实字段：configId / configName / configKey / configValue / configType /
 *          createBy / createTime / updateBy / updateTime / remark
 * 白名单剔除 createBy/updateBy（页面不需要）；configValue 经 maskSysConfigValue 脱敏，
 * valueMasked 标记该行值是否被脱敏，供页面展示"已脱敏"角标。
 */
export function sysConfigFromBackend(row = {}) {
  const source = asObject(row)
  const configKey = str(source.configKey)
  const configValue = str(source.configValue)
  const maskedValue = maskSysConfigValue(configKey, configValue)
  return {
    id: toStringId(source.configId),
    configName: str(source.configName),
    configKey,
    configType: str(source.configType),
    configValue: maskedValue,
    valueMasked: maskedValue === '******',
    remark: str(source.remark),
    createTime: str(source.createTime)
  }
}

/**
 * 后端 SysDept -> 部门视图模型（S14.11B，只读）
 *
 * 真实字段：deptId / parentId / ancestors / deptName / orderNum / leader / phone / email / status
 * /system/dept/list 返回的是扁平数组：children 恒为空数组、parentName 恒为 null，
 * 因此这里不输出 children/parentName，层级关系由页面依据真实 parentId 组装，不做名称猜测。
 */
export function sysDeptFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.deptId),
    parentId: toStringId(source.parentId),
    ancestors: str(source.ancestors),
    deptName: str(source.deptName),
    orderNum: optionalNum(source.orderNum),
    leader: str(source.leader),
    phone: str(source.phone),
    email: str(source.email),
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status)
  }
}

/**
 * 后端 SysPost -> 岗位视图模型（S14.11C，只读）
 *
 * 真实字段：postId / postCode / postName / postSort / status / createBy / createTime / remark
 * sys_post 表没有部门字段，后端也不返回所属部门，禁止按岗位名称推断部门归属。
 */
export function sysPostFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.postId),
    postCode: str(source.postCode),
    postName: str(source.postName),
    postSort: optionalNum(source.postSort),
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status),
    remark: str(source.remark),
    createTime: str(source.createTime)
  }
}

/**
 * 后端 SysNotice -> 通知公告视图模型（S14.11D，只读）
 *
 * 真实字段：noticeId / noticeTitle / noticeType / noticeContent / status /
 *          createBy / createTime / updateBy / updateTime / remark
 * noticeType/status 的语义来自后端 SysNotice 注释：1通知 2公告；0正常 1关闭。
 * noticeContent 后端按 cast(... as char) 返回，可能是纯文本也可能是 HTML，
 * 因此前端一律以纯文本渲染，绝不做 v-html 注入。
 */
export function sysNoticeFromBackend(row = {}) {
  const source = asObject(row)
  const type = str(source.noticeType)
  return {
    id: toStringId(source.noticeId),
    noticeTitle: str(source.noticeTitle),
    noticeType: type,
    noticeTypeLabel: type === '1' ? '通知' : type === '2' ? '公告' : (type ? `未知(${type})` : '—'),
    noticeContent: str(source.noticeContent),
    status: str(source.status),
    statusLabel: sysStatusLabel(source.status),
    createBy: str(source.createBy),
    createTime: str(source.createTime),
    updateBy: str(source.updateBy),
    updateTime: str(source.updateTime),
    remark: str(source.remark)
  }
}

/**
 * 后端 GET /system/user/{userId} -> 用户详情视图模型（S14.11F，只读）
 *
 * 实测响应：{ code, msg, data: SysUser, roles: 全部角色[], posts: 全部岗位[],
 *            roleIds: 已分配角色ID[], postIds: 已分配岗位ID[] }
 * roles/posts 是**全量候选**而不是该用户的已分配项，已分配关系只能由 roleIds/postIds 与 id 精确匹配，
 * 不允许按名称推断。data 为完整 SysUser（含 password/delFlag），这里仅白名单输出。
 */
export function sysUserDetailFromBackend(payload = {}) {
  const root = asObject(payload)
  const user = asObject(root.data)
  const roleIds = toStringIdList(root.roleIds)
  const postIds = toStringIdList(root.postIds)
  const roles = (Array.isArray(root.roles) ? root.roles : [])
    .filter((item) => roleIds.includes(toStringId(item?.roleId)))
    .map((item) => ({ id: toStringId(item.roleId), name: str(item.roleName), key: str(item.roleKey) }))
  const posts = (Array.isArray(root.posts) ? root.posts : [])
    .filter((item) => postIds.includes(toStringId(item?.postId)))
    .map((item) => ({ id: toStringId(item.postId), name: str(item.postName), code: str(item.postCode) }))
  const sex = str(user.sex)
  return {
    userId: toStringId(user.userId),
    userName: str(user.userName),
    nickName: str(user.nickName),
    phone: str(user.phonenumber),
    email: str(user.email),
    sex,
    sexLabel: sex === '0' ? '男' : sex === '1' ? '女' : sex === '2' ? '未知' : '—',
    status: str(user.status),
    statusLabel: sysStatusLabel(user.status),
    deptId: toStringId(user.deptId),
    deptName: str(user?.dept?.deptName),
    createTime: str(user.createTime),
    loginIp: str(user.loginIp),
    remark: str(user.remark),
    roles,
    posts,
    // 编辑表单回填需要原始关联 ID：roles/posts 只保留了展示字段
    roleIds,
    postIds
  }
}

/**
 * 后端 GET /system/role/{roleId} -> 角色详情视图模型（S14.11G，只读）
 *
 * 实测 data 字段：roleId/roleName/roleKey/roleSort/dataScope/menuIds/deptIds/permissions/
 *                menuCheckStrictly/deptCheckStrictly/status/delFlag/admin/remark/createTime
 * 重要：实测该接口不回填 menuIds/deptIds（普通角色实际已授权 68 个菜单，此处仍返回 0），
 *      因此**不能**用它们展示“授权数量”，菜单授权只能看 /system/menu/roleMenuTreeselect。
 * delFlag、admin、permissions 属内部字段，这里只输出展示所需的白名单字段。
 * dataScope 语义来自后端：1全部 2自定义 3本部门 4本部门及以下 5仅本人。
 */
const DATA_SCOPE_LABELS = {
  1: '全部数据权限',
  2: '自定义数据权限',
  3: '本部门数据权限',
  4: '本部门及以下',
  5: '仅本人数据权限'
}

export function sysRoleDetailFromBackend(payload = {}) {
  const role = asObject(asObject(payload).data)
  const scope = str(role.dataScope)
  return {
    id: toStringId(role.roleId),
    roleName: str(role.roleName),
    roleKey: str(role.roleKey),
    roleSort: optionalNum(role.roleSort),
    status: str(role.status),
    statusLabel: sysStatusLabel(role.status),
    dataScope: scope,
    dataScopeLabel: DATA_SCOPE_LABELS[scope] || (scope ? `未知(${scope})` : '—'),
    remark: str(role.remark),
    createTime: str(role.createTime)
  }
}

/**
 * 后端 GET /system/user/profile -> 个人中心视图模型（S14.11E，只读）
 *
 * 实测响应结构：{ code, msg, data: SysUser, roleGroup, postGroup, departmentName }
 * 注意：data 是**完整 SysUser**，实测包含 password(BCrypt 60 位)、delFlag、admin、roles、dept，
 * 全部属于后端内部字段。这里只做白名单映射，内部字段一律不进入视图模型，页面无从渲染。
 * sex 语义来自 SysUser 注解：0=男 1=女 2=未知；缺失时返回 '—'，不猜测补齐。
 */
export function sysProfileFromBackend(payload = {}) {
  const root = asObject(payload)
  const user = asObject(root.data)
  const sex = str(user.sex)
  return {
    userId: toStringId(user.userId),
    userName: str(user.userName),
    nickName: str(user.nickName),
    phone: str(user.phonenumber),
    email: str(user.email),
    sex,
    sexLabel: sex === '0' ? '男' : sex === '1' ? '女' : sex === '2' ? '未知' : '—',
    status: str(user.status),
    statusLabel: sysStatusLabel(user.status),
    avatar: str(user.avatar),
    deptId: toStringId(user.deptId),
    departmentName: str(root.departmentName),
    roleGroup: str(root.roleGroup),
    postGroup: str(root.postGroup),
    createTime: str(user.createTime),
    loginIp: str(user.loginIp)
  }
}

/**
 * 后端 SysLogininfor -> 登录日志视图模型
 *
 * 真实字段：infoId / userName / status / ipaddr / loginLocation / browser / os / msg / loginTime
 * 后端无角色字段，不得补充。
 */
export function loginLogFromBackend(row = {}) {
  const source = asObject(row)
  const browser = str(source.browser)
  const os = str(source.os)
  return {
    id: toStringId(source.infoId),
    userName: str(source.userName),
    status: str(source.status),
    result: loginResultLabel(source.status),
    ip: str(source.ipaddr),
    location: str(source.loginLocation),
    browserInfo: [browser, os].filter(Boolean).join(' / '),
    message: str(source.msg),
    loginTime: str(source.loginTime)
  }
}

/** 业务操作类型：Backend BusinessType 枚举序号（0-9） */
const BUSINESS_TYPE_LABEL = {
  '0': '其他',
  '1': '新增',
  '2': '修改',
  '3': '删除',
  '4': '授权',
  '5': '导出',
  '6': '导入',
  '7': '强退',
  '8': '生成代码',
  '9': '清空数据'
}

/** businessType 码值 -> 中文；未知码值返回“未知类型”，不推测为新增/修改。 */
export function businessTypeLabel(value) {
  const key = str(value).trim()
  if (!key) return '未知类型'
  return BUSINESS_TYPE_LABEL[key] || '未知类型'
}

/**
 * 后端 SysOperLog -> 操作日志视图模型
 *
 * 真实字段：operId / title / businessType / operName / operIp / operLocation /
 *          status / operTime / costTime / operUrl / operParam / errorMsg
 * 不拼造后端不存在的业务详情。
 */
export function operationLogFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.operId),
    title: str(source.title),
    businessType: optionalNum(source.businessType),
    businessTypeLabel: businessTypeLabel(source.businessType),
    operator: str(source.operName),
    ip: str(source.operIp),
    location: str(source.operLocation),
    status: str(source.status),
    statusLabel: operationStatusLabel(source.status),
    operTime: str(source.operTime),
    costTime: optionalNum(source.costTime),
    operUrl: str(source.operUrl),
    operParam: str(source.operParam),
    errorMsg: str(source.errorMsg)
  }
}

/** Agent 审计状态：REPLY / NEED_CONFIRM / NEED_PARAMS / FAILED（ToolConversation 枚举） */
const AGENT_AUDIT_STATUS_LABEL = {
  REPLY: '已回复',
  NEED_CONFIRM: '待确认',
  NEED_PARAMS: '待补充参数',
  FAILED: '失败'
}

/** Agent 审计状态 -> 中文；未知状态优先显示原始状态，其次“未知状态”。 */
export function agentAuditStatusLabel(status) {
  const key = str(status).trim()
  return AGENT_AUDIT_STATUS_LABEL[key] || key || '未知状态'
}

/**
 * 后端 AgentAuditLog -> Agent 调用日志视图模型
 *
 * 真实字段：id / userName / nickName / side / intent / message / toolName /
 *          toolArguments / toolResult / status / reply / errorMsg / costMs /
 *          createTime / receiptNo
 * 后端不存在 agentId / tokens / toolCalls，禁止补造。
 */
export function agentAuditLogFromBackend(row = {}) {
  const source = asObject(row)
  const userName = str(source.userName)
  const nickName = str(source.nickName)
  return {
    id: toStringId(source.id),
    userName,
    nickName,
    user: nickName || userName || '',
    side: str(source.side),
    intent: str(source.intent),
    question: str(source.message),
    toolName: str(source.toolName),
    toolArguments: str(source.toolArguments),
    toolResult: str(source.toolResult),
    status: str(source.status),
    statusLabel: agentAuditStatusLabel(source.status),
    reply: str(source.reply),
    error: str(source.errorMsg),
    costMs: optionalNum(source.costMs),
    createTime: str(source.createTime),
    receiptNo: str(source.receiptNo)
  }
}

/* 异常工单状态（AgentAlert.STATUS_*）-> 中文 */
const AGENT_ALERT_STATUS_LABEL = {
  PENDING: '待处理',
  PROCESSING: '处理中',
  RESOLVED: '已处理',
  CLOSED: '已关闭'
}

/**
 * 后端 AgentAlert -> 异常工单视图模型（S13.8，只读）
 *
 * 真实字段：id / alertNo / alertType / description / workOrderId / plotId /
 *          longitude / latitude / occurTime / reporterId / reporterName / reporterNick /
 *          handlerName / deadline / status / handleResult / handleBy / handleTime /
 *          createTime / updateTime / remark
 * 后端不存在的字段一律不补造；空值保持 null/空串，由页面显示「—」。
 */
export function agentAlertFromBackend(row = {}) {
  const source = asObject(row)
  const status = str(source.status)
  return {
    id: toStringId(source.id),
    alertNo: str(source.alertNo),
    alertType: str(source.alertType),
    description: str(source.description),
    workOrderId: str(source.workOrderId),
    plotId: toStringId(source.plotId),
    longitude: optionalNum(source.longitude),
    latitude: optionalNum(source.latitude),
    occurTime: str(source.occurTime),
    reporterId: str(source.reporterId),
    reporterName: str(source.reporterName),
    reporterNick: str(source.reporterNick),
    reporter: str(source.reporterNick) || str(source.reporterName) || '',
    handlerName: str(source.handlerName),
    deadline: str(source.deadline),
    status,
    statusLabel: AGENT_ALERT_STATUS_LABEL[status] || status || '',
    handleResult: str(source.handleResult),
    handleBy: str(source.handleBy),
    handleTime: str(source.handleTime),
    createTime: str(source.createTime),
    updateTime: str(source.updateTime),
    remark: str(source.remark)
  }
}

/**
 * 后端权限审计对象 -> 视图模型（对象，不是分页响应）
 *
 * 结构：summary / userPermissions / roles / violations / risks
 * 传入 null/undefined 时返回 null，不用空对象掩盖接口异常。
 */
export function permissionAuditFromBackend(data) {
  if (!data || typeof data !== 'object') return null
  const summary = data.summary && typeof data.summary === 'object' ? data.summary : null
  return {
    summary: summary
      ? {
          userCount: optionalNum(summary.userCount),
          roleCount: optionalNum(summary.roleCount),
          usersWithoutRole: optionalNum(summary.usersWithoutRole),
          violationCount: optionalNum(summary.violationCount)
        }
      : null,
    userPermissions: asList(data.userPermissions).map((item) => {
      const row = asObject(item)
      return {
        userId: toStringId(row.userId),
        userName: str(row.userName),
        nickName: str(row.nickName),
        roleId: toStringId(row.roleId),
        roleName: str(row.roleName),
        roleKey: str(row.roleKey),
        dataScope: str(row.dataScope),
        dataScopeLabel: str(row.dataScopeName) || dataScopeLabel(row.dataScope),
        validRole: row.validRole === true,
        risk: str(row.risk)
      }
    }),
    roles: asList(data.roles).map((item) => {
      const row = asObject(item)
      return {
        roleId: toStringId(row.roleId),
        roleName: str(row.roleName),
        roleKey: str(row.roleKey),
        dataScope: str(row.dataScope),
        dataScopeLabel: str(row.dataScopeName) || dataScopeLabel(row.dataScope),
        userCount: optionalNum(row.userCount)
      }
    }),
    violations: asList(data.violations).map((item) => {
      const row = asObject(item)
      return {
        userId: toStringId(row.userId),
        userName: str(row.userName),
        toolName: str(row.toolName),
        status: str(row.status),
        statusLabel: agentAuditStatusLabel(row.status),
        detail: str(row.detail),
        createTime: str(row.createTime)
      }
    }),
    risks: asList(data.risks).map((item) => str(item)).filter(Boolean)
  }
}

/* ==========================================================================
 * Agent 会话留存（GET /agent/conversation/*）
 * --------------------------------------------------------------------------
 * 后端 AgentConversation：id / userId / userName / nickName / side / title /
 *   messageCount / lastMessageTime / createTime / expireTime
 * 后端 AgentConversationMessage：id / conversationId / role(user|assistant) / content /
 *   routeType / sourceLabel / status / toolName / receiptNo / bizRefNo / bizRefType /
 *   confirmToken / costMs / createTime
 * confirmToken 仅留作核对，前端不展示也不消费。
 * ========================================================================== */

export function conversationFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.id),
    title: str(source.title) || '未命名会话',
    userName: str(source.userName),
    nickName: str(source.nickName),
    side: str(source.side),
    messageCount: optionalNum(source.messageCount),
    lastMessageTime: str(source.lastMessageTime),
    createTime: str(source.createTime),
    expireTime: str(source.expireTime)
  }
}

export function conversationMessageFromBackend(row = {}) {
  const source = asObject(row)
  return {
    id: toStringId(source.id),
    role: str(source.role) === 'user' ? 'user' : 'assistant',
    text: str(source.content),
    routeName: str(source.routeType),
    sourceText: str(source.sourceLabel),
    status: str(source.status),
    toolName: str(source.toolName),
    receiptNo: str(source.receiptNo),
    bizRefNo: str(source.bizRefNo),
    costMs: optionalNum(source.costMs),
    createTime: str(source.createTime),
    time: str(source.createTime).slice(11, 16)
  }
}

/** 后端历史消息 -> AgentChat 消息结构；历史回答单独标注来源，避免与当前轮模型回答混淆 */
export function conversationToChatMessages(messages = []) {
  return asList(messages).map((row) => {
    const m = conversationMessageFromBackend(row)
    return {
      role: m.role,
      text: m.text,
      time: m.time,
      origin: m.role === 'assistant' ? 'history' : '',
      routeName: m.routeName,
      sourceText: m.sourceText,
      costMs: m.costMs || null
    }
  })
}
