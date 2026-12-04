<template>
  <div class="page" v-loading="loading">
    <PageHeader title="轨迹与面积核算" code="MP-03" group="业务管理" desc="轨迹裁剪 · 有效面积 · 异常可追溯：基于 GPS 轨迹、地块边界与核算规则生成作业单，异常点位可定位回放并提交人工复核。">
      <template #actions>
        <el-button :icon="Download" @click="exportCsv">导出核算清单</el-button>
        <el-button type="primary" :icon="MagicStick" @click="openAiReview">异常研判</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="loadError" :type="alertType" :closable="false" show-icon class="mt-3" :title="loadError.message">
      <template #default><el-button size="small" type="primary" @click="reload">重试</el-button></template>
    </el-alert>
    <el-alert v-if="!loadError && reviewError" type="warning" :closable="false" show-icon class="mt-3"
      title="复核申请加载失败，待复核与复核覆盖率暂不可用" :description="reviewError.message" />
    <el-alert v-if="!loadError && trajectoryTruncated" type="warning" :closable="false" show-icon class="mt-3"
      title="有效轨迹未完整加载，以下统计仅基于已加载部分"
      :description="`后端总数 ${trajectoryTotal} 条，已加载 ${allRows.length} 条`" />

    <div class="grid cols-4">
      <StatCard label="有效轨迹总数" :value="loadError ? '—' : stats.total" unit="条" icon="Tickets" foot="来自有效轨迹接口，非作业单" />
      <StatCard label="未终审轨迹" :value="loadError || reviewError ? '—' : stats.pending" unit="单" icon="DataLine" tone="amber" foot="无终审结果的有效轨迹数" />
      <StatCard label="待队长初核" :value="loadError || reviewError ? '—' : stats.review" unit="单" icon="View" tone="blue" foot="含待初核与已通过初核的复核申请" />
      <StatCard label="已驳回复核" :value="loadError || reviewError ? '—' : stats.abnormal" unit="单" icon="Warning" tone="red" foot="含初核驳回与终审驳回" />
    </div>

    <div class="card compact-stats mt-3">
      <div class="cs-item"><span class="l">有效面积合计</span><b class="num">{{ loadError ? '—' : stats.effective }} <small>亩</small></b></div>
      <div class="cs-item"><span class="l">作业时长合计</span><b class="num">{{ loadError ? '—' : formatTotalDuration }} <small>h</small></b></div>
      <div class="cs-item"><span class="l">复核覆盖率</span><b class="num">{{ loadError || reviewError ? '—' : reviewCoverage }}</b></div>
    </div>

    <div class="filter-bar mt-3">
      <el-select v-model="statusFilter" size="small" style="width: 122px">
        <el-option v-for="s in statusOptions" :key="s" :label="s === '全部' ? '全部状态' : s" :value="s" />
      </el-select>
      <el-tooltip content="后端工单无片区字段，也未提供按片区过滤的查询接口，暂不支持" placement="bottom">
        <el-input :model-value="districtHint" size="small" disabled style="width: 122px" />
      </el-tooltip>
      <el-input v-model="keyword" size="small" clearable placeholder="作业单号 / 作业地点" style="width: 208px"><template #prefix><el-icon><Search /></el-icon></template></el-input>
      <span class="filter-hint grow">共 {{ filtered.length }} 单 · 已驳回复核 {{ filtered.filter((w) => reviewFor(w.id)?.status === 2 || reviewFor(w.id)?.status === 4).length }} 单 · 面积来自后端有效轨迹</span>
    </div>

    <PanelCard title="作业单核算列表" sub="差异率 =（GPS 面积 − 有效面积）/ GPS 面积 · 点击单号查看轨迹回放">
      <template #extra><span class="tag no-dot gray">按记录创建时间倒序</span></template>
      <div v-if="loadError" class="list-state">
        <el-empty :description="loadError.message">
          <el-button type="primary" @click="reload">重新加载</el-button>
        </el-empty>
      </div>
      <el-table v-show="!loadError" :data="paged" size="small" row-key="id" style="width: 100%" :row-class-name="rowClassName" empty-text="暂无有效轨迹数据">
        <el-table-column label="作业单号" width="138"><template #default="{ row }"><span class="table-link mono" style="font-size: 10.5px" @click="openDetail(row)">{{ row.id }}</span></template></el-table-column>
        <el-table-column label="作业地点" min-width="112"><template #default="{ row }"><div class="cell-main">{{ row.location || '未填写' }}</div><div class="cell-sub">{{ row.crop || '作物未填写' }}</div></template></el-table-column>
        <el-table-column label="类型" width="58"><template #default="{ row }">{{ row.type }}</template></el-table-column>
        <el-table-column label="开始时间" width="118"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.startAt }}</span></template></el-table-column>
        <el-table-column label="时长" width="70" align="right"><template #default="{ row }"><span class="num">{{ durationText(row) }}</span></template></el-table-column>
        <el-table-column label="GPS 面积" width="80" align="right"><template #default="{ row }"><span class="num">{{ fmtArea(row.gpsArea) }}</span></template></el-table-column>
        <el-table-column label="有效面积" width="82" align="right"><template #default="{ row }"><span class="num strong">{{ fmtArea(row.effectiveArea) }}</span></template></el-table-column>
        <el-table-column label="差异率" width="78" align="right"><template #default="{ row }"><span class="num strong">{{ fmtDiffRate(row.diffRate) }}</span></template></el-table-column>
        <el-table-column label="异常" width="60" align="center"><template #default="{ row }"><span v-if="(row.anomalies || []).length" class="abn-chip"><el-icon :size="11"><Warning /></el-icon>{{ row.anomalies.length }}</span><span v-else class="hint">—</span></template></el-table-column>
        <el-table-column label="状态" width="76"><template #default="{ row }"><StatusTag :status="webStatus(row)" /></template></el-table-column>
        <el-table-column label="操作" width="104" align="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="op-btn" @click="openDetail(row)">详情</el-button>
            <el-button link size="small" class="op-btn" :disabled="!['待核算', '待初核', '初核通过', '初核驳回'].includes(webStatus(row))" @click="openDetail(row, 'calc')">复核</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-show="!loadError" v-model:current-page="page" :page-size="pageSize" :total="filtered.length" layout="total, prev, pager, next" background />
    </PanelCard>

    <el-drawer v-model="detailVisible" title="作业单详情" size="76%">
      <div v-if="detail" class="wo-detail">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title mono">{{ detail.id }}</div>
            <div class="detail-sub">{{ detail.location || '作业地点未填写' }} · {{ detail.type }} · {{ detail.startAt }}</div>
          </div>
          <div style="margin-left: auto; display: flex; gap: 6px; align-items: center">
            <span v-if="(detail.anomalies || []).length" class="tag red">{{ detail.anomalies.length }} 项异常</span>
            <StatusTag :status="webStatus(detail)" />
          </div>
        </div>

        <div class="top-metrics">
          <div class="mini-metric"><div class="v num">{{ fmtMu(detail.gpsArea) }}</div><div class="l">轨迹面积</div></div>
          <div class="mini-metric"><div class="v num">{{ fmtMu(detail.effectiveArea) }}</div><div class="l">有效作业面积</div></div>
          <div class="mini-metric"><div class="v num">{{ fmtDiffRate(detail.diffRate) }}</div><div class="l">面积差异率</div></div>
          <div class="mini-metric"><div class="v num">{{ durationText(detail) }}</div><div class="l">作业时长</div></div>
        </div>

        <div class="wo-body">
          <div v-if="displayTrack.length" class="wo-left">
            <FarmMap :lands="landShape" :active-track="displayTrack" :break-before="displayBreakBefore" :bounds="mapBounds" :play-index="playIndex" :anomalies="displayAnomalies" :selected-land="detail.landId" :height="352" :show-legend="false" live="轨迹回放" />
            <div class="play-bar">
              <el-button :icon="playing ? VideoPause : VideoPlay" type="primary" circle size="small" @click="togglePlay" />
              <div class="seg">
                <button v-for="s in [1, 2, 4]" :key="s" :class="{ active: speed === s }" @click="speed = s">{{ s }}x</button>
              </div>
              <el-slider v-model="playIndex" :min="0" :max="maxIndex" :show-tooltip="false" size="small" class="grow" @input="stopPlay" />
              <div class="play-info"><span class="mono">{{ displayTrack.length ? playIndex + 1 : 0 }} / {{ displayTrack.length }} 点</span><span class="hint">{{ pointTime }}</span></div>
              <div class="filter-switch"><span class="hint">轨迹滤波</span><el-switch v-model="filterOn" size="small" @change="onFilterChange" /><span v-if="filterOn" class="tag amber no-dot">滤波后 {{ displayTrack.length }} 点</span></div>
              <el-button size="small" :loading="replayLoading" @click="loadEffectiveReplay">有效轨迹回放</el-button>
            </div>
          </div>
          <div v-else class="trajectory-empty">
            <el-empty :image-size="80" description="这条记录未返回可回放的轨迹点" />
          </div>

          <div class="wo-right">
            <el-tabs v-model="tab">
              <el-tab-pane label="核算明细" name="calc">
                <div class="calc-list">
                  <div v-for="r in calcRows" :key="r.label" class="calc-row"><span>{{ r.label }}</span><b class="num" :class="r.tone">{{ r.value }}</b></div>
                </div>
                <div class="formula">
                  <div class="formula-title">面积关系说明</div>
                  <div class="mono">轨迹面积 {{ fmtMu(detail.gpsArea) }} · 地块面积 {{ fmtMu(detail.landArea) }} · 有效作业面积 {{ fmtMu(detail.effectiveArea) }}</div>
                  <div class="hint">“—”表示接口未提供该字段，0 表示接口返回的实际记录值。</div>
                </div>
                <div class="formula" style="margin-top: 10px">
                  <div class="formula-title">幅宽核算（只读）</div>
                  <div class="acct-actions">
                    <span class="hint">幅宽</span>
                    <el-input-number v-model="acctWidth" :min="1" :max="2000" size="small" style="width: 110px" />
                    <span class="hint">厘米</span>
                    <el-button size="small" :loading="acctLoading" @click="runPreview">试算</el-button>
                    <el-button size="small" :loading="acctLoading" @click="runArchived">按归档重算</el-button>
                  </div>
                  <el-alert v-if="acctError" type="error" :closable="false" show-icon :title="acctError" style="margin-top: 8px" />
                  <div v-else-if="acctResult" class="acct-result">
                    <div class="acct-tag" :class="acctResult.preview ? 'amber' : 'blue'">
                      {{ acctResult.preview ? '预览试算 · 不回填正式面积' : '归档重算 · 只读，不回填历史面积' }}
                    </div>
                    <div class="calc-list" style="margin-top: 6px">
                      <div class="calc-row"><span>有效面积</span><b class="num">{{ acctResult.effectiveAreaMu == null ? '—' : `${acctResult.effectiveAreaMu} 亩` }}</b></div>
                      <div class="calc-row"><span>轨迹长度</span><b class="num">{{ acctResult.travelLengthMetres == null ? '—' : `${acctResult.travelLengthMetres} m` }}</b></div>
                      <div class="calc-row"><span>重叠扣减</span><b class="num">{{ acctResult.overlapDeductionSquareMetres == null ? '—' : `${acctResult.overlapDeductionSquareMetres} ㎡` }}</b></div>
                      <div class="calc-row"><span>外扩扣减</span><b class="num">{{ acctResult.outsideDeductionSquareMetres == null ? '—' : `${acctResult.outsideDeductionSquareMetres} ㎡` }}</b></div>
                      <div class="calc-row"><span>记录面积 / 差异</span><b class="num">{{ acctResult.recordedAreaMu == null ? '—' : `${acctResult.recordedAreaMu} 亩` }} / {{ acctResult.differenceFromRecordedAreaMu == null ? '—' : acctResult.differenceFromRecordedAreaMu }}</b></div>
                      <div class="calc-row"><span>轨迹点 / 分段</span><b class="num">{{ acctResult.pointCount ?? '—' }} / {{ acctResult.segmentCount ?? '—' }}</b></div>
                    </div>
                    <div v-for="(w, i) in acctResult.warnings" :key="i" class="hint">· {{ w }}</div>
                  </div>
                </div>
              </el-tab-pane>

              <el-tab-pane :label="`异常点位(${(detail.anomalies || []).length})`" name="anomaly">
                <div class="acct-actions" style="margin-bottom: 8px">
                  <el-button size="small" :loading="anomalyLoading" @click="loadAnomalies">后端异常识别</el-button>
                  <span class="hint">基于有效轨迹（EFFECTIVE），只读，不产生任何记录</span>
                </div>
                <el-alert v-if="anomalyError" type="error" :closable="false" show-icon :title="anomalyError" style="margin-bottom: 8px" />
                <div v-if="anomalyData" style="margin-bottom: 10px">
                  <div class="hint" style="margin-bottom: 6px">
                    后端识别 {{ anomalyData.events.length }} 项 · 轨迹点 {{ anomalyData.pointCount }} · 转场检测{{ anomalyData.transferChecked ? '已开启' : '未开启' }}
                  </div>
                  <el-table v-if="anomalyData.events.length" :data="anomalyData.events" size="small" style="width: 100%">
                    <el-table-column label="类型" width="92"><template #default="{ row }"><span class="tag red no-dot">{{ row.label }}</span></template></el-table-column>
                    <el-table-column label="开始" width="132"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.startTime || '—' }}</span></template></el-table-column>
                    <el-table-column label="结束" width="132"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.endTime || '—' }}</span></template></el-table-column>
                    <el-table-column label="时长" width="70" align="right"><template #default="{ row }"><span class="num">{{ row.durationSeconds == null ? '—' : `${Math.round(row.durationSeconds)}s` }}</span></template></el-table-column>
                    <el-table-column label="位移" width="76" align="right"><template #default="{ row }"><span class="num">{{ row.displacementMetres == null ? '—' : `${Math.round(row.displacementMetres)}m` }}</span></template></el-table-column>
                    <el-table-column label="推断速度" width="86" align="right"><template #default="{ row }"><span class="num">{{ row.inferredSpeedKmh == null ? '—' : `${row.inferredSpeedKmh} km/h` }}</span></template></el-table-column>
                  </el-table>
                  <div v-else class="empty">后端未识别到满足规则的异常点（不代表无异常，规则阈值由后端定义）</div>
                  <div v-for="(w, i) in anomalyData.warnings" :key="i" class="hint">· {{ w }}</div>
                </div>
                <div class="formula-title" style="margin-top: 10px">前端断点推断（非后端异常识别结果）</div>
                <div v-if="!(detail.anomalies || []).length" class="empty">后端当前未返回异常判定结果，无法认定无异常</div>
                <div v-for="(a, i) in detail.anomalies" :key="i" class="abn-item">
                  <div class="abn-top"><span class="tag red no-dot">{{ a.type }}</span><span class="hint mono">轨迹点 #{{ a.point }}</span><el-button link type="primary" size="small" style="margin-left: auto" @click="locate(a)">定位</el-button></div>
                  <div class="abn-meta">{{ a.at }}<template v-if="a.area != null || a.minutes != null"> · 影响：{{ a.area != null ? `${a.area} 亩` : `${a.minutes} 分钟` }}</template></div>
                  <div class="abn-desc">{{ a.desc }}</div>
                </div>
              </el-tab-pane>

              <el-tab-pane label="复核流转记录" name="logs">
                <el-timeline v-if="reviewTimeline.length" style="padding-left: 2px; margin-top: 4px">
                  <el-timeline-item v-for="(l, i) in reviewTimeline" :key="i" :timestamp="l.at">
                    <div class="strong" style="font-size: 12px">{{ l.action }}</div>
                    <div class="hint" style="font-size: 11px">{{ l.user || '—' }}</div>
                  </el-timeline-item>
                </el-timeline>
                <div v-else class="empty">后端未提供作业单操作日志；该作业单暂无复核申请记录</div>
              </el-tab-pane>

              <el-tab-pane label="AI 研判" name="ai">
                <AgentSidePanel agent-id="MA-02" title="MA-02 异常研判 Agent" desc="仅解释异常 · 不修改复核状态" :height="420" />
              </el-tab-pane>
            </el-tabs>
          </div>
        </div>

        <div class="wo-actions">
          <span class="hint" style="margin-right: auto">复核结果将写入作业单并进入结算候选，操作全程留痕。</span>
          <el-button v-if="canFinalReview" type="danger" plain :disabled="finalLoading" @click="doFinalReview('reject')">终审驳回</el-button>
          <el-button v-else type="danger" plain :disabled="reviewLocked" @click="doReview('reject')">驳回</el-button>
          <el-button :disabled="reviewLocked" @click="openCorrect">人工修正</el-button>
          <el-button v-if="canFinalReview" type="primary" :loading="finalLoading" @click="doFinalReview('pass')">终审通过</el-button>
          <el-button v-else type="primary" :disabled="reviewLocked" @click="doReview('pass')">复核通过</el-button>
        </div>
      </div>
    </el-drawer>

    <el-dialog v-model="correctVisible" title="人工修正有效面积" width="480px">
      <div class="hint-line" style="margin-bottom: 12px"><el-icon :size="13"><Warning /></el-icon><span>后端没有直接修正有效面积的接口；轨迹点级修正接口（POST /trajectory/playback/corrections，需 agri:reviewRequest:review 权限）只记录点位标记、剔除与恢复，不会改写已归档面积。面积异议请驳回后重新核算，本面板仅用于查看。</span></div>
      <el-form label-width="82px">
        <el-form-item label="作业单"><span class="mono">{{ detail?.id }}</span></el-form-item>
        <el-form-item label="修正面积"><el-input-number v-model="correct.area" :min="0" :precision="1" :step="0.1" style="width: 100%" /></el-form-item>
        <el-form-item label="修正原因" required><el-input v-model="correct.reason" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="请说明修正依据，如：补充边界测绘截图，超界扣除 2.3 亩" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="correctVisible = false">取消</el-button><el-button type="primary" @click="submitCorrect">提交修正</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, MagicStick, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import { getWorkorder, listWorkorders, listReviewRequests, reviewWorkorder, finalReviewWorkorder, classifyApiError, previewAccounting, archivedAccounting, getTrajectoryAnomalies, getTrajectoryPlayback, getLand } from '@/services/api'
import { isAdminUser } from '@/stores/permission'
import { optionalNum } from '@/utils/adapter'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)
const loadError = ref(null) // { kind, message } | null —— 区分 403 / 网络异常 / 业务错误
const allRows = ref([])
const reviewRequests = ref([])
const reviewError = ref(null)
const trajectoryTotal = ref(0)
const trajectoryTruncated = ref(false)
const statusFilter = ref('全部')
const districtHint = '片区筛选暂不支持'
const keyword = ref('')
const page = ref(1)
const pageSize = 8

async function load() {
  loading.value = true
  loadError.value = null
  reviewError.value = null
  try {
    const [ws, reviewRes] = await Promise.all([
      listWorkorders(),
      // 复核申请是辅助数据：失败不拖垮主列表，但必须显式提示，不能伪装成“没有复核申请”
      listReviewRequests({ pageNum: 1, pageSize: 1000 })
        .then((list) => ({ list, error: null }))
        .catch((e) => ({ list: [], error: classifyApiError(e) }))
    ])
    allRows.value = Array.isArray(ws) ? ws : []
    trajectoryTotal.value = ws.__total ?? allRows.value.length
    trajectoryTruncated.value = !!ws.__truncated
    reviewRequests.value = reviewRes.list
    reviewError.value = reviewRes.error
  } catch (err) {
    // 失败时清空列表，避免残留旧数据被误认为当前真实结果；错误分类后由页面展示与重试
    allRows.value = []
    reviewRequests.value = []
    trajectoryTotal.value = 0
    trajectoryTruncated.value = false
    loadError.value = classifyApiError(err)
  } finally {
    loading.value = false
  }
}
const reload = () => load()
const alertType = computed(() => (loadError.value?.kind === 'forbidden' ? 'warning' : 'error'))
load()

function reviewFor(trajectoryInfoId) {
  return reviewRequests.value.find((r) => r.trajectoryInfoId === trajectoryInfoId) || null
}
function webStatus(w) {
  const r = reviewFor(w.id)
  if (r) {
    // 复核存在 → 用复核状态映射 web 状态
    if (r.status === 3) return '终审通过'
    if (r.status === 4) return '终审驳回'
    if (r.status === 2) return '初核驳回'
    if (r.status === 1) return '初核通过'
    if (r.status === 0) return '待初核'
  }
  // 无复核 → 轨迹原始状态（后端通常为空）
  if (w.status) return w.status
  return '待核算'
}

/** 复核流转时间线：全部取自 ReviewRequest 真实字段，后端没有作业单操作日志 */
const reviewTimeline = computed(() => {
  const d = detail.value
  const r = d ? reviewFor(d.id) : null
  if (!r) return []
  const items = []
  if (r.createTime) {
    items.push({
      at: r.createTime,
      action: `提交复核申请${r.reviewNo ? `（${r.reviewNo}）` : ''}${r.reason ? `：${r.reason}` : ''}`,
      user: r.createBy
    })
  }
  if (r.initialTime) {
    items.push({
      at: r.initialTime,
      action: `队长初核${r.status === 2 ? '驳回' : '通过'}${r.initialComment ? `：${r.initialComment}` : ''}`,
      user: r.initialReviewer
    })
  }
  if (r.finalTime) {
    items.push({
      at: r.finalTime,
      action: `管理员终审${r.status === 4 ? '驳回' : '通过'}${r.finalComment ? `：${r.finalComment}` : ''}`,
      user: r.finalReviewer
    })
  }
  return items
})

const stats = computed(() => {
  const list = allRows.value
  const gps = list.reduce((s, w) => s + (Number.isFinite(w.gpsArea) ? w.gpsArea : 0), 0)
  const eff = list.reduce((s, w) => s + (Number.isFinite(w.effectiveArea) ? w.effectiveArea : 0), 0)
  const diffs = list
    .map((w) => Number.isFinite(w.diffRate) ? w.diffRate : null)
    .filter((v) => v !== null)
  // 复核申请接口返回的是全量数据，卡片统计必须按当前已加载作业单逐条匹配，
  // 否则会把其他轨迹的复核单算进本页，甚至出现“未终审”为负值。
  const reviewStatus = (w) => reviewFor(w.id)?.status
  const reviewPending = list.filter((w) => reviewStatus(w) === 0 || reviewStatus(w) === 1).length
  const reviewRejected = list.filter((w) => reviewStatus(w) === 2 || reviewStatus(w) === 4).length
  const notFinal = list.filter((w) => reviewStatus(w) !== 3 && reviewStatus(w) !== 4).length
  return {
    total: trajectoryTotal.value || list.length,
    pending: notFinal,
    review: reviewPending,
    abnormal: reviewRejected,
    gps: +gps.toFixed(1),
    effective: +eff.toFixed(1),
    avgDiff: diffs.length ? +(diffs.reduce((s, v) => s + v, 0) / diffs.length).toFixed(1) : null
  }
})
const formatTotalDuration = computed(() => {
  const totalMinutes = allRows.value.reduce((s, w) => s + (Number.isFinite(w.duration) ? w.duration : 0), 0)
  return (totalMinutes / 60).toFixed(1)
})
const reviewCoverage = computed(() => {
  if (!allRows.value.length) return '0%'
  const reviewed = allRows.value.filter((w) => reviewFor(w.id) !== null).length
  return Math.round((reviewed / allRows.value.length) * 100) + '%'
})
const statusOptions = computed(() => ['全部', ...new Set(allRows.value.map((w) => webStatus(w)))])
const filtered = computed(() => {
  const k = keyword.value.trim()
  return allRows.value.filter((w) =>
    (statusFilter.value === '全部' || webStatus(w) === statusFilter.value) &&
    (!k || w.id.includes(k) || (w.location || '').includes(k)))
})
const paged = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))
watch([statusFilter, keyword], () => { page.value = 1 })

const rowClassName = ({ row }) => (row.anomalies && row.anomalies.length ? 'row-abnormal' : '')
function durationText(w) {
  if (w.duration === null || w.duration === undefined) return '—'
  if (!Number.isFinite(Number(w.duration))) return '—'
  const d = Number(w.duration)
  if (d <= 0) return '—'
  return `${Math.floor(d / 60)}h${String(Math.round(d) % 60).padStart(2, '0')}m`
}

const fmtArea = (v) => optionalNum(v)?.toFixed(1) ?? '—'
const fmtMu = (v) => optionalNum(v) === null ? '—' : `${fmtArea(v)} 亩`
const fmtDiffRate = (v) => {
  const n = optionalNum(v)
  if (n === null) return '—'
  return `${n > 0 ? '+' : ''}${n.toFixed(1)}%`
}

function exportCsv() {
  const head = ['作业单号', '作业地点', '作业类型', '开始时间', '时长(分钟)', 'GPS面积(亩)', '有效面积(亩)', '差异率(%)', '异常数', '状态']
  const rows = filtered.value.map((w) => [
    w.id, w.location || '', w.type, w.startAt,
    Number.isFinite(w.duration) ? Math.round(w.duration) : '',
    fmtArea(w.gpsArea), fmtArea(w.effectiveArea), fmtDiffRate(w.diffRate),
    (w.anomalies || []).length, webStatus(w)
  ])
  const csv = '\ufeff' + [head, ...rows].map((r) => r.map((v) => `"${String(v).replace(/"/g, '""')}"`).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = `作业单核算清单_${new Date().toISOString().slice(0, 10)}.csv`
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
  ElMessage.success(`已导出 ${rows.length} 条核算记录`)
}

/* ---------------- 详情与轨迹回放 ---------------- */
const detailVisible = ref(false)
const detail = ref(null)
const tab = ref('calc')
const filterOn = ref(false)
const playIndex = ref(0)
const playing = ref(false)
const speed = ref(1)
let timer = null

const displayTrack = computed(() => {
  const track = detail.value?.track || []
  return filterOn.value ? track.filter((_, i) => i % 2 === 0) : track
})
// 滤波后轨迹下标减半，断点索引需同步重映射，否则分段会被画错
const displayBreakBefore = computed(() => {
  const breaks = detail.value?.breakBefore || []
  return filterOn.value ? breaks.map((i) => Math.floor(i / 2)) : breaks
})
// 投影范围取未滤波的原始地块/轨迹，避免滤波开关改变整图比例（由 FarmMap 统一归一化）
const mapBounds = computed(() => [...(detail.value?.landPoints || []), ...(detail.value?.track || [])])
const displayTrackTimes = computed(() => {
  const times = detail.value?.trackTimes || []
  return filterOn.value ? times.filter((_, i) => i % 2 === 0) : times
})
const displayAnomalies = computed(() => {
  const list = detail.value?.anomalies || []
  return filterOn.value ? list.map((a) => ({ ...a, point: Math.floor(a.point / 2) })) : list
})
const maxIndex = computed(() => Math.max(displayTrack.value.length - 1, 0))
const reviewLocked = computed(() => {
  const r = detail.value ? reviewFor(detail.value.id) : null
  if (!r) return false
  // 后端只允许 status=0 的复核单初核；终态与已初核的单据再次提交会被后端拒绝
  return r.status !== 0
})
// 终审：后端权限 agri:reviewRequest:review，仅管理员角色显示入口（后端仍强制校验）
const reviewerIsAdmin = isAdminUser()
const finalLoading = ref(false)
const canFinalReview = computed(() => {
  const r = detail.value ? reviewFor(detail.value.id) : null
  return reviewerIsAdmin && !!r && r.status === 1
})

/* ---------- 轨迹核算与回放（S13.6，全部只读） ---------- */
const acctWidth = ref(300)
const acctLoading = ref(false)
const acctError = ref('')
const acctResult = ref(null)
const anomalyLoading = ref(false)
const anomalyError = ref('')
const anomalyData = ref(null)
const replayLoading = ref(false)

/** 用当前作业单真实轨迹点构造分段，不生成任何坐标 */
function accountingSegments(d) {
  const pts = (d?.track || [])
    .filter((p) => Number.isFinite(Number(p.lng)) && Number.isFinite(Number(p.lat)))
    .map((p) => ({ longitude: Number(p.lng), latitude: Number(p.lat) }))
  const breaks = Array.isArray(d?.breakBefore)
    ? [...new Set(d.breakBefore)].filter((n) => n > 0 && n < pts.length).sort((a, b) => a - b)
    : []
  const segs = []
  let start = 0
  for (const b of breaks) {
    if (b > start) segs.push(pts.slice(start, b))
    start = b
  }
  if (start < pts.length) segs.push(pts.slice(start))
  return segs.filter((s) => s.length >= 2)
}
async function runPreview() {
  const d = detail.value
  if (!d || acctLoading.value) return
  acctLoading.value = true
  acctError.value = ''
  acctResult.value = null
  try {
    acctResult.value = await previewAccounting({
      plotId: d.landId,
      widthCm: acctWidth.value,
      segments: accountingSegments(d)
    })
  } catch (e) {
    acctError.value = /403|无权限|Forbidden|权限/i.test(e?.message || '') ? `无权限：${e.message}` : (e?.message || '试算失败')
  } finally {
    acctLoading.value = false
  }
}
async function runArchived() {
  const d = detail.value
  if (!d || acctLoading.value) return
  acctLoading.value = true
  acctError.value = ''
  acctResult.value = null
  try {
    acctResult.value = await archivedAccounting(d.id)
  } catch (e) {
    acctError.value = /403|无权限|Forbidden|权限/i.test(e?.message || '') ? `无权限：${e.message}` : (e?.message || '归档重算失败')
  } finally {
    acctLoading.value = false
  }
}
async function loadAnomalies() {
  const d = detail.value
  if (!d || anomalyLoading.value) return
  anomalyLoading.value = true
  anomalyError.value = ''
  try {
    anomalyData.value = await getTrajectoryAnomalies({ trajectoryId: d.id, type: 'EFFECTIVE' })
  } catch (e) {
    anomalyData.value = null
    anomalyError.value = e?.message || '异常识别失败'
  } finally {
    anomalyLoading.value = false
  }
}
async function loadEffectiveReplay() {
  const d = detail.value
  if (!d || replayLoading.value) return
  replayLoading.value = true
  try {
    const res = await getTrajectoryPlayback({ type: 'EFFECTIVE', trajectoryId: d.id })
    // FarmMap 的 active-track 只接受 [lng, lat] 顶点；api 层返回的是 { lng, lat, time }，必须转换后再赋值
    const pts = []
    const times = []
    const breaks = []
    for (const t of res.tracks) {
      for (const seg of t.segments) {
        const valid = (seg || []).filter((p) => Number.isFinite(p.lng) && Number.isFinite(p.lat))
        if (!valid.length) continue
        if (pts.length) breaks.push(pts.length)
        for (const p of valid) {
          pts.push([p.lng, p.lat])
          times.push(p.time || '')
        }
      }
    }
    if (!pts.length) {
      ElMessage.warning('后端未返回有效轨迹点，已保留原始轨迹回放')
      return
    }
    stopPlay()
    // 有效轨迹回放：直接替换详情中的原始轨迹，投影仍由 FarmMap 统一完成
    d.track = pts
    d.trackTimes = times
    d.breakBefore = breaks.filter((n) => n > 0 && n < pts.length)
    d.pointCount = pts.length
    filterOn.value = false
    ElMessage.success(`已切换为有效轨迹回放（${pts.length} 点，去重 ${res.removedDuplicates}，跳过无效 ${res.skippedInvalid}）`)
  } catch (e) {
    ElMessage.error(`有效轨迹回放失败：${e?.message || '未知错误'}`)
  } finally {
    replayLoading.value = false
  }
}
const calcRows = computed(() => {
  const d = detail.value
  if (!d) return []
  const width = d.width > 0 ? `${d.width / 100} m` : '—'
  const pointCount = optionalNum(d.pointCount) ?? d.track?.length
  const boundaryCut = optionalNum(d.boundaryCut)
  return [
    { label: '作业幅宽', value: width, tone: '' },
    { label: '轨迹点数', value: pointCount == null ? '—' : `${pointCount} 点`, tone: '' },
    { label: '地块面积', value: fmtMu(d.landArea), tone: '' },
    { label: '边界裁剪', value: boundaryCut == null ? '—' : `− ${fmtMu(boundaryCut)}`, tone: boundaryCut > 0 ? 'neg' : '' },
    { label: 'GPS 面积', value: fmtArea(d.gpsArea), tone: '' },
    { label: '有效面积', value: fmtArea(d.effectiveArea), tone: '' }
  ]
})
const landShape = computed(() => {
  const d = detail.value
  const points = d?.landPoints || []
  if (!points.length) return []
  // 传原始 WGS84 顶点，投影统一由 FarmMap 完成，页面不再预投影
  const center = [
    points.reduce((s, p) => s + p[0], 0) / points.length,
    points.reduce((s, p) => s + p[1], 0) / points.length
  ]
  return [{ id: d.landId, name: d.location || '作业地点', points, center, area: fmtArea(d.landArea), status: '' }]
})
const pointTime = computed(() => {
  const t = displayTrackTimes.value[playIndex.value]
  if (t) {
    const text = String(t).includes('T') ? String(t).replace('T', ' ').slice(5, 16) : String(t).slice(5, 16)
    return text || '—'
  }
  // 没有真实时间 → 用开始时间作为兜底，不做插值
  return detail.value?.startAt ? String(detail.value.startAt).slice(5, 16) : '—'
})

async function openDetail(row, defaultTab = 'calc') {
  const data = await getWorkorder(row.id, allRows.value)
  if (!data) return ElMessage.warning('作业单不存在')
  showDetail(data, defaultTab)
  loadDetailLand(data)
}
/**
 * 工单与地块关联：后端 Trajectory 只返回 plotId，不含地块边界与面积。
 * 这里用真实地块接口 GET /landPlot/{id} 补齐地图边界与地块面积；失败时保持空白，不伪造。
 */
async function loadDetailLand(d) {
  if (!d?.landId) return
  try {
    const land = await getLand(d.landId)
    if (!land || detail.value !== d) return
    if (Array.isArray(land.points) && land.points.length) d.landPoints = land.points
    if (land.area !== null && land.area !== undefined) d.landArea = land.area
  } catch {
    // 地块已删除/无访问权限时不影响作业单详情展示
  }
}
function showDetail(data, defaultTab) {
  detail.value = data
  tab.value = defaultTab
  filterOn.value = false
  playIndex.value = 0
  // 幅宽试算默认使用作业单记录的幅宽（厘米）；后端无记录（-1）时才用界面默认值
  acctWidth.value = data.width > 0 ? data.width : 300
  acctResult.value = null
  acctError.value = ''
  anomalyData.value = null
  anomalyError.value = ''
  stopPlay()
  detailVisible.value = true
}
watch(detailVisible, (v) => { if (!v) stopPlay() })

function togglePlay() {
  if (playing.value) return stopPlay()
  if (maxIndex.value < 1) return
  if (playIndex.value >= maxIndex.value) playIndex.value = 0
  playing.value = true
  timer = setInterval(() => {
    if (playIndex.value >= maxIndex.value) return stopPlay()
    playIndex.value += 1
  }, 520 / speed.value)
}
function stopPlay() {
  playing.value = false
  if (timer) { clearInterval(timer); timer = null }
}
watch(speed, () => { if (playing.value) { stopPlay(); togglePlay() } })
function onFilterChange() { stopPlay(); playIndex.value = 0 }
function locate(a) {
  stopPlay()
  const idx = filterOn.value ? Math.floor(a.point / 2) : a.point
  playIndex.value = Math.min(idx, maxIndex.value)
}
async function openAiReview() {
  // anomalies 由后端异常判定返回，当前为空；改从已驳回复核的轨迹里找
  const rejected = filtered.value.filter((w) => {
    const r = reviewFor(w.id)
    return r && (r.status === 2 || r.status === 4)
  })
  const first = rejected[0] || filtered.value[0]
  if (!first) return ElMessage.info('当前筛选范围内没有可研判的作业单')
  await openDetail(first, 'ai')
  ElMessage.info('已打开 MA-02 异常研判助手，可结合轨迹点位与地块边界进行分析')
}
onBeforeUnmount(stopPlay)

/* ---------------- 复核与人工修正 ---------------- */
async function doReview(action) {
  const d = detail.value
  if (!d) return
  // 已有复核单但不在“待初核”时，后端会直接拒绝，前端先拦下并说明原因
  const existing = reviewFor(d.id)
  if (existing && existing.status !== 0) {
    ElMessage.warning('该作业单的复核单已处理（非待初核状态），请刷新列表查看最新状态')
    return
  }
  let note = '复核通过，面积在允许误差范围内'
  if (action === 'reject') {
    try {
      const { value } = await ElMessageBox.prompt('请填写驳回原因，将退回片区重新处理', '驳回作业单', {
        confirmButtonText: '确认驳回', cancelButtonText: '取消', inputType: 'textarea',
        inputPlaceholder: '如：超界扣除依据不足，请补充边界测绘截图',
        inputValidator: (v) => (v && v.trim() ? true : '驳回原因不能为空'), type: 'warning'
      })
      note = value.trim()
    } catch { return }
  } else {
    try {
      await ElMessageBox.confirm(`确认队长初核通过「${d.id}」？当前轨迹面积 ${fmtArea(d.gpsArea)} 亩 / 有效面积 ${fmtArea(d.effectiveArea)} 亩。通过后进入管理员终审。`, '复核确认', { type: 'warning', confirmButtonText: '确认通过', cancelButtonText: '取消' })
    } catch { return }
  }
  try {
    const res = await reviewWorkorder(d.id, action, note)
    ElMessage.success(res.message)
  } catch (error) {
    const msg = error?.message || error?.payload?.msg || '复核操作失败'
    if (/复核单不存在|状态.*不匹配/.test(msg)) {
      ElMessage.error('复核单状态不匹配，可能已被其他处理人操作；请刷新列表后重试')
    } else {
      ElMessage.error('复核操作失败：' + msg)
    }
    return
  }
  await load()
  // 重新从 allRows 拿 detail（复用加载后的最新数据）
  const target = allRows.value.find((w) => w.id === d.id)
  if (target) detail.value = target
}

/* 终审：PUT /reviewRequest/final?id&pass&comment，仅 status=1（初核通过）可提交 */
async function doFinalReview(action) {
  const d = detail.value
  if (!d || finalLoading.value) return
  const r = reviewFor(d.id)
  if (!r || r.status !== 1) {
    ElMessage.warning('仅「初核通过」的复核单可终审，请刷新列表后重试')
    return
  }
  const pass = action === 'pass'
  let note = '终审通过，面积与提交材料一致'
  if (!pass) {
    try {
      const { value } = await ElMessageBox.prompt('请填写终审驳回原因，将退回片区重新处理', '终审驳回', {
        confirmButtonText: '确认驳回', cancelButtonText: '取消', inputType: 'textarea',
        inputPlaceholder: '如：初核依据与测绘材料不一致，请重新核定边界',
        inputValidator: (v) => (v && v.trim() ? true : '驳回原因不能为空'), type: 'warning'
      })
      note = value.trim()
    } catch { return }
  } else {
    try {
      await ElMessageBox.confirm(
        `确认终审通过「${d.id}」？终审为最终结论，通过后进入结算候选，复核状态不可再变更。`,
        '终审确认',
        { type: 'warning', confirmButtonText: '确认终审通过', cancelButtonText: '取消' }
      )
    } catch { return }
  }
  finalLoading.value = true
  try {
    const res = await finalReviewWorkorder(r.id, pass, note)
    ElMessage.success(res.message)
  } catch (error) {
    const msg = error?.payload?.msg || error?.message || '终审操作失败'
    if (/复核单不存在|状态.*不匹配/.test(msg)) {
      ElMessage.error('复核单状态不匹配，可能已被其他处理人操作；请刷新列表后重试')
    } else if (/403|无权限|Forbidden|权限/i.test(msg)) {
      ElMessage.error('当前账号无终审权限（agri:reviewRequest:review）：' + msg)
    } else {
      ElMessage.error('终审操作失败：' + msg)
    }
    finalLoading.value = false
    return
  }
  await load()
  const target = allRows.value.find((w) => w.id === d.id)
  if (target) detail.value = target
  finalLoading.value = false
}

const correctVisible = ref(false)
const correct = reactive({ area: 0, reason: '' })
function openCorrect() {
  correct.area = Number.isFinite(Number(detail.value?.effectiveArea)) ? Number(detail.value.effectiveArea) : 0
  correct.reason = ''
  correctVisible.value = true
}
function submitCorrect() {
  // 后端无"人工修正面积"接口，禁止前端模拟提交成功
  ElMessage.warning('后端暂无"人工修正面积"接口。若面积确有异议，请通过「驳回复核」退回片区重新核算后再提交。')
  correctVisible.value = false
}
</script>

<style scoped>
.compact-stats { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; padding: 13px 16px; }
.cs-item { display: flex; flex-direction: column; gap: 1px; }
.cs-item + .cs-item { border-left: 1px solid var(--border); padding-left: 16px; }
.cs-item .l { font-size: 10.5px; color: var(--text-3); }
.cs-item b { font-size: 19px; font-weight: 700; letter-spacing: -0.3px; }
.cs-item b small { font-size: 10.5px; font-weight: 500; color: var(--text-3); }
.pos { color: var(--brand-600); }
.neg { color: var(--red-600); }
.op-btn { padding: 0 3px; }
.abn-chip { display: inline-flex; align-items: center; gap: 2px; height: 20px; padding: 0 6px; border-radius: 5px; background: var(--red-100); color: var(--red-600); font-size: 11px; font-weight: 700; }
:deep(.row-abnormal > td.el-table__cell) { background: #fff7f6; }
:deep(.row-abnormal:hover > td.el-table__cell) { background: #fdeeed !important; }
:deep(.row-abnormal td:first-child) { box-shadow: inset 3px 0 0 var(--red-500); }
.top-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 10px; margin-bottom: 14px; }
.mini-metric .v small { font-size: 10.5px; font-weight: 500; color: var(--text-3); }
.wo-body { display: grid; grid-template-columns: minmax(0, 1.6fr) minmax(0, 1fr); gap: 14px; align-items: start; }
.wo-left, .wo-right { min-width: 0; }
.trajectory-empty { min-height: 352px; display: grid; place-items: center; border: 1px solid var(--border); border-radius: var(--radius-md); }
.play-bar { display: flex; align-items: center; flex-wrap: wrap; gap: 9px; padding: 9px 11px; margin-top: 10px; border: 1px solid var(--border); border-radius: var(--radius-md); background: var(--surface-2); }
.play-bar .grow { flex: 1; min-width: 120px; margin: 0 4px; }
.play-info { display: flex; flex-direction: column; gap: 1px; font-size: 10.5px; line-height: 1.35; text-align: right; white-space: nowrap; }
.filter-switch { display: flex; align-items: center; gap: 6px; padding-left: 9px; border-left: 1px solid var(--border-strong); }
.wo-right :deep(.el-tabs__content) { overflow: visible; }
.calc-list { border: 1px solid var(--border); border-radius: 10px; overflow: hidden; }
.calc-row { display: flex; align-items: center; justify-content: space-between; padding: 7px 11px; font-size: 12px; }
.calc-row + .calc-row { border-top: 1px dashed var(--border); }
.calc-row span { color: var(--text-2); }
.formula { margin-top: 10px; padding: 10px 11px; border-radius: 9px; background: var(--brand-50); border: 1px solid #d8efe3; font-size: 11px; line-height: 1.7; color: var(--brand-800); }
.formula-title { font-size: 11px; font-weight: 700; margin-bottom: 3px; }
.formula .hint { font-size: 10.5px; margin-top: 3px; line-height: 1.6; }
.abn-item { border: 1px solid var(--border); border-left: 3px solid var(--red-500); border-radius: 9px; padding: 9px 11px; margin-bottom: 8px; background: #fffafa; }
.abn-top { display: flex; align-items: center; gap: 7px; }
.abn-meta { font-size: 10.5px; color: var(--text-3); margin-top: 5px; }
.abn-desc { font-size: 11.5px; color: var(--text-2); line-height: 1.6; margin-top: 3px; }
.wo-actions { display: flex; align-items: center; gap: 9px; padding-top: 14px; margin-top: 16px; border-top: 1px solid var(--border); }
.list-state { padding: 26px 0; }
/* 幅宽核算与异常识别（S13.6） */
.acct-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 4px;
}
.acct-result {
  margin-top: 8px;
}
.acct-tag {
  display: inline-block;
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 999px;
}
.acct-tag.amber {
  background: rgba(214, 138, 16, 0.14);
  color: #a86800;
}
.acct-tag.blue {
  background: rgba(37, 99, 235, 0.12);
  color: #1d4ed8;
}
</style>
