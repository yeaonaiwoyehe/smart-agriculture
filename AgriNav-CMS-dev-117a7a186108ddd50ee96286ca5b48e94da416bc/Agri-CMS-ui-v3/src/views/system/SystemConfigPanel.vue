<template>
  <div class="sys-config">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="系统参数配置 · 只读"
      description="数据来源：GET /system/config/list（权限 system:config:list）。本轮不开放新增、修改、删除与刷新缓存；配置值经脱敏展示，敏感或无法判断是否敏感的值显示为 ******。" />

    <PanelCard title="参数配置" :sub="subTitle" flush>
      <template #extra>
        <el-button size="small" :icon="Refresh" :loading="state.loading" @click="load">刷新</el-button>
      </template>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input v-model="filters.configName" placeholder="配置名称" clearable style="width: 180px"
          @keyup.enter="apply" />
        <el-input v-model="filters.configKey" placeholder="配置键名" clearable style="width: 180px"
          @keyup.enter="apply" />
        <el-select v-model="filters.configType" placeholder="配置类型" clearable style="width: 130px">
          <el-option label="系统内置" value="Y" />
          <el-option label="普通配置" value="N" />
        </el-select>
        <el-button size="small" type="primary" :loading="state.loading" @click="apply">查询</el-button>
        <el-button size="small" @click="reset">重置</el-button>
      </div>

      <!-- 错误态：403 单独提示权限 -->
      <div v-if="state.error" class="state-block pad">
        <el-alert :type="state.error.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon
          :title="state.error.kind === 'forbidden'
            ? '当前账号没有查看系统参数的权限（system:config:list）'
            : state.error.message" />
        <el-button v-if="state.error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
      </div>
      <div v-else v-loading="state.loading">
        <el-table v-if="state.list.length" :data="state.list" size="small" style="width: 100%">
          <el-table-column prop="configName" label="配置名称" min-width="150" show-overflow-tooltip />
          <el-table-column label="配置键名" min-width="180">
            <template #default="{ row }"><span class="mono">{{ row.configKey || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="配置类型" width="96" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.configType === 'Y'" size="small" type="info">系统内置</el-tag>
              <el-tag v-else-if="row.configType === 'N'" size="small" type="success">普通配置</el-tag>
              <span v-else>—</span>
            </template>
          </el-table-column>
          <el-table-column label="配置值（脱敏）" min-width="150">
            <template #default="{ row }">
              <span class="mono">{{ row.configValue || '—' }}</span>
              <el-tag v-if="row.valueMasked" size="small" type="warning" class="ml-1">已脱敏</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="createTime" label="创建时间" min-width="140" />
          <el-table-column label="备注" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">{{ row.remark || '—' }}</template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!state.loading" description="后端未返回参数配置数据" />
      </div>

      <div v-if="!state.error && state.total !== null" class="panel-pager">
        <el-pagination v-model:current-page="state.page" v-model:page-size="state.size"
          :page-sizes="[10, 20, 50]" :total="state.total"
          layout="total, sizes, prev, pager, next" size="small"
          @current-change="load" @size-change="onSize" />
      </div>
    </PanelCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getSysConfigList, classifyApiError } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'

/* 只读：筛选条件在 api.js 白名单内（configName/configKey/configType），分页由后端 startPage 承担。 */
const filters = reactive({ configName: '', configKey: '', configType: '' })
const state = reactive({ loading: false, error: null, list: [], total: null, page: 1, size: 10 })

const subTitle = computed(() => {
  if (state.total === null) return '来源 /system/config/list'
  return `共 ${state.total} 条参数配置`
})

async function load() {
  state.loading = true
  state.error = null
  try {
    const { list, total } = await getSysConfigList({
      pageNum: state.page,
      pageSize: state.size,
      configName: filters.configName,
      configKey: filters.configKey,
      configType: filters.configType
    })
    state.list = Array.isArray(list) ? list : []
    state.total = total
  } catch (err) {
    state.list = []
    state.total = null
    state.error = classifyApiError(err, '系统参数加载失败，请稍后重试。')
  } finally {
    state.loading = false
  }
}

function apply() {
  state.page = 1
  load()
}

function reset() {
  Object.assign(filters, { configName: '', configKey: '', configType: '' })
  apply()
}

function onSize() {
  state.page = 1
  load()
}

onMounted(load)
defineExpose({ reloadAll: load })
</script>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; padding: 12px 14px 4px; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
.pad { padding: 12px 14px; }
.panel-pager { padding: 6px 14px 10px; display: flex; justify-content: flex-end; }
.mono { font-variant-numeric: tabular-nums; }
.ml-1 { margin-left: 4px; }
</style>
