<template>
  <div class="sys-dict">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="系统字典 · 只读"
      description="数据来源：GET /system/dict/type/list 与 GET /system/dict/data/list?dictType=…（权限 system:dict:list）。本轮不开放新增、编辑、删除、导出与刷新缓存。" />

    <div class="sys-dict-layout">
      <!-- ==================== 字典类型 ==================== -->
      <PanelCard class="type-panel" title="字典类型" :sub="typeSub" flush>
        <template #extra>
          <el-button size="small" :icon="Refresh" :loading="type.loading" @click="loadTypes">刷新</el-button>
        </template>

        <div v-if="type.error" class="state-block pad">
          <el-alert :type="alertType(type.error)" :closable="false" show-icon :title="type.error.message" />
          <el-button v-if="type.error.kind !== 'forbidden'" size="small" @click="loadTypes">重新加载</el-button>
        </div>
        <div v-else v-loading="type.loading">
          <el-table v-if="type.list.length" :data="type.list" size="small" style="width: 100%"
            highlight-current-row :row-class-name="typeRowClass" @row-click="selectType">
            <el-table-column prop="dictName" label="字典名称" min-width="110" />
            <el-table-column prop="dictType" label="字典类型" min-width="150">
              <template #default="{ row }"><span class="mono">{{ row.dictType || '—' }}</span></template>
            </el-table-column>
            <el-table-column label="状态" width="76" align="center">
              <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
            </el-table-column>
          </el-table>
          <el-empty v-else-if="!type.loading" description="后端未返回字典类型" />
        </div>
      </PanelCard>

      <!-- ==================== 字典数据 ==================== -->
      <PanelCard class="data-panel" :title="dataTitle" :sub="dataSub" flush>
        <template #extra>
          <el-button size="small" :icon="Refresh" :loading="data.loading" :disabled="!selected"
            @click="loadData">刷新</el-button>
        </template>

        <div v-if="!selected" class="pad-tip">请在左侧选择一个字典类型，查看该类型的真实字典数据。</div>
        <div v-else-if="data.error" class="state-block pad">
          <el-alert :type="alertType(data.error)" :closable="false" show-icon :title="data.error.message" />
          <el-button v-if="data.error.kind !== 'forbidden'" size="small" @click="loadData">重新加载</el-button>
        </div>
        <div v-else v-loading="data.loading">
          <el-table v-if="data.list.length" :data="data.list" size="small" style="width: 100%">
            <el-table-column prop="dictLabel" label="字典标签" min-width="110" />
            <el-table-column label="字典键值" min-width="100">
              <template #default="{ row }"><span class="mono">{{ row.dictValue || '—' }}</span></template>
            </el-table-column>
            <el-table-column label="排序" width="70" align="right">
              <template #default="{ row }"><span class="mono">{{ row.dictSort ?? '—' }}</span></template>
            </el-table-column>
            <el-table-column label="默认" width="70" align="center">
              <template #default="{ row }">{{ defaultText(row.isDefault) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="80" align="center">
              <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
            </el-table-column>
            <el-table-column label="备注" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.remark || '—' }}</template>
            </el-table-column>
          </el-table>
          <el-empty v-else-if="!data.loading" description="该字典类型下暂无字典数据" />
        </div>

        <div v-if="selected && !data.error && data.total !== null" class="panel-pager">
          <el-pagination v-model:current-page="data.page" v-model:page-size="data.size"
            :page-sizes="[10, 20, 50]" :total="data.total"
            layout="total, sizes, prev, pager, next" size="small"
            @current-change="loadData" @size-change="onDataSize" />
        </div>
      </PanelCard>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { listSysDictTypes, listSysDictData, classifyApiError } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

/* 类型列表不再前端伪造分页：一次取后端首屏（pageSize=200），
   若后端 total 大于已取条数则如实提示“仅展示前 N 条”。 */
const TYPE_PAGE_SIZE = 200

const type = reactive({ loading: false, error: null, list: [], total: null })
const data = reactive({ loading: false, error: null, list: [], total: null, page: 1, size: 10 })
const selected = ref(null)

const typeSub = computed(() => {
  if (type.total === null) return '来源 /system/dict/type/list'
  if (type.total > type.list.length) {
    return `共 ${type.total} 个，仅展示前 ${type.list.length} 个`
  }
  return `共 ${type.total} 个字典类型`
})

const dataTitle = computed(() => (selected.value ? `字典数据 · ${selected.value.dictName}` : '字典数据'))
const dataSub = computed(() => (selected.value
  ? `来源 /system/dict/data/list?dictType=${selected.value.dictType}`
  : '选中左侧字典类型后加载'))

function alertType(error) {
  return error?.kind === 'forbidden' ? 'warning' : 'error'
}

function toError(err) {
  return classifyApiError(err, '字典数据加载失败，请稍后重试。')
}

function defaultText(value) {
  if (value === 'Y') return '是'
  if (value === 'N') return '否'
  return '—'
}

function typeRowClass({ row }) {
  return selected.value && selected.value.id === row.id ? 'row-active' : ''
}

async function loadTypes() {
  type.loading = true
  type.error = null
  try {
    const { list, total } = await listSysDictTypes({ pageNum: 1, pageSize: TYPE_PAGE_SIZE })
    type.list = Array.isArray(list) ? list : []
    type.total = total
    // 旧选中项若已不在新列表中则一并清除，避免右侧停留在不存在的类型上
    if (selected.value && !type.list.some((item) => item.id === selected.value.id)) {
      selected.value = null
      resetData()
    }
  } catch (err) {
    type.list = []
    type.total = null
    type.error = toError(err)
  } finally {
    type.loading = false
  }
}

function resetData() {
  data.list = []
  data.total = null
  data.page = 1
  data.error = null
}

/** 切换类型：先清空旧数据再请求，避免短暂展示上一个字典类型的内容。 */
function selectType(row) {
  if (!row || !row.dictType) return
  if (selected.value && selected.value.id === row.id) return
  selected.value = row
  resetData()
  loadData()
}

async function loadData() {
  if (!selected.value) return
  data.loading = true
  data.error = null
  try {
    const { list, total } = await listSysDictData({
      dictType: selected.value.dictType,
      pageNum: data.page,
      pageSize: data.size
    })
    data.list = Array.isArray(list) ? list : []
    data.total = total
  } catch (err) {
    data.list = []
    data.total = null
    data.error = toError(err)
  } finally {
    data.loading = false
  }
}

function onDataSize() {
  data.page = 1
  loadData()
}

/** 供父页面顶部刷新按钮复用：类型与当前选中类型的数据一起刷新。 */
function reloadAll() {
  return loadTypes().then(() => (selected.value ? loadData() : undefined))
}

onMounted(loadTypes)
defineExpose({ reloadAll })
</script>

<style scoped>
.sys-dict-layout { display: grid; grid-template-columns: minmax(300px, 380px) 1fr; gap: 12px; align-items: start; }
@media (max-width: 1100px) { .sys-dict-layout { grid-template-columns: 1fr; } }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
.pad { padding: 12px 14px; }
.pad-tip { padding: 14px 16px; font-size: 12.5px; color: var(--text-2); }
.panel-pager { padding: 6px 14px 10px; display: flex; justify-content: flex-end; }
.mono { font-variant-numeric: tabular-nums; }
:deep(.row-active) { background: var(--el-color-primary-light-9); cursor: pointer; }
:deep(.el-table__row) { cursor: pointer; }
</style>
