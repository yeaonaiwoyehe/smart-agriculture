<script setup lang="ts">
import { computed, getCurrentInstance, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { Plot } from '@/types'

declare global {
  interface Window {
    AMap: any
    _AMapSecurityConfig: any
  }
}

interface MapPoint {
  latitude: number
  longitude: number
  timestamp?: number
}

const props = withDefaults(
  defineProps<{
    plot?: Plot | null
    trajectory?: MapPoint[]
    executed?: MapPoint[]
    current?: MapPoint | null
    heightRpx?: number
    widthRpx?: number
    legend?: boolean
    planned?: boolean
    /** schematic（示意图，默认） / normal（普通地图） / satellite（卫星影像） */
    mode?: 'schematic' | 'normal' | 'satellite'
    /** 是否允许用户在 UI 上切换模式 */
    switchable?: boolean
  }>(),
  { heightRpx: 420, widthRpx: 686, trajectory: () => [], executed: () => [], current: null, legend: true, mode: 'satellite', switchable: true }
)

const instance = getCurrentInstance()
const canvasId = `plotmap${Math.random().toString(36).slice(2, 9)}`
const sys = uni.getSystemInfoSync()
// 地图/画布尺寸取「实际容器宽度」，不能直接用 windowWidth：
// 在电脑浏览器（评委演示、F11 全屏、分屏）里 windowWidth 是整屏宽度，
// 而组件只占中间一列，按整屏宽度画会让多边形和地图瓦片全部跑到可视区右侧之外（表现为一片空白）。
const sysWidth = Math.floor((sys.windowWidth * props.widthRpx) / 750)
const boxWidth = ref(0)
const widthPx = computed(() => boxWidth.value || sysWidth)
const heightPx = computed(() => Math.max(80, Math.round((widthPx.value * props.heightRpx) / props.widthRpx)))

/** 量一次根容器宽度，并按 widthRpx:heightRpx 的比例换算高度 */
function measureBox(): Promise<number> {
  return new Promise((resolve) => {
    uni
      .createSelectorQuery()
      .in(instance?.proxy as any)
      .select('.plot-map')
      .boundingClientRect((rect: any) => {
        const w = Number(rect?.width) || 0
        if (w > 0) boxWidth.value = Math.round(w)
        resolve(w)
      })
      .exec()
  })
}

// ------------------- 模式控制 -------------------
type MapMode = 'schematic' | 'normal' | 'satellite'

const currentMode = ref<MapMode>(props.mode)
const realMapAvailable = ref(false)
watch(() => props.mode, (v) => { currentMode.value = v })

// 点击顺序：示意图 → 普通地图 → 卫星影像 → 示意图
const MODE_LABEL: Record<MapMode, string> = {
  schematic: '普通地图',
  normal: '卫星影像',
  satellite: '示意图'
}
const modeLabel = computed(() => MODE_LABEL[currentMode.value])

function cycleMode() {
  currentMode.value =
    currentMode.value === 'schematic' ? 'normal' : currentMode.value === 'normal' ? 'satellite' : 'schematic'
}

// ------------------- 地图放大 -------------------
const zoomTick = ref(0)

function zoomIn() {
  // #ifdef H5
  if (aMap) aMap.setZoom(Math.min(aMap.getZoom() + 1, 20), false, 200)
  // #endif
  // #ifndef H5
  zoomTick.value += 1
  // #endif
}

// ------------------- 放大查看（半屏浮层） -------------------
const expanded = ref(false)
const expandTick = ref(0)

function toggleExpand() {
  if (currentMode.value === 'schematic') return
  expanded.value = !expanded.value
  expandTick.value += 1
  // #ifdef H5
  nextTick(() => setTimeout(() => { if (aMap) aMap.resize() }, 260))
  // #endif
}

/** 地图容器尺寸：正常内嵌 / 放大为半屏浮层 */
const mapBoxStyle = computed<any>(() => {
  if (expanded.value) {
    return {
      position: 'fixed',
      left: '5vw',
      top: '25vh',
      width: '90vw',
      height: '50vh',
      zIndex: 1000
    }
  }
  return { width: widthPx.value + 'px', height: heightPx.value + 'px' }
})

/** App 端额外需要 display 控制显隐 */
const appMapBoxStyle = computed<any>(() => {
  const visible = currentMode.value !== 'schematic'
  if (expanded.value) {
    return { ...mapBoxStyle.value, display: visible ? 'block' : 'none' }
  }
  return {
    width: widthPx.value + 'px',
    height: heightPx.value + 'px',
    display: visible ? 'block' : 'none',
    position: visible ? 'relative' : 'absolute',
    zIndex: visible ? 1 : -1
  }
})

// ------------------- 坐标（后端已为 GCJ-02 / 高德坐标，直接使用，不再二次转换） -------------------
// 实测：后端 land_plot.boundary / centerPoint 存的就是高德坐标（与后台运维地图页一致，
// 该页也是原样绘制不转换）。若再做一次 WGS84→GCJ-02，会向东偏移约 517m、向北约 66m，
// 导致地块框盖到旁边的住宅区而非真实农田。故这里全部取原始坐标透传。

// ⚠️⚠️ TEMP 演示 hack —— 后端数据修正后务必删除本段（含 DEMO_OFFSET_* 与 shift* 调用）⚠️⚠️
// 「合作农田A」在后端存的 boundary / centerPoint 坐标填错了（与其地址“石家庄市藁城区”差约 10 公里），
// 导致地块框画在了住宅/马路上而非真实农田。这里临时给该地块整体加一个经纬度偏移（西移 ~245m、北移 ~153m），
// 把框挪到旁边的绿色农田上做演示。仅按 plotName 匹配该地块，其他地块不受影响。
// 根本修复：后端把 land_plot 中该地块的 boundary / centerPoint 改成真实 GPS 测绘值，然后删掉此 hack。
const DEMO_OFFSET_PLOT = '农田A'
const DEMO_OFFSET_LNG = -0.043 // 西移约 3.8km（让 polygon 落到参考图橙色圈里的绿色农田上）
const DEMO_OFFSET_LAT = 0.017 // 北移约 1.9km
const isDemoOffsetPlot = computed(() =>
  !!props.plot && (props.plot.plotName ?? '').includes(DEMO_OFFSET_PLOT)
)
const shiftPoint = (p: MapPoint | null): MapPoint | null => {
  if (!p || !isDemoOffsetPlot.value) return p
  return { longitude: p.longitude + DEMO_OFFSET_LNG, latitude: p.latitude + DEMO_OFFSET_LAT }
}
const shiftPoints = (arr: MapPoint[]): MapPoint[] =>
  isDemoOffsetPlot.value
    ? arr.map((p) => ({ longitude: p.longitude + DEMO_OFFSET_LNG, latitude: p.latitude + DEMO_OFFSET_LAT }))
    : arr

const gcjBoundary = computed<MapPoint[]>(() => shiftPoints(props.plot?.boundary ?? []))

const gcjCenter = computed<MapPoint | null>(() => {
  const c = props.plot?.center
  if (!c) return null
  return shiftPoint({ latitude: c.latitude, longitude: c.longitude })
})

const gcjTrajectory = computed<MapPoint[]>(() => shiftPoints(props.trajectory ?? []))
const gcjExecuted = computed<MapPoint[]>(() => shiftPoints(props.executed ?? []))
const gcjCurrent = computed<MapPoint | null>(() => {
  if (!props.current) return null
  return shiftPoint({ latitude: props.current.latitude, longitude: props.current.longitude })
})

const mapContainerId = `${canvasId}_amap`
// 小地图里矩形短边仅约 20px，演示播放头用小圆点，避免挡住转角。
const planMarker = '<div style="width:10px;height:10px;background:#14513d;border:2px solid white;border-radius:50%;box-shadow:0 1px 4px #0006"></div>'

// ------------------- H5：原生 AMap JS API -------------------
// #ifdef H5
let aMap: any = null
let aPolygon: any = null
let aPolyExecuted: any = null
let aPolyTrack: any = null
let aMarkers: any[] = []

let aNameMarker: any = null
let aCurMarker: any = null
// 上一次绘制的路径/位置签名：内容没变就不 setPath/setPosition，避免每次轮询都重绘轨迹造成页面闪烁
let aExecutedKey = ''
let aTrackKey = ''
let aCurKey = ''

/** 轨迹点到达后只更新图元路径，不重建地图（重建会丢掉视野与交互状态） */
function syncOverlays() {
  if (!aMap) return
  const toPath = (arr: any[]) => arr.map((p) => [p.longitude, p.latitude])
  const pathKey = (path: any[]) =>
    path.length > 1 ? `${path.length}|${path[0][0]},${path[0][1]}|${path[path.length - 1][0]},${path[path.length - 1][1]}` : ''

  const exePath = toPath(gcjExecuted.value)
  const exeKey = pathKey(exePath)
  if (exeKey !== aExecutedKey) {
    if (!aPolyExecuted) {
      aPolyExecuted = new window.AMap.Polyline({
        path: exePath,
        strokeColor: '#FF8A00',
        strokeWeight: 6,
        isOutline: true,
        outlineColor: 'rgba(10,18,12,0.85)',
        borderWeight: 2,
        strokeLinecap: 'round',
        zIndex: 60
      })
      aPolyExecuted.setMap(aMap)
    } else if (!exeKey) {
      aPolyExecuted.hide()
    } else {
      aPolyExecuted.setPath(exePath)
      if (!aExecutedKey) aPolyExecuted.show()
    }
    aExecutedKey = exeKey
  }

  const trkPath = toPath(gcjTrajectory.value)
  const trkKey = pathKey(trkPath)
  if (trkKey && trkKey !== aTrackKey) {
    if (!aPolyTrack) {
      aPolyTrack = new window.AMap.Polyline({
        path: trkPath,
        strokeColor: '#FFE066',
        strokeWeight: 4,
        strokeStyle: props.planned ? 'solid' : 'dashed',
        isOutline: true,
        outlineColor: 'rgba(10,18,12,0.7)',
        borderWeight: 1.5,
        zIndex: 55
      })
      aPolyTrack.setMap(aMap)
    } else {
      aPolyTrack.setPath(trkPath)
    }
    aTrackKey = trkKey
  }

  const b = gcjBoundary.value
  if (b.length && !aNameMarker) {
    aNameMarker = new window.AMap.Marker({
      position: [b[0].longitude, b[0].latitude],
      content: `<div style="padding:4px 10px;background:rgba(28,106,79,0.92);color:#fff;border-radius:12px;font-size:12px;white-space:nowrap;box-shadow:0 2px 8px rgba(0,0,0,0.18);">${props.plot?.plotName || '地块'}</div>`,
      offset: new window.AMap.Pixel(-40, -12),
      anchor: 'bottom-center',
      zIndex: 80
    })
    aNameMarker.setMap(aMap)
  }

  const cur = gcjCurrent.value
  if (cur) {
    const curKey = `${cur.longitude.toFixed(7)},${cur.latitude.toFixed(7)}`
    if (!aCurMarker) {
      aCurMarker = new window.AMap.Marker({
        position: [cur.longitude, cur.latitude],
        anchor: 'center',
        content: props.planned ? planMarker :
          '<div style="width:34px;height:34px;border-radius:50%;background:#1C6A4F;border:2px solid #ffffff;box-shadow:0 2px 8px rgba(0,0,0,0.35);display:flex;align-items:center;justify-content:center;font-size:18px;line-height:1;">🚜</div>',
        zIndex: 90
      })
      aCurMarker.setMap(aMap)
      aCurKey = curKey
    } else if (curKey !== aCurKey) {
      aCurMarker.setPosition([cur.longitude, cur.latitude])
      aCurKey = curKey
    }
  }
}

function destroyRealMap() {
  if (aMap) {
    try { aMap.destroy() } catch {}
    aMap = null
  }
  aPolygon = null
  aPolyExecuted = null
  aPolyTrack = null
  aMarkers = []
  aNameMarker = null
  aCurMarker = null
  aExecutedKey = ''
  aTrackKey = ''
  aCurKey = ''
}

function initRealMap() {
  if (currentMode.value === 'schematic') return
  if (!props.plot?.boundary?.length) return
  if (!window.AMap) {
    console.warn('[PlotMap] AMap 未加载')
    realMapAvailable.value = false
    currentMode.value = 'schematic'
    uni.showToast({ title: '地图 SDK 未加载', icon: 'none' })
    return
  }

  const container = document.getElementById(mapContainerId)
  if (!container) return
  realMapAvailable.value = true
  destroyRealMap()

  const center = gcjCenter.value
  const opts: any = {
    zoom: 17,
    center: center ? [center.longitude, center.latitude] : [114.807, 38.007],
    viewMode: '2D'
  }
  if (currentMode.value === 'satellite') {
    // 卫星影像：卫星图层作为唯一底图，并关掉矢量要素
    opts.features = []
    opts.layers = [new window.AMap.TileLayer.Satellite()]
  }
  // 普通地图：不传 layers/features，使用高德默认矢量底图
  aMap = new window.AMap.Map(container, opts)

  const path = gcjBoundary.value.map((p) => [p.longitude, p.latitude])
  aPolygon = new window.AMap.Polygon({
    path,
    strokeColor: '#FFFFFF',
    strokeWeight: 2.5,
    strokeStyle: 'solid',
    fillColor: '#7BF1A8',
    fillOpacity: currentMode.value === 'satellite' ? 0.1 : 0.26,
    zIndex: 50
  })
  aPolygon.setMap(aMap)

  syncOverlays()

  if (aPolygon) {
    // 自己算中心与层级，避免 setFitView 依据内部尺寸算错导致地块跑偏/被裁
    const fitH5 = () => {
      try {
        const box = document.getElementById(mapContainerId)
        if (box) {
          box.style.width = widthPx.value + 'px'
          box.style.height = heightPx.value + 'px'
        }
        aMap.resize()
        const lngs = gcjBoundary.value.map((p) => p.longitude)
        const lats = gcjBoundary.value.map((p) => p.latitude)
        const minLng = Math.min(...lngs)
        const maxLng = Math.max(...lngs)
        const minLat = Math.min(...lats)
        const maxLat = Math.max(...lats)
        const midLat = (minLat + maxLat) / 2
        const wM = (maxLng - minLng) * 111320 * Math.cos((midLat * Math.PI) / 180)
        const hM = (maxLat - minLat) * 110540
        const px = Math.max(60, widthPx.value * 0.88)
        const py = Math.max(60, heightPx.value * 0.88)
        const z = Math.min(
          Math.log2((156543.03392 * Math.cos((midLat * Math.PI) / 180) * px) / Math.max(1, wM)),
          Math.log2((156543.03392 * Math.cos((midLat * Math.PI) / 180) * py) / Math.max(1, hM)),
          17
        )
        aMap.setZoomAndCenter(z, [(minLng + maxLng) / 2, midLat], false, 0)
      } catch (e) {}
    }
    fitH5()
    setTimeout(fitH5, 260)
    setTimeout(fitH5, 900)
  }
}
// #endif

// ------------------- App：renderjs + 高德 JS API -------------------
// #ifndef H5
const amapRenderData = computed(() => ({
  containerId: mapContainerId,
  center: gcjCenter.value,
  boundary: gcjBoundary.value,
  executed: gcjExecuted.value,
  trajectory: gcjTrajectory.value,
  current: gcjCurrent.value,
  planMarker: props.planned ? planMarker : '',
  plotName: props.plot?.plotName || '地块',
  active: currentMode.value !== 'schematic',
  mapType: currentMode.value === 'satellite' ? 'satellite' : 'normal',
  zoomTick: zoomTick.value,
  expandTick: expandTick.value,
  amapKey: import.meta.env.VITE_AMAP_KEY || '',
  amapCode: import.meta.env.VITE_AMAP_SECURITY_CODE || ''
}))
// #endif

// ------------------- 生命周期 & watch -------------------
// #ifdef H5
// 只在地块本身或底图模式变化时重建地图；轨迹点变化走 syncOverlays，避免整张地图闪烁
watch(
  () => [props.plot?.plotId, props.plot?.boundary, currentMode.value],
  () => {
    if (currentMode.value === 'schematic') {
      destroyRealMap()
    } else {
      nextTick(() => setTimeout(initRealMap, 80))
    }
  }
)

onBeforeUnmount(() => destroyRealMap())
// #endif

// #ifndef H5
// App 端由 renderjs 模块自动响应 amapRenderData 变化
// #endif

// ------------------- 示意图（Canvas，两端通用） -------------------
function drawPlaceholder(ctx: any) {
  const W = widthPx.value
  const H = heightPx.value
  ctx.setFillStyle('#E9EFEB')
  ctx.fillRect(0, 0, W, H)
  ctx.setFillStyle('#8B978F')
  ctx.setFontSize(13)
  ctx.setTextAlign('center')
  ctx.fillText('暂无地块数据', W / 2, H / 2)
  ctx.draw()
}

function draw() {
  const W = widthPx.value
  const H = heightPx.value
  if (!W || !H) return
  const ctx = uni.createCanvasContext(canvasId, instance?.proxy as any)
  const plot = props.plot
  if (!plot || !plot.boundary || plot.boundary.length < 3) {
    drawPlaceholder(ctx)
    return
  }

  const boundary = plot.boundary
  const all: MapPoint[] = [...boundary, ...(props.trajectory || []), ...(props.executed || [])]
  const lats = all.map((p) => p.latitude)
  const lngs = all.map((p) => p.longitude)
  const latMin = Math.min(...lats)
  const latMax = Math.max(...lats)
  const lngMin = Math.min(...lngs)
  const lngMax = Math.max(...lngs)
  const latMid = (latMin + latMax) / 2
  const lngMid = (lngMin + lngMax) / 2
  const kx = Math.cos((latMid * Math.PI) / 180)

  const spanX = Math.max((lngMax - lngMin) * kx, 1e-6)
  const spanY = Math.max(latMax - latMin, 1e-6)
  // 加大 padding，让视野包含更多周围土地，地块框只是中心一部分
  const padding = Math.round(Math.min(W, H) * 0.24)
  const scale = Math.max(0.01, Math.min((W - padding * 2) / spanX, (H - padding * 2) / spanY))

  const project = (p: MapPoint) => ({
    x: W / 2 + (p.longitude - lngMid) * kx * scale,
    y: H / 2 - (p.latitude - latMid) * scale
  })

  ctx.setFillStyle('#F7FAF8')
  ctx.fillRect(0, 0, W, H)

  ctx.setStrokeStyle('#E7EEEA')
  ctx.setLineWidth(1)
  for (let i = 1; i < 4; i += 1) {
    const y = (H / 4) * i
    ctx.beginPath()
    ctx.moveTo(0, y)
    ctx.lineTo(W, y)
    ctx.stroke()
  }

  ctx.beginPath()
  boundary.forEach((p, idx) => {
    const pt = project(p)
    if (idx === 0) ctx.moveTo(pt.x, pt.y)
    else ctx.lineTo(pt.x, pt.y)
  })
  ctx.closePath()
  ctx.setFillStyle('#C8F45A')
  ctx.setGlobalAlpha(0.35)
  ctx.fill()
  ctx.setGlobalAlpha(1)
  ctx.setStrokeStyle('#1F7A4D')
  ctx.setLineWidth(3.5)
  ctx.stroke()

  if (props.trajectory && props.trajectory.length > 1) {
    ctx.beginPath()
    props.trajectory.forEach((p, idx) => {
      const pt = project(p)
      if (idx === 0) ctx.moveTo(pt.x, pt.y)
      else ctx.lineTo(pt.x, pt.y)
    })
    ctx.setStrokeStyle('#D9A441')
    ctx.setLineWidth(1.5)
    ctx.stroke()
  }

  if (props.executed && props.executed.length > 1) {
    ctx.beginPath()
    props.executed.forEach((p, idx) => {
      const pt = project(p)
      if (idx === 0) ctx.moveTo(pt.x, pt.y)
      else ctx.lineTo(pt.x, pt.y)
    })
    ctx.setStrokeStyle('#155F3B')
    ctx.setLineWidth(3)
    ctx.stroke()
  }

  const last = props.current || (props.executed && props.executed[props.executed.length - 1])
  if (last) {
    const pt = project(last)
    ctx.beginPath()
    ctx.arc(pt.x, pt.y, 7, 0, Math.PI * 2)
    ctx.setFillStyle('#FFFFFF')
    ctx.fill()
    ctx.beginPath()
    ctx.arc(pt.x, pt.y, 5, 0, Math.PI * 2)
    ctx.setFillStyle('#C0392B')
    ctx.fill()
  }

  ctx.setFillStyle('#5F6B63')
  ctx.setFontSize(12)
  ctx.setTextAlign('left')
  ctx.fillText(plot.plotName, 12, 20)

  ctx.draw()
}

watch(
  () => [props.plot, props.trajectory, props.executed, props.current],
  () => {
    if (currentMode.value !== 'schematic') return
    nextTick(() => setTimeout(draw, 30))
  },
  { deep: true }
)

watch(currentMode, (v) => {
  if (v === 'schematic') nextTick(() => setTimeout(draw, 30))
  // #ifdef H5
  else nextTick(() => setTimeout(initRealMap, 80))
  // #endif
})

// 量到真实容器宽度后尺寸会变一次：必须按新尺寸重画，否则多边形会按旧宽度画偏、被容器裁掉
// 新轨迹点到达：只更新折线与机车标记，保持当前视野
watch(
  [gcjTrajectory, gcjExecuted, gcjCurrent],
  () => {
    // #ifdef H5
    syncOverlays()
    // #endif
  },
  { deep: true }
)
watch([widthPx, heightPx], () => {
  if (currentMode.value === 'schematic') {
    nextTick(() => setTimeout(draw, 30))
  } else {
    // #ifdef H5
    if (aMap) setTimeout(() => { if (aMap) aMap.resize() }, 120)
    // #endif
  }
})

// 容器宽度变化（窗口缩放、分屏、F11 全屏）后重画：示意图重绘，真实地图 resize
function onViewportChange() {
  measureBox().then(() => {
    if (currentMode.value === 'schematic') setTimeout(draw, 30)
    // #ifdef H5
    else if (aMap) setTimeout(() => { if (aMap) aMap.resize() }, 120)
    // #endif
  })
}

onMounted(() => {
  // 先量容器再画：容器宽度可能是 0（浮层刚展开）或与 windowWidth 不等
  measureBox().then(() => nextTick(() => setTimeout(() => {
    if (currentMode.value === 'schematic') {
      draw()
    } else {
      // #ifdef H5
      initRealMap()
      // #endif
    }
  }, 60)))
  // #ifdef H5
  window.addEventListener('resize', onViewportChange)
  // #endif
})

onBeforeUnmount(() => {
  // #ifdef H5
  window.removeEventListener('resize', onViewportChange)
  // #endif
})

defineExpose({ redraw: draw })
</script>

<!-- #ifndef H5 -->
<script module="amapRender" lang="renderjs">
let aMap = null
let aMapType = null
let fitted = false
let aOverlays = []
// 复用图元：轨迹点到达时只更新路径/位置，不整层清空重建（重建会让地图明显闪烁）
let oBoundary = null
let oName = null
let oExecuted = null
let oTrack = null
let oCurrent = null
let kBoundary = ''
let kExecuted = ''
let kTrack = ''
let kCurrent = ''
let loading = false
let lastTick = null
let lastExpandTick = null

function loadScript(key, code) {
  return new Promise((resolve, reject) => {
    if (window.AMap) { resolve(); return }
    window._AMapSecurityConfig = { securityJsCode: code }
    const s = document.createElement('script')
    s.src = `https://webapi.amap.com/maps?v=2.0&key=${key}`
    s.onload = () => resolve()
    s.onerror = () => reject(new Error('AMap load fail'))
    document.head.appendChild(s)
  })
}

function clearOverlays() {
  aOverlays.forEach(o => { try { o.setMap(null) } catch {} })
  aOverlays = []
  oBoundary = null
  oName = null
  oExecuted = null
  oTrack = null
  oCurrent = null
  kBoundary = ''
  kExecuted = ''
  kTrack = ''
  kCurrent = ''
}

function render(data, retry) {
  if (!window.AMap || !data || !data.active) return
  const container = document.getElementById(data.containerId)
  if (!container) {
    if ((retry || 0) < 10) {
      setTimeout(() => render(data, (retry || 0) + 1), 150)
    } else {
      console.error('[amapRender] container still not ready after retries')
    }
    return
  }

  // 高德 JS API 需要真正的 <div>，uni-app 的 <view> 编译成 <uni-view> 不被识别
  let el = container.querySelector('.amap-inner')
  if (!el) {
    el = document.createElement('div')
    el.className = 'amap-inner'
    el.style.width = '100%'
    el.style.height = '100%'
    container.appendChild(el)
  }
  if (el.offsetWidth === 0) {
    if ((retry || 0) < 10) {
      setTimeout(() => render(data, (retry || 0) + 1), 150)
    }
    return
  }

  // 底图类型变化（普通 ↔ 卫星）时重建地图
  if (aMap && aMapType !== data.mapType) {
    clearOverlays()
    try { aMap.destroy() } catch {}
    aMap = null
    fitted = false
  }
  if (!aMap) {
    const c = data.center
    const opts = {
      zoom: 17,
      center: c ? [c.longitude, c.latitude] : [114.807, 38.007],
      viewMode: '2D'
    }
    if (data.mapType === 'satellite') {
      // 卫星影像：卫星图层作为唯一底图，并关掉矢量要素
      opts.features = []
      opts.layers = [new window.AMap.TileLayer.Satellite()]
    }
    // 普通地图：不传 layers/features，使用高德默认矢量底图
    aMap = new window.AMap.Map(el, opts)
    aMapType = data.mapType
    lastTick = data.zoomTick
  }

  const AMap = window.AMap

  // 地块边界 + 名称：只在地块变化时创建/更新，不随轨迹点重建
  const boundary = data.boundary || []
  const boundaryKey = boundary.length >= 3
    ? `${boundary.length}|${boundary[0].longitude},${boundary[0].latitude}|${boundary[boundary.length - 1].longitude},${boundary[boundary.length - 1].latitude}`
    : ''
  if (boundaryKey && boundaryKey !== kBoundary) {
    const path = boundary.map((p) => [p.longitude, p.latitude])
    const first = boundary[0]
    if (!oBoundary) {
      oBoundary = new AMap.Polygon({
        path,
        strokeColor: '#FFFFFF', strokeWeight: 2.5, strokeStyle: 'solid',
        fillColor: '#7BF1A8', fillOpacity: data.mapType === 'satellite' ? 0.1 : 0.26, zIndex: 50
      })
      oBoundary.setMap(aMap)
      aOverlays.push(oBoundary)

      oName = new AMap.Marker({
        position: [first.longitude, first.latitude],
        content: `<div style="padding:4px 10px;background:rgba(28,106,79,0.92);color:#fff;border-radius:12px;font-size:12px;white-space:nowrap;">${data.plotName}</div>`,
        offset: new AMap.Pixel(-40, -12), anchor: 'bottom-center', zIndex: 80
      })
      oName.setMap(aMap)
      aOverlays.push(oName)
    } else {
      oBoundary.setPath(path)
      if (oName) oName.setPosition([first.longitude, first.latitude])
    }
    kBoundary = boundaryKey

    // 只在地图首次成型时定位一次，后续补点不再重置视野
    if (!fitted) {
      const fitApp = () => {
        try {
          aMap.resize()
          const lngs = data.boundary.map((p) => p.longitude)
          const lats = data.boundary.map((p) => p.latitude)
          const minLng = Math.min(...lngs)
          const maxLng = Math.max(...lngs)
          const minLat = Math.min(...lats)
          const maxLat = Math.max(...lats)
          const midLat = (minLat + maxLat) / 2
          const cos = Math.cos((midLat * Math.PI) / 180)
          const wM = (maxLng - minLng) * 111320 * cos
          const hM = (maxLat - minLat) * 110540
          const px = Math.max(60, el.offsetWidth * 0.88)
          const py = Math.max(60, el.offsetHeight * 0.88)
          const z = Math.min(
            Math.log2((156543.03392 * cos * px) / Math.max(1, wM)),
            Math.log2((156543.03392 * cos * py) / Math.max(1, hM)),
            17
          )
          aMap.setZoomAndCenter(z, [(minLng + maxLng) / 2, midLat], false, 0)
          fitted = true
        } catch (e) {}
      }
      fitApp()
      setTimeout(fitApp, 250)
    }
  }

  // 已作业轨迹：只更新路径
  const executed = data.executed || []
  const executedKey = executed.length > 1
    ? `${executed.length}|${executed[0].longitude},${executed[0].latitude}|${executed[executed.length - 1].longitude},${executed[executed.length - 1].latitude}`
    : ''
  if (executedKey !== kExecuted) {
    const path = executed.map((p) => [p.longitude, p.latitude])
    if (!oExecuted) {
      oExecuted = new AMap.Polyline({
        path,
        strokeColor: '#FF8A00', strokeWeight: 6, isOutline: true, outlineColor: 'rgba(10,18,12,0.85)', borderWeight: 2, zIndex: 60
      })
      oExecuted.setMap(aMap)
      aOverlays.push(oExecuted)
    } else if (!executedKey) {
      oExecuted.hide()
    } else {
      oExecuted.setPath(path)
      if (!kExecuted) oExecuted.show()
    }
    kExecuted = executedKey
  }

  // 规划作业轨迹：只更新路径
  const trajectory = data.trajectory || []
  const trajectoryKey = trajectory.length > 1
    ? `${trajectory.length}|${trajectory[0].longitude},${trajectory[0].latitude}|${trajectory[trajectory.length - 1].longitude},${trajectory[trajectory.length - 1].latitude}`
    : ''
  if (trajectoryKey && trajectoryKey !== kTrack) {
    const path = trajectory.map((p) => [p.longitude, p.latitude])
    if (!oTrack) {
      oTrack = new AMap.Polyline({
        path,
        strokeColor: '#FFE066', strokeWeight: 4, strokeStyle: data.planMarker ? 'solid' : 'dashed', isOutline: true, outlineColor: 'rgba(10,18,12,0.7)', borderWeight: 1.5, zIndex: 55
      })
      oTrack.setMap(aMap)
      aOverlays.push(oTrack)
    } else {
      oTrack.setPath(path)
    }
    kTrack = trajectoryKey
  }

  // 当前农机位置：只移动标记
  if (data.current) {
    const curKey = `${data.current.longitude.toFixed(7)},${data.current.latitude.toFixed(7)}`
    if (curKey !== kCurrent) {
      if (!oCurrent) {
        oCurrent = new AMap.Marker({
          position: [data.current.longitude, data.current.latitude],
          anchor: 'center',
          content: data.planMarker ||
            '<div style="width:34px;height:34px;border-radius:50%;background:#1C6A4F;border:2px solid #ffffff;box-shadow:0 2px 8px rgba(0,0,0,0.35);display:flex;align-items:center;justify-content:center;font-size:18px;line-height:1;">🚜</div>',
          zIndex: 90
        })
        oCurrent.setMap(aMap)
        aOverlays.push(oCurrent)
      } else {
        oCurrent.setPosition([data.current.longitude, data.current.latitude])
      }
      kCurrent = curKey
    }
  }
}

export default {
  mounted() {},
  methods: {
    update(newVal) {
      if (!newVal || !newVal.active) {
        // 切回示意图时销毁地图实例
        if (aMap) {
          clearOverlays()
          try { aMap.destroy() } catch {}
          aMap = null
          aMapType = null
          fitted = false
        }
        lastTick = null
        lastExpandTick = null
        return
      }
      // 放大查看：容器尺寸变化后重算地图尺寸
      if (newVal.expandTick && newVal.expandTick !== lastExpandTick) {
        lastExpandTick = newVal.expandTick
        if (aMap) setTimeout(() => { try { aMap.resize() } catch {} }, 260)
      }
      // 放大按钮：只调缩放，不重建地图、不重置视野
      if (newVal.zoomTick && newVal.zoomTick !== lastTick) {
        lastTick = newVal.zoomTick
        if (aMap) {
          aMap.setZoom(Math.min(aMap.getZoom() + 1, 20), false, 200)
          return
        }
      }
      if (loading) return
      if (window.AMap) { render(newVal); return }
      loading = true
      loadScript(newVal.amapKey, newVal.amapCode)
        .then(() => { loading = false; render(newVal) })
        .catch(() => { loading = false })
    }
  }
}
</script>
<!-- #endif -->

<template>
  <view class="plot-map">
    <view v-if="planned" class="plot-map__switch plot-map__plan" :class="{ 'plot-map__plan--expanded': expanded }">
      计划路线
    </view>
    <!-- 模式切换按钮（右上角浮层） -->
    <view
      v-if="switchable"
      class="plot-map__switch"
      @tap="cycleMode"
    >
      {{ modeLabel }}
    </view>

    <!-- 放大按钮（仅地图模式） -->
    <view
      v-if="switchable && currentMode !== 'schematic'"
      class="plot-map__zoom"
      @tap="zoomIn"
    >
      ＋
    </view>

    <!-- 放大查看（半屏浮层） -->
    <view
      v-if="switchable && currentMode !== 'schematic' && !expanded"
      class="plot-map__expand"
      @tap="toggleExpand"
    >
      放大查看
    </view>

    <!-- 放大时的遮罩 -->
    <view v-if="expanded" class="plot-map__mask" @tap="toggleExpand" />

    <!-- 放大时的关闭按钮 -->
    <view v-if="expanded" class="plot-map__close" @tap="toggleExpand">✕</view>

    <!-- 示意图（Canvas） -->
    <canvas
      v-if="currentMode === 'schematic'"
      :canvas-id="canvasId"
      :id="canvasId"
      class="plot-map__canvas"
      :style="{ width: widthPx + 'px', height: heightPx + 'px' }"
    />

    <!-- H5：原生高德 JS API -->
    <!-- #ifdef H5 -->
    <div
      v-else
      :id="mapContainerId"
      class="plot-map__amap"
      :style="mapBoxStyle"
    />
    <!-- #endif -->

    <!-- App：renderjs 高德 JS API（容器始终在 DOM 中，用 display 控制显隐） -->
    <!-- #ifndef H5 -->
    <view
      :id="mapContainerId"
      class="plot-map__amap"
      :style="appMapBoxStyle"
      :prop="amapRenderData"
      :change:prop="amapRender.update"
    />
    <!-- #endif -->

    <view v-if="legend && !planned" class="plot-map__legend">
      <view class="legend-item"><view class="legend-dot legend-dot--plot" />地块边界</view>
      <view class="legend-item"><view class="legend-dot legend-dot--track" />作业轨迹</view>
      <view class="legend-item"><view class="legend-dot legend-dot--done" />已作业</view>
      <text class="legend-note">{{ currentMode === 'satellite' ? '卫星影像（高德）' : currentMode === 'normal' ? '普通地图（高德）' : '本地示意图' }}</text>
    </view>
  </view>
</template>

<style scoped lang="scss">
.plot-map {
  width: 100%;
  position: relative;
}

.plot-map__switch {
  position: absolute;
  z-index: 100;
  top: 16rpx;
  right: 16rpx;
  padding: 10rpx 22rpx;
  font-size: 22rpx;
  font-weight: 600;
  color: #14513d;
  background: rgba(255, 255, 255, 0.94);
  border-radius: 30rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.15);
}

.plot-map__plan {
  left: 16rpx;
  right: auto;
  pointer-events: none;
}
.plot-map__plan--expanded {
  position: fixed;
  top: calc(25vh + 12rpx);
  left: 6vw;
  z-index: 1001;
}

.plot-map__zoom {
  position: absolute;
  z-index: 100;
  top: 84rpx;
  right: 16rpx;
  width: 56rpx;
  height: 56rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32rpx;
  font-weight: 600;
  line-height: 1;
  color: #14513d;
  background: rgba(255, 255, 255, 0.94);
  border-radius: 50%;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.15);
}

.plot-map__expand {
  position: absolute;
  z-index: 100;
  top: 152rpx;
  right: 16rpx;
  padding: 10rpx 22rpx;
  font-size: 22rpx;
  font-weight: 600;
  color: #14513d;
  background: rgba(255, 255, 255, 0.94);
  border-radius: 30rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.15);
}

.plot-map__mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 999;
  background: rgba(0, 0, 0, 0.45);
}

.plot-map__close {
  position: fixed;
  z-index: 1001;
  top: calc(25vh + 12rpx);
  right: 6vw;
  width: 56rpx;
  height: 56rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28rpx;
  line-height: 1;
  color: #14513d;
  background: rgba(255, 255, 255, 0.95);
  border-radius: 50%;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.2);
}

.plot-map__canvas,
.plot-map__amap,
.plot-map__native {
  display: block;
  width: 100%;
  border-radius: 12rpx;
  overflow: hidden;
  /* 卫星图重绘/瓦片加载瞬间不要露出浅色页面底色，避免整块地图白闪 */
  background: #14251d;
}

.plot-map__legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 18rpx;
  margin-top: 14rpx;
}

.legend-item {
  display: flex;
  align-items: center;
  font-size: 22rpx;
  color: #6a7b70;
}

.legend-dot {
  width: 16rpx;
  height: 16rpx;
  border-radius: 4rpx;
  margin-right: 8rpx;
}

.legend-dot--plot { background: rgba(123, 241, 168, 0.28); border: 2rpx solid #ffffff; }
.legend-dot--track { background: #ffe600; border: 1rpx solid #7a4b00; }
.legend-dot--done  { background: #ff8a00; border: 1rpx solid #7a3200; }

.legend-note {
  margin-left: auto;
  font-size: 20rpx;
  color: #8d9c91;
}
</style>
