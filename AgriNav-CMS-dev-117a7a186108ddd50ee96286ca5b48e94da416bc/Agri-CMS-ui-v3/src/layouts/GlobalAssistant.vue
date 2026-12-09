<template>
  <teleport to="body">
    <transition name="ga-fab">
      <button v-if="!open" class="ga-fab" aria-label="打开农机智能助手" @click="openPanel">
        <span class="ga-fab-ring" />
        <svg viewBox="0 0 24 24" class="ga-robot" aria-hidden="true">
          <rect x="4" y="7.5" width="16" height="11.5" rx="4" />
          <circle cx="9.2" cy="13" r="1.3" fill="currentColor" stroke="none" />
          <circle cx="14.8" cy="13" r="1.3" fill="currentColor" stroke="none" />
          <path d="M12 3.2v4.3M8.8 19v2M15.2 19v2M2.6 12.6v2.4M21.4 12.6v2.4" />
        </svg>
        <span class="ga-fab-dot" />
      </button>
    </transition>

    <transition name="ga-panel">
      <section
        v-if="open"
        class="ga-panel"
        :style="{ width: panelWidth, height: panelHeight }"
        role="dialog"
        aria-label="农机智能助手"
      >
        <!-- 左上角拖拽手柄：面板锚在右下角，向左上拖即为放大 -->
        <div
          v-if="!maximized"
          class="ga-resizer"
          title="拖拽调整窗口大小"
          @mousedown.prevent="startResize"
        />

        <header class="ga-head">
          <div class="ga-head-icon">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <rect x="4" y="7.5" width="16" height="11.5" rx="4" />
              <circle cx="9.2" cy="13" r="1.3" fill="currentColor" stroke="none" />
              <circle cx="14.8" cy="13" r="1.3" fill="currentColor" stroke="none" />
              <path d="M12 3.2v4.3M8.8 19v2M15.2 19v2" />
            </svg>
          </div>
          <div class="ga-head-text">
            <div class="ga-title">农机智能助手</div>
            <div class="ga-sub">AI Agent 智能服务</div>
          </div>
          <div class="ga-head-actions">
            <el-popover placement="bottom-end" :width="320" trigger="click" @show="loadSessions(true)">
              <template #reference>
                <button title="历史会话" aria-label="历史会话">
                  <el-icon :size="15"><Clock /></el-icon>
                </button>
              </template>
              <div class="ga-hist">
                <div class="ga-hist-head">历史会话</div>
                <div v-if="sessions.loading" class="ga-hist-empty">加载中…</div>
                <div v-else-if="sessions.error" class="ga-hist-empty" style="color: #a33a2c">
                  {{ sessions.error }}
                  <el-button link size="small" @click="loadSessions(true)">重试</el-button>
                </div>
                <div v-else-if="!sessions.rows.length" class="ga-hist-empty">暂无历史会话</div>
                <template v-else>
                  <div class="ga-hist-list">
                    <div v-for="s in sessions.rows" :key="s.id" class="ga-hist-row" @click="openSession(s)">
                      <div class="ga-hist-title">{{ s.title || '未命名会话' }}</div>
                      <div class="ga-hist-meta">
                        {{ s.messageCount === null || s.messageCount === undefined ? '—' : s.messageCount }} 条 ·
                        {{ (s.lastMessageTime || s.createTime || '').slice(5, 16) }}
                      </div>
                    </div>
                  </div>
                  <div v-if="sessions.rows.length < sessions.total" class="ga-hist-more" @click="loadMore">
                    加载更多（{{ sessions.rows.length }}/{{ sessions.total }}）
                  </div>
                </template>
              </div>
            </el-popover>
            <button title="新建对话" aria-label="新建对话" @click="newChat">
              <el-icon :size="15"><Plus /></el-icon>
            </button>
            <button
              :title="maximized ? '还原窗口' : '放大窗口'"
              :aria-label="maximized ? '还原窗口' : '放大窗口'"
              @click="toggleMaximize"
            >
              <el-icon :size="15"><component :is="maximized ? CopyDocument : FullScreen" /></el-icon>
            </button>
            <button title="最小化" aria-label="最小化" @click="open = false">
              <el-icon :size="15"><Minus /></el-icon>
            </button>
            <button title="关闭" aria-label="关闭" @click="closePanel">
              <el-icon :size="15"><Close /></el-icon>
            </button>
          </div>
        </header>

        <div class="ga-context">
          <span class="ga-page">
            <el-icon :size="12"><Location /></el-icon>
            当前页面 · {{ pageContext.title }}
          </span>
          <span class="ga-size-hint">{{ Math.round(currentWidth) }} × {{ Math.round(currentHeight) }}</span>
        </div>

        <div class="ga-chat">
          <AgentChat
            ref="chatRef"
            :key="agentId"
            :agent-id="agentId"
            :page-context="pageContext"
            :welcome-title="welcomeTitle"
            :welcome-desc="welcomeDesc"
            :preset-quick-asks="quickAsks"
            compact
            assistant-mode
          />
        </div>
      </section>
    </transition>
  </teleport>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useRoute } from 'vue-router'
import { Clock, Close, CopyDocument, FullScreen, Location, Minus, Plus } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useAppStore } from '@/stores/app'
import AgentChat from '@/components/AgentChat.vue'
import { classifyApiError, getAgentConversation, listAgentConversations } from '@/services/api'

const store = useAppStore()
const route = useRoute()
const { assistantOpen: open } = storeToRefs(store)
const agentId = ref(store.assistantAgent)
const chatRef = ref(null)

const welcomeTitle = '您好，我是农机智能助手。'
const welcomeDesc = '我可以帮助您查询作业任务、分析作业异常、查看结算数据以及提供调度建议。'
const quickAsks = [
  '今天有哪些待作业地块？',
  '当前农机作业情况如何？',
  '帮我分析异常轨迹。',
  '查询本月结算数据。',
  '有哪些待处理事项？'
]

const pageContext = computed(() => ({
  key: route.meta?.menuKey || '',
  title: route.meta?.title || '管理平台',
  path: route.path,
  queryId: route.query?.id || ''
}))

/* ---------------- 窗口尺寸：可拖拽 + 可放大 + 记忆 ---------------- */
const SIZE_KEY = 'ga-panel-size'
const MIN_W = 340
const MIN_H = 420
const size = reactive({ w: 400, h: 580 })
const maximized = ref(false)

// 读取上次尺寸
try {
  const saved = JSON.parse(localStorage.getItem(SIZE_KEY) || 'null')
  if (saved && saved.w >= MIN_W && saved.h >= MIN_H) {
    size.w = saved.w
    size.h = saved.h
  }
} catch (e) {
  /* 忽略损坏的本地存储 */
}

const panelWidth = computed(() => (maximized.value ? '94vw' : size.w + 'px'))
const panelHeight = computed(() => (maximized.value ? '90vh' : size.h + 'px'))
const currentWidth = computed(() => (maximized.value ? window.innerWidth * 0.94 : size.w))
const currentHeight = computed(() => (maximized.value ? window.innerHeight * 0.9 : size.h))

function persistSize() {
  try {
    localStorage.setItem(SIZE_KEY, JSON.stringify({ w: size.w, h: size.h }))
  } catch (e) {
    /* 忽略写入失败 */
  }
}

/**
 * 面板锚定在右下角，因此向左/向上拖动左上角就是放大。
 */
function startResize(e) {
  if (maximized.value) return
  const startX = e.clientX
  const startY = e.clientY
  const w0 = size.w
  const h0 = size.h
  const onMove = (ev) => {
    size.w = Math.round(Math.min(Math.max(MIN_W, w0 + (startX - ev.clientX)), window.innerWidth - 40))
    size.h = Math.round(Math.min(Math.max(MIN_H, h0 + (startY - ev.clientY)), window.innerHeight - 60))
  }
  const onUp = () => {
    window.removeEventListener('mousemove', onMove)
    window.removeEventListener('mouseup', onUp)
    persistSize()
  }
  window.addEventListener('mousemove', onMove)
  window.addEventListener('mouseup', onUp)
}

function toggleMaximize() {
  maximized.value = !maximized.value
}

/* ---------------- 历史会话 ---------------- */
const sessions = reactive({ rows: [], total: 0, loading: false, error: '', pageNum: 1, pageSize: 10 })

async function loadSessions(reset = true) {
  if (reset) {
    sessions.pageNum = 1
    sessions.rows = []
  }
  sessions.loading = true
  sessions.error = ''
  try {
    const res = await listAgentConversations({ pageNum: sessions.pageNum, pageSize: sessions.pageSize, side: 'ma' })
    sessions.rows = reset ? res.rows : [...sessions.rows, ...res.rows]
    sessions.total = res.total
  } catch (err) {
    sessions.error = classifyApiError(err).message || '会话列表加载失败'
    if (reset) sessions.rows = []
  } finally {
    sessions.loading = false
  }
}

function loadMore() {
  sessions.pageNum += 1
  loadSessions(false)
}

async function openSession(s) {
  try {
    const detail = await getAgentConversation(s.id)
    chatRef.value?.loadConversation({
      id: String(detail.conversation?.id ?? s.id),
      messages: detail.messages || []
    })
    ElMessage.success('已载入历史会话，后续提问将续接该会话')
  } catch (err) {
    ElMessage.error(classifyApiError(err).message || '会话载入失败')
  }
}

watch(
  () => store.assistantAgent,
  (v) => (agentId.value = v)
)
watch(agentId, (v) => (store.assistantAgent = v))

function openPanel() {
  store.assistantOpen = true
}
function closePanel() {
  chatRef.value?.reset()
  open.value = false
}
function newChat() {
  chatRef.value?.reset()
  agentId.value = 'MA-05'
}

function onKeydown(e) {
  if (e.key === 'Escape' && open.value) open.value = false
}
onMounted(() => {
  window.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<style scoped>
.ga-fab {
  position: fixed;
  right: 26px;
  bottom: 26px;
  width: 60px;
  height: 60px;
  border-radius: 50%;
  border: none;
  cursor: pointer;
  display: grid;
  place-items: center;
  color: #fff;
  background: linear-gradient(140deg, #1fae6b 0%, #146b45 78%);
  box-shadow: 0 10px 26px rgba(20, 107, 69, 0.32), 0 2px 8px rgba(20, 60, 40, 0.18);
  z-index: 1600;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.ga-fab:hover {
  transform: translateY(-2px) scale(1.05);
  box-shadow: 0 14px 32px rgba(20, 107, 69, 0.4);
}
.ga-fab:active {
  transform: scale(0.97);
}
.ga-robot {
  width: 27px;
  height: 27px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.ga-fab-ring {
  position: absolute;
  inset: -5px;
  border-radius: 50%;
  border: 2px solid rgba(31, 174, 107, 0.38);
  animation: ga-breathe 3.2s ease-out infinite;
}
@keyframes ga-breathe {
  0% {
    transform: scale(0.92);
    opacity: 0.75;
  }
  70% {
    transform: scale(1.16);
    opacity: 0;
  }
  100% {
    opacity: 0;
  }
}
.ga-fab-dot {
  position: absolute;
  top: 9px;
  right: 9px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #84cc16;
  border: 2px solid #146b45;
}

.ga-panel {
  position: fixed;
  right: 26px;
  bottom: 26px;
  display: flex;
  flex-direction: column;
  background: #f7faf8;
  border: 1px solid var(--border);
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 24px 60px rgba(18, 52, 36, 0.24), 0 6px 18px rgba(18, 52, 36, 0.12);
  z-index: 1600;
  transition: width 0.16s ease, height 0.16s ease;
}

/* 左上角拖拽手柄 */
.ga-resizer {
  position: absolute;
  left: 0;
  top: 0;
  width: 16px;
  height: 16px;
  cursor: nwse-resize;
  z-index: 3;
  background: linear-gradient(135deg, rgba(255, 255, 255, 0.55) 0%, transparent 60%);
}
.ga-resizer::before,
.ga-resizer::after {
  content: '';
  position: absolute;
  background: rgba(255, 255, 255, 0.75);
  border-radius: 1px;
}
.ga-resizer::before {
  left: 4px;
  top: 4px;
  width: 9px;
  height: 1.5px;
  transform: rotate(-45deg);
}
.ga-resizer::after {
  left: 4px;
  top: 8px;
  width: 6px;
  height: 1.5px;
  transform: rotate(-45deg);
}

.ga-head {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 13px 14px;
  color: #fff;
  background: linear-gradient(130deg, #146b45 0%, #1b8a58 62%, #1fae6b 100%);
}
.ga-head-icon {
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: grid;
  place-items: center;
  background: rgba(255, 255, 255, 0.16);
  border: 1px solid rgba(255, 255, 255, 0.24);
}
.ga-head-icon svg {
  width: 21px;
  height: 21px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.ga-head-text {
  min-width: 0;
}
.ga-title {
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.2px;
  display: flex;
  align-items: center;
  gap: 7px;
}
.ga-sub {
  margin-top: 2px;
  font-size: 10.5px;
  color: rgba(255, 255, 255, 0.78);
}
.ga-head-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 2px;
}
.ga-head-actions button {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  border: none;
  background: transparent;
  color: rgba(255, 255, 255, 0.9);
  display: grid;
  place-items: center;
  cursor: pointer;
  transition: background 0.15s;
}
.ga-head-actions button:hover {
  background: rgba(255, 255, 255, 0.18);
}

.ga-context {
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: #fff;
  border-bottom: 1px solid var(--border);
}
.ga-page {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--text-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.ga-size-hint {
  margin-left: auto;
  font-size: 10px;
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
}
.ga-chat {
  flex: 1;
  min-height: 0;
  display: flex;
  padding: 10px 12px 0;
}

/* 历史会话弹层 */
.ga-hist-head {
  font-size: 12px;
  font-weight: 650;
  margin-bottom: 8px;
  color: var(--text-1);
}
.ga-hist-empty {
  font-size: 11px;
  padding: 6px 0;
}
.ga-hist-list {
  max-height: 300px;
  overflow: auto;
}
.ga-hist-row {
  padding: 7px 8px;
  border-radius: 7px;
  cursor: pointer;
  border: 1px solid transparent;
}
.ga-hist-row:hover {
  background: #f2f9f5;
  border-color: #d8e9e0;
}
.ga-hist-title {
  font-size: 12px;
  color: var(--text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ga-hist-meta {
  font-size: 10.5px;
  color: var(--text-3);
  margin-top: 2px;
}
.ga-hist-more {
  margin-top: 6px;
  text-align: center;
  font-size: 11px;
  color: var(--brand-700);
  cursor: pointer;
}

.ga-fab-enter-active,
.ga-fab-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}
.ga-fab-enter-from,
.ga-fab-leave-to {
  opacity: 0;
  transform: scale(0.86);
}
.ga-panel-enter-active,
.ga-panel-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
  transform-origin: bottom right;
}
.ga-panel-enter-from,
.ga-panel-leave-to {
  opacity: 0;
  transform: translateY(10px) scale(0.97);
}

@media (max-width: 620px) {
  .ga-fab {
    right: 16px;
    bottom: 16px;
  }
  .ga-panel {
    right: 8px;
    bottom: 8px;
    width: calc(100vw - 16px) !important;
    height: calc(100vh - 16px) !important;
    border-radius: 14px;
  }
  .ga-resizer {
    display: none;
  }
}
</style>
