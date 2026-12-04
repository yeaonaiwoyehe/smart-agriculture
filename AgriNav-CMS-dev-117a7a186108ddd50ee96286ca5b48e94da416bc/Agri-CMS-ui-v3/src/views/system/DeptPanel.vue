<template>
  <div class="dept-panel">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="部门结构 · 只读"
      description="数据来源：GET /system/dept/list（权限 system:dept:list，后端按角色数据范围过滤）。后端返回扁平数组，children 恒为空、parentName 恒为 null，层级完全按真实 parentId 组装。本轮不开放新增、修改、删除与启停。" />

    <div class="filter-bar">
      <el-input v-model="filters.deptName" placeholder="部门名称" clearable style="width: 180px"
        :prefix-icon="Search" @keyup.enter="load" />
      <el-select v-model="filters.status" style="width: 120px" @change="load">
        <el-option label="全部状态" value="" />
        <el-option label="正常" value="0" />
        <el-option label="停用" value="1" />
      </el-select>
      <el-button type="primary" @click="load">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <span class="filter-hint grow">{{ summary }}</span>
    </div>

    <div v-if="error" class="state-block">
      <el-alert :type="alertType(error)" :closable="false" show-icon :title="error.message" />
      <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
    </div>
    <PanelCard v-else flush>
      <div v-loading="loading">
        <el-table v-if="tree.length" :data="tree" row-key="id" :tree-props="{ children: 'children' }"
          default-expand-all size="small" style="width: 100%">
          <el-table-column prop="deptName" label="部门名称" min-width="180" />
          <el-table-column label="部门ID" width="96">
            <template #default="{ row }"><span class="mono">{{ row.id }}</span></template>
          </el-table-column>
          <el-table-column label="上级ID" width="96">
            <template #default="{ row }"><span class="mono">{{ row.parentId }}</span></template>
          </el-table-column>
          <el-table-column label="负责人" min-width="110">
            <template #default="{ row }">{{ row.leader || '—' }}</template>
          </el-table-column>
          <el-table-column label="联系电话" min-width="130">
            <template #default="{ row }"><span class="mono">{{ row.phone || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="邮箱" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">{{ row.email || '—' }}</template>
          </el-table-column>
          <el-table-column label="排序" width="70" align="right">
            <template #default="{ row }"><span class="mono">{{ row.orderNum ?? '—' }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="80" align="center">
            <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!loading" :description="emptyText" />
      </div>
    </PanelCard>

    <p class="dept-hint">
      按部门名称或状态筛选时，父部门可能不在结果集内，此时该部门按根节点展示（后端 parentId 原值不变，不做补全）。
      部门数据由后端 @DataScope(deptAlias="d") 按当前角色数据范围收窄，前端不放大范围。
    </p>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { listSysDepts, classifyApiError } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const loading = ref(false)
const error = ref(null)
const list = ref([])
const filters = reactive({ deptName: '', status: '' })

const hasFilter = computed(() => !!(filters.deptName || filters.status))

const summary = computed(() => {
  if (!list.value.length) return ''
  return `共 ${list.value.length} 个部门 · 根节点 ${tree.value.length} 个`
})

const emptyText = computed(() => (hasFilter.value ? '没有匹配的部门' : '后端未返回部门数据'))

/** 仅按后端真实 parentId 组装层级；父节点缺失时保持为根，不猜测组织关系。 */
const tree = computed(() => {
  const nodes = list.value.map((item) => ({ ...item, children: [] }))
  const map = new Map(nodes.map((node) => [node.id, node]))
  const roots = []
  nodes.forEach((node) => {
    const parent = node.parentId && node.parentId !== '0' ? map.get(node.parentId) : null
    if (parent) parent.children.push(node)
    else roots.push(node)
  })
  const sortSiblings = (arr) => {
    arr.sort((a, b) => (a.orderNum ?? 0) - (b.orderNum ?? 0))
    arr.forEach((node) => {
      if (node.children.length) sortSiblings(node.children)
    })
  }
  sortSiblings(roots)
  return roots
})

function alertType(value) {
  return value?.kind === 'forbidden' ? 'warning' : 'error'
}

async function load() {
  loading.value = true
  error.value = null
  try {
    list.value = await listSysDepts({ deptName: filters.deptName, status: filters.status })
  } catch (err) {
    list.value = []
    error.value = classifyApiError(err, '部门数据加载失败，请稍后重试。')
  } finally {
    loading.value = false
  }
}

function reset() {
  filters.deptName = ''
  filters.status = ''
  load()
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
.dept-hint { margin: 8px 0 0; font-size: 11.5px; color: var(--text-3); line-height: 1.6; }
.mono { font-variant-numeric: tabular-nums; }
</style>
