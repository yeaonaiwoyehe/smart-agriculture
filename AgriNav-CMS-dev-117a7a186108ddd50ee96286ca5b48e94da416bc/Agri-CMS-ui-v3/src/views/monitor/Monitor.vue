<template>
  <div class="page">
    <PageHeader
      title="实时作业监控"
      desc="回放归档轨迹、复核作业异常，查看机手实时位置与在线状态"
    >
      <template #actions>
        <span v-if="!blocked" class="sync-badge">
          <span class="sync-dot" />
          实时 {{ livePollSec }} 秒 · 归档 {{ pollIntervalSec }} 秒 · <span class="next-count" :title="nextRefreshTooltip">{{ nextRefreshText }}</span>
          </span>
          <el-button v-if="!blocked" :icon="Refresh" @click="refresh">刷新</el-button>
          <el-button v-if="!blocked" @click="openPhoneWalk">手机实测</el-button>
        </template>
    </PageHeader>

    <el-alert v-if="truncatedNote" type="warning" :closable="false" show-icon class="mt-3" :title="truncatedNote" />

    <!-- S14.40B：基础数据失败单独提示，不遮挡已成功区域 -->
    <el-alert v-if="loadError" type="error" :closable="false" show-icon class="mt-3" :title="`基础数据加载失败：${loadError}`">
      <template #default><el-button size="small" type="primary" @click="refresh">重试</el-button></template>
    </el-alert>

    <!-- 地块关联索引（低频静态数据）加载失败：明确降级口径，允许手动重试 -->
    <el-alert v-if="!blocked && landIndexError" type="warning" :closable="false" show-icon class="mt-3"
      title="地块关联索引加载失败：作业单将回退显示原始作业地点；面积/边界以轨迹接口自带字段为准，地块名显示为空">
      <template #default><el-button size="small" @click="loadLandIndex">重试</el-button></template>
    </el-alert>

    <!-- S14.53C-6D：农机（无鉴权无数据范围）与有效轨迹（仅 hasPermi、无片区范围）均无法确认 team_leader 归属，
         finance/未识别角色属非财务数据 → 三类角色整页 fail-closed，零请求、不启动轮询 -->
    <el-alert v-if="blocked" type="info" :closable="false" show-icon class="mt-3"
      title="作业轨迹监控暂不可用"
      :description="tlUser
        ? '监控数据接口（农机档案、有效轨迹）后端未提供片区数据范围，无法确认记录归属，不加载全量数据。'
        : '本页属生产业务数据，不属于财务职责范围，当前角色不加载、不展示监控数据。'" />

    <div v-if="!blocked" class="grid cols-4 compact-stats mt-3" v-loading="loading">
      <StatCard label="作业单总数" :value="stats.total" unit="单" icon="Van" :foot="`后端有效轨迹 ${stats.records} 条`" />
      <StatCard label="已核算" :value="stats.archived" unit="单" icon="DataLine" foot="已归档面积的有效轨迹" />
      <StatCard label="待核算" :value="stats.pending" unit="单" icon="VideoPlay" foot="尚无有效面积的作业单" />
      <StatCard label="有效作业面积" :value="stats.effectiveArea" unit="亩" icon="Warning" foot="按有效轨迹面积汇总" />
    </div>

    <div v-if="!blocked" class="monitor-grid mt-3">
      <PanelCard title="地块与归档轨迹" :sub="activeWorkorder ? currentLand : `地块概览 · ${nowText}`">
        <template #extra>
          <span v-if="isDemoOrder" class="tag no-dot gray">模拟轨迹</span>
          <span v-if="showPlan" class="tag green">{{ visibleMapLands.length }} 块 · 计划路线</span>
          <span v-else class="tag green">{{ visibleMapLands.length }} 块 · {{ trackModeLabel }} {{ activeTrack.length }} 点 · {{ segmentCount }} 段</span>
        </template>
        <div v-if="currentAddress" class="map-address">
          <el-icon><Location /></el-icon>
          {{ currentAddress }}
        </div>
        <div v-loading="(!activeWorkorder && mapLoading) || selectedPlotLoading || (!showPlan && playbackState.loading)">
          <!-- S14.61D：地图错误、回放错误各自独立提示，互不遮蔽，地图容器本身始终保留 -->
          <el-alert v-if="!activeWorkorder && mapError" type="error" :closable="false" show-icon class="mb-2" :title="mapError">
            <el-button size="small" @click="loadMapLands">重新加载</el-button>
          </el-alert>
          <el-alert v-if="!showPlan && playbackState.error" type="error" :closable="false" show-icon class="mb-2"
            :title="`轨迹回放加载失败：${playbackState.error}`">
            <el-button size="small" @click="reloadPlayback">重试</el-button>
          </el-alert>
          <FarmMap
            v-if="visibleMapLands.length || mapTrack.length"
            :lands="visibleMapLands"
            :active-track="mapTrack"
            :planned="showPlan"
            :break-before="showPlan ? undefined : breakBefore"
            :selected-land="currentPlot?.id || ''"
            :fit-track="Boolean(activeWorkorder)"
            :fit-key="activeWorkorder?.id || ''"
            :finished="Boolean(activeWorkorder && activeWorkorder.endAt)"
            :play-index="cursor"
            :anomalies="showPlan ? undefined : mapAnomalies"
            :height="560"
            :show-labels="!activeWorkorder"
            :live="nowText"
            @select-machine="selectMachine"
          />
          <el-empty v-else-if="!mapLoading && !mapError && !selectedPlotLoading && !playbackState.loading" description="暂无可展示的地块边界或轨迹" />
        </div>
      </PanelCard>

      <div class="side-stack" v-loading="loading">
        <PanelCard title="作业单轨迹" :sub="`点击切换监控对象 · 共 ${orderRows.length} 单`" tight>
          <div class="m-list">
            <div v-if="!orderRows.length" class="hint" style="padding: 8px">暂无作业单轨迹数据</div>
            <div
              v-for="w in orderRows"
              :key="w.id"
              class="m-row"
              :class="{ active: w.id === selectedOrderId }"
              @click="selectOrder(w)"
            >
              <span class="m-dot" :class="w.effectiveArea !== null ? 'blue' : 'gray'" />
              <div style="min-width: 0">
                <div class="strong mono" style="font-size: 11.5px">{{ w.id }}</div>
                <div class="hint" style="font-size: 10.5px">{{ w.location || '作业地点未填写' }} · {{ w.type || '类型未填' }}</div>
                <div class="hint" style="font-size: 10px">
                  {{ shortTime(w.startAt) }} · {{ w.pointCount }} 点<template v-if="w.effectiveArea !== null"> · {{ w.effectiveArea }} 亩</template>
                </div>
              </div>
              <span v-if="w.effectiveArea === null" class="tag no-dot gray" style="margin-left: auto">待核算</span>
            </div>
          </div>
        </PanelCard>

        <PanelCard title="作业详情" :sub="activeWorkorder ? `作业单 ${activeWorkorder.id}` : '未选择作业单'" tight>
          <div v-if="!activeWorkorder" class="hint" style="padding: 4px 2px; font-size: 11px">
            选择一条作业单即可查看轨迹回放、面积与异常
          </div>
          <template v-else>
            <div class="sel-head">
              <span class="strong mono" style="font-size: 12px">{{ activeWorkorder.phoneNumber || '账号未填' }}</span>
              <span class="hint" style="font-size: 11px">{{ currentLand }}</span>
              <span class="tag no-dot gray" style="margin-left: auto">{{ showPlan ? '计划路线演示' : trackModeLabel }}</span>
            </div>
            <div v-if="showPlan" class="mini-grid">
              <div class="mini-metric">
                <div class="v num">{{ campusPlanDetails.areaMu }} 亩</div>
                <div class="l">任务计划面积</div>
              </div>
              <div class="mini-metric">
                <div class="v num">{{ campusPlanDetails.durationMinutes }} 分钟</div>
                <div class="l">演示作业时长</div>
              </div>
            </div>
            <template v-else>
              <div class="mini-grid">
                <div class="mini-metric"><div class="v num">{{ activeWorkorder.effectiveArea ?? '待核算' }}</div><div class="l">有效面积（亩）</div></div>
                <div class="mini-metric"><div class="v num">{{ activeTrack.length }}</div><div class="l">回放轨迹点</div></div>
                <div class="mini-metric"><div class="v num">{{ workDuration }}</div><div class="l">作业时长</div></div>
                <div class="mini-metric"><div class="v num" style="font-size: 11.5px">{{ orderRange }}</div><div class="l">作业区间</div></div>
              </div>
              <div class="progress-line">
                <span class="hint">轨迹面积 / 地块面积</span>
                <b class="num">{{ areaCompletion === null ? '—' : `${areaCompletion}%` }}</b>
              </div>
              <el-progress :percentage="areaCompletion || 0" :stroke-width="7" :show-text="false" />
            </template>

            <div v-if="!showPlan && playbackState.data" class="hint metrics-line">
              {{ playbackState.data.coordinateSystem || '坐标系未返回' }}
              · 去重 {{ playbackState.data.removedDuplicates }} 点 · 跳过 {{ playbackState.data.skippedInvalid }} 点
              <template v-if="playbackState.data.startTime || playbackState.data.endTime">
                · 回放窗口 {{ displayTime(playbackState.data.startTime) }} ~ {{ displayTime(playbackState.data.endTime) }}
              </template>
            </div>

            <div class="play-bar">
              <el-button
                size="small"
                :type="playing ? 'default' : 'primary'"
                :icon="playing ? VideoPause : VideoPlay"
                :disabled="!mapTrack.length"
                @click="togglePlay"
              >{{ playing ? '暂停' : '回放' }}</el-button>
              <div class="seg">
                <button v-if="hasPlan" :class="{ active: showPlan }" @click="setTrackMode('plan')">计划路线</button>
                <button :class="{ active: !showPlan && trackMode === 'effective' }" :disabled="playbackState.loading"
                  title="查看平台归档的有效定位点" @click="setTrackMode('effective')">有效轨迹</button>
                <button :class="{ active: !showPlan && trackMode === 'original' }" :disabled="playbackState.loading" @click="setTrackMode('original')">原始轨迹</button>
              </div>
              <div class="seg">
                <button v-for="s in [1, 2, 4]" :key="s" :class="{ active: playSpeed === s }" @click="setSpeed(s)">{{ s }}x</button>
              </div>
              <span class="hint" style="margin-left: auto; font-size: 10.5px">{{ showPlan ? '演示进度 ' + formatProgress(planIndex) : pointTime }}</span>
            </div>
            <el-slider v-model="cursor" :max="sliderMax" :disabled="!mapTrack.length" size="small"
              :format-tooltip="showPlan ? formatProgress : undefined" />
            <template v-if="!showPlan">
              <div class="hint" style="font-size: 10.5px">
                轨迹点 {{ activeTrack.length ? playIndex + 1 : 0 }} / {{ activeTrack.length }} · 点位时间 {{ pointTime }}
              </div>
              <div class="hint" style="font-size: 10.5px; padding-top: 4px">
                <template v-if="trackMode === 'original'">
                  原始轨迹 = 终端原始点（Elasticsearch），含地块外行驶点、未按地块边界裁剪，含无效点与重复点。
                </template>
                <template v-else>
                  有效轨迹 = 后端已保存的作业点序列（PostGIS 归档），不代表每个点都参与面积核算，面积以裁剪去重后的核算结果为准。
                </template>
              </div>
              <div v-if="!playbackState.loading && !playbackState.error && !activeTrack.length" class="hint" style="font-size: 11px; color: var(--amber-600)">
                该作业单在此模式下没有可回放的轨迹点{{ playbackState.data ? '（后端已返回，warnings 见下方）' : '' }}
              </div>
              <div v-for="(w, i) in playbackWarnings" :key="`pw-${i}`" class="hint warn-line">• {{ w }}</div>
            </template>
          </template>
        </PanelCard>

        <PanelCard title="异常识别" sub="GET /trajectory/playback/anomalies · 仅当前选中作业单" tight>
          <div v-if="!activeWorkorder" class="hint" style="font-size: 11px">
            未选择作业单，未发起异常识别请求；不对全部作业单批量并发调用。
          </div>
          <div v-else-if="anomaliesState.loading" class="hint" style="font-size: 11px">正在按后端规则识别异常…</div>
          <div v-else-if="anomaliesState.error" class="hint" style="font-size: 11px; color: var(--red-600)">
            异常识别请求失败：{{ anomaliesState.error }}。请求失败不等于无异常，请重试。
            <el-button text size="small" style="padding: 0 4px" @click="reloadAnomalies">重试</el-button>
          </div>
          <template v-else-if="anomaliesState.data">
            <div class="hint" style="font-size: 10.5px; padding-bottom: 4px">
              共 {{ anomaliesState.data.events.length }} 条 · 采样点 {{ anomaliesState.data.pointCount }} 个
              · 来源 {{ anomaliesState.data.source || '—' }}
              · 转场识别{{ anomaliesState.data.transferChecked ? '已执行' : '未执行（地块边界不可用）' }}
            </div>
            <div class="alert-list">
              <div v-for="e in anomalyEvents" :key="e.key" class="alert-row" @click="focusAnomaly(e)">
                <span class="alert-dot amber" />
                <div style="min-width: 0">
                  <div class="strong" style="font-size: 11.5px">{{ e.label }}</div>
                  <div class="hint" style="font-size: 10.5px">
                    {{ displayTime(e.startTime) }}<template v-if="e.endTime && e.endTime !== e.startTime"> → {{ displayTime(e.endTime) }}</template>
                    · 持续 {{ fmtDuration(e.durationSeconds) }}
                    <template v-if="e.displacementMetres !== null"> · 位移 {{ fmtNum(e.displacementMetres) }} m</template>
                    <template v-if="e.inferredSpeedKmh !== null"> · 推断 {{ fmtNum(e.inferredSpeedKmh) }} km/h</template>
                    <template v-if="e.maxDisplacementMetres !== null"> · 最大偏离 {{ fmtNum(e.maxDisplacementMetres) }} m</template>
                  </div>
                </div>
              </div>
            </div>
            <div v-if="!anomalyEvents.length" class="hint" style="font-size: 11px">
              后端按当前规则未识别到异常事件；这不等于证明不存在异常，需结合原始轨迹与地块边界人工复核。
            </div>
            <div v-for="(w, i) in anomalyWarnings" :key="`aw-${i}`" class="hint warn-line">• {{ w }}</div>
            <div v-if="anomaliesState.data.rules" class="hint" style="font-size: 10px; padding-top: 4px">
              规则：间隔 &gt;{{ ruleText.gap }} 秒记轨迹缺口、停留 ≥{{ ruleText.stop }} 秒且半径 ≤{{ ruleText.stopRadius }} m、
              速度 &gt;{{ ruleText.overspeed }} km/h 记推断超速、单腿 ≥{{ ruleText.spikeLeg }} m 且折返 ≤{{ ruleText.spikeReturn }} m 记跳点、
              越界位移 ≥{{ ruleText.transfer }} m 记疑似转场。均为推断结果，不修改轨迹与核算。
            </div>
            <div v-else class="hint" style="font-size: 10px; padding-top: 4px">
              后端未返回判定规则阈值，页面不自行假定口径。
            </div>
          </template>
          <div v-else class="hint" style="font-size: 11px">异常识别尚未执行</div>
          <el-button text size="small" style="padding: 6px 0 0" @click="goWorkorders">查看全部作业单 →</el-button>
        </PanelCard>
      </div>
    </div>

    <!-- 实时作业机手：作业中上报的定位点（非归档），5 秒刷新 -->
    <PanelCard v-if="!blocked" class="mt-3" title="实时作业机手"
      :sub="liveSummary.working ? `作业中 ${liveSummary.working} 单 · 在线 ${liveSummary.online} 人 · ${livePollSec} 秒刷新` : `当前没有作业中的作业单 · ${livePollSec} 秒刷新`">
      <template #extra>
        <span class="tag" :class="liveSummary.online ? 'green' : 'gray'">
          <span class="live-dot" :class="liveSummary.online ? 'on' : 'off'" />
          在线 {{ liveSummary.online }} / 离线 {{ liveSummary.offline }}
        </span>
        <el-button size="small" text :icon="Refresh" :loading="liveLoading" @click="loadLive(true)">刷新</el-button>
      </template>
      <el-alert v-if="liveError" type="error" :closable="false" show-icon class="mb-2"
        :title="`实时监控接口失败：${liveError}`"
        description="上一次成功的数据仍在下方显示，失败不会被当成「无人作业」" />
      <div class="live-body">
        <div class="live-map">
          <el-alert v-if="liveMapError" type="warning" :closable="false" show-icon class="mb-2"
            :title="`真实地图加载失败：${liveMapError}`" />
          <AmapMap
            v-if="liveMarkers.length && !liveMapError"
            :lands="liveLands"
            :machines="liveMarkers"
            :active-track="liveTrackPoints"
            :fit-track="Boolean(liveSelected)"
            :fit-key="liveSelectedId"
            :height="340"
            :show-legend="false"
            @select-machine="(m) => selectLiveRow(liveRows.find((r) => r.trajectoryId === m.id))"
            @error="(e) => (liveMapError = String(e?.message || e || '高德地图初始化失败'))"
          />
          <div v-else class="live-empty">
            <template v-if="!liveRows.length">当前没有作业中的作业单，App 里开工并开始上报定位后，这里会出现机手位置。</template>
            <template v-else>作业中的作业单还没有定位点：App 需要保持「作业中」并允许定位权限。</template>
          </div>
        </div>
        <ul class="live-list">
          <li v-for="row in liveRows" :key="row.trajectoryId"
            :class="['live-row', { active: row.trajectoryId === liveSelectedId }]"
            @click="selectLiveRow(row)">
            <span class="live-dot" :class="row.online ? 'on' : 'off'" />
            <div class="live-main">
              <div class="live-name">
                {{ row.operatorName || row.phoneNumber || '未知机手' }}
                <span class="live-work">{{ workTypeName(row.workType) }}</span>
              </div>
              <div class="live-meta">
                {{ row.plotName || '未绑定地块' }} · {{ row.pointCount }} 点 · {{ liveIdleText(row) }}
              </div>
            </div>
            <span v-if="row.trajectoryId === liveSelectedId && liveEstimateText" class="live-est">
              预估 {{ liveEstimateText }} 亩
            </span>
          </li>
          <li v-if="!liveRows.length" class="live-row muted">暂无作业中的机手</li>
        </ul>
      </div>
    </PanelCard>
  </div>
</template>

<script setup>
import { computed, onActivated, onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Location, Refresh, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import {
  listMachines,
  listLands,
  listLandsForMap,
  getLand,
  listWorkorders,
  listWorkTypes,
  getTrajectoryPlayback,
  getTrajectoryAnomalies,
  getLiveMonitor,
  getLiveTrack
} from '@/services/api'
// S14.53C-6D：三角色数据范围收敛（本轮保留原门禁，不放宽）
import { isAdminUser, isTeamLeader } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import FarmMap from '@/components/FarmMap.vue'
import AmapMap from '@/components/AmapMap.vue'

const router = useRouter()

/* ---------- S14.53C-6D：三角色数据范围收敛 ----------
 * 后端源码核实（只读审计）：
 *  - 农机 POST /agriculturalMachinery/list：注解被注释、Service 无数据范围（BE-11）→ 任何角色全量；
 *  - 有效轨迹 POST /effectiveTrajectory/conditions（作业单数据源）：仅 hasPermi 门禁、无片区范围；
 *  - 轨迹回放 GET /trajectory/playback 与 /trajectory/playback/anomalies：无 @PreAuthorize，
 *    仅按 owner（createdBy 或 phoneNumber 本人）校验，管理员可查任意作业单 → 无片区范围；
 *  - 地块列表（listLands/listLandsForMap）：team_leader 有 deptId 片区过滤，但监控主体依赖
 *    农机+轨迹两路全量数据，单独展示地块无法构成可用且合规的监控视图。
 * → team_leader、finance、未识别角色整页 fail-closed：零请求、不启动 30 秒轮询。
 * 本轮新增的回放/异常调用同样先过 blocked，权限未加载（roles/permissions 为空）即拒绝。
 */
const adminUser = computed(() => isAdminUser())
const tlUser = computed(() => isTeamLeader())
const blocked = computed(() => !adminUser.value)

/* --------------- 轮询常量（S13.13 治理，本轮不改变频率） ---------------
 * 每 30 秒并行拉取农机、作业轨迹两份全量数据；回放/异常结果按 (作业单, 模式) 缓存，
 * 轮询不会重复请求归档轨迹接口。
 */
const POLL_INTERVAL_MS = 30_000
const pollIntervalSec = POLL_INTERVAL_MS / 1000

const loading = ref(false)
const machines = ref([])
// S14.40B：地块拆成两份 —— 地图展示用 Dashboard 共享 200 条；关联索引用于作业单 landName/landArea/landPoints
const lands = ref([])
const mapLands = ref([])
const selectedPlot = ref(null)
const selectedPlotLoading = ref(false)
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

/* ---------- 轨迹回放（GET /trajectory/playback）与异常识别（/trajectory/playback/anomalies） ----------
 * 两者都只对「当前选中的作业单」发一次请求，用 (orderId, mode) 作缓存键：
 *  - mode = effective → 归档有效轨迹（PostGIS），mode = original → 终端原始点（ES）；
 *  - 用 trajectoryId 调用时后端自行取作业单的手机号与起止时间并夹紧，前端不传时间，
 *    避免把 "yyyy-MM-dd HH:mm:ss" 当作 ISO DATE_TIME 提交造成 400；
 *  - 请求失败只记录错误，绝不把失败当成「无轨迹 / 无异常」。
 */
const playbackState = ref({ loading: false, error: '', data: null, orderId: '', mode: '' })
const anomaliesState = ref({ loading: false, error: '', data: null, orderId: '', mode: '' })
const playbackCache = new Map()
const anomalyCache = new Map()
let playbackRequest = 0
let anomalyRequest = 0

let tickTimer = null
let playTimer = null
let requestPending = false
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
  ? '页面隐藏或组件未激活时自动暂停刷新，恢复可见后继续'
  : `每 ${pollIntervalSec} 秒重新拉取一次归档数据（当前还有 ${Math.max(0, Math.ceil(nextRefreshSec.value))} 秒）`)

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
  stopLivePolling()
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
/** 只显示「月-日 时:分」，用于作业区间等紧凑位置；缺值返回 — */
function shortTime(value) {
  if (!value) return '—'
  const text = String(value).replace('T', ' ')
  return text.length >= 16 ? text.slice(5, 16) : text
}
function fmtNum(value) {
  const n = Number(value)
  return Number.isFinite(n) ? n.toFixed(1) : '—'
}
function fmtDuration(seconds) {
  const s = Number(seconds)
  if (!Number.isFinite(s) || s < 0) return '—'
  if (s < 60) return `${Math.round(s)} 秒`
  const m = Math.floor(s / 60)
  const rest = Math.round(s - m * 60)
  return rest ? `${m} 分 ${rest} 秒` : `${m} 分`
}

/* ---------- 实时作业机手（GET /trajectory/live/monitor，5 秒轮询）----------
 * 数据源：作业中（status=0 且未归档）作业单在 effective_point_buffer 的暂存点，
 *   由 App 手机端在作业中每 5 秒上报（POST /trajectory/live/report）；
 * online = 距最近一次上报 ≤ onlineWindowSeconds（后端下发，当前 20 秒）。
 * 与归档回放完全独立：归档 30 秒刷新，这里 5 秒刷新，任一失败不互相影响；
 * 请求失败时保留上一次成功的数据并单独提示，绝不把失败渲染成「无人作业」。
 */
const LIVE_POLL_MS = 5000
const livePollSec = LIVE_POLL_MS / 1000
const liveRows = ref([])
const liveSummary = ref({ working: 0, online: 0, offline: 0, withPoint: 0, windowSeconds: 20, now: '' })
const liveLoading = ref(false)
const liveError = ref('')
const liveMapError = ref('')
const liveSelectedId = ref('')
const liveTrackPoints = ref([])
const liveTrackInfo = ref(null)
const workTypeNames = ref(new Map())
let liveTimer = null
let liveRequest = 0
let liveTrackRequest = 0

const liveSelected = computed(() => liveRows.value.find((r) => r.trajectoryId === liveSelectedId.value) || null)
const liveMarkers = computed(() => liveRows.value
  .filter((r) => Array.isArray(r.lnglat))
  .map((r) => ({
    id: r.trajectoryId,
    name: r.operatorName || r.phoneNumber || r.trajectoryId,
    lnglat: r.lnglat,
    hasOnlineStatus: true,
    online: r.online,
    workStatus: r.online ? '作业中' : '已离线'
  })))
const liveLands = computed(() => {
  const ids = new Set(liveRows.value.map((r) => String(r.plotId)))
  return mapLands.value.filter((l) => ids.has(String(l.id)))
})
const liveEstimateText = computed(() => {
  // 没有点时不给「预估 0.00 亩」，避免把「还没上报」误读成「核算为 0」
  const info = liveTrackInfo.value
  if (!info || !info.pointCount) return ''
  const v = info.estimateAreaMu
  return Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v).toFixed(2) : ''
})
function liveIdleText(row) {
  // 空闲秒数以后端 idleSeconds 为准（与 online 判定同一口径），不在前端二次推算时钟
  if (row.idleSeconds === null || row.idleSeconds === undefined) return '尚未上报定位'
  const sec = Math.max(0, Math.round(Number(row.idleSeconds)))
  return sec < 60 ? `约 ${sec} 秒前上报` : `约 ${Math.round(sec / 60)} 分钟前上报`
}
function workTypeName(code) {
  if (!code) return '作业类型未填'
  return workTypeNames.value.get(String(code)) || `作业类型 ${code}`
}
async function loadWorkTypeNames() {
  if (workTypeNames.value.size) return
  try {
    const list = await listWorkTypes()
    workTypeNames.value = new Map((list || []).map((w) => [String(w.id), w.name]))
  } catch (e) {
    // 字典失败只影响文案，保留原始编码兜底，不影响实时数据
  }
}
async function loadLive(showTip = false) {
  if (blocked.value) return
  const token = ++liveRequest
  liveLoading.value = true
  liveError.value = ''
  try {
    const data = await getLiveMonitor()
    if (token !== liveRequest) return
    liveRows.value = data.rows
    liveSummary.value = data.summary
    if (!data.rows.some((r) => r.trajectoryId === liveSelectedId.value)) {
      const first = data.rows.find((r) => r.online && Array.isArray(r.lnglat)) || data.rows[0]
      liveSelectedId.value = first?.trajectoryId || ''
    }
    if (liveSelectedId.value) loadLiveTrack(liveSelectedId.value)
    else {
      liveTrackPoints.value = []
      liveTrackInfo.value = null
    }
    if (showTip) ElMessage.success('实时状态已刷新')
  } catch (e) {
    if (token !== liveRequest) return
    liveError.value = reqErrorText(e)
    if (showTip) ElMessage.error('实时监控刷新失败：' + reqErrorText(e))
  } finally {
    if (token === liveRequest) liveLoading.value = false
  }
}
async function loadLiveTrack(id) {
  const token = ++liveTrackRequest
  try {
    const data = await getLiveTrack(id)
    if (token !== liveTrackRequest || liveSelectedId.value !== id) return
    liveTrackPoints.value = data.points
    liveTrackInfo.value = data
  } catch (e) {
    if (token !== liveTrackRequest) return
    liveTrackPoints.value = []
    liveTrackInfo.value = null
  }
}
function selectLiveRow(row) {
  if (!row?.trajectoryId) return
  liveSelectedId.value = row.trajectoryId
  loadLiveTrack(row.trajectoryId)
}
function startLivePolling() {
  if (blocked.value) return
  if (liveTimer) return
  liveTimer = setInterval(() => {
    if (document.visibilityState !== 'visible') return
    loadLive()
  }, LIVE_POLL_MS)
}
function stopLivePolling() {
  if (liveTimer) { clearInterval(liveTimer); liveTimer = null }
}

/* ---------- 农机 ↔ 轨迹账号关联（S14.44C / S14.61B） ----------
 * 后端事实：
 *  - 轨迹表 trajectory_info.phone_number 就是 App 登录账号 user_name；
 *  - 农机侧唯一可靠关联键是 AgriculturalMachineryVO.createBy（后端由 userId 转成的 user_name）；
 *  - AgriculturalMachineryVO.phoneNumber 是「联系方式」自填字段，与轨迹账号无关，禁止用于匹配；
 *  - Trajectory 没有 machineId 字段（workorderFromBackend 的 machineId 恒为空），不能据此关联。
 * → 只按 createBy === phoneNumber 精确匹配；匹配不到即「未关联」，不猜位置、不猜机手。
 */
function machineAccount(machine) {
  return String(machine?.raw?.createBy ?? '').trim()
}
function orderAccount(order) {
  return String(order?.phoneNumber ?? '').trim()
}
function latestTimeOf(order) {
  const times = (order?.trackTimes || []).filter(Boolean)
  return timeValue(times[times.length - 1] || order?.endAt || order?.startAt)
}

const monitoredMachines = computed(() => {
  const byAccount = new Map()
  for (const order of workorders.value) {
    const account = orderAccount(order)
    if (!account) continue
    if (!byAccount.has(account)) byAccount.set(account, [])
    byAccount.get(account).push(order)
  }
  const rows = machines.value.map((machine) => {
    const account = machineAccount(machine)
    const orders = account ? [...(byAccount.get(account) || [])].sort((a, b) => latestTimeOf(b) - latestTimeOf(a)) : []
    const latest = orders[0] || null
    return {
      ...machine,
      account,
      orderCount: orders.length,
      latestOrder: latest,
      lastActive: latest ? ((latest.trackTimes || []).filter(Boolean).pop() || latest.endAt || latest.startAt || '') : '',
      // 后端不提供农机定位：位置恒为空，绝不把归档点或档案地址当作当前位置
      pos: null,
      lnglat: null
    }
  })
  // 已关联优先、最近归档优先；仅影响列表顺序，不改变任何业务值
  return rows.sort((a, b) => (b.orderCount - a.orderCount) || (timeValue(b.lastActive) - timeValue(a.lastActive)))
})
const selected = computed(() => monitoredMachines.value.find((m) => m.id === selectedId.value) || null)
// 监控对象以「作业单」为准：农机档案与机手账号在当前数据里没有可靠关联键（createBy 全为空），
// 用农机当入口会导致「已关联 0 台、什么也点不了」，所以右侧列表直接列作业单。
const orderRows = computed(() => [...workorders.value].sort((a, b) => timeValue(b.startAt) - timeValue(a.startAt)))
const activeWorkorder = computed(() => {
  if (!selectedOrderId.value) return null
  return workorders.value.find((w) => w.id === selectedOrderId.value) || null
})
// 本地计划路线只用于地图演示，归档点、定位时间和异常索引独立维护。
// 面积取 WO-20261230-B92D1D 关联农活的计划值快照，时长为本地演示设定。
const campusPlanDetails = { areaMu: 100, durationMinutes: 10 }
const campusPlan = [
  [114.513004, 37.997064],
  [114.516576, 37.997064],
  [114.516576, 37.996166],
  [114.513004, 37.996166],
  [114.513004, 37.997064]
]
const hasPlan = computed(() => import.meta.env.DEV &&
  activeWorkorder.value?.id === 'WO-20261230-B92D1D' &&
  String(activeWorkorder.value.landId) === '2137744603845054465')
const previewPlan = ref(true)
const showPlan = computed(() => hasPlan.value && previewPlan.value)
const planIndex = ref(0)

// 给地图播放头按边长插值，保留每个拐角。动画帧仅用于显示，不带定位时间。
const planFrames = computed(() => {
  const frames = [campusPlan[0]]
  const longitudeScale = Math.cos(campusPlan[0][1] * Math.PI / 180)
  for (let i = 1; i < campusPlan.length; i++) {
    const [lng, lat] = campusPlan[i - 1]
    const dx = campusPlan[i][0] - lng
    const dy = campusPlan[i][1] - lat
    const lengthMetres = Math.hypot(dx * longitudeScale, dy) * 111320
    const steps = Math.ceil(lengthMetres / 4)
    for (let step = 1; step <= steps; step++) {
      frames.push([lng + dx * step / steps, lat + dy * step / steps])
    }
  }
  return frames
})

function selectOrder(w) {
  if (!w?.id) return
  stopPlay()
  planIndex.value = 0
  previewPlan.value = true
  selectedOrderId.value = w.id
}
const currentPlot = computed(() => {
  const id = String(activeWorkorder.value?.landId || '')
  return selectedPlot.value?.id === id ? selectedPlot.value : landIndexById.value.get(id)
})
const visibleMapLands = computed(() => {
  if (!activeWorkorder.value) return mapLands.value
  return hasRenderableBoundary(currentPlot.value) ? [currentPlot.value] : []
})
const isDemoOrder = computed(() => activeWorkorder.value?.id?.startsWith('DEMO-TRAJ-') || currentPlot.value?.demo)

/* ---------- 分段展开：后端 segments → 一维点序列 + 断点下标 ----------
 * FarmMap/AmapMap 用 breakBefore 表示「第 i 个点起开新段，不与 i-1 相连」，
 * 这样既保留原始点下标（异常点、播放头都按它取），又不会跨断点画假连线。
 */
const playbackView = computed(() => {
  const tracks = playbackState.value.data?.tracks || []
  const track = []
  const trackTimes = []
  const breakBefore = []
  let segmentCount = 0
  for (const t of tracks) {
    for (const seg of t?.segments || []) {
      const points = Array.isArray(seg) ? seg : []
      if (!points.length) continue
      segmentCount += 1
      if (track.length) breakBefore.push(track.length)
      for (const p of points) {
        // 原样保留每段长度，不在这里过滤点，保证下标与后端 segmentIndex/pointIndex 一致
        track.push([Number(p?.lng), Number(p?.lat)])
        trackTimes.push(p?.time || '')
      }
    }
  }
  return { track, trackTimes, breakBefore, segmentCount }
})
const activeTrack = computed(() => playbackView.value.track)
const activeTrackTimes = computed(() => playbackView.value.trackTimes)
const breakBefore = computed(() => playbackView.value.breakBefore)
const segmentCount = computed(() => playbackView.value.segmentCount)
const trackModeLabel = computed(() => (trackMode.value === 'original' ? '原始轨迹' : '有效轨迹'))
const playbackWarnings = computed(() => playbackState.value.data?.warnings || [])
const anomalyWarnings = computed(() => (anomaliesState.value.data?.warnings || []).slice())

const mapTrack = computed(() => showPlan.value ? planFrames.value : activeTrack.value)
const sliderMax = computed(() => Math.max(0, mapTrack.value.length - 1))
const cursor = computed({
  get: () => showPlan.value ? planIndex.value : playIndex.value,
  set(index) {
    if (showPlan.value) planIndex.value = index
    else playIndex.value = index
  }
})
const formatProgress = index => Math.round(100 * index / (planFrames.value.length - 1)) + '%'
const areaCompletion = computed(() => {
  const wo = activeWorkorder.value
  if (!wo || wo.effectiveArea === null) return null
  const landArea = Number(currentPlot.value?.area ?? wo.landArea)
  const effectiveArea = Number(wo.effectiveArea)
  if (!Number.isFinite(landArea) || landArea <= 0 || !Number.isFinite(effectiveArea)) return null
  return Math.min(100, Math.max(0, Math.round((effectiveArea / landArea) * 100)))
})
const currentLand = computed(() => currentPlot.value?.name || activeWorkorder.value?.landName || activeWorkorder.value?.location
  || selected.value?.landName || selected.value?.location || '暂无作业地点')
const currentAddress = computed(() => currentPlot.value?.raw?.address || activeWorkorder.value?.location || '')
const workDuration = computed(() => {
  const duration = activeWorkorder.value?.duration
  if (duration == null || !Number.isFinite(Number(duration)) || Number(duration) < 0) return '—'
  const minutes = Math.round(Number(duration))
  if (minutes < 60) return `${minutes} 分钟`
  const hours = Math.floor(minutes / 60)
  return minutes % 60 ? `${hours} 小时 ${minutes % 60} 分钟` : `${hours} 小时`
})
const orderRange = computed(() => {
  const wo = activeWorkorder.value
  if (!wo) return '—'
  if (!wo.startAt && !wo.endAt) return '—'
  return `${shortTime(wo.startAt)} → ${shortTime(wo.endAt)}`
})
const pointTime = computed(() => displayTime(activeTrackTimes.value[playIndex.value]))

const stats = computed(() => {
  const list = workorders.value
  const archived = list.filter((w) => w.effectiveArea !== null && w.effectiveArea !== undefined).length
  return {
    total: list.length,
    archived,
    pending: Math.max(0, list.length - archived),
    records: list.length,
    effectiveArea: +list.reduce((s, w) => s + (Number(w.effectiveArea) || 0), 0).toFixed(1)
  }
})
// 异常统计口径：只统计当前选中作业单的一次识别结果，三态区分加载中 / 失败 / 已返回
const anomalyStat = computed(() => {
  if (!activeWorkorder.value) return { text: '—', unit: '' }
  if (anomaliesState.value.loading) return { text: '…', unit: '' }
  if (anomaliesState.value.error || !anomaliesState.value.data) return { text: '—', unit: '' }
  return { text: anomaliesState.value.data.events.length, unit: '条' }
})
const anomalyEvents = computed(() => anomaliesState.value.data?.events || [])
// 规则阈值由后端返回（Analysis.rules），缺失时显示占位符，不在前端写死口径
const ruleText = computed(() => {
  const r = anomaliesState.value.data?.rules || {}
  const show = (v, suffix = '') => (Number.isFinite(Number(v)) ? `${Number(v)}${suffix}` : '—')
  return {
    gap: show(r.gapSeconds),
    stop: show(r.stopSeconds),
    stopRadius: show(r.stopRadiusMetres),
    overspeed: show(r.overspeedKmh),
    spikeLeg: show(r.spikeLegMinMetres),
    spikeReturn: show(r.spikeReturnRadiusMetres),
    transfer: show(r.transferMetres)
  }
})

/* ---------- 异常点 → 回放轨迹下标 ----------
 * 后端 Event 给的是 (segmentIndex, pointIndex)，指向本次同参数回放的 segments；
 * 这里按展开后的段偏移换算成一维下标，缺字段/越界一律返回 -1，不做猜测定位。
 */
const segmentOffsets = computed(() => {
  const offsets = []
  let acc = 0
  for (const t of playbackState.value.data?.tracks || []) {
    for (const seg of t?.segments || []) {
      offsets.push(acc)
      acc += Array.isArray(seg) ? seg.length : 0
    }
  }
  return offsets
})
function anomalyFlatIndex(event) {
  const useSpike = Number.isInteger(event.spikePointIndex)
  const segIndex = useSpike ? event.spikeSegmentIndex : event.startSegmentIndex
  const pointIndex = useSpike ? event.spikePointIndex : event.startPointIndex
  if (!Number.isInteger(segIndex) || !Number.isInteger(pointIndex)) return -1
  const base = segmentOffsets.value[segIndex]
  if (!Number.isFinite(base)) return -1
  const index = base + pointIndex
  return index >= 0 && index < activeTrack.value.length ? index : -1
}
const SHORT_KIND = {
  GAP: '缺口',
  ARCHIVE_GAP: '归档断点',
  STOP: '停留',
  OVERSPEED: '超速',
  GPS_SPIKE: '跳点',
  TRANSFER_CANDIDATE: '转场'
}
const MAP_ANOMALY_LIMIT = 200
const mapAnomalies = computed(() => {
  const state = anomaliesState.value
  if (!state.data) return []
  // 只有异常结果与当前回放（作业单 + 模式）一致时，下标才有意义
  if (state.orderId !== activeWorkorder.value?.id || state.mode !== trackMode.value) return []
  const seen = new Set()
  const out = []
  for (const event of state.data.events) {
    if (out.length >= MAP_ANOMALY_LIMIT) break
    const index = anomalyFlatIndex(event)
    if (index < 0 || seen.has(index)) continue
    seen.add(index)
    out.push({ point: index, type: SHORT_KIND[event.kind] || event.kind || '异常' })
  }
  return out
})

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
  if (blocked.value) return // S14.53C-6D：非管理员零请求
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
  if (blocked.value) return // S14.53C-6D：非管理员零请求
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

/* ---------- 回放：只查当前作业单，结果按 (作业单, 模式) 缓存 ---------- */
function applyPlayIndex() {
  const max = Math.max(0, playbackView.value.track.length - 1)
  playIndex.value = trackMode.value === 'original' ? 0 : max
}

async function loadPlayback(force = false) {
  if (blocked.value) return // 权限未就绪/非管理员：零请求
  const order = activeWorkorder.value
  const mode = trackMode.value
  const token = ++playbackRequest
  stopPlay()
  if (!order?.id) {
    playbackState.value = { loading: false, error: '', data: null, orderId: '', mode }
    playIndex.value = 0
    return
  }
  const key = `${order.id}:${mode}`
  if (!force) {
    const cached = playbackCache.get(key)
    if (cached) {
      playbackState.value = { loading: false, error: '', data: cached, orderId: order.id, mode }
      applyPlayIndex()
      return
    }
  }
  playbackState.value = { loading: true, error: '', data: null, orderId: order.id, mode }
  try {
    // 只传 trajectoryId + type：时间窗由后端按作业单夹紧，避免时间格式不匹配与越界查询
    const data = await getTrajectoryPlayback({
      type: mode === 'original' ? 'ORIGINAL' : 'EFFECTIVE',
      trajectoryId: order.id
    })
    if (token !== playbackRequest) return
    playbackCache.set(key, data)
    playbackState.value = { loading: false, error: '', data, orderId: order.id, mode }
    applyPlayIndex()
  } catch (e) {
    if (token !== playbackRequest) return
    playbackState.value = { loading: false, error: reqErrorText(e), data: null, orderId: order.id, mode }
    playIndex.value = 0
  }
}

/* ---------- 异常识别：同样只查当前作业单一次 ---------- */
async function loadAnomalies(force = false) {
  if (blocked.value) return
  const order = activeWorkorder.value
  const mode = trackMode.value
  const token = ++anomalyRequest
  if (!order?.id) {
    anomaliesState.value = { loading: false, error: '', data: null, orderId: '', mode }
    return
  }
  const key = `${order.id}:${mode}`
  if (!force) {
    const cached = anomalyCache.get(key)
    if (cached) {
      anomaliesState.value = { loading: false, error: '', data: cached, orderId: order.id, mode }
      return
    }
  }
  anomaliesState.value = { loading: true, error: '', data: null, orderId: order.id, mode }
  try {
    const data = await getTrajectoryAnomalies({
      type: mode === 'original' ? 'ORIGINAL' : 'EFFECTIVE',
      trajectoryId: order.id
    })
    if (token !== anomalyRequest) return
    anomalyCache.set(key, data)
    anomaliesState.value = { loading: false, error: '', data, orderId: order.id, mode }
  } catch (e) {
    if (token !== anomalyRequest) return
    anomaliesState.value = { loading: false, error: reqErrorText(e), data: null, orderId: order.id, mode }
  }
}

function reloadPlayback() {
  loadPlayback(true)
}
function reloadAnomalies() {
  loadAnomalies(true)
}

async function load(showTip = false, silent = false) {
  if (blocked.value) return // S14.53C-6D：非管理员零请求（含 30 秒轮询与手动刷新）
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
      if (!selectedOrderId.value) {
        // 默认落在最近开工的一单，避免首屏空态
        selectedOrderId.value = (orderRows.value[0] || {}).id || ''
      }
    }
    nowText.value = errors.length ? (ms || ws ? '部分刷新失败' : '刷新失败') : `${fmtTime(new Date())} 更新`
    if (showTip) {
      if (errors.length) ElMessage.error('监控基础数据刷新失败：' + errors.join('；'))
      else ElMessage.success('监控基础数据已刷新')
    }
  } finally {
    requestPending = false
    if (!silent) loading.value = false
    // 本次拉取结束（无论成败），从现在起算下一次自动刷新
    if (tickTimer) nextRefreshTarget = Date.now() + POLL_INTERVAL_MS
  }
}

function openPhoneWalk() {
  // 独立页（非后台布局）：手机浏览器打开后用真实 GPS 上报，监控页实时显示
  const url = `${window.location.origin}${window.location.pathname}#/monitor/walk`
  window.open(url, '_blank')
}

async function refresh() {
  if (blocked.value) return // S14.53C-6D：非管理员零请求
  // 手动刷新后也重置下一次自动刷新的起点
  if (tickTimer) nextRefreshTarget = Date.now() + POLL_INTERVAL_MS
  // 手动刷新视为「要求最新归档数据」：清空回放/异常缓存后重新拉取当前作业单
  playbackCache.clear()
  anomalyCache.clear()
  await load(true)
  await Promise.allSettled([loadLive(), loadPlayback(true), loadAnomalies(true)])
  // 静态低频数据仅在失败/未加载时随手动刷新重试，成功则不重复请求
  if (mapError.value) loadMapLands()
  if (landIndexError.value || !landIndexLoaded) loadLandIndex()
}

function setTrackMode(mode) {
  if (mode === (showPlan.value ? 'plan' : trackMode.value)) return
  stopPlay()
  previewPlan.value = mode === 'plan'
  if (!previewPlan.value) trackMode.value = mode
}

function selectMachine(m) {
  // 地图上的农机标记：农机档案与作业单没有可靠关联键，这里只做提示，不切换数据源
  if (!m) return
  ElMessage.info('农机档案暂未与机手账号关联，请在「作业单轨迹」里选作业单')
}

function stopPlay() {
  playing.value = false
  if (playTimer) {
    clearInterval(playTimer)
    playTimer = null
  }
}

function startPlay() {
  if (!mapTrack.value.length) {
    ElMessage.warning('当前作业单暂无归档轨迹点')
    return
  }
  if (cursor.value >= sliderMax.value) cursor.value = 0
  playing.value = true
  const frameMs = (showPlan.value ? 80 : 560) / playSpeed.value
  let lastFrame = performance.now()
  playTimer = setInterval(() => {
    // 地图渲染延迟时按经过时间推进演示，归档回放仍逐点播放。
    const steps = showPlan.value ? Math.floor((performance.now() - lastFrame) / frameMs) : 1
    if (steps < 1) return
    lastFrame += steps * frameMs
    cursor.value = Math.min(cursor.value + steps, sliderMax.value)
    if (cursor.value >= sliderMax.value) stopPlay()
  }, frameMs)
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

function focusAnomaly(event) {
  const index = anomalyFlatIndex(event)
  if (index < 0) {
    ElMessage.info('该异常点无法在当前回放轨迹中定位（后端未返回点下标或已超出范围）')
    return
  }
  stopPlay()
  previewPlan.value = false
  playIndex.value = index
}

function goWorkorders() {
  ElMessage.info('正在打开作业单详情')
  router.push('/workorders')
}

// 作业单或轨迹模式变化 → 重新拉取回放与异常（未变化则命中缓存，不重复请求）
watch([() => activeWorkorder.value?.id, trackMode], () => {
  stopPlay()
  loadPlayback()
  loadAnomalies()
})
// 轨迹长度变化（含首次加载）时把播放头夹到合法范围，避免 slider 越界
watch(() => activeTrack.value.length, (length) => {
  playIndex.value = Math.min(playIndex.value, Math.max(0, length - 1))
})

watch([blocked, () => activeWorkorder.value?.landId], async ([denied, id], previous, onCleanup) => {
  selectedPlot.value = null
  selectedPlotLoading.value = !denied && Boolean(id)
  if (!selectedPlotLoading.value) return
  let active = true
  onCleanup(() => { active = false })
  try {
    const plot = await getLand(id)
    if (active) selectedPlot.value = plot
  } catch (error) {
    if (active) console.warn('作业地块详情加载失败：', reqErrorText(error))
  } finally {
    if (active) selectedPlotLoading.value = false
  }
})

function startRealtime() {
  if (blocked.value) return // S14.53C-6D：非管理员不启动轮询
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
  // 实时机手列表随同一生命周期起停（页面隐藏/失活时自动停止）
  startLivePolling()
}

onMounted(() => {
  document.addEventListener('visibilitychange', onVisibilityChange)
  if (blocked.value) return // S14.53C-6D：非管理员不加载、不轮询
  // S14.40B：三路数据独立加载——基础（农机+轨迹）、地图 200 条、地块关联索引互不阻塞
  load()
  loadMapLands()
  loadLandIndex()
  // 实时监控（作业中机手位置）：首屏立刻拉一次，之后 5 秒轮询
  loadLive()
  loadWorkTypeNames()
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
  if (blocked.value) return // S14.53C-6D：非管理员零请求
  if (document.visibilityState === 'visible') {
    load(false, true)
    loadLive()
    startRealtime()
  }
})
onUnmounted(() => {
  document.removeEventListener('visibilitychange', onVisibilityChange)
  clearRealtime()
  stopPlay()
  mapRequest++
  playbackRequest++
  anomalyRequest++
  liveRequest++
  liveTrackRequest++
  mountedLoaded = false
})
</script>

<style scoped>
/* 实时作业机手：左地图 + 右列表 */
.live-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 12px;
}
@media (max-width: 1180px) {
  .live-body { grid-template-columns: 1fr; }
}
.live-map {
  min-height: 340px;
  border-radius: 10px;
  overflow: hidden;
  background: var(--surface-2);
}
.live-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 340px;
  padding: 0 24px;
  text-align: center;
  color: var(--text-2);
  font-size: 13px;
  line-height: 1.7;
}
.live-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 340px;
  overflow: auto;
}
.live-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--surface);
  cursor: pointer;
  transition: border-color .15s, background .15s;
}
.live-row:hover { border-color: var(--primary); }
.live-row.active { border-color: var(--primary); background: var(--surface-2); }
.live-row.muted { color: var(--text-2); font-size: 12px; cursor: default; }
.live-main { flex: 1; min-width: 0; }
.live-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-1);
}
.live-work { font-size: 11px; font-weight: 400; color: var(--text-2); }
.live-meta {
  margin-top: 3px;
  font-size: 12px;
  color: var(--text-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.live-est { font-size: 12px; color: var(--primary); white-space: nowrap; }
.live-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
  background: #9aa4a0;
}
.live-dot.on { background: #17a673; box-shadow: 0 0 0 3px rgba(23, 166, 115, .18); }
.live-dot.off { background: #b3bcb8; }

.map-address {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  color: var(--text-2);
  font-size: 12px;
}
.sync-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  padding: 0 10px;
  border-radius: 7px;
  background: var(--surface-2);
  border: 1px solid var(--border);
  color: var(--text-2);
  font-size: 11.5px;
  font-weight: 600;
}
/* 静态圆点：表示「已同步的归档数据」，不使用在线脉冲动画 */
.sync-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #a8b4ae;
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
/* 窄屏（侧栏 240px + 右侧面板 360px 之后地图列会被压到 250px）改为上下堆叠，避免标题竖排、地图过窄 */
@media (max-width: 1360px) {
  .monitor-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .side-stack {
    max-height: none;
  }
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
.metrics-line {
  font-size: 10.5px;
  padding-top: 6px;
}
.play-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}
.warn-line {
  font-size: 10.5px;
  padding-top: 3px;
  color: var(--text-2);
}
.alert-title {
  font-size: 11px;
  font-weight: 650;
  color: var(--text-2);
  padding: 2px 0 4px;
}
.alert-list {
  max-height: 210px;
  overflow-y: auto;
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
