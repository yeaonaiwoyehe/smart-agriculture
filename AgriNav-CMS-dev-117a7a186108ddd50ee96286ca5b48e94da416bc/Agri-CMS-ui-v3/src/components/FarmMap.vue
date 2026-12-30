<template>
  <AmapMap
    v-if="useAmap"
    :fit-track="fitTrack"
    :fit-key="fitKey"
    :planned="planned"
    v-bind="{ lands, machines, heat, tracks, activeTrack, breakBefore, playIndex, anomalies, selectedLand, height, showLabels, showLegend, live, finished }"
    @select-land="$emit('select-land', $event)"
    @select-machine="$emit('select-machine', $event)"
    @error="onAmapError"
  />
  <div v-else class="farm-map" :style="{ height: height + 'px' }">
    <div class="map-toolbar">
      <button class="map-btn" title="放大" @click="zoom(0.2)"><el-icon><Plus /></el-icon></button>
      <button class="map-btn" title="缩小" @click="zoom(-0.2)"><el-icon><Minus /></el-icon></button>
      <button class="map-btn" title="复位" @click="scale = 1"><el-icon><Aim /></el-icon></button>
    </div>
    <div v-if="live" class="map-live"><span class="live-dot" />{{ fitTrack ? '轨迹示意' : '实时数据' }} · {{ live }}</div>

    <svg viewBox="0 0 1000 620" preserveAspectRatio="xMidYMid meet">
      <defs>
        <linearGradient id="mapBg" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#f7fbf8" />
          <stop offset="100%" stop-color="#eaf3ed" />
        </linearGradient>
        <linearGradient id="fieldActive" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stop-color="#a8e3c1" />
          <stop offset="100%" stop-color="#cdeedb" />
        </linearGradient>
        <filter id="softGlow" x="-50%" y="-50%" width="200%" height="200%">
          <feGaussianBlur stdDeviation="4" result="b" />
          <feMerge><feMergeNode in="b" /><feMergeNode in="SourceGraphic" /></feMerge>
        </filter>
      </defs>

      <rect width="1000" height="620" fill="url(#mapBg)" />
      <g :transform="`translate(500 310) scale(${scale}) translate(-500 -310)`">
        <!-- 网格 -->
        <g stroke="#dfe9e3" stroke-width="0.7" opacity="0.75">
          <line v-for="x in 10" :key="'vx' + x" :x1="x * 100" y1="0" :x2="x * 100" y2="620" />
          <line v-for="y in 6" :key="'hy' + y" x1="0" :y1="y * 100" x2="1000" :y2="y * 100" />
        </g>

        <!-- 河流 / 道路 -->
        <g v-if="!fitLands && !fitTrack">
          <path d="M -20 470 C 180 430, 260 520, 430 505 S 760 540, 1030 470" fill="none" stroke="#d6e9f4" stroke-width="26" opacity="0.85" />
          <path d="M -20 470 C 180 430, 260 520, 430 505 S 760 540, 1030 470" fill="none" stroke="#bcdff0" stroke-width="1.4" stroke-dasharray="6 5" />
          <path d="M 40 300 C 240 270, 420 300, 560 250 S 840 180, 980 200" fill="none" stroke="#e6ded1" stroke-width="9" />
          <path d="M 40 300 C 240 270, 420 300, 560 250 S 840 180, 980 200" fill="none" stroke="#fff" stroke-width="1.2" stroke-dasharray="10 8" />
          <path d="M 500 0 L 520 200 S 560 420, 610 620" fill="none" stroke="#e6ded1" stroke-width="7" />
          <text x="720" y="520" font-size="11" fill="#9db4c4" letter-spacing="1">柳沟河</text>
          <g fill="#93a69b" font-size="10.5" font-weight="600">
            <text x="90" y="46">河东村</text>
            <text x="520" y="36">河西村</text>
            <text x="850" y="76">南滩村</text>
            <text x="310" y="600">北塬村</text>
          </g>
        </g>

        <!-- 热力 -->
        <g v-if="projectedHeat.length">
          <circle
            v-for="(h, i) in projectedHeat"
            :key="'h' + i"
            :cx="h[0]"
            :cy="h[1]"
            :r="7 + (h[2] || 0.3) * 10"
            fill="#1fae6b"
            :opacity="0.05 + (h[2] || 0.3) * 0.1"
          />
        </g>

        <!-- 地块 -->
        <g>
          <polygon
            v-for="l in projectedLands"
            :key="l.id"
            :points="toPoints(l.points)"
            :fill="landFill(l)"
            :stroke="selectedLand === l.id ? '#0f5537' : '#9dc4ad'"
            :stroke-width="selectedLand === l.id ? 2.6 : 1.1"
            class="land-poly"
            @click="$emit('select-land', fitLands ? l.source : l)"
          >
            <title>{{ l.name }} · {{ l.area }} 亩 · {{ l.status }}</title>
          </polygon>
          <g v-for="l in projectedLands" :key="'t' + l.id" class="land-label" @click="$emit('select-land', fitLands ? l.source : l)">
            <text
              v-if="showLabels"
              :x="l.center[0]"
              :y="l.center[1] - 3"
              text-anchor="middle"
              font-size="10.5"
              font-weight="600"
              fill="#28473a"
            >{{ shortName(l.name) }}</text>
            <text
              v-if="showLabels"
              :x="l.center[0]"
              :y="l.center[1] + 11"
              text-anchor="middle"
              font-size="9"
              fill="#5f7a6c"
            >{{ fitLands && l.area != null ? Number(l.area).toFixed(3) : l.area }}亩</text>
          </g>
        </g>

        <!-- 轨迹 -->
        <g v-if="projectedTracks.length">
          <polyline
            v-for="(t, i) in projectedTracks"
            :key="'tk' + i"
            :points="toPoints(t)"
            fill="none"
            stroke="#9fb6a8"
            stroke-width="1.4"
            stroke-dasharray="4 4"
            opacity="0.55"
          />
        </g>
        <g v-if="projectedActiveTrack.length">
          <polyline v-for="(line, i) in trackLines" :key="'full-' + i" :points="toPoints(line)" fill="none" stroke="#79998a" stroke-width="3" opacity="0.8" />
          <polyline v-for="(line, i) in progressLines" :key="'progress-' + i" :points="toPoints(line)" fill="none" stroke="#0f5537" stroke-width="3" stroke-linecap="round" filter="url(#softGlow)" />
          <!-- 播放头：农机 logo，按相邻点方位角旋转，方向跟随轨迹 -->
          <g
            v-if="playIndex >= 0 && projectedActiveTrack[playIndex]"
            :transform="`translate(${projectedActiveTrack[playIndex][0]} ${projectedActiveTrack[playIndex][1]}) rotate(${headBearing})`"
            pointer-events="none"
          >
            <circle r="13" fill="#fff" opacity="0.85" stroke="#075d43" stroke-width="1.4" />
            <rect x="-9" y="-5" width="13" height="7" rx="2" fill="#1f8a52" />
            <rect x="1" y="-3" width="6" height="5" rx="1.5" fill="#2fa867" />
            <rect x="-7" y="-9" width="6" height="5" rx="1" fill="#0f6b3f" />
            <circle cx="-5" cy="4" r="3.6" fill="#26332b" />
            <circle cx="5" cy="4" r="2.5" fill="#26332b" />
          </g>
        </g>

        <!-- 异常点位：多到一定程度就只画点位，避免标签糊满地图 -->
        <g v-for="(a, i) in anomalies" :key="'an' + i">
          <template v-if="projectedActiveTrack[a.point]">
            <circle v-if="anomalies.length <= 12" :cx="projectedActiveTrack[a.point][0]" :cy="projectedActiveTrack[a.point][1]" r="12" fill="none" stroke="#e04b4b" stroke-width="2" opacity="0.75" class="pulse" />
            <circle :cx="projectedActiveTrack[a.point][0]" :cy="projectedActiveTrack[a.point][1]" :r="anomalies.length <= 12 ? 3.5 : 2.6" fill="#e04b4b" />
            <text v-if="anomalies.length <= 12" :x="projectedActiveTrack[a.point][0] + 10" :y="projectedActiveTrack[a.point][1] - 8" font-size="9.5" fill="#c53030">{{ a.type }}</text>
          </template>
        </g>

        <!-- 农机 -->
        <g
          v-for="m in projectedMachines"
          :key="m.id"
          :transform="`translate(${m.pos[0]} ${m.pos[1]})`"
          class="machine"
          @click="$emit('select-machine', m)"
        >
          <circle v-if="m.online" r="14" :fill="machineColor(m)" opacity="0.14" class="pulse" />
          <circle r="6.5" :fill="machineColor(m)" stroke="#fff" stroke-width="2" />
          <template v-if="showLabels">
            <rect x="9" y="-15" width="74" height="17" rx="4" fill="#fff" opacity="0.92" stroke="#dfe8e2" />
            <text x="13" y="-3" font-size="9.5" fill="#2d4538" font-weight="600">{{ m.name || '未命名' }}</text>
          </template>
        </g>
      </g>
    </svg>

    <div v-if="hasBusinessData && !projection.ok" class="map-empty-tip">
      暂无坐标数据，示意图仅保留底图装饰
    </div>
    <div v-else-if="machines.length && !projectedMachines.length" class="map-empty-tip">
      农机暂无定位数据（后端未提供经纬度），不生成示意位置
    </div>
    <div v-if="!useAmap" class="map-schematic">地理位置示意图 · 非真实地图</div>

    <div v-if="showLegend && fitTrack" class="map-legend">
      <span><i style="background: #b7e6cb; border: 1px solid #0f5537" />地块边界</span>
      <span><i style="background: #79998a" />{{ planned ? '计划路线' : '作业轨迹' }}</span>
    </div>
    <div v-else-if="showLegend" class="map-legend">
      <span><i style="background: #b7e6cb" />作业中</span>
      <span><i style="background: #e9f1ec" />待作业</span>
      <span><i style="background: #dcecdc" />已完成</span>
      <span><i style="background: #fbe3c2" />待复核</span>
      <span v-if="hasOnlineData"><i style="background: #1fae6b;border-radius:50%" />在线农机</span>
      <span v-else><i style="background: #a8b4ae;border-radius:50%" />在线状态暂无</span>
    </div>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import AmapMap from './AmapMap.vue'
import { AMAP_KEY } from '@/utils/amap'

const props = defineProps({
  lands: { type: Array, default: () => [] },
  fitLands: { type: Boolean, default: false },
  fitTrack: { type: Boolean, default: false },
  // 视野适配的稳定标识（选中的作业单/机手 id），只有它变化才允许重新 fit
  fitKey: { type: String, default: '' },
  machines: { type: Array, default: () => [] },
  heat: { type: Array, default: () => [] },
  tracks: { type: Array, default: () => [] },
  activeTrack: { type: Array, default: () => [] },
  planned: Boolean,
  breakBefore: { type: Array, default: () => [] },
  playIndex: { type: Number, default: -1 },
  anomalies: { type: Array, default: () => [] },
  selectedLand: { type: String, default: '' },
  height: { type: Number, default: 420 },
  showLabels: { type: Boolean, default: true },
  showLegend: { type: Boolean, default: true },
  live: { type: String, default: '' },
  // 已完工才画终点
  finished: { type: Boolean, default: false },
  // 计算投影范围的稳定原始点（WGS84）。传入时不受轨迹滤波、播放进度影响
  bounds: { type: Array, default: () => [] }
})
defineEmits(['select-land', 'select-machine'])

// 有真实经纬度（后端 WKT 解析结果）时优先用真实高德底图；
// 否则（mock 的像素坐标 / 离线演示）继续使用内置 SVG 示意图。
//
// 开关策略：默认开启（opt-out）。入库的 .env.development.example 已内置团队共用的
// 开发 Key，队友复制模板即可看到真实地图；只有显式写 VITE_APP_USE_AMAP = false 才关闭。
// 另外 Key 缺失或高德加载失败时自动回退 SVG，避免整块地图变成报错白屏。
const amapSwitchOn = String(import.meta.env.VITE_APP_USE_AMAP ?? 'true') !== 'false'
const amapFailed = ref(false)
const onAmapError = (e) => {
  amapFailed.value = true
  console.warn('[FarmMap] 高德地图加载失败，已回退内置 SVG 示意图：', e?.message || e)
}

const useAmap = computed(() => {
  if (!amapSwitchOn || amapFailed.value) return false
  // 没有 Key 时直接走 SVG：loadAMap 会抛错，没必要让页面先闪一下报错层
  if (!AMAP_KEY) return false
  const isLngLat = (p) => Array.isArray(p) && p.length >= 2 &&
    Number(p[0]) >= -180 && Number(p[0]) <= 180 &&
    Number(p[1]) >= -90 && Number(p[1]) <= 90
  return [...props.lands, ...props.machines].some((i) =>
    isLngLat(i?.lnglat?.[0]) || isLngLat(i?.centerLngLat) || isLngLat(i?.lnglat)
  )
})

// ===== SVG 示意图坐标归一化：全部业务图层共用一套 WGS84 → 1000×620 投影 =====
const CANVAS = { width: 1000, height: 620, padding: 46 }
const isValidLngLat = (p) => Array.isArray(p) && p.length >= 2 &&
  Number.isFinite(Number(p[0])) && Number.isFinite(Number(p[1])) &&
  Math.abs(Number(p[0])) <= 180 && Math.abs(Number(p[1])) <= 90
// 后端地块无边界时 adapter 会回落 [0,0]，该占位点不得参与投影
const isUsable = (p) => isValidLngLat(p) && !(Number(p[0]) === 0 && Number(p[1]) === 0)

/**
 * 纯函数：依据一组 WGS84 点生成画布投影，保证等比缩放、纬度方向翻转，
 * 单点/单轴零跨度走最小跨度兜底，输出始终是有限像素坐标。
 */
function createProjection(points, { width, height, padding }) {
  const valid = (points || []).filter(isUsable)
  if (!valid.length) return { ok: false, project: null }
  let minLng = Infinity
  let minLat = Infinity
  let maxLng = -Infinity
  let maxLat = -Infinity
  for (const p of valid) {
    const lng = Number(p[0])
    const lat = Number(p[1])
    if (lng < minLng) minLng = lng
    if (lng > maxLng) maxLng = lng
    if (lat < minLat) minLat = lat
    if (lat > maxLat) maxLat = lat
  }
  const centreLng = (minLng + maxLng) / 2
  const centreLat = (minLat + maxLat) / 2
  // 经度方向按中心纬度收敛，避免高纬地区横向拉伸
  const lngFactor = Math.max(Math.cos((centreLat * Math.PI) / 180), 0.1)
  const innerW = Math.max(width - padding * 2, 1)
  const innerH = Math.max(height - padding * 2, 1)
  // 最小跨度兜底：防止单点或单轴零跨度导致除零 / 无限放大
  const spanX = Math.max((maxLng - minLng) * lngFactor, (innerW / innerH) * 1e-4)
  const spanY = Math.max(maxLat - minLat, 1e-4)
  const scale = Math.min(innerW / spanX, innerH / spanY)
  const project = (lng, lat) => {
    const x = width / 2 + (Number(lng) - centreLng) * lngFactor * scale
    const y = height / 2 - (Number(lat) - centreLat) * scale
    return [Number.isFinite(x) ? x : width / 2, Number.isFinite(y) ? y : height / 2]
  }
  return { ok: true, project }
}

const projectionPoints = computed(() => {
  // 只取稳定原始数据：不受播放进度、轨迹滤波、选中状态、标签/图例开关影响
  if (props.bounds && props.bounds.length) return props.bounds
  const points = []
  for (const l of props.lands) {
    if (Array.isArray(l.points)) points.push(...l.points)
    if (Array.isArray(l.center)) points.push(l.center)
  }
  for (const m of props.machines) {
    if (Array.isArray(m.pos)) points.push(m.pos)
    else if (Array.isArray(m.lnglat)) points.push(m.lnglat)
  }
  for (const h of props.heat) if (Array.isArray(h)) points.push(h)
  for (const line of props.tracks) if (Array.isArray(line)) points.push(...line)
  if (Array.isArray(props.activeTrack)) points.push(...props.activeTrack)
  return points
})
const projection = computed(() => createProjection(projectionPoints.value, CANVAS))
const projectPoint = (p) => (projection.value.ok && isUsable(p) ? projection.value.project(p[0], p[1]) : null)

const projectedLands = computed(() => {
  if (!projection.value.ok) return []
  return props.lands.map((l) => {
    const points = (l.points || []).map(projectPoint).filter(Boolean)
    let center = projectPoint(l.center)
    if (!center && points.length) {
      center = [
        points.reduce((s, p) => s + p[0], 0) / points.length,
        points.reduce((s, p) => s + p[1], 0) / points.length
      ]
    }
    if (!points.length && !center) return null
    return { ...l, points, center: center || [CANVAS.width / 2, CANVAS.height / 2], source: l }
  }).filter(Boolean)
})
const projectedHeat = computed(() => {
  if (!projection.value.ok) return []
  return props.heat.map((h) => {
    const p = projectPoint(h)
    if (!p) return null
    const weight = Number(h[2])
    return [p[0], p[1], Number.isFinite(weight) ? weight : 0.3]
  }).filter(Boolean)
})
const projectedTracks = computed(() => {
  if (!projection.value.ok) return []
  return props.tracks
    .map((line) => (line || []).map(projectPoint).filter(Boolean))
    .filter((line) => line.length >= 2)
})
const projectedActiveTrack = computed(() => {
  if (!projection.value.ok) return []
  // 保留原始索引：非法点沿用上一个有效投影点，异常点索引才不会错位
  const out = []
  for (const p of props.activeTrack) {
    out.push(projectPoint(p) || out[out.length - 1] || [CANVAS.width / 2, CANVAS.height / 2])
  }
  return out
})
const projectedMachines = computed(() => {
  if (!projection.value.ok) return []
  return props.machines.filter((m) => isUsable(m.pos)).map((m) => {
    const p = projectPoint(m.pos)
    return p ? { ...m, pos: p } : null
  }).filter(Boolean)
})
// 播放头农机 logo 的方位角：按相邻投影点的像素坐标差计算（SVG 坐标系 y 向下）
const headBearing = computed(() => {
  const i = props.playIndex
  const path = projectedActiveTrack.value
  if (i <= 0 || !path[i] || !path[i - 1]) return 0
  const dx = path[i][0] - path[i - 1][0]
  const dy = path[i][1] - path[i - 1][1]
  return (Math.atan2(dy, dx) * 180) / Math.PI
})
const hasBusinessData = computed(() => props.lands.length || props.machines.length ||
  props.heat.length || props.tracks.length || props.activeTrack.length)

const scale = ref(1)
const zoom = (d) => {
  scale.value = Math.min(2.2, Math.max(0.8, +(scale.value + d).toFixed(2)))
}
const toPoints = (pts) => (pts || []).map((p) => p.join(',')).join(' ')
const displayedLands = computed(() => {
  if (!props.fitLands) return props.lands
  const plots = props.lands.filter(land => land.lnglat?.length >= 3)
  if (!plots.length) return []

  let west = Infinity
  let east = -Infinity
  let south = Infinity
  let north = -Infinity
  for (const land of plots) {
    for (const [lng, lat] of land.lnglat) {
      west = Math.min(west, lng)
      east = Math.max(east, lng)
      south = Math.min(south, lat)
      north = Math.max(north, lat)
    }
  }
  const midLng = (west + east) / 2
  const midLat = (south + north) / 2
  const longitudeRatio = Math.cos(midLat * Math.PI / 180)
  const pixelsPerDegree = Math.min(
    760 / Math.max((east - west) * longitudeRatio, 1e-9),
    460 / Math.max(north - south, 1e-9)
  )
  const project = ([lng, lat]) => [
    500 + (lng - midLng) * longitudeRatio * pixelsPerDegree,
    310 - (lat - midLat) * pixelsPerDegree
  ]
  return plots.map(land => ({
    ...land,
    points: land.lnglat.map(project),
    center: project(land.centerLngLat || [midLng, midLat]),
    source: land
  }))
})
function splitTrack(points) {
  const breaks = new Set(props.breakBefore)
  const lines = []
  for (const [index, point] of points.entries()) {
    if (index === 0 || breaks.has(index)) lines.push([])
    lines[lines.length - 1].push(point)
  }
  return lines.filter((line) => line.length >= 2)
}
const trackLines = computed(() => splitTrack(projectedActiveTrack.value))
const progressLines = computed(() => splitTrack(projectedActiveTrack.value.slice(
  0, props.playIndex < 0 ? projectedActiveTrack.value.length : props.playIndex + 1)))
const shortName = (n) => n.replace('村', '·').replace('号地', '号')
const landFill = (l) => {
  if (props.selectedLand === l.id) return 'url(#fieldActive)'
  return {
    作业中: '#b7e6cb',
    待作业: '#e9f1ec',
    已完成: '#dcecdc',
    待复核: '#fbe3c2'
  }[l.status] || '#eef4f0'
}
const hasOnlineData = computed(() => props.machines.some((m) => m.hasOnlineStatus))
// 无在线状态字段时用中性灰表示“未知”，不表达在线/离线；有真实字段时才按在线与作业态着色
const machineColor = (m) => {
  if (!m.hasOnlineStatus || !m.online) return '#a8b4ae'
  return m.workStatus === '作业中' ? '#0f7a4e' : '#3b7cf0'
}
</script>

<style scoped>
.map-empty-tip {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  padding: 6px 12px;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid var(--border);
  color: #6b7d73;
  font-size: 12px;
}
.map-schematic {
  position: absolute;
  right: 12px;
  bottom: 10px;
  z-index: 3;
  padding: 4px 8px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid var(--border);
  color: var(--text-2);
  font-size: 10px;
}
.farm-map {
  position: relative;
  border-radius: 12px;
  overflow: hidden;
  background: #eef4f0;
  border: 1px solid var(--border);
}
.farm-map svg {
  width: 100%;
  height: 100%;
  display: block;
}
.land-label { cursor: pointer; }
.land-poly {
  cursor: pointer;
  transition: fill 0.2s;
}
.land-poly:hover {
  filter: brightness(0.98);
  stroke-width: 2;
}
.machine {
  cursor: pointer;
}
.pulse {
  animation: map-pulse 2.4s ease-out infinite;
  transform-origin: center;
}
@keyframes map-pulse {
  0%,
  100% {
    opacity: 0.16;
    transform: scale(0.9);
  }
  50% {
    opacity: 0.28;
    transform: scale(1.1);
  }
}
.map-toolbar {
  position: absolute;
  left: 12px;
  top: 12px;
  z-index: 3;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.map-btn {
  width: 28px;
  height: 28px;
  border-radius: 7px;
  border: 1px solid var(--border);
  background: rgba(255, 255, 255, 0.94);
  color: var(--text-2);
  display: grid;
  place-items: center;
  cursor: pointer;
  font-size: 12px;
}
.map-btn:hover {
  color: var(--brand-700);
  border-color: var(--brand-300);
}
.map-live {
  position: absolute;
  right: 12px;
  top: 12px;
  z-index: 3;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 5px 9px;
  border-radius: 7px;
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid var(--border);
  font-size: 10.5px;
  color: var(--text-2);
}
.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #1fae6b;
  box-shadow: 0 0 0 3px rgba(31, 174, 107, 0.18);
  animation: map-pulse 2s infinite;
}
.map-legend {
  position: absolute;
  left: 12px;
  bottom: 10px;
  z-index: 3;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  padding: 6px 9px;
  border-radius: 7px;
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid var(--border);
  font-size: 10px;
  color: var(--text-2);
}
.map-legend span {
  display: flex;
  align-items: center;
  gap: 4px;
}
.map-legend i {
  width: 9px;
  height: 9px;
  border-radius: 2px;
  display: inline-block;
}
</style>
