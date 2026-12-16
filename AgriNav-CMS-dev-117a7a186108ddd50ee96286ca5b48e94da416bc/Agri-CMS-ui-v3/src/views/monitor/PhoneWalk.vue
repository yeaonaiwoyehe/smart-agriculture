<template>
  <div class="walk-page">
    <div class="walk-card">
      <div class="walk-head">
        <div>
          <h1>手机实测 · 实时定位</h1>
          <p>用手机真实 GPS 上报位置：在操场或任意场地走动，电脑打开「实时作业监控」即可看到实时位置、在线状态与轨迹。</p>
        </div>
        <a class="monitor-link" :href="monitorUrl" target="_blank" rel="noopener">打开实时监控 ↗</a>
      </div>

      <ol class="walk-steps">
        <li>手机打开本页并允许浏览器定位权限（需 HTTPS，保持本页在前台、屏幕常亮）。</li>
        <li>选择实测地块：默认「河北师范大学」（按校区边界校验），也可选「自由行走」。</li>
        <li>点「开始实测」，然后拿着手机在校园/操场走动。</li>
        <li>电脑打开「实时作业监控」，会看到你的位置每 5 秒更新；停止走动约 20 秒后显示离线。</li>
        <li>测完点「结束并清理」，演示作业单、演示地块和定位点都会删除。</li>
      </ol>

      <div class="walk-plot-pick">
        <label for="walkPlot">实测地块</label>
        <select id="walkPlot" v-model="selectedPlotId" :disabled="phase === 'running' || phase === 'starting' || phase === 'stopping'">
          <option value="">自由行走（无边界演示，不校验地块）</option>
          <option v-for="p in plotOptions" :key="p.id" :value="p.id">{{ p.name }}（{{ p.areaText }}）</option>
        </select>
        <div class="walk-plot-hint">
          <span v-if="plotsLoading">正在加载地块列表…</span>
          <span v-else-if="plotsError">{{ plotsError }}</span>
          <template v-else-if="selectedPlot">
            使用「{{ selectedPlot.name }}」边界：走出该地块范围的定位点会被平台丢弃（不计入轨迹与预估面积）；在校园/操场内走动可看真实轨迹与预估面积。
          </template>
          <template v-else>
            自由行走：任意位置都能入库，仅用于看实时位置、在线状态与轨迹，不显示预估面积。
          </template>
        </div>
      </div>

      <div class="walk-grid">
        <div class="walk-stat">
          <span>定位状态</span>
          <b :class="geoClass">{{ geoLabel }}</b>
        </div>
        <div class="walk-stat">
          <span>定位精度</span>
          <b>{{ accuracyText }}</b>
        </div>
        <div class="walk-stat">
          <span>平台已接收</span>
          <b>{{ accepted }} 点</b>
        </div>
        <div class="walk-stat">
          <span>未入库</span>
          <b>{{ outOfPlot + rejected }} 点</b>
        </div>
      </div>

      <div v-if="lastPosition" class="walk-pos">
        <div>当前坐标（WGS84）：{{ lastPosition.lng.toFixed(6) }}, {{ lastPosition.lat.toFixed(6) }}</div>
        <div>最近定位：{{ lastPosition.timeText }}<span v-if="ageText"> · {{ ageText }}</span></div>
      </div>
      <div v-else class="walk-pos muted">尚未获取到手机定位。请确认已允许定位权限、手机定位已开启，并到开阔处。</div>

      <div class="walk-actions">
        <button v-if="phase !== 'running'" type="button" class="btn primary" :disabled="busy" @click="start">
          {{ busy && phase === 'starting' ? '正在准备…' : '开始实测' }}
        </button>
        <button v-else type="button" class="btn danger" :disabled="busy" @click="stop">
          {{ busy ? '正在结束…' : '结束并清理' }}
        </button>
        <button v-if="phase !== 'running'" type="button" class="btn ghost" :disabled="busy" @click="cleanupOnly">清理演示数据</button>
        <button type="button" class="btn ghost" @click="copyLink">复制本页链接</button>
      </div>

      <div v-if="phase === 'running'" class="walk-running">
        实测中：每 5 秒上报一个真实定位点<template v-if="walkInfo">，当前地块：{{ walkInfo.plotName }}{{ walkInfo.boundaryVerified ? '（有边界，界外点会丢弃）' : '（无边界，任意点入库）' }}</template>。请保持本页在前台且屏幕常亮；锁屏或切到后台后，手机浏览器会暂停定位。
      </div>
      <div v-if="error" class="walk-error">{{ error }}</div>
      <div v-if="lastSummary" class="walk-summary">{{ lastSummary }}</div>

      <div class="walk-note">
        <p><b>和“无终端模式”的区别</b></p>
        <ul>
          <li><b>本页是真实定位</b>：直接读取手机 GPS / 浏览器定位，不是沿地块生成的模拟路线。</li>
          <li><b>无终端模式是模拟</b>：没有车载终端时，按地块边界生成贴地作业路径，按 5 秒一个点的频率上报，适合没有手机 GPS 的演示。</li>
          <li><b>选真实地块（如河北师范大学）</b>：按该地块边界校验，界内点入库、界外点丢弃；适合在校园/操场内演示“在这块地里实时作业”。</li>
          <li><b>选自由行走</b>：临时创建一个无边界演示地块，任意走动的点都能入库；正式作业单仍要求点位落在地块边界内。</li>
          <li>实测数据仅用于实时监控演示，不进入正式面积核算；结束后即清理。</li>
        </ul>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { listLands, reportPhoneWalkPoints, startPhoneWalk, stopPhoneWalk } from '@/services/api'

const phase = ref('idle') // idle | starting | running | stopping
const busy = ref(false)
const error = ref('')
const lastSummary = ref('')
const walkInfo = ref(null)
const geoState = ref('idle') // idle | locating | ok | error
const geoError = ref('')
const accuracy = ref(null)
const lastPosition = ref(null)
const nowTick = ref(Date.now())
const accepted = ref(0)
const rejected = ref(0)
const outOfPlot = ref(0)
const plotOptions = ref([])
const selectedPlotId = ref('')
const plotsLoading = ref(false)
const plotsError = ref('')

let watchId = null
let sendTimer = null
let tickTimer = null
let wakeLock = null
let sending = false
let lastSentAt = 0

const monitorUrl = computed(() => `${window.location.origin}${window.location.pathname}#/monitor`)
const selectedPlot = computed(() => plotOptions.value.find((p) => p.id === selectedPlotId.value) || null)

const geoLabel = computed(() => {
  if (phase.value === 'running') {
    if (geoState.value === 'ok') return '已定位'
    if (geoState.value === 'error') return '定位异常'
    return '等待定位…'
  }
  return geoState.value === 'ok' ? '已定位' : '未开始'
})
const geoClass = computed(() => (geoState.value === 'ok' ? 'ok' : geoState.value === 'error' ? 'bad' : ''))
const accuracyText = computed(() => (accuracy.value == null ? '—' : `±${Math.round(accuracy.value)} 米`))
const ageText = computed(() => {
  if (!lastPosition.value) return ''
  const sec = Math.max(0, Math.round((nowTick.value - lastPosition.value.at) / 1000))
  if (sec <= 1) return '刚刚'
  return `${sec} 秒前`
})

function resetCounters() {
  accepted.value = 0
  rejected.value = 0
  outOfPlot.value = 0
  lastSummary.value = ''
  error.value = ''
}

async function loadPlotOptions() {
  plotsLoading.value = true
  plotsError.value = ''
  try {
    const lands = await listLands()
    plotOptions.value = (Array.isArray(lands) ? lands : [])
      .filter((l) => l && l.id && l.name)
      .map((l) => {
        const area = Number(l.area)
        return {
          id: String(l.id),
          name: String(l.name),
          areaText: Number.isFinite(area) && area > 0 ? `${area.toFixed(1)} 亩` : '面积待补'
        }
      })
      .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
    // 默认选中河北师范大学地块（如果已创建）；找不到则保持自由行走
    const hb = plotOptions.value.find((p) => p.name.includes('河北师范大学'))
    if (hb) selectedPlotId.value = hb.id
  } catch (e) {
    plotsError.value = `地块列表加载失败：${e?.message || e}（仍可选“自由行走”直接测）`
  } finally {
    plotsLoading.value = false
  }
}

function startWatch() {
  if (!('geolocation' in navigator)) {
    geoState.value = 'error'
    geoError.value = '当前浏览器不支持定位'
    return
  }
  geoState.value = 'locating'
  geoError.value = ''
  // 在用户点击手势内调用，确保浏览器弹出定位授权；高精度 + 不缓存
  watchId = navigator.geolocation.watchPosition(onPosition, onGeoError, {
    enableHighAccuracy: true,
    maximumAge: 0,
    timeout: 15000
  })
}

function stopWatch() {
  if (watchId != null && 'geolocation' in navigator) {
    try { navigator.geolocation.clearWatch(watchId) } catch (e) { /* ignore */ }
  }
  watchId = null
}

function onPosition(pos) {
  const c = pos?.coords
  if (!c || !Number.isFinite(Number(c.longitude)) || !Number.isFinite(Number(c.latitude))) return
  geoState.value = 'ok'
  geoError.value = ''
  accuracy.value = Number.isFinite(Number(c.accuracy)) ? Number(c.accuracy) : null
  lastPosition.value = {
    lng: Number(c.longitude),
    lat: Number(c.latitude),
    at: Date.now(),
    timeText: new Date().toLocaleTimeString('zh-CN', { hour12: false })
  }
  // 出点后若已到 5 秒窗口，立即发一次，减少监控页等待
  if (phase.value === 'running' && Date.now() - lastSentAt >= 5000) void sendLatest()
}

function onGeoError(err) {
  geoState.value = 'error'
  const code = Number(err?.code)
  geoError.value = code === 1
    ? '定位权限被拒绝：请在浏览器地址栏/系统设置中允许本站使用定位'
    : code === 2
      ? '无法获取定位：请确认手机定位（GPS）已开启，并到开阔处'
      : code === 3
        ? '定位超时：请到开阔处重试，或确认已允许定位权限'
        : `定位失败：${err?.message || '未知原因'}`
  error.value = geoError.value
}

async function sendLatest() {
  if (phase.value !== 'running' || sending || !walkInfo.value?.trajectoryId) return
  const pos = lastPosition.value
  if (!pos || Date.now() - pos.at > 15000) return // 超过 15 秒没有新定位就不重复上报旧点
  sending = true
  try {
    const res = await reportPhoneWalkPoints(walkInfo.value.trajectoryId, [{
      longitude: pos.lng,
      latitude: pos.lat,
      time: Date.now()
    }])
    accepted.value += res.accepted
    rejected.value += res.rejected
    outOfPlot.value += res.outOfPlot
    lastSentAt = Date.now()
    if (res.accepted > 0) error.value = geoState.value === 'error' ? geoError.value : ''
  } catch (e) {
    error.value = `上报失败：${e?.message || e}`
  } finally {
    sending = false
  }
}

async function requestWakeLock() {
  try {
    if (navigator.wakeLock?.request) wakeLock = await navigator.wakeLock.request('screen')
  } catch (e) { /* 不支持或用户拒绝时忽略，仅影响自动熄屏 */ }
}

async function releaseWakeLock() {
  try { await wakeLock?.release?.() } catch (e) { /* ignore */ }
  wakeLock = null
}

async function start() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  resetCounters()
  lastPosition.value = null
  accuracy.value = null
  phase.value = 'starting'
  try {
    // 先发起定位授权，再创建演示作业单；避免 await 后丢失用户手势导致定位被拦截
    startWatch()
    const info = await startPhoneWalk(selectedPlotId.value || '')
    walkInfo.value = info
    phase.value = 'running'
    lastSentAt = 0
    sendTimer = setInterval(() => { void sendLatest() }, 5000)
    tickTimer = setInterval(() => { nowTick.value = Date.now() }, 1000)
    void requestWakeLock()
    if (lastPosition.value && Date.now() - lastPosition.value.at <= 15000) void sendLatest()
  } catch (e) {
    stopWatch()
    clearTimers()
    phase.value = 'idle'
    walkInfo.value = null
    error.value = `开始实测失败：${e?.message || e}`
    void releaseWakeLock()
  } finally {
    busy.value = false
  }
}

function clearTimers() {
  if (sendTimer) { clearInterval(sendTimer); sendTimer = null }
  if (tickTimer) { clearInterval(tickTimer); tickTimer = null }
}

async function stop() {
  if (busy.value) return
  busy.value = true
  phase.value = 'stopping'
  stopWatch()
  clearTimers()
  await releaseWakeLock()
  try {
    const res = await stopPhoneWalk()
    lastSummary.value = `已结束并清理：定位点 ${res.points} 个、演示作业单 ${res.orders} 条、演示地块 ${res.plots} 块。`
  } catch (e) {
    error.value = `清理失败：${e?.message || e}`
  } finally {
    walkInfo.value = null
    phase.value = 'idle'
    busy.value = false
  }
}

async function cleanupOnly() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    const res = await stopPhoneWalk()
    lastSummary.value = `已清理演示数据：定位点 ${res.points} 个、演示作业单 ${res.orders} 条、演示地块 ${res.plots} 块。`
  } catch (e) {
    error.value = `清理失败：${e?.message || e}`
  } finally {
    busy.value = false
  }
}

async function copyLink() {
  const url = `${window.location.origin}${window.location.pathname}#/monitor/walk`
  try {
    await navigator.clipboard.writeText(url)
    lastSummary.value = `本页链接已复制：${url}`
  } catch (e) {
    lastSummary.value = `请手动复制本页链接：${url}`
  }
}

onBeforeUnmount(() => {
  const wasRunning = phase.value === 'running' || phase.value === 'starting'
  stopWatch()
  clearTimers()
  void releaseWakeLock()
  // 离开页面时结束实测并清理，避免演示作业单残留在实时监控里
  if (wasRunning) {
    void stopPhoneWalk().catch(() => {})
  }
})

onMounted(() => {
  void loadPlotOptions()
})
</script>

<style scoped>
.walk-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #eef7f1 0%, #f6fbf8 55%, #ffffff 100%);
  padding: 18px 14px 32px;
  box-sizing: border-box;
  color: #1d2b24;
}
.walk-card {
  max-width: 560px;
  margin: 0 auto;
  background: #fff;
  border-radius: 18px;
  padding: 20px 18px 22px;
  box-shadow: 0 10px 32px rgba(20, 81, 61, 0.12);
}
.walk-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}
.walk-head h1 {
  margin: 0 0 6px;
  font-size: 21px;
  color: #14513d;
}
.walk-head p {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: #5a6c62;
}
.monitor-link {
  flex: none;
  font-size: 12px;
  color: #14513d;
  text-decoration: none;
  border: 1px solid #b9dfcb;
  border-radius: 999px;
  padding: 5px 10px;
  white-space: nowrap;
}
.walk-steps {
  margin: 16px 0 14px;
  padding: 12px 12px 12px 34px;
  background: #f3faf6;
  border-radius: 12px;
  font-size: 13px;
  color: #3f5549;
  line-height: 1.9;
}
.walk-plot-pick {
  margin: 0 0 14px;
  padding: 11px 12px;
  border: 1px solid #dbe9e1;
  border-radius: 12px;
  background: #fbfdfc;
}
.walk-plot-pick label {
  display: block;
  font-size: 12px;
  color: #62766b;
  margin-bottom: 6px;
}
.walk-plot-pick select {
  width: 100%;
  min-height: 42px;
  border: 1px solid #bfd6c9;
  border-radius: 10px;
  background: #fff;
  color: #1d2b24;
  font-size: 14px;
  padding: 0 10px;
  box-sizing: border-box;
  outline: none;
}
.walk-plot-pick select:disabled { background: #f2f6f4; color: #7b8c82; }
.walk-plot-hint {
  margin-top: 7px;
  font-size: 12px;
  line-height: 1.7;
  color: #6a7d72;
}
.walk-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.walk-stat {
  background: #f7faf8;
  border: 1px solid #e5eee9;
  border-radius: 12px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.walk-stat span {
  font-size: 12px;
  color: #7b8c82;
}
.walk-stat b {
  font-size: 17px;
  color: #1d2b24;
  font-weight: 600;
}
.walk-stat b.ok { color: #1f8a5b; }
.walk-stat b.bad { color: #d0453a; }
.walk-pos {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: 12px;
  background: #f8fbf9;
  border: 1px dashed #cfe3d8;
  font-size: 13px;
  line-height: 1.8;
  color: #385246;
  word-break: break-all;
}
.walk-pos.muted { color: #88988f; }
.walk-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 16px;
}
.btn {
  border: 0;
  border-radius: 12px;
  min-height: 46px;
  padding: 0 18px;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
  flex: 1 1 auto;
}
.btn:disabled { opacity: 0.55; cursor: not-allowed; }
.btn.primary { background: #14513d; color: #fff; }
.btn.danger { background: #c8402f; color: #fff; }
.btn.ghost { background: #eef4f1; color: #2c4a3c; flex: 0 1 auto; font-weight: 500; }
.walk-running {
  margin-top: 12px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #1f6a4a;
  background: #eaf8f1;
  border-radius: 10px;
  padding: 9px 11px;
}
.walk-error {
  margin-top: 10px;
  font-size: 13px;
  line-height: 1.7;
  color: #b03327;
  background: #fdf1ef;
  border-radius: 10px;
  padding: 9px 11px;
}
.walk-summary {
  margin-top: 10px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #345344;
  background: #f3f8f5;
  border-radius: 10px;
  padding: 9px 11px;
  word-break: break-all;
}
.walk-note {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid #edf2ef;
  font-size: 12.5px;
  line-height: 1.8;
  color: #62766b;
}
.walk-note p { margin: 0 0 4px; color: #385246; }
.walk-note ul { margin: 0; padding-left: 18px; }
</style>
