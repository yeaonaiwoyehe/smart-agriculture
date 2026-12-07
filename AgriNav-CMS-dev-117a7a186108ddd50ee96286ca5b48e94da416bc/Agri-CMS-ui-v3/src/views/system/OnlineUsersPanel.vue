<template>
  <div class="online-users">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="在线用户 · 只读"
      description="数据来源：GET /monitor/online/list（权限 monitor:online:list），展示当前持有有效登录会话的用户（含本人）。本轮不提供强退/删除会话等写操作；在线会话数不是注册用户数。" />

    <PanelCard title="当前在线会话" :sub="subTitle" flush>
      <template #extra>
        <el-button size="small" :icon="Refresh" :loading="state.loading" @click="load">刷新</el-button>
      </template>

      <!-- 筛选栏：参数契约与后端一致（ipaddr / userName，均可单独或组合使用） -->
      <div class="filter-bar">
        <el-input v-model="filters.userName" placeholder="按用户名过滤" clearable style="width: 180px"
          @keyup.enter="load" />
        <el-input v-model="filters.ipaddr" placeholder="按 IP 地址过滤" clearable style="width: 160px"
          @keyup.enter="load" />
        <el-button size="small" type="primary" :loading="state.loading" @click="load">查询</el-button>
        <el-button size="small" @click="reset">重置</el-button>
      </div>

      <!-- 错误态：403 单独提示权限 -->
      <div v-if="state.error" class="state-block pad">
        <el-alert :type="state.error.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon
          :title="state.error.kind === 'forbidden'
            ? '当前账号没有查看在线用户的权限（monitor:online:list）'
            : state.error.message" />
        <el-button v-if="state.error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
      </div>
      <div v-else v-loading="state.loading">
        <el-table v-if="state.rows.length" :data="state.rows" size="small" style="width: 100%">
          <el-table-column label="用户名" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">{{ row.userName || '—' }}</template>
          </el-table-column>
          <el-table-column label="部门" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">{{ row.deptName || '—' }}</template>
          </el-table-column>
          <el-table-column label="IP 地址" min-width="120">
            <template #default="{ row }"><span class="mono">{{ row.ipaddr || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="登录地点" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">{{ row.loginLocation || '—' }}</template>
          </el-table-column>
          <el-table-column label="浏览器" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">{{ row.browser || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作系统" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">{{ row.os || '—' }}</template>
          </el-table-column>
          <el-table-column label="登录时间" min-width="150">
            <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!state.loading" description="当前没有符合条件的在线会话" />
      </div>
    </PanelCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getMonitorOnlineList } from '@/api/11-monitor.js'
import { classifyApiError } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'

/* 只读面板：复用 api/11-monitor.js 现有封装 getMonitorOnlineList。
 * 后端 SysUserOnlineController#list 为纯 Redis 会话扫描（keys LOGIN_TOKEN_KEY*），
 * 无分页（TableDataInfo.total 恒等于 rows 长度），前端不做二次分页、不做假数据兜底。
 * 契约：TableDataInfo { code, msg, total, rows: SysUserOnline[] }；
 * SysUserOnline 真实字段：tokenId/deptName/userName/ipaddr/loginLocation/browser/os/loginTime。
 * 安全考虑：tokenId 是会话凭证材料，不对外展示。 */
const filters = reactive({ userName: '', ipaddr: '' })
const state = reactive({ loading: false, error: null, rows: [], total: null })

const subTitle = computed(() => {
  if (state.total === null) return '来源 /monitor/online/list'
  return `共 ${state.total} 个在线会话（非注册用户数）`
})

async function load() {
  state.loading = true
  state.error = null
  try {
    const payload = await getMonitorOnlineList({
      userName: filters.userName || undefined,
      ipaddr: filters.ipaddr || undefined
    })
    const rows = Array.isArray(payload?.rows) ? payload.rows : []
    // 后端 total 与 rows 一致；不一致时以 rows 实际长度为准，不展示虚假计数
    const total = Number.isSafeInteger(payload?.total) ? payload.total : rows.length
    state.rows = rows
    state.total = total
  } catch (err) {
    state.rows = []
    state.total = null
    state.error = classifyApiError(err, '在线用户加载失败，请稍后重试。')
  } finally {
    state.loading = false
  }
}

function reset() {
  filters.userName = ''
  filters.ipaddr = ''
  load()
}

/* loginTime 为后端毫秒时间戳；无效值显示占位，不编造 */
function formatTime(value) {
  const ms = Number(value)
  if (!Number.isFinite(ms) || ms <= 0) return '—'
  const d = new Date(ms)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

onMounted(load)
defineExpose({ reloadAll: load })
</script>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; padding: 12px 14px 4px; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
.pad { padding: 12px 14px; }
.mono { font-variant-numeric: tabular-nums; }
</style>
