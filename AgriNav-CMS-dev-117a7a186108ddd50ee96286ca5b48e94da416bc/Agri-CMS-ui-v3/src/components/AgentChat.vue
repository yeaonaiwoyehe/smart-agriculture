<template>
  <div class="chat-wrap" :class="{ compact, 'field-chat': assistantMode }">
    <div ref="scrollEl" class="chat-scroll" @scroll.passive="onChatScroll">
      <AssistantWelcome v-if="assistantMode && !messages.length" @choose="fillPrompt" />
      <div v-else-if="messages.length === 0" class="chat-hello">
        <div class="hello-inner">
          <div class="hello-avatar"><el-icon :size="20"><ChatDotRound /></el-icon></div>
          <div class="hello-title">{{ welcomeTitle || `${agentTitle} 已就绪` }}</div>
          <div class="hello-desc">{{ welcomeDesc || greetingText }}</div>
          <div v-if="capabilities.length" class="hello-caps">
            <div v-for="c in capabilities" :key="c.title" class="hello-cap">
              <div class="hello-cap-title">{{ c.title }}</div>
              <div class="hello-cap-desc">{{ c.desc }}</div>
            </div>
          </div>
        </div>
      </div>

      <div v-for="(m, mi) in messages" :key="mi" class="msg" :class="m.role">
        <div class="msg-avatar">{{ m.role === 'user' ? '我' : assistantMode ? 'AI' : agentShort }}</div>
        <div class="msg-body">
          <template v-if="m.role === 'user'">
            <div class="bubble">{{ m.text }}</div>
          </template>
          <template v-else>
            <div v-if="m.steps && m.steps.length" class="steps">
              <div class="steps-head" @click="m.open = !m.open">
                <el-icon :size="12"><Share /></el-icon>
                执行步骤 {{ doneCount(m) }}/{{ m.steps.length }}
                <span style="margin-left: auto">{{ m.open === false ? '展开' : '收起' }}</span>
              </div>
              <div v-show="m.open !== false" class="steps-body">
                <div v-for="(s, si) in m.steps" :key="si" class="step-row" :class="s.status">
                  <span class="node">
                    <el-icon v-if="s.status === 'done'" :size="9"><Check /></el-icon>
                    <el-icon v-else-if="s.status === 'error'" :size="9"><Close /></el-icon>
                    <span v-else>{{ si + 1 }}</span>
                  </span>
                  <span class="step-text">{{ s.text }}</span>
                  <span v-if="s.tool" class="step-time mono">{{ s.tool.toolId }}</span>
                </div>
              </div>
            </div>

            <div v-if="m.tools && m.tools.length" class="tool-list">
              <div v-for="(t, ti) in m.tools" :key="ti" class="tool-call">
                <div class="tool-call-head" @click="t.open = !t.open">
                  <el-icon :size="11"><Tools /></el-icon>
                  {{ t.name }} · {{ t.toolId }}
                  <span class="tag" :class="t.status === 'done' ? 'green' : t.status === 'error' ? 'red' : 'amber'" style="margin-left: auto; height: 18px; font-size: 10px">
                    {{ t.status === 'done' ? '成功' : t.status === 'error' ? '失败' : '调用中' }}
                  </span>
                </div>
                <div v-show="t.open" class="tool-call-body">{{ pretty(t.result) }}</div>
              </div>
            </div>

            <div v-if="m.llmError" class="llm-error">
              <el-icon :size="11"><Warning /></el-icon>
              AI 接口未完成：{{ m.llmError }}（以下为本地规则结果）
            </div>

            <div v-if="m.origin" class="origin-tag" :class="m.origin">
              <el-icon :size="11"><MagicStick v-if="m.origin === 'llm'" /><Cpu v-else /></el-icon>
              <b>{{ m.origin === 'llm' ? (m.routeName || 'AI 模型回答') : m.origin === 'history' ? '历史会话记录' : '本地规则降级' }}</b>
              <span class="hint" style="font-size: 10px">{{ m.origin === 'llm' ? '模型输出' : m.origin === 'history' ? '留痕回放' : '非模型回答' }}</span>
              <span v-if="m.costMs" class="mono hint" style="font-size: 10px; margin-left: auto">{{ m.costMs }}ms</span>
            </div>

            <div v-if="m.text && m.plainText" class="bubble" style="margin-top: 8px">{{ m.text }}</div>
            <div v-else-if="m.text" class="bubble" style="margin-top: 8px" v-html="m.text" />
            <div v-else-if="m.streaming" class="bubble typing" style="margin-top: 8px">
              <span /><span /><span /> 正在调用业务工具…
            </div>

            <div v-if="m.sourceText" class="source-line">{{ m.sourceText }}</div>
            <div v-if="m.dispatchEdit && !m.confirmDone" class="dispatch-edit">
              <div class="de-head">可修改以下信息（确认前不会写入）</div>
              <div class="de-row">
                <span class="de-k">农活</span>
                <span class="de-static">{{ m.dispatchEdit.farmWorkName }}</span>
              </div>
              <div class="de-row">
                <span class="de-k">机手</span>
                <el-input
                  v-model="m.dispatchEdit.operator"
                  size="small"
                  placeholder="机手姓名或手机号"
                  @input="onDispatchOperatorInput(m)"
                />
              </div>
              <div class="de-row">
                <span class="de-k">农机</span>
                <el-input
                  v-model="m.dispatchEdit.machine"
                  size="small"
                  placeholder="留空自动选本片区空闲农机"
                />
              </div>
              <div class="de-row">
                <span class="de-k">截止时间</span>
                <el-date-picker
                  v-model="m.dispatchEdit.deadline"
                  type="datetime"
                  size="small"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  format="YYYY-MM-DD HH:mm"
                  placeholder="选择截止时间"
                  style="width: 100%"
                />
              </div>
              <div class="de-row">
                <span class="de-k">单价</span>
                <el-input
                  v-model="m.dispatchEdit.unitPrice"
                  size="small"
                  placeholder="元/亩，留空按计价规则"
                />
              </div>
              <div class="de-row">
                <span class="de-k">备注</span>
                <el-input v-model="m.dispatchEdit.remark" size="small" placeholder="可选" />
              </div>
            </div>
            <div v-if="m.confirmToken && !m.confirmDone" class="confirm-row">
              <el-button type="primary" size="small" :loading="m.confirming" @click="confirmTool(m)">确认执行</el-button>
              <el-button size="small" :disabled="m.confirming" @click="cancelConfirm(m)">取消</el-button>
            </div>
            <div v-if="m.notice" class="llm-notice">{{ m.notice }}</div>

            <div v-if="m.artifacts?.table" class="art-block">
              <table class="art-table">
                <thead><tr><th v-for="c in m.artifacts.table.columns" :key="c">{{ c }}</th></tr></thead>
                <tbody>
                  <tr v-for="(r, ri) in m.artifacts.table.rows" :key="ri">
                    <td v-for="(c, ci) in r" :key="ci">{{ c }}</td>
                  </tr>
                </tbody>
              </table>
            </div>

            <div v-if="m.artifacts?.chart" class="art-block">
              <ChartPanel :option="chartOption(m.artifacts.chart)" :height="168" />
            </div>

            <div v-if="m.artifacts?.citations" class="art-block">
              <div v-for="(c, ci) in m.artifacts.citations" :key="ci" class="citation">
                <div class="citation-head">{{ c.doc }} <span class="mono">{{ c.version }}</span> · {{ c.clause }}</div>
                <div class="citation-text">{{ c.text }}</div>
              </div>
            </div>

            <div v-if="m.artifactLinks?.length" class="msg-actions">
              <button v-for="l in m.artifactLinks" :key="l.text" class="link-btn" @click="$router.push(l.route)">
                {{ l.text }} →
              </button>
            </div>

            <div v-if="m.approval" class="approval-box">
              <div class="approval-title"><el-icon :size="13"><Warning /></el-icon>{{ m.approval.title }}</div>
              <div class="approval-desc">{{ m.approval.desc }}</div>
              <div v-if="!m.approval.decided" class="approval-actions">
                <el-button type="warning" size="small" @click="goApprovalPage(m)">前往业务页面处理</el-button>
                <el-button size="small" @click="cancelApproval(m)">忽略建议</el-button>
              </div>
              <div v-else class="approval-desc" style="margin-top: 6px">
                <b>{{ m.approval.decided === 'redirected' ? '已跳转业务页面，请在该页面核对后执行' : (m.approval.decided === 'denied' ? '当前角色无派单或作业审核权限，未跳转、未写入任何业务数据' : '已忽略，未写入任何业务数据') }}</b>
              </div>
            </div>

            <div v-if="m.failed" class="retry-row">
              <span>本次调用未完成，请核实业务数据后再重试。</span>
              <button @click="retry(m)">重试</button>
            </div>

            <!-- 页面上下文提示：放在回答下方，避免挤在用户气泡右侧 -->
            <div v-if="m.context" class="msg-context msg-context-after">
              <el-icon :size="11"><Location /></el-icon>
              已结合当前页面：{{ m.context }}
            </div>

            <div class="msg-meta">
              <span>{{ m.time }}</span>
              <span v-if="m.agent">· {{ m.agent }}</span>
              <span v-if="m.artifacts || m.approval" class="tag green no-dot" style="height: 18px; font-size: 10px">数据可追溯</span>
            </div>
          </template>
        </div>
      </div>
    </div>

    <div v-if="showQuickAsks && quickAsks.length" class="quick-ask">
      <button v-for="q in quickAsks" :key="q" @click="send(q)">{{ q }}</button>
    </div>

    <div class="chat-input">
      <textarea
        ref="composer"
        v-model="draft"
        :rows="2"
        aria-label="输入问题"
        :placeholder="assistantMode ? '输入你想了解的农机作业问题…' : `向 ${agentTitle} 提问，Enter 发送，Shift+Enter 换行`"
        @keydown.enter.exact="sendOnEnter"
      />
      <div v-if="assistantMode" class="chat-toolbar">
        <span v-if="pageContext.title" class="page-link" :title="'当前页面 · ' + pageContext.title">
          <el-icon><Location /></el-icon><span>{{ pageContext.title }}</span>
        </span>
        <span class="grow" />
        <span class="enter-tip">Enter 发送 · Shift + Enter 换行</span>
        <button v-if="draft" type="button" class="clear-draft" :disabled="loading" @click="fillPrompt('')">清空</button>
        <button type="button" class="submit" :disabled="loading || !draft.trim()" @click="send()">
          <el-icon v-if="loading" class="is-loading"><Loading /></el-icon>
          <svg v-else viewBox="0 0 24 24" aria-hidden="true"><path d="m21 3-7 18-4-8-8-4 19-6ZM10 13 21 3" /></svg>
          {{ loading ? '生成中' : '发送' }}
        </button>
      </div>
      <div v-else class="chat-toolbar">
        <span class="tag no-dot" style="font-size: 10px">工具调用需鉴权</span>
        <span class="grow" />
        <!-- 会话状态槽位/按钮/发送按钮固定占位，避免发送时 loading 或首轮后按钮显隐导致工具栏左右抽动 -->
        <span v-if="llmEnabled" class="session-slot">
          <span class="tag no-dot" style="font-size: 10px">{{ conversationId ? '会话续接中' : '新会话' }}</span>
        </span>
        <el-button v-if="llmEnabled" size="small" :disabled="loading || !conversationId" @click="newSession">新会话</el-button>
        <el-button size="small" :disabled="loading" @click="draft = ''">清空</el-button>
        <span class="send-slot">
          <el-button size="small" type="primary" :loading="loading" :disabled="!draft.trim()" style="width: 100%" @click="send()">
            发送
          </el-button>
        </span>
      </div>
    </div>

    <div v-if="assistantMode" class="chat-disclaimer">
      AI 生成内容仅供参考，请以系统数据和人工审核结果为准
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'
import { isFinance } from '@/stores/permission'
import { runAgent, QUICK_ASKS, agentGreeting } from '@/services/agentEngine'
import { runAssistant } from '@/services/assistantEngine'
import { classifyApiError, confirmLlmTool, routeQuestion } from '@/services/api'
import ChartPanel from '@/components/ChartPanel.vue'
import AssistantWelcome from '@/components/AssistantWelcome.vue'

const props = defineProps({
  agentId: { type: String, default: 'MA-05' },
  compact: { type: Boolean, default: false },
  assistantMode: { type: Boolean, default: false },
  pageContext: { type: Object, default: () => ({}) },
  welcomeTitle: { type: String, default: '' },
  welcomeDesc: { type: String, default: '' },
  presetQuickAsks: { type: Array, default: () => [] },
  // 欢迎态展示的「我能做什么」卡片：[{ title, desc }]
  capabilities: { type: Array, default: () => [] },
  // 是否显示底部的示例问题胶囊；Web 端不展示默认提示，仅在显式开启时使用
  showQuickAsks: { type: Boolean, default: false },
  // 历史会话：{ id, messages: [AgentChat 消息结构] }；传入后接管当前对话上下文
  historyConversation: { type: Object, default: null }
})

const notifySession = defineEmits(['conversation-change', 'answered'])

const router = useRouter()
const store = useAppStore()
const messages = ref([])
const draft = ref('')
const composer = ref(null)
function fillPrompt(text) {
  draft.value = text
  nextTick(() => composer.value?.focus())
}
function sendOnEnter(event) {
  if (event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  send()
}
const loading = ref(false)
const scrollEl = ref(null)
// 是否跟随底部：用户主动往上翻看历史时，新回答不再强行把滚动条拽回底部
let stickToBottom = true
// 真实模型链路开关：/llm/* 鉴权与会话归属未确认前默认关闭，避免向共享/生产环境发起模型调用
const LLM_ENABLED = String(import.meta.env.VITE_APP_LLM_ROUTE_ENABLED || '').toLowerCase() === 'true'
const llmEnabled = LLM_ENABLED
// 会话 ID：由 /llm/route 返回，点击“新会话”清空后下一轮自动新建
const conversationId = ref(null)

/** 载入历史会话：接管 conversationId 与消息，后续提问自动续接该会话 */
function loadConversation(payload) {
  if (!payload?.id) return
  conversationId.value = String(payload.id)
  messages.value = Array.isArray(payload.messages) ? payload.messages : []
  stickToBottom = true
  scrollToEnd(true)
}
watch(
  () => props.historyConversation,
  (val) => { if (val?.id) loadConversation(val) }
)

const AGENT_TITLE = { 'MA-01': '调度建议 Agent', 'MA-02': '异常研判 Agent', 'MA-03': '制度与口径问答', 'MA-04': '数据分析 Agent', 'MA-05': '综合运营 Agent' }
const agentTitle = computed(() => AGENT_TITLE[props.agentId] || '智能体')
const agentShort = computed(() => (props.agentId || 'AI').replace('MA-', 'M'))
const greetingText = computed(() => agentGreeting(props.agentId))
const quickAsks = computed(() =>
  props.presetQuickAsks.length ? props.presetQuickAsks : QUICK_ASKS[props.agentId] || QUICK_ASKS['MA-05']
)

const now = () => new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
const doneCount = (m) => m.steps.filter((s) => s.status === 'done').length
const pretty = (v) => {
  if (v === undefined || v === null) return '等待返回…'
  try {
    return JSON.stringify(v, null, 2)
  } catch {
    return String(v)
  }
}

function onChatScroll() {
  const el = scrollEl.value
  if (!el) return
  stickToBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 80
}

function scrollToEnd(force = false) {
  nextTick(() => {
    const el = scrollEl.value
    if (!el) return
    if (force || stickToBottom) el.scrollTop = el.scrollHeight
  })
}

function chartOption(spec) {
  return {
    grid: { left: 36, right: 12, top: 24, bottom: 22, containLabel: true },
    xAxis: { type: 'category', data: spec.categories },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef3f0' } } },
    series: spec.series.map((s) => ({
      name: s.name,
      type: spec.type || 'bar',
      data: s.data,
      smooth: true,
      barWidth: 14,
      areaStyle: spec.type === 'line' ? { color: 'rgba(31,174,107,.12)' } : undefined,
      itemStyle: { borderRadius: [4, 4, 0, 0] }
    }))
  }
}

async function send(text, skipUser = false) {
  const content = (text || draft.value).trim()
  if (!content || loading.value) return
  draft.value = ''
  if (!skipUser) {
    messages.value.push({
      role: 'user',
      text: content,
      time: now(),
      context: props.assistantMode ? props.pageContext?.title : ''
    })
  }
  const msg = reactive({
    role: 'assistant',
    agent: agentShort.value,
    text: '',
    time: now(),
    streaming: true,
    steps: [],
    tools: [],
    open: true,
    lastText: content,
    // 页面上下文提示挂在回答下方（原先跟用户消息并排，视觉上很挤）
    context: props.assistantMode ? props.pageContext?.title : ''
  })
  messages.value.push(msg)
  loading.value = true
  stickToBottom = true
  scrollToEnd(true)

  /**
   * 把回答转成可安全渲染的 HTML：
   * - 先转义，避免工具/模型输出里的尖括号被当作标签执行；
   * - 支持 **加粗** 与 `行内代码` 两种最常见写法；
   * - 保留换行与缩进（配合 .bubble 的 white-space: pre-wrap）。
   */
  function formatRich(text) {
    if (!text) return ''
    let html = String(text)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
    html = html.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
    html = html.replace(/`([^`\n]+)`/g, '<code>$1</code>')
    return html
  }
  // 主链路：真实 AI 问答路由；失败时降级本地规则并明确标注，绝不把本地结果说成模型回答
  if (LLM_ENABLED) {
    try {
      // 传当前智能体编号：App 端智能体（AG-*）走 ag，其余走 ma
      const agentSide = String(props.agentId || '').startsWith('AG-') ? 'ag' : 'ma'
      const res = await routeQuestion({
        message: content,
        side: agentSide,
        conversationId: conversationId.value,
        agentId: props.agentId
      })
      conversationId.value = res.conversationId ? String(res.conversationId) : conversationId.value
      if (res.conversationId) notifySession('conversation-change', String(res.conversationId))
      if (!res.answer || !res.answer.trim()) throw new Error('模型返回空回答')
      msg.origin = 'llm'
      msg.routeName = res.routeName
      msg.sourceText = res.source
      msg.costMs = res.costMs
      msg.text = formatRich(res.answer)
      msg.plainText = false
      msg.streaming = false
      if (res.status === 'NEED_CONFIRM') {
        msg.confirmToken = res.confirmToken || ''
        msg.confirmDone = false
        if (res.confirmDetail?.type === 'dispatch_work' && res.confirmToken) {
          const detail = res.confirmDetail
          msg.dispatchEdit = {
            farmWorkName: detail.farmWorkName || '',
            operator: detail.operatorName || detail.operatorPhone || '',
            machine: detail.machineName || '',
            deadline: detail.deadline || '',
            unitPrice: detail.unitPrice === null || detail.unitPrice === undefined ? '' : String(detail.unitPrice),
            remark: detail.remark || '',
            origOperator: detail.operatorName || detail.operatorPhone || '',
            origMachine: detail.machineName || ''
          }
          msg.plainText = true
          msg.text = '请核对并修改下面的派单信息，确认后才会写入。'
          msg.notice = ''
        } else {
          msg.notice = '这是写操作，确认后才会真正写入。点「确认执行」继续，或点「取消」放弃。'
        }
      } else if (res.status === 'NEED_PARAMS') {
        msg.notice = '后端需要补充参数，请按回答中的提示完善后重新提问。'
      } else if (res.status === 'FAILED') {
        msg.failed = true
      }
      loading.value = false
      scrollToEnd()
      // 这里 return 会跳过外层 finally，必须在返回前自己通知父组件刷新会话列表
      notifySession('answered', conversationId.value ? String(conversationId.value) : null)
      return
    } catch (err) {
      msg.llmError = err?.timeout ? err.message : (err?.message || '接口不可用')
      // 不中断对话，继续走下方本地规则，但界面会同时展示失败原因与“非模型回答”标识
    }
  }
  msg.origin = msg.origin || 'local'

  const emit = (e) => {
    if (e.type === 'plan') msg.steps = e.steps
    if (e.type === 'step') msg.steps = [...e.steps]
    if (e.type === 'tool-start') {
      msg.tools.push({ toolId: e.toolId, name: e.name, status: 'running', payload: e.payload, open: false })
    }
    if (e.type === 'tool-end') {
      const t = [...msg.tools].reverse().find((x) => x.toolId === e.toolId && x.status === 'running')
      if (t) {
        t.status = e.toolId === 'T05' ? 'error' : 'done'
        t.result = e.result
      }
    }
    if (e.type === 'reply') {
      msg.text = e.reply.content
      msg.plainText = e.reply.plainText === true
      msg.artifacts = e.reply.artifacts || null
      msg.artifactLinks = e.reply.artifacts?.links || []
      msg.approval = e.reply.approval || null
      msg.streaming = false
    }
    scrollToEnd()
  }

  try {
    if (props.assistantMode) {
      await runAssistant({ agentId: props.agentId, message: content, role: store.role, context: props.pageContext || {}, emit })
    } else {
      await runAgent({ agentId: props.agentId, message: content, role: store.role, emit })
    }
  } catch (err) {
    // 真实 Service 失败必须有可见反馈，不能静默中断对话；区分 403 / 网络异常 / 业务错误。
    const info = classifyApiError(err)
    const prefix = info.kind === 'forbidden' ? '权限不足' : '本次工具调用未完成'
    msg.text = `${prefix}：${info.message}${info.kind === 'error' ? '' : ' 可稍后点击重试。'}`
    msg.streaming = false
    msg.failed = true
    msg.plainText = true
    msg.steps.forEach((s) => (s.status = s.status === 'pending' ? 'error' : s.status))
    msg.tools.forEach((t) => { if (t.status === 'running') t.status = 'error' })
  } finally {
    loading.value = false
    scrollToEnd()
    // 通知父组件本轮完成，用于刷新左侧会话列表（标题/条数/时间）
    notifySession('answered', conversationId.value ? String(conversationId.value) : null)
  }
}

function retry(m) {
  const i = messages.value.indexOf(m)
  if (i >= 0) messages.value.splice(i, 1)
  if (m.lastText) send(m.lastText, true)
}

/** 改机手后，如果农机还是原来的自动匹配项，先清空让后端按新机手片区重新自动选 */
function onDispatchOperatorInput(m) {
  const e = m?.dispatchEdit
  if (!e) return
  if (e.operator !== e.origOperator && e.machine === e.origMachine) {
    e.machine = ''
  }
}

/** 确认执行智能体发起的写操作（如派单）：调用 /llm/tool/confirm 消费确认令牌 */
async function confirmTool(m) {
  if (!m?.confirmToken || m.confirming) return
  let overrides
  if (m.dispatchEdit) {
    const e = m.dispatchEdit
    const operator = String(e.operator || '').trim()
    const deadline = String(e.deadline || '').trim()
    const priceText = String(e.unitPrice ?? '').trim()
    if (!operator) {
      m.notice = '请填写机手姓名或手机号后再确认。'
      return
    }
    if (!deadline) {
      m.notice = '请选择截止时间后再确认。'
      return
    }
    if (priceText && !(Number(priceText) > 0)) {
      m.notice = '单价需要是大于 0 的数字，或留空按计价规则。'
      return
    }
    overrides = {
      operator,
      machine: String(e.machine || '').trim(),
      deadline,
      unit_price: priceText,
      remark: String(e.remark || '').trim()
    }
  }
  m.confirming = true
  try {
    const res = await confirmLlmTool(m.confirmToken, overrides)
    m.confirmToken = ''
    m.confirmDone = true
    m.dispatchEdit = undefined
    m.notice = ''
    messages.value.push({
      role: 'assistant',
      agent: agentShort.value,
      text: res.reply || '操作已完成',
      plainText: true,
      time: now(),
      origin: 'llm',
      routeName: '工具执行结果',
      sourceText: res.receiptNo ? `回执编号：${res.receiptNo}` : '',
      streaming: false
    })
    scrollToEnd()
    notifySession('answered', conversationId.value ? String(conversationId.value) : null)
  } catch (e) {
    m.notice = `执行失败：${e?.message || '请稍后重试'}`
  } finally {
    m.confirming = false
  }
}

function cancelConfirm(m) {
  m.confirmToken = ''
  m.confirmDone = true
  m.dispatchEdit = undefined
  m.notice = '已取消，本次未写入任何数据。'
}

// 新会话：清空会话 ID 与消息，下一轮 /llm/route 不传 conversationId 即由后端新建
function newSession() {
  conversationId.value = null
  messages.value = []
  draft.value = ''
  stickToBottom = true
  nextTick(() => { if (scrollEl.value) scrollEl.value.scrollTop = 0 })
  notifySession('conversation-change', null)
}

/**
 * 写操作边界（S13.12）：Agent 对话内不再执行任何业务写入。
 * 复核申请、初核、派单等写接口只允许用户在业务页面确认后触发；
 * 这里仅跳转对应页面，不携带、不提交任何写请求。
 */
function goApprovalPage(m) {
  const toDispatch = !!m?.approval?.payload?.landIds
  // S14.53C-5G：finance 无派单/作业审核权限，点击审批入口只提示、不跳转任何业务页面。
  // admin / team_leader 保持原跳转行为，不因本门禁改变。
  if (isFinance()) {
    if (m?.approval) m.approval.decided = 'denied'
    messages.value.push({
      role: 'assistant',
      agent: agentShort.value,
      text: '当前角色为财务人员，没有派单或作业审核权限，无法跳转到相关业务页面。本轮不会提交任何写请求。',
      time: now(),
      steps: [],
      tools: []
    })
    scrollToEnd()
    return
  }
  if (m?.approval) m.approval.decided = 'redirected'
  messages.value.push({
    role: 'assistant',
    agent: agentShort.value,
    text: `已打开「${toDispatch ? '调度派单' : '轨迹与面积核算'}」页面，请在页面内核对数据后自行完成操作。对话内不会提交任何写请求。`,
    time: now(),
    steps: [],
    tools: []
  })
  scrollToEnd()
  router.push(toDispatch ? '/dispatch' : '/workorders')
}

function cancelApproval(m) {
  m.approval.decided = 'cancelled'
  messages.value.push({
    role: 'assistant',
    agent: agentShort.value,
    text: '已忽略该建议，本次未写入任何正式业务数据。你可以继续调整条件后重新提问。',
    time: now(),
    steps: [],
    tools: []
  })
  scrollToEnd()
}

function reset() {
  messages.value = []
}
defineExpose({ send, reset, newSession, loadConversation, loading })
</script>

<style scoped>
/* 工具结果与模型回答常带换行和缩进，保留原始排版 */
.bubble {
  white-space: pre-wrap;
  word-break: break-word;
}

.chat-hello {
  /* 欢迎态垂直居中，避免卡片下半屏大片留白 */
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 100%;
  padding: 24px 12px;
  text-align: center;
}
.hello-inner {
  width: 100%;
  max-width: 720px;
}
.hello-avatar {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  margin: 0 auto 10px;
  display: grid;
  place-items: center;
  background: var(--ai-gradient);
  color: #fff;
  box-shadow: var(--ai-glow);
}
.hello-title {
  font-size: 15px;
  font-weight: 700;
}
.hello-desc {
  margin: 6px auto 0;
  max-width: 460px;
  font-size: 12px;
  color: var(--text-2);
  line-height: 1.65;
}
/* 能力卡片：把「我能做什么」摆出来，替代大段文字自述 */
.hello-caps {
  margin-top: 18px;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 10px;
  text-align: left;
}
.hello-cap {
  border: 1px solid var(--border);
  border-radius: 10px;
  background: #fff;
  padding: 10px 12px;
}
.hello-cap-title {
  font-size: 12px;
  font-weight: 650;
  color: var(--text-1);
}
.hello-cap-desc {
  margin-top: 3px;
  font-size: 10.5px;
  color: var(--text-3);
  line-height: 1.55;
}
.hello-note {
  margin-top: 14px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 10.5px;
  color: var(--text-3);
}
.tool-list {
  margin-top: 6px;
}
.typing {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--text-3);
}
.typing span {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--brand-500);
  animation: blink 1.2s infinite;
}
.typing span:nth-child(2) {
  animation-delay: 0.2s;
}
.typing span:nth-child(3) {
  animation-delay: 0.4s;
}
@keyframes blink {
  0%,
  100% {
    opacity: 0.25;
  }
  50% {
    opacity: 1;
  }
}
.art-block {
  margin-top: 8px;
  border: 1px solid var(--border);
  border-radius: 9px;
  overflow: auto;
  background: #fff;
}
.art-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 11px;
  min-width: 460px;
}
.art-table th {
  background: var(--surface-2);
  color: var(--text-2);
  font-weight: 600;
  text-align: left;
  padding: 6px 8px;
  border-bottom: 1px solid var(--border);
  white-space: nowrap;
}
.art-table td {
  padding: 6px 8px;
  border-bottom: 1px solid #f0f4f1;
  color: var(--text-1);
  white-space: nowrap;
}
.citation {
  padding: 8px 10px;
  border-bottom: 1px solid #f0f4f1;
}
.citation:last-child {
  border-bottom: none;
}
.citation-head {
  font-size: 10.5px;
  font-weight: 650;
  color: var(--brand-700);
}
.citation-text {
  margin-top: 3px;
  font-size: 11px;
  color: var(--text-2);
  line-height: 1.6;
}
.compact .msg-body {
  max-width: 88%;
}
.msg-context {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 4px;
  justify-content: flex-end;
  font-size: 10px;
  color: var(--text-3);
}
/* 回答下方的上下文提示：左对齐、贴近气泡，弱化处理 */
.msg-context-after {
  justify-content: flex-start;
  margin-top: 6px;
  padding-left: 2px;
  opacity: 0.85;
}
.retry-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--danger, #d93f3f);
}
.confirm-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

/* 派单确认卡片：确认前可直接修改机手/农机/截止时间/单价/备注 */
.dispatch-edit {
  margin-top: 8px;
  padding: 10px 12px;
  border: 1px solid #d9e5dc;
  border-radius: 10px;
  background: #f8fbf9;
}

.de-head {
  font-size: 11px;
  color: #5f7168;
  margin-bottom: 8px;
}

.de-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}

.de-row :deep(.el-input),
.de-row :deep(.el-date-editor) {
  flex: 1;
  min-width: 0;
}

.de-k {
  flex: none;
  width: 58px;
  font-size: 12px;
  color: #4a6358;
}

.de-static {
  font-size: 12px;
  font-weight: 600;
  color: #10231b;
}
.retry-row button {
  border: 1px solid var(--border);
  background: #fff;
  border-radius: 6px;
  padding: 2px 8px;
  font-size: 11px;
  color: var(--brand-700, #0f5537);
  cursor: pointer;
}
.retry-row button:hover {
  background: var(--brand-50, #e8f5ee);
}
.chat-disclaimer {
  padding: 10px 22px 12px;
  font-size: 11px;
  line-height: 1.5;
  color: #73877e;
  text-align: center;
}
.field-chat {
  container-type: size;
  --conversation-width: min(90%, 900px);
  background: linear-gradient(#f4faf6, #f9fbfa 70%, #f4f9f6);
}
.field-chat .chat-scroll { padding: 0; scrollbar-gutter: auto; }
.field-chat .msg { width: var(--conversation-width); margin: 20px auto; }
.field-chat .bubble { border-radius: 4px 15px 15px; font-size: 14px; padding: 12px 16px; }
.field-chat .assistant .bubble { background: white; border-color: #e1eae4; }
.field-chat .assistant .msg-avatar { background: #dcf3e6; color: #126944; }
.field-chat .user .bubble { background: #116849; border-color: #116849; border-radius: 15px 4px 15px 15px; }
.field-chat .user .msg-avatar { display: none; }
.field-chat .chat-input {
  width: var(--conversation-width);
  margin: 0 auto;
  border-radius: 18px;
  border-color: #bed8ca;
  padding: 14px 14px 12px 18px;
  box-shadow: 0 5px 20px #124d3310;
  transition: border-color .18s, box-shadow .18s;
}
.field-chat .chat-input:focus-within { border-color: #36966c; box-shadow: 0 0 0 3px #19834d12, 0 6px 22px #124d3312; }
.field-chat textarea { display: block; padding: 0; font-size: 14px; }
.field-chat textarea::placeholder { color: #85958e; }
.page-link {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 5px;
  padding: 5px 9px;
  font-size: 12px;
  color: #216946;
  background: #ebf6ef;
  border-radius: 8px;
}
.page-link span { text-overflow: ellipsis; white-space: nowrap; overflow: hidden; }
.enter-tip { color: #74887e; font-size: 11px; white-space: nowrap; }
.field-chat button { flex: none; border: 0; cursor: pointer; font-family: inherit; }
.clear-draft { font-size: 12px; color: #587466; background: transparent; }
.submit {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 0 17px;
  height: 35px;
  background: #086b48;
  color: white;
  font-size: 13px;
  font-weight: 600;
  border-radius: 11px;
}
.submit:disabled { background: #d9eee2; color: #4a7962; cursor: default; }
.submit:hover:not(:disabled) { background: #0d8357; }
.submit svg { width: 16px; height: 16px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linejoin: round; }
@container (max-width: 570px) {
  .enter-tip { display: none; }
  .field-chat .chat-input { padding: 10px; border-radius: 14px; }
  .field-chat .submit { padding: 0 12px; height: 31px; }
  .chat-disclaimer { font-size: 10px; padding: 8px 18px; }
}
@container (max-height: 500px) {
  .field-chat textarea { height: 25px; }
  .field-chat .chat-toolbar { margin-top: 4px; }
  .chat-disclaimer { padding-block: 5px; }
}
/* 回答来源标识：区分真实模型输出与本地规则降级 */
.origin-tag {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 6px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10.5px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  color: var(--text-2);
}
.origin-tag.llm {
  border-color: rgba(31, 174, 107, 0.35);
  background: rgba(31, 174, 107, 0.08);
  color: var(--brand-600);
}
.origin-tag.local {
  border-color: rgba(200, 145, 30, 0.35);
  background: rgba(200, 145, 30, 0.08);
  color: #9a6b00;
}
.origin-tag.history {
  border-color: var(--border);
  background: var(--surface-3);
  color: var(--text-3);
}
.source-line {
  margin-top: 6px;
  font-size: 10.5px;
  color: var(--text-3);
  line-height: 1.6;
}
.llm-error {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 6px;
  padding: 5px 8px;
  border-radius: 7px;
  border: 1px solid rgba(192, 57, 43, 0.25);
  background: rgba(192, 57, 43, 0.06);
  color: #a33a2c;
  font-size: 10.5px;
}
.llm-notice {
  margin-top: 6px;
  padding: 5px 8px;
  border-radius: 7px;
  border: 1px solid rgba(200, 145, 30, 0.3);
  background: rgba(200, 145, 30, 0.08);
  color: #8a6000;
  font-size: 10.5px;
  line-height: 1.6;
}
/* 工具栏固定槽位：避免 loading 图标、首轮后“新会话”按钮显隐造成横向抽动 */
.session-slot {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 72px;
  flex: none;
}
.send-slot {
  display: inline-flex;
  width: 76px;
  flex: none;
}
</style>
