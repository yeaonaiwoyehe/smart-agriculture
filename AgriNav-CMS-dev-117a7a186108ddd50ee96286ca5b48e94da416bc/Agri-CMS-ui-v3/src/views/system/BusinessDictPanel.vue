<template>
  <div class="dict-panel">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="业务字典 · 属于 field 模块"
      description="本页签只展示作物（/crop/getCrop）与作业项（/fieldWork/list）两类业务字典，与「系统字典」页签的 /system/dict/type、/system/dict/data 不是同一数据源，两者互不替代。" />
    <el-alert class="mb-2" type="warning" :closable="false" show-icon title="字典写操作已按后端风险收口"
      description="后端 is_deleted 语义与建表默认值/演示数据存在冲突，且作业项编辑会停用该作业项的全部作物关联。当前仅开放真实列表查询与删除，新增/编辑暂不开放，待后端确认契约后恢复。" />

    <!-- ==================== 作物字典 ==================== -->
    <PanelCard title="作物字典" sub="GET /crop/getCrop · DELETE /crop/deleteCrop?cropId=">
      <template #extra>
        <el-button size="small" :icon="Refresh" :loading="crop.loading" @click="loadCrops">刷新</el-button>
      </template>

      <el-alert class="mb-2" type="info" :closable="false" show-icon title="作物新增 / 编辑暂不开放"
        description="后端 getCrop 以 is_deleted = TRUE 作为可用条件，而 crop 表默认值与演示数据均为 FALSE，新增后的记录不会出现在该列表中；updateCrop 在 is_deleted 为 TRUE 时会停用该作物的全部作业项关联。语义需后端确认后再开放。" />

      <div v-if="crop.error" class="state-block">
        <el-alert type="error" :closable="false" show-icon :title="crop.error" />
        <el-button size="small" @click="loadCrops">重新加载</el-button>
      </div>
      <div v-else v-loading="crop.loading">
        <el-table v-if="crop.list.length" :data="crop.list" size="small" style="width: 100%">
          <el-table-column prop="cropName" label="作物名称" min-width="160" />
          <el-table-column label="作物 ID" min-width="200">
            <template #default="{ row }"><span class="mono">{{ row.id }}</span></template>
          </el-table-column>
          <el-table-column label="is_deleted" width="110">
            <template #default="{ row }"><span class="mono">{{ String(row.isDeleted) }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="90">
            <template #default="{ row }">
              <el-button link type="danger" size="small" @click="removeCrop(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!crop.loading" description="后端未返回作物（getCrop 以 is_deleted = TRUE 过滤）" />
      </div>
      <p class="dict-hint">
        is_deleted 为后端原始值，前端不做反转判断：建表默认 FALSE 表示未删除，但 getCrop 以 TRUE 作为可用条件，需后端确认。
        删除调用 deleteCrop，后端会把 is_deleted 置为 FALSE 并同步停用该作物的 crop_work 关联。
      </p>
    </PanelCard>

    <!-- ==================== 作业项字典 ==================== -->
    <PanelCard class="mt-3" title="作业项字典" sub="GET /fieldWork/list · DELETE /fieldWork/deleteWork?workId=">
      <template #extra>
        <el-button size="small" :icon="Refresh" :loading="work.loading" @click="loadWorks">刷新</el-button>
      </template>

      <el-alert class="mb-2" type="warning" :closable="false" show-icon title="作业项新增 / 编辑暂不开放"
        description="POST /fieldWork/addWork 同时声明两个 @RequestBody，契约冲突；POST /fieldWork/updateWork 在 isDeleted=false 时会把该作业项在 crop_work 的关联全部置为不可用，属破坏性副作用。前端不提供新增与编辑入口，也不允许其他入口调用该接口。" />

      <div v-if="work.error" class="state-block">
        <el-alert type="error" :closable="false" show-icon :title="work.error" />
        <el-button size="small" @click="loadWorks">重新加载</el-button>
      </div>
      <div v-else v-loading="work.loading">
        <el-table v-if="work.list.length" :data="work.list" size="small" style="width: 100%">
          <el-table-column prop="workName" label="作业项名称" min-width="160" />
          <el-table-column label="作业项 ID" min-width="200">
            <template #default="{ row }"><span class="mono">{{ row.id }}</span></template>
          </el-table-column>
          <el-table-column label="is_deleted" width="110">
            <template #default="{ row }"><span class="mono">{{ String(row.isDeleted) }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="90">
            <template #default="{ row }">
              <el-button v-if="!row.isDeleted" link type="danger" size="small" @click="removeWork(row)">删除</el-button>
              <span v-else class="dict-hint">不可操作</span>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!work.loading" description="后端暂无作业项记录" />
      </div>
      <p class="dict-hint">
        /fieldWork/list 返回 work 表全量记录（后端未按 is_deleted 过滤），与 /fieldWork/listUnique 返回的唯一 WorkType 类型字典不是同一接口。
        删除调用 deleteWork，后端会将该作业项在 crop_work 的关联置为不可用；work.is_deleted 的写入值（FALSE）与删除语义存在冲突，删除后记录可能仍出现在列表中。
      </p>
    </PanelCard>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { listCropsFull, deleteCropDict, listFieldWorkDict, deleteFieldWorkDict } from '@/services/api'
import PanelCard from '@/components/PanelCard.vue'

/* 统一错误文案：保留后端真实 msg，403 明确标出无权限，不吞掉失败原因。 */
function errText(err, label) {
  const msg = err?.payload?.msg || err?.message || '未知错误'
  if (err?.status === 403 || err?.code === 403) return `${label}失败：当前账号无该接口权限（403），${msg}`
  return `${label}失败：${msg}`
}

/* ---------------- 作物字典（只读 + 删除） ---------------- */
const crop = reactive({ loading: false, error: '', list: [] })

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

async function removeCrop(row) {
  try {
    await ElMessageBox.confirm(
      `确定删除作物「${row.cropName}」吗？后端 deleteCrop 会把 is_deleted 置为 FALSE，并同步停用该作物在 crop_work 的全部作业项关联。`,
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

/* ---------------- 作业项字典（只读 + 删除） ---------------- */
const work = reactive({ loading: false, error: '', list: [] })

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

async function removeWork(row) {
  try {
    await ElMessageBox.confirm(
      `确定删除作业项「${row.workName}」吗？后端 deleteWork 会将该作业项在 crop_work 的关联全部置为不可用；work.is_deleted 写入值与删除语义存在冲突，删除后该记录可能仍出现在列表中。`,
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
</style>
