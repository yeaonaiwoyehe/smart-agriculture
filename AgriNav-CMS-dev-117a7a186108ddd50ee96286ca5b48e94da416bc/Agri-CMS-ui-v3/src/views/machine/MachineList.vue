<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="农机档案"
      desc="农机档案与类型管理"
    >
      <template #actions>
        <el-button v-if="canWriteMachines" :icon="Setting" @click="openTypeManager">类型管理</el-button>
        <el-button v-if="canWriteMachines" :icon="Plus" @click="openCreate">新增农机</el-button>
        <el-button :icon="Aim" @click="router.push('/monitor')">查看实时位置</el-button>
      </template>
    </PageHeader>

    <!-- S14.53C-6C：角色数据范围提示。后端 /agriculturalMachinery/list 鉴权被注释且 Service 无
         片区数据范围（全员全量），无法确认 team_leader 片区归属，按规则暂不展示；finance/未识别角色拒绝。 -->
    <el-alert v-if="financeUser" class="mt-3" type="info" :closable="false" show-icon
      title="当前角色为财务人员，农机与农机手管理暂不可用"
      description="农机档案为非财务业务数据，按角色数据范围规则不加载、不展示。" />
    <el-alert v-else-if="roleLimited" class="mt-3" type="info" :closable="false" show-icon
      title="当前角色数据范围受限，农机与农机手管理暂不可用"
      description="后端农机接口未提供片区数据范围，无法确认农机与片区归属，按规则不展示全量数据；待后端补齐片区数据范围后开放。" />

    <el-alert v-if="!roleLimited && baseError" type="error" :closable="false" show-icon class="mt-3" :title="baseError">
      <template #default><el-button size="small" type="primary" @click="retryBase">重试</el-button></template>
    </el-alert>
    <el-alert v-if="!roleLimited && !baseError && machineTruncated" type="warning" :closable="false" show-icon class="mt-3"
      title="农机数据未完整加载，统计仅基于已加载部分"
      :description="`后端总数 ${machineTotal} 台，已加载 ${allMachines.length} 台`" />

    <div class="grid cols-2" v-if="!roleLimited">
      <StatCard label="农机总数" :value="baseError ? '—' : machineTotal" unit="台" icon="Van" foot="后端分页总数" />
      <StatCard label="已上架" :value="stats.listed" unit="台" icon="CircleCheck" tone="blue" foot="上架/下架为业务状态，不等同于在线" />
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
        <el-form-item label="所属片区" required>
          <el-select v-model="machineForm.deptId" filterable placeholder="选择所属片区" style="width: 100%">
            <el-option v-for="d in deptOptions" :key="d.id" :label="d.label" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="适用作业类型">
          <el-select v-model="machineForm.workTypeIds" multiple filterable placeholder="这台车能干的活（可多选）" style="width: 100%">
            <el-option v-for="w in workTypeOptions" :key="w.id" :label="w.name" :value="String(w.id)" />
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

    <!-- 单页农机档案：仅管理员可见；受限角色不加载任何农机数据 -->
    <div class="mt-3" v-if="!roleLimited">
        <div class="filter-bar">
          <el-input
            v-model="keyword"
            placeholder="搜索农机名称"
            clearable
            style="width: 200px"
            @keyup.enter="applyKeyword"
            @clear="applyKeyword"
          />
          <div class="seg">
            <button v-for="t in typeOptions" :key="t" :class="{ active: type === t }" @click="type = t">{{ t }}</button>
          </div>
          <span v-if="typeError" class="filter-hint" style="color: var(--el-color-danger)">
            {{ typeError }}<el-button link type="primary" size="small" @click="loadTypes">重试</el-button>
          </span>
          <el-select v-model="listing" placeholder="上架状态" style="width: 118px">
            <el-option v-for="s in listingOptions" :key="s" :label="s" :value="s" />
          </el-select>
          <div class="grow" />
          <span class="filter-hint">共 {{ tableMachines.length }} 台</span>
        </div>

        <PanelCard title="农机档案" sub="点击行查看详情" tight>
          <el-table :data="pagedMachines" size="small" row-key="id" style="width: 100%" @row-click="openDetail">
            <el-table-column prop="name" label="名称" min-width="150" show-overflow-tooltip />
            <el-table-column prop="type" label="类型" width="112" show-overflow-tooltip />
            <el-table-column label="片区" width="96" show-overflow-tooltip>
              <template #default="{ row }"><span>{{ row.deptName || '—' }}</span></template>
            </el-table-column>
            <el-table-column label="机手" width="104" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="row.operatorName">{{ row.operatorName }}</span>
                <span v-else class="hint" style="font-size: 11px">—</span>
              </template>
            </el-table-column>
            <el-table-column label="适用作业" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="workTypeLabel(row)" style="font-size: 11px">{{ workTypeLabel(row) }}</span>
                <span v-else class="hint" style="font-size: 11px">未设置</span>
              </template>
            </el-table-column>
            <el-table-column label="地址" width="110" show-overflow-tooltip>
              <template #default="{ row }"><span>{{ row.address || '—' }}</span></template>
            </el-table-column>
            <el-table-column label="上架状态" width="80">
              <template #default="{ row }"><StatusTag :status="row.available ? '已上架' : '已下架'" /></template>
            </el-table-column>
            <el-table-column label="作业状态" width="92">
              <template #header>
                <el-tooltip content="按派单关联：有进行中派单或进行中作业单=作业中；其余一律=闲置" placement="top">
                  <span>作业状态</span>
                </el-tooltip>
              </template>
              <template #default="{ row }">
                <StatusTag :status="row.workStatus || '闲置'" />
              </template>
            </el-table-column>
            <el-table-column label="操作" width="232" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click.stop="openDetail(row)">详情</el-button>
                <el-button v-if="canWriteMachines" link type="primary" size="small" @click.stop="openEdit(row)">编辑</el-button>
                <el-button v-if="canWriteMachines && row.available" link type="warning" size="small" @click.stop="takeDown(row)">下架</el-button>
                <el-button v-if="canWriteMachines && !row.available" link type="success" size="small" @click.stop="relistRow(row)">上架</el-button>
                <el-button v-if="canWriteMachines" link type="danger" size="small" @click.stop="removeMachineRow(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination
            v-model:current-page="page"
            :page-size="pageSize"
            :total="tableMachines.length"
            layout="total, prev, pager, next"
            size="small"
            background
          />
        </PanelCard>
    </div>

    <!-- 农机类型管理 Drawer -->
    <el-drawer v-model="typeManagerVisible" title="农机类型管理" :size="680" destroy-on-close>
      <div class="filter-bar">
        <span class="filter-hint grow">类型用于农机分类、筛选与新增/编辑表单；有农机在用的类型不能停用。</span>
        <el-button size="small" type="primary" :icon="Plus" @click="openCreateType">新增类型</el-button>
        <el-button size="small" :icon="Refresh" :loading="typeLoading" @click="loadTypeManager">刷新</el-button>
      </div>
      <el-alert v-if="typeError" type="error" :closable="false" show-icon class="mb-2" :title="typeError" />
      <el-table v-else v-loading="typeLoading" :data="typeManagerRows" size="small" border stripe>
        <el-table-column prop="name" label="类型名称" min-width="180" />
        <el-table-column label="使用台数" width="100" align="center">
          <template #default="{ row }">{{ typeUsage(row) }} 台</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <span :class="['tag', isTypeDeleted(row.status) ? 'red' : (isTypeActive(row.status) ? 'green' : '')]">
              {{ typeStatusText(row.status) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button size="small" link type="primary" @click="openEditType(row)">编辑</el-button>
            <el-button
              v-if="isTypeActive(row.status)"
              size="small"
              link
              type="warning"
              :disabled="typeUsage(row) > 0"
              :title="typeUsage(row) > 0 ? '该类型仍有农机在用，请先调整这些农机的类型' : ''"
              @click="handleDeleteType(row)"
            >停用</el-button>
            <el-button v-else size="small" link type="success" @click="handleEnableType(row)">启用</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 农机类型 Dialog -->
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
            :disabled="typeForm.usage > 0"
          />
          <span v-if="typeForm.usage > 0" class="filter-hint" style="margin-left: 10px">
            该类型仍有 {{ typeForm.usage }} 台农机在用，不能停用
          </span>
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
      <div v-if="detail">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title">{{ detail.name }} · {{ detail.type }}</div>
            <div class="detail-sub">{{ detail.address || '地址未填写' }}</div>
          </div>
          <StatusTag :status="detail.available ? '已上架' : '已下架'" />
          <StatusTag :status="detail.workStatus || '闲置'" />
        </div>

        <div class="detail-grid">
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
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Aim, Picture, Plus, Refresh, Setting } from '@element-plus/icons-vue'
import { listMachines, listRecentTrajectoriesByPhone, listMachineTypes, listWorkTypes, listSysUserDeptTree, createMachine, updateMachine, takeDownMachine, relistMachine, removeMachine, addMachineType, updateMachineType, deleteMachineType, MACHINE_TYPE_STATUS } from '@/services/api'
import { listCrops } from '@/api/crop'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
/* S14.43B：本页关键请求逐个超时保护，任一接口挂起不再导致整页永久 Loading */
const DATA_REQUEST_TIMEOUT = 20000

/* ===== S14.44C 农机最近作业位置（按操作人轨迹估算）展示策略常量 =====
 * 全部是展示口径参数，独立成常量便于后续调整；不改变后端接口语义。 */
/* 每个发布账号抓取的轨迹条数：后端固定按轨迹“生成时间”倒序，只能覆盖生成时间最新的 N 条，
 * 不保证是“全局最新一次作业”，界面披露文案与此一致。 */
const WORK_LOCATION_PAGE_SIZE = 3
/* 账号级轨迹查询最大并发数 */
const WORK_LOCATION_CONCURRENCY = 5
/* 单账号轨迹请求超时（毫秒） */
const WORK_LOCATION_TIMEOUT = 20000
/* 过期阈值（小时）：轨迹点时间早于该阈值的位置标注「位置已过期」，不得当作当前有效位置展示 */
const WORK_LOCATION_STALE_HOURS = 48
/* 单账号失败后的重试次数（不含首次） */
const WORK_LOCATION_RETRY = 1

const allMachines = ref([])
const baseError = ref('')
const machineTotal = ref(0)
const machineTruncated = ref(false)

/* ===== S14.44C 最近作业位置状态（仅超管发起查询） =====
 * accountLocations[账号] = {
 *   status: 'ok' | 'empty' | 'failed' | 'convert_failed',
 *   point: [lng, lat] | null,        // 最终供地图使用的坐标（S14.45B：统一为 WGS84 原始轨迹点，与地块/轨迹图层口径一致）
 *   pointTimeMs: number | null,      // 轨迹点自身 time（毫秒），唯一的新旧判断依据
 *   stale: boolean,                  // 是否超过 WORK_LOCATION_STALE_HOURS
 *   error: string
 * }
 * 关联键是农机 raw.createBy（后端 VO 返回的发布账号 user_name，S14.44A/B-1 结论），
 * 禁止使用自填联系人 phoneNumber。 */
const accountLocations = ref({})
const locationLoading = ref(false)
/* 已成功查询的账号集合：重试只补查失败/未查询账号，不重复请求已成功账号 */
const resolvedAccounts = new Set()
/* S14.45B：撤销本页独立 WGS84→GCJ-02 转换。农机点统一按 WGS84 原始坐标注入，
 * 与地块边界、轨迹图层（均 WGS84 直绘/投影）保持同一坐标基准，消除图间混用。
 * convert_failed 为保留态（本页已无转换来源，正常不会出现，仅防御性展示）。 */

const isAdmin = computed(() => isAdminUser())
/* 三角色数据范围标志。
 * 后端 POST /agriculturalMachinery/list 已按 LoginScope 收窄：admin 全量、队长本片区机手、
 * 其他角色本人；因此队长可以只读查看本片区农机，但写操作（新增/编辑/上下架/删除）
 * 仍需要 home:agriculturalMachinery:* 权限（仅管理员拥有）。
 * finance 及未识别角色仍拒绝加载，避免把全量数据当成本片区数据。 */
const tlUser = computed(() => !isAdmin.value && isTeamLeader())
const financeUser = computed(() => isFinance())
const roleLimited = computed(() => !isAdmin.value && !isTeamLeader())
const canWriteMachines = computed(() => isAdmin.value)
const machineTypes = ref([])
const typeManagerRows = ref([])
const typeManagerVisible = ref(false)
const typeLoading = ref(false)
const typeError = ref('')
/* S13.31 农机类型字典 Dialog */
const typeDialog = ref(false)
const typeSubmitting = ref(false)
const typeForm = reactive({ id: '', name: '', isActive: true, usage: 0 })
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
  phoneNumber: '', endTime: '', workTypeIds: [], deptId: ''
})
// 片区选项（田野通下的二级部门；管理员新增农机时选择所属片区）
const deptOptions = ref([])
let deptOptionsLoaded = false
async function loadDeptOptions() {
  if (deptOptionsLoaded) return
  try {
    const tree = await listSysUserDeptTree()
    const flat = []
    const walk = (list) => (list || []).forEach((n) => {
      if (n.children && n.children.length) walk(n.children)
      else flat.push({ id: String(n.id), label: n.label })
    })
    walk(tree)
    deptOptions.value = flat
    deptOptionsLoaded = true
  } catch (e) {
    deptOptions.value = []
  }
}
// 适用作业类型候选（后端 work 表 4001-4006）
const workTypeOptions = ref([])
// 适用作业类型显示：优先用后端回传名称，否则按候选字典把 ID 映射成名称
function workTypeLabel(row) {
  if (row?.workTypeNames) return row.workTypeNames
  const ids = String(row?.workTypeIds || '').split(',').map((s) => s.trim()).filter(Boolean)
  if (!ids.length) return ''
  const byId = new Map(workTypeOptions.value.map((w) => [w.id, w.name]))
  return ids.map((id) => byId.get(id) || id).join('、')
}
async function loadWorkTypeOptions() {
  if (workTypeOptions.value.length) return
  try {
    const list = await listWorkTypes()
    workTypeOptions.value = (Array.isArray(list) ? list : []).map((w) => ({ id: String(w.id ?? w.workId), name: w.name || w.workName || String(w.id) }))
  } catch (e) {
    workTypeOptions.value = []
  }
}
function resetMachineForm() {
  Object.assign(machineForm, {
    name: '', typeId: null, cropId: [], location: [], havingGrainCarrier: false,
    phoneNumber: '', endTime: '', workTypeIds: [], deptId: ''
  })
  formImages.value = []
  imageNames.value = ''
  existingImages.value = []
  formError.value = ''
  editingId.value = ''
}
async function loadTypes() {
  // S14.53C-6C：受限角色不加载机型字典（非财务数据，页签已隐藏）
  if (roleLimited.value) return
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

/* ---------- 农机类型管理（抽屉） ---------- */
async function loadTypeManager() {
  if (roleLimited.value) return
  typeLoading.value = true
  typeError.value = ''
  try {
    const { rows } = await listMachineTypes({ pageSize: 200, includeDisabled: true })
    typeManagerRows.value = rows
    // 筛选/新增表单只使用启用类型；管理列表同时展示已停用，便于重新启用
    machineTypes.value = rows.filter((r) => isTypeActive(r.status))
    if (!rows.length) typeError.value = '后端暂无农机类型，请点击「新增类型」创建'
  } catch (e) {
    typeManagerRows.value = []
    typeError.value = `农机类型加载失败：${e?.message || '未知错误'}`
  } finally {
    typeLoading.value = false
  }
}

function openTypeManager() {
  typeManagerVisible.value = true
  loadTypeManager()
}

function typeUsage(row) {
  if (!row?.id) return 0
  const id = String(row.id)
  return allMachines.value.filter((m) => {
    const rawTypeId = String(m?.raw?.typeId ?? '')
    if (rawTypeId) return rawTypeId === id
    return m?.type === row.name
  }).length
}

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
  typeForm.usage = 0
  typeDialog.value = true
}

function openEditType(row) {
  typeForm.id = row.id
  typeForm.name = row.name
  // 编辑回显真实状态：停用记录默认仍为停用，保存不会误启用。
  typeForm.isActive = isTypeActive(row.status)
  typeForm.usage = typeUsage(row)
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
    await Promise.all([loadTypeManager(), loadBase()])
  } catch (e) {
    // 失败保留 Dialog 与输入，不自动重试。
    ElMessage.error(`保存失败：${e.message || '未知错误'}`)
  } finally {
    typeSubmitting.value = false
  }
}

async function handleDeleteType(row) {
  if (typeUsage(row) > 0) {
    ElMessage.warning('该类型仍有农机在用，请先调整这些农机的类型后再停用')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定停用农机类型「${row.name}」吗？停用后不再出现在农机类型下拉与筛选中，可在「类型管理」中重新启用。`,
      '停用确认',
      { type: 'warning', confirmButtonText: '确认停用', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await deleteMachineType(row.id)
    ElMessage.success(msg || '已停用')
    await Promise.all([loadTypeManager(), loadBase()])
  } catch (e) {
    ElMessage.error(`停用失败：${e.message || '未知错误'}`)
  }
}

async function handleEnableType(row) {
  try {
    const msg = await updateMachineType(row.id, row.name, MACHINE_TYPE_STATUS.NOT_DELETED)
    ElMessage.success(msg || '类型已启用')
    await Promise.all([loadTypeManager(), loadBase()])
  } catch (e) {
    ElMessage.error(`启用失败：${e.message || '未知错误'}`)
  }
}

async function loadCrops() {
  // S14.53C-6C：受限角色不加载作物字典（仅服务新增/编辑表单，入口已隐藏）
  if (roleLimited.value) return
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
  if (!canWriteMachines.value) return ElMessage.warning('当前角色只能查看农机，不能新增')
  resetMachineForm()
  formMode.value = 'create'
  formVisible.value = true
  if (!crops.value.length) loadCrops()
  if (!machineTypes.value.length) loadTypes()
  loadWorkTypeOptions()
  loadDeptOptions()
}
function openEdit(row) {
  if (!canWriteMachines.value) return ElMessage.warning('当前角色只能查看农机，不能编辑')
  resetMachineForm()
  formMode.value = 'edit'
  editingId.value = row?.id || ''
  formVisible.value = true
  if (!crops.value.length) loadCrops()
  if (!machineTypes.value.length) loadTypes()
  loadWorkTypeOptions()
  loadDeptOptions()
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
    endTime: toLocal(raw.endTime),
    workTypeIds: String(raw.workTypeIds || '').split(',').map((s) => s.trim()).filter(Boolean),
    deptId: raw.deptId != null && raw.deptId !== '' ? String(raw.deptId) : ''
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
    endTime: machineForm.endTime,
    // 适用作业类型：work 表 ID 多选
    workTypeIds: machineForm.workTypeIds.map((v) => Number(v)),
    deptId: machineForm.deptId ? Number(machineForm.deptId) : null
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
  } catch (e) {
    const m = e?.payload?.msg || e?.message || '未知错误'
    const perm = formMode.value === 'create' ? 'home:agriculturalMachinery:add' : 'home:agriculturalMachinery:update'
    formError.value = /403|无权限|Forbidden|权限/i.test(m) ? `无权限（${perm}）：${m}` : m
  } finally {
    formSaving.value = false
  }
}
async function takeDown(row) {
  if (!canWriteMachines.value) return ElMessage.warning('当前角色只能查看农机，不能下架')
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
  } catch (e) {
    const m = e?.payload?.msg || e?.message || '未知错误'
    ElMessage.error(/403|无权限|Forbidden|权限/i.test(m) ? `无权限（home:agriculturalMachinery:remove）：${m}` : `下架失败：${m}`)
  }
}
async function relistRow(row) {
  try {
    await ElMessageBox.confirm(
      `确认重新上架农机「${row.name}」？上架后重新进入派单候选；若有效期已过，需先编辑有效期再上架。`,
      '上架农机',
      { type: 'warning', confirmButtonText: '确认上架', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await relistMachine(row.id)
    ElMessage.success(msg)
    await loadBase()
  } catch (e) {
    const m = e?.payload?.msg || e?.message || '未知错误'
    ElMessage.error(/403|无权限|Forbidden|权限/i.test(m) ? `无权限（home:agriculturalMachinery:update）：${m}` : `上架失败：${m}`)
  }
}
async function removeMachineRow(row) {
  try {
    await ElMessageBox.confirm(
      `确认删除农机「${row.name}」？删除档案会同时移除其图片、作物与作业区域；有派单记录的农机不能删除，只能下架保留历史。`,
      '删除农机',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await removeMachine(row.id)
    ElMessage.success(msg || '农机已删除')
    await loadBase()
    if (typeManagerVisible.value) await loadTypeManager()
  } catch (e) {
    const m = e?.payload?.msg || e?.message || '未知错误'
    ElMessage.error(/403|无权限|Forbidden|权限/i.test(m) ? `无权限（home:agriculturalMachinery:remove）：${m}` : `删除失败：${m}`)
  }
}
const pagedMachines = computed(() => tableMachines.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value))

const posText = (pos) => (Array.isArray(pos) && pos.length >= 2 ? `${pos[0]}, ${pos[1]}` : '暂无定位数据')
/* 后端 LocalDateTime 以 ISO 字符串返回（2026-12-31T18:00:00），详情按可读格式展示，不改动提交值 */
const formatTime = (v) => (typeof v === 'string' && v.includes('T') ? v.replace('T', ' ').slice(0, 16) : (v || ''))

/* ---------- 数据加载（S14.43B 重构）----------
 * 农机列表是本页唯一数据来源：loadBase 只发一次 POST /agriculturalMachinery/list（带 20s 超时），
 * 搜索/类型/上架筛选与详情全部在已加载数据上本地完成，不再重复全量请求。
 * 地块边界仅服务地图页签，首次切入地图时经 listLandsForMap() 按需加载 1 次请求（≤200 条）。
 */
async function loadBase() {
  // S14.53C-6C：team_leader（后端无片区范围，无法确认归属）与 finance/未识别角色
  // 不发起农机列表请求，页面显示“暂不可用”，不用全量数据伪装片区隔离
  if (roleLimited.value) {
    allMachines.value = []
    machineTotal.value = 0
    machineTruncated.value = false
    baseError.value = ''
    return
  }
  loading.value = true
  baseError.value = ''
  try {
    const ms = await listMachines({}, { timeout: DATA_REQUEST_TIMEOUT })
    allMachines.value = ms || []
    machineTotal.value = ms?.__total ?? allMachines.value.length
    machineTruncated.value = !!ms?.__truncated
  } catch (e) {
    allMachines.value = []
    machineTotal.value = 0
    machineTruncated.value = false
    baseError.value = `农机列表加载失败：${e?.message || '未知错误'}`
  } finally {
    loading.value = false
  }
}

/* ===== S14.44C 轨迹点时间解析：只信轨迹点自身的 time =====
 * 后端轨迹的 startTime/endTime 是生成轨迹时的查询窗口、createdTime 是生成时刻
 * （S14.44A），均不得用于判断作业位置新旧。 */
function parsePointTimeMs(value) {
  const text = String(value ?? '').trim()
  if (!text) return null
  // 兼容 ISO（含 T）与 "yyyy-MM-dd HH:mm:ss"（Safari 需把 - 换成 /）两种序列化格式
  const ms = new Date(text.includes('T') ? text : text.replace(/-/g, '/')).getTime()
  return Number.isFinite(ms) ? ms : null
}

/* 从最多 WORK_LOCATION_PAGE_SIZE 条候选轨迹中选出“轨迹点时间最新”的有效点。
 * 过滤无效经纬度与无效时间；不使用 createdTime/startTime/endTime 做新旧判断。
 * 无有效点时返回 null（对应「暂无轨迹」）。 */
function pickLatestWorkPoint(records) {
  let best = null
  for (const rec of Array.isArray(records) ? records : []) {
    const track = Array.isArray(rec?.track) ? rec.track : []
    const times = Array.isArray(rec?.trackTimes) ? rec.trackTimes : []
    for (let i = 0; i < track.length; i++) {
      const point = track[i]
      if (!Array.isArray(point) || point.length < 2) continue
      const [lng, lat] = point
      if (!Number.isFinite(lng) || !Number.isFinite(lat) ||
          Math.abs(lng) > 180 || Math.abs(lat) > 90 ||
          (lng === 0 && lat === 0)) continue
      const timeMs = parsePointTimeMs(times[i])
      if (timeMs === null) continue
      if (!best || timeMs > best.timeMs) {
        best = { point: [lng, lat], timeMs, trajectoryInfoId: rec.trajectoryInfoId || '' }
      }
    }
  }
  return best
}

/* 简易并发池：逐个领取任务，最多 limit 个 worker 同时执行 */
async function runWithConcurrency(items, limit, worker) {
  let cursor = 0
  const size = Math.max(1, Math.min(limit, items.length))
  const runners = Array.from({ length: size }, async () => {
    while (cursor < items.length) {
      const item = items[cursor++]
      await worker(item)
    }
  })
  await Promise.all(runners)
}

/* 单账号：查轨迹 → 选最新有效点（S14.45B：不再做坐标转换，直接使用 WGS84 原始轨迹点）。
 * 失败重试 WORK_LOCATION_RETRY 次，仍失败则标记 failed，不加入 resolvedAccounts，重试按钮可补查。 */
async function fetchAccountWorkLocation(account) {
  const setResult = (patch) => { accountLocations.value[account] = { ...(accountLocations.value[account] || {}), ...patch } }
  let lastError = ''
  for (let attempt = 0; attempt <= WORK_LOCATION_RETRY; attempt++) {
    try {
      const records = await listRecentTrajectoriesByPhone(account, {
        pageSize: WORK_LOCATION_PAGE_SIZE,
        timeout: WORK_LOCATION_TIMEOUT
      })
      const latest = pickLatestWorkPoint(records)
      if (!latest) {
        resolvedAccounts.add(account)
        setResult({ status: 'empty', point: null, pointTimeMs: null, stale: false, error: '' })
        return
      }
      const stale = Date.now() - latest.timeMs > WORK_LOCATION_STALE_HOURS * 3600 * 1000
      // 统一 WGS84 原始轨迹点：AMap 模式由 AmapMap 与其他图层同口径直绘，SVG 模式由 FarmMap 统一投影
      resolvedAccounts.add(account)
      setResult({ status: 'ok', point: latest.point, pointTimeMs: latest.timeMs, stale, error: '', rawPoint: latest.point })
      return
    } catch (e) {
      lastError = e?.message || '未知错误'
    }
  }
  setResult({ status: 'failed', point: null, pointTimeMs: null, stale: false, error: lastError })
}

/* 超管入口：发布账号去重 → 并发查询。已成功账号不再请求；
 * 单账号失败不影响其他账号（runWithConcurrency + 各自 try/catch）。 */
async function loadMachineWorkLocations() {
  if (!isAdminUser() || locationLoading.value) return
  // 农机列表尚未加载完成时先补一次基础加载，避免拿到空账号集
  if (!allMachines.value.length) await loadBase()
  const accounts = [...new Set(allMachines.value
    .map((m) => String(m?.raw?.createBy ?? '').trim())
    .filter(Boolean))]
  const pending = accounts.filter((a) => !resolvedAccounts.has(a))
  if (!pending.length) return
  locationLoading.value = true
  pending.forEach((a) => {
    accountLocations.value[a] = { status: 'loading', point: null, pointTimeMs: null, stale: false, error: '' }
  })
  try {
    await runWithConcurrency(pending, WORK_LOCATION_CONCURRENCY, fetchAccountWorkLocation)
  } finally {
    locationLoading.value = false
  }
}

/* 逐台状态行（五态展示），供位置状态说明使用 */
const machineLocationRows = computed(() => allMachines.value.map((m) => {
  const account = String(m?.raw?.createBy ?? '').trim()
  const result = account ? accountLocations.value[account] : null
  let statusText = '暂无轨迹数据'
  let statusTone = 'muted'
  if (!account) {
    statusText = '缺少发布账号，无法关联轨迹'
    statusTone = 'warn'
  } else if (!result || result.status === 'loading') {
    statusText = '位置查询中…'
  } else if (result.status === 'ok') {
    const time = formatPointTime(result.pointTimeMs)
    statusText = result.stale
      ? `位置已过期（轨迹点时间 ${time}，超过 ${WORK_LOCATION_STALE_HOURS} 小时）`
      : `最近作业位置（按操作人轨迹估算）· 轨迹点时间 ${time}`
    statusTone = result.stale ? 'warn' : 'ok'
  } else if (result.status === 'empty') {
    statusText = '暂无轨迹（该账号无有效轨迹记录）'
  } else if (result.status === 'failed') {
    statusText = `查询失败：${result.error || '未知错误'}`
    statusTone = 'bad'
  } else if (result.status === 'convert_failed') {
    statusText = `坐标转换失败：${result.error || '未知错误'}`
    statusTone = 'bad'
  }
  return {
    id: m.id,
    machineName: `${m.name}（记录ID ${m.id}）`,
    statusText,
    statusTone,
    accountText: account || '—'
  }
}))

const locationSummary = computed(() => {
  const summary = { ok: 0, stale: 0, empty: 0, failed: 0, convertFailed: 0 }
  for (const row of machineLocationRows.value) {
    if (row.statusTone === 'ok') summary.ok += 1
    else if (row.statusTone === 'warn' && row.statusText.startsWith('位置已过期')) summary.stale += 1
    else if (row.statusText.startsWith('暂无轨迹')) summary.empty += 1
    else if (row.statusText.startsWith('查询失败')) summary.failed += 1
    else if (row.statusText.startsWith('坐标转换失败')) summary.convertFailed += 1
  }
  return summary
})

const locationAccountCount = computed(() => new Set(allMachines.value
  .map((m) => String(m?.raw?.createBy ?? '').trim())
  .filter(Boolean)).size)

function formatPointTime(ms) {
  if (!Number.isFinite(ms)) return '未知时间'
  const d = new Date(ms)
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/* 搜索/筛选全部复用 allMachines 本地过滤（与 api.js listMachines 原有本地过滤语义一致）：
 * 关键字匹配名称；
 * 类型按后端返回的机型文案精确匹配；上架状态按真实业务状态 available。 */
const appliedKeyword = ref('')
function applyKeyword() {
  appliedKeyword.value = keyword.value.trim()
  page.value = 1
}
const tableMachines = computed(() => {
  let rows = allMachines.value
  const k = appliedKeyword.value
  if (k) rows = rows.filter((m) => String(m.name || '').includes(k))
  if (type.value !== '全部') rows = rows.filter((m) => m.type === type.value)
  if (listing.value !== '全部') rows = rows.filter((m) => (listing.value === '已上架' ? m.available : !m.available))
  return rows
})
watch([type, listing, appliedKeyword], () => { page.value = 1 })

async function retryBase() {
  await loadBase()
}

onMounted(async () => {
  // 类型字典 / 作物字典 / 农机列表 / 作业类型字典互不依赖，并行加载缩短首屏；地块不在首屏加载
  await Promise.allSettled([loadTypes(), loadCrops(), loadBase(), loadWorkTypeOptions()])
  // 从地图点进来时带 ?focus=<农机id>：自动打开该农机详情
  const focusId = route.query.focus
  if (focusId) {
    const row = (allMachines.value || []).find((m) => String(m.id) === String(focusId))
    if (row) openDetail(row)
  }
})

function openDetail(row) {
  if (!row) return
  detailTab.value = 'records'
  drawer.value = true
  // S14.43B：详情复用已加载的农机数据（后端无 GET 详情接口，原实现每次全量抓取列表再按 id 匹配）
  const machine = allMachines.value.find((m) => String(m.id) === String(row.id))
  if (machine) {
    // 后端无 machineId 关联字段（TrajectoryInfo 只存 phoneNumber），历史作业无真实来源
    detail.value = { ...machine, records: [] }
  } else if (row && row.name) {
    // 行数据本身即列表数据（表格/地图点击来源），直接使用，不回退全量请求
    detail.value = { ...row, records: [] }
  } else {
    detail.value = null
    ElMessage.warning('未查询到该农机档案：数据可能尚未加载完成，请刷新后重试')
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
