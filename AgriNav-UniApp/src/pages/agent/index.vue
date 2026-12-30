<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import SfIcon from '@/components/SfIcon.vue'
import type { AgentMessage, WorkPickOption } from '@/types'
import { AGENT_SUGGESTIONS, prepareAgentStartWork } from '@/api/agent'
import { createAsrSession } from '@/api/asr'
import { useAgentStore } from '@/stores/agent'
import { useAppStore } from '@/stores/app'
import { go, goBack } from '@/utils/nav'
import { parseAnswerBlocks } from '@/utils/markdown'
import type { AnswerBlock, TaskFieldKind } from '@/utils/markdown'
import { confirmAction, errorMessage, hideLoading, showLoading, toast } from '@/utils/ui'
import SfDialog from '@/components/SfDialog.vue'

const store = useAgentStore()
const app = useAppStore()
const input = ref('')
/** 聊天区滚动位置（像素），由 scrollToBottom 精确计算 */
const scrollTop = ref(0)
const recording = ref(false)
const liveText = ref('')
let asrSession: ReturnType<typeof createAsrSession> | null = null

const blockCache = new Map<string, AnswerBlock[]>()
function answerBlocks(text: string): AnswerBlock[] {
  let hit = blockCache.get(text)
  if (!hit) {
    hit = parseAnswerBlocks(text)
    if (blockCache.size > 80) blockCache.clear()
    blockCache.set(text, hit)
  }
  return hit
}

/** 点击助手回复里的任务卡片 → 任务详情 */
function openTaskDetail(taskId?: string) {
  if (!taskId) return
  store.persist()
  go(`/pages/task/detail?id=${encodeURIComponent(taskId)}`)
}

/** 取任务卡片上的某个结构化字段值 */
function fieldOf(block: AnswerBlock, kind: TaskFieldKind): string {
  const hit = (block.fields || []).find((f) => f.kind === kind)
  return hit ? hit.value : ''
}

/** 卡片是否有「面积/单价/预计」三栏数据 */
function hasStats(block: AnswerBlock): boolean {
  return !!(fieldOf(block, 'area') || fieldOf(block, 'price') || fieldOf(block, 'amount'))
}

/** 未归类的补充信息 */
function otherFields(block: AnswerBlock) {
  return (block.fields || []).filter((f) => f.kind === 'other')
}

/**
 * 兼容旧会话：之前工具状态和回答是两条助手消息，显示时把它们合并成一条。
 * 只合并「纯工具消息 + 紧随的回答消息」，带确认卡的消息保持原样以免影响幅宽编辑。
 */
function mergeLegacyToolMessages(list: AgentMessage[]): AgentMessage[] {
  const out: AgentMessage[] = []
  for (let i = 0; i < list.length; i += 1) {
    const cur = list[i]
    const next = list[i + 1]
    if (
      cur.role === 'agent' &&
      cur.toolCall &&
      !cur.text &&
      !cur.card &&
      !cur.pick &&
      !cur.pendingConfirm &&
      next &&
      next.role === 'agent' &&
      next.text &&
      !next.toolCall &&
      !next.pendingConfirm
    ) {
      out.push({ ...next, toolCall: cur.toolCall })
      i += 1
      continue
    }
    out.push(cur)
  }
  return out
}

const messages = computed(() => mergeLegacyToolMessages(store.messages))
const empty = computed(() => messages.value.length === 0 && !store.thinking)

onShow(() => {
  store.ensureSession()
  const pending = uni.getStorageSync('agent.pendingQuestion')
  if (pending) {
    uni.removeStorageSync('agent.pendingQuestion')
    void handleSend(String(pending))
  }
  scrollToBottom()
})

watch(
  () => [messages.value.length, store.thinking, store.executing],
  () => scrollToBottom()
)

/**
 * 精确滚动到底部：量出内容高度与可视区高度，直接把 scrollTop 设成差值。
 * 不用动画、不用超大值，避免内容渲染后高度变化导致「弹一下又停半截」。
 */
function scrollToBottom() {
  const doScroll = () => {
    uni
      .createSelectorQuery()
      .select('#chat-content')
      .boundingClientRect()
      .select('.chat-scroll')
      .boundingClientRect()
      .exec((res: any[]) => {
        const content = res?.[0]
        const viewport = res?.[1]
        if (!content?.height || !viewport?.height) return
        const max = Math.max(0, Math.ceil(content.height - viewport.height + 24))
        // 值不变时不会触发滚动，加 1 兜底
        scrollTop.value = max === scrollTop.value ? max + 1 : max
      })
  }
  nextTick(doScroll)
  // 卡片等异步内容渲染完成后校正一次
  setTimeout(doScroll, 260)
}

async function handleSend(preset?: string) {
  const text = (preset ?? input.value).trim()
  if (!text || store.busy) return
  if (preset === undefined) input.value = ''
  await store.send(text)
}

/** 多任务开工：点选候选任务后生成开工确认卡片，由用户核对幅宽再开工 */
async function chooseWork(msg: AgentMessage, option: WorkPickOption) {
  if (store.busy || !option.farmWorkId) return
  showLoading('准备中')
  try {
    const reply = await prepareAgentStartWork(option.farmWorkId, 200)
    hideLoading()
    if (!reply.confirm?.token) {
      toast(reply.text || '开工准备失败，请稍后再试')
      return
    }
    // 选中后收起候选卡片，避免重复点击
    msg.pick = undefined
    store.push({
      role: 'user',
      text: `开始「${option.workName || option.plotName || '该任务'}」`
    })
    store.push({
      role: 'agent',
      text: '',
      pendingConfirm: {
        action: 'start_work',
        label: '确认开工',
        summary: '',
        token: reply.confirm.token,
        detail: reply.confirm.detail,
        width: reply.confirm.detail?.width ?? 200
      }
    })
    scrollToBottom()
  } catch (e) {
    hideLoading()
    toast(errorMessage(e, '开工准备失败'))
  }
}

async function handleConfirm(msg: AgentMessage) {
  if (!msg.pendingConfirm) return
  const pending = msg.pendingConfirm
  // 开工卡片本身就是确认界面，直接按卡片上的幅宽执行
  if (pending.detail?.type === 'start_work') {
    const width = Number(pending.width || pending.detail.width || 200)
    const result = await store.confirm(msg.id, { width })
    if (!result) {
      toast(store.error || '执行失败，请稍后再试')
      return
    }
    if (result.link) {
      setTimeout(() => openLink(result.link!), 500)
    }
    void useAppStore().refreshUnread()
    return
  }

  const ok = await confirmAction({
    title: pending.label,
    content: pending.summary,
    confirmText: '确认执行',
    danger: pending.action === 'finishWork'
  })
  if (!ok) return
  const result = await store.confirm(msg.id)
  if (!result) {
    toast(store.error || '执行失败，请稍后再试')
    return
  }
  if (result.link) {
    setTimeout(() => openLink(result.link!), 500)
  }
  if (pending.action === 'startWork' || pending.action === 'finishWork') {
    void useAppStore().refreshUnread()
  }
}

/** 卡片上调整作业幅宽：按 50 厘米步进，范围 50-600 */
function adjustWidth(msg: AgentMessage, delta: number) {
  if (!msg.pendingConfirm) return
  const base = Number(msg.pendingConfirm.width || msg.pendingConfirm.detail?.width || 200)
  const next = Math.min(600, Math.max(50, base + delta))
  msg.pendingConfirm.width = next
}

/** 输入框直接修改幅宽 */
function setWidth(msg: AgentMessage, e: any) {
  if (!msg.pendingConfirm) return
  const raw = Number(e?.detail?.value)
  if (!Number.isFinite(raw) || raw <= 0) return
  msg.pendingConfirm.width = Math.min(600, Math.max(50, Math.round(raw)))
}

function handleCancel(msg: AgentMessage) {
  store.cancelConfirm(msg.id)
}

function resetAsr() {
  recording.value = false
  liveText.value = ''
  voiceOffset.value = 0
  cancelArmed.value = false
  dragging.value = false
  if (asrSession) {
    asrSession.stop()
    asrSession = null
  }
}

/** 取消本次语音输入：直接丢弃，不回填输入框 */
function cancelVoice() {
  resetAsr()
  toast('已取消')
}

/* ---------- 上滑取消：拖动浮层超过阈值后松手即取消 ---------- */

/** 当前拖动位移（px，向上为负） */
const voiceOffset = ref(0)
const dragging = ref(false)
/** 是否已滑过取消阈值（松手即取消） */
const cancelArmed = ref(false)
let dragStartY = 0

function onVoiceTouchStart(e: any) {
  const touch = e.touches?.[0] || e.changedTouches?.[0]
  if (!touch) return
  dragStartY = touch.clientY
  dragging.value = true
  cancelArmed.value = false
}

function onVoiceTouchMove(e: any) {
  if (!dragging.value) return
  const touch = e.touches?.[0] || e.changedTouches?.[0]
  if (!touch) return
  const dy = touch.clientY - dragStartY
  // 只响应上滑（向下拖动不跟手），最大位移 240px 防止滑出屏幕太远
  voiceOffset.value = dy < 0 ? Math.max(dy, -240) : 0
  cancelArmed.value = voiceOffset.value <= -uni.upx2px(140)
}

function onVoiceTouchEnd() {
  if (!dragging.value) return
  dragging.value = false

  if (cancelArmed.value) {
    // 继续向上甩出，再做取消，动画更顺
    voiceOffset.value = -420
    setTimeout(() => cancelVoice(), 150)
    return
  }

  cancelArmed.value = false
  voiceOffset.value = 0
}

async function handleVoice() {
  if (store.busy) return
  // 正在录音 → 再点一次结束
  if (recording.value) {
    console.log('[agent] 第二次点击，停止录音')
    recording.value = false  // 立刻让 UI 回到空闲态，避免误以为还在录
    asrSession?.stop()
    asrSession = null
    // 兜底提示交给 onError / onFinal 处理，不再用 8 秒 setTimeout 误报
    // （原逻辑：8 秒后检查 liveText，但 App 端 onFinal 成功后会清空 liveText，导致误弹"没识别到内容"）
    return
  }

  // 开始实时识别
  liveText.value = ''
  recording.value = true
  let sent = false

  const session = createAsrSession({
    onPartial: (text) => {
      liveText.value = text
    },
    onFinal: (text) => {
      if (sent) return
      const t = text.trim()
      if (t) {
        sent = true
        recording.value = false
        liveText.value = ''
        if (asrSession) {
          asrSession.stop()
          asrSession = null
        }
        // 识别文本追加到输入框现有内容后，让用户自己点发送（不自动发送）
        const existing = input.value.trimEnd()
        input.value = existing ? `${existing} ${t}` : t
      } else {
        toast('没听清，请再说一次')
        resetAsr()
      }
    },
    onError: (msg) => {
      toast('语音识别失败：' + msg)
      resetAsr()
    }
  })
  asrSession = session
  try {
    await session.start()
  } catch (e: any) {
    toast('麦克风启动失败：' + (e?.message || '请检查录音权限'))
    resetAsr()
  }
}

function openLink(url?: string) {
  if (!url) return
  go(url)
}

async function newSession() {
  if (messages.value.length) {
    const ok = await confirmAction({
      title: '新建会话',
      content: '当前会话将保存到历史记录，是否开始新的会话？',
      confirmText: '新建'
    })
    if (!ok) return
  }
  store.persist()
  store.newSession()
  input.value = ''
}

function openHistory() {
  store.persist()
  go('/pages/agent/history')
}

function goSettlement() {
  go('/pages/settlement/index')
}

function toolIcon(tool: string) {
  const t = tool.toLowerCase()
  if (t.includes('task') || t.includes('faq')) return 'list'
  if (t.includes('plot') || t.includes('navigation') || t.includes('bound')) return 'map'
  if (
    t.includes('settlement') ||
    t.includes('work_order') ||
    t.includes('billing') ||
    t.includes('pricing')
  )
    return 'wallet'
  if (t.includes('alert') || t.includes('exception') || t.includes('anomaly')) return 'alert'
  if (
    t.includes('start') ||
    t.includes('end') ||
    t.includes('work') ||
    t.includes('status')
  )
    return 'satellite'
  if (t.includes('contact') || t.includes('dispatch')) return 'phone'
  return 'spark'
}

function toolStatusText(status: string) {
  if (status === 'failed') return '失败'
  if (status === 'running') return '执行中'
  return '完成'
}

function toolStatusColor(status: string) {
  if (status === 'failed') return '#dd5346'
  if (status === 'running') return '#6a7b70'
  return '#16794a'
}
</script>

<template>
  <view class="page-root agent-page">
    <view class="agent-top">
      <view class="icon-btn" @tap="goBack('/pages/home/index')">
        <SfIcon name="back" :size="38" color="#10231b" />
      </view>
      <view class="agent-title grow">
        <text class="agent-title-name">作业助手</text>
        <view class="agent-sub">
          <view class="agent-sub-dot" :class="{ 'agent-sub-dot--off': !app.online }" />
          <text>
            {{
              app.online
                ? app.mockEnabled
                  ? '在线 · 演示数据'
                  : '在线 · 已接入业务系统'
                : '离线 · 仅本地记录'
            }}
          </text>
        </view>
      </view>
      <view class="icon-btn" @tap="newSession">
        <SfIcon name="plus" :size="34" color="#10231b" />
      </view>
      <view class="icon-btn" @tap="openHistory">
        <SfIcon name="history" :size="34" color="#10231b" />
      </view>
    </view>

    <view v-if="!app.online" class="pad" style="margin-top: 16rpx">
      <view class="alert-banner">
        <view class="icon-wrap">
          <SfIcon name="cloud-off" :size="34" color="#c47a0a" />
        </view>
        <text class="grow banner-text">当前离线：仅支持查看本地记录，网络恢复后可继续对话。</text>
      </view>
    </view>

    <scroll-view
      class="chat-scroll"
      scroll-y
      :scroll-top="scrollTop"
      :bounces="false"
      :show-scrollbar="false"
    >
      <view id="chat-content" class="agent-body">
        <view v-if="empty" class="msg msg--welcome">
          <view class="msg-avatar">
            <SfIcon name="leaf" :size="34" color="#c8f45a" />
          </view>
          <view class="msg-col">
            <view class="bubble">
              <text class="bubble-line">你好，我是您的作业助手。</text>
              <text class="bubble-line">查任务、接单、开作业、报异常、查结算，说一句就行。</text>
              <text class="bubble-line">涉及开工和完工，我会先跟您核对，再执行。</text>
            </view>

            <view class="start-card">
              <view class="start-head">
                <text class="start-title">试试这样问</text>
                <text class="start-hint">点击直接发送</text>
              </view>
              <view class="start-grid">
                <view
                  v-for="q in AGENT_SUGGESTIONS"
                  :key="q"
                  class="start-item"
                  @tap="handleSend(q)"
                >
                  <text>{{ q }}</text>
                  <SfIcon name="chevron" :size="24" color="#aab8ac" />
                </view>
              </view>
              <view class="start-links">
                <view class="start-link" @tap="go('/pages/exception/index')">
                  <SfIcon name="alert" :size="26" color="#14513d" />
                  <text>异常上报</text>
                </view>
                <view class="start-link" @tap="goSettlement()">
                  <SfIcon name="wallet" :size="26" color="#14513d" />
                  <text>结算明细</text>
                </view>
                <view class="start-link" @tap="go('/pages/mine/index')">
                  <SfIcon name="phone" :size="26" color="#14513d" />
                  <text>人工协助</text>
                </view>
              </view>
            </view>

            <view class="agent-status">
              <SfIcon name="shield" :size="24" color="#6a7b70" />
              <text>工具调用按当前账号鉴权，只能查询您本人的数据</text>
            </view>
          </view>
        </view>

        <view
          v-for="msg in messages"
          :id="`msg-${msg.id}`"
          :key="msg.id"
          class="msg"
          :class="{ 'msg--user': msg.role === 'user' }"
        >
          <view class="msg-avatar">
            <text v-if="msg.role === 'user'" class="msg-avatar-text">我</text>
            <SfIcon v-else name="spark" :size="32" color="#c8f45a" />
          </view>
          <view class="msg-col">
            <view v-if="msg.text || (msg.role === 'agent' && msg.toolCall)" class="bubble">
              <text v-if="msg.role === 'user'">{{ msg.text }}</text>
              <template v-else>
                <view v-if="msg.toolCall" class="bubble-tool">
                  <view class="bubble-tool-icon">
                    <SfIcon :name="toolIcon(msg.toolCall.name)" :size="22" color="#14513d" />
                  </view>
                  <text class="bubble-tool-label">{{ msg.toolCall.label }}</text>
                  <view v-if="msg.toolCall.status === 'running'" class="spinner" />
                  <view v-else class="tool-state">
                    <SfIcon
                      :name="msg.toolCall.status === 'failed' ? 'close' : 'check'"
                      :size="22"
                      :color="toolStatusColor(msg.toolCall.status)"
                    />
                    <text :style="{ color: toolStatusColor(msg.toolCall.status) }">
                      {{ toolStatusText(msg.toolCall.status) }}
                    </text>
                  </view>
                </view>
                <template v-for="(b, bi) in answerBlocks(msg.text)" :key="bi">
                  <mp-html v-if="b.kind === 'html'" class="bubble-md" :content="b.html" />
                  <view v-else class="task-card" @tap="openTaskDetail(b.taskId)">
                    <view class="tc-head">
                      <view class="tc-left">
                        <text v-if="b.taskCode" class="tc-code">{{ b.taskCode }}</text>
                        <text
                          v-if="b.badge"
                          class="tc-badge"
                          :class="b.badge === '已认领' ? 'tc-badge--mine' : 'tc-badge--open'"
                        >
                          {{ b.badge }}
                        </text>
                      </view>
                      <view class="tc-go">
                        <text class="tc-go-text">详情</text>
                        <SfIcon name="chevron" :size="20" color="#1c6a4f" />
                      </view>
                    </view>

                    <text class="tc-title">{{ b.title }}</text>

                    <view v-if="fieldOf(b, 'location')" class="tc-loc">
                      <SfIcon name="pin" :size="24" color="#7d938a" />
                      <text class="tc-loc-text">{{ fieldOf(b, 'location') }}</text>
                    </view>

                    <view v-if="hasStats(b)" class="tc-stats">
                      <view v-if="fieldOf(b, 'area')" class="tc-stat">
                        <text class="tc-stat-v">{{ fieldOf(b, 'area') }}</text>
                        <text class="tc-stat-k">作业面积</text>
                      </view>
                      <view v-if="fieldOf(b, 'price')" class="tc-stat">
                        <text class="tc-stat-v">{{ fieldOf(b, 'price') }}</text>
                        <text class="tc-stat-k">单价</text>
                      </view>
                      <view v-if="fieldOf(b, 'amount')" class="tc-stat">
                        <text class="tc-stat-v tc-stat-v--hl">{{ fieldOf(b, 'amount') }}</text>
                        <text class="tc-stat-k">预计收入</text>
                      </view>
                    </view>

                    <view v-if="fieldOf(b, 'deadline') || fieldOf(b, 'receipt')" class="tc-foot">
                      <view v-if="fieldOf(b, 'deadline')" class="tc-foot-item">
                        <SfIcon name="clock" :size="22" color="#8a9c93" />
                        <text>截止 {{ fieldOf(b, 'deadline') }}</text>
                      </view>
                      <text v-if="fieldOf(b, 'receipt')" class="tc-foot-rc">
                        回执 {{ fieldOf(b, 'receipt') }}
                      </text>
                    </view>

                    <view v-for="(f, fi) in otherFields(b)" :key="fi" class="tc-extra">
                      <text>{{ f.label ? f.label + '：' : '' }}{{ f.value }}</text>
                    </view>
                  </view>
                </template>
              </template>
            </view>

            <!-- 多任务开工：候选任务卡片，点选后进入幅宽确认 -->
            <view v-if="msg.pick && msg.pick.length" class="pick-stack">
              <view
                v-for="(o, pi) in msg.pick"
                :key="o.farmWorkId || pi"
                class="pick-card"
                @tap="chooseWork(msg, o)"
              >
                <view class="pick-main">
                  <text class="pick-name">{{ o.workName || o.workTypeName || '作业任务' }}</text>
                  <view class="pick-meta">
                    <text v-if="o.plotName" class="pick-meta-item">{{ o.plotName }}</text>
                    <text v-if="o.area" class="pick-meta-item">{{ o.area }} 亩</text>
                    <text v-if="o.unitPrice" class="pick-meta-item">{{ o.unitPrice }} 元/亩</text>
                  </view>
                </view>
                <view class="pick-go">
                  <text>选它</text>
                  <SfIcon name="chevron" :size="20" color="#1c6a4f" />
                </view>
              </view>
            </view>

            <view v-if="msg.card" class="acard">
              <view class="acard-head">
                <view class="acard-title">
                  <SfIcon name="doc" :size="26" color="#14513d" />
                  <text>{{ msg.card.title }}</text>
                </view>
              </view>
              <view class="acard-body">
                <view v-for="(f, i) in msg.card.fields || []" :key="i" class="acard-row">
                  <text class="acard-k">{{ f.label }}</text>
                  <text class="acard-v">{{ f.value }}</text>
                </view>
                <view v-if="msg.card.type === 'receipt'" class="receipt-stamp">
                  <SfIcon name="check" :size="24" color="#16794a" />
                  <text>已生成业务回执</text>
                </view>
              </view>
              <view v-if="msg.card.link" class="acard-foot">
                <view class="btn btn--soft btn--sm btn--block" @tap="openLink(msg.card.link)">
                  查看详情
                </view>
              </view>
            </view>

            <view
              v-if="msg.pendingConfirm && msg.pendingConfirm.detail?.type === 'start_work'"
              class="start-confirm"
            >
              <view class="sc-head">
                <view class="tc-left">
                  <text class="tc-code">{{ msg.pendingConfirm.detail.workNo || '作业任务' }}</text>
                  <text class="tc-badge tc-badge--open">待开工</text>
                </view>
                <text class="sc-hint">核对无误即可开工</text>
              </view>

              <text class="tc-title">
                {{ msg.pendingConfirm.detail.workName || msg.pendingConfirm.detail.workTypeName || '作业任务' }}
              </text>

              <view v-if="msg.pendingConfirm.detail.plotName" class="tc-loc">
                <SfIcon name="pin" :size="24" color="#7d938a" />
                <text class="tc-loc-text">{{ msg.pendingConfirm.detail.plotName }}</text>
              </view>

              <view class="tc-stats">
                <view v-if="msg.pendingConfirm.detail.area" class="tc-stat">
                  <text class="tc-stat-v">{{ msg.pendingConfirm.detail.area }} 亩</text>
                  <text class="tc-stat-k">作业面积</text>
                </view>
                <view v-if="msg.pendingConfirm.detail.unitPrice" class="tc-stat">
                  <text class="tc-stat-v">{{ msg.pendingConfirm.detail.unitPrice }} 元/亩</text>
                  <text class="tc-stat-k">单价</text>
                </view>
                <view v-if="msg.pendingConfirm.detail.estimatedAmount" class="tc-stat">
                  <text class="tc-stat-v tc-stat-v--hl">{{ msg.pendingConfirm.detail.estimatedAmount }} 元</text>
                  <text class="tc-stat-k">预计收入</text>
                </view>
              </view>

              <view class="sc-width">
                <view class="sc-width-label">
                  <text class="sc-width-title">作业幅宽</text>
                  <text class="sc-width-sub">
                    默认 {{ msg.pendingConfirm.detail.widthDefault || 200 }} 厘米，可按农具调整
                  </text>
                </view>
                <view class="sc-stepper">
                  <view class="sc-step" @tap="adjustWidth(msg, -50)">−</view>
                  <view class="sc-value-box">
                    <input
                      class="sc-value-input"
                      type="number"
                      :value="String(msg.pendingConfirm.width || 200)"
                      @blur="setWidth(msg, $event)"
                      @confirm="setWidth(msg, $event)"
                    />
                    <text class="sc-value-unit">cm</text>
                  </view>
                  <view class="sc-step" @tap="adjustWidth(msg, 50)">+</view>
                </view>
              </view>

              <view class="confirm-actions">
                <view class="btn btn--ghost btn--sm" @tap="handleCancel(msg)">取消</view>
                <view class="btn btn--primary btn--sm" @tap="handleConfirm(msg)">确认开工</view>
              </view>
            </view>

            <view v-else-if="msg.pendingConfirm" class="confirm-box">
              <text class="confirm-title">{{ msg.pendingConfirm.label }}</text>
              <text class="confirm-summary">{{ msg.pendingConfirm.summary }}</text>
              <view class="confirm-actions">
                <view class="btn btn--ghost btn--sm" @tap="handleCancel(msg)">取消</view>
                <view class="btn btn--primary btn--sm" @tap="handleConfirm(msg)">确认执行</view>
              </view>
              <text class="confirm-note">请核对信息，确认无误后再执行</text>
            </view>
          </view>
        </view>

        <view v-if="store.thinking" class="msg">
          <view class="msg-avatar">
            <SfIcon name="spark" :size="32" color="#c8f45a" />
          </view>
          <view class="msg-col">
            <view class="agent-status">
              <view class="typing-dots">
                <view />
                <view />
                <view />
              </view>
              <text>正在思考…</text>
            </view>
          </view>
        </view>

        <view v-if="!empty" class="assist-row">
          <view class="quick-mini" @tap="go('/pages/exception/index')">
            <SfIcon name="alert" :size="24" color="#14513d" />
            <text>异常上报</text>
          </view>
          <view class="quick-mini" @tap="goSettlement()">
            <SfIcon name="wallet" :size="24" color="#14513d" />
            <text>结算明细</text>
          </view>
          <view class="quick-mini" @tap="go('/pages/mine/index')">
            <SfIcon name="phone" :size="24" color="#14513d" />
            <text>人工协助</text>
          </view>
        </view>

        <view style="height: 32rpx" />
      </view>
    </scroll-view>

    <view class="composer-bar">
      <scroll-view class="quick-row" scroll-x :show-scrollbar="false">
        <view
          v-for="s in AGENT_SUGGESTIONS"
          :key="s"
          class="quick-mini"
          :class="{ 'quick-mini--off': store.busy }"
          @tap="handleSend(s)"
        >
          {{ s }}
        </view>
      </scroll-view>
      <view class="composer-inner">
        <textarea
          v-model="input"
          class="composer-input"
          auto-height
          maxlength="-1"
          :disabled="store.busy"
          placeholder="说说你想做什么"
          placeholder-class="ph"
          confirm-type="send"
          @confirm="handleSend()"
        />
        <view class="mic-btn" :class="{ 'mic-btn--live': recording }" @tap="handleVoice">
          <SfIcon name="mic" :size="42" :color="recording ? '#ffffff' : '#0a2b20'" />
        </view>
        <view class="send-btn" :class="{ 'send-btn--off': !input.trim() || store.busy }" @tap="handleSend()">
          <SfIcon name="send" :size="40" color="#c8f45a" />
        </view>
      </view>
    </view>

    <view v-if="recording" class="voice-layer">
      <view
        class="voice-sheet"
        :class="{ 'voice-sheet--dragging': dragging, 'voice-sheet--cancel': cancelArmed }"
        :style="{ transform: `translateY(${voiceOffset}px)` }"
        @touchstart="onVoiceTouchStart"
        @touchmove.stop="onVoiceTouchMove"
        @touchend="onVoiceTouchEnd"
        @touchcancel="onVoiceTouchEnd"
      >
        <view class="voice-grip" />

        <view class="voice-head">
          <view class="voice-live-dot" />
          <text class="voice-head-text">{{ cancelArmed ? '松开取消' : '正在聆听' }}</text>
        </view>

        <view class="voice-wave">
          <view v-for="i in 15" :key="i" class="voice-bar" />
        </view>

        <view class="voice-live-text" :class="{ 'voice-live-text--empty': !liveText }">
          <text>{{ cancelArmed ? '松手即可取消本次语音' : liveText || '请说出你想做的事…' }}</text>
        </view>

        <view class="voice-actions">
          <text class="voice-act-text" @tap="cancelVoice">取消</text>

          <view class="voice-main" @tap="handleVoice">
            <view class="voice-main-halo" />
            <SfIcon :name="cancelArmed ? 'close' : 'mic'" :size="54" color="#c8f45a" />
          </view>

          <text class="voice-act-text voice-act-text--primary" @tap="handleVoice">完成</text>
        </view>

        <text class="voice-hint">{{ cancelArmed ? '松手取消' : '上滑取消 · 说完自动识别' }}</text>
      </view>
    </view>
    <SfDialog />
  </view>
</template>

<style scoped>
.agent-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-sizing: border-box;
}

.agent-title-name {
  font-size: 33rpx;
  font-weight: 800;
  color: var(--ink);
  line-height: 1.25;
}

.agent-sub {
  display: flex;
  align-items: center;
  gap: 8rpx;
  margin-top: 2rpx;
  font-size: 22rpx;
  color: var(--muted);
}

.agent-sub-dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 50%;
  background: #2fbf71;
  flex: none;
}

.agent-sub-dot--off {
  background: var(--red);
}

.banner-text {
  font-size: 25rpx;
  line-height: 1.5;
}

.chat-scroll {
  flex: 1;
  height: 0;
  width: 100%;
  /* 关掉滚动到边界时的橡皮筋回弹，避免滑到底再上划出现 duang 的感觉 */
  overscroll-behavior: contain;
}

.agent-body {
  padding: 28rpx 28rpx 12rpx;
  display: flex;
  flex-direction: column;
  gap: 28rpx;
}

.bubble-line {
  display: block;
}

.bubble-line + .bubble-line {
  margin-top: 6rpx;
}

.bubble-md {
  display: block;
  font-size: 31rpx;
  line-height: 1.75;
  color: var(--ink);
  word-break: break-word;
}

/* 工具状态并入回答气泡顶部：只显示中文工具名与状态，不展示 query_xxx 这类代码标识 */
.bubble-tool {
  display: flex;
  align-items: center;
  gap: 10rpx;
  margin-bottom: 14rpx;
  padding-bottom: 14rpx;
  border-bottom: 2rpx dashed var(--line);
}

.bubble-tool-icon {
  width: 44rpx;
  height: 44rpx;
  border-radius: 12rpx;
  background: var(--surface-2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.bubble-tool-label {
  font-size: 23rpx;
  font-weight: 700;
  color: var(--muted);
}

.bubble-tool .tool-state {
  margin-left: auto;
}

.task-card {
  display: block;
  margin: 18rpx 0;
  padding: 24rpx 26rpx 20rpx;
  border-radius: 22rpx;
  background: #ffffff;
  border: 2rpx solid rgba(20, 81, 61, 0.12);
  box-shadow: 0 6rpx 20rpx rgba(20, 81, 61, 0.07);
}

.task-card:active {
  background: #f6faf8;
}

.tc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.tc-left {
  display: flex;
  align-items: center;
  gap: 10rpx;
  flex: 1;
}

.tc-code {
  flex: none;
  font-size: 23rpx;
  font-weight: 800;
  letter-spacing: 0.5rpx;
  color: #d6f77f;
  background: #14513d;
  padding: 4rpx 14rpx;
  border-radius: 10rpx;
}

.tc-badge {
  flex: none;
  font-size: 21rpx;
  font-weight: 600;
  padding: 4rpx 12rpx;
  border-radius: 10rpx;
}

.tc-badge--open {
  color: #0e5c3f;
  background: rgba(28, 106, 79, 0.1);
}

.tc-badge--mine {
  color: #a86a08;
  background: rgba(196, 122, 10, 0.13);
}

.tc-go {
  flex: none;
  display: flex;
  align-items: center;
  gap: 2rpx;
  padding: 4rpx 4rpx 4rpx 16rpx;
}

.tc-go-text {
  font-size: 22rpx;
  font-weight: 600;
  color: #1c6a4f;
}

.tc-title {
  display: block;
  margin-top: 14rpx;
  font-size: 31rpx;
  font-weight: 800;
  line-height: 1.5;
  color: #10231b;
}

.tc-loc {
  display: flex;
  align-items: flex-start;
  gap: 8rpx;
  margin-top: 10rpx;
}

.tc-loc-text {
  flex: 1;
  font-size: 24rpx;
  line-height: 1.6;
  color: #7d938a;
}

.tc-stats {
  display: flex;
  margin-top: 18rpx;
  padding: 18rpx 4rpx;
  border-radius: 16rpx;
  background: #f5faf7;
}

.tc-stat {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6rpx;
}

.tc-stat + .tc-stat {
  border-left: 2rpx solid rgba(20, 81, 61, 0.08);
}

.tc-stat-v {
  font-size: 27rpx;
  font-weight: 800;
  color: #10231b;
}

.tc-stat-v--hl {
  color: #1c6a4f;
}

.tc-stat-k {
  font-size: 20rpx;
  color: #8a9c93;
}

.tc-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  margin-top: 14rpx;
}

.tc-foot-item {
  display: flex;
  align-items: center;
  gap: 6rpx;
  font-size: 22rpx;
  color: #8a9c93;
}

.tc-foot-rc {
  font-size: 21rpx;
  color: #aab9b1;
}

.tc-extra {
  margin-top: 8rpx;
  font-size: 24rpx;
  color: #4a6358;
  line-height: 1.6;
}

.task-link {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin: 14rpx 0;
  padding: 20rpx 22rpx;
  border-radius: 20rpx;
  background: rgba(20, 81, 61, 0.05);
  border: 2rpx solid rgba(20, 81, 61, 0.08);
}

.task-link:active {
  background: rgba(20, 81, 61, 0.1);
}

.task-link-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6rpx;
}

.task-link-title {
  font-size: 29rpx;
  font-weight: 700;
  color: var(--ink);
  line-height: 1.5;
}

.task-link-meta {
  font-size: 24rpx;
  color: #5f7168;
  line-height: 1.6;
}

.task-link-go {
  flex: none;
  display: flex;
  align-items: center;
  gap: 2rpx;
  font-size: 23rpx;
  font-weight: 700;
  color: var(--green-700);
}

.msg--welcome .msg-col {
  max-width: 100%;
  flex: 1;
  min-width: 0;
}

.start-card {
  background: #fff;
  border: 2rpx solid rgba(14, 59, 46, 0.07);
  border-radius: 32rpx;
  padding: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(12, 42, 31, 0.04);
}

.start-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 18rpx;
  padding: 0 4rpx;
}

.start-title {
  font-size: 26rpx;
  font-weight: 800;
  color: var(--ink-2);
}

.start-hint {
  font-size: 21rpx;
  color: var(--muted-2);
}

.start-grid {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.start-item {
  min-width: 0;
  height: 80rpx;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  padding: 0 22rpx;
  border-radius: 20rpx;
  background: var(--surface-2);
  border: 2rpx solid var(--line);
  font-size: 25rpx;
  font-weight: 600;
  color: var(--ink-2);
  box-sizing: border-box;
}

.start-item text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.start-item:active {
  background: var(--lime-soft);
  border-color: var(--lime-deep);
}

.start-links {
  display: flex;
  gap: 12rpx;
  margin-top: 18rpx;
  padding-top: 18rpx;
  border-top: 2rpx dashed var(--line);
}

.start-link {
  flex: 1;
  min-width: 0;
  height: 68rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8rpx;
  border-radius: 18rpx;
  font-size: 23rpx;
  font-weight: 700;
  color: var(--green-700);
}

.start-link:active {
  background: var(--surface-2);
}

.start-link text {
  white-space: nowrap;
}

.msg-avatar-text {
  font-size: 26rpx;
  font-weight: 800;
}

.tool-state {
  display: flex;
  align-items: center;
  gap: 6rpx;
  font-size: 21rpx;
  font-weight: 700;
}

.tool-code {
  font-size: 21rpx;
  color: var(--muted);
  letter-spacing: 0.02em;
}

.acard-title text {
  font-size: 24rpx;
  font-weight: 800;
  color: var(--green-700);
  letter-spacing: 0.03em;
}

.acard-k {
  color: var(--muted);
  flex: none;
  font-size: 25rpx;
}

.acard-v {
  font-weight: 700;
  text-align: right;
  font-size: 25rpx;
  word-break: break-all;
  color: var(--ink);
}

.receipt-stamp {
  margin-top: 14rpx;
}

.receipt-stamp text {
  font-size: 22rpx;
  font-weight: 700;
}

.confirm-box {
  background: var(--amber-soft);
  border: 2rpx solid #f7d59b;
  border-radius: 30rpx;
  padding: 24rpx 26rpx;
}

/* 开工确认小卡片：复用任务卡片排版，另加幅宽调整 */
.start-confirm {
  background: var(--surface);
  border: 2rpx solid var(--line);
  border-radius: 30rpx;
  padding: 24rpx 26rpx;
}

.sc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.sc-hint {
  font-size: 21rpx;
  color: var(--muted);
}

.sc-width {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 18rpx;
  padding-top: 18rpx;
  border-top: 1rpx dashed var(--line);
}

.sc-width-label {
  display: flex;
  flex-direction: column;
  gap: 6rpx;
  min-width: 0;
}

.sc-width-title {
  font-size: 26rpx;
  font-weight: 800;
  color: var(--ink);
}

.sc-width-sub {
  font-size: 20rpx;
  color: var(--muted);
}

.sc-stepper {
  display: flex;
  align-items: center;
  gap: 10rpx;
  flex: none;
}

.sc-step {
  width: 52rpx;
  height: 52rpx;
  border-radius: 16rpx;
  background: var(--green-100);
  color: var(--green-700);
  font-size: 32rpx;
  font-weight: 800;
  line-height: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

.sc-value-box {
  display: flex;
  align-items: center;
  gap: 4rpx;
  min-width: 124rpx;
  height: 52rpx;
  padding: 0 12rpx;
  border-radius: 16rpx;
  border: 2rpx solid var(--line);
  background: var(--surface);
}

.sc-value-input {
  width: 76rpx;
  text-align: center;
  font-size: 28rpx;
  font-weight: 800;
  color: var(--ink);
}

.sc-value-unit {
  font-size: 20rpx;
  color: var(--muted);
}

.confirm-title {
  display: block;
  font-size: 28rpx;
  font-weight: 800;
  color: #9a5c00;
}

.confirm-summary {
  display: block;
  margin-top: 10rpx;
  font-size: 25rpx;
  color: #7b5300;
  line-height: 1.6;
}

.confirm-actions {
  display: flex;
  gap: 18rpx;
  margin-top: 20rpx;
}

.confirm-actions .btn {
  flex: 1;
}

.confirm-note {
  display: block;
  margin-top: 14rpx;
  font-size: 21rpx;
  color: #a3762b;
}

.typing-dots {
  display: inline-flex;
  align-items: center;
  gap: 6rpx;
}

.typing-dots view {
  width: 8rpx;
  height: 8rpx;
  border-radius: 50%;
  background: var(--muted);
  animation: dotBlink 1s infinite;
}

.typing-dots view:nth-child(2) {
  animation-delay: 0.15s;
}

.typing-dots view:nth-child(3) {
  animation-delay: 0.3s;
}

@keyframes dotBlink {
  0%,
  80%,
  100% {
    opacity: 0.25;
  }
  40% {
    opacity: 1;
  }
}

.assist-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14rpx;
}

.assist-row .quick-mini {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8rpx;
  padding: 0 12rpx;
}

.assist-row .quick-mini text {
  white-space: nowrap;
}

.composer-bar {
  flex: none;
  padding: 12rpx 24rpx calc(50rpx + env(safe-area-inset-bottom, 0px));
  background: linear-gradient(180deg, rgba(239, 242, 230, 0) 0%, var(--bg) 18%, var(--bg) 100%);
}

.quick-row {
  width: 100%;
  white-space: nowrap;
  padding-bottom: 8rpx;
}

.quick-row .quick-mini {
  display: inline-flex;
  align-items: center;
  margin-right: 14rpx;
}

.quick-mini--off {
  opacity: 0.5;
}

.composer-inner {
  display: flex;
  align-items: flex-end;
  gap: 14rpx;
  background: #ffffff;
  border: 2rpx solid var(--line);
  border-radius: 40rpx;
  padding: 6rpx 14rpx 6rpx 28rpx;  /* 上下 padding 从 12rpx 减到 6rpx，输入框整体更扁 */
  box-shadow: 0 12rpx 40rpx rgba(12, 42, 31, 0.08);
}

.composer-input {
  flex: 1;
  min-height: 56rpx;   /* 从 80rpx 减到 56rpx */
  max-height: 176rpx;
  padding: 10rpx 0;    /* 从 18rpx 减到 10rpx */
  font-size: 30rpx;
  line-height: 1.4;
  background: transparent;
}

.composer-hint {
  display: block;
  margin-top: 10rpx;
  font-size: 20rpx;
  color: var(--muted-2);
  text-align: center;
}

.send-btn--off {
  opacity: 0.35;
}

/* ---------------- 语音输入浮层（白色贴底抽屉） ---------------- */

.voice-layer {
  position: fixed;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  z-index: 90;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  align-items: center;
  padding: 0;
  background: rgba(8, 24, 18, 0.34);
  backdrop-filter: blur(10rpx);
}

.voice-sheet {
  position: relative;
  box-sizing: border-box;
  width: calc(100% - 44rpx);
  max-width: 740rpx;
  margin-bottom: calc(20rpx + env(safe-area-inset-bottom, 0px));
  padding: 16rpx 48rpx 28rpx;
  border-radius: 40rpx;
  background: #ffffff;
  box-shadow: 0 12rpx 48rpx rgba(8, 40, 28, 0.22);
  display: flex;
  flex-direction: column;
  align-items: center;
  animation: voiceFadeIn 0.2s ease-out;
  transition: transform 0.22s cubic-bezier(0.2, 0.8, 0.2, 1), background 0.2s ease;
}

.voice-sheet--dragging {
  transition: none;
}

.voice-sheet--cancel {
  background: #fff6f4;
}

@keyframes voiceFadeIn {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

.voice-grip {
  width: 84rpx;
  height: 8rpx;
  border-radius: 8rpx;
  background: #e4ebe7;
}

.voice-head {
  display: flex;
  align-items: center;
  gap: 10rpx;
  margin-top: 26rpx;
}

.voice-live-dot {
  width: 10rpx;
  height: 10rpx;
  border-radius: 50%;
  background: #1c6a4f;
  animation: liveBlink 1.3s ease-in-out infinite;
}

@keyframes liveBlink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.2;
  }
}

.voice-head-text {
  font-size: 23rpx;
  letter-spacing: 1rpx;
  color: #7c8f86;
}

.voice-wave {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 9rpx;
  height: 64rpx;
  margin-top: 22rpx;
}

.voice-bar {
  width: 5rpx;
  height: 100%;
  border-radius: 6rpx;
  background: linear-gradient(180deg, #1c6a4f, #a9d9c3);
  animation: voiceBar 0.85s ease-in-out infinite alternate;
}

.voice-bar:nth-child(1) { animation-delay: 0s; }
.voice-bar:nth-child(2) { animation-delay: 0.06s; }
.voice-bar:nth-child(3) { animation-delay: 0.12s; }
.voice-bar:nth-child(4) { animation-delay: 0.18s; }
.voice-bar:nth-child(5) { animation-delay: 0.24s; }
.voice-bar:nth-child(6) { animation-delay: 0.3s; }
.voice-bar:nth-child(7) { animation-delay: 0.36s; }
.voice-bar:nth-child(8) { animation-delay: 0.42s; }
.voice-bar:nth-child(9) { animation-delay: 0.36s; }
.voice-bar:nth-child(10) { animation-delay: 0.3s; }
.voice-bar:nth-child(11) { animation-delay: 0.24s; }
.voice-bar:nth-child(12) { animation-delay: 0.18s; }
.voice-bar:nth-child(13) { animation-delay: 0.12s; }
.voice-bar:nth-child(14) { animation-delay: 0.06s; }
.voice-bar:nth-child(15) { animation-delay: 0s; }

@keyframes voiceBar {
  from {
    transform: scaleY(0.18);
    opacity: 0.45;
  }
  to {
    transform: scaleY(1);
    opacity: 1;
  }
}

.voice-live-text {
  margin-top: 26rpx;
  min-height: 92rpx;
  max-height: 220rpx;
  overflow: hidden;
  font-size: 34rpx;
  font-weight: 700;
  line-height: 1.45;
  text-align: center;
  color: #10231b;
  word-break: break-word;
}

.voice-live-text--empty {
  font-size: 28rpx;
  font-weight: 400;
  line-height: 1.6;
  color: #9daca4;
}

.voice-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  margin-top: 8rpx;
  padding: 0 4rpx;
}

.voice-act-text {
  width: 120rpx;
  font-size: 29rpx;
  color: #8a9c93;
  text-align: center;
  padding: 18rpx 0;
}

.voice-act-text--primary {
  color: #14513d;
  font-weight: 600;
}

.voice-main {
  position: relative;
  width: 136rpx;
  height: 136rpx;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: linear-gradient(158deg, #1e7355 0%, #124a37 100%);
  box-shadow: 0 14rpx 36rpx rgba(20, 81, 61, 0.26);
}

.voice-main:active {
  transform: scale(0.95);
}

.voice-main-halo {
  position: absolute;
  inset: -16rpx;
  border-radius: 50%;
  border: 2rpx solid rgba(28, 106, 79, 0.26);
  animation: voiceHalo 1.9s ease-out infinite;
}

@keyframes voiceHalo {
  0% {
    transform: scale(0.88);
    opacity: 0.9;
  }
  100% {
    transform: scale(1.26);
    opacity: 0;
  }
}

.voice-hint {
  margin-top: 10rpx;
  font-size: 22rpx;
  color: #a9b7b0;
  letter-spacing: 0.5rpx;
}

/* ---------------- 上滑取消态 ---------------- */

.voice-sheet--cancel .voice-grip {
  background: #f6d9d3;
}

.voice-sheet--cancel .voice-live-dot {
  background: #d8493a;
}

.voice-sheet--cancel .voice-head-text {
  color: #c2645a;
}

.voice-sheet--cancel .voice-bar {
  background: linear-gradient(180deg, #d8493a, #f3bdb4);
}

.voice-sheet--cancel .voice-live-text {
  color: #b83a2e;
}

.voice-sheet--cancel .voice-main {
  background: linear-gradient(158deg, #e0574a 0%, #b83a2e 100%);
  box-shadow: 0 14rpx 36rpx rgba(184, 58, 46, 0.24);
}

.voice-sheet--cancel .voice-main-halo {
  border-color: rgba(216, 73, 58, 0.28);
}

.voice-sheet--cancel .voice-hint {
  color: #cf8c83;
}

.ph {
  color: #8d9c91;
}

/* ---------- 多任务开工：候选任务卡片 ---------- */
.pick-stack {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
  margin-top: 16rpx;
  width: 100%;
}

.pick-card {
  display: flex;
  align-items: center;
  gap: 18rpx;
  padding: 22rpx 24rpx;
  border-radius: 26rpx;
  background: #ffffff;
  border: 2rpx solid #e4ece6;
  box-shadow: 0 8rpx 24rpx rgba(20, 81, 61, 0.06);
}

.pick-card:active {
  border-color: #1c6a4f;
  background: #f3faf6;
}

.pick-main {
  flex: 1;
  min-width: 0;
}

.pick-name {
  display: block;
  font-size: 30rpx;
  font-weight: 700;
  color: #14513d;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pick-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  margin-top: 8rpx;
  font-size: 23rpx;
  color: #7d938a;
}

.pick-go {
  flex: none;
  display: flex;
  align-items: center;
  gap: 2rpx;
  height: 60rpx;
  padding: 0 20rpx;
  border-radius: 999rpx;
  background: #e8f6ee;
  color: #1c6a4f;
  font-size: 25rpx;
  font-weight: 700;
}
</style>
