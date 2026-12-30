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
        ref="panelRef"
        class="ga-panel"
        :class="{ 'ga-max': maximized }"
        :style="panelStyle"
        role="dialog"
        aria-label="农机智能助手"
      >
        <header class="ga-head" :class="{ 'ga-head-drag': !maximized }" @mousedown="startDrag">
          <div class="ga-head-icon">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M11 20C11 13 14 9 21 9c0 6-4 9-10 9M11 17C11 10 8 7 2 7c0 6 3 9 9 9" />
              <path fill="currentColor" stroke="none" d="M15 0q.8 4.1 5 5-4.2.9-5 5-.8-4.1-5-5 4.2-.9 5-5" />
            </svg>
          </div>
          <div class="ga-head-text">
            <div class="ga-title"><span>田野通</span>农机智能助手</div>
          </div>
          <div class="ga-head-actions">
            <el-popover v-if="!showRail" ref="historyPopover" placement="bottom-end" :width="300" trigger="click" @show="loadSessions(true)">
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
                        {{ fmtTime(s.lastMessageTime || s.createTime) }}
                      </div>
                    </div>
                  </div>
                  <div v-if="sessions.rows.length < sessions.total" class="ga-hist-more" @click="loadMore">
                    加载更多（{{ sessions.rows.length }}/{{ sessions.total }}）
                  </div>
                </template>
              </div>
            </el-popover>
            <el-dropdown trigger="click" @command="applyPreset">
              <button title="窗口大小" aria-label="窗口大小">
                <el-icon :size="15"><Rank /></el-icon>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="compact">紧凑 420×600</el-dropdown-item>
                  <el-dropdown-item command="normal">标准 600×740</el-dropdown-item>
                  <el-dropdown-item command="wide">宽屏 980×820</el-dropdown-item>
                  <el-dropdown-item command="full">最大化</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <button v-if="!showRail" title="新建对话" aria-label="新建对话" :disabled="chatRef?.loading" @click="newChat">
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

        <div class="ga-body">
          <!-- 左侧会话栏：窗口够宽（或放大）时出现，窄窗口用头部的历史按钮 -->
          <aside v-if="showRail" class="ga-rail">
            <button class="ga-rail-new" :disabled="chatRef?.loading" @click="newChat">
              <el-icon :size="16"><Plus /></el-icon>
              新建对话
            </button>
            <div class="ga-rail-title">历史会话
              <button title="刷新历史会话" aria-label="刷新历史会话" :disabled="sessions.loading" @click="loadSessions(true)">
                <el-icon :size="14" :class="{ 'is-loading': sessions.loading }"><Refresh /></el-icon>
              </button>
            </div>
            <div class="ga-rail-list">
              <div v-if="sessions.loading" class="ga-rail-empty">加载中…</div>
              <div v-else-if="sessions.error" class="ga-rail-empty">{{ sessions.error }}</div>
              <div v-else-if="!sessions.rows.length" class="ga-rail-empty">暂无历史会话</div>
              <template v-else>
                <div
                  v-for="s in sessions.rows"
                  :key="s.id"
                  class="ga-rail-item"
                  :class="{ active: String(s.id) === String(activeSessionId) }"
                >
                  <button class="ga-rail-item-main" :title="s.title" @click="openSession(s)">
                    <el-icon :size="15"><ChatLineRound /></el-icon>
                    <span class="ga-rail-t">{{ s.title || '未命名会话' }}</span>
                    <span class="ga-rail-m">
                      {{ s.messageCount === null || s.messageCount === undefined ? '—' : s.messageCount }} 条 ·
                      {{ fmtTime(s.lastMessageTime || s.createTime) }}
                    </span>
                  </button>
                  <div class="ga-rail-ops">
                    <button title="重命名" @click.stop="renameSession(s)">
                      <el-icon :size="12"><EditPen /></el-icon>
                    </button>
                    <button title="删除" @click.stop="deleteSession(s)">
                      <el-icon :size="12"><Delete /></el-icon>
                    </button>
                  </div>
                </div>
              </template>
            </div>
            <div v-if="sessions.rows.length && sessions.rows.length < sessions.total" class="ga-rail-more" @click="loadMore">
              加载更多（{{ sessions.rows.length }}/{{ sessions.total }}）
            </div>
          </aside>

          <div class="ga-chat">
            <AgentChat
              ref="chatRef"
              :key="agentId"
              :agent-id="agentId"
              :page-context="pageContext"
              compact
              assistant-mode
              @conversation-change="onConversationChange"
              @answered="onAnswered"
            />
          </div>
        </div>

        <!-- 右下角拖拽缩放 -->
        <!-- 缩放手柄：右下角 + 右边缘 + 下边缘，热区更大更好点 -->
        <div class="ga-edge-right" @mousedown.prevent="startResize($event, 'x')" />
        <div class="ga-edge-bottom" @mousedown.prevent="startResize($event, 'y')" />
        <div class="ga-resizer" title="拖拽调整窗口大小" @mousedown.prevent="startResize($event, 'both')" />
      </section>
    </transition>
  </teleport>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useRoute } from 'vue-router'
import { ChatLineRound, Clock, Close, CopyDocument, Delete, EditPen, FullScreen, Minus, Plus, Rank, Refresh } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAppStore } from '@/stores/app'
import AgentChat from '@/components/AgentChat.vue'
import { classifyApiError, getAgentConversation, listAgentConversations, removeAgentConversation, renameAgentConversation } from '@/services/api'

const store = useAppStore()
const route = useRoute()
const { assistantOpen: open } = storeToRefs(store)
const agentId = ref(store.assistantAgent)
const chatRef = ref(null)
const panelRef = ref(null)

const historyPopover = ref(null)

const pageContext = computed(() => ({
  key: route.meta?.menuKey || '',
  title: route.meta?.title || '管理平台',
  path: route.path,
  queryId: route.query?.id || ''
}))

/* ---------------- 几何状态：位置可拖动、大小可缩放、均可记忆 ---------------- */
const GEOM_KEY = 'ga-panel-geom'
const MIN_W = 340
const MIN_H = 420
const MARGIN = 12

const size = reactive({ w: 400, h: 580 })
// pos 为 null 表示未拖动过，默认贴右下角（随窗口响应）
const pos = reactive({ x: null, y: null })
const maximized = ref(false)
const viewport = reactive({ w: 1440, h: 900 })

try {
  const saved = JSON.parse(localStorage.getItem(GEOM_KEY) || 'null')
  if (saved) {
    if (saved.w >= MIN_W && saved.h >= MIN_H) {
      size.w = saved.w
      size.h = saved.h
    }
    if (typeof saved.x === 'number' && typeof saved.y === 'number') {
      pos.x = saved.x
      pos.y = saved.y
    }
  }
} catch (e) {
  /* 本地存储损坏时忽略 */
}

function syncViewport() {
  viewport.w = window.innerWidth
  viewport.h = window.innerHeight
}
syncViewport()

function clamp(v, min, max) {
  return Math.min(Math.max(v, min), Math.max(min, max))
}

// 窗口够宽时展示左侧会话栏；窄窗口仍用头部的历史按钮
const panelWidth = computed(() => Math.min(size.w, viewport.w - MARGIN * 2))
const panelHeight = computed(() => Math.min(size.h, viewport.h - MARGIN * 2))
const showRail = computed(() => panelWidth.value >= 760)
const activeSessionId = ref(null)

/** AgentChat 建会话/切会话时回传，用于高亮左侧列表 */
function onConversationChange(id) {
  activeSessionId.value = id ? String(id) : null
}

const panelStyle = computed(() => {
  const width = panelWidth.value
  const height = panelHeight.value
  const x = clamp(pos.x ?? Math.max(MARGIN, viewport.w - width - 26), 0, viewport.w - width)
  const y = clamp(pos.y ?? Math.max(MARGIN, viewport.h - height - 26), 0, viewport.h - height)
  return { left: x + 'px', top: y + 'px', width: width + 'px', height: height + 'px' }
})

function persistGeom() {
  try {
    localStorage.setItem(GEOM_KEY, JSON.stringify({ w: size.w, h: size.h, x: pos.x, y: pos.y }))
  } catch (e) {
    /* 忽略写入失败 */
  }
}

/** 拖动标题栏移动面板（点按钮不触发） */
function startDrag(e) {
  if (e.button !== 0) return
  if (e.target.closest('button') || e.target.closest('.el-popover')) return
  const rect = panelRef.value?.getBoundingClientRect()
  if (!rect) return
  pos.x = rect.left
  pos.y = rect.top
  const sx = e.clientX
  const sy = e.clientY
  const ox = rect.left
  const oy = rect.top
  const onMove = (ev) => {
    pos.x = clamp(ox + (ev.clientX - sx), 0, viewport.w - panelWidth.value)
    pos.y = clamp(oy + (ev.clientY - sy), 0, viewport.h - panelHeight.value)
  }
  const onUp = () => {
    window.removeEventListener('mousemove', onMove)
    window.removeEventListener('mouseup', onUp)
    persistGeom()
  }
  window.addEventListener('mousemove', onMove)
  window.addEventListener('mouseup', onUp)
}

/** 右下角拖拽缩放 */
/**
 * 拖拽缩放。
 *
 * @param {MouseEvent} e
 * @param {'x'|'y'|'both'} mode 只改宽 / 只改高 / 同时改
 */
function startResize(e, mode = 'both') {
  if (e.button !== 0) return
  const rect = panelRef.value?.getBoundingClientRect()
  if (rect) {
    pos.x = rect.left
    pos.y = rect.top
  }
  const sx = e.clientX
  const sy = e.clientY
  const w0 = panelWidth.value
  const h0 = panelHeight.value
  const onMove = (ev) => {
    if (mode !== 'y') {
      const maxW = viewport.w - (pos.x ?? 0) - MARGIN
      size.w = clamp(w0 + (ev.clientX - sx), MIN_W, maxW)
    }
    if (mode !== 'x') {
      const maxH = viewport.h - (pos.y ?? 0) - MARGIN
      size.h = clamp(h0 + (ev.clientY - sy), MIN_H, maxH)
    }
  }
  const onUp = () => {
    window.removeEventListener('mousemove', onMove)
    window.removeEventListener('mouseup', onUp)
    persistGeom()
  }
  window.addEventListener('mousemove', onMove)
  window.addEventListener('mouseup', onUp)
}

// 放大前的尺寸/位置，「还原」时恢复
let beforeMax = null

/**
 * 放大：面板设为 94vw × 90vh 并居中。
 * 放大后仍可拖动标题栏移动、拖右下角缩放；「还原」回到原尺寸。
 */
function toggleMaximize() {
  if (!maximized.value) {
    beforeMax = { w: size.w, h: size.h, x: pos.x, y: pos.y }
    const w = Math.round(viewport.w * 0.94)
    const h = Math.round(viewport.h * 0.9)
    size.w = w
    size.h = h
    pos.x = Math.round((viewport.w - w) / 2)
    pos.y = Math.round((viewport.h - h) / 2)
    maximized.value = true
  } else {
    if (beforeMax) {
      size.w = beforeMax.w
      size.h = beforeMax.h
      pos.x = beforeMax.x
      pos.y = beforeMax.y
    }
    maximized.value = false
  }
  persistGeom()
}

/** 预设尺寸：拖拽不好点时用菜单一键设定，并保证面板不超出可视区 */
function applyPreset(cmd) {
  const presets = {
    compact: { w: 420, h: 600 },
    normal: { w: 600, h: 740 },
    wide: { w: 980, h: 820 },
    full: { w: Math.round(viewport.w * 0.94), h: Math.round(viewport.h * 0.9) }
  }
  const target = presets[cmd]
  if (!target) return
  size.w = Math.min(target.w, viewport.w - MARGIN * 2)
  size.h = Math.min(target.h, viewport.h - MARGIN * 2)
  // 若当前贴着右下角，重新贴边；否则夹回可视区
  if (pos.x == null && pos.y == null) {
    pos.x = Math.max(MARGIN, viewport.w - size.w - 26)
    pos.y = Math.max(MARGIN, viewport.h - size.h - 26)
  } else {
    pos.x = clamp(pos.x ?? 0, 0, Math.max(0, viewport.w - size.w))
    pos.y = clamp(pos.y ?? 0, 0, Math.max(0, viewport.h - size.h))
  }
  maximized.value = cmd === 'full'
  persistGeom()
}

function onWindowResize() {
  syncViewport()
}

/* ---------------- 历史会话 ---------------- */
const sessions = reactive({ rows: [], total: 0, loading: false, error: '', pageNum: 1, pageSize: 10 })

async function loadSessions(reset = true, quiet = false) {
  if (reset) {
    sessions.pageNum = 1
  }
  // 静默刷新（问答结束后的自动刷新）不清空现有列表、不切到 loading 态，
  // 否则左侧历史会话会先闪成“加载中…”再回来，整个面板看起来像闪一下
  if (!quiet) {
    if (reset) sessions.rows = []
    sessions.loading = true
    sessions.error = ''
  }
  try {
    const res = await listAgentConversations({ pageNum: sessions.pageNum, pageSize: sessions.pageSize, side: 'ma' })
    const rows = reset ? res.rows : [...sessions.rows, ...res.rows]
    // 兜底：按最近消息时间倒序，保证最新会话在最上方
    rows.sort((a, b) => String(b.lastMessageTime || b.createTime || '').localeCompare(String(a.lastMessageTime || a.createTime || '')))
    sessions.rows = rows
    sessions.total = res.total
    sessions.error = ''
  } catch (err) {
    if (!quiet) {
      sessions.error = classifyApiError(err).message || '会话列表加载失败'
      if (reset) sessions.rows = []
    }
  } finally {
    if (!quiet) sessions.loading = false
  }
}

function loadMore() {
  sessions.pageNum += 1
  loadSessions(false)
}

async function openSession(s) {
  if (chatRef.value?.loading) return ElMessage.info('请等待当前回答完成后再切换会话')
  historyPopover.value?.hide()
  try {
    const detail = await getAgentConversation(s.id)
    chatRef.value?.loadConversation({
      id: String(detail.conversation?.id ?? s.id),
      messages: detail.messages || []
    })
    activeSessionId.value = String(detail.conversation?.id ?? s.id)
  } catch (err) {
    ElMessage.error(classifyApiError(err).message || '会话载入失败')
  }
}

/**
 * 会话时间格式化。
 *
 * 时间的 UTC → 本地转换已在请求层统一完成（utils/request.js 的 normalizeUtcTimes），
 * 这里只做展示裁剪，不能再补 Z，否则会二次偏移 8 小时。
 * "2026-12-09 20:50:43" → "12-09 20:50"
 */
function fmtTime(value) {
  if (!value) return ''
  const text = String(value).trim().replace('T', ' ')
  if (!text) return ''
  return text.length >= 16 ? text.slice(5, 16) : text
}
/* -------- 重命名 / 删除 -------- */
async function renameSession(s) {
  try {
    const { value } = await ElMessageBox.prompt('给这个会话起个名字', '重命名会话', {
      inputValue: s.title || '',
      inputValidator: (v) => (v && v.trim() ? true : '标题不能为空'),
      confirmButtonText: '保存',
      cancelButtonText: '取消'
    })
    await renameAgentConversation(s.id, value.trim())
    ElMessage.success('已重命名')
    await loadSessions(true)
  } catch (e) {
    /* 用户取消 */
  }
}

async function deleteSession(s) {
  try {
    await ElMessageBox.confirm(
      `确定删除会话「${s.title || '未命名会话'}」及其全部消息？删除后不可恢复。`,
      '删除会话',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
    await removeAgentConversation(s.id)
    ElMessage.success('已删除')
    if (String(s.id) === String(activeSessionId.value)) {
      chatRef.value?.newSession()
    }
    await loadSessions(true)
  } catch (e) {
    /* 用户取消 */
  }
}

/* -------- 实时刷新：每轮问答结束后同步左侧列表 -------- */
let refreshTimer = null
function scheduleRefresh() {
  if (refreshTimer) clearTimeout(refreshTimer)
  refreshTimer = setTimeout(() => {
    if (open.value && showRail.value) loadSessions(true, true)
    // 后端消息计数是异步写入，稍后再补一次，避免刚好读到旧值
    setTimeout(() => {
      if (open.value && showRail.value) loadSessions(true, true)
    }, 1200)
  }, 400)
}
function onAnswered(id) {
  if (id) activeSessionId.value = String(id)
  scheduleRefresh()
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
  chatRef.value?.newSession()
  agentId.value = 'MA-05'
}

function onKeydown(e) {
  if (e.key === 'Escape' && open.value) open.value = false
}

// 面板打开且会话栏可见时拉一次列表（放在 sessions 定义之后，避免 TDZ）
watch(open, (v) => {
  if (v && showRail.value) loadSessions(true)
})
watch(showRail, (v) => {
  if (v && open.value) loadSessions(true)
})

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('resize', onWindowResize)
})
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('resize', onWindowResize)
})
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
  container-type: inline-size;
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
  display: flex;
  flex-direction: column;
  background: #f7faf8;
  border: 1px solid var(--border);
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 24px 60px rgba(18, 52, 36, 0.24), 0 6px 18px rgba(18, 52, 36, 0.12);
  container-type: inline-size;
  z-index: 1600;
}
.ga-panel.ga-max {
  border-radius: 12px;
}

.ga-head {
  flex: none;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 14px 20px;
  color: white;
  background: linear-gradient(115deg, #0b402f, #116348 70%, #0d553f);
}
.ga-head-drag { cursor: move; user-select: none; }
.ga-head-icon {
  width: 34px;
  height: 34px;
  border-radius: 11px;
  display: grid;
  place-items: center;
  background: #d6f8a2;
  color: #0a563a;
}
.ga-head-icon svg {
  width: 24px;
  height: 24px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.ga-title { font-size: 15px; font-weight: 600; display: flex; align-items: center; gap: 13px; white-space: nowrap; }
.ga-title span { font-size: 17px; line-height: 1; padding-right: 13px; border-right: 1px solid #ffffff52; font-weight: 700; }
.ga-head-actions { margin-left: auto; display: flex; align-items: center; gap: 5px; }
.ga-head-actions button, .ga-rail button {
  display: grid;
  place-items: center;
  border: 0;
  padding: 0;
  background: transparent;
  cursor: pointer;
  color: inherit;
  font: inherit;
  border-radius: 8px;
}
.ga-head-actions button { width: 32px; height: 32px; color: #e3f5ed; }
.ga-head-actions button:hover { background: #ffffff24; }
.ga-head-actions button:disabled, .ga-rail button:disabled { opacity: .6; cursor: wait; }
.ga-body { flex: 1; min-height: 0; display: flex; }
.ga-rail {
  width: clamp(212px, 20cqw, 254px);
  flex: none;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-right: 1px solid #e1ebe5;
  padding: 20px 10px 12px;
}
.ga-rail .ga-rail-new {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 7px;
  min-height: 40px;
  margin: 0 6px;
  border-radius: 11px;
  background: #116b49;
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  box-shadow: 0 3px 8px #17533914;
}
.ga-rail .ga-rail-new:hover { background: #0a8054; }
.ga-rail-title {
  margin: 18px 8px 6px;
  font-size: 12px;
  color: #60766b;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.ga-rail-title button, .ga-rail-ops button { width: 24px; height: 24px; }
.ga-rail-title button:hover, .ga-rail-ops button:hover { background: #d7efe1; color: #0e714b; }
.ga-rail-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: #dce6e0 transparent;
}
.ga-rail-item {
  display: flex;
  align-items: center;
  padding: 0 6px 0 10px;
  border-radius: 10px;
  margin: 2px 0;
  color: #31483c;
}
.ga-rail-item .ga-rail-item-main {
  flex: 1;
  min-width: 0;
  padding-block: 11px;
  grid-template-columns: 16px minmax(0, 1fr);
  gap: 4px 9px;
  justify-items: start;
  text-align: left;
}
.ga-rail-item-main .el-icon { color: #769887; }
.ga-rail-t { font-size: 13px; width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ga-rail-m { grid-column: 2; font-size: 11px; color: #71867b; white-space: nowrap; }
.ga-rail-ops { display: none; color: #648273; }
.ga-rail-item:hover .ga-rail-ops, .ga-rail-item:focus-within .ga-rail-ops { display: flex; }
.ga-rail-item:hover { background: #f3f8f5; }
.ga-rail-item.active { background: #e4f5eb; color: #0c6847; }
.ga-rail-empty { padding: 14px 8px; font-size: 12px; color: #70877b; }
.ga-rail-more {
  margin-top: 8px;
  padding: 12px 0 2px;
  border-top: 1px solid #e6eee9;
  text-align: center;
  font-size: 12px;
  color: #116849;
  cursor: pointer;
}
.ga-chat { flex: 1; min-width: 0; min-height: 0; }
@container (max-width: 560px) {
  .ga-head { padding: 11px 12px; gap: 8px; }
  .ga-title { font-size: 14px; }
  .ga-title span { display: none; }
  .ga-head-actions { gap: 0; }
  .ga-head-actions button { width: 28px; height: 30px; }
  .ga-head-icon { width: 29px; height: 29px; border-radius: 9px; }
  .ga-head-icon svg { width: 21px; height: 21px; }
}
@container (max-width: 324px) {
  .ga-head-icon { display: none; }
}
/* 右下角缩放手柄 */
/* 右下角缩放手柄：加大热区并做明显斜纹提示 */
.ga-resizer {
  position: absolute;
  right: 0;
  bottom: 0;
  width: 26px;
  height: 26px;
  cursor: nwse-resize;
  z-index: 10;
  touch-action: none;
}
.ga-resizer::before,
.ga-resizer::after {
  content: '';
  position: absolute;
  background: rgba(31, 174, 107, 0.75);
  border-radius: 1px;
}
.ga-resizer::before {
  right: 4px;
  bottom: 5px;
  width: 14px;
  height: 2px;
  transform: rotate(-45deg);
}
.ga-resizer::after {
  right: 5px;
  bottom: 11px;
  width: 8px;
  height: 2px;
  transform: rotate(-45deg);
}
/* 右边缘 / 下边缘也能拖，热区更大 */
.ga-edge-right,
.ga-edge-bottom {
  position: absolute;
  z-index: 9;
  touch-action: none;
}
.ga-edge-right {
  top: 44px;
  right: 0;
  width: 6px;
  bottom: 26px;
  cursor: ew-resize;
}
.ga-edge-bottom {
  left: 12px;
  right: 26px;
  bottom: 0;
  height: 6px;
  cursor: ns-resize;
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
    left: 8px !important;
    top: 8px !important;
    width: calc(100vw - 16px) !important;
    height: calc(100vh - 16px) !important;
    border-radius: 14px;
  }
  .ga-resizer {
    display: none;
  }
}
</style>
