<template>
  <PanelCard class="mt-3" title="异常工单（只读）" sub="GET /agent/alert/list · 管理员看全部，其他账号仅本人上报">
    <template #extra>
      <div class="alert-tools">
        <el-select v-model="status" size="small" style="width: 128px" @change="apply">
          <el-option label="全部状态" value="" />
          <el-option v-for="s in STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-button size="small" :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </template>

    <div class="hint-line">
      后端该接口未加 @PreAuthorize（登录即可访问），并以 userId=1 判定管理员，CMS 菜单权限无法限制其可见范围。
      本面板只读：不提供「处理」与「异常研判」入口——处理是写操作（PUT /agent/alert/{id}/handle，仅 role=admin），
      研判接口（GET /agent/alert/insight）内部会先执行派单超时标记并写库。
    </div>

    <el-alert v-if="error" class="mt-2" :type="error.kind === 'forbidden' ? 'warning' : 'error'"
      :closable="false" show-icon :title="error.message">
      <template #default>
        <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
      </template>
    </el-alert>

    <template v-else>
      <div v-loading="loading">
        <el-table v-if="list.length" :data="list" size="small" style="width: 100%">
          <el-table-column label="工单编号" min-width="150">
            <template #default="{ row }"><span class="mono">{{ row.alertNo || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="类型" width="92">
            <template #default="{ row }">{{ row.alertType || '—' }}</template>
          </el-table-column>
          <el-table-column label="现象" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">{{ row.description || '—' }}</template>
          </el-table-column>
          <el-table-column label="上报人" width="104">
            <template #default="{ row }">{{ row.reporter || '—' }}</template>
          </el-table-column>
          <el-table-column label="处理人" width="110">
            <template #default="{ row }">{{ row.handlerName || '—' }}</template>
          </el-table-column>
          <el-table-column label="处理时限" min-width="140">
            <template #default="{ row }"><span class="mono">{{ row.deadline || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="92" align="center">
            <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
          </el-table-column>
          <el-table-column label="创建时间" min-width="140">
            <template #default="{ row }"><span class="mono">{{ row.createTime || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="76" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!loading" :description="emptyDescription" />
      </div>
      <div v-if="total !== null" class="panel-pager">
        <el-pagination v-model:current-page="page" v-model:page-size="size"
          :page-sizes="[10, 20, 50]" :total="total"
          layout="total, sizes, prev, pager, next" size="small"
          @current-change="load" @size-change="onSize" />
      </div>
    </template>
  </PanelCard>

  <el-drawer v-model="detailOpen" size="520px" title="异常工单详情">
    <div v-loading="detailLoading">
      <el-alert v-if="detailError" :type="detailError.kind === 'forbidden' ? 'warning' : 'error'"
        :closable="false" show-icon :title="detailError.message" />
      <template v-else-if="detail">
        <div class="detail-row"><span class="detail-label">工单编号</span><span class="mono">{{ detail.alertNo || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">状态</span><StatusTag :status="detail.statusLabel" /></div>
        <div class="detail-row"><span class="detail-label">异常类型</span><span>{{ detail.alertType || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">上报人</span><span>{{ detail.reporter || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">上报账号</span><span>{{ detail.reporterName || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">处理人</span><span>{{ detail.handlerName || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">处理时限</span><span class="mono">{{ detail.deadline || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">发生时间</span><span class="mono">{{ detail.occurTime || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">创建时间</span><span class="mono">{{ detail.createTime || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">更新时间</span><span class="mono">{{ detail.updateTime || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">关联作业单</span><span class="mono">{{ detail.workOrderId || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">关联地块</span><span class="mono">{{ detail.plotId || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">坐标</span><span class="mono">{{ coordText }}</span></div>
        <div class="detail-block"><span class="detail-label">现象描述</span><div class="detail-text">{{ detail.description || '—' }}</div></div>
        <div class="detail-block"><span class="detail-label">处理结果</span><div class="detail-text">{{ detail.handleResult || '—' }}</div></div>
        <div class="detail-row"><span class="detail-label">处理账号</span><span>{{ detail.handleBy || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">处理时间</span><span class="mono">{{ detail.handleTime || '—' }}</span></div>
        <div class="detail-block"><span class="detail-label">备注</span><div class="detail-text">{{ detail.remark || '—' }}</div></div>
      </template>
    </div>
  </el-drawer>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { listAgentAlerts, getAgentAlertDetail } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const STATUS_OPTIONS = [
  { value: 'PENDING', label: '待处理' },
  { value: 'PROCESSING', label: '处理中' },
  { value: 'RESOLVED', label: '已处理' },
  { value: 'CLOSED', label: '已关闭' }
]

const loading = ref(false)
const error = ref(null)
const list = ref([])
const total = ref(null)
const page = ref(1)
const size = ref(10)
const status = ref('')

const detailOpen = ref(false)
const detailLoading = ref(false)
const detailError = ref(null)
const detail = ref(null)
const detailId = ref('')

function toError(err) {
  if (err?.status === 403 || err?.code === 403) {
    return { kind: 'forbidden', message: '当前账号没有访问异常工单的权限。' }
  }
  if (err?.raw || /连接异常/.test(err?.message || '')) {
    return { kind: 'network', message: '网络或服务异常，请稍后重试。' }
  }
  return { kind: 'error', message: err?.payload?.msg || err?.message || '加载失败，请稍后重试。' }
}

const emptyDescription = computed(() =>
  status.value
    ? `当前筛选条件下暂无异常工单（${STATUS_OPTIONS.find((s) => s.value === status.value)?.label || status.value}）`
    : '后端暂无异常工单'
)

const coordText = computed(() => {
  const lng = detail.value?.longitude
  const lat = detail.value?.latitude
  if (lng === null || lng === undefined || lat === null || lat === undefined) return '—'
  return `${lng}, ${lat}`
})

async function load() {
  loading.value = true
  error.value = null
  try {
    const res = await listAgentAlerts({ pageNum: page.value, pageSize: size.value, status: status.value })
    list.value = res.list
    total.value = res.total
  } catch (err) {
    list.value = []
    total.value = null
    error.value = toError(err)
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

async function openDetail(row) {
  detailId.value = row.id
  detailOpen.value = true
  detail.value = null
  detailError.value = null
  detailLoading.value = true
  try {
    detail.value = await getAgentAlertDetail(row.id)
  } catch (err) {
    detailError.value = toError(err)
  } finally {
    detailLoading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.alert-tools { display: flex; gap: 8px; align-items: center; }
.panel-pager { padding: 6px 0 0; display: flex; justify-content: flex-end; }
.detail-row { display: flex; gap: 10px; padding: 8px 0; border-bottom: 1px dashed var(--border); font-size: 12.5px; }
.detail-block { padding: 8px 0; border-bottom: 1px dashed var(--border); }
.detail-label { flex: none; width: 84px; color: var(--text-2); font-size: 12px; }
.detail-text { margin-top: 4px; font-size: 12.5px; line-height: 1.7; word-break: break-word; }
.mono { font-variant-numeric: tabular-nums; }
</style>
