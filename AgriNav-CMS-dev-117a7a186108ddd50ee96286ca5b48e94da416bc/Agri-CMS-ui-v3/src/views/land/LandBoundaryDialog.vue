<template>
  <el-dialog
    :model-value="true" :title="version ? '边界版本对比' : '边界微调'" width="min(760px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving"
    @close="emit('close')"
  >
    <div v-loading="loading" class="boundary-editor">
      <template v-if="source">
        <p v-if="version"><strong>{{ source.name || land.name }} · 版本 {{ version.id }}</strong>。灰色虚线为当前边界，绿色为选中的历史边界。</p>
        <p v-else><strong>{{ source.name || land.name }}</strong> · 拖动顶点调整边界，点边上的「＋」新增顶点。</p>
        <svg
          ref="canvas" viewBox="0 0 700 400" class="boundary-map" aria-label="地块边界顶点编辑"
          @pointermove="moveVertex" @pointerup="stopDrag" @pointercancel="stopDrag" @lostpointercapture="stopDrag"
        >
          <path :d="outline([vertices, ...holes])" fill="#cfe8d9" stroke="#287453" stroke-width="2" fill-rule="evenodd" />
          <path :d="outline(source.geometry.coordinates)" fill="none" stroke="#6e887c" stroke-dasharray="6 4" />
          <g
            v-for="(mid, i) in version ? [] : midpoints" :key="'edge-' + i" :transform="`translate(${mid.join(' ')})`"
            :aria-label="`在边 ${i + 1} 新增顶点`" role="button" tabindex="0" class="edge-handle"
            @click="insertVertex(i)" @keydown.enter.prevent="insertVertex(i)" @keydown.space.prevent="insertVertex(i)"
          >
            <circle r="10" fill="white" stroke="#287453" />
            <path d="M -4 0 H 4 M 0 -4 V 4" fill="none" stroke="#287453" stroke-width="1.5" />
          </g>
          <circle
            v-for="(point, i) in version ? [] : drawing" :key="'vertex-' + i" class="vertex-handle"
            :cx="point[0]" :cy="point[1]" :r="i === selected ? 8 : 6"
            :fill="i === selected ? '#126542' : '#30875e'" stroke="white" stroke-width="2"
            :aria-label="`顶点 ${i + 1}`" role="button" tabindex="0"
            @pointerdown.prevent="startDrag($event, i)" @keydown.enter.prevent="selected = i"
          />
        </svg>
        <div v-if="!version" class="editor-actions">
          <span v-if="selected !== null">已选顶点 {{ selected + 1 }}</span>
          <span v-else>{{ vertices.length }} 个顶点</span>
          <el-button size="small" :disabled="selected === null || vertices.length <= 3 || busy" @click="removeVertex">删除选中顶点</el-button>
          <el-button size="small" :disabled="!changed || busy" @click="reset">还原边界</el-button>
        </div>
        <div class="area-preview" aria-live="polite">
          <span>当前面积 {{ source.areaMu ?? '—' }} 亩</span>
          <span v-if="version">历史记录 {{ version.areaMu ?? '—' }} 亩</span>
          <strong v-if="preview">{{ version ? '恢复后' : '调整后' }} {{ preview.areaMu }} 亩</strong>
        </div>
      </template>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button :loading="previewing" :disabled="!changed || busy" @click="loadPreview">{{ version ? '预览恢复' : '预览边界' }}</el-button>
      <el-button type="primary" :loading="saving" :disabled="!preview || busy" @click="save">{{ version ? '确认恢复' : '确认保存' }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { getLandBoundary, previewLandBoundary, saveLandBoundary } from '@/services/api'

const props = defineProps({
  land: { type: Object, required: true },
  version: { type: Object, default: null }
})
const emit = defineEmits(['close', 'saved'])
const canvas = ref(null)
const source = ref(null)
const vertices = ref([])
const selected = ref(null)
const preview = ref(null)
const loading = ref(true)
const previewing = ref(false)
const saving = ref(false)
const error = ref('')
let pointerId = null

const draftGeometry = computed(() => props.version?.geometry ?? source.value?.geometry)
const holes = computed(() => draftGeometry.value?.coordinates.slice(1) || [])
const original = computed(() => source.value?.geometry.coordinates[0].slice(0, -1) || [])
const changed = computed(() => {
  if (!source.value || !vertices.value.length) return false
  return JSON.stringify([vertices.value, ...holes.value])
    !== JSON.stringify([original.value, ...source.value.geometry.coordinates.slice(1)])
})
const busy = computed(() => loading.value || previewing.value || saving.value)
const layout = computed(() => {
  let west = Infinity, east = -Infinity, south = Infinity, north = -Infinity
  for (const [lng, lat] of [...original.value, ...(props.version?.geometry.coordinates[0] || [])]) {
    west = Math.min(west, lng)
    east = Math.max(east, lng)
    south = Math.min(south, lat)
    north = Math.max(north, lat)
  }
  const lng = (west + east) / 2
  const lat = (south + north) / 2
  const ratio = Math.max(Math.cos(lat * Math.PI / 180), 0.000001)
  const scale = Math.min(510 / Math.max((east - west) * ratio, 1e-12), 275 / Math.max(north - south, 1e-12))
  return { lng, lat, ratio, scale }
})

function project([lng, lat]) {
  const view = layout.value
  return [350 + (lng - view.lng) * view.scale * view.ratio, 200 - (lat - view.lat) * view.scale]
}

function outline(rings) {
  return rings.map(ring => ring.map((point, i) => `${i ? 'L' : 'M'}${project(point).join(',')}`).join(' ') + ' Z').join(' ')
}

const drawing = computed(() => vertices.value.map(project))
const midpoints = computed(() => drawing.value.map(([x, y], i, points) => {
  const [nextX, nextY] = points[(i + 1) % points.length]
  return [(x + nextX) / 2, (y + nextY) / 2]
}))

function invalidatePreview() {
  preview.value = null
  error.value = ''
}

function startDrag(event, index) {
  if (busy.value || pointerId !== null || event.button !== 0) return
  selected.value = index
  pointerId = event.pointerId
  canvas.value.setPointerCapture(pointerId)
}

function moveVertex(event) {
  if (pointerId !== event.pointerId || busy.value) return
  const matrix = canvas.value.getScreenCTM()
  if (!matrix) return
  const point = new DOMPoint(event.clientX, event.clientY).matrixTransform(matrix.inverse())
  const { lng, lat, ratio, scale } = layout.value
  vertices.value[selected.value] = [lng + (Math.min(692, Math.max(8, point.x)) - 350) / (scale * ratio),
    lat - (Math.min(392, Math.max(8, point.y)) - 200) / scale]
  invalidatePreview()
}

function stopDrag(event) {
  if (event.pointerId === pointerId) pointerId = null
}

function insertVertex(index) {
  if (busy.value || pointerId !== null) return
  const [lng, lat] = vertices.value[index]
  const [nextLng, nextLat] = vertices.value[(index + 1) % vertices.value.length]
  vertices.value.splice(index + 1, 0, [(lng + nextLng) / 2, (lat + nextLat) / 2])
  selected.value = index + 1
  invalidatePreview()
}

function removeVertex() {
  if (busy.value || selected.value === null || vertices.value.length <= 3) return
  vertices.value.splice(selected.value, 1)
  selected.value = null
  invalidatePreview()
}

function reset() {
  vertices.value = draftGeometry.value.coordinates[0].slice(0, -1).map(point => [...point])
  selected.value = null
  invalidatePreview()
}

function payload() {
  return { revision: source.value.revision, coordinates: [[...vertices.value, vertices.value[0]], ...holes.value] }
}

onMounted(async () => {
  try {
    source.value = await getLandBoundary(props.land.id)
    reset()
  } catch (failure) {
    error.value = failure.message || '地块边界加载失败'
  } finally {
    loading.value = false
  }
})

async function loadPreview() {
  if (!changed.value || busy.value) return
  previewing.value = true
  invalidatePreview()
  try {
    preview.value = await previewLandBoundary(props.land.id, payload())
  } catch (failure) {
    error.value = failure.message || '边界校验失败'
  } finally {
    previewing.value = false
  }
}

async function save() {
  if (!preview.value || busy.value) return
  saving.value = true
  error.value = ''
  try {
    emit('saved', await saveLandBoundary(props.land.id, payload()))
  } catch (failure) {
    error.value = failure.message || '边界保存失败'
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.boundary-editor { display: grid; gap: 12px; min-height: 90px; }
.boundary-editor p { margin: 0; }
.boundary-map { display: block; width: 100%; touch-action: none; background: #f2f7f4; border: 1px solid #cedfd4; border-radius: 10px; }
.editor-actions, .area-preview { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; }
.edge-handle { cursor: copy; }
.vertex-handle { cursor: grab; }
.area-preview strong { color: #126542; }
</style>
