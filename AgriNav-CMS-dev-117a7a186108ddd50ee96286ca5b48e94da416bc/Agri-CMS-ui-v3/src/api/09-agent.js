/**
 * 09-智能体（10 个接口）
 * 依据 AgriNav接口清单.md 自动生成，方法与路径逐条对应。
 */
import { get, post, put, del, patch } from '@/utils/request'

/* 异常工单（A-14）：列表 / 详情 / 上报 / 处理（处理仅 role=admin）。
 * 未接入：GET /agent/alert/insight（研判，内部会调用 markTimeout 更新派单状态）。 */
export const getAgentAlertList = (...args) => get('/agent/alert/list', ...args)
export const getAgentAlertById = (id, ...rest) => get(`/agent/alert/${encodeURIComponent(id)}`, ...rest)
/** 上报异常工单：POST /agent/alert（JSON body） */
export const postAgentAlert = (data) => post('/agent/alert', data)
/** 处理异常工单：PUT /agent/alert/{id}/handle?status&handleResult（仅 admin） */
export const putAgentAlertHandle = (id, params) => put(`/agent/alert/${encodeURIComponent(id)}/handle`, null, params)

export const getAgentAuditById = (id, ...rest) => get(`/agent/audit/${encodeURIComponent(id)}`, ...rest)
export const getAgentAuditList = (...args) => get('/agent/audit/list', ...args)
export const getAgentConversationById = (id, ...rest) => get(`/agent/conversation/${encodeURIComponent(id)}`, ...rest)
export const getAgentConversationList = (...args) => get('/agent/conversation/list', ...args)
/** 重命名会话（仅本人或超管） */
export const updateAgentConversation = (id, title) => put(`/agent/conversation/${encodeURIComponent(id)}`, { title })
/** 删除会话及其消息（仅本人或超管） */
export const deleteAgentConversation = (id) => del(`/agent/conversation/${encodeURIComponent(id)}`)
export const getLlmAgent = (...args) => get('/llm/agent', ...args)
export const getLlmChat = (...args) => get('/llm/chat', ...args)
export const getLlmIntent = (...args) => get('/llm/intent', ...args)
export const getLlmRoute = (...args) => get('/llm/route', ...args)
export const getLlmTool = (...args) => get('/llm/tool', ...args)
export const getLlmToolConfirm = (...args) => get('/llm/tool/confirm', ...args)

export const agentApi = {
  getAgentAlertById,
  getAgentAlertList,
  postAgentAlert,
  putAgentAlertHandle,
  getAgentAuditById,
  getAgentAuditList,
  getAgentConversationById,
  getAgentConversationList,
  updateAgentConversation,
  deleteAgentConversation,
  getLlmAgent,
  getLlmChat,
  getLlmIntent,
  getLlmRoute,
  getLlmTool,
  getLlmToolConfirm,
}
export default agentApi
