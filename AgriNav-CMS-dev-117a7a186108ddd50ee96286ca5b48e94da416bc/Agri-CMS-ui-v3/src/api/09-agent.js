/**
 * 09-智能体（10 个接口）
 * 依据 AgriNav接口清单.md 自动生成，方法与路径逐条对应。
 */
import { get, post, put, del, patch } from '@/utils/request'

/* 异常工单（A-14）：仅接入只读查询。
 * 未接入：POST /agent/alert（上报，写）、PUT /agent/alert/{id}/handle（处理，写，仅 role=admin）、
 *        GET /agent/alert/insight（研判，内部会调用 markTimeout 更新派单状态）。 */
export const getAgentAlertList = (...args) => get('/agent/alert/list', ...args)
export const getAgentAlertById = (id, ...rest) => get(`/agent/alert/${encodeURIComponent(id)}`, ...rest)

export const getAgentAuditById = (id, ...rest) => get(`/agent/audit/${encodeURIComponent(id)}`, ...rest)
export const getAgentAuditList = (...args) => get('/agent/audit/list', ...args)
export const getAgentConversationById = (id, ...rest) => get(`/agent/conversation/${encodeURIComponent(id)}`, ...rest)
export const getAgentConversationList = (...args) => get('/agent/conversation/list', ...args)
export const getLlmAgent = (...args) => get('/llm/agent', ...args)
export const getLlmChat = (...args) => get('/llm/chat', ...args)
export const getLlmIntent = (...args) => get('/llm/intent', ...args)
export const getLlmRoute = (...args) => get('/llm/route', ...args)
export const getLlmTool = (...args) => get('/llm/tool', ...args)
export const getLlmToolConfirm = (...args) => get('/llm/tool/confirm', ...args)

export const agentApi = {
  getAgentAlertById,
  getAgentAlertList,
  getAgentAuditById,
  getAgentAuditList,
  getAgentConversationById,
  getAgentConversationList,
  getLlmAgent,
  getLlmChat,
  getLlmIntent,
  getLlmRoute,
  getLlmTool,
  getLlmToolConfirm,
}
export default agentApi
