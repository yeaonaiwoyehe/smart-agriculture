<template>
  <div class="profile-panel">
    <el-alert class="mb-2" type="info" :closable="false" show-icon title="个人资料 · 只读"
      description="数据来源：GET /system/user/profile（仅要求登录，userId 取自当前登录态）。后端返回的完整 SysUser 含 password/delFlag 等内部字段，已由适配层白名单过滤，页面不展示。" />

    <div v-if="error" class="state-block">
      <el-alert :type="alertType(error)" :closable="false" show-icon :title="error.message" />
      <el-button v-if="error.kind !== 'forbidden'" size="small" @click="load">重新加载</el-button>
      <p class="fallback-tip">接口异常时仅展示本地登录态中的账号与昵称，不补造手机号、邮箱等字段。</p>
    </div>

    <PanelCard :title="cardTitle" :sub="cardSub" v-loading="loading">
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

    <el-alert class="mt-2" type="warning" :closable="false" show-icon title="资料修改类接口本轮未开放"
      description="PUT /system/user/profile（改昵称/邮箱/手机号/性别）、PUT /system/user/profile/updatePwd（改密）、POST /system/user/profile/avatar（换头像，写 MinIO）、PUT /system/user/profile/phoneNumber（换手机号，会删除当前 token 并以新手机号重新登录、默认密码取手机号后几位）。以上均为写操作，本轮只审计不接入。" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { getSysProfile, classifyApiError } from '@/services/api'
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
