<template>
  <div class="profile-panel">
      <el-alert class="mb-2" type="info" :closable="false" show-icon title="个人资料"
        description="数据来源：GET /system/user/profile（仅要求登录，userId 取自当前登录态）。支持编辑昵称、手机号、邮箱、性别与修改密码；账号、部门与角色由管理员在用户管理中维护。" />

    <div v-if="error" class="state-block">
      <el-alert :type="alertType(error)" :closable="false" show-icon :title="error.message" />
      <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
      <p class="fallback-tip">接口异常时仅展示本地登录态中的账号与昵称，不补造手机号、邮箱等字段。</p>
    </div>

      <PanelCard :title="cardTitle" :sub="cardSub" v-loading="loading">
        <template #extra>
          <el-button size="small" @click="openEdit">编辑资料</el-button>
          <el-button size="small" @click="openPwd">修改密码</el-button>
        </template>
      <div class="profile-head">
        <el-avatar :size="56" :src="store.avatar" />
        <div class="profile-id">
          <div class="profile-name">{{ displayName }}</div>
          <div class="profile-sub">
            <span class="mono">{{ profile.userName || store.userName || '—' }}</span>
            <span class="dot">·</span>
            <span>{{ profile.roleGroup || '—' }}</span>
          </div>
        </div>
      </div>

      <el-descriptions :column="2" border size="small" class="profile-desc">
        <el-descriptions-item label="用户账号">
          <span class="mono">{{ profile.userName || store.userName || '—' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="用户昵称">{{ profile.nickName || store.nickName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="所属部门">{{ profile.departmentName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ profile.postGroup || '—' }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ profile.roleGroup || '—' }}</el-descriptions-item>
        <el-descriptions-item label="用户状态">
          <StatusTag v-if="profile.statusLabel" :status="profile.statusLabel" />
          <span v-else>—</span>
        </el-descriptions-item>
        <el-descriptions-item label="手机号码">
          <span class="mono">{{ profile.phone || '—' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="用户邮箱">{{ profile.email || '—' }}</el-descriptions-item>
        <el-descriptions-item label="用户性别">{{ profile.sexLabel || '—' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">
          <span class="mono">{{ profile.createTime || '—' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="最后登录 IP">
          <span class="mono">{{ profile.loginIp || '—' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="部门ID">
          <span class="mono">{{ profile.deptId || '—' }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </PanelCard>

      <el-dialog v-model="editDialog.visible" title="编辑资料" width="440px" destroy-on-close>
        <el-form label-width="84px" @submit.prevent>
          <el-form-item label="用户昵称" required>
            <el-input v-model="editDialog.form.nickName" maxlength="30" show-word-limit />
          </el-form-item>
          <el-form-item label="手机号码">
            <el-input v-model="editDialog.form.phonenumber" maxlength="11" />
          </el-form-item>
          <el-form-item label="用户邮箱">
            <el-input v-model="editDialog.form.email" maxlength="50" />
          </el-form-item>
          <el-form-item label="用户性别">
            <el-radio-group v-model="editDialog.form.sex">
              <el-radio value="0">男</el-radio>
              <el-radio value="1">女</el-radio>
              <el-radio value="2">未知</el-radio>
            </el-radio-group>
          </el-form-item>
        </el-form>
        <p class="fallback-tip">保存调用 PUT /system/user/profile；昵称、邮箱、手机号、性别会同步到当前登录态。</p>
        <template #footer>
          <el-button @click="editDialog.visible = false">取消</el-button>
          <el-button type="primary" :loading="editDialog.saving" @click="submitEdit">保存</el-button>
        </template>
      </el-dialog>

      <el-dialog v-model="pwdDialog.visible" title="修改密码" width="440px" destroy-on-close>
        <el-form label-width="92px" @submit.prevent>
          <el-form-item label="当前密码" required>
            <el-input v-model="pwdDialog.oldPassword" type="password" show-password maxlength="20" autocomplete="current-password" />
          </el-form-item>
          <el-form-item label="新密码" required>
            <el-input v-model="pwdDialog.newPassword" type="password" show-password maxlength="20" autocomplete="new-password" placeholder="6-20 位" />
          </el-form-item>
          <el-form-item label="确认新密码" required>
            <el-input v-model="pwdDialog.confirmPassword" type="password" show-password maxlength="20" autocomplete="new-password" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="pwdDialog.visible = false">取消</el-button>
          <el-button type="primary" :loading="pwdDialog.saving" @click="submitPwd">确认修改</el-button>
        </template>
      </el-dialog>
  </div>
</template>

<script setup>
  import { computed, onMounted, reactive, ref } from 'vue'
  import { ElMessage } from 'element-plus'
  import { getSysProfile, classifyApiError } from '@/services/api'
  import { updateUserProfile, updateUserPwd } from '@/api/system/user'
import { useUserStore } from '@/stores/user'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'

const store = useUserStore()
const loading = ref(false)
const error = ref(null)
const profile = reactive({
  userId: '', userName: '', nickName: '', phone: '', email: '', sex: '', sexLabel: '',
  status: '', statusLabel: '', deptId: '', departmentName: '', roleGroup: '', postGroup: '',
  createTime: '', loginIp: ''
})

const displayName = computed(() => profile.nickName || store.nickName || store.userName || '—')
const cardTitle = computed(() => (loading.value ? '个人资料 · 加载中' : '个人资料'))
const cardSub = computed(() => (error.value ? '接口异常，仅展示本地登录态字段' : '来源 GET /system/user/profile'))

function alertType(value) {
  return value?.kind === 'forbidden' ? 'warning' : 'error'
}

function assign(data) {
  Object.keys(profile).forEach((key) => {
    profile[key] = data?.[key] ?? ''
  })
}

  async function load() {
  loading.value = true
  error.value = null
  try {
    assign(await getSysProfile())
  } catch (err) {
    Object.keys(profile).forEach((key) => { profile[key] = '' })
    error.value = classifyApiError(err, '个人资料加载失败，请稍后重试。')
  } finally {
    loading.value = false
    }
  }

  /* ---------------- 编辑资料 / 修改密码 ---------------- */
  const editDialog = reactive({
    visible: false,
    saving: false,
    form: { nickName: '', phonenumber: '', email: '', sex: '2' }
  })
  const pwdDialog = reactive({ visible: false, saving: false, oldPassword: '', newPassword: '', confirmPassword: '' })

  function openEdit() {
    editDialog.form = {
      nickName: profile.nickName || store.nickName || '',
      phonenumber: profile.phone || '',
      email: profile.email || '',
      sex: profile.sex || '2'
    }
    editDialog.visible = true
  }

  async function submitEdit() {
    const f = editDialog.form
    if (!String(f.nickName || '').trim()) {
      ElMessage.warning('昵称不能为空')
      return
    }
    if (f.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email)) {
      ElMessage.warning('邮箱格式不正确')
      return
    }
    editDialog.saving = true
    try {
      await updateUserProfile({
        nickName: f.nickName.trim(),
        phonenumber: String(f.phonenumber || '').trim(),
        email: String(f.email || '').trim(),
        sex: f.sex || '2'
      })
      ElMessage.success('个人资料已保存')
      editDialog.visible = false
      await load()
      await store.getInfo()
    } catch (err) {
      ElMessage.error(err?.msg || err?.message || '保存个人资料失败')
    } finally {
      editDialog.saving = false
    }
  }

  function openPwd() {
    pwdDialog.oldPassword = ''
    pwdDialog.newPassword = ''
    pwdDialog.confirmPassword = ''
    pwdDialog.visible = true
  }

  async function submitPwd() {
    if (!pwdDialog.oldPassword) {
      ElMessage.warning('请输入当前密码')
      return
    }
    if (!pwdDialog.newPassword || pwdDialog.newPassword.length < 6 || pwdDialog.newPassword.length > 20) {
      ElMessage.warning('新密码长度需为 6-20 位')
      return
    }
    if (pwdDialog.newPassword !== pwdDialog.confirmPassword) {
      ElMessage.warning('两次输入的新密码不一致')
      return
    }
    pwdDialog.saving = true
    try {
      await updateUserPwd(pwdDialog.oldPassword, pwdDialog.newPassword)
      ElMessage.success('密码已修改')
      pwdDialog.visible = false
    } catch (err) {
      ElMessage.error(err?.msg || err?.message || '修改密码失败')
    } finally {
      pwdDialog.saving = false
    }
  }

/** 供父页面顶部刷新按钮复用。 */
function reloadAll() {
  return load()
}

onMounted(load)
defineExpose({ reloadAll })
</script>

<style scoped>
.profile-head { display: flex; align-items: center; gap: 14px; margin-bottom: 14px; }
.profile-name { font-size: 16px; font-weight: 600; }
.profile-sub { margin-top: 4px; font-size: 12px; color: var(--text-3); display: flex; gap: 6px; align-items: center; }
.dot { opacity: .5; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; margin: 8px 0; }
.fallback-tip { margin: 0; font-size: 11.5px; color: var(--text-3); }
.mono { font-variant-numeric: tabular-nums; }
</style>
