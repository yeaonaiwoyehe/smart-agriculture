<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="农机与农机手"
      code="MP-02"
      group="业务管理"
      desc="统一维护农机档案与上架状态，支撑派单匹配；在线与作业统计以后端接口为准。"
    >
      <template #actions>
        <el-button :icon="Plus" @click="openCreate">新增农机</el-button>
        <el-button :icon="Aim" @click="router.push('/monitor')">查看实时位置</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="baseError" type="error" :closable="false" show-icon class="mt-3" :title="baseError">
      <template #default><el-button size="small" type="primary" @click="retryBase">重试</el-button></template>
    </el-alert>
    <el-alert v-if="!baseError && machineTruncated" type="warning" :closable="false" show-icon class="mt-3"
      title="农机数据未完整加载，统计仅基于已加载部分"
      :description="`后端总数 ${machineTotal} 台，已加载 ${allMachines.length} 台`" />

    <div class="grid cols-4">
      <StatCard label="农机总数" :value="baseError ? '—' : machineTotal" unit="台" icon="Van" foot="后端分页总数" />
      <StatCard label="已上架" :value="stats.listed" unit="台" icon="CircleCheck" tone="blue" foot="上架/下架为业务状态，不等同于在线" />
      <StatCard label="在线台数" value="暂无数据" unit="" icon="Connection" foot="后端暂无在线状态接口" />
      <StatCard label="作业状态" value="暂无数据" unit="" icon="VideoPlay" tone="amber" foot="后端暂无实时作业状态接口" />
    </div>

    <!-- 新增 / 编辑农机：契约 multipart，agriculturalMachinery(JSON) + image(可选多文件) -->
    <el-dialog v-model="formVisible" :title="formMode === 'create' ? '新增农机' : '编辑农机'" width="580px" :close-on-click-modal="false">
      <el-alert v-if="formError" type="error" :closable="false" show-icon :title="formError" style="margin-bottom: 10px" />
      <el-alert v-if="cropError" type="warning" :closable="false" show-icon :title="cropError" style="margin-bottom: 10px" />
      <el-form label-width="96px">
        <el-form-item label="农机名称" required><el-input v-model="machineForm.name" maxlength="50" placeholder="请输入农机找活名称" /></el-form-item>
        <el-form-item label="农机类型" required>
          <el-select v-model="machineForm.typeId" filterable placeholder="选择机型" style="width: 100%" :loading="typeLoading">
            <el-option v-for="t in machineTypes" :key="t.id" :label="t.name" :value="t.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="适配作物" required>
          <el-select v-model="machineForm.cropId" multiple filterable placeholder="选择作物（可多选）" style="width: 100%">
            <el-option v-for="c in crops" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="作业区域" required>
          <el-select v-model="machineForm.location" multiple filterable allow-create default-first-option placeholder="选择或输入作业区域" style="width: 100%">
            <el-option v-for="d in locationChoices" :key="d" :label="d" :value="d" />
          </el-select>
        </el-form-item>
        <el-form-item label="运粮车"><el-switch v-model="machineForm.havingGrainCarrier" /></el-form-item>
        <el-form-item label="联系方式" required><el-input v-model="machineForm.phoneNumber" maxlength="20" placeholder="农机发布人联系方式" /></el-form-item>
        <el-form-item label="有效期至" required>
          <el-date-picker v-model="machineForm.endTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="选择到期时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="农机图片" :required="formMode === 'create'">
          <input ref="formImageInput" type="file" accept="image/*" multiple style="display: none" @change="onPickImages" />
          <el-button :icon="Picture" @click="formImageInput?.click()">选择图片</el-button>
          <span class="filter-hint" style="margin-left: 8px">
            {{ imageNames || (formMode === 'create' ? '至少 1 张：后端 Service 校验「图片不得为空」' : '可选：不选则保留后端已有图片') }}
          </span>
        </el-form-item>
        <el-form-item v-if="formMode === 'edit' && existingImages.length">
          <span class="filter-hint">后端已有 {{ existingImages.length }} 张图片，保存时原样提交保留；新选图片会追加。</span>
        </el-form-item>
      </el-form>
      <div class="filter-hint" style="line-height: 1.6">
        字段与后端 AgriculturalMachineryDTO 一致；后端 PUT 会用提交的适配作物、作业区域与图片列表重建关联记录，
        因此编辑时已按列表接口返回的 cropId / location / image 自动回填。
      </div>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="submitMachineForm">{{ formMode === 'create' ? '确认新增' : '保存修改' }}</el-button>
      </template>
    </el-dialog>

    <el-tabs v-model="tab" class="mt-3">
      <el-tab-pane label="农机档案" name="machines">
        <el-alert v-if="tableError" type="error" :closable="false" show-icon class="mb-2" :title="tableError">
          <template #default><el-button size="small" type="primary" @click="loadTable">重试</el-button></template>
        </el-alert>
        <div class="filter-bar">
          <el-input
            v-model="keyword"
            placeholder="搜索名称 / 记录ID"
            clearable
            style="width: 200px"
            @keyup.enter="loadTable"
            @clear="loadTable"
          />
          <div class="seg">
            <button v-for="t in typeOptions" :key="t" :class="{ active: type === t }" @click="type = t">{{ t }}</button>
          </div>
          <span v-if="typeError" class="filter-hint" style="color: var(--el-color-danger)">
            {{ typeError }}<el-button link type="primary" size="small" @click="loadTypes">重试</el-button>
          </span>
          <el-tooltip content="后端未提供农机与片区的归属字段/接口，暂不支持按片区筛选" placement="bottom">
            <el-input disabled placeholder="片区筛选暂不支持" style="width: 148px" />
          </el-tooltip>
          <el-select v-model="listing" placeholder="上架状态" style="width: 118px">
            <el-option v-for="s in listingOptions" :key="s" :label="s" :value="s" />
          </el-select>
          <div class="grow" />
          <span class="filter-hint">共 {{ tableMachines.length }} 台</span>
        </div>

        <PanelCard title="农机档案" sub="点击行查看详情，定位可跳转地图分布" tight>
          <el-table :data="pagedMachines" size="small" row-key="id" style="width: 100%" @row-click="openDetail">
            <el-table-column label="记录ID" width="132" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="cell-main mono">{{ row.id }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="名称" min-width="150" show-overflow-tooltip />
            <el-table-column prop="type" label="类型" width="72" />
            <el-table-column label="地址" width="110" show-overflow-tooltip>
              <template #default="{ row }"><span>{{ row.address || '—' }}</span></template>
            </el-table-column>
            <el-table-column label="在线状态" width="86">
              <template #default="{ row }">
                <StatusTag v-if="row.hasOnlineStatus" :status="row.online ? 'online' : 'offline'" />
                <span v-else class="hint" style="font-size: 11px">暂无数据</span>
              </template>
            </el-table-column>
            <el-table-column label="上架状态" width="80">
              <template #default="{ row }"><StatusTag :status="row.available ? '已上架' : '已下架'" /></template>
            </el-table-column>
            <el-table-column label="作业状态" width="84">
              <template #default="{ row }">
                <StatusTag v-if="row.workStatus" :status="row.workStatus" />
                <span v-else class="hint" style="font-size: 11px">暂无数据</span>
              </template>
            </el-table-column>
            <el-table-column label="今日面积" width="76" align="right">
              <template #default="{ row }"><span class="num">{{ row.todayArea === null ? '—' : `${row.todayArea} 亩` }}</span></template>
            </el-table-column>
            <el-table-column label="效率" width="66" align="right">
              <template #default="{ row }"><span class="num">{{ row.efficiency === null ? '—' : `${row.efficiency} 亩/h` }}</span></template>
            </el-table-column>
            <el-table-column label="操作" width="166">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click.stop="openDetail(row)">详情</el-button>
                <el-button link type="primary" size="small" @click.stop="openEdit(row)">编辑</el-button>
                <el-button v-if="row.available" link type="danger" size="small" @click.stop="takeDown(row)">下架</el-button>
                <el-button link type="primary" size="small" @click.stop="locate(row)">定位</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination
            v-model:current-page="page"
            :page-size="pageSize"
            :total="tableMachines.length"
            layout="total, prev, pager, next"
            small
            background
          />
        </PanelCard>
      </el-tab-pane>

      <el-tab-pane label="地图分布" name="map">
        <PanelCard title="农机实时分布" :sub="`${allMachines.length} 台农机 · 点击图标查看档案`">
          <template #extra><span class="tag green">已上架 {{ stats.listed }} 台（非在线）</span></template>
          <FarmMap :machines="allMachines" :lands="lands" :height="480" @select-machine="openDetail" />
        </PanelCard>
      </el-tab-pane>

      <!-- S13.31 农机类型字典维护 -->
      <el-tab-pane label="农机类型字典" name="types">
        <PanelCard title="农机类型字典" sub="后端 POST /add（仅传 name，强制 status=0）· PUT（id 在 Body，含 status）· DELETE（逻辑停用 status→1）">
          <template #extra>
            <el-button size="small" type="primary" :icon="Plus" @click="openCreateType">新增类型</el-button>
            <el-button size="small" :icon="Refresh" :loading="typeLoading" @click="loadTypeTable">刷新</el-button>
          </template>
          <el-alert v-if="typeError" type="error" :closable="false" show-icon class="mb-2" :title="typeError" />
          <el-empty v-else-if="!typeLoading && !typeRows.length" description="后端暂无农机类型，请先在新增" />
          <el-table v-else :data="typeRows" size="small" border stripe>
            <el-table-column prop="id" label="ID" width="80" />
            <el-table-column prop="name" label="类型名称" min-width="140" />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <span :class="['tag', isTypeDeleted(row.status) ? 'red' : (isTypeActive(row.status) ? 'green' : '')]">
                  {{ typeStatusText(row.status) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120" fixed="right">
              <template #default="{ row }">
                <el-button size="small" link @click="openEditType(row)">编辑</el-button>
                <el-button v-if="isTypeActive(row.status)" size="small" link type="warning" @click="handleDeleteType(row)">停用</el-button>
              </template>
            </el-table-column>
          </el-table>
          <p class="filter-hint mt-2">
            后端 /list 仅返回启用（status=0）记录：停用后该类型将从当前列表移除。
            重新启用能力暂不可用，待后端提供含停用记录的查询接口后再支持。
          </p>
        </PanelCard>
      </el-tab-pane>
    </el-tabs>

    <!-- 农机类型字典 Dialog -->
    <el-dialog v-model="typeDialog" :title="typeForm.id ? '编辑农机类型' : '新增农机类型'" width="420px" destroy-on-close>
      <el-form :model="typeForm" label-width="100px" size="default">
        <el-form-item label="类型名称" required>
          <el-input v-model="typeForm.name" maxlength="50" placeholder="如：联合收割机" />
        </el-form-item>
        <el-form-item v-if="typeForm.id" label="状态">
          <el-switch
            v-model="typeForm.isActive"
            active-text="启用"
            inactive-text="停用"
            inline-prompt
          />
        </el-form-item>
        <el-form-item v-else>
          <span class="filter-hint">新增后默认为启用状态（后端强制 status=0），无需选择。</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="typeDialog = false">取消</el-button>
        <el-button type="primary" :loading="typeSubmitting" @click="submitTypeDialog">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="drawer" title="农机详情" :size="620" destroy-on-close>
      <div v-if="detail" v-loading="detailLoading">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title">{{ detail.name }} · {{ detail.type }}</div>
            <div class="detail-sub">{{ detail.address || '地址未填写' }}</div>
          </div>
          <StatusTag v-if="detail.hasOnlineStatus" :status="detail.online ? 'online' : 'offline'" />
          <StatusTag v-else label="在线状态暂无" status="" />
          <StatusTag :status="detail.available ? '已上架' : '已下架'" />
          <StatusTag v-if="detail.workStatus" :status="detail.workStatus" />
        </div>

        <div class="detail-grid">
          <div class="detail-field"><div class="detail-label">记录ID</div><div class="detail-value mono">{{ detail.id }}</div></div>
          <div class="detail-field"><div class="detail-label">今日作业面积</div><div class="detail-value">{{ detail.todayArea === null ? '暂无数据' : `${detail.todayArea} 亩` }}</div></div>
          <div class="detail-field"><div class="detail-label">作业效率</div><div class="detail-value">{{ detail.efficiency === null ? '暂无数据' : `${detail.efficiency} 亩/小时` }}</div></div>
          <div class="detail-field"><div class="detail-label">累计作业面积</div><div class="detail-value">{{ detail.totalArea === null ? '暂无数据' : `${detail.totalArea} 亩` }}</div></div>
          <div class="detail-field"><div class="detail-label">有效期至</div><div class="detail-value">{{ formatTime(detail.endTime) || '未设置' }}</div></div>
        </div>

        <div v-if="detail.image" class="machine-photo mt-3">
          <el-image
            :src="detail.image"
            :preview-src-list="detail.images && detail.images.length ? detail.images : [detail.image]"
            fit="cover"
            style="width: 100%; height: 150px; border-radius: 10px"
          >
            <template #error><div class="photo-fallback">农机图片暂不可用</div></template>
          </el-image>
          <div class="photo-caption">
            <el-icon><Picture /></el-icon>
            <span>{{ detail.imageSource === 'backend' ? '农机实拍影像 · 来源于后端农机档案' : '本地农机示意图 · 非后端档案图片' }}</span>
          </div>
        </div>

        <FarmMap
          :machines="[detail]"
          :lands="[]"
          :height="180"
          :show-labels="false"
          :show-legend="false"
          class="mt-3"
        />

        <el-tabs v-model="detailTab" class="mt-3">
          <el-tab-pane label="历史作业" name="records">
            <el-table v-if="detail.records && detail.records.length" :data="detail.records" size="small">
              <el-table-column prop="id" label="作业单号" width="128" />
              <el-table-column prop="landName" label="地块" min-width="110" />
              <el-table-column prop="date" label="日期" width="90" />
              <el-table-column label="面积" width="72" align="right">
                <template #default="{ row }"><span class="num">{{ row.area }} 亩</span></template>
              </el-table-column>
              <el-table-column label="状态" width="76">
                <template #default="{ row }"><StatusTag :status="row.status" /></template>
              </el-table-column>
            </el-table>
            <div v-else class="empty">暂无历史作业记录</div>
          </el-tab-pane>
          <el-tab-pane label="维保信息" name="maint">
            <div class="detail-grid">
              <div class="detail-field"><div class="detail-label">购置日期</div><div class="detail-value">{{ detail.purchase || '暂无数据' }}</div></div>
              <div class="detail-field"><div class="detail-label">下次维保</div><div class="detail-value">{{ detail.maintainAt || '暂无数据' }}</div></div>
              <div class="detail-field"><div class="detail-label">燃油余量</div><div class="detail-value">{{ detail.fuel === null ? '暂无数据' : `${detail.fuel}%` }}</div></div>
              <div class="detail-field"><div class="detail-label">当前位置</div><div class="detail-value mono">{{ posText(detail.pos) }}</div></div>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
      <template #footer>
        <el-button @click="drawer = false">关闭</el-button>
        <el-button type="primary" @click="goTracks">查看轨迹</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Aim, Picture, Plus, Refresh } from '@element-plus/icons-vue'
import { listMachines, listLands, getMachine, listMachineTypes, createMachine, updateMachine, takeDownMachine, addMachineType, updateMachineType, deleteMachineType, MACHINE_TYPE_STATUS } from '@/services/api'
import { listCrops } from '@/api/crop'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'

const router = useRouter()
const loading = ref(false)
const tab = ref('machines')

const allMachines = ref([])
const tableMachines = ref([])
const baseError = ref('')
const tableError = ref('')
const machineTotal = ref(0)
const machineTruncated = ref(false)
const lands = ref([])
const machineTypes = ref([])
const typeRows = computed(() => machineTypes.value)
const typeLoading = ref(false)
const typeError = ref('')
/* S13.31 农机类型字典 Dialog */
const typeDialog = ref(false)
const typeSubmitting = ref(false)
const typeForm = reactive({ id: '', name: '', isActive: true })
const crops = ref([])
/* 作物字典为空/失败时明确提示：农机 DTO 的 cropId 为必填，字典为空会直接阻塞新增与编辑 */
const cropError = ref('')
/* 机型筛选使用后端 /agriculturalMachineryType/list 的真实字典；请求失败时不回退虚构选项 */
const typeOptions = computed(() => ['全部', ...machineTypes.value.map((t) => t.name).filter(Boolean)])
const type = ref('全部')
const listing = ref('全部')
const listingOptions = ['全部', '已上架', '已下架']
const keyword = ref('')
const page = ref(1)
const pageSize = ref(6)

const drawer = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailTab = ref('records')

const stats = computed(() => {
  const total = allMachines.value.length
  return {
    total,
    listed: allMachines.value.filter((m) => m.available).length
  }
})
/* 作业区域预设来自后端真实 location 字段（List<String>），不再用地址推断的片区值 */
const locationChoices = computed(() => [
  ...new Set(allMachines.value.flatMap((m) => (Array.isArray(m.location) ? m.location : [])).filter(Boolean))
])

/* ---------- 农机档案维护（S13.5）----------
 * 新增 POST /agriculturalMachinery/add（home:agriculturalMachinery:add）
 * 编辑 PUT  /agriculturalMachinery（home:agriculturalMachinery:update，DTO 必须含 id）
 * 下架 DELETE /agriculturalMachinery/{id}（home:agriculturalMachinery:remove，单台，非 /signOut/{username}）
 */
const formVisible = ref(false)
const formMode = ref('create')
const formSaving = ref(false)
const formError = ref('')
const formImageInput = ref(null)
const formImages = ref([])
const imageNames = ref('')
/* 后端 AgriculturalMachineryVO.image 是 URL 列表：编辑时必须回传，否则后端会删除全部影像记录 */
const existingImages = ref([])
const editingId = ref('')
const machineForm = reactive({
  name: '', typeId: null, cropId: [], location: [], havingGrainCarrier: false,
  phoneNumber: '', endTime: ''
})
function resetMachineForm() {
  Object.assign(machineForm, {
    name: '', typeId: null, cropId: [], location: [], havingGrainCarrier: false,
    phoneNumber: '', endTime: ''
  })
  formImages.value = []
  imageNames.value = ''
  existingImages.value = []
  formError.value = ''
  editingId.value = ''
}
async function loadTypes() {
  typeLoading.value = true
  typeError.value = ''
  try {
    const { rows } = await listMachineTypes({ pageSize: 200 })
    machineTypes.value = rows
    if (!rows.length) typeError.value = '后端返回 0 条机型，请在农机类型表维护后再筛选'
  } catch (e) {
    machineTypes.value = []
    typeError.value = `机型字典加载失败：${e?.message || '未知错误'}`
  } finally {
    typeLoading.value = false
  }
}

/* ---------- S13.31 农机类型字典 CRUD ---------- */
function loadTypeTable() { return loadTypes() }

/* 后端 status 为 Integer：0=启用（NOT_DELETED）、1=停用（DELETED）。兼容数字字符串；未知值不误判为启用。 */
function isTypeActive(status) { return Number(status) === MACHINE_TYPE_STATUS.NOT_DELETED }
function isTypeDeleted(status) { return Number(status) === MACHINE_TYPE_STATUS.DELETED }
function typeStatusText(status) {
  if (isTypeActive(status)) return '启用'
  if (isTypeDeleted(status)) return '已停用'
  return '未知'
}

function openCreateType() {
  typeForm.id = ''
  typeForm.name = ''
  typeForm.isActive = true
  typeDialog.value = true
}

function openEditType(row) {
  typeForm.id = row.id
  typeForm.name = row.name
  // 编辑回显真实状态：停用记录默认仍为停用，保存不会误启用。
  typeForm.isActive = isTypeActive(row.status)
  typeDialog.value = true
}

async function submitTypeDialog() {
  if (!typeForm.name?.trim()) { ElMessage.warning('请填写类型名称'); return }
  typeSubmitting.value = true
  try {
    // 新增：后端强制 NOT_DELETED，仅提交 name；编辑：id 在 Body，status 传 Integer 0/1。
    const msg = typeForm.id
      ? await updateMachineType(
          typeForm.id,
          typeForm.name.trim(),
          typeForm.isActive ? MACHINE_TYPE_STATUS.NOT_DELETED : MACHINE_TYPE_STATUS.DELETED
        )
      : await addMachineType(typeForm.name.trim())
    ElMessage.success(msg || '保存成功')
    typeDialog.value = false
    await loadTypeTable()
  } catch (e) {
    // 失败保留 Dialog 与输入，不自动重试。
    ElMessage.error(`保存失败：${e.message || '未知错误'}`)
  } finally {
    typeSubmitting.value = false
  }
}

async function handleDeleteType(row) {
  try {
    await ElMessageBox.confirm(
      `确定停用农机类型「${row.name}」吗？此操作调用真实 DELETE 接口，后端将 status 置为 1（逻辑停用），而非物理删除。`,
      '停用确认',
      { type: 'warning', confirmButtonText: '确认停用', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await deleteMachineType(row.id)
    ElMessage.success(msg || '已停用')
    await loadTypeTable()
  } catch (e) {
    ElMessage.error(`停用失败：${e.message || '未知错误'}`)
  }
}

async function loadCrops() {
  cropError.value = ''
  try {
    const res = await listCrops()
    crops.value = (res?.data || [])
      .map((c) => ({ id: String(c.id), name: c.name || c.cropName || '' }))
      .filter((c) => c.id && c.name)
    if (!crops.value.length) {
      cropError.value = '后端作物字典 /crop/getCrop 返回 0 条，适配作物无可选项，提交会被 DTO 校验阻塞；需后端修复作物字典后重试。'
    }
  } catch (e) {
    crops.value = []
    cropError.value = `作物字典加载失败，新增/编辑农机时无法选择作物：${e?.message || '未知错误'}`
    ElMessage.warning(cropError.value)
  }
}
function openCreate() {
  resetMachineForm()
  formMode.value = 'create'
  formVisible.value = true
  if (!crops.value.length) loadCrops()
  if (!machineTypes.value.length) loadTypes()
}
function openEdit(row) {
  resetMachineForm()
  formMode.value = 'edit'
  editingId.value = row?.id || ''
  formVisible.value = true
  if (!crops.value.length) loadCrops()
  if (!machineTypes.value.length) loadTypes()
  const raw = row?.raw || row || {}
  existingImages.value = Array.isArray(raw.image) ? raw.image.filter(Boolean) : []
  const toLocal = (v) => (typeof v === 'string' && v.includes('T') ? v.replace('T', ' ').slice(0, 19) : (v || ''))
  Object.assign(machineForm, {
    name: raw.name || row?.name || '',
    typeId: raw.typeId ? String(raw.typeId) : null,
    cropId: Array.isArray(raw.cropId) ? raw.cropId.map(String) : (raw.cropId ? [String(raw.cropId)] : []),
    location: Array.isArray(raw.location) ? raw.location : [],
    havingGrainCarrier: raw.havingGrainCarrier === true || raw.havingGrainCarrier === 1,
    phoneNumber: raw.phoneNumber || '',
    endTime: toLocal(raw.endTime)
  })
}
function onPickImages(e) {
  const files = Array.from(e?.target?.files || [])
  formImages.value = files
  imageNames.value = files.map((f) => f.name).join('、')
}
function validateMachineForm() {
  if (!machineForm.name.trim()) return '请填写农机名称'
  if (!machineForm.typeId) return '请选择农机类型（来自后端机型字典）'
  if (!machineForm.cropId.length) {
    return crops.value.length ? '请至少选择一个适配作物' : '后端作物字典为空，无法选择适配作物，暂不能提交'
  }
  if (!machineForm.location.length) return '请至少选择一个作业区域'
  if (!machineForm.phoneNumber.trim()) return '请填写联系方式'
  if (!machineForm.endTime) return '请选择有效期'
  // POST /agriculturalMachinery/add 的 Service 强制校验图片不得为空（Controller 的 required=false 不代表可空）
  if (formMode.value === 'create' && !formImages.value.length) return '请至少上传一张农机图片（后端校验图片不得为空）'
  return ''
}
async function submitMachineForm() {
  if (formSaving.value) return
  const err = validateMachineForm()
  if (err) { formError.value = err; return }
  formSaving.value = true
  formError.value = ''
  const dto = {
    name: machineForm.name.trim(),
    typeId: machineForm.typeId,
    cropId: machineForm.cropId.map((v) => Number(v)),
    location: machineForm.location,
    havingGrainCarrier: machineForm.havingGrainCarrier,
    phoneNumber: machineForm.phoneNumber.trim(),
    endTime: machineForm.endTime
  }
  if (formMode.value === 'edit') {
    dto.id = editingId.value
    // 后端 PUT 会先删除该农机全部影像再按 image 列表重建：不回传已有 URL 会导致图片被清空
    if (existingImages.value.length) dto.image = existingImages.value
  }
  try {
    const msg = formMode.value === 'create'
      ? await createMachine(dto, formImages.value)
      : await updateMachine(dto, formImages.value)
    ElMessage.success(msg)
    formVisible.value = false
    await loadBase()
    await loadTable()
  } catch (e) {
    const m = e?.payload?.msg || e?.message || '未知错误'
    const perm = formMode.value === 'create' ? 'home:agriculturalMachinery:add' : 'home:agriculturalMachinery:update'
    formError.value = /403|无权限|Forbidden|权限/i.test(m) ? `无权限（${perm}）：${m}` : m
  } finally {
    formSaving.value = false
  }
}
async function takeDown(row) {
  try {
    await ElMessageBox.confirm(
      `确认下架农机「${row.name}」？后端单台下架接口会将档案置为下架状态，使其不再进入派单候选；不是按机手清退。`,
      '下架农机',
      { type: 'warning', confirmButtonText: '确认下架', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await takeDownMachine(row.id)
    ElMessage.success(msg)
    await loadBase()
    await loadTable()
  } catch (e) {
    const m = e?.payload?.msg || e?.message || '未知错误'
    ElMessage.error(/403|无权限|Forbidden|权限/i.test(m) ? `无权限（home:agriculturalMachinery:remove）：${m}` : `下架失败：${m}`)
  }
}
const pagedMachines = computed(() => tableMachines.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value))

const posText = (pos) => (Array.isArray(pos) && pos.length >= 2 ? `${pos[0]}, ${pos[1]}` : '暂无定位数据')
/* 后端 LocalDateTime 以 ISO 字符串返回（2026-12-31T18:00:00），详情按可读格式展示，不改动提交值 */
const formatTime = (v) => (typeof v === 'string' && v.includes('T') ? v.replace('T', ' ').slice(0, 16) : (v || ''))

async function loadBase() {
  loading.value = true
  baseError.value = ''
  // 农机与地块互不依赖：用 allSettled，避免地块接口不可用时拖垮整页农机档案
  const [ms, ls] = await Promise.allSettled([listMachines(), listLands()])
  if (ms.status === 'fulfilled') {
    allMachines.value = ms.value || []
    machineTotal.value = ms.value?.__total ?? allMachines.value.length
    machineTruncated.value = !!ms.value?.__truncated
  } else {
    allMachines.value = []
    machineTotal.value = 0
    machineTruncated.value = false
    baseError.value = `农机列表加载失败：${ms.reason?.message || '未知错误'}`
  }
  if (ls.status === 'fulfilled') lands.value = ls.value || []
  else lands.value = []
  loading.value = false
}
async function loadTable() {
  tableError.value = ''
  try {
    const rows = await listMachines({
      type: type.value,
      keyword: keyword.value.trim()
    })
    // 上架/下架是真实业务状态；在线/作业状态后端未提供，不参与筛选
    tableMachines.value = listing.value === '全部'
      ? rows
      : rows.filter((m) => (listing.value === '已上架' ? m.available : !m.available))
  } catch (e) {
    tableMachines.value = []
    tableError.value = `农机档案加载失败：${e.message}`
  }
  page.value = 1
}
async function retryBase() {
  await loadBase()
  await loadTable()
}
onMounted(async () => {
  await Promise.allSettled([loadTypes(), loadCrops()])
  await loadBase()
  await loadTable()
})
watch([type, listing], loadTable)

async function openDetail(row) {
  if (!row) return
  detailTab.value = 'records'
  drawer.value = true
  detailLoading.value = true
  try {
    detail.value = await getMachine(row.id)
    if (!detail.value) ElMessage.warning('未查询到该农机档案')
  } catch (e) {
    detail.value = null
    ElMessage.error(`农机详情加载失败：${e.message}`)
  } finally {
    detailLoading.value = false
  }
}

function locate(row) {
  tab.value = 'map'
  if (Array.isArray(row.pos)) {
    ElMessage.success(`已在分布地图定位 ${row.name}（${row.address || '地址未填写'}）`)
  } else {
    ElMessage.warning(`${row.name} 暂无定位数据：后端未提供经纬度，地图不会生成示意位置`)
  }
}

function goTracks() {
  if (!detail.value) return
  // 后端轨迹只按手机号关联，没有 machineId 字段，无法按当前农机过滤
  ElMessage.info('已跳转「轨迹与面积核算」；后端轨迹仅按手机号关联，暂不支持按农机 ID 过滤')
  router.push('/workorders')
}
</script>

<style scoped>
:deep(.el-table .el-button.is-link) {
  font-size: 11.5px;
  padding: 0;
}
.photo-fallback {
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  background: var(--surface-2);
  color: var(--text-3);
  font-size: 12px;
}
.photo-caption {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--text-3);
}
</style>
