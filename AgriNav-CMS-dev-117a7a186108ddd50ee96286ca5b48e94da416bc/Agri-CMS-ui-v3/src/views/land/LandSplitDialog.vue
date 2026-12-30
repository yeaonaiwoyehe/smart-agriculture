<template>
  <el-dialog
    :model-value="true" title="拆分地块" width="min(820px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving"
    @close="emit('close')"
  >
    <div v-loading="loading" class="split-editor">
      <template v-if="source">
        <p><strong>{{ source.name || land.name }}</strong> · 在真实地图上点两下（地块边界两侧各一次），画一条穿过地块的直线。</p>
        <div ref="mapEl" class="split-map" aria-label="地块边界和切割线"></div>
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
import { loadAMap } from '@/utils/amap'
import { wgs84ToGcj02, gcj02ToWgs84 } from '@/utils/mapCoordinates'

const props = defineProps({ land: { type: Object, required: true } })
const emit = defineEmits(['close', 'saved'])
const colors = ['#a8d9bb', '#a9cce7']
const source = ref(null)
const mapEl = ref(null)
const points = ref([])
const preview = ref(null)
const loading = ref(true)
const previewing = ref(false)
const saving = ref(false)
const error = ref('')
const busy = computed(() => loading.value || previewing.value || saving.value)

// AMap 覆盖物（地图是 GCJ-02 底图，业务坐标是 WGS-84）
let AMap = null
let map = null
let polygon = null
let line = null
let markers = []
let previewPolys = []

const toGcj = (ring) => ring.map((p) => wgs84ToGcj02(p))

function onMapClick(event) {
  if (busy.value || points.value.length === 2 || !event?.lnglat) return
  // 点击点是 GCJ-02，存回 WGS-84 与后端/核算保持一致
  points.value.push(gcj02ToWgs84([event.lnglat.getLng(), event.lnglat.getLat()]))
  error.value = ''
  drawLine()
}

function clearLine() {
  if (line) { map?.remove(line); line = null }
  markers.forEach((m) => map?.remove(m))
  markers = []
}

function drawLine() {
  if (!map || !AMap) return
  clearLine()
  const pts = points.value.map((p) => wgs84ToGcj02(p))
  if (pts.length === 2) {
    line = new AMap.Polyline({ path: pts, strokeColor: '#9b472e', strokeWidth: 3, strokeStyle: 'dashed' })
    map.add(line)
  }
  points.value.forEach((p) => {
    const [lng, lat] = wgs84ToGcj02(p)
    const marker = new AMap.Marker({
      position: [lng, lat],
      anchor: 'center',
      content: '<div style="width:12px;height:12px;border-radius:50%;background:#9b472e;border:2px solid #fff;box-shadow:0 0 0 1px rgba(0,0,0,.3)"></div>'
    })
    map.add(marker)
    markers.push(marker)
  })
}

function drawPreview() {
  previewPolys.forEach((p) => map?.remove(p))
  previewPolys = []
  if (!preview.value || !map || !AMap) return
  preview.value.parts.forEach((part, index) => {
    const ring = part.geometry?.coordinates?.[0]
    if (!ring?.length) return
    const poly = new AMap.Polygon({
      path: toGcj(ring),
      strokeColor: '#315f54',
      strokeWeight: 2,
      fillColor: colors[index] || '#a8d9bb',
      fillOpacity: 0.45
    })
    map.add(poly)
    previewPolys.push(poly)
  })
}

function clear() {
  points.value = []
  preview.value = null
  error.value = ''
  clearLine()
  drawPreview()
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
    loading.value = false
    return
  } finally {
    if (!source.value) loading.value = false
  }
  loading.value = false
  await initMap()
})

async function initMap() {
  try {
    AMap = await loadAMap(['AMap.Polygon'])
  } catch (e) {
    error.value = '高德地图加载失败：' + (e?.message || '未知错误')
    return
  }
  const ring = source.value?.geometry?.coordinates?.[0]
  if (!ring?.length || !mapEl.value) return
  map = new AMap.Map(mapEl.value, { viewMode: '2D', zoom: 16, center: wgs84ToGcj02(ring[0]) })
  polygon = new AMap.Polygon({
    path: toGcj(ring),
    strokeColor: '#287453',
    strokeWeight: 2,
    fillColor: '#cfe8d9',
    fillOpacity: 0.45
  })
  map.add(polygon)
  map.setFitView([polygon])
  map.on('click', onMapClick)
}

async function requestPreview() {
  if (busy.value || points.value.length !== 2) return
  previewing.value = true
  preview.value = null
  error.value = ''
  try {
    preview.value = await previewLandSplit(props.land.id, cutLine(source.value.revision))
    drawPreview()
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
  width: 100%; height: 400px; background: #f2f7f4;
  border: 1px solid #cedfd4; border-radius: 10px;
}
.split-areas { display: flex; flex-wrap: wrap; gap: 8px 18px; }
.split-areas i { display: inline-block; width: 10px; height: 10px; border-radius: 2px; margin-right: 6px; }
</style>
