<template>
  <div class="amap-wrap" :style="{ height: height + 'px' }">
    <div ref="mapEl" class="amap-canvas" />
    <div v-if="live" class="amap-live"><span class="dot" />实时数据 · {{ live }}</div>
    <div class="amap-toolbar">
      <button type="button" title="放大" @click="zoom(1)">＋</button>
      <button type="button" title="缩小" @click="zoom(-1)">－</button>
      <button type="button" title="复位" @click="fitAll">复位</button>
      <button type="button" title="卫星图" @click="toggleSatellite">卫星</button>
      <button type="button" title="路况图" @click="toggleRoadNet">路况</button>
    </div>
    <div v-if="error" class="amap-error">高德地图加载失败：{{ error }}</div>
    <div v-else-if="empty" class="amap-empty">暂无坐标数据 · 已加载高德底图</div>
  </div>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { loadAMap } from '@/utils/amap'

const props = defineProps({
  lands: { type: Array, default: () => [] },
  machines: { type: Array, default: () => [] },
  heat: { type: Array, default: () => [] },
  tracks: { type: Array, default: () => [] },
  activeTrack: { type: Array, default: () => [] },
  // 断点索引：第 i 个点开始新分段，与 i-1 点不相连（与 FarmMap SVG 的 splitTrack 语义一致）
  breakBefore: { type: Array, default: () => [] },
  playIndex: { type: Number, default: -1 },
  anomalies: { type: Array, default: () => [] },
  selectedLand: { type: String, default: '' },
  height: { type: Number, default: 420 },
  showLabels: { type: Boolean, default: true },
  showLegend: { type: Boolean, default: true },
  live: { type: String, default: '' }
})
// error：高德 API 加载/初始化失败时上报给父组件，由父组件回退到内置 SVG 示意图
const emit = defineEmits(['select-land', 'select-machine', 'error'])

const mapEl = ref(null)
const error = ref('')
// 无任何可绘制坐标时仍显示底图，仅叠加空态提示（不切换渲染模式）
const empty = ref(false)
let AMap = null
let map = null
const overlays = []
let markerMap = new Map()
// 地块 id → Polygon，选中变化时只改样式，不重建覆盖物
const landPolys = new Map()
let anomalyOverlays = []
let headMarker = null
// 当前轨迹的原始坐标序列（保留原始下标，供异常点/播放头按索引取点）
let activePath = []
let satelliteLayer = null
let roadNetLayer = null

const clearOverlays = () => {
  overlays.splice(0).forEach((o) => { try { map?.remove(o) } catch (e) {} })
  markerMap.clear()
  landPolys.clear()
  anomalyOverlays = []
  headMarker = null
  activePath = []
}

const toLngLat = (p) => {
  if (!p) return null
  if (Array.isArray(p)) return p.length >= 2 ? [Number(p[0]), Number(p[1])] : null
  if (p.longitude !== undefined) return [Number(p.longitude), Number(p.latitude)]
  return null
}

function draw() {
  if (!map || !AMap) return
  clearOverlays()

  const allPoints = []
  addLands(allPoints)
  addTracks(allPoints)
  addMachines(allPoints)
  addHeat(allPoints)

  if (allPoints.length) map.setFitView(null, false, [40, 40, 40, 40])
  empty.value = allPoints.length === 0
}

function addLands(allPoints) {
  props.lands.forEach((l) => {
    const pts = (l.lnglat && l.lnglat.length ? l.lnglat : l.points).map(toLngLat).filter(Boolean)
    if (!pts.length) return
    allPoints.push(...pts.map((p) => new AMap.LngLat(p[0], p[1])))
    const polygon = new AMap.Polygon({
      path: pts,
      strokeColor: props.selectedLand === String(l.id) ? '#0f5537' : '#3b8f66',
      strokeWeight: props.selectedLand === String(l.id) ? 3 : 1.5,
      fillColor: props.selectedLand === String(l.id) ? '#a8e3c1' : '#b7e6cb',
      fillOpacity: 0.45,
      cursor: 'pointer'
    })
    polygon.on('click', () => emit('select-land', l))
    map.add(polygon); overlays.push(polygon)
    landPolys.set(String(l.id), polygon)

    if (props.showLabels) {
      const c = toLngLat(l.centerLngLat || l.center) || pts[0]
      const marker = new AMap.Marker({
        position: c,
        content: `<div style="background:#fff;border:1px solid #dfe8e2;border-radius:5px;padding:2px 6px;font-size:11px;color:#28473a;white-space:nowrap">${l.name} · ${l.area}亩</div>`,
        offset: new AMap.Pixel(-30, -12)
      })
      map.add(marker); overlays.push(marker)
    }
  })
}

function addTracks(allPoints) {
  const collect = (seg) => {
    const lls = seg.map((p) => new AMap.LngLat(p[0], p[1]))
    allPoints.push(...lls)
    return lls
  }
  const addSegments = (segments, color, weight, opacity) => {
    segments.forEach((seg) => {
      if (seg.length < 2) return
      const line = new AMap.Polyline({ path: collect(seg), strokeColor: color, strokeWeight: weight, strokeOpacity: opacity })
      map.add(line); overlays.push(line)
    })
  }

  // 历史轨迹本身已按线分组，不含断点语义（与 SVG 一致）
  props.tracks.forEach((t) => {
    const path = (t || []).map(toLngLat).filter(Boolean)
    if (path.length >= 2) addSegments([path], '#9fb6a8', 3, 0.6)
  })

  // 当前轨迹保留原始下标：异常点与播放位置仍按原轨迹索引取，不因拆段改变含义
  const path = (props.activeTrack || []).map(toLngLat)
  activePath = path
  const breaks = new Set((props.breakBefore || [])
    .map(Number)
    .filter((n) => Number.isInteger(n) && n > 0 && n < path.length))
  const segments = []
  let current = []
  const flush = () => {
    if (current.length) segments.push(current)
    current = []
  }
  path.forEach((p, index) => {
    // 断点或非法点处强制断开，禁止跨断点/断点空洞连线
    if (index === 0 || breaks.has(index) || !p) flush()
    if (p) current.push(p)
  })
  flush()
  addSegments(segments, '#0f5537', 5, 0.9)
  updateHead()
  renderAnomalies()
}

// 播放头单独维护：playIndex 变化时只移动标记，不整图重绘
function updateHead() {
  if (!map || !AMap) return
  if (headMarker) {
    try { map.remove(headMarker) } catch (e) {}
    const i = overlays.indexOf(headMarker)
    if (i >= 0) overlays.splice(i, 1)
    headMarker = null
  }
  const p = props.playIndex >= 0 ? activePath[props.playIndex] : null
  if (!p) return
  headMarker = new AMap.Marker({
    position: p,
    content: '<div style="width:14px;height:14px;background:#fff;border:3px solid #0f5537;border-radius:50%"></div>'
  })
  map.add(headMarker); overlays.push(headMarker)
}

// 异常点单独维护：先清理旧标记再按原始轨迹下标重建，避免残留/重复
function renderAnomalies() {
  if (!map || !AMap) return
  anomalyOverlays.forEach((m) => {
    try { map.remove(m) } catch (e) {}
    const i = overlays.indexOf(m)
    if (i >= 0) overlays.splice(i, 1)
  })
  anomalyOverlays = []
  ;(props.anomalies || []).forEach((a) => {
    const p = activePath[a.point]
    if (!p) return
    const marker = new AMap.Marker({
      position: p,
      content: `<div style="background:#e04b4b;color:#fff;font-size:10px;padding:2px 6px;border-radius:4px">${a.type || '异常'}</div>`
    })
    map.add(marker); overlays.push(marker); anomalyOverlays.push(marker)
  })
}

// 选中地块只切换描边/填充样式，不重建覆盖物
function applyLandSelection() {
  if (!map || !AMap) return
  const selected = String(props.selectedLand || '')
  landPolys.forEach((polygon, id) => {
    const on = id === selected
    polygon.setOptions({
      strokeColor: on ? '#0f5537' : '#3b8f66',
      strokeWeight: on ? 3 : 1.5,
      fillColor: on ? '#a8e3c1' : '#b7e6cb'
    })
  })
}

function addMachines(allPoints) {
  props.machines.forEach((m, i) => {
    const p = toLngLat(m.lnglat) || toLngLat(m.pos)
    if (!p) return
    const ll = new AMap.LngLat(p[0], p[1])
    allPoints.push(ll)
    const onlineText = m.hasOnlineStatus ? (m.online ? '在线' : '离线') : '在线状态暂无'
    // 沿用老版本的农机图标 trunk.png（放在 public/images 下）
    const icon = new AMap.Icon({
      image: '/images/trunk.png',
      size: new AMap.Size(20, 20),
      imageSize: new AMap.Size(20, 20)
    })
    const marker = new AMap.Marker({
      position: ll,
      icon,
      offset: new AMap.Pixel(-10, -10),
      title: `${m.name || m.id} · ${onlineText}${m.workStatus ? ` · ${m.workStatus}` : ''}`
    })
    marker.on('click', () => emit('select-machine', m))
    map.add(marker); overlays.push(marker); markerMap.set(String(m.id), marker)
  })
}

function addHeat(allPoints) {
  if (!props.heat?.length || !AMap.HeatMap) return
  try {
    const heatmap = new AMap.HeatMap(map, { radius: 25, opacity: [0, 0.6] })
    const data = props.heat.map((h) => {
      const p = toLngLat(h)
      return p ? { lng: p[0], lat: p[1], count: Number(h[2] ?? 1) } : null
    }).filter(Boolean)
    if (data.length) {
      heatmap.setDataSet({ data, max: 4 })
      overlays.push(heatmap)
    }
  } catch (e) { /* 热力插件未加载时忽略 */ }
}

const zoom = (d) => { if (map) d > 0 ? map.zoomIn() : map.zoomOut() }
const fitAll = () => { if (map) map.setFitView(null, false, [40, 40, 40, 40]) }

const toggleSatellite = () => {
  if (!map || !AMap.TileLayer?.Satellite) return
  if (satelliteLayer) {
    map.remove(satelliteLayer); satelliteLayer = null
  } else {
    satelliteLayer = new AMap.TileLayer.Satellite()
    map.add(satelliteLayer)
  }
}
const toggleRoadNet = () => {
  if (!map || !AMap.TileLayer?.RoadNet) return
  if (roadNetLayer) {
    map.remove(roadNetLayer); roadNetLayer = null
  } else {
    roadNetLayer = new AMap.TileLayer.RoadNet()
    map.add(roadNetLayer)
  }
}

onMounted(async () => {
  try {
    AMap = await loadAMap(['AMap.Polygon', 'AMap.Polyline', 'AMap.Marker', 'AMap.HeatMap', 'AMap.ToolBar', 'AMap.Scale', 'AMap.TileLayer.Satellite', 'AMap.TileLayer.RoadNet'])
    map = new AMap.Map(mapEl.value, { zoom: 12, viewMode: '2D' })
    map.addControl(new AMap.ToolBar({ position: 'RB' }))
    map.addControl(new AMap.Scale())
    draw()
  } catch (e) {
    error.value = e.message
    // 交给父组件决定是否回退到 SVG（Key 缺失、域名白名单未配、网络不通都会走到这里）
    emit('error', e)
  }
})

watch(() => [props.lands, props.machines, props.tracks, props.activeTrack, props.breakBefore, props.heat], draw, { deep: false })
watch(() => props.selectedLand, applyLandSelection)
watch(() => props.playIndex, updateHead)
watch(() => props.anomalies, renderAnomalies)
onBeforeUnmount(() => { clearOverlays(); try { map?.destroy() } catch (e) {} })
</script>

<style scoped>
.amap-wrap { position: relative; border-radius: 12px; overflow: hidden; border: 1px solid var(--border); background: #eef4f0; }
.amap-canvas { width: 100%; height: 100%; }
.amap-live { position: absolute; right: 12px; top: 12px; z-index: 3; display: flex; align-items: center; gap: 6px; padding: 5px 9px; border-radius: 7px; background: rgba(255,255,255,.92); border: 1px solid var(--border); font-size: 10.5px; color: var(--text-2); }
.dot { width: 6px; height: 6px; border-radius: 50%; background: #1fae6b; }
.amap-toolbar { position: absolute; left: 12px; top: 12px; z-index: 3; display: flex; flex-direction: column; align-items: flex-start; gap: 6px; }
.amap-toolbar button {
  /* 固定 28px 宽会把“复位/卫星/路况”两个汉字挤成竖排，改为按横排文字自适应 */
  width: auto;
  min-width: 54px;
  height: 28px;
  padding: 0 8px;
  border-radius: 7px;
  border: 1px solid var(--border);
  background: rgba(255,255,255,.94);
  color: var(--text-2);
  cursor: pointer;
  font-size: 12px;
  line-height: 1;
  white-space: nowrap;
  word-break: keep-all;
  writing-mode: horizontal-tb;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  flex: 0 0 auto;
}
.amap-error { position: absolute; inset: 0; display: grid; place-items: center; background: rgba(255,255,255,.9); color: #c53030; font-size: 13px; }
.amap-empty {
  position: absolute; left: 50%; top: 50%; transform: translate(-50%, -50%);
  z-index: 2; pointer-events: none; padding: 6px 12px; border-radius: 7px;
  background: rgba(255,255,255,.92); border: 1px solid var(--border);
  font-size: 11px; color: var(--text-2);
}
</style>
