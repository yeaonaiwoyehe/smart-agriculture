import type { FeedbackItem } from '@/types'
import { isMockEnabled } from '@/config'
import request from './request'
import * as mockException from '@/mock/exception'

function asRows<T = any>(res: any): T[] {
  if (!res) return []
  if (Array.isArray(res)) return res
  if (Array.isArray(res.rows)) return res.rows
  if (Array.isArray(res.data)) return res.data
  if (Array.isArray(res.data?.records)) return res.data.records
  return []
}

/** 异常类型：与后端 AgentAlert 的合法类型保持一致（AI 上报同源） */
const ALERT_TYPES = ['设备故障', '定位异常', '作业争议', '陷车', '障碍物', '其他']

/** 异常工单 -> App 现有工单展示模型 */
function mapAlert(raw: any): FeedbackItem {
  const statusRaw = String(raw?.status ?? '')
  const status: FeedbackItem['status'] =
    statusRaw === 'RESOLVED' || statusRaw === 'CLOSED'
      ? 'resolved'
      : statusRaw === 'PROCESSING'
        ? 'processing'
        : 'submitted'
  return {
    id: String(raw?.id ?? ''),
    type: String(raw?.alertType ?? '其他'),
    typeName: String(raw?.alertType ?? '其他'),
    content: raw?.description || '',
    images: [],
    status,
    createTime: raw?.createTime || raw?.occurTime || '--',
    receiptNo: String(raw?.alertNo ?? '--'),
    reply: raw?.handleResult || ''
  }
}

/**
 * 异常类型标签：App 的「异常上报」与对话里的「我要上报异常」、Web「异常上报管理」
 * 统一落到 agent_alert（A-14）异常工单，不再使用 /system/feedback 反馈表。
 */
export async function fetchExceptionLabels(): Promise<mockException.ExceptionLabel[]> {
  if (isMockEnabled()) return mockException.fetchExceptionLabels()
  return ALERT_TYPES.map((t) => ({ code: t, name: t }))
}

/**
 * 提交异常工单：POST /agent/alert（与 AI 上报、Web 管理端同源）。
 * 后端 AlertSubmitResult 返回 id / alertNo，用于跳转工单详情。
 */
export async function submitFeedback(
  payload: mockException.SubmitFeedbackPayload
): Promise<FeedbackItem> {
  if (isMockEnabled()) return mockException.submitFeedback(payload)
  const content = String(payload.content || '').trim()
  if (!content) throw new Error('请填写异常情况描述')
  const res = await request<any>({
    url: '/agent/alert',
    method: 'POST',
    data: {
      alertType: payload.type || '其他',
      description: content
    }
  })
  const data = res?.data || {}
  if (data.success === false) throw new Error(data.message || '提交失败')
  if (!data.id) throw new Error('后端未返回异常工单编号')
  return {
    id: String(data.id),
    type: payload.type || '其他',
    typeName: payload.type || '其他',
    content,
    images: [],
    status: 'submitted',
    createTime: new Date().toLocaleString('zh-CN'),
    receiptNo: String(data.alertNo || data.id)
  }
}

/** 我的异常工单：GET /agent/alert/list（管理员全部 / 普通账号本人） */
export async function fetchFeedbackList(): Promise<FeedbackItem[]> {
  if (isMockEnabled()) return mockException.fetchFeedbackList()
  const res = await request<any>({
    url: '/agent/alert/list',
    method: 'GET',
    query: { pageNum: 1, pageSize: 50 }
  })
  return asRows(res).map(mapAlert)
}

export async function fetchFeedbackDetail(id: string): Promise<FeedbackItem> {
  if (isMockEnabled()) return mockException.fetchFeedbackDetail(id)
  if (!id) throw new Error('缺少工单编号')
  const res = await request<any>({
    url: `/agent/alert/${encodeURIComponent(id)}`,
    method: 'GET'
  })
  const raw = res?.data
  if (!raw) throw new Error('工单不存在')
  return mapAlert(raw)
}

/** 取消上报：DELETE /agent/alert/{id}（仅本人 PENDING 工单可取消） */
export async function cancelFeedback(id: string): Promise<void> {
  if (isMockEnabled()) return
  await request<any>({ url: `/agent/alert/${encodeURIComponent(id)}`, method: 'DELETE' })
}
