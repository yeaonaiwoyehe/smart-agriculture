import type {
  AgentCard,
  AgentMessage,
  AgentSession,
  StartWorkConfirmDetail,
  WorkPickOption
} from '@/types'
import { isMockEnabled } from '@/config'
import * as mockAgent from '@/mock/agent'
import request from './request'

/**
 * 作业助手接口层。
 *
 * 真实后端（已部署）：
 * - GET /llm/route            问答路由主入口（意图识别 + 工具调用 + 会话留存）
 * - GET /llm/tool/confirm     写操作二次确认（凭 confirmToken 执行）
 * - GET /agent/conversation/list      当前账号的会话列表
 * - GET /agent/conversation/{id}      会话详情（含全部消息）
 *
 * 语音识别后端未提供接口，保留演示实现。
 */

export interface AgentConfirm {
  action: string
  label: string
  summary: string
  params: Record<string, any>
  /** 后端写操作二次确认令牌（真实后端模式返回） */
  token?: string
  /** 开工确认卡片的结构化数据 */
  detail?: StartWorkConfirmDetail
}

export interface AgentReply {
  tool?: { name: string; label: string; params: Record<string, any> }
  text: string
  card?: AgentCard
  confirm?: AgentConfirm
  /** 多任务开工时的候选任务，App 端渲染成可选卡片 */
  pick?: WorkPickOption[]
  link?: string
  /** 数据来源标注，如「数据来源：业务系统（工具：query_today_tasks）」 */
  source?: string
  /** 后端会话 ID，用于多轮续接 */
  conversationId?: string
}

export interface AskAgentOptions {
  /** 所属端，App 端固定 ag */
  side?: string
  /** 续接的会话 ID */
  conversationId?: string
}

export const AGENT_SUGGESTIONS = mockAgent.AGENT_SUGGESTIONS

/** 后端工具名 → 中文展示名（与 Agri-CMS ai/agent 下的 name() 一一对应） */
const TOOL_LABELS: Record<string, string> = {
  query_today_tasks: '查询今日任务',
  claim_task: '接单',
  start_work: '开工',
  end_work: '完工',
  query_my_work_orders: '查询我的作业单',
  query_work_order_billing: '作业单计费',
  query_settlement: '查询结算',
  query_my_alerts: '查询我的异常',
  query_alert_detail: '查询异常详情',
  submit_alert: '提交异常',
  query_faq: '搜索帮助',
  check_out_of_bound: '越界检查',
  analyze_anomaly: '异常分析',
  get_dispatch_suggestion: '派单建议',
  query_pricing_rule: '查询计价规则',
  dispatch_work: '智能派单',
  manage_records: '数据维护',
  query_records: '查询业务数据',
  query_plot_location: '查询地块位置',
  query_operator_tasks: '查询机手任务',
  query_unfinished_works: '查询未完成作业',
  get_current_time: '获取当前时间'
}

function toolLabel(name?: string | null): string {
  if (!name) return ''
  // 未登记的新工具不要直接露出英文工具名（如 query_xxx），用中文占位
  return TOOL_LABELS[name] || '智能操作'
}

/** 统一换行；保留 Markdown 标记，交给页面渲染排版 */
function normalizeAnswer(text: string): string {
  return text.replace(/\r\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim()
}

function toTs(value?: string | null): number {
  if (!value) return Date.now()
  const ts = new Date(String(value).replace(' ', 'T')).getTime()
  return Number.isNaN(ts) ? Date.now() : ts
}

/** 把 /llm/route 的 RoutedAnswer 映射为页面使用的 AgentReply */
function mapRouteAnswer(data: any): AgentReply {
  const status = String(data?.status || '')
  const toolName: string | undefined = data?.toolName || undefined
  const label = toolLabel(toolName)
  const conversationId = data?.conversationId ? String(data.conversationId) : undefined
  const source: string | undefined = data?.source || undefined
  const tool = toolName
    ? { name: toolName, label: label || toolName, params: {} as Record<string, any> }
    : undefined

  // 多任务开工：后端下发候选任务，前端渲染成可选卡片
  if (data?.confirmDetail?.type === 'select_work') {
    return {
      tool,
      text: normalizeAnswer(String(data?.answer || '')) || '请选择要开始的任务：',
      pick: (data.confirmDetail.options || []) as WorkPickOption[],
      source,
      conversationId
    }
  }

  if (status === 'NEED_CONFIRM') {
    const answerText = normalizeAnswer(String(data?.answer || ''))
    const detail = data?.confirmDetail as StartWorkConfirmDetail | undefined
    // 开工确认由结构化卡片承载，不再重复展示长文本摘要
    const isStartCard = detail?.type === 'start_work'
    return {
      tool,
      text: isStartCard ? '' : answerText || '为避免误操作，请你确认后再执行。',
      confirm: {
        action: toolName || 'unknown',
        label: `确认${label || '执行'}`,
        summary: answerText || `即将执行「${label || '操作'}」，请确认无误后再执行。`,
        params: {},
        token: data?.confirmToken || undefined,
        detail: detail || undefined
      },
      source,
      conversationId
    }
  }

  if (status === 'NEED_PARAMS') {
    return {
      tool,
      text: normalizeAnswer(String(data?.answer || '')) || '还需要补充一些信息才能继续。',
      source,
      conversationId
    }
  }

  if (status === 'FAILED') {
    return {
      tool,
      text: normalizeAnswer(String(data?.answer || '')) || '抱歉，本次处理失败，请稍后再试。',
      source,
      conversationId
    }
  }

  return {
    tool,
    text: normalizeAnswer(String(data?.answer || '')) || '（助手未返回内容）',
    source,
    conversationId
  }
}

/**
 * 发送一句话给助手。
 * 真实后端走 /llm/route（自动意图识别 + 工具取数 + 会话留存）。
 */
export async function askAgent(text: string, opts: AskAgentOptions = {}): Promise<AgentReply> {
  if (isMockEnabled()) {
    const reply = (await mockAgent.agentAnswer(text)) as AgentReply
    return reply
  }
  const res = await request<any>({
    url: '/llm/route',
    method: 'GET',
    query: {
      message: text,
      side: opts.side || 'ag',
      conversationId: opts.conversationId
    },
    raw: true,
    timeout: 90000
  })
  return mapRouteAnswer(res.data)
}

/**
 * 在助手内点选任务后，预生成开工确认卡片（含默认幅宽），
 * 用户调整幅宽并确认后才真正开工。
 */
export async function prepareAgentStartWork(
  farmWorkId: string,
  widthCm = 200
): Promise<AgentReply> {
  const res = await request<any>({
    url: '/llm/work/start/prepare',
    method: 'POST',
    data: { farmWorkId, widthCm }
  })
  return mapRouteAnswer(res.data || res)
}

/**
 * 写操作二次确认：凭后端返回的 confirmToken 执行，返回回执编号。
 * overrides 用于覆盖确认卡片上修改过的参数（如作业幅宽 width）。
 */
export async function confirmAgentAction(
  token: string,
  overrides: Record<string, any> = {}
): Promise<{ text: string; card?: AgentCard; link?: string }> {
  if (isMockEnabled()) {
    throw new Error('演示模式下没有确认令牌')
  }
  const query: Record<string, any> = { token }
  if (overrides.width) query.width = overrides.width
  const res = await request<any>({
    url: '/llm/tool/confirm',
    method: 'GET',
    query,
    raw: true,
    timeout: 90000
  })
  const data = res.data || {}
  const label = toolLabel(data.toolName)
  const text = normalizeAnswer(String(data.reply || '')) || '操作已完成'
  const card: AgentCard | undefined = data.receiptNo
    ? {
        type: 'receipt',
        title: '操作回执',
        fields: [
          { label: '执行操作', value: label || data.toolName || '--' },
          { label: '回执编号', value: String(data.receiptNo) }
        ]
      }
    : undefined
  return { text, card }
}

/** 演示模式的确认后执行（仅 Mock 使用） */
export async function executeAgentAction(
  action: AgentConfirm['action'],
  params: Record<string, any>
): Promise<{ text: string; card?: AgentCard; link?: string }> {
  if (!isMockEnabled()) {
    throw new Error('真实模式下写操作需通过确认令牌执行')
  }
  return mockAgent.agentExecute(action as any, params)
}

/**
 * 语音识别（非流式降级）。
 * 主路径已由 api/asr.ts 的 createAsrSession 走 WebSocket 实时流式识别
 * （对接后端 /llm/asr/ws），本函数保留给不支持流式采集的平台，当前仍为演示实现。
 */
export async function speechToText(): Promise<string> {
  return mockAgent.mockSpeechToText()
}

/* ------------------------------------------------------------------ */
/* 本地会话缓存（用于当前会话留存、离线恢复；真实历史以后端为准）      */
/* ------------------------------------------------------------------ */

const LOCAL_SESSIONS_KEY = 'app.agentSessions'
const LOCAL_MAX = 50
let seq = 0

function readLocalSessions(): AgentSession[] {
  const raw = uni.getStorageSync(LOCAL_SESSIONS_KEY)
  if (!raw) return []
  if (Array.isArray(raw)) return raw as AgentSession[]
  try {
    const parsed = JSON.parse(String(raw))
    return Array.isArray(parsed) ? (parsed as AgentSession[]) : []
  } catch (e) {
    return []
  }
}

function writeLocalSessions(list: AgentSession[]): void {
  uni.setStorageSync(LOCAL_SESSIONS_KEY, list.slice(0, LOCAL_MAX))
}

export function createSession(title = '新会话'): AgentSession {
  seq += 1
  const session: AgentSession = {
    id: `S${Date.now()}${seq}`,
    title,
    createTime: Date.now(),
    messages: []
  }
  const list = readLocalSessions()
  list.unshift(session)
  writeLocalSessions(list)
  return session
}

export function listSessions(): AgentSession[] {
  return readLocalSessions()
}

export function getSession(id: string): AgentSession | undefined {
  return readLocalSessions().find((s) => s.id === id)
}

export function saveSession(session: AgentSession): void {
  const list = readLocalSessions()
  const firstUser = session.messages.find((m) => m.role === 'user')
  if (firstUser) {
    session.title = firstUser.text.slice(0, 16)
  }
  const idx = list.findIndex((s) => s.id === session.id)
  if (idx >= 0) list[idx] = session
  else list.unshift(session)
  writeLocalSessions(list)
}

export function deleteSession(id: string): void {
  writeLocalSessions(readLocalSessions().filter((s) => s.id !== id))
}

/* ------------------------------------------------------------------ */
/* 后端会话留存                                                        */
/* ------------------------------------------------------------------ */

function rowToSession(row: any): AgentSession {
  const remoteId = String(row.id)
  return {
    id: `remote:${remoteId}`,
    remoteId,
    title: row.title || '新会话',
    createTime: toTs(row.createTime),
    messageCount: Number(row.messageCount || 0),
    messages: []
  }
}

function rowToMessage(row: any): AgentMessage {
  const role = row.role === 'user' ? 'user' : 'agent'
  let text = String(row.content || '')
  if (role === 'agent' && !text) {
    text =
      row.status === 'NEED_CONFIRM'
        ? '该轮操作需要确认后才会执行；历史记录不再提供确认入口，请重新发起。'
        : '（该条回复无内容）'
  }
  return {
    id: String(row.id),
    role,
    text: role === 'agent' ? normalizeAnswer(text) : text,
    time: toTs(row.createTime)
  }
}

/** 分页拉取当前账号的后端会话列表（后端按登录用户强制过滤） */
export async function fetchRemoteSessions(pageNum = 1, pageSize = 50): Promise<AgentSession[]> {
  const res = await request<any>({
    url: '/agent/conversation/my',
    method: 'GET',
    query: { pageNum, pageSize, side: 'ag' },
    raw: true,
    timeout: 30000
  })
  const rows: any[] = res.rows || []
  return rows.map(rowToSession)
}

/** 拉取后端会话详情（含全部消息，仅限本人会话） */
export async function fetchRemoteSessionDetail(remoteId: string): Promise<AgentSession> {
  const res = await request<any>({
    url: `/agent/conversation/my/${remoteId}`,
    method: 'GET',
    raw: true,
    timeout: 30000
  })
  const data = res.data || {}
  const conv = data.conversation || {}
  const messages: any[] = data.messages || []
  return {
    id: `remote:${remoteId}`,
    remoteId,
    title: conv.title || '新会话',
    createTime: toTs(conv.createTime),
    messageCount: Number(conv.messageCount || messages.length),
    messages: messages.map(rowToMessage)
  }
}

/** 删除后端历史会话（含全部消息）：后端校验会话归属，只能删自己的会话 */
export async function deleteRemoteSession(remoteId: string): Promise<void> {
  if (!remoteId) throw new Error('缺少会话编号')
  await request<any>({
    url: `/agent/conversation/${encodeURIComponent(remoteId)}`,
    method: 'DELETE',
    raw: true,
    timeout: 30000
  })
}
