<template>
  <div class="dict-panel">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="业务字典 · 属于 field 模块"
      description="本页签维护作物（/crop/getCrop）与作业项（/fieldWork/list）两类业务字典，与「系统字典」页签的 /system/dict/type、/system/dict/data 不是同一数据源，两者互不替代。支持新增、编辑、删除。" />

    <!-- ==================== 作物字典 ==================== -->
    <PanelCard title="作物字典" sub="GET /crop/getCrop · POST /crop/addCrop · POST /crop/updateCrop · DELETE /crop/deleteCrop">
      <template #extra>
        <el-button type="primary" plain size="small" :icon="Plus" @click="openCropCreate">新增作物</el-button>
        <el-button size="small" :icon="Refresh" :loading="crop.loading" @click="loadCrops">刷新</el-button>
      </template>

      <div v-if="crop.error" class="state-block">
        <el-alert type="error" :closable="false" show-icon :title="crop.error" />
        <el-button size="small" @click="loadCrops">重新加载</el-button>
      </div>
      <div v-else v-loading="crop.loading">
        <el-table v-if="crop.list.length" :data="crop.list" size="small" style="width: 100%">
          <el-table-column prop="cropName" label="作物名称" min-width="180" />
          <el-table-column label="作物 ID" min-width="200">
            <template #default="{ row }"><span class="mono">{{ row.id }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openCropEdit(row)">编辑</el-button>
              <el-button link type="danger" size="small" @click="removeCrop(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!crop.loading" description="暂无作物，点击「新增作物」添加" />
      </div>
      <p class="dict-hint">
        删除为逻辑删除（is_deleted = true）：作物不再出现在作物字典与任务创建下拉中，同时停用该作物在 crop_work 的作业项关联；已删除作物不占用名称。
      </p>
    </PanelCard>

    <!-- ==================== 作业项字典 ==================== -->
    <PanelCard class="mt-3" title="作业项字典" sub="GET /fieldWork/list · POST /fieldWork/addWork · POST /fieldWork/updateWork · DELETE /fieldWork/deleteWork">
      <template #extra>
        <el-button type="primary" plain size="small" :icon="Plus" @click="openWorkCreate">新增作业项</el-button>
        <el-button size="small" :icon="Refresh" :loading="work.loading" @click="loadWorks">刷新</el-button>
      </template>

      <div v-if="work.error" class="state-block">
        <el-alert type="error" :closable="false" show-icon :title="work.error" />
        <el-button size="small" @click="loadWorks">重新加载</el-button>
      </div>
      <div v-else v-loading="work.loading">
        <el-table v-if="work.list.length" :data="work.list" size="small" style="width: 100%">
          <el-table-column prop="workName" label="作业项名称" min-width="180" />
          <el-table-column label="作业项 ID" min-width="200">
            <template #default="{ row }"><span class="mono">{{ row.id }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openWorkEdit(row)">编辑</el-button>
              <el-button link type="danger" size="small" @click="removeWork(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!work.loading" description="暂无作业项，点击「新增作业项」添加" />
      </div>
      <p class="dict-hint">
        新增作业项会自动关联当前全部可用作物，任务创建时即可选择；编辑仅修改名称，不影响已有作物关联；删除为逻辑删除并停用 crop_work 关联。
        派单/监控使用的作业类型清单来自独立接口 /fieldWork/listUnique（work_type 表），本页不修改。
      </p>
    </PanelCard>

    <!-- 作物新增/编辑 -->
    <el-dialog v-model="cropDialog.visible" :title="cropDialog.mode === 'create' ? '新增作物' : '编辑作物'" width="420px" destroy-on-close>
      <el-form label-width="84px" @submit.prevent>
        <el-form-item label="作物名称" required>
          <el-input v-model="cropDialog.name" maxlength="30" show-word-limit placeholder="如：冬小麦" @keyup.enter="submitCrop" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="cropDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="cropDialog.saving" @click="submitCrop">保存</el-button>
      </template>
    </el-dialog>

    <!-- 作业项新增/编辑 -->
    <el-dialog v-model="workDialog.visible" :title="workDialog.mode === 'create' ? '新增作业项' : '编辑作业项'" width="420px" destroy-on-close>
      <el-form label-width="96px" @submit.prevent>
        <el-form-item label="作业项名称" required>
          <el-input v-model="workDialog.name" maxlength="30" show-word-limit placeholder="如：播种" @keyup.enter="submitWork" />
        </el-form-item>
      </el-form>
      <p class="dict-hint" style="margin: 0 0 4px 96px">新增后自动关联全部可用作物；派单作业类型仍需在独立类型字典中维护。</p>
      <template #footer>
        <el-button @click="workDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="workDialog.saving" @click="submitWork">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  listCropsFull, addCrop, updateCrop, deleteCropDict,
  listFieldWorkDict, addFieldWorkDict, updateFieldWorkDict, deleteFieldWorkDict
} from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'

/* 统一错误文案：保留后端真实 msg，403 明确标出无权限，不吞掉失败原因。 */
function errText(err, label) {
  const msg = err?.payload?.msg || err?.msg || err?.message || '未知错误'
  if (err?.status === 403 || err?.code === 403) return `${label}失败：当前账号无该接口权限（403），${msg}`
  return `${label}失败：${msg}`
}

/* ---------------- 作物字典 ---------------- */
const crop = reactive({ loading: false, error: '', list: [] })
const cropDialog = reactive({ visible: false, mode: 'create', saving: false, id: '', name: '' })

async function loadCrops() {
  crop.loading = true
  crop.error = ''
  try {
    const rows = await listCropsFull()
    crop.list = Array.isArray(rows) ? rows : []
  } catch (err) {
    crop.list = []
    crop.error = errText(err, '作物字典加载')
  } finally {
    crop.loading = false
  }
}

function openCropCreate() {
  cropDialog.mode = 'create'
  cropDialog.id = ''
  cropDialog.name = ''
  cropDialog.visible = true
}

function openCropEdit(row) {
  cropDialog.mode = 'edit'
  cropDialog.id = row.id
  cropDialog.name = row.cropName || ''
  cropDialog.visible = true
}

async function submitCrop() {
  const name = String(cropDialog.name || '').trim()
  if (!name) {
    ElMessage.warning('请填写作物名称')
    return
  }
  cropDialog.saving = true
  try {
    const msg = cropDialog.mode === 'create'
      ? await addCrop(name)
      : await updateCrop(cropDialog.id, name)
    ElMessage.success(msg || (cropDialog.mode === 'create' ? '作物已新增' : '作物已更新'))
    cropDialog.visible = false
    await loadCrops()
  } catch (err) {
    ElMessage.error(errText(err, '作物保存'))
  } finally {
    cropDialog.saving = false
  }
}

async function removeCrop(row) {
  try {
    await ElMessageBox.confirm(
      `确定删除作物「${row.cropName}」吗？删除后作物不再出现在字典与任务创建下拉中，并停用该作物的作业项关联。`,
      '删除作物',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    const msg = await deleteCropDict(row.id)
    ElMessage.success(msg || '作物已删除')
    await loadCrops()
  } catch (err) {
    ElMessage.error(errText(err, '作物删除'))
  }
}

/* ---------------- 作业项字典 ---------------- */
const work = reactive({ loading: false, error: '', list: [] })
const workDialog = reactive({ visible: false, mode: 'create', saving: false, id: '', name: '' })

async function loadWorks() {
  work.loading = true
  work.error = ''
  try {
    const rows = await listFieldWorkDict()
    work.list = Array.isArray(rows) ? rows : []
  } catch (err) {
    work.list = []
    work.error = errText(err, '作业项字典加载')
  } finally {
    work.loading = false
  }
}

function openWorkCreate() {
  workDialog.mode = 'create'
  workDialog.id = ''
  workDialog.name = ''
  workDialog.visible = true
}

function openWorkEdit(row) {
  workDialog.mode = 'edit'
  workDialog.id = row.id
  workDialog.name = row.workName || ''
  workDialog.visible = true
}

async function submitWork() {
  const name = String(workDialog.name || '').trim()
  if (!name) {
    ElMessage.warning('请填写作业项名称')
    return
  }
  workDialog.saving = true
  try {
    const msg = workDialog.mode === 'create'
      ? await addFieldWorkDict(name)
      : await updateFieldWorkDict(workDialog.id, name)
    ElMessage.success(msg || (workDialog.mode === 'create' ? '作业项已新增' : '作业项已更新'))
    workDialog.visible = false
    await loadWorks()
  } catch (err) {
    ElMessage.error(errText(err, '作业项保存'))
  } finally {
    workDialog.saving = false
  }
}

async function removeWork(row) {
  try {
    await ElMessageBox.confirm(
      `确定删除作业项「${row.workName}」吗？删除后该作业项不再可用，并停用其全部作物关联。`,
      '删除作业项',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    const msg = await deleteFieldWorkDict(row.id)
    ElMessage.success(msg || '作业项已删除')
    await loadWorks()
  } catch (err) {
    ElMessage.error(errText(err, '作业项删除'))
  }
}

/* 供父页面顶部刷新按钮复用，同时刷新作物与作业项两个真实列表。 */
function reloadAll() {
  return Promise.allSettled([loadCrops(), loadWorks()])
}

onMounted(reloadAll)
defineExpose({ reloadAll })
</script>

<style scoped>
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; margin: 8px 0; }
.dict-hint { margin: 8px 0 0; font-size: 11.5px; color: var(--text-3); line-height: 1.6; }
.mono { font-variant-numeric: tabular-nums; }
</style>
