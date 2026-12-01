<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="农机与农机手"
      code="MP-02"
      group="业务管理"
      desc="统一维护农机档案、机手资质与实时状态，支撑派单匹配、效率评估与合作农机协同管理。"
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
      <el-form label-width="96px">
        <el-form-item label="农机名称" required><el-input v-model="machineForm.name" maxlength="50" placeholder="如：东方红 LX-2204" /></el-form-item>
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
          <el-select v-model="machineForm.location" multiple filterable allow-create default-first-option placeholder="选择或输入片区" style="width: 100%">
            <el-option v-for="d in districtChoices" :key="d" :label="d" :value="d" />
          </el-select>
        </el-form-item>
        <el-form-item label="运粮车"><el-switch v-model="machineForm.havingGrainCarrier" /></el-form-item>
        <el-form-item label="联系电话" required><el-input v-model="machineForm.phoneNumber" maxlength="20" placeholder="机手联系电话" /></el-form-item>
        <el-form-item label="有效期至" required>
          <el-date-picker v-model="machineForm.endTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="选择到期时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="农机图片">
          <input ref="formImageInput" type="file" accept="image/*" multiple style="display: none" @change="onPickImages" />
          <el-button :icon="Picture" @click="formImageInput?.click()">选择图片</el-button>
          <span class="filter-hint" style="margin-left: 8px">{{ imageNames || '可选，后端 image 参数非必填' }}</span>
        </el-form-item>
      </el-form>
      <div class="filter-hint" style="line-height: 1.6">
        字段与后端 AgriculturalMachineryDTO 一致；列表未返回的字段（作物/区域/电话/有效期）在编辑时需重新选择后保存。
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
            placeholder="搜索编号 / 型号 / 机手"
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
          <el-select v-model="district" placeholder="片区" style="width: 118px">
            <el-option v-for="d in districtOptions" :key="d" :label="d" :value="d" />
          </el-select>
          <el-select v-model="listing" placeholder="上架状态" style="width: 118px">
            <el-option v-for="s in listingOptions" :key="s" :label="s" :value="s" />
          </el-select>
          <div class="grow" />
          <span class="filter-hint">共 {{ tableMachines.length }} 台</span>
        </div>

        <PanelCard title="农机档案" sub="合作农机以标签标注，定位可跳转地图分布" tight>
          <el-table :data="pagedMachines" size="small" row-key="id" style="width: 100%" @row-click="openDetail">
            <el-table-column label="编号" width="98">
              <template #default="{ row }">
                <span class="cell-main">{{ row.code }}</span>
                <span v-if="isCollab(row.id)" class="tag lime no-dot collab">合作</span>
              </template>
            </el-table-column>
            <el-table-column prop="model" label="型号" min-width="150" show-overflow-tooltip />
            <el-table-column prop="type" label="类型" width="72" />
            <el-table-column prop="district" label="片区" width="82" />
            <el-table-column prop="operatorName" label="关联机手" width="82" />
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
              <template #default="{ row }"><span class="num">{{ row.todayArea }} 亩</span></template>
            </el-table-column>
            <el-table-column label="效率" width="66" align="right">
              <template #default="{ row }"><span class="num">{{ row.efficiency }} 亩/h</span></template>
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

      <el-tab-pane label="农机手" name="operators">
        <div class="filter-bar">
          <el-input v-model="operatorKeyword" placeholder="搜索姓名 / 电话" clearable style="width: 220px" />
          <div class="grow" />
          <span class="filter-hint">共 {{ filteredOperators.length }} 名机手</span>
        </div>
        <PanelCard title="农机手档案" sub="证书等级与累计作业量来自业务库" tight>
          <el-alert
            v-if="operatorUnavailable"
            type="warning"
            :closable="false"
            show-icon
            title="农机手档案暂不可用"
            :description="operatorUnavailable"
            class="mb-2"
          />
          <el-table :data="filteredOperators" size="small" style="width: 100%">
            <el-table-column prop="name" label="姓名" width="80">
              <template #default="{ row }"><span class="cell-main">{{ row.name }}</span></template>
            </el-table-column>
            <el-table-column prop="phone" label="电话" width="118" />
            <el-table-column prop="district" label="片区" width="92" />
            <el-table-column prop="machineId" label="绑定农机" width="90" />
            <el-table-column label="评分" width="72">
              <template #default="{ row }"><span class="num strong">{{ row.rating }}</span></template>
            </el-table-column>
            <el-table-column label="累计作业量" min-width="102" align="right">
              <template #default="{ row }"><span class="num">{{ row.workload }} 亩</span></template>
            </el-table-column>
            <el-table-column label="证书" width="70">
              <template #default="{ row }"><span class="tag blue no-dot">{{ row.cert }} 级</span></template>
            </el-table-column>
            <el-table-column label="今日工时" width="86" align="right">
              <template #default="{ row }"><span class="num">{{ row.todayHours }} h</span></template>
            </el-table-column>
            <el-table-column label="状态" width="76">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
          </el-table>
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
        <PanelCard title="农机类型字典" sub="后端 POST /add · PUT（id 在 Body）· DELETE（逻辑停用 status→1）· 重新启用走 PUT status=0">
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
            <el-table-column label="操作" width="170" fixed="right">
              <template #default="{ row }">
                <el-button size="small" link @click="openEditType(row)">编辑</el-button>
                <el-button v-if="isTypeActive(row.status)" size="small" link type="warning" @click="handleDeleteType(row)">停用</el-button>
                <el-button v-else-if="isTypeDeleted(row.status)" size="small" link type="success" @click="handleReactivateType(row)">启用</el-button>
              </template>
            </el-table-column>
          </el-table>
          <p class="filter-hint mt-2">
            后端 /list 仅返回启用（status=0）记录：停用后该类型将从本列表移除。
            「启用」按钮仅在后端返回已停用记录时出现；当前契约下重新启用需后端提供含停用记录的列表接口。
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
        <el-form-item label="状态">
          <el-switch
            v-model="typeForm.isActive"
            active-text="启用"
            inactive-text="停用"
            inline-prompt
          />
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
            <div class="detail-title">{{ detail.code }} · {{ detail.model }}</div>
            <div class="detail-sub">{{ detail.type }} · {{ detail.district }} · 关联机手 {{ detail.operatorName }}</div>
          </div>
          <StatusTag v-if="detail.hasOnlineStatus" :status="detail.online ? 'online' : 'offline'" />
          <StatusTag v-else label="在线状态暂无" status="" />
          <StatusTag :status="detail.available ? '已上架' : '已下架'" />
          <StatusTag v-if="detail.workStatus" :status="detail.workStatus" />
        </div>

        <div class="detail-grid">
          <div class="detail-field"><div class="detail-label">农机编号</div><div class="detail-value mono">{{ detail.id }}</div></div>
          <div class="detail-field"><div class="detail-label">当前地块</div><div class="detail-value">{{ detail.landName }}</div></div>
          <div class="detail-field"><div class="detail-label">今日作业面积</div><div class="detail-value">{{ detail.todayArea }} 亩</div></div>
          <div class="detail-field"><div class="detail-label">作业效率</div><div class="detail-value">{{ detail.efficiency }} 亩/小时</div></div>
          <div class="detail-field"><div class="detail-label">累计作业面积</div><div class="detail-value">{{ detail.totalArea }} 亩</div></div>
          <div class="detail-field"><div class="detail-label">最后上报</div><div class="detail-value">{{ detail.lastActive }}</div></div>
        </div>

        <div class="operator-card mt-3">
          <div class="operator-avatar">{{ (operator?.name || detail.operatorName || detail.phone || '机').slice(0, 1) }}</div>
          <div style="min-width: 0">
            <div v-if="operator || detail.operatorName" class="strong" style="font-size: 12.5px">{{ operator?.name || detail.operatorName }}</div>
            <div v-else class="strong" style="font-size: 12.5px">农机手档案待补充</div>
            <div class="hint" style="font-size: 11px">
              <template v-if="operator">{{ operator.phone }} · {{ operator.district }} · 评分 {{ operator.rating }} · {{ operator.cert }} 级证书</template>
              <template v-else>后端未提供农机手档案接口{{ detail.phone ? ` · 发布联系方式 ${detail.phone}` : '' }}</template>
            </div>
          </div>
          <el-button v-if="operator" text size="small" style="margin-left: auto" @click="viewOperator">机手档案</el-button>
        </div>

        <div v-if="detail.image" class="machine-photo mt-3">
          <el-image
            :src="detail.image"
            :preview-src-list="[detail.image]"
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
              <div class="detail-field"><div class="detail-label">购置日期</div><div class="detail-value">{{ detail.purchase }}</div></div>
              <div class="detail-field"><div class="detail-label">下次维保</div><div class="detail-value">{{ detail.maintainAt }}</div></div>
              <div class="detail-field"><div class="detail-label">燃油余量</div><div class="detail-value">{{ detail.fuel }}%</div></div>
              <div class="detail-field"><div class="detail-label">当前位置</div><div class="detail-value mono">{{ posText(detail.pos) }}</div></div>
            </div>
            <div class="hint-line mt-2">
              <el-icon :size="13"><Tools /></el-icon>
              <span>维保到期前 7 天将推送提醒至机手与片区队长，逾期未保养自动限制派单。</span>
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
import { listMachines, listOperators, listLands, getMachine, listMachineTypes, createMachine, updateMachine, takeDownMachine, addMachineType, updateMachineType, deleteMachineType, MACHINE_TYPE_STATUS } from '@/services/api'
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
const operators = ref([])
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
/* 机型筛选使用后端 /agriculturalMachineryType/list 的真实字典；请求失败时不回退虚构选项 */
const typeOptions = computed(() => ['全部', ...machineTypes.value.map((t) => t.name).filter(Boolean)])
const type = ref('全部')
const district = ref('全部')
const listing = ref('全部')
const listingOptions = ['全部', '已上架', '已下架']
const keyword = ref('')
const page = ref(1)
const pageSize = ref(6)

const operatorKeyword = ref('')
const operatorUnavailable = ref('')
const drawer = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailTab = ref('records')
const COLLAB = ['NJ-004', 'NJ-008']

const stats = computed(() => {
  const total = allMachines.value.length
  return {
    total,
    listed: allMachines.value.filter((m) => m.available).length
  }
})
const districtOptions = computed(() => ['全部', ...new Set(allMachines.value.map((m) => m.district))])
const districtChoices = computed(() => [...new Set(allMachines.value.map((m) => m.district).filter((d) => d && d !== '全部'))])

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

async function handleReactivateType(row) {
  try {
    await ElMessageBox.confirm(
      `确定重新启用农机类型「${row.name}」吗？此操作调用真实 PUT 接口，将 status 置为 0（启用）。`,
      '启用确认',
      { type: 'warning', confirmButtonText: '确认启用', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await updateMachineType(row.id, row.name, MACHINE_TYPE_STATUS.NOT_DELETED)
    ElMessage.success(msg || '已重新启用')
    await loadTypeTable()
  } catch (e) {
    ElMessage.error(`启用失败：${e.message || '未知错误'}`)
  }
}
async function loadCrops() {
  try {
    const res = await listCrops()
    crops.value = (res?.data || []).map((c) => ({ id: String(c.id), name: c.name || c.cropName || '' }))
  } catch (e) {
    crops.value = []
    ElMessage.warning(`作物字典加载失败，新增农机时无法选择作物：${e?.message || '未知错误'}`)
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
  if (!machineForm.cropId.length) return '请至少选择一个适配作物'
  if (!machineForm.location.length) return '请至少选择一个作业区域'
  if (!machineForm.phoneNumber.trim()) return '请填写联系电话'
  if (!machineForm.endTime) return '请选择有效期'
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
  if (formMode.value === 'edit') dto.id = editingId.value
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
const filteredOperators = computed(() => {
  const k = operatorKeyword.value.trim()
  if (!k) return operators.value
  return operators.value.filter((o) => o.name.includes(k) || o.phone.includes(k))
})
const operator = computed(() => operators.value.find((o) => o.id === detail.value?.operatorId))

const isCollab = (id) => COLLAB.includes(id)
const posText = (pos) => (Array.isArray(pos) && pos.length >= 2 ? `${pos[0]}, ${pos[1]}` : '暂无定位数据')

async function loadBase() {
  loading.value = true
  baseError.value = ''
  // 三个数据源互不依赖：用 allSettled，避免机手/地块接口不可用时拖垮整页农机档案
  const [ms, ops, ls] = await Promise.allSettled([listMachines(), listOperators(), listLands()])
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
  if (ops.status === 'fulfilled') {
    operators.value = ops.value || []
    operatorUnavailable.value = ''
  } else {
    operators.value = []
    operatorUnavailable.value = ops.reason?.message || '农机手档案不可用'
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
      district: district.value,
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
watch([type, district, listing], loadTable)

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
  ElMessage.success(`已在分布地图定位 ${row.code}（${row.district}）`)
}

function viewOperator() {
  if (!detail.value) return
  drawer.value = false
  tab.value = 'operators'
  operatorKeyword.value = detail.value.operatorName || ''
  ElMessage.info(`已筛选机手 ${detail.value.operatorName}`)
}

function goTracks() {
  if (!detail.value) return
  ElMessage.info(`正在打开 ${detail.value.code} 的作业轨迹`)
  router.push('/workorders')
}
</script>

<style scoped>
.collab {
  height: 17px;
  padding: 0 5px;
  margin-left: 4px;
  font-size: 9.5px;
}
:deep(.el-table .el-button.is-link) {
  font-size: 11.5px;
  padding: 0;
}
.operator-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 12px;
  border-radius: 10px;
  background: var(--surface-2);
  border: 1px solid var(--border);
}
.operator-avatar {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  font-size: 12px;
  font-weight: 700;
  color: #0a2e21;
  background: linear-gradient(145deg, #d8f5e6, #8be0b4);
  flex: none;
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
