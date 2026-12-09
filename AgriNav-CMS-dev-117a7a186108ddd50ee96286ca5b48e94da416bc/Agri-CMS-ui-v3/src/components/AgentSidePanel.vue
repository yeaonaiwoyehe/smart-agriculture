<template>
  <div class="card agent-side" :style="{ height: height + 'px' }">
    <div class="agent-side-head">
      <div class="agent-avatar" style="width: 32px; height: 32px">{{ agentId.replace('MA-', 'M') }}</div>
      <div style="min-width: 0">
        <div style="font-size: 13px; font-weight: 650">{{ title }}</div>
        <div class="hint" style="font-size: 10.5px">{{ desc }}</div>
      </div>
      <el-popover placement="bottom-end" :width="330" trigger="click" @show="loadSessions(true)">
        <template #reference>
          <button class="hist-btn" :title="sessions.total ? `历史会话（${sessions.total}）` : '历史会话'">
            <el-icon><Clock /></el-icon>
            <span v-if="sessions.total" class="hist-count">{{ sessions.total }}</span>
          </button>
        </template>
        <div class="hist-panel">
          <div class="hist-head">历史会话</div>
          <div v-if="sessions.loading" class="hint hist-empty">加载中…</div>
          <div v-else-if="sessions.error" class="hint hist-empty" style="color: #a33a2c">
            {{ sessions.error }}
            <el-button link size="small" @click="loadSessions(true)">重试</el-button>
          </div>
          <div v-else-if="!sessions.rows.length" class="hint hist-empty">暂无历史会话</div>
          <template v-else>
            <div class="hist-list">
              <div v-for="s in sessions.rows" :key="s.id" class="hist-row" @click="openSession(s)">
                <div class="hist-title">{{ s.title || '未命名会话' }}</div>
                <div class="hist-meta">
                  {{ s.messageCount === null || s.messageCount === undefined ? '—' : s.messageCount }} 条 ·
                  {{ (s.lastMessageTime || s.createTime || '').slice(5, 16) }}
                </div>
              </div>
            </div>
            <div v-if="sessions.rows.length < sessions.total" class="hist-more" @click="loadMore">
              加载更多（{{ sessions.rows.length }}/{{ sessions.total }}）
            </div>
          </template>
        </div>
      </el-popover>
      <span class="ai-chip" style="margin-left: 8px">{{ agentId }}</span>
    </div>
    <div class="agent-side-body">
      <AgentChat ref="chatRef" :agent-id="agentId" compact />
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { Clock } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import AgentChat from '@/components/AgentChat.vue'
import { listAgentConversations, getAgentConversation, classifyApiError } from '@/services/api'

defineProps({
  agentId: { type: String, default: 'MA-01' },
  title: { type: String, default: 'AI 业务助手' },
  desc: { type: String, default: '基于业务数据回答，不修改正式数据' },
  height: { type: Number, default: 560 }
})

const chatRef = ref(null)
// 后端 /agent/conversation/list 已按归属收敛：非管理员只返回本人会话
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
</script>

<style scoped>
.agent-side {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  height: 100%;
}
.agent-side-head {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 12px 14px;
  border-bottom: 1px solid var(--border);
  background: linear-gradient(180deg, #f6fcf8, #fff);
  flex: none;
}
.agent-side-body {
  flex: 1;
  min-height: 0;
  display: flex;
  padding: 10px 12px 12px;
}
.hist-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  margin-left: auto;
  padding: 4px 8px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: #fff;
  color: var(--text-2);
  cursor: pointer;
  font-size: 11px;
  line-height: 1;
}
.hist-btn:hover {
  border-color: var(--brand-600);
  color: var(--brand-700);
}
.hist-count {
  font-size: 10px;
  font-weight: 600;
  color: var(--brand-700);
}
.hist-head {
  font-size: 12px;
  font-weight: 650;
  margin-bottom: 8px;
  color: var(--text-1);
}
.hist-empty {
  font-size: 11px;
  padding: 6px 0;
}
.hist-list {
  max-height: 300px;
  overflow: auto;
}
.hist-row {
  padding: 7px 8px;
  border-radius: 7px;
  cursor: pointer;
  border: 1px solid transparent;
}
.hist-row:hover {
  background: #f2f9f5;
  border-color: #d8e9e0;
}
.hist-title {
  font-size: 12px;
  color: var(--text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hist-meta {
  font-size: 10.5px;
  color: var(--text-3);
  margin-top: 2px;
}
.hist-more {
  margin-top: 6px;
  text-align: center;
  font-size: 11px;
  color: var(--brand-700);
  cursor: pointer;
}
</style>
