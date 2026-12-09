<template>
  <el-dialog :model-value="true" title="合并地块" width="min(760px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @close="emit('close')">
    <div v-loading="loading" class="merge-content">
      <p>{{ lands.map(land => land.name).join(' + ') }}</p>
      <template v-if="preview">
        <svg viewBox="0 0 700 360" class="merge-map" aria-label="合并前后地块边界">
          <path :d="path(preview.geometry)" fill="#b9dfcb" stroke="#17583c" stroke-width="2" fill-rule="evenodd" />
          <path v-for="(geometry, index) in preview.originals" :key="index" :d="path(geometry)"
            fill="none" :stroke="colors[index]" stroke-width="2" stroke-dasharray="6 4" />
        </svg>
        <div class="merge-areas">
          <span>两块地有效面积合计 {{ preview.originalAreaMu }} 亩</span>
          <span>合并后有效面积 {{ preview.areaMu }} 亩</span>
        </div>
        <el-form label-position="top">
          <el-form-item label="新地块名称">
            <el-input v-model="name" maxlength="100" show-word-limit :disabled="saving" />
          </el-form-item>
        </el-form>
        <p class="merge-hint">实线为新边界，虚线为原边界。确认保存后启用新地块，历史作业仍可按原地块查询。</p>
        <p class="merge-hint">地址沿用编号较小的源地块；实拍照片请为新地块单独关联。</p>
      </template>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button :loading="loading" :disabled="saving" @click="loadPreview">重新预览</el-button>
      <el-button type="primary" :loading="saving" :disabled="!preview || loading || !name.trim()" @click="save">确认合并</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { previewLandMerge, mergeLands } from '@/services/api'

const props = defineProps({ lands: { type: Array, required: true } })
const emit = defineEmits(['close', 'saved'])
const preview = ref(null)
const loading = ref(false)
const saving = ref(false)
// 合并后的地块名：沿用来源地块名，去掉拆分产生的 -1/-2 后缀。
// 原来固定写死"合并地块"，拆分再合并后原名就丢了（2026-12-09 修正）。
function defaultMergedName(lands) {
  const first = Array.isArray(lands) && lands.length ? String(lands[0]?.landName || '').trim() : ''
  if (!first) return ''
  return first.replace(/-\d+$/, '')
}
const name = ref(defaultMergedName(props.lands))
const error = ref('')
const colors = ['#a15b35', '#356b9c']
const ids = computed(() => props.lands.map(land => land.id))
const layout = computed(() => {
  const points = preview.value.geometry.coordinates[0]
  let west = Infinity, east = -Infinity, south = Infinity, north = -Infinity
  for (const [longitude, latitude] of points) {
    west = Math.min(west, longitude)
    east = Math.max(east, longitude)
    south = Math.min(south, latitude)
    north = Math.max(north, latitude)
  }
  const longitude = (west + east) / 2, latitude = (south + north) / 2
  const ratio = Math.max(Math.cos(latitude * Math.PI / 180), 0.000001)
  const scale = Math.min(580 / Math.max((east - west) * ratio, 1e-12), 260 / Math.max(north - south, 1e-12))
  return { longitude, latitude, ratio, scale }
})

function path(geometry) {
  const view = layout.value
  return geometry.coordinates.map(ring => ring.map(([lng, lat], index) =>
    `${index === 0 ? 'M' : 'L'}${350 + (lng - view.longitude) * view.ratio * view.scale},${180 - (lat - view.latitude) * view.scale}`
  ).join(' ') + ' Z').join(' ')
}

async function loadPreview() {
  if (loading.value || saving.value) return
  loading.value = true
  preview.value = null
  error.value = ''
  try {
    preview.value = await previewLandMerge(ids.value)
  } catch (failure) {
    error.value = failure.message || '合并预览失败'
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!preview.value || loading.value || saving.value || !name.value.trim()) return
  saving.value = true
  error.value = ''
  try {
    emit('saved', await mergeLands(ids.value, name.value.trim(), preview.value.revision))
  } catch (failure) {
    error.value = failure.message || '合并保存失败'
    preview.value = null
  } finally {
    saving.value = false
  }
}

onMounted(loadPreview)
</script>

<style scoped>
.merge-content { display: grid; gap: 12px; min-height: 90px; }
.merge-content p { margin: 0; }
.merge-map { display: block; width: 100%; background: #f2f7f4; border: 1px solid #cedfd4; border-radius: 10px; }
.merge-areas { display: flex; flex-wrap: wrap; gap: 8px 20px; }
.merge-hint { color: var(--text-3); font-size: 12px; line-height: 1.6; }
</style>
