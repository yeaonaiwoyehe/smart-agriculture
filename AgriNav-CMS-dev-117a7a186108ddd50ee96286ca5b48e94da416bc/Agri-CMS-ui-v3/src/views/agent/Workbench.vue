<template>
  <div class="page">
    <PageHeader
      title="Agent 工作台"
      desc="智能体对话与任务执行"
    >
      <template #actions>
        <el-button :icon="Refresh" @click="reload">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="newSession">新建会话</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="!canUseWorkbench" type="warning" :closable="false" show-icon class="mt-3"
      title="当前账号没有可用的 CMS 角色权限"
      description="Agent 工作台仅对管理员、片区负责人、财务人员开放；请确认账号角色配置后重新登录。" />
    <el-alert v-else type="info" :closable="false" show-icon class="mt-3"
      title="Agent / 工具配置来自前端内置注册表"
      description="当前展示 5 个管理端智能体与 10 个业务工具，可直接对话；在线新增、编辑、启停与统计待后端配置接口开放。" />

    <div v-if="canUseWorkbench" class="grid cols-4">
      <StatCard label="Agent 配置" :value="agents.length" unit="个" icon="Cpu" foot="前端内置注册表，共 5 个智能体" />
    </div>

    <div v-if="canUseWorkbench" class="workbench mt-3">
      <aside class="card agent-rail">
        <div class="rail-title">智能体</div>
        <div
          v-for="a in agents"
          :key="a.id"
          class="rail-item"
          :class="{ active: a.id === activeId }"
          @click="activeId = a.id"
        >
          <div class="agent-avatar" style="width: 31px; height: 31px">{{ a.id.replace('MA-', 'M') }}</div>
          <div style="min-width: 0">
            <div class="rail-name">{{ a.name }}</div>
            <div class="rail-meta">{{ a.id }} · {{ a.type }}</div>
          </div>
          <span class="rail-dot" :class="{ gray: a.status !== '运行中' }" />
        </div>
        <div class="rail-foot">
          <div class="hint-line">
            <el-icon :size="12"><Lock /></el-icon>
            <span>Agent 调用业务工具时携带当前用户令牌，后端二次鉴权。</span>
          </div>
        </div>
      </aside>

      <section class="card chat-card">
        <div class="chat-card-head">
          <div class="agent-avatar">{{ activeId.replace('MA-', 'M') }}</div>
          <div>
            <div style="font-size: 14px; font-weight: 700">{{ active?.name }}</div>
            <div class="hint" style="font-size: 10.5px">{{ active?.desc }}</div>
          </div>
          <div style="margin-left: auto; display: flex; align-items: center; gap: 6px">
            <span class="tag green">{{ active?.status }}</span>
            <span class="tag no-dot gray mono">{{ active?.model }}</span>
            <el-popover placement="bottom-end" :width="330" trigger="click" @show="loadSessions(true)">
              <template #reference>
                <button class="icon-btn" :title="history.total ? `历史会话（${history.total}）` : '历史会话'">
                  <el-icon><Clock /></el-icon>
                </button>
              </template>
              <div class="hist-panel">
                <div class="hist-head">历史会话</div>
                <div v-if="history.loading" class="hint hist-empty">加载中…</div>
                <div v-else-if="history.error" class="hint hist-empty" style="color: #a33a2c">
                  {{ history.error }}
                  <el-button link size="small" @click="loadSessions(true)">重试</el-button>
                </div>
                <div v-else-if="!history.rows.length" class="hint hist-empty">暂无历史会话</div>
                <template v-else>
                  <div class="hist-list">
                    <div v-for="s in history.rows" :key="s.id" class="hist-row" @click="openSession(s)">
                      <div class="hist-title">{{ s.title || '未命名会话' }}</div>
                      <div class="hist-meta">
                        {{ s.messageCount === null || s.messageCount === undefined ? '—' : s.messageCount }} 条 ·
                        {{ (s.lastMessageTime || s.createTime || '').slice(5, 16) }}
                      </div>
                    </div>
                  </div>
                  <div v-if="history.rows.length < history.total" class="hist-more" @click="loadMore">
                    加载更多（{{ history.rows.length }}/{{ history.total }}）
                  </div>
                </template>
              </div>
            </el-popover>
            <el-tooltip content="清空当前会话"><button class="icon-btn" @click="resetChat"><el-icon><Delete /></el-icon></button></el-tooltip>
          </div>
        </div>
        <div class="chat-card-body">
          <AgentChat
            ref="chatRef"
            :key="activeId"
            :agent-id="activeId"
            :capabilities="activeCaps"
            :show-quick-asks="false"
            @conversation-change="onConversationChange"
          />
        </div>
      </section>

      <aside class="card context-rail">
        <div class="rail-title">运行上下文</div>
        <div class="ctx-block">
          <div class="ctx-label">当前身份</div>
          <div class="ctx-value">{{ store.roleMeta.name }} · {{ store.roleMeta.user }}</div>
          <div class="ctx-sub">数据范围：{{ store.roleMeta.scope }}</div>
        </div>
        <div class="ctx-block">
          <div class="ctx-label">可调用工具（{{ activeTools.length }}）</div>
          <div class="tool-chips">
            <span v-for="t in activeTools" :key="t.id" class="tool-chip" :title="t.endpoint">{{ t.name }}</span>
          </div>
        </div>
        <div class="ctx-block">
          <div class="ctx-label">安全约束</div>
          <ul class="safe-list">
            <li>不直接修改正式业务数据</li>
            <li>派单 / 复核 / 结算需人工确认</li>
            <li>面积、金额、时长来自业务库</li>
            <li>回答可追溯至业务记录或制度条款</li>
          </ul>
        </div>
        <div class="ctx-block" style="flex: 1; min-height: 0; display: flex; flex-direction: column">
          <div class="ctx-label">会话历史{{ historyEnabled && history.total ? `（${history.total}）` : '' }}</div>
          <div v-if="!historyEnabled" class="hint" style="font-size: 11px; padding: 8px 0">
            会话历史需后端确认会话归属鉴权后开启（VITE_APP_AGENT_HISTORY_ENABLED），当前不发起请求。
          </div>
          <template v-else>
            <div v-if="history.loading" class="hint" style="font-size: 11px; padding: 8px 0">加载中…</div>
            <div v-else-if="history.error" class="hint" style="font-size: 11px; padding: 8px 0; color: #a33a2c">
              {{ history.error }}
              <el-button link size="small" @click="loadSessions(true)">重试</el-button>
            </div>
            <div v-else-if="!history.rows.length" class="hint" style="font-size: 11px; padding: 8px 0">暂无历史会话</div>
            <template v-else>
              <div
                v-for="s in history.rows"
                :key="s.id"
                class="session-row"
                :class="{ active: s.id === activeSessionId, loading: s.id === sessionLoadingId }"
                @click="openSession(s)"
              >
                <div class="session-title">{{ s.title }}</div>
                <div class="session-meta">
                  {{ s.side || '—' }} · {{ s.messageCount === null ? '—' : s.messageCount }} 条 ·
                  {{ (s.lastMessageTime || s.createTime || '').slice(5, 16) }}
                </div>
              </div>
              <div v-if="history.rows.length < history.total" class="load-more" @click="loadMore">
                加载更多（{{ history.rows.length }}/{{ history.total }}）
              </div>
            </template>
          </template>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Plus, Refresh, Delete, Clock } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useAppStore } from '@/stores/app'
import { getAgents, getTools, listAgentConversations, getAgentConversation, classifyApiError } from '@/services/api'
import { isAdminRole, isSuperAdmin, isTeamLeader, isFinance } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import AgentChat from '@/components/AgentChat.vue'

const store = useAppStore()

// S14.53C-7B（FE-3）：PRD 仅 admin / team_leader / finance 三类 CMS 角色可进入工作台；
// 未知角色与角色未加载 fail-closed。页面可达权限与 Agent 工具权限分别判断：
// 此处只控制页面初始化请求与历史会话入口，每个业务工具的权限仍由引擎 ensureToolAllowed 逐次拦截
// （TL 可用 T01/T08/T09/T10、finance 可用 T08/T10，不受本门禁影响）。
const canUseWorkbench = computed(() => isSuperAdmin() || isAdminRole() || isTeamLeader() || isFinance())
const agents = ref([])
const tools = ref([])
const activeId = ref('MA-01')
const chatRef = ref(null)

// 会话历史：后端归属鉴权已确认（/agent/conversation/list 对非管理员只返回本人会话，
// 实测 finance 返回 0 条、admin 返回全部），因此默认开启；写 false 可显式关闭。
const historyEnabled = String(
  import.meta.env.VITE_APP_AGENT_HISTORY_ENABLED ?? 'true'
).toLowerCase() !== 'false'
const history = reactive({ rows: [], total: 0, loading: false, error: '', pageNum: 1, pageSize: 10 })
const activeSessionId = ref(null)
const sessionLoadingId = ref('')

// 每个 Agent 在欢迎态展示的「我能做什么」，替掉大段自我限制的说明
const AGENT_CAPS = {
  'MA-01': [
    { title: '列可接单需求', desc: '按片区、机型、时限筛出可派任务' },
    { title: '给派单依据', desc: '说明推荐哪个地块、为什么，派单仍需人工确认' },
    { title: '查作业单状态', desc: '已派 / 已认领 / 进行中 / 已完成逐单可查' }
  ],
  'MA-02': [
    { title: '异常定位', desc: '按作业单回放轨迹，指出越界、停滞、面积争议' },
    { title: '成因分析', desc: '区分数据事实与可能原因，标注推测' },
    { title: '核查线索', desc: '给出点位、时间、时长等可追溯证据' }
  ],
  'MA-03': [
    { title: '制度问答', desc: '按知识库条款作答，标注资料日期' },
    { title: '口径解释', desc: '说明面积、结算、补贴的算法与适用范围' },
    { title: '时效提醒', desc: '政策类回答提示以当地最新文件为准' }
  ],
  'MA-04': [
    { title: '作业指标', desc: '完成率、有效轨迹、超期作业等汇总' },
    { title: '面积核算', desc: '按 ST_Area 口径统计亩数并说明来源' },
    { title: '口径可复核', desc: '每个数字标明取自哪个接口与筛选条件' }
  ],
  'MA-05': [
    { title: '运营总览', desc: '待作业地块、进行中作业、异常待处理' },
    { title: '结算待办', desc: '待确认结算与复核申请汇总' },
    { title: '处置建议', desc: '按紧急程度给出优先级，写操作人工确认' }
  ]
}
const activeCaps = computed(() => AGENT_CAPS[activeId.value] || [])
const active = computed(() => agents.value.find((a) => a.id === activeId.value))
const activeTools = computed(() => tools.value.filter((t) => active.value?.tools.includes(t.id)))

async function loadSessions(reset = true) {
  if (!historyEnabled) return
  if (reset) {
    history.pageNum = 1
    history.rows = []
  }
  history.loading = true
  history.error = ''
  try {
    const res = await listAgentConversations({ pageNum: history.pageNum, pageSize: history.pageSize, side: 'ma' })
    history.rows = reset ? res.rows : [...history.rows, ...res.rows]
    history.total = res.total
  } catch (err) {
    history.error = classifyApiError(err).message || '会话列表加载失败'
    if (reset) history.rows = []
  } finally {
    history.loading = false
  }
}

function loadMore() {
  if (history.loading || history.rows.length >= history.total) return
  history.pageNum += 1
  loadSessions(false)
}

async function load() {
  if (!canUseWorkbench.value) return
  const [a, t] = await Promise.all([getAgents(), getTools()])
  agents.value = a
  tools.value = t
  await loadSessions(true)
}
onMounted(load)

function reload() {
  load()
  if (!historyEnabled) ElMessage.info('会话历史默认关闭，未发起会话请求')
}
function newSession() {
  chatRef.value?.newSession()
  activeSessionId.value = null
  ElMessage.success('已开始新会话，上一会话记录保留在历史列表中')
}
function resetChat() {
  newSession()
}
async function openSession(s) {
  if (!canUseWorkbench.value || !s?.id) return
  sessionLoadingId.value = s.id
  try {
    const res = await getAgentConversation(s.id)
    if (!res.conversation) throw new Error('会话不存在或已被清理')
    activeSessionId.value = res.conversation.id
    chatRef.value?.loadConversation({ id: res.conversation.id, messages: res.messages })
    if (!res.messages.length) ElMessage.info('该会话暂无消息记录')
  } catch (err) {
    ElMessage.error(classifyApiError(err).message || '会话详情加载失败')
  } finally {
    sessionLoadingId.value = ''
  }
}
// AgentChat 在拿到/清空 conversationId 时通知父组件，用于高亮与刷新列表
function onConversationChange(id) {
  activeSessionId.value = id || null
  if (id && historyEnabled) loadSessions(true)
}
</script>

<style scoped>
.workbench {
  display: grid;
  grid-template-columns: 244px minmax(0, 1fr) 292px;
  gap: 14px;
  height: 636px;
  min-height: 0;
}
.agent-rail,
.context-rail {
  padding: 12px;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}
.rail-title {
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.6px;
  color: var(--text-3);
  padding: 2px 4px 8px;
}
.rail-item {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 8px;
  border-radius: 9px;
  cursor: pointer;
  margin-bottom: 3px;
  border: 1px solid transparent;
}
.rail-item:hover {
  background: var(--surface-2);
}
.rail-item.active {
  background: var(--brand-50);
  border-color: #cbe9d8;
}
.rail-name {
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rail-meta {
  font-size: 9.5px;
  color: var(--text-3);
  white-space: nowrap;
}
.rail-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #1fae6b;
  margin-left: auto;
  flex: none;
}
.rail-dot.gray {
  background: #a8b4ae;
}
.rail-foot {
  margin-top: auto;
  padding-top: 10px;
}
.chat-card {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}
.chat-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 15px;
  border-bottom: 1px solid var(--border);
  background: linear-gradient(180deg, #f7fcf9, #fff);
  flex: none;
}
.chat-card-body {
  flex: 1;
  min-height: 0;
  display: flex;
  padding: 10px 14px 12px;
}
.ctx-block {
  padding: 10px 4px;
  border-bottom: 1px dashed var(--border);
}
.ctx-block:last-child {
  border-bottom: none;
}
.ctx-label {
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.4px;
  color: var(--text-3);
  margin-bottom: 6px;
}
.ctx-value {
  font-size: 12px;
  font-weight: 600;
}
.ctx-sub {
  font-size: 10.5px;
  color: var(--text-3);
  margin-top: 2px;
}
.tool-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.tool-chip {
  font-size: 10px;
  padding: 2px 7px;
  border-radius: 5px;
  background: var(--surface-3);
  color: var(--text-2);
  font-family: var(--font-mono);
}
.safe-list {
  margin: 0;
  padding-left: 15px;
  font-size: 10.5px;
  color: var(--text-2);
  line-height: 1.7;
}
.session-row {
  padding: 7px 5px;
  border-radius: 6px;
  cursor: pointer;
  margin-bottom: 2px;
}
.session-row:hover {
  background: var(--surface-2);
}
.session-row.active {
  background: var(--brand-50);
  border-left: 2px solid var(--brand-500, #1fae6b);
}
.session-row.loading {
  opacity: 0.55;
  pointer-events: none;
}
.load-more {
  margin-top: 6px;
  padding: 5px 0;
  text-align: center;
  font-size: 10.5px;
  color: var(--brand-600);
  cursor: pointer;
  border-top: 1px dashed var(--border);
}
.load-more:hover {
  text-decoration: underline;
}
.session-title {
  font-size: 11.5px;
  font-weight: 550;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.session-meta {
  font-size: 9.5px;
  color: var(--text-3);
  margin-top: 1px;
}
</style>
