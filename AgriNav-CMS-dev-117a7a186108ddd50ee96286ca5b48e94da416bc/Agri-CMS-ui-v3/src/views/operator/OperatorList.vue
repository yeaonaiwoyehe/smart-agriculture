<template>
  <div class="page">
    <PageHeader title="机手管理" desc="机手所属片区与可操作农机（一个片区的机手只能使用同一片区的农机）">
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="error" type="error" :closable="false" show-icon class="mt-3" :title="error" />
    <PanelCard title="机手列表" sub="按片区查看机手及其可用农机、派单情况" class="mt-3">
      <el-empty v-if="!loading && !rows.length" description="暂无本片区机手" />
      <el-table v-else v-loading="loading" :data="rows" size="small" row-key="userId" style="width: 100%">
        <el-table-column label="机手" min-width="150">
          <template #default="{ row }">
            <div>{{ row.nickName || row.userName }}</div>
            <div class="cell-sub mono">{{ row.userName }}</div>
          </template>
        </el-table-column>
        <el-table-column label="手机号" width="130">
          <template #default="{ row }"><span class="mono">{{ row.phoneNumber || row.userName || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="所属片区" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.deptName || '—' }}</template>
        </el-table-column>
        <el-table-column label="可操作农机" min-width="240">
          <template #default="{ row }">
            <span v-if="row.machineCount">（{{ row.machineCount }} 台）{{ (row.machines || []).join('、') }}</span>
            <span v-else class="hint">本片区暂无上架农机</span>
          </template>
        </el-table-column>
        <el-table-column label="进行中派单" width="100" align="center">
          <template #default="{ row }">{{ row.inFlight ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="已完成派单" width="100" align="center">
          <template #default="{ row }">{{ row.completed ?? 0 }}</template>
        </el-table-column>
      </el-table>
    </PanelCard>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { get } from '@/utils/request'
import PageHeader from '@/components/PageHeader.vue'
import PanelCard from '@/components/PanelCard.vue'

const loading = ref(false)
const error = ref('')
const rows = ref([])

async function load() {
  loading.value = true
  error.value = ''
  try {
    const payload = await get('/operator/list')
    const data = payload?.data ?? payload
    rows.value = Array.isArray(data) ? data : []
  } catch (e) {
    rows.value = []
    error.value = `机手列表加载失败：${e?.payload?.msg || e?.message || '未知错误'}`
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>
