<template>
  <div class="page">
    <PageHeader
      title="实时作业监控"
      desc="农机实时位置与轨迹回放"
    >
      <template #actions>
        <span class="live-badge">
          <span class="live-dot" />
          真实轨迹 · {{ pollIntervalSec }} 秒刷新 · <span class="next-count" :title="nextRefreshTooltip">{{ nextRefreshText }}</span>
        </span>
        <el-button :icon="Refresh" @click="refresh">刷新</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="truncatedNote" type="warning" :closable="false" show-icon class="mt-3" :title="truncatedNote" />

    <!-- S14.40B：实时数据失败单独提示，不遮挡已成功区域 -->
    <el-alert v-if="loadError" type="error" :closable="false" show-icon class="mt-3" :title="`实时数据加载失败：${loadError}`">
      <template #default><el-button size="small" type="primary" @click="refresh">重试</el-button></template>
    </el-alert>

    <!-- 地块关联索引（低频静态数据）加载失败：明确降级口径，允许手动重试 -->
    <el-alert v-if="landIndexError" type="warning" :closable="false" show-icon class="mt-3"
      title="地块关联索引加载失败：作业单将回退显示原始作业地点；面积/边界以轨迹接口自带字段为准，地块名显示为空">
      <template #default><el-button size="small" @click="loadLandIndex">重试</el-button></template>
    </el-alert>

    <div class="grid cols-4 compact-stats" v-loading="loading">
      <StatCard label="轨迹农机" :value="stats.tracked" unit="台" icon="Van" :foot="`农机档案共 ${stats.total} 台`" />
      <StatCard label="有效轨迹" :value="stats.records" unit="条" icon="VideoPlay" foot="按有效轨迹记录统计" />
      <StatCard label="有效作业面积" :value="stats.effectiveArea" unit="亩" icon="DataLine" foot="按有效轨迹面积汇总" />
      <StatCard label="异常轨迹数" :value="stats.abnormalCount ?? '—'" :unit="stats.abnormalCount === null ? '' : '条'" icon="Warning" tone="red" foot="当前接口未提供异常判定" />
    </div>

    <div class="monitor-grid mt-3">
      <PanelCard title="农机轨迹分布" sub="独立加载最多 200 条可用边界，点击可聚焦边界">
        <template #extra><span class="tag green">{{ mapLands.length }} 块 · {{ trackMode === 'original' ? '原始' : '有效' }}轨迹 {{ activeTrack.length }} 点</span></template>
        <div v-loading="mapLoading">
          <el-alert v-if="mapError" type="error" :closable="false" show-icon class="mb-2" :title="mapError">
            <el-button size="small" @click="loadMapLands">重新加载</el-button>
          </el-alert>
          <el-empty v-else-if="!mapLoading && !mapLands.length" description="暂无可展示的地块边界数据" />
          <FarmMap
            v-else
            :lands="mapLands"
            :machines="monitoredMachines"
            :active-track="activeTrack"
            :play-index="playIndex"
            :anomalies="anomalies"
            :height="560"
            show-labels
            :live="nowText"
            @select-machine="selectMachine"
          />
        </div>
      </PanelCard>

      <div class="side-stack" v-loading="loading">
        <PanelCard title="轨迹农机" :sub="`点击切换监控对象 · ${monitoredMachines.length} 台`" tight>
          <div class="m-list">
            <div v-if="!monitoredMachines.length" class="hint" style="padding: 8px">暂无关联有效轨迹点位的农机</div>
            <div
              v-for="m in monitoredMachines"
              :key="m.id"
              class="m-row"
              :class="{ active: m.id === selectedId }"
              @click="selectMachine(m)"
            >
              <span class="m-dot" :class="!m.workStatus ? 'gray' : m.workStatus === '作业中' ? 'green' : 'blue'" />
              <div style="min-width: 0">
                <div class="strong" style="font-size: 12px">
                  {{ m.name || m.id }}
                </div>
                <div class="hint" style="font-size: 10.5px">{{ m.landName || m.location || '作业地点未填写' }} · {{ m.pointCount }} 个轨迹点</div>
              </div>
              <StatusTag v-if="m.workStatus" :status="m.workStatus" />
              <span v-else class="hint" style="font-size: 10.5px">状态暂无</span>
            </div>
          </div>
        </PanelCard>

        <PanelCard title="作业详情" :sub="activeWorkorder ? `作业单 ${activeWorkorder.id}` : '当前农机暂无作业单'" tight>
          <div class="sel-head">
            <span class="strong" style="font-size: 12.5px">{{ selected?.name || selected?.id || '—' }}</span>
            <span class="hint" style="font-size: 11px">{{ currentLand }}</span>
            <span class="tag no-dot gray" style="margin-left: auto">{{ selected?.workStatus || '—' }}</span>
          </div>
          <div class="mini-grid">
            <div class="mini-metric"><div class="v num">{{ activeWorkorder?.effectiveArea ?? '—' }}</div><div class="l">有效面积（亩）</div></div>
            <div class="mini-metric"><div class="v num">{{ activeTrack.length }}</div><div class="l">轨迹点数</div></div>
            <div class="mini-metric"><div class="v num">{{ workHours }}</div><div class="l">作业时长（h）</div></div>
            <div class="mini-metric"><div class="v num" style="font-size: 12px">{{ reportTime }}</div><div class="l">最后上报</div></div>
          </div>
          <div class="progress-line">
            <span class="hint">轨迹面积 / 地块面积</span>
            <b class="num">{{ areaCompletion === null ? '—' : `${areaCompletion}%` }}</b>
          </div>
          <el-progress :percentage="areaCompletion || 0" :stroke-width="7" :show-text="false" />
          <div class="play-bar">
            <el-button
              size="small"
              :type="playing ? 'default' : 'primary'"
              :icon="playing ? VideoPause : VideoPlay"
              :disabled="!activeTrack.length"
              @click="togglePlay"
            >{{ playing ? '暂停' : '回放' }}</el-button>
            <el-button size="small" :loading="originalLoading" :disabled="!activeWorkorder" @click="loadOriginalTrajectory">原始轨迹</el-button>
            <el-button v-if="trackMode === 'original'" size="small" @click="showEffectiveTrajectory">有效轨迹</el-button>
            <div class="seg">
              <button v-for="s in [1, 2, 4]" :key="s" :class="{ active: playSpeed === s }" @click="setSpeed(s)">{{ s }}x</button>
            </div>
            <span class="hint" style="margin-left: auto; font-size: 10.5px">{{ pointTime }}</span>
          </div>
          <el-slider v-model="playIndex" :max="sliderMax" :disabled="!activeTrack.length" size="small" />
          <div class="hint" style="font-size: 10.5px">
            轨迹点 {{ activeTrack.length ? playIndex + 1 : 0 }} / {{ activeTrack.length }} · 点位时间 {{ pointTime }}
          </div>
        </PanelCard>

        <PanelCard title="超界与异常提醒" sub="当前有效轨迹接口未返回异常判定结果" tight>
          <div class="alert-title">超界作业提醒</div>
          <div v-for="a in boundaryAlerts" :key="a.key" class="alert-row" @click="focusAlert(a)">
            <span class="alert-dot red" />
            <div style="min-width: 0">
              <div class="strong" style="font-size: 11.5px">{{ a.landName }} · {{ machineLabel(a) }}</div>
              <div class="hint" style="font-size: 10.5px">{{ a.at?.slice(11) }} · 越界扣除 {{ a.area }} 亩</div>
            </div>
          </div>
          <div v-if="!boundaryAlerts.length" class="hint" style="font-size: 11px">当前接口未提供超界判定，不能据此认定无超界</div>
          <div class="alert-title mt-2">异常轨迹</div>
          <div v-for="w in abnormalOrders" :key="w.id" class="alert-row" @click="focusOrder(w)">
            <span class="alert-dot amber" />
            <div style="min-width: 0">
              <div class="strong" style="font-size: 11.5px">{{ w.landName || w.location || '作业地点未填写' }} · {{ machineLabel(w) }}</div>
              <div class="hint" style="font-size: 10.5px">{{ w.id }} · 差异 {{ w.diffRate }}%</div>
            </div>
          </div>
          <div v-if="!abnormalOrders.length" class="hint" style="font-size: 11px">当前接口未提供异常判定，不能据此认定无异常</div>
          <el-button text size="small" style="padding: 4px 0 0" @click="goWorkorders">查看全部作业单 →</el-button>
        </PanelCard>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onActivated, onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Refresh, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import { listMachines, listLands, listLandsForMap, listWorkorders, getOriginalTrajectory } from '@/services/api'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'

const router = useRouter()

/* --------------- 轮询常量（S13.13 治理） ---------------
 * 每 30 秒并行拉取农机、地块、有效轨迹三份全量数据；
 * 间隔 5 秒的原始实现会产生明显的后端压力与前端渲染开销。
 * 注意：当前接口不支持增量查询，这里只做频率治理，不伪造增量能力。
 */
const POLL_INTERVAL_MS = 30_000
const pollIntervalSec = POLL_INTERVAL_MS / 1000

const loading = ref(false)
const machines = ref([])
// S14.40B：地块拆成两份 —— 地图展示用 Dashboard 共享 200 条；关联索引用于作业单 landName/landArea/landPoints
const lands = ref([])
const mapLands = ref([])
const mapLoading = ref(false)
const mapError = ref('')
const landIndexLoading = ref(false)
const landIndexError = ref('')
const loadError = ref('')
let mapRequest = 0
let landIndexLoaded = false
const landIndexById = ref(new Map())
// 关键请求逐页超时：任一页挂起不再导致整页永久 Loading（S14.40A P0）
const DATA_REQUEST_TIMEOUT = 20000
const workorders = ref([])
const selectedId = ref('')
const selectedOrderId = ref('')
const playIndex = ref(0)
const playing = ref(false)
const playSpeed = ref(1)
const nowText = ref('等待数据')
const truncatedNote = ref('')
const trackMode = ref('effective')
const originalTrajectory = ref({ track: [], trackTimes: [] })
const originalLoading = ref(false)
let tickTimer = null
let playTimer = null
let requestPending = false
let loadedOnce = false
// KeepAlive 下 onMounted 与 onActivated 会在首次进入时连续触发，用它防止重复 load
let mountedLoaded = false

// 下一次自动刷新的目标时间戳（ms）+ 倒计时驱动
let nextRefreshTarget = 0
let countTickTimer = null
const nextRefreshSec = ref(0)
const nextRefreshText = computed(() => {
  if (isPaused.value) return '已暂停'
  const s = Math.max(0, Math.ceil(nextRefreshSec.value))
  return s ? `${s}s 后刷新` : '刷新中…'
})
const nextRefreshTooltip = computed(() => isPaused.value
  ? '页面隐藏或组件未激活时自动暂停轮询，恢复可见后继续'
  : `${pollIntervalSec} 秒刷新一次（当前还有 ${Math.max(0, Math.ceil(nextRefreshSec.value))} 秒）`)

// 请求锁 + 并发保护 + 页面隐藏暂停
const isPaused = ref(false)
function onVisibilityChange() {
  isPaused.value = document.visibilityState !== 'visible'
  if (isPaused.value) clearRealtime()
  else startRealtime()
}
function clearRealtime() {
  if (tickTimer) { clearInterval(tickTimer); tickTimer = null }
  if (countTickTimer) { clearInterval(countTickTimer); countTickTimer = null }
  nextRefreshTarget = 0
}
function startCountdown() {
  if (countTickTimer) return
  countTickTimer = setInterval(() => {
    if (!nextRefreshTarget) { nextRefreshSec.value = pollIntervalSec; return }
    nextRefreshSec.value = (nextRefreshTarget - Date.now()) / 1000
  }, 500)
}

const pad = (n) => String(n).padStart(2, '0')
const fmtTime = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`

function timeValue(value) {
  if (!value) return 0
  const text = String(value)
  const time = new Date(text.includes('T') ? text : text.replace(/-/g, '/')).getTime()
  return Number.isFinite(time) ? time : 0
}
function displayTime(value) {
  if (!value) return '—'
  const text = String(value).replace('T', ' ')
  return text.length >= 19 ? text.slice(11, 19) : text
}
function ordersForMachine(machine) {
  if (!machine) return []
  return workorders.value.filter((w) =>
    (w.machineId && w.machineId === machine.id) ||
    (w.phoneNumber && w.phoneNumber === machine.phone)
  )
}
function latestOrderFor(machine) {
  return [...ordersForMachine(machine)].sort((a, b) => {
    const aTimes = a.trackTimes?.filter(Boolean) || []
    const bTimes = b.trackTimes?.filter(Boolean) || []
    return timeValue(bTimes[bTimes.length - 1] || b.endAt || b.startAt) -
      timeValue(aTimes[aTimes.length - 1] || a.endAt || a.startAt)
  })[0] || null
}

const monitoredMachines = computed(() => machines.value.map((m) => {
  const latest = latestOrderFor(m)
  const lastPoint = latest?.track?.[latest.track.length - 1]
  if (!latest || !lastPoint) return null
  const times = latest.trackTimes?.filter(Boolean) || []
  return {
    ...m,
    // 在线状态无真实来源；置为未知，地图不展示在线脉冲。
    online: null,
    workStatus: '轨迹已回传',
    speed: null,
    todayArea: null,
    landId: latest.landId,
    landName: '',
    location: latest.location,
    pointCount: latest.pointCount,
    lastActive: times[times.length - 1] || latest.endAt || latest.startAt || '',
    pos: lastPoint,
    lnglat: lastPoint
  }
}).filter(Boolean))
const selected = computed(() => monitoredMachines.value.find((m) => m.id === selectedId.value) || monitoredMachines.value[0] || null)
const activeWorkorder = computed(() => {
  const picked = selectedOrderId.value ? workorders.value.find((w) => w.id === selectedOrderId.value) : null
  return picked || latestOrderFor(selected.value)
})
const activeTrack = computed(() => trackMode.value === 'original'
  ? originalTrajectory.value.track
  : activeWorkorder.value?.track || [])
const activeTrackTimes = computed(() => trackMode.value === 'original'
  ? originalTrajectory.value.trackTimes
  : activeWorkorder.value?.trackTimes || [])
const anomalies = computed(() => activeWorkorder.value?.anomalies || [])
const sliderMax = computed(() => Math.max(0, activeTrack.value.length - 1))
const areaCompletion = computed(() => {
  const wo = activeWorkorder.value
  if (!wo || wo.landArea === null || wo.effectiveArea === null) return null
  const landArea = Number(wo.landArea)
  const effectiveArea = Number(wo.effectiveArea)
  if (!Number.isFinite(landArea) || landArea <= 0 || !Number.isFinite(effectiveArea)) return null
  return Math.min(100, Math.max(0, Math.round((effectiveArea / landArea) * 100)))
})
const currentLand = computed(() => activeWorkorder.value?.landName || activeWorkorder.value?.location
  || selected.value?.landName || selected.value?.location || '暂无作业地点')
const reportTime = computed(() => displayTime(selected.value?.lastActive))
const workHours = computed(() => {
  const duration = activeWorkorder.value?.duration
  return duration === null || duration === undefined || !Number.isFinite(Number(duration))
    ? '—'
    : (Number(duration) / 60).toFixed(1)
})
const pointTime = computed(() => displayTime(activeTrackTimes.value[playIndex.value]))
const stats = computed(() => {
  const anomaliesCount = workorders.value.reduce((s, w) => s + (w.anomalies?.length || 0), 0)
  return {
    total: machines.value.length,
    tracked: monitoredMachines.value.length,
    records: workorders.value.length,
    effectiveArea: +workorders.value.reduce((s, w) => s + (Number(w.effectiveArea) || 0), 0).toFixed(1),
    abnormalCount: anomaliesCount || null
  }
})
const boundaryAlerts = computed(() => workorders.value.flatMap((w) => (w.anomalies || [])
  .filter((a) => a.type.includes('超出地块边界'))
  .map((a) => ({ key: `${w.id}-${a.point}`, landName: w.landName || w.location, machineId: w.machineId, phoneNumber: w.phoneNumber, workorderId: w.id, at: a.at, area: a.area, point: a.point }))))

function machineFor(workorder) {
  return machines.value.find((m) => workorder?.machineId && m.id === workorder.machineId)
    || machines.value.find((m) => workorder?.phoneNumber && m.phone === workorder.phoneNumber)
    || null
}
function machineLabel(workorder) {
  return machineFor(workorder)?.name || '未关联农机'
}
const abnormalOrders = computed(() => workorders.value.filter((w) => w.status === '异常' || (w.anomalies?.length || 0) > 1))

function reqErrorText(e) {
  return e?.payload?.msg || e?.msg || e?.message || '未知错误'
}

function isValidMapPoint(point) {
  if (!Array.isArray(point) || point.length < 2) return false
  const lng = Number(point[0])
  const lat = Number(point[1])
  return Number.isFinite(lng) && Number.isFinite(lat) &&
    Math.abs(lng) <= 180 && Math.abs(lat) <= 90 && !(lng === 0 && lat === 0)
}

// 只统计地图组件真正能绘制的多边形地块，禁止用中心点占位或伪造坐标凑数
function hasRenderableBoundary(land) {
  const points = Array.isArray(land?.points) ? land.points : []
  return points.filter(isValidMapPoint).length >= 3
}

/* ---------- 地图数据：复用 Dashboard 共享入口 listLandsForMap（单请求 ≤200 条，S14.40B） ---------- */
async function loadMapLands() {
  const request = ++mapRequest
  mapLoading.value = true
  mapError.value = ''
  try {
    const rows = await listLandsForMap()
    if (request !== mapRequest) return
    mapLands.value = rows.filter(hasRenderableBoundary)
  } catch (e) {
    if (request !== mapRequest) return
    mapLands.value = []
    mapError.value = `地块地图加载失败：${reqErrorText(e)}`
  } finally {
    if (request === mapRequest) mapLoading.value = false
  }
}

/* ---------- 地块关联索引：低频静态数据，仅首次加载与失败重试，不随 30 秒轮询重复抓取 ---------- */
async function loadLandIndex() {
  if (landIndexLoading.value) return
  landIndexLoading.value = true
  landIndexError.value = ''
  try {
    const ls = await listLands({}, { timeout: DATA_REQUEST_TIMEOUT })
    lands.value = ls
    landIndexById.value = new Map(ls.map((l) => [String(l.id), l]))
    landIndexLoaded = true
  } catch (e) {
    // 索引失败不阻塞实时数据：作业单回退使用轨迹自带的 landArea/landPoints 与 location（已在模板提示）
    lands.value = []
    landIndexById.value = new Map()
    landIndexLoaded = false
    landIndexError.value = reqErrorText(e)
  } finally {
    landIndexLoading.value = false
  }
}

async function load(showTip = false, silent = false) {
  if (requestPending) return
  requestPending = true
  if (!silent) loading.value = true
  try {
    // Promise.allSettled：农机/轨迹任一路失败不影响另一路已成功数据（S14.40B）
    const [machineRes, orderRes] = await Promise.allSettled([
      listMachines({}, { timeout: DATA_REQUEST_TIMEOUT }),
      listWorkorders({}, { timeout: DATA_REQUEST_TIMEOUT })
    ])
    const errors = []
    if (machineRes.status === 'rejected') errors.push(`农机：${reqErrorText(machineRes.reason)}`)
    if (orderRes.status === 'rejected') errors.push(`作业轨迹：${reqErrorText(orderRes.reason)}`)
    loadError.value = errors.join('；')

    const ms = machineRes.status === 'fulfilled' ? machineRes.value : null
    const ws = orderRes.status === 'fulfilled' ? orderRes.value : null
    if (ms) machines.value = ms
    if (ws) {
      const rows = ws.map((w) => {
        const land = landIndexById.value.get(String(w.landId))
        if (!land) return w
        return {
          ...w,
          landName: land.name || '',
          landArea: land.area ?? w.landArea,
          landPoints: land.points?.length ? land.points : (w.landPoints || [])
        }
      })
      workorders.value = rows
      // 若后端分页全量抓取仍达到上限，明确提示“仅展示部分”，不把截断数据当完整结果
      const parts = []
      if (ms?.__truncated) parts.push(`农机 ${ms.length}/${ms.__total}`)
      if (ws.__truncated) parts.push(`轨迹 ${ws.length}/${ws.__total}`)
      truncatedNote.value = parts.length ? `数据未完整加载，当前仅展示部分：${parts.join('、')}` : ''
      if (selectedOrderId.value && !rows.some((w) => w.id === selectedOrderId.value)) selectedOrderId.value = ''
      if (!monitoredMachines.value.some((m) => m.id === selectedId.value)) {
        selectedId.value = monitoredMachines.value[0]?.id || ''
        selectedOrderId.value = ''
      }
      if (!loadedOnce) {
        playIndex.value = sliderMax.value
        loadedOnce = true
      } else {
        playIndex.value = Math.min(playIndex.value, sliderMax.value)
      }
    }
    nowText.value = errors.length ? (ms || ws ? '部分刷新失败' : '刷新失败') : `${fmtTime(new Date())} 更新`
    if (showTip) {
      if (errors.length) ElMessage.error('实时监控数据刷新失败：' + errors.join('；'))
      else ElMessage.success('实时监控数据已刷新')
    }
  } finally {
    requestPending = false
    if (!silent) loading.value = false
    // 本次拉取结束（无论成败），从现在起算下一次自动刷新
    if (tickTimer) nextRefreshTarget = Date.now() + POLL_INTERVAL_MS
  }
}

function refresh() {
  // 手动刷新后也重置下一次自动刷新的起点
  if (tickTimer) nextRefreshTarget = Date.now() + POLL_INTERVAL_MS
  load(true)
  // 静态低频数据仅在失败/未加载时随手动刷新重试，成功则不重复请求
  if (mapError.value) loadMapLands()
  if (landIndexError.value || !landIndexLoaded) loadLandIndex()
}

async function loadOriginalTrajectory() {
  const order = activeWorkorder.value
  if (!order?.phoneNumber || !order.startAt || !order.endAt) {
    ElMessage.warning('当前轨迹缺少手机号、开始时间或结束时间，无法查询原始轨迹')
    return
  }
  if (originalLoading.value) return
  originalLoading.value = true
  stopPlay()
  try {
    const result = await getOriginalTrajectory({
      phone: order.phoneNumber,
      startTime: order.startAt,
      endTime: order.endAt
    })
    if (activeWorkorder.value?.id !== order.id) return
    originalTrajectory.value = result
    trackMode.value = 'original'
    playIndex.value = 0
    if (result.track.length) ElMessage.success(`已加载 ${result.track.length} 个原始轨迹点`)
    else ElMessage.info('该时段没有查询到原始轨迹点')
  } catch (error) {
    ElMessage.error('原始轨迹加载失败：' + (error?.payload?.msg || error?.msg || error?.message || '未知错误'))
  } finally {
    originalLoading.value = false
  }
}

function showEffectiveTrajectory() {
  stopPlay()
  trackMode.value = 'effective'
  playIndex.value = sliderMax.value
}

function selectMachine(m) {
  if (!m) return
  selectedId.value = m.id
  selectedOrderId.value = ''
}

function stopPlay() {
  playing.value = false
  if (playTimer) {
    clearInterval(playTimer)
    playTimer = null
  }
}

function startPlay() {
  if (!activeTrack.value.length) {
    ElMessage.warning('当前农机暂无轨迹数据')
    return
  }
  if (playIndex.value >= sliderMax.value) playIndex.value = 0
  playing.value = true
  playTimer = setInterval(() => {
    if (playIndex.value >= sliderMax.value) {
      stopPlay()
      return
    }
    playIndex.value += 1
  }, 560 / playSpeed.value)
}

function togglePlay() {
  if (playing.value) stopPlay()
  else startPlay()
}

function setSpeed(s) {
  playSpeed.value = s
  if (playing.value) {
    stopPlay()
    startPlay()
  }
}

function focusAlert(a) {
  selectedOrderId.value = ''
  const machine = machineFor(a)
  if (machine) selectedId.value = machine.id
  selectedOrderId.value = a.workorderId
  nextTick(() => {
    playIndex.value = Math.min(a.point ?? 0, sliderMax.value)
  })
  ElMessage.success(`已定位 ${machineLabel(a)} · ${a.landName} 的超界点位`)
}

function focusOrder(w) {
  selectedOrderId.value = ''
  const machine = machineFor(w)
  if (machine) selectedId.value = machine.id
  selectedOrderId.value = w.id
  ElMessage.info(`已打开 ${w.id} 的轨迹回放（${machineLabel(w)}）`)
}

function goWorkorders() {
  ElMessage.info('正在打开作业单详情')
  router.push('/workorders')
}

function startRealtime() {
  if (tickTimer) return // 已在运行，不重复注册
  if (document.visibilityState !== 'visible') return // 页面隐藏时不启动
  nextRefreshTarget = Date.now() + POLL_INTERVAL_MS
  startCountdown()
  tickTimer = setInterval(() => {
    if (document.visibilityState !== 'visible') return
    if (requestPending) return // 上一轮还没结束，跳过本次
    load(false, true)
    nextRefreshTarget = Date.now() + POLL_INTERVAL_MS
  }, POLL_INTERVAL_MS)
}

watch(() => activeWorkorder.value?.id, () => {
  stopPlay()
  trackMode.value = 'effective'
  originalTrajectory.value = { track: [], trackTimes: [] }
  playIndex.value = sliderMax.value
})

onMounted(() => {
  document.addEventListener('visibilitychange', onVisibilityChange)
  // S14.40B：三路数据独立加载——实时（农机+轨迹）、地图 200 条、地块关联索引互不阻塞
  load()
  loadMapLands()
  loadLandIndex()
  startRealtime()
  mountedLoaded = true
})

// KeepAlive 场景：离开路由时组件不会卸载，只会 deactivated → 必须在 deactivated 里清理
onDeactivated(() => {
  clearRealtime()
  stopPlay()
})
onActivated(() => {
  // 从 KeepAlive 恢复 → 若页面可见则立刻拉一次并恢复轮询。
  // 首次进入时 mounted 已经触发 load + startRealtime，activated 会紧接着被调用，
  // 这里用 mountedLoaded 挡掉重复，只在真正的"失活后激活"场景补拉一次。
  if (!mountedLoaded) return
  if (document.visibilityState === 'visible') {
    load(false, true)
    startRealtime()
  }
})
onUnmounted(() => {
  document.removeEventListener('visibilitychange', onVisibilityChange)
  clearRealtime()
  stopPlay()
  mapRequest++
  mountedLoaded = false
})
</script>

<style scoped>
.live-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  padding: 0 10px;
  border-radius: 7px;
  background: var(--brand-100);
  color: var(--brand-700);
  font-size: 11.5px;
  font-weight: 600;
}
.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #1fae6b;
  animation: live-pulse 1.8s infinite;
}
@keyframes live-pulse {
  0%,
  100% {
    box-shadow: 0 0 0 3px rgba(31, 174, 107, 0.18);
  }
  50% {
    box-shadow: 0 0 0 6px rgba(31, 174, 107, 0.05);
  }
}
.compact-stats :deep(.stat-card) {
  padding: 12px 14px;
}
.compact-stats :deep(.stat-value) {
  font-size: 23px;
  margin-top: 6px;
}
.compact-stats :deep(.stat-foot) {
  margin-top: 4px;
}
.monitor-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 360px;
  gap: 14px;
  align-items: start;
}
.side-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 626px;
  overflow-y: auto;
  padding-right: 2px;
}
.m-list {
  max-height: 190px;
  overflow-y: auto;
}
.m-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 8px;
  cursor: pointer;
  border: 1px solid transparent;
}
.m-row:hover {
  background: var(--surface-2);
}
.m-row.active {
  background: var(--brand-50);
  border-color: #cdeadd;
}
.m-row .tag {
  margin-left: auto;
  flex: none;
}
.m-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: none;
  background: var(--brand-500);
}
.m-dot.blue {
  background: var(--blue-500);
}
.m-dot.gray {
  background: #a8b4ae;
}
.sel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.mini-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.mini-grid .mini-metric {
  padding: 8px 10px;
}
.mini-grid .mini-metric .v {
  font-size: 16px;
}
.progress-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 10px 0 4px;
  font-size: 11.5px;
}
.play-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}
.alert-title {
  font-size: 11px;
  font-weight: 650;
  color: var(--text-2);
  padding: 2px 0 4px;
}
.alert-row {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 6px 7px;
  border-radius: 7px;
  cursor: pointer;
}
.alert-row:hover {
  background: var(--surface-2);
}
.alert-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  margin-top: 5px;
  flex: none;
  background: var(--red-500);
}
.alert-dot.amber {
  background: var(--amber-500);
}
</style>
