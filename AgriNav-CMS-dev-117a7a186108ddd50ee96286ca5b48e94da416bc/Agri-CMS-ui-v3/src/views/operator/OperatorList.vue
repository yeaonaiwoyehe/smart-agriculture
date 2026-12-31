<template>
  <div class="page">
    <PageHeader title="机手管理" desc="管理机手账号及所属片区，查看可操作农机和派单情况">
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" :disabled="!!changingStatus || editor.saving" @click="load">刷新</el-button>
        <el-button v-if="canAdd" type="primary" :icon="Plus" :disabled="!regionsReady" @click="openEditor()">
          新增机手
        </el-button>
      </template>
    </PageHeader>

    <el-alert v-if="error" type="error" :closable="false" show-icon class="mt-3" :title="error" />
    <PanelCard title="机手列表" class="mt-3">
      <div class="operator-filters">
        <el-input
          v-model="keyword" :prefix-icon="Search" clearable
          aria-label="搜索机手" placeholder="搜索姓名、手机号或账号"
        />
        <el-select v-model="deptFilter" aria-label="片区筛选" placeholder="全部片区" clearable>
          <el-option v-for="option in filterRegions" :key="option.deptId" :label="option.deptName" :value="option.deptId" />
        </el-select>
        <span class="hint operator-count">显示 {{ filteredRows.length }} / {{ rows.length }} 名机手</span>
      </div>
      <el-table v-loading="loading" :data="filteredRows" size="small" row-key="userId" style="width: 100%">
        <template #empty>
          <el-empty :description="hasFilters ? '没有符合筛选条件的机手' : '暂无机手'" />
        </template>
        <el-table-column label="机手" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">
            <div>{{ row.nickName || row.userName }}</div>
            <div v-if="row.nickName && row.userName !== row.phoneNumber" class="cell-sub mono">{{ row.userName }}</div>
          </template>
        </el-table-column>
        <el-table-column label="手机号" width="125">
          <template #default="{ row }"><span class="mono">{{ row.phoneNumber || row.userName || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="所属片区" width="104" show-overflow-tooltip>
          <template #default="{ row }">{{ row.deptName || '未分片区' }}</template>
        </el-table-column>
        <el-table-column label="可操作农机" min-width="222">
          <template #default="{ row }">
            <span v-if="row.machineCount">（{{ row.machineCount }} 台）{{ (row.machines || []).join('、') }}</span>
            <span v-else class="hint">本片区暂无农机</span>
          </template>
        </el-table-column>
        <el-table-column label="进行中派单" width="96" align="center">
          <template #default="{ row }">{{ row.inFlight ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="已完成派单" width="96" align="center">
          <template #default="{ row }">{{ row.completed ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="账号状态" width="87" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === '0'" type="success" effect="light">已启用</el-tag>
            <el-tag v-else-if="row.status === '1'" type="info" effect="light">已停用</el-tag>
            <span v-else class="hint">—</span>
          </template>
        </el-table-column>
        <el-table-column v-if="canEdit || canToggle" label="操作" width="122">
          <template #default="{ row }">
            <el-button v-if="canEdit" link type="primary" @click="openEditor(row)">编辑</el-button>
            <el-button
              v-if="canToggle && ['0', '1'].includes(row.status)"
              link :type="row.status === '0' ? 'warning' : 'success'"
              :loading="changingStatus === row.userId" :disabled="!!changingStatus || loading"
              @click="changeStatus(row)"
            >
              {{ row.status === '0' ? '停用' : '启用' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </PanelCard>

    <el-drawer
      v-model="editor.visible" :title="editor.isCreate ? '新增机手' : '编辑机手'"
      size="min(480px, 100vw)" destroy-on-close
      :close-on-click-modal="!editor.saving" :close-on-press-escape="!editor.saving" :show-close="!editor.saving"
    >
      <el-alert v-if="editor.error" :title="editor.error" type="error" show-icon :closable="false" class="mb-3" />
      <el-form
        ref="formRef" v-loading="editor.loading" :model="editor.form" :rules="rules"
        :disabled="editor.loading || editor.saving || !editor.ready" label-position="top"
        @submit.prevent="save"
      >
        <el-form-item v-if="!editor.isCreate" label="登录账号">
          <el-input :model-value="editor.form.userName" readonly />
        </el-form-item>
        <el-form-item label="机手姓名" prop="nickName">
          <el-input v-model="editor.form.nickName" maxlength="30" placeholder="输入机手姓名" />
        </el-form-item>
        <el-form-item :label="editor.isCreate ? '手机号（用于登录）' : '联系手机号'" prop="phone">
          <el-input v-model.trim="editor.form.phone" maxlength="11" inputmode="tel" placeholder="输入 11 位手机号" />
        </el-form-item>
        <el-form-item label="所属片区" prop="deptId" :required="editor.isCreate">
          <el-select v-model="editor.form.deptId" filterable style="width: 100%" placeholder="请选择片区">
            <el-option
              v-for="option in editorRegions" :key="option.deptId" :label="option.deptName"
              :value="option.deptId" :disabled="option.status === '1'"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="editor.isCreate" label="初始密码" prop="password">
          <el-input v-model="editor.form.password" type="password" show-password autocomplete="new-password" placeholder="输入 6–20 位密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="editor.saving" @click="editor.visible = false">取消</el-button>
        <el-button type="primary" :loading="editor.saving" :disabled="!editor.ready || editor.loading" @click="save">
          {{ editor.isCreate ? '新增机手' : '保存' }}
        </el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { get } from '@/utils/request'
import { checkPermi } from '@/utils/permission'
import { addUser, changeUserStatus, updateUser } from '@/api/system/user'
import { getSysUserDetail } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import PanelCard from '@/components/PanelCard.vue'

const loading = ref(false)
const error = ref('')
const rows = ref([])
const regions = ref([])
const regionsReady = ref(false)
const keyword = ref('')
const deptFilter = ref('')
const changingStatus = ref('')
const canQuery = computed(() => checkPermi(['system:user:query']))
const canAdd = computed(() => canQuery.value && checkPermi(['system:user:add']))
const canToggle = computed(() => checkPermi(['system:user:edit']))
const canEdit = computed(() => canQuery.value && canToggle.value)
const hasFilters = computed(() => Boolean(keyword.value.trim() || deptFilter.value))
const unassigned = 'unassigned'

const filterRegions = computed(() => {
  const options = new Map(regions.value.map((region) => [region.deptId, region]))
  for (const row of rows.value) {
    const deptId = row.deptId || unassigned
    if (!options.has(deptId)) {
      options.set(deptId, { deptId, deptName: row.deptName || '未分片区' })
    }
  }
  return [...options.values()]
})

const filteredRows = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return rows.value.filter((row) => {
    if (deptFilter.value && (row.deptId || unassigned) !== deptFilter.value) return false
    return [row.nickName, row.userName, row.phoneNumber].some(
      (value) => String(value ?? '').toLowerCase().includes(term)
    )
  })
})

const emptyForm = () => ({ userName: '', nickName: '', phone: '', deptId: '', password: '' })
const formRef = ref(null)
const editor = reactive({
  visible: false,
  isCreate: false,
  ready: false,
  loading: false,
  saving: false,
  error: '',
  identity: null,
  form: emptyForm()
})
let editorRequest = 0
const editorRegions = computed(() => {
  const active = regions.value.filter((region) => region.status !== '1')
  const original = editor.identity?.deptId
  if (!original || active.some((region) => region.deptId === original)) return active
  return [...active, { deptId: original, deptName: editor.identity.deptName || '原所属片区', status: '1' }]
})
const rules = {
  nickName: [{ required: true, whitespace: true, message: '请输入机手姓名', trigger: 'blur' }],
  phone: [{
    validator: (_rule, value, done) => {
      if ((!editor.isCreate && (!value || value === editor.identity?.phone)) || /^1[3-9]\d{9}$/.test(value)) done()
      else done(new Error('请输入有效的 11 位手机号'))
    },
    trigger: 'blur'
  }],
  deptId: [{
    validator: (_rule, value, done) => {
      if ((!editor.isCreate && !value) || editorRegions.value.some((region) => region.deptId === value)) done()
      else done(new Error('请选择所属片区'))
    },
    trigger: 'change'
  }],
  password: [{ required: true, min: 6, max: 20, message: '请输入 6–20 位初始密码', trigger: 'blur' }]
}

function errorMessage(cause, fallback) {
  return cause?.payload?.msg || cause?.message || fallback
}

async function load() {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    const payload = await get('/operator/list')
    const list = payload?.data ?? payload
    rows.value = (Array.isArray(list) ? list : []).map((row) => ({
      ...row,
      userId: String(row.userId),
      deptId: row.deptId == null ? '' : String(row.deptId),
      status: String(row.status ?? '')
    }))
    regionsReady.value = Array.isArray(payload?.regions)
    regions.value = (regionsReady.value ? payload.regions : []).map((region) => ({
      ...region, deptId: String(region.deptId), status: String(region.status ?? '')
    }))
  } catch (cause) {
    error.value = errorMessage(cause, '机手列表加载失败')
  } finally {
    loading.value = false
  }
}

async function openEditor(row) {
  const request = ++editorRequest
  Object.assign(editor, {
    visible: true, isCreate: !row, ready: false, loading: true, saving: false,
    error: '', identity: null, form: emptyForm()
  })
  try {
    if (row) {
      const detail = await getSysUserDetail(row.userId)
      if (request !== editorRequest || !editor.visible) return
      if (!detail.userId || !detail.roles.some((role) => role.key === 'operator')) {
        throw new Error('账号已不在机手名单中，请刷新列表')
      }
      editor.identity = detail
      editor.form = {
        ...emptyForm(),
        userName: detail.userName, nickName: detail.nickName,
        phone: detail.phone, deptId: detail.deptId
      }
    } else {
      const payload = await get('/system/user/')
      if (request !== editorRequest || !editor.visible) return
      const role = payload?.roles?.find((item) => item.roleKey === 'operator' && String(item.status) === '0')
      if (!role) throw new Error('未找到启用的机手角色')
      if (!editorRegions.value.length) throw new Error('暂无可用片区')
      editor.identity = { roleIds: [String(role.roleId)] }
      if (editorRegions.value.some((region) => region.deptId === deptFilter.value)) {
        editor.form.deptId = deptFilter.value
      } else if (editorRegions.value.length === 1) {
        editor.form.deptId = editorRegions.value[0].deptId
      }
    }
    editor.ready = true
  } catch (cause) {
    if (request === editorRequest) editor.error = errorMessage(cause, '读取机手资料失败')
  } finally {
    if (request === editorRequest) editor.loading = false
  }
}

async function save() {
  if (!editor.ready || editor.saving || !formRef.value) return
  editor.saving = true
  editor.error = ''
  try {
    if (!await formRef.value.validate().catch(() => false)) return
    const { nickName, phone, deptId, password, userName } = editor.form
    const { userId, roleIds, postIds } = editor.identity
    const fields = { nickName: nickName.trim(), phonenumber: phone, deptId: deptId || null, roleIds }
    if (editor.isCreate) {
      await addUser({ ...fields, userName: phone, password, status: '0' })
      ElMessage.success('已新增机手')
    } else {
      await updateUser({ ...fields, userId, userName, postIds })
      ElMessage.success('机手信息已保存')
    }
    editor.visible = false
    await load()
  } catch (cause) {
    editor.error = errorMessage(cause, '保存机手失败')
  } finally {
    editor.saving = false
  }
}

async function changeStatus(row) {
  if (changingStatus.value) return
  changingStatus.value = row.userId
  const stop = row.status === '0'
  const action = stop ? '停用' : '启用'
  try {
    const name = row.nickName || row.userName
    const note = stop
      ? '停用后该账号将无法重新登录或接收新派单，已有派单与结算记录会保留。'
      : '启用后该账号可以登录并重新进入派单候选。'
    const pending = stop && row.inFlight ? `当前还有 ${row.inFlight} 单进行中的派单，请确认已安排后续处理。` : ''
    await ElMessageBox.confirm(`${action}「${name}」？${note}${pending}`, `${action}机手`, {
      type: stop ? 'warning' : 'info',
      confirmButtonText: `确认${action}`,
      cancelButtonText: '取消'
    })
    await changeUserStatus(row.userId, stop ? '1' : '0')
    ElMessage.success(`已${action}机手`)
    await load()
  } catch (cause) {
    if (cause !== 'cancel' && cause !== 'close') ElMessage.error(errorMessage(cause, `${action}失败`))
  } finally {
    changingStatus.value = ''
  }
}

onMounted(load)
</script>

<style scoped>
.operator-filters {
  display: grid;
  grid-template-columns: minmax(200px, 280px) minmax(140px, 190px) minmax(max-content, 1fr);
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.operator-count {
  justify-self: end;
}

@media (max-width: 750px) {
  .operator-filters {
    grid-template-columns: 1fr 1fr;
  }

  .operator-count {
    justify-self: start;
    grid-column: 1 / -1;
  }
}

@media (max-width: 480px) {
  .operator-filters {
    grid-template-columns: 1fr;
  }
}
</style>
