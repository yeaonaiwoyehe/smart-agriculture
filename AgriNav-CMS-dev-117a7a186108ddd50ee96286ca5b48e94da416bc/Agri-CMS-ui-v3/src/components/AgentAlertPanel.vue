<template>
  <PanelCard class="mt-3" title="异常工单">
    <template #extra>
      <div class="alert-tools">
        <el-button type="primary" size="small" :icon="Plus" @click="openCreate">上报异常</el-button>
        <el-select v-model="status" size="small" style="width: 128px" @change="apply">
          <el-option label="全部状态" value="" />
          <el-option v-for="s in STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-button size="small" :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </div>
    </template>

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
          <el-table-column label="操作" width="112" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
              <el-button v-if="canHandle(row)" link type="warning" size="small" @click="openHandle(row)">处理</el-button>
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

  <el-dialog v-model="createOpen" title="上报异常" width="560px" destroy-on-close>
    <el-form label-width="92px">
      <el-form-item label="异常类型" required>
        <el-select v-model="createForm.alertType" style="width: 200px">
          <el-option v-for="t in TYPE_OPTIONS" :key="t" :label="t" :value="t" />
        </el-select>
      </el-form-item>
      <el-form-item label="现象描述" required>
        <el-input v-model="createForm.description" type="textarea" :rows="4" maxlength="800" show-word-limit
          placeholder="请描述异常现象、发生时间与地点" />
      </el-form-item>
      <el-form-item label="关联作业单">
        <el-input v-model="createForm.workOrderId" clearable placeholder="可选，如 WO-20261230-xxxx" />
      </el-form-item>
      <el-form-item label="关联地块">
        <el-select v-model="createForm.plotId" clearable filterable :loading="landsLoading" placeholder="可选，选择地块"
          style="width: 260px">
          <el-option v-for="l in landOptions" :key="l.id" :label="l.name" :value="l.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="发生时间">
        <el-date-picker v-model="createForm.occurTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss"
          format="YYYY-MM-DD HH:mm" placeholder="可选" style="width: 220px" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="createOpen = false">取消</el-button>
      <el-button type="primary" :loading="createSaving" @click="submitCreate">提交上报</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="handleOpen" title="处理异常工单" width="520px" destroy-on-close>
    <div class="handle-target">
      工单：<span class="mono">{{ handleTarget?.alertNo || '—' }}</span>
      <span v-if="handleTarget?.description"> · {{ handleTarget.description }}</span>
    </div>
    <el-form label-width="92px" style="margin-top: 12px">
      <el-form-item label="处理状态" required>
        <el-select v-model="handleForm.status" style="width: 160px">
          <el-option v-for="s in HANDLE_STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="处理结果">
        <el-input v-model="handleForm.handleResult" type="textarea" :rows="4" maxlength="800" show-word-limit
          placeholder="记录处理措施与结果" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="handleOpen = false">取消</el-button>
      <el-button type="primary" :loading="handleSaving" @click="submitHandle">保存处理</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { isAdminUser } from '@/stores/permission'
import {
  handleAgentAlert,
  listAgentAlerts,
  listLands,
  submitAgentAlert,
  getAgentAlertDetail
} from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const STATUS_OPTIONS = [
  { value: 'PENDING', label: '待处理' },
  { value: 'PROCESSING', label: '处理中' },
  { value: 'RESOLVED', label: '已处理' },
  { value: 'CLOSED', label: '已关闭' }
]

const TYPE_OPTIONS = ['设备故障', '定位异常', '作业争议', '陷车', '障碍物', '其他']
const HANDLE_STATUS_OPTIONS = [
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

const createOpen = ref(false)
const createSaving = ref(false)
const landsLoading = ref(false)
const landOptions = ref([])
const createForm = reactive({
  alertType: '其他',
  description: '',
  workOrderId: '',
  plotId: '',
  occurTime: ''
})

const handleOpen = ref(false)
const handleSaving = ref(false)
const handleTarget = ref(null)
const handleForm = reactive({ status: 'RESOLVED', handleResult: '' })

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

function canHandle(row) {
  return isAdminUser() && ['PENDING', 'PROCESSING'].includes(row?.status)
}

async function openCreate() {
  createForm.alertType = '其他'
  createForm.description = ''
  createForm.workOrderId = ''
  createForm.plotId = ''
  createForm.occurTime = ''
  createOpen.value = true
  if (landOptions.value.length) return
  landsLoading.value = true
  try {
    const rows = await listLands()
    landOptions.value = (Array.isArray(rows) ? rows : []).filter((l) => l && l.id && l.name)
      .map((l) => ({ id: String(l.id), name: String(l.name) }))
  } catch (err) {
    landOptions.value = []
  } finally {
    landsLoading.value = false
  }
}

async function submitCreate() {
  if (createSaving.value) return
  if (!createForm.description.trim()) {
    ElMessage.warning('请填写异常现象描述')
    return
  }
  createSaving.value = true
  try {
    const res = await submitAgentAlert({
      alertType: createForm.alertType,
      description: createForm.description,
      workOrderId: createForm.workOrderId,
      plotId: createForm.plotId,
      occurTime: createForm.occurTime
    })
    ElMessage.success(res.alertNo ? `已提交异常工单 ${res.alertNo}` : (res.message || '已提交异常工单'))
    createOpen.value = false
    status.value = ''
    page.value = 1
    await load()
  } catch (err) {
    ElMessage.error(err?.payload?.msg || err?.message || '提交失败，请稍后重试')
  } finally {
    createSaving.value = false
  }
}

function openHandle(row) {
  handleTarget.value = row
  handleForm.status = 'RESOLVED'
  handleForm.handleResult = row.handleResult || ''
  handleOpen.value = true
}

async function submitHandle() {
  if (!handleTarget.value || handleSaving.value) return
  handleSaving.value = true
  try {
    await handleAgentAlert(handleTarget.value.id, {
      status: handleForm.status,
      handleResult: handleForm.handleResult.trim()
    })
    ElMessage.success('已保存处理结果')
    handleOpen.value = false
    await load()
  } catch (err) {
    ElMessage.error(err?.payload?.msg || err?.message || '处理失败，请稍后重试')
  } finally {
    handleSaving.value = false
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
.handle-target { font-size: 13px; line-height: 1.6; color: var(--text-2); word-break: break-word; }
</style>
