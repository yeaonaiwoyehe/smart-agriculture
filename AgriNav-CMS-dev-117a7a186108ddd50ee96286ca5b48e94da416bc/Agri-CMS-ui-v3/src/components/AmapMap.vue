<template>
  <div class="amap-wrap" :style="{ height: height + 'px' }">
    <div ref="mapEl" class="amap-canvas" />
    <div v-if="live" class="amap-live">
      <strong v-if="fitTrack && lands[0]?.name">{{ lands[0].name }}</strong>
      <span class="amap-live-status"><span class="dot" />{{ fitTrack ? (useSatellite ? '卫星影像' : '高德地图') : '实时数据' }} · {{ live }}</span>
    </div>
    <div class="amap-toolbar">
      <button type="button" title="放大" @click="zoom(1)">＋</button>
      <button type="button" title="缩小" @click="zoom(-1)">－</button>
      <button type="button" title="复位" @click="resetView">复位</button>
      <button type="button" :title="useSatellite ? '切换街道图' : '切换卫星图'" @click="toggleSatellite">{{ useSatellite ? '街道' : '卫星' }}</button>
      <button v-if="!fitTrack" type="button" title="路网图" @click="toggleRoadNet">路网</button>
    </div>
    <div v-if="fitTrack && showLegend && activeTrack.length" class="amap-legend">
      <span><i class="land-key" />地块边界</span>
      <span><i class="track-key" />{{ planned ? '计划路线' : '作业轨迹' }}</span>
    </div>
    <div v-if="error" class="amap-error">高德地图加载失败：{{ error }}</div>
    <div v-else-if="empty" class="amap-empty">暂无坐标数据 · 已加载高德底图</div>
  </div>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { loadAMap } from '@/utils/amap'
import { wgs84ToGcj02 } from '@/utils/mapCoordinates'

const props = defineProps({
  lands: { type: Array, default: () => [] },
  fitTrack: { type: Boolean, default: false },
  machines: { type: Array, default: () => [] },
  heat: { type: Array, default: () => [] },
  tracks: { type: Array, default: () => [] },
  activeTrack: { type: Array, default: () => [] },
  planned: Boolean,
  // 断点索引：第 i 个点开始新分段，与 i-1 点不相连（与 FarmMap SVG 的 splitTrack 语义一致）
  breakBefore: { type: Array, default: () => [] },
  playIndex: { type: Number, default: -1 },
  anomalies: { type: Array, default: () => [] },
  selectedLand: { type: String, default: '' },
  // 视野适配的稳定标识（如选中的实时作业单/历史作业单 id）：只有它变化才重新 fit，
  // 轨迹增长/定时刷新不重置用户手动放大后的视野
  fitKey: { type: String, default: '' },
  height: { type: Number, default: 420 },
  showLabels: { type: Boolean, default: true },
  showLegend: { type: Boolean, default: true },
  // 是否已完工：没干完不画「终点」，避免看成作业已经收尾
  finished: { type: Boolean, default: false },
  live: { type: String, default: '' }
})
// error：高德 API 加载/初始化失败时上报给父组件，由父组件回退到内置 SVG 示意图
const emit = defineEmits(['select-land', 'select-machine', 'error'])

const mapEl = ref(null)
const error = ref('')
// 无任何可绘制坐标时仍显示底图，仅叠加空态提示（不切换渲染模式）
const empty = ref(false)
const useSatellite = ref(false)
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
let focusOverlays = []
let lastView = ''
// 当前选择（决定适配范围的稳定键） & 用户是否手动缩放/拖动过地图
let lastSelectionKey = ''
let userMoved = false
const markUserMoved = () => { userMoved = true }

const clearOverlays = () => {
  overlays.splice(0).forEach((o) => { try { map?.remove(o) } catch (e) {} })
  markerMap.clear()
  landPolys.clear()
  anomalyOverlays = []
  headMarker = null
  activePath = []
  focusOverlays = []
}

const toLngLat = (p) => {
  if (!p) return null
  const [lng, lat] = (Array.isArray(p) ? p : [p.longitude, p.latitude]).map(Number)
  if (!Number.isFinite(lng) || !Number.isFinite(lat) || Math.abs(lng) > 180 || Math.abs(lat) > 90) return null
  // 平台存储（地块边界 / 轨迹 / 农机位置）统一是 WGS-84；高德底图是 GCJ-02。
  // 以前只在 fitTrack 时换算，导致地块在地图上整体偏移约 500 米，这里统一换算。
  return wgs84ToGcj02([lng, lat])
}

function draw() {
  if (!map || !AMap) return
  clearOverlays()

  const allPoints = []
  addLands(allPoints)
  addTracks(allPoints)
  addMachines(allPoints)
  addHeat(allPoints)

  empty.value = allPoints.length === 0

  // 选择变化（切换实时机手/历史作业单/地块）时重新允许自动适配
  const selectionKey = props.fitTrack ? `${props.fitKey}|${props.selectedLand}` : 'all'
  if (selectionKey !== lastSelectionKey) {
    lastSelectionKey = selectionKey
    userMoved = false
    lastView = ''
  }

  if (empty.value) {
    lastView = ''
  } else if (!userMoved) {
    // 用户还没手动缩放/拖动时，跟随数据变化自动适配；
    // 一旦用户手动放大/拖动（userMoved=true），定时刷新和轨迹增长都不再重置视野，直到点「复位」或切换作业单
    const bounds = focusOverlays.map((overlay) => overlay.getBounds()?.toString())
    const viewKey = [
      props.fitTrack ? `${props.fitKey}|${props.selectedLand}` : '',
      ...bounds
    ].join('|')
    if (viewKey !== lastView) {
      lastView = viewKey
      fitAll()
    }
  }
}

function addLands(allPoints) {
  props.lands.forEach((l) => {
    const pts = (l.lnglat && l.lnglat.length ? l.lnglat : l.points).map(toLngLat).filter(Boolean)
    if (!pts.length) return
    allPoints.push(...pts.map((p) => new AMap.LngLat(p[0], p[1])))
    const polygon = new AMap.Polygon({
      path: pts,
      // 卫星底图下用白线 + 淡绿填充：深绿描边会和绿色地块糊成一片，看不清边界
      strokeColor: props.fitTrack ? '#ffffff' : props.selectedLand === String(l.id) ? '#0f5537' : '#3b8f66',
      strokeWeight: props.fitTrack ? 2.5 : props.selectedLand === String(l.id) ? 3 : 1.5,
      strokeOpacity: props.fitTrack ? 0.95 : 1,
      fillColor: props.fitTrack ? '#7bf1a8' : props.selectedLand === String(l.id) ? '#a8e3c1' : '#b7e6cb',
      fillOpacity: props.fitTrack ? 0.1 : 0.45,
      cursor: 'pointer'
    })
    polygon.on('click', () => emit('select-land', l))
    map.add(polygon); overlays.push(polygon)
    landPolys.set(String(l.id), polygon)
    focusOverlays.push(polygon)

    if (props.showLabels) {
      const c = toLngLat(l.centerLngLat || l.center) || pts[0]
      const marker = new AMap.Marker({
        position: c,
        content: `<div style="cursor:pointer;background:#fff;border:1px solid #dfe8e2;border-radius:5px;padding:2px 6px;font-size:11px;color:#28473a;white-space:nowrap">${l.name} · ${l.area}亩</div>`,
        offset: new AMap.Pixel(-30, -12)
      })
      // 标签覆盖在地块中心，用户往往直接点名字；这里也派发同一事件
      marker.on('click', () => emit('select-land', l))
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
  const addSegments = (segments, style, focus = false) => {
    segments.forEach((seg) => {
      if (seg.length < 2) return
      const line = new AMap.Polyline({ path: collect(seg), ...style })
      map.add(line); overlays.push(line)
      if (focus) focusOverlays.push(line)
    })
  }

  // 历史轨迹本身已按线分组，不含断点语义（与 SVG 一致）
  props.tracks.forEach((t) => {
    const path = (t || []).map(toLngLat).filter(Boolean)
    if (path.length >= 2) addSegments([path], { strokeColor: '#9fb6a8', strokeWeight: 3, strokeOpacity: 0.6 })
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
  const activeStyle = props.fitTrack
    ? { strokeColor: '#ffb020', strokeWeight: 6, isOutline: true, outlineColor: 'rgba(12,22,16,.9)', borderWeight: 2.4, zIndex: 60 }
    : { strokeColor: '#0f5537', strokeWeight: 5, strokeOpacity: 0.9 }
  if (props.planned) activeStyle.strokeOpacity = 1
  addSegments(segments, activeStyle, true)
  if (!props.planned) renderEndpoints(path.filter(Boolean))
  updateHead()
  renderAnomalies()
}

// 起止点：起点绿色实心、终点红色实心，让机手一眼看出作业从哪儿开始、到哪儿结束
function renderEndpoints(points) {
  if (!map || !AMap || !props.fitTrack || !points.length) return
  const dot = (color, label) =>
    `<div style="display:flex;align-items:center;gap:4px;font-size:11px;color:#fff;text-shadow:0 1px 2px rgba(0,0,0,.6)">` +
    `<span style="width:10px;height:10px;border-radius:50%;background:${color};border:2px solid #fff;box-shadow:0 0 0 1px rgba(0,0,0,.35)"></span>${label}</div>`
  const first = points[0]
  const last = points[points.length - 1]
  const start = new AMap.Marker({
    position: first, anchor: 'center', zIndex: 120,
    content: `<div style="transform:translate(6px,-18px)">${dot('#22c55e', '起点')}</div>`
  })
  map.add(start); overlays.push(start)
  if (props.finished && points.length > 1) {
    const end = new AMap.Marker({
      position: last, anchor: 'center', zIndex: 120,
      content: `<div style="transform:translate(6px,-18px)">${dot('#ef4444', '终点')}</div>`
    })
    map.add(end); overlays.push(end)
  }
}

// 播放头单独维护：playIndex 变化时只移动标记，不整图重绘
// 农机 logo（内联 SVG），并按相邻点方位角旋转，方向跟随轨迹
function bearing(prev, curr) {
  if (!prev || !curr) return 0
  const toRad = (d) => (d * Math.PI) / 180
  const toDeg = (r) => (r * 180) / Math.PI
  const lng1 = toRad(prev[0])
  const lng2 = toRad(curr[0])
  const lat1 = toRad(prev[1])
  const lat2 = toRad(curr[1])
  const y = Math.sin(lng2 - lng1) * Math.cos(lat2)
  const x = Math.cos(lat1) * Math.sin(lat2) -
    Math.sin(lat1) * Math.cos(lat2) * Math.cos(lng2 - lng1)
  return (toDeg(Math.atan2(y, x)) + 360) % 360
}

function tractorContent(angle) {
  const svg =
    '<svg xmlns="http://www.w3.org/2000/svg" width="36" height="36" viewBox="0 0 36 36">' +
    '<circle cx="18" cy="18" r="16" fill="#ffffffd9" stroke="#075d43" stroke-width="1.6"/>' +
    '<rect x="9" y="13" width="13" height="7" rx="2" fill="#1f8a52"/>' +
    '<rect x="19" y="15" width="6" height="5" rx="1.5" fill="#2fa867"/>' +
    '<rect x="11" y="9" width="6" height="5" rx="1" fill="#0f6b3f"/>' +
    '<circle cx="13" cy="22" r="3.6" fill="#26332b"/>' +
    '<circle cx="13" cy="22" r="1.4" fill="#9fb4a8"/>' +
    '<circle cx="23" cy="22" r="2.5" fill="#26332b"/>' +
    '<circle cx="23" cy="22" r="1" fill="#9fb4a8"/>' +
    '</svg>'
  return `<div style="transform:rotate(${angle}deg);width:36px;height:36px;filter:drop-shadow(0 1px 2px rgba(0,0,0,.3))">${svg}</div>`
}

function updateHead() {
  if (!map || !AMap) return
  const p = props.playIndex >= 0 ? activePath[props.playIndex] : null
  if (!p) {
    headMarker?.hide()
    return
  }
  const angle = bearing(activePath[props.playIndex - 1], p)
  if (headMarker) {
    headMarker.setContent(tractorContent(angle))
    headMarker.setPosition(p)
    headMarker.show()
    return
  }
  headMarker = new AMap.Marker({
    position: p,
    anchor: 'center',
    zIndex: 130,
    content: tractorContent(angle)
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
  const list = props.anomalies || []
  // 异常点多时只画小圆点（悬停看类型），否则每个点都挂文字标签会把地图糊满
  const dense = list.length > 12
  list.forEach((a) => {
    // 优先用异常事件自带坐标；没有坐标时才退回轨迹下标（下标只在同源回放下才准）
    const hasCoord = Number.isFinite(Number(a.lng)) && Number.isFinite(Number(a.lat))
    const p = hasCoord ? [Number(a.lng), Number(a.lat)] : activePath[a.point]
    if (!p) return
    const marker = new AMap.Marker({
      position: p,
      anchor: dense ? 'center' : 'bottom-center',
      content: dense
        ? `<div title="${a.type || '异常'}" style="width:7px;height:7px;background:#e04b4b;border:1px solid #fff;border-radius:50%;box-shadow:0 0 0 2px rgba(224,75,75,.25)"></div>`
        : `<div style="background:#e04b4b;color:#fff;font-size:10px;padding:2px 6px;border-radius:4px">${a.type || '异常'}</div>`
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
      strokeColor: props.fitTrack ? '#98f5c8' : on ? '#0f5537' : '#3b8f66',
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

const zoom = (d) => { if (!map) return; userMoved = true; d > 0 ? map.zoomIn() : map.zoomOut() }
const resetView = () => {
  if (!map) return
  userMoved = false
  lastView = ''
  lastSelectionKey = ''
  fitAll()
}
const fitAll = () => {
  if (!map) return
  if (props.fitTrack && focusOverlays.length) {
    map.setFitView(focusOverlays, true, [80, 94, 80, 94], 19)
  } else {
    map.setFitView(null, false, [40, 40, 40, 40])
  }
}

const toggleSatellite = () => {
  if (!map || !AMap.TileLayer?.Satellite) return
  if (satelliteLayer) {
    map.remove(satelliteLayer); satelliteLayer = null
  } else {
    satelliteLayer = new AMap.TileLayer.Satellite()
    map.add(satelliteLayer)
  }
  useSatellite.value = Boolean(satelliteLayer)
  if (props.fitTrack && useSatellite.value !== Boolean(roadNetLayer)) toggleRoadNet()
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
    if (!mapEl.value) return
    map = new AMap.Map(mapEl.value, { zoom: 12, viewMode: '2D' })
    if (props.fitTrack) toggleSatellite()
    map.addControl(new AMap.ToolBar({ position: 'RB' }))
    map.addControl(new AMap.Scale())
    // 用户在地图上拖动/滚轮/点击原生缩放控件后，停止自动 fit
    mapEl.value.addEventListener('pointerdown', markUserMoved, true)
    mapEl.value.addEventListener('wheel', markUserMoved, { passive: true, capture: true })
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
watch(() => props.fitTrack, () => {
  if (map && useSatellite.value !== props.fitTrack) toggleSatellite()
  if (!props.fitTrack && roadNetLayer) toggleRoadNet()
  userMoved = false
  lastSelectionKey = ''
  lastView = ''
  draw()
})
onBeforeUnmount(() => {
  const el = mapEl.value
  if (el) {
    el.removeEventListener('pointerdown', markUserMoved, true)
    el.removeEventListener('wheel', markUserMoved, { capture: true })
  }
  clearOverlays()
  try { map?.destroy() } catch (e) {}
})
</script>

<style scoped>
.amap-wrap { position: relative; border-radius: 12px; overflow: hidden; border: 1px solid var(--border); background: #eef4f0; }
.amap-canvas { width: 100%; height: 100%; }
.amap-live { position: absolute; right: 12px; top: 12px; z-index: 3; display: grid; gap: 3px; padding: 5px 9px; border-radius: 7px; background: rgba(255,255,255,.92); border: 1px solid var(--border); font-size: 10.5px; color: var(--text-2); }
.amap-live strong { color: #24352c; font-size: 12px; }
.amap-live-status { display: flex; align-items: center; gap: 6px; }
.amap-legend { position: absolute; bottom: 22px; left: 50%; z-index: 3; transform: translateX(-50%); display: flex; gap: 12px; padding: 6px 10px; border-radius: 6px; background: rgba(255,255,255,.94); color: #24352c; font-size: 11px; white-space: nowrap; pointer-events: none; }
.amap-legend span { display: flex; align-items: center; gap: 4px; }
.amap-legend i { width: 13px; height: 3px; border-radius: 2px; }
.amap-legend .land-key { background: #7bf1a8; border: 1px solid #fff; }
.amap-legend .track-key { background: #ffb020; }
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
