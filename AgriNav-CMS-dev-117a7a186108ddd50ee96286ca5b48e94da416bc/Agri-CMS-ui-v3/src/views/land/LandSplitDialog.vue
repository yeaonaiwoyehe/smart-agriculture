<template>
  <el-dialog
    :model-value="true" title="拆分地块" width="min(760px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving"
    @close="emit('close')"
  >
    <div v-loading="loading" class="split-editor">
      <template v-if="source">
        <p><strong>{{ source.name || land.name }}</strong> · 在地块边界两侧各点一次，画一条穿过地块的直线。</p>
        <svg
          ref="map" viewBox="0 0 700 420" class="split-map" aria-label="地块边界和切割线"
          @click="pickPoint"
        >
          <path :d="path(source.geometry)" fill="#cfe8d9" stroke="#287453" stroke-width="2" fill-rule="evenodd" />
          <path
            v-for="(part, index) in preview?.parts || []" :key="index" :d="path(part.geometry)"
            :fill="colors[index]" stroke="#315f54" stroke-width="2" fill-rule="evenodd"
          />
          <polyline :points="points.map(project).map(point => point.join(',')).join(' ')"
            fill="none" stroke="#9b472e" stroke-width="2.5" stroke-dasharray="7 4" />
          <circle v-for="(point, index) in points" :key="index" :cx="project(point)[0]" :cy="project(point)[1]"
            r="5" fill="#9b472e" stroke="#fff" stroke-width="2" />
        </svg>
        <div v-if="preview" class="split-areas" aria-live="polite">
          <span>原地块有效面积 {{ preview.originalAreaMu }} 亩</span>
          <span v-for="(part, index) in preview.parts" :key="index">
            <i :style="{ background: colors[index] }" />子地块 {{ index + 1 }} · {{ part.areaMu }} 亩
          </span>
        </div>
      </template>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button :disabled="!points.length || busy" @click="clear">重画</el-button>
      <el-button :loading="previewing" :disabled="points.length !== 2 || saving" @click="requestPreview">预览拆分</el-button>
      <el-button type="primary" :loading="saving" :disabled="!preview || busy" @click="save">确认保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { getLandSplitSource, previewLandSplit, splitLand } from '@/services/api'

const props = defineProps({ land: { type: Object, required: true } })
const emit = defineEmits(['close', 'saved'])
const colors = ['#a8d9bb', '#a9cce7']
const source = ref(null)
const map = ref(null)
const points = ref([])
const preview = ref(null)
const loading = ref(true)
const previewing = ref(false)
const saving = ref(false)
const error = ref('')
const busy = computed(() => loading.value || previewing.value || saving.value)

const layout = computed(() => {
  const ring = source.value?.geometry.coordinates[0]
  if (!ring?.length) return null
  let west = Infinity, east = -Infinity, south = Infinity, north = -Infinity
  for (const [longitude, latitude] of ring) {
    west = Math.min(west, longitude)
    east = Math.max(east, longitude)
    south = Math.min(south, latitude)
    north = Math.max(north, latitude)
  }
  const latitude = (north + south) / 2
  const longitude = (west + east) / 2
  const ratio = Math.max(Math.cos(latitude * Math.PI / 180), 0.000001)
  const scale = Math.min(520 / Math.max((east - west) * ratio, 1e-12), 270 / Math.max(north - south, 1e-12))
  return { latitude, longitude, ratio, scale }
})

function project([longitude, latitude]) {
  const view = layout.value
  return [350 + (longitude - view.longitude) * view.scale * view.ratio,
    210 - (latitude - view.latitude) * view.scale]
}

function path(geometry) {
  return geometry.coordinates.map(ring => ring.map((point, index) =>
    `${index === 0 ? 'M' : 'L'}${project(point).join(',')}`).join(' ') + ' Z').join(' ')
}

function pickPoint(event) {
  if (busy.value || points.value.length === 2 || !layout.value) return
  const transform = map.value.getScreenCTM()
  if (!transform) return
  const { x, y } = new DOMPoint(event.clientX, event.clientY).matrixTransform(transform.inverse())
  if (x < 0 || x > 700 || y < 0 || y > 420) return
  const view = layout.value
  points.value.push([view.longitude + (x - 350) / (view.scale * view.ratio),
    view.latitude - (y - 210) / view.scale])
  error.value = ''
}

function clear() {
  points.value = []
  preview.value = null
  error.value = ''
}

function cutLine(revision) {
  const [[startLng, startLat], [endLng, endLat]] = points.value
  return { start: { longitude: startLng, latitude: startLat },
    end: { longitude: endLng, latitude: endLat }, revision }
}

onMounted(async () => {
  try {
    source.value = await getLandSplitSource(props.land.id)
  } catch (failure) {
    error.value = failure.message || '地块边界加载失败'
  } finally {
    loading.value = false
  }
})

async function requestPreview() {
  if (busy.value || points.value.length !== 2) return
  previewing.value = true
  preview.value = null
  error.value = ''
  try {
    preview.value = await previewLandSplit(props.land.id, cutLine(source.value.revision))
  } catch (failure) {
    error.value = failure.message || '拆分预览失败'
  } finally {
    previewing.value = false
  }
}

async function save() {
  if (busy.value || !preview.value) return
  saving.value = true
  error.value = ''
  try {
    emit('saved', await splitLand(props.land.id, cutLine(preview.value.revision)))
  } catch (failure) {
    error.value = failure.message || '拆分保存失败'
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.split-editor { display: grid; gap: 12px; min-height: 90px; }
.split-editor p { margin: 0; }
.split-map {
  width: 100%; display: block; cursor: crosshair; background: #f2f7f4;
  border: 1px solid #cedfd4; border-radius: 10px;
}
.split-areas { display: flex; flex-wrap: wrap; gap: 8px 18px; }
.split-areas i { display: inline-block; width: 10px; height: 10px; border-radius: 2px; margin-right: 6px; }
</style>
