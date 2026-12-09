<template>
  <el-dialog
    :model-value="true" title="默认作业配置" width="min(520px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving"
    @close="emit('close')"
  >
    <div v-loading="loading" class="defaults">
      <strong>{{ land.name }}</strong>
      <el-form v-if="loaded" label-position="top" @submit.prevent>
        <el-form-item label="默认单价（元/亩）">
          <el-input-number v-model="form.unitPrice" :precision="2" :step="0.5" :min="0" :max="9999999999.99" :controls="false" />
        </el-form-item>
        <el-form-item label="默认幅宽（厘米）">
          <el-input-number v-model="form.widthCm" :precision="0" :min="1" :max="10000" :controls="false" />
        </el-form-item>
        <el-form-item label="质量要求">
          <el-input v-model="form.qualityRequirement" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button type="primary" :disabled="!loaded" :loading="saving" @click="save">保存配置</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { getLandWorkDefaults, saveLandWorkDefaults } from '@/services/api'

const props = defineProps({ land: { type: Object, required: true } })
const emit = defineEmits(['close', 'saved'])
const form = reactive({ unitPrice: null, widthCm: null, qualityRequirement: '' })
const loading = ref(true)
const loaded = ref(false)
const saving = ref(false)
const error = ref('')

onMounted(async () => {
  try {
    const values = await getLandWorkDefaults(props.land.id)
    form.unitPrice = values.unitPrice ?? null
    form.widthCm = values.widthCm ?? null
    form.qualityRequirement = values.qualityRequirement ?? ''
    loaded.value = true
  } catch (failure) {
    error.value = failure.message || '配置加载失败'
  } finally {
    loading.value = false
  }
})

async function save() {
  if (saving.value || !loaded.value) return
  saving.value = true
  error.value = ''
  try {
    const result = await saveLandWorkDefaults(props.land.id, {
      unitPrice: form.unitPrice ?? null,
      widthCm: form.widthCm ?? null,
      qualityRequirement: form.qualityRequirement
    })
    emit('saved', result)
  } catch (failure) {
    error.value = failure.message || '配置保存失败'
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.defaults { display: grid; gap: 14px; min-height: 70px; }
</style>
