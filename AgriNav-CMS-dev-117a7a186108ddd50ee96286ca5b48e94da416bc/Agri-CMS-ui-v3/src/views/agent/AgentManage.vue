<template>
  <div class="page">
    <PageHeader
      title="Agent 管理"
      code="AI-CENTER"
      group="AI 智能体"
      desc="统一维护智能体的模型、提示词、工具与权限范围。MA-04 / MA-05 为扩展能力，不影响既有业务模块。"
    >
      <template #actions>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-tooltip content="后端暂未提供 Agent 配置接口" placement="bottom">
          <span><el-button type="primary" :icon="Plus" disabled>新建 Agent</el-button></span>
        </el-tooltip>
      </template>
    </PageHeader>

    <el-alert type="warning" :closable="false" show-icon class="mt-3"
      title="后端暂未提供 Agent 配置接口"
      description="本页不再展示预设 Agent / 工具配置；配置保存、启停、运行记录均待后端接口补充后开放，当前无真实配置数据。" />

    <div class="grid cols-4">
      <StatCard label="Agent 配置" :value="list.length" unit="个" icon="Cpu" foot="后端未提供配置接口，当前无真实数据" />
      <StatCard label="运行中" value="—" unit="" icon="VideoPlay" tone="blue" foot="后端无 Agent 运行状态接口" />
      <StatCard label="累计调用" value="—" unit="" icon="DataLine" foot="后端无调用统计接口" />
      <StatCard label="平均成功率" value="—" unit="" icon="CircleCheck" tone="amber" foot="后端无调用统计接口" />
    </div>

    <div class="grid cols-3 mt-3">
      <div v-for="a in list" :key="a.id" class="agent-card">
        <div class="agent-head">
          <div class="agent-avatar">{{ a.id.replace('MA-', 'M') }}</div>
          <div style="min-width: 0">
            <div class="agent-code">{{ a.id }} · {{ a.type }}</div>
            <div class="agent-name">{{ a.name }}</div>
          </div>
          <StatusTag :status="a.status" style="margin-left: auto" />
        </div>
        <div class="agent-desc">{{ a.desc }}</div>
        <div class="agent-tools">
          <span v-for="t in toolNames(a.tools)" :key="t" class="tag no-dot gray" style="font-size: 10px; height: 20px">{{ t }}</span>
        </div>
        <div class="hint" style="font-size: 11px; margin-top: 8px">调用次数 / 成功率 / 响应耗时 / Token 统计后端暂未提供。</div>
        <div class="agent-foot">
          <el-button size="small" @click="openConfig(a)">配置</el-button>
          <el-button size="small" text @click="openRuns(a)">运行记录</el-button>
          <span style="flex: 1" />
          <el-tooltip content="后端无 Agent 运行状态接口，无法启停" placement="top">
            <el-switch :model-value="a.status === '运行中'" size="small" disabled />
          </el-tooltip>
        </div>
      </div>
    </div>

    <el-drawer v-model="configOpen" :title="`配置 ${form.id} · ${form.name}`" size="580px">
      <el-tabs v-model="tab">
        <el-tab-pane label="基础配置" name="base">
          <el-form label-position="top">
            <el-form-item label="Agent 名称"><el-input v-model="form.name" /></el-form-item>
            <el-form-item label="类型">
              <el-select v-model="form.type" style="width: 100%">
                <el-option v-for="t in ['业务决策辅助', '风险研判', '知识问答', '数据分析', '多工具编排']" :key="t" :value="t" :label="t" />
              </el-select>
            </el-form-item>
            <el-form-item label="职责描述"><el-input v-model="form.desc" type="textarea" :rows="3" /></el-form-item>
            <el-form-item label="数据权限范围">
              <el-select v-model="form.scope" style="width: 100%">
                <el-option v-for="s in ['全公司（按用户角色收敛）', '本片区 / 全公司', '按知识域权限过滤', '结算范围']" :key="s" :value="s" :label="s" />
              </el-select>
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane label="模型参数" name="model">
          <el-form label-position="top">
            <el-form-item label="模型">
              <el-select v-model="form.model" style="width: 100%">
                <el-option v-for="m in ['GLM-4.5', 'GLM-4.5-Air', 'Qwen2.5-72B', 'Qwen2.5-32B']" :key="m" :value="m" :label="m" />
              </el-select>
            </el-form-item>
            <el-form-item :label="`温度 temperature：${form.temperature}`">
              <el-slider v-model="form.temperature" :min="0" :max="1" :step="0.1" />
            </el-form-item>
            <div class="hint-line">
              <el-icon :size="13"><InfoFilled /></el-icon>
              <span>业务类 Agent 建议温度 ≤ 0.3，避免生成不可追溯的面积或金额结论。</span>
            </div>
            <el-form-item label="最大上下文轮次" style="margin-top: 14px">
              <el-input-number v-model="form.maxTurns" :min="1" :max="20" />
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane label="系统提示词" name="prompt">
          <el-input v-model="form.prompt" type="textarea" :rows="14" class="mono" />
          <div class="hint" style="font-size: 11px; margin-top: 6px">提示词变更将记录审计日志，并影响下一次会话。</div>
        </el-tab-pane>
        <el-tab-pane label="工具与权限" name="tools">
          <div class="hint" style="font-size: 11.5px; margin-bottom: 8px">勾选该 Agent 可调用的业务工具（工具本身还会做二次权限校验）：</div>
          <el-checkbox-group v-model="form.tools">
            <div v-for="t in tools" :key="t.id" class="tool-check">
              <el-checkbox :value="t.id">
                <span class="mono" style="font-size: 11px">{{ t.id }}</span>
                <span style="margin-left: 6px">{{ t.name }}</span>
                <span class="hint" style="font-size: 10.5px; margin-left: 6px">· {{ t.module }}</span>
              </el-checkbox>
            </div>
          </el-checkbox-group>
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button @click="configOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存配置</el-button>
      </template>
    </el-drawer>

    <el-drawer v-model="runsOpen" :title="`${runAgent?.id} 运行记录`" size="640px">
      <el-table :data="runs" size="small" empty-text="后端暂无 Agent 运行记录接口">
        <el-table-column prop="at" label="时间" width="130" />
        <el-table-column prop="user" label="调用人" width="80" />
        <el-table-column prop="question" label="问题 / 任务" show-overflow-tooltip />
        <el-table-column prop="result" label="结果" width="70">
          <template #default="{ row }"><StatusTag :status="row.result" /></template>
        </el-table-column>
        <el-table-column prop="ms" label="耗时" width="72">
          <template #default="{ row }">{{ row.ms }}ms</template>
        </el-table-column>
        <el-table-column prop="toolCalls" label="工具" width="56" />
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getAgents, getTools, saveAgent } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const list = ref([])
const tools = ref([])
const runs = ref([])
const configOpen = ref(false)
const runsOpen = ref(false)
const saving = ref(false)
const tab = ref('base')
const form = reactive({})
const runAgent = ref(null)

const toolNames = (ids) => ids.map((id) => tools.value.find((t) => t.id === id)?.name || id)

async function load() {
  const [a, t] = await Promise.all([getAgents(), getTools()])
  list.value = a
  tools.value = t
  // 后端无 Agent 运行记录接口，运行记录保持为空，不展示示例日志
  runs.value = []
}
onMounted(load)

function openConfig(a) {
  Object.assign(form, JSON.parse(JSON.stringify(a)), { maxTurns: a.maxTurns || 6 })
  tab.value = 'base'
  configOpen.value = true
}
function openRuns(a) {
  runAgent.value = a
  runsOpen.value = true
}
async function save() {
  saving.value = true
  try {
    await saveAgent({ ...form })
    ElMessage.warning('后端暂未提供 Agent 配置接口，本次修改未保存')
  } catch (err) {
    ElMessage.error(err?.message || '保存失败：后端暂未提供 Agent 配置接口')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.agent-tools {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 8px;
  min-height: 20px;
}
.agent-foot {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 10px;
  padding-top: 9px;
  border-top: 1px dashed var(--border);
}
.tool-check {
  padding: 6px 0;
  border-bottom: 1px dashed #f0f4f1;
}
</style>
