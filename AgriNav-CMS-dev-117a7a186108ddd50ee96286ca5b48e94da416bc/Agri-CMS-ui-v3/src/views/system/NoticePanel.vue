<template>
  <div class="notice-panel">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="通知公告 · 只读"
      description="数据来源：GET /system/notice/list（权限 system:notice:list，后端分页）。正文通过 GET /system/notice/{noticeId} 单独读取，并以纯文本展示，不注入 HTML。本轮不开放新增、编辑、删除与发布。" />

    <div class="filter-bar">
      <el-input v-model="filters.noticeTitle" placeholder="公告标题" clearable style="width: 200px"
        :prefix-icon="Search" @keyup.enter="apply" />
      <el-input v-model="filters.createBy" placeholder="创建人" clearable style="width: 140px"
        @keyup.enter="apply" />
      <el-select v-model="filters.noticeType" style="width: 130px" @change="apply">
        <el-option label="全部类型" value="" />
        <el-option label="通知" value="1" />
        <el-option label="公告" value="2" />
      </el-select>
      <el-button type="primary" @click="apply">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <span class="filter-hint grow">共 {{ total ?? 0 }} 条（后端 total 原值）· 后端不支持按状态筛选</span>
    </div>

    <div v-if="error" class="state-block">
      <el-alert :type="alertType(error)" :closable="false" show-icon :title="error.message" />
      <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
    </div>
    <PanelCard v-else flush>
      <div v-loading="loading">
        <el-table v-if="list.length" :data="list" size="small" style="width: 100%">
          <el-table-column prop="noticeTitle" label="公告标题" min-width="260" show-overflow-tooltip />
          <el-table-column label="类型" width="90" align="center">
            <template #default="{ row }">{{ row.noticeTypeLabel }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90" align="center">
            <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
          </el-table-column>
          <el-table-column label="创建人" min-width="110">
            <template #default="{ row }">{{ row.createBy || '—' }}</template>
          </el-table-column>
          <el-table-column label="创建时间" min-width="150">
            <template #default="{ row }"><span class="mono">{{ row.createTime || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openDetail(row)">查看正文</el-button>
            </template>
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

    <el-dialog v-model="dialog.visible" :title="dialog.title || '公告正文'" width="640px" destroy-on-close>
      <div v-if="detailError" class="state-block">
        <el-alert :type="alertType(detailError)" :closable="false" show-icon :title="detailError.message" />
        <el-button v-if="detailError.kind !== 'forbidden'" size="small" @click="loadDetail(dialog.id)">重新加载</el-button>
      </div>
      <div v-else v-loading="dialog.loading" class="notice-body">
        <div class="notice-meta">
          <span>类型：{{ dialog.typeLabel || '—' }}</span>
          <span>状态：{{ dialog.statusLabel || '—' }}</span>
          <span>创建人：{{ dialog.createBy || '—' }}</span>
          <span>创建时间：{{ dialog.createTime || '—' }}</span>
        </div>
        <!-- 后端 noticeContent 可能为 HTML，这里只用纯文本插值，避免 XSS -->
        <pre class="notice-content">{{ dialog.content || '后端未返回公告正文' }}</pre>
      </div>
      <template #footer>
        <el-button @click="dialog.visible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { listSysNotices, getSysNotice, classifyApiError } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const loading = ref(false)
const error = ref(null)
const list = ref([])
const total = ref(null)
const page = ref(1)
const size = ref(10)
const filters = reactive({ noticeTitle: '', createBy: '', noticeType: '' })

const dialog = reactive({
  visible: false,
  loading: false,
  id: '',
  title: '',
  typeLabel: '',
  statusLabel: '',
  createBy: '',
  createTime: '',
  content: ''
})
const detailError = ref(null)

const hasFilter = computed(() => !!(filters.noticeTitle || filters.createBy || filters.noticeType))
const emptyText = computed(() => (hasFilter.value ? '没有匹配的公告' : '后端未返回公告数据'))

function alertType(value) {
  return value?.kind === 'forbidden' ? 'warning' : 'error'
}

async function load() {
  loading.value = true
  error.value = null
  try {
    const res = await listSysNotices({
      pageNum: page.value,
      pageSize: size.value,
      noticeTitle: filters.noticeTitle,
      createBy: filters.createBy,
      noticeType: filters.noticeType
    })
    list.value = Array.isArray(res.list) ? res.list : []
    total.value = res.total
  } catch (err) {
    list.value = []
    total.value = null
    error.value = classifyApiError(err, '公告数据加载失败，请稍后重试。')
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
  filters.noticeTitle = ''
  filters.createBy = ''
  filters.noticeType = ''
  apply()
}

async function loadDetail(id) {
  dialog.loading = true
  detailError.value = null
  try {
    const data = await getSysNotice(id)
    dialog.title = data.noticeTitle || dialog.title
    dialog.typeLabel = data.noticeTypeLabel
    dialog.statusLabel = data.statusLabel
    dialog.createBy = data.createBy
    dialog.createTime = data.createTime
    dialog.content = data.noticeContent
  } catch (err) {
    detailError.value = classifyApiError(err, '公告正文加载失败，请稍后重试。')
  } finally {
    dialog.loading = false
  }
}

function openDetail(row) {
  dialog.visible = true
  dialog.id = row.id
  dialog.title = row.noticeTitle
  dialog.typeLabel = row.noticeTypeLabel
  dialog.statusLabel = row.statusLabel
  dialog.createBy = row.createBy
  dialog.createTime = row.createTime
  dialog.content = ''
  detailError.value = null
  loadDetail(row.id)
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
.notice-meta { display: flex; flex-wrap: wrap; gap: 16px; font-size: 12px; color: var(--text-3); margin-bottom: 10px; }
.notice-content { margin: 0; padding: 12px; background: var(--surface-2, #f7f8fa); border-radius: 6px; white-space: pre-wrap; word-break: break-word; font-size: 13px; line-height: 1.7; max-height: 360px; overflow: auto; }
.mono { font-variant-numeric: tabular-nums; }
</style>
