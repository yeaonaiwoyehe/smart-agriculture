<template>
  <el-dialog
    :model-value="true" :title="version ? '边界版本对比' : '边界微调'" width="min(820px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving"
    @close="emit('close')"
  >
    <div v-loading="loading" class="boundary-editor">
      <template v-if="source">
        <p v-if="version"><strong>{{ source.name || land.name }} · 版本 {{ version.id }}</strong>。灰色虚线为当前边界，绿色为选中的历史边界。</p>
        <p v-else><strong>{{ source.name || land.name }}</strong> · 在真实地图上拖动顶点调整边界，点边界线可在该处新增顶点。</p>
        <div ref="mapEl" class="boundary-map" aria-label="地块边界顶点编辑"></div>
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
import { loadAMap } from '@/utils/amap'
import { wgs84ToGcj02, gcj02ToWgs84 } from '@/utils/mapCoordinates'

const props = defineProps({
  land: { type: Object, required: true },
  version: { type: Object, default: null }
})
const emit = defineEmits(['close', 'saved'])
const mapEl = ref(null)
const source = ref(null)
const vertices = ref([])
const selected = ref(null)
const preview = ref(null)
const loading = ref(true)
const previewing = ref(false)
const saving = ref(false)
const error = ref('')

let AMap = null
let map = null
let outlinePoly = null
let versionPoly = null
let markers = []
let dragging = null

const draftGeometry = computed(() => props.version?.geometry ?? source.value?.geometry)
const holes = computed(() => draftGeometry.value?.coordinates.slice(1) || [])
const original = computed(() => source.value?.geometry.coordinates[0].slice(0, -1) || [])
const changed = computed(() => {
  if (!source.value || !vertices.value.length) return false
  return JSON.stringify([vertices.value, ...holes.value])
    !== JSON.stringify([original.value, ...source.value.geometry.coordinates.slice(1)])
})
const busy = computed(() => loading.value || previewing.value || saving.value)

const toGcj = (ring) => ring.map((p) => wgs84ToGcj02(p))

function invalidatePreview() {
  preview.value = null
  error.value = ''
}

function refreshOverlay() {
  if (!map || !AMap || !outlinePoly) return
  outlinePoly.setPath(toGcj([...vertices.value, vertices.value[0] || []]))
  markers.forEach((m, i) => {
    if (markers[i] && vertices.value[i]) {
      const [lng, lat] = wgs84ToGcj02(vertices.value[i])
      m.setPosition([lng, lat])
      m.setContent(markerHtml(i, i === selected.value))
    }
  })
}

function markerHtml(index, active) {
  return `<div data-index="${index}" style="width:${active ? 18 : 14}px;height:${active ? 18 : 14}px;border-radius:50%;background:${active ? '#126542' : '#30875e'};border:2px solid #fff;box-shadow:0 0 0 1px rgba(0,0,0,.35);cursor:grab"></div>`
}

function buildMarkers() {
  markers.forEach((m) => map?.remove(m))
  markers = []
  if (!map || !AMap || props.version) return
  vertices.value.forEach((p, i) => {
    const [lng, lat] = wgs84ToGcj02(p)
    const marker = new AMap.Marker({
      position: [lng, lat],
      anchor: 'center',
      draggable: true,
      content: markerHtml(i, i === selected.value),
      extData: { index: i }
    })
    marker.on('mousedown', () => { selected.value = i; dragging = i; refreshMarkerStates() })
    marker.on('dragstart', () => { dragging = i; selected.value = i })
    marker.on('dragend', () => {
      const pos = marker.getPosition()
      if (pos) vertices.value[i] = gcj02ToWgs84([pos.getLng(), pos.getLat()])
      dragging = null
      invalidatePreview()
      refreshOverlay()
    })
    map.add(marker)
    markers.push(marker)
  })
}

function refreshMarkerStates() {
  markers.forEach((m, i) => m.setContent(markerHtml(i, i === selected.value)))
}

function insertAtClick(lnglat) {
  if (busy.value || props.version) return
  const wgs = gcj02ToWgs84([lnglat.getLng(), lnglat.getLat()])
  // 插到最近的一条边上
  let bestEdge = -1
  let bestDist = Infinity
  for (let i = 0; i < vertices.value.length; i += 1) {
    const a = vertices.value[i]
    const b = vertices.value[(i + 1) % vertices.value.length]
    const d = distToSegment(wgs, a, b)
    if (d < bestDist) { bestDist = d; bestEdge = i }
  }
  if (bestEdge < 0) return
  vertices.value.splice(bestEdge + 1, 0, wgs)
  selected.value = bestEdge + 1
  invalidatePreview()
  buildMarkers()
  refreshOverlay()
}

function distToSegment(p, a, b) {
  const px = p[0], py = p[1], ax = a[0], ay = a[1], bx = b[0], by = b[1]
  const dx = bx - ax, dy = by - ay
  const len2 = dx * dx + dy * dy
  if (!len2) return Math.hypot(px - ax, py - ay)
  let t = ((px - ax) * dx + (py - ay) * dy) / len2
  t = Math.max(0, Math.min(1, t))
  return Math.hypot(px - (ax + t * dx), py - (ay + t * dy))
}

function removeVertex() {
  if (busy.value || selected.value === null || vertices.value.length <= 3) return
  vertices.value.splice(selected.value, 1)
  selected.value = null
  invalidatePreview()
  buildMarkers()
  refreshOverlay()
}

function reset() {
  vertices.value = draftGeometry.value.coordinates[0].slice(0, -1).map((point) => [...point])
  selected.value = null
  invalidatePreview()
  buildMarkers()
  refreshOverlay()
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
  if (source.value) await initMap()
})

async function initMap() {
  try {
    AMap = await loadAMap(['AMap.Polygon', 'AMap.Polyline'])
  } catch (e) {
    error.value = '高德地图加载失败：' + (e?.message || '未知错误')
    return
  }
  const ring = draftGeometry.value?.coordinates?.[0]
  if (!ring?.length || !mapEl.value) return
  map = new AMap.Map(mapEl.value, { viewMode: '2D', zoom: 16, center: wgs84ToGcj02(ring[0]) })
  if (props.version) {
    // 版本对比：当前边界（灰虚线）+ 历史边界（绿）
    const p1 = new AMap.Polygon({ path: toGcj(source.value.geometry.coordinates[0]), strokeColor: '#6e887c', strokeWeight: 2, strokeStyle: 'dashed', fillOpacity: 0 })
    const p2 = new AMap.Polygon({ path: toGcj(props.version.geometry.coordinates[0]), strokeColor: '#287453', strokeWeight: 2, fillColor: '#cfe8d9', fillOpacity: 0.45 })
    map.add([p1, p2])
    map.setFitView([p1, p2])
    return
  }
  outlinePoly = new AMap.Polygon({
    path: toGcj([...vertices.value, vertices.value[0]]),
    strokeColor: '#287453',
    strokeWeight: 2,
    fillColor: '#cfe8d9',
    fillOpacity: 0.45
  })
  outlinePoly.on('click', (event) => { if (event?.lnglat) insertAtClick(event.lnglat) })
  map.add(outlinePoly)
  map.setFitView([outlinePoly])
  buildMarkers()
}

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
.boundary-map { width: 100%; height: 400px; border-radius: 10px; background: #f2f7f4; border: 1px solid #cedfd4; }
.editor-actions, .area-preview { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; }
.area-preview strong { color: #126542; }
</style>
