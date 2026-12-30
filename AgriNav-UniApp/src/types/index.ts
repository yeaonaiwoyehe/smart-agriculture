/** 后端统一响应结构（AjaxResult） */
export interface AjaxResult<T = any> {
  code: number
  msg: string
  data?: T | T[]
  rows?: T[]
  total?: number
  [key: string]: any
}

export interface LoginResult {
  token: string
  rsa_public_key?: string
  [key: string]: any
}

export interface UserProfile {
  userId?: number
  userName?: string
  nickName: string
  phoneNumber: string
  avatar?: string
  deptName?: string
  roles?: string[]
  permissions?: string[]
  workYears?: number
  totalArea?: number
  totalIncome?: number
}

/** 地块（对齐 land_plot）
 * plotId 用字符串保存：后端是 19 位雪花 ID，转 Number 会丢精度导致按 id 查不到地块 */
export interface Plot {
  plotId: string | number
  plotName: string
  plotNo: string
  address: string
  area: number
  cropName: string
  boundary: Array<{ latitude: number; longitude: number }>
  center: { latitude: number; longitude: number }
}

export type TaskStatus = 'pending' | 'claimed' | 'working' | 'done' | 'timeout'

/** 任务（后端暂无对应表，字段为拟接入契约） */
export interface Task {
  farmWorkId?: string
  id: string
  taskNo: string
  plot: Plot
  distanceKm: number
  workTypeId: string
  workTypeName: string
  area: number
  unitPrice: number
  status: TaskStatus
  deadline: string
  publishTime: string
  requirement: string
  publisher: string
  contactPhone: string
  claimedAt?: string
  finishedAt?: string
  /** 是否可直接接单（派单任务为 true；农活需通过智能助手认领） */
  claimable?: boolean
  /** 认领回执号（已认领的农活） */
  receiptNo?: string
}

/** 作业单状态：0 待开工 / 1 作业中 / 2 待核算 / 3 已完成 */
export type WorkStatus = 0 | 1 | 2 | 3

/** 作业单（对齐 trajectory_info） */
export interface WorkOrder {
  trajectoryInfoId: string
  taskId: string
  plotId: string | number
  plotName: string
  address: string
  workType: string
  workTypeName: string
  phoneNumber: string
  status: WorkStatus
  startTime: string
  endTime?: string
  /** 平台按 GPS 轨迹核算的实际有效面积（亩） */
  area?: number
  /** 农户/终端上报面积（亩），用于和实际面积核算差异率 */
  reportedArea?: number
  width: number
  totalPoints: number
  pendingPoints: number
  trajectory: Array<{ latitude: number; longitude: number; timestamp: number }>
  /** 是否暂停中：暂停期间不上报轨迹点、不计入作业时长，可继续作业累加同一张单 */
  paused?: boolean
  /** 当前暂停开始时间（仅 paused=true 时有效） */
  pausedAt?: string
  /** 已累计暂停秒数（不含当前暂停段） */
  pausedSeconds?: number
  receiptNo?: string
  unitPrice?: number
  amount?: number
}

export interface SettlementItem {
  /** 后端为雪花 ID 字符串，数值化会丢精度 */
  itemId: string | number
  trajectoryInfoId: string
  plotId: string | number
  plotName: string
  workTypeName: string
  area: number
  unitPrice: number
  amount: number
  deduction?: number
  deductionReason?: string
}

export interface Settlement {
  /** 后端为雪花 ID 字符串，数值化会丢精度 */
  settlementId: string | number
  settlementNo: string
  periodStart: string
  periodEnd: string
  totalArea: number
  totalAmount: number
  paidAmount: number
  status: 'pending' | 'paid' | 'reviewing'
  itemsCount: number
  createTime: string
  items?: SettlementItem[]
  /** 0 正常结算单 / 1 补差结算单 */
  settlementType?: number
  /** 补差单对应的原结算单主键 */
  sourceSettlementId?: string
  remark?: string
}

export interface NotificationItem {
  /** 后端为 UUID 字符串，演示数据为数字 */
  id: string | number
  title: string
  content: string
  type: 'task' | 'work' | 'settlement' | 'exception' | 'system'
  read: boolean
  createTime: string
  bizId?: string
}

export interface FeedbackItem {
  id: string
  type: string
  typeName: string
  content: string
  images: string[]
  status: 'submitted' | 'processing' | 'resolved'
  createTime: string
  receiptNo: string
  reply?: string
}

export interface Machinery {
  /** 后端农机主键为字符串（如 M001），演示数据为数字 */
  id: string | number
  machineName: string
  machineNo: string
  machineType: string
  brand: string
  power: string
  workWidth: number
  status: 'idle' | 'working' | 'maintenance'
}

export type AgentRole = 'agent' | 'user'

export interface AgentCard {
  type: 'task' | 'work' | 'settlement' | 'exception' | 'receipt' | 'tip'
  title: string
  fields?: Array<{ label: string; value: string }>
  link?: string
}

export interface StartWorkConfirmDetail {
  type: 'start_work'
  workNo?: string
  workName?: string
  workTypeName?: string
  plotName?: string
  plotAddress?: string
  area?: number
  unitPrice?: number
  estimatedAmount?: number
  deadline?: string
  /** 当前作业幅宽（厘米），用户可在确认卡片上修改 */
  width?: number
  /** 默认作业幅宽（厘米） */
  widthDefault?: number
}

/** 助手回复中的候选任务（多任务开工前由用户点选） */
export interface WorkPickOption {
  farmWorkId: string
  workName?: string
  workTypeName?: string
  plotName?: string
  plotAddress?: string
  area?: number
  unitPrice?: number
  estimatedAmount?: number
  deadline?: string
}

export interface AgentMessage {
  id: string
  role: AgentRole
  text: string
  time: number
  /** 多任务开工时的候选任务卡片 */
  pick?: WorkPickOption[]
  toolCall?: {
    name: string
    label: string
    params: Record<string, any>
    status: 'running' | 'success' | 'failed'
    error?: string
  }
  card?: AgentCard
  pendingConfirm?: {
    action: string
    label: string
    summary: string
    /** 后端写操作确认令牌（真实后端模式） */
    token?: string
    /** 开工确认卡片的结构化数据（后端返回） */
    detail?: StartWorkConfirmDetail
    /** 用户在卡片上调整后的作业幅宽（厘米） */
    width?: number
  }
}

export interface AgentSession {
  id: string
  title: string
  createTime: number
  messages: AgentMessage[]
  /** 后端会话 ID（19 位雪花 ID，字符串保存避免精度丢失） */
  remoteId?: string
  /** 后端记录的消息条数（历史列表未加载消息时使用） */
  messageCount?: number
}
