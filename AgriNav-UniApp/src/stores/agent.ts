import { defineStore } from 'pinia'
import type { AgentMessage, AgentSession } from '@/types'
import * as agentApi from '@/api/agent'
import { errorMessage } from '@/utils/ui'

interface AgentState {
  session: AgentSession | null
  thinking: boolean
  executing: boolean
  error: string
}

let seq = 0
function msgId(): string {
  seq += 1
  return `m${Date.now()}${seq}`
}

export const useAgentStore = defineStore('agent', {
  state: (): AgentState => ({
    session: null,
    thinking: false,
    executing: false,
    error: ''
  }),
  getters: {
    messages: (state) => state.session?.messages || [],
    busy: (state) => state.thinking || state.executing
  },
  actions: {
    ensureSession() {
      if (!this.session) {
        this.session = agentApi.createSession()
      }
      return this.session
    },
    newSession() {
      this.session = agentApi.createSession()
      this.thinking = false
      this.executing = false
      this.error = ''
    },
    /** 加载会话：remote: 前缀走后端详情，其余读本地缓存 */
    async loadSession(id: string): Promise<boolean> {
      if (id.startsWith('remote:')) {
        try {
          const detail = await agentApi.fetchRemoteSessionDetail(id.slice('remote:'.length))
          this.session = detail
          this.error = ''
          return true
        } catch (e) {
          this.error = errorMessage(e, '加载历史会话失败')
          return false
        }
      }
      const found = agentApi.getSession(id)
      if (found) {
        this.session = JSON.parse(JSON.stringify(found)) as AgentSession
        return true
      }
      return false
    },
    persist() {
      if (this.session) agentApi.saveSession(this.session)
    },
    push(partial: Omit<AgentMessage, 'id' | 'time'>) {
      this.ensureSession()
      this.session!.messages.push({ id: msgId(), time: Date.now(), ...partial } as AgentMessage)
    },
    async send(text: string) {
      const content = text.trim()
      if (!content || this.busy) return
      this.ensureSession()
      this.push({ role: 'user', text: content })
      this.thinking = true
      this.error = ''
      try {
        const reply = await agentApi.askAgent(content, {
          side: 'ag',
          conversationId: this.session?.remoteId
        })
        // 记住后端会话 ID，后续提问续接同一会话（多轮上下文由后端留存）
        if (reply.conversationId) {
          this.session!.remoteId = reply.conversationId
        }
        // 工具状态不再单独发一条消息：和回答合在同一条助手消息里，
        // 前端只在气泡顶部显示一行中文工具名与状态，不展示英文工具标识
        this.push({
          role: 'agent',
          text: reply.text,
          toolCall: reply.tool
            ? {
                name: reply.tool.name,
                label: reply.tool.label,
                params: reply.tool.params,
                status: 'success'
              }
            : undefined,
          card: reply.card,
          pick: reply.pick,
          pendingConfirm: reply.confirm
            ? {
                action: reply.confirm.action,
                label: reply.confirm.label,
                summary: reply.confirm.summary,
                token: reply.confirm.token,
                detail: reply.confirm.detail,
                width: reply.confirm.detail?.width ?? 200
              }
            : undefined
        })
        this.persist()
      } catch (e) {
        this.error = errorMessage(e, '助手暂时不可用')
        this.push({ role: 'agent', text: `抱歉，${this.error}。` })
      } finally {
        this.thinking = false
        this.persist()
      }
    },
    /** 执行待确认操作，返回后端结果 */
    async confirm(messageId: string, extraParams: Record<string, any> = {}) {
      const target = this.messages.find((m) => m.id === messageId)
      if (!target || !target.pendingConfirm || this.busy) return null
      const pending = { ...target.pendingConfirm }
      target.pendingConfirm = undefined
      this.push({
        role: 'user',
        text: pending.detail?.type === 'start_work' ? '确认开工' : '确认执行'
      })
      this.executing = true
      this.error = ''
      try {
        const result = pending.token
          ? await agentApi.confirmAgentAction(pending.token, extraParams)
          : await agentApi.executeAgentAction(pending.action, extraParams)
        this.push({ role: 'agent', text: result.text, card: result.card })
        this.persist()
        return result
      } catch (e) {
        this.error = errorMessage(e)
        this.push({ role: 'agent', text: `执行失败：${this.error}` })
        this.persist()
        return null
      } finally {
        this.executing = false
        this.persist()
      }
    },
    cancelConfirm(messageId: string) {
      const target = this.messages.find((m) => m.id === messageId)
      if (target) target.pendingConfirm = undefined
      this.push({ role: 'user', text: '取消' })
      this.push({ role: 'agent', text: '已取消本次操作，没有产生任何变更。' })
      this.persist()
    }
  }
})
