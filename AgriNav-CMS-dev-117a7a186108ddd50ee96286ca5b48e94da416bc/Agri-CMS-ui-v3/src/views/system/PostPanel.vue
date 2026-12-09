<template>
  <div class="post-panel">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="岗位配置 · 只读"
      description="数据来源：GET /system/post/list（权限 system:post:list，后端分页）。后端 sys_post 表无部门字段，也不返回所属部门，本页不推断部门归属。本轮不开放新增、修改、删除与启停。" />

    <div class="filter-bar">
      <el-input v-model="filters.postCode" placeholder="岗位编码" clearable style="width: 160px"
        :prefix-icon="Search" @keyup.enter="apply" />
      <el-input v-model="filters.postName" placeholder="岗位名称" clearable style="width: 160px"
        @keyup.enter="apply" />
      <el-select v-model="filters.status" style="width: 120px" @change="apply">
        <el-option label="全部状态" value="" />
        <el-option label="正常" value="0" />
        <el-option label="停用" value="1" />
      </el-select>
      <el-button type="primary" @click="apply">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <span class="filter-hint grow">共 {{ total ?? 0 }} 条（后端 total 原值）</span>
    </div>

    <div v-if="error" class="state-block">
      <el-alert :type="alertType(error)" :closable="false" show-icon :title="error.message" />
      <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
    </div>
    <PanelCard v-else flush>
      <div v-loading="loading">
        <el-table v-if="list.length" :data="list" size="small" style="width: 100%">
          <el-table-column label="岗位编码" min-width="140">
            <template #default="{ row }"><span class="mono">{{ row.postCode || '—' }}</span></template>
          </el-table-column>
          <el-table-column prop="postName" label="岗位名称" min-width="150" />
          <el-table-column label="排序" width="80" align="right">
            <template #default="{ row }"><span class="mono">{{ row.postSort ?? '—' }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="80" align="center">
            <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
          </el-table-column>
          <el-table-column label="备注" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">{{ row.remark || '—' }}</template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!loading" :description="emptyText" />
      </div>
      <div v-if="total !== null" class="panel-pager">
        <el-pagination v-model:current-page="page" v-model:page-size="size"
          :page-sizes="[10, 20, 50]" :total="total"
          layout="total, sizes, prev, pager, next" size="small"
          @current-change="load" @size-change="onSize" />
      </div>
    </PanelCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { listSysPosts, classifyApiError } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const loading = ref(false)
const error = ref(null)
const list = ref([])
const total = ref(null)
const page = ref(1)
const size = ref(10)
const filters = reactive({ postCode: '', postName: '', status: '' })

const hasFilter = computed(() => !!(filters.postCode || filters.postName || filters.status))
const emptyText = computed(() => (hasFilter.value ? '没有匹配的岗位' : '后端未返回岗位数据'))

function alertType(value) {
  return value?.kind === 'forbidden' ? 'warning' : 'error'
}

async function load() {
  loading.value = true
  error.value = null
  try {
    const res = await listSysPosts({
      pageNum: page.value,
      pageSize: size.value,
      postCode: filters.postCode,
      postName: filters.postName,
      status: filters.status
    })
    list.value = Array.isArray(res.list) ? res.list : []
    total.value = res.total
  } catch (err) {
    list.value = []
    total.value = null
    error.value = classifyApiError(err, '岗位数据加载失败，请稍后重试。')
  } finally {
    loading.value = false
  }
}

function apply() {
  page.value = 1
  load()
}

function onSize() {
  page.value = 1
  load()
}

function reset() {
  filters.postCode = ''
  filters.postName = ''
  filters.status = ''
  apply()
}

/** 供父页面顶部刷新按钮复用。 */
function reloadAll() {
  return load()
}

onMounted(load)
defineExpose({ reloadAll })
</script>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-bottom: 10px; }
.filter-hint { font-size: 11.5px; color: var(--text-3); }
.grow { flex: 1; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; margin: 8px 0; }
.panel-pager { padding: 6px 14px 10px; display: flex; justify-content: flex-end; }
.mono { font-variant-numeric: tabular-nums; }
</style>
