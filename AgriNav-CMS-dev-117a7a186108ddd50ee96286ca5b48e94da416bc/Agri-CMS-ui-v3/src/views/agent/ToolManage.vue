<template>
  <div class="page">
    <PageHeader
      title="Agent 工具管理"
      code="AI-CENTER"
      group="AI 智能体"
      desc="以可视化方式维护 Agent 可调用的业务工具，支持参数定义、权限范围、调用测试与全量日志。"
    >
      <template #actions>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-tooltip content="后端暂未提供工具配置接口" placement="bottom">
          <span><el-button type="primary" :icon="Plus" disabled>新增工具</el-button></span>
        </el-tooltip>
      </template>
    </PageHeader>

    <el-alert type="warning" :closable="false" show-icon class="mt-3"
      title="后端暂未提供工具配置接口"
      description="本页不再展示预设工具配置；工具新增、启停、调用测试与日志均待后端接口补充后开放，当前无真实配置数据。" />

    <div class="grid cols-4">
      <StatCard label="工具配置" :value="list.length" unit="个" icon="Tools" foot="后端未提供配置接口，当前无真实数据" />
      <StatCard label="已启用" value="—" unit="" icon="CircleCheck" tone="blue" foot="后端无工具启停接口" />
      <StatCard label="今日调用" value="—" unit="" icon="DataLine" foot="后端无工具调用统计接口" />
      <StatCard label="平均错误率" value="—" unit="" icon="Warning" tone="amber" foot="后端无工具调用统计接口" />
    </div>

    <div class="filter-bar mt-3">
      <el-input v-model="keyword" placeholder="搜索工具名称 / 接口地址" clearable style="width: 240px" :prefix-icon="Search" />
      <el-select v-model="module" style="width: 150px">
        <el-option label="全部模块" value="全部" />
        <el-option v-for="m in modules" :key="m" :value="m" :label="m" />
      </el-select>
      <el-select v-model="scope" style="width: 140px">
        <el-option label="全部权限" value="全部" />
        <el-option v-for="s in ['本片区', '结算范围', '报表范围', '知识域']" :key="s" :value="s" :label="s" />
      </el-select>
      <span class="filter-hint">工具权限由后端令牌与角色共同校验，Agent 无法绕过</span>
    </div>

    <PanelCard title="工具清单" :sub="`共 ${filtered.length} 个工具 · 支持调用测试与日志追溯`" flush>
      <el-table :data="filtered" size="small" style="width: 100%">
        <el-table-column prop="id" label="ID" width="62">
          <template #default="{ row }"><span class="mono">{{ row.id }}</span></template>
        </el-table-column>
        <el-table-column prop="name" label="工具名称" width="140">
          <template #default="{ row }">
            <div class="cell-main">{{ row.name }}</div>
            <div class="cell-sub">{{ row.module }}</div>
          </template>
        </el-table-column>
        <el-table-column label="接口" min-width="220">
          <template #default="{ row }">
            <div style="display: flex; align-items: center; gap: 6px">
              <span class="tag no-dot" :class="row.method === 'GET' ? 'blue' : 'amber'" style="height: 19px; font-size: 10px">{{ row.method }}</span>
              <span class="mono" style="font-size: 11px; color: var(--text-2)">{{ row.endpoint }}</span>
            </div>
            <div class="cell-sub mono">{{ row.params }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="scope" label="权限范围" width="90">
          <template #default="{ row }"><span class="tag gray" style="height: 20px">{{ row.scope }}</span></template>
        </el-table-column>
        <el-table-column label="启用" width="66" align="center">
          <template #default>
            <el-tooltip content="后端无工具启停接口" placement="top">
              <el-switch :model-value="false" size="small" disabled />
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="openTest(row)">测试</el-button>
            <el-button size="small" text @click="openLogs(row)">日志</el-button>
            <el-button size="small" text @click="edit(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
    </PanelCard>

    <el-dialog v-model="testOpen" :title="`调用测试 · ${current?.name}`" width="680px">
      <div class="test-grid">
        <div>
          <el-alert type="warning" :closable="false" show-icon title="后端暂未提供工具调用测试接口，无法发起真实测试" class="mb-2" />
          <div class="ctx-label">请求参数（JSON）</div>
          <el-input v-model="testParams" type="textarea" :rows="9" class="mono" />
          <div class="hint" style="font-size: 10.5px; margin-top: 5px">请求将携带当前用户身份令牌：{{ store.roleMeta.user }} / {{ store.roleMeta.scope }}</div>
          <el-button type="primary" size="small" style="margin-top: 10px" disabled>发起测试（暂不可用）</el-button>
        </div>
        <div>
          <div class="ctx-label">返回结果</div>
          <div class="test-result">
            <div class="empty" style="padding: 30px 10px">后端暂未提供调用测试接口</div>
          </div>
        </div>
      </div>
    </el-dialog>

    <el-drawer v-model="logOpen" :title="`工具调用日志 · ${current?.name}`" size="620px">
      <el-table :data="toolLogs" size="small" empty-text="后端暂无工具调用日志接口">
        <el-table-column prop="at" label="时间" width="120" />
        <el-table-column prop="agent" label="Agent" width="72" />
        <el-table-column prop="user" label="调用人" width="76" />
        <el-table-column prop="status" label="结果" width="70">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column prop="ms" label="耗时" width="70">
          <template #default="{ row }">{{ row.ms }}ms</template>
        </el-table-column>
        <el-table-column prop="summary" label="参数摘要" show-overflow-tooltip />
      </el-table>
      <div class="hint-line mt-3">
        <el-icon :size="13"><Lock /></el-icon>
        <span>后端暂未提供工具调用日志接口，暂无可追溯记录。</span>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useAppStore } from '@/stores/app'
import { getTools } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const store = useAppStore()
const list = ref([])
const keyword = ref('')
const module = ref('全部')
const scope = ref('全部')
const testOpen = ref(false)
const logOpen = ref(false)
const current = ref(null)
const testParams = ref('{}')
// 后端无工具调用日志接口，日志保持为空，不展示示例记录
const toolLogs = ref([])

const modules = computed(() => [...new Set(list.value.map((t) => t.module))])
const filtered = computed(() =>
  list.value.filter((t) => {
    const k = keyword.value.trim()
    const okK = !k || t.name.includes(k) || t.endpoint.includes(k) || t.id.toLowerCase().includes(k.toLowerCase())
    return okK && (module.value === '全部' || t.module === module.value) && (scope.value === '全部' || t.scope === scope.value)
  })
)

async function load() {
  list.value = await getTools()
}
onMounted(load)

function openTest(row) {
  current.value = row
  testParams.value = JSON.stringify({ scope: row.scope, params: row.params.split(' / ') }, null, 2)
  testOpen.value = true
}
function openLogs(row) {
  current.value = row
  logOpen.value = true
}
function edit() {
  ElMessage.warning('后端暂未提供工具配置接口，无法编辑工具')
}
</script>

<style scoped>
.ctx-label {
  font-size: 10.5px;
  font-weight: 700;
  color: var(--text-3);
  margin-bottom: 5px;
  letter-spacing: 0.4px;
}
.test-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}
.test-result {
  border: 1px solid var(--border);
  border-radius: 9px;
  background: #0f221a;
  min-height: 208px;
  max-height: 300px;
  overflow: auto;
}
.test-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
  color: #b9f0d2;
  font-size: 10.5px;
}
.test-result pre {
  margin: 0;
  padding: 10px;
  color: #b9f0d2;
  font-family: var(--font-mono);
  font-size: 10.5px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
.test-result.error pre {
  color: #ffb4b4;
}
</style>
