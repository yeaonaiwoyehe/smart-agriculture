<template>
  <div class="page" v-loading="loading">
    <PageHeader title="轨迹与面积核算" desc="轨迹核算与作业单管理">
      <template #actions>
        <el-button v-if="canLoadWorkorders" :icon="Download" @click="exportCsv">导出核算清单</el-button>
        <el-button v-if="canLoadWorkorders" type="success" plain @click="openArchiveDialog">归档作业单</el-button>
        <el-button v-if="canLoadWorkorders" type="primary" :icon="MagicStick" @click="openAiReview">异常研判</el-button>
      </template>
    </PageHeader>

    <!-- S14.53C-7A（FE-2）：finance/未识别角色 fail-closed，不发起任何轨迹/复核请求 -->
    <el-alert v-if="roleBlocked" type="info" :closable="false" show-icon class="mt-3"
      title="当前角色数据范围受限，轨迹核算暂不可用"
      description="有效轨迹接口后端暂无片区数据范围，仅管理员与片区负责人可查看；财务及其他角色不加载、不请求任何轨迹与复核数据。" />
    <el-alert v-if="loadError" :type="alertType" :closable="false" show-icon class="mt-3" :title="loadError.message">
      <template #default><el-button size="small" type="primary" @click="reload">重试</el-button></template>
    </el-alert>
    <el-alert v-if="!loadError && reviewError" type="warning" :closable="false" show-icon class="mt-3"
      title="复核申请加载失败，待复核与复核覆盖率暂不可用" :description="reviewError.message" />
    <el-alert v-if="!loadError && trajectoryTruncated" type="warning" :closable="false" show-icon class="mt-3"
      title="有效轨迹未完整加载，以下统计仅基于已加载部分"
      :description="`后端总数 ${trajectoryTotal} 条，已加载 ${allRows.length} 条`" />
    <el-alert v-if="pendingSubmission.status !== 'READY'" :type="pendingAlertType" :closable="false" show-icon class="mt-3"
      :title="`轨迹修正提交状态：${pendingStatusLabel}`">
      <template #default>
        <div style="font-size: 12px; line-height: 1.7">
          {{ pendingSubmission.message }}
          <span v-if="pendingSubmission.requestId" class="mono"> · requestId {{ pendingSubmission.requestId }}</span>
          <div>下一步：{{ pendingNextAction }}</div>
          <el-button v-if="canStartNewCorrectionIntent" size="small" style="margin-top: 6px" @click="startNewCorrectionIntent">开始新的修正意图</el-button>
        </div>
      </template>
    </el-alert>

    <div class="grid cols-4">
      <StatCard label="有效轨迹总数" :value="loadError ? '—' : stats.total" unit="条" icon="Tickets" foot="来自有效轨迹接口，非作业单" />
      <StatCard label="未终审轨迹" :value="loadError || reviewError ? '—' : stats.pending" unit="单" icon="DataLine" tone="amber" foot="无终审结果的有效轨迹数" />
      <StatCard label="待队长初核" :value="loadError || reviewError ? '—' : stats.review" unit="单" icon="View" tone="blue" foot="含待初核与已通过初核的复核申请" />
      <StatCard label="已驳回复核" :value="loadError || reviewError ? '—' : stats.abnormal" unit="单" icon="Warning" tone="red" foot="含初核驳回与终审驳回" />
    </div>

    <div class="card compact-stats mt-3">
      <div class="cs-item"><span class="l">实际作业面积合计</span><b class="num">{{ loadError ? '—' : stats.effective }} <small>亩</small></b></div>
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

    <PanelCard title="作业单核算列表" sub="差异率 =（上报面积 − GPS 实际面积）÷ 上报面积 × 100% · 点击单号查看轨迹回放">
      <template #extra><span class="tag no-dot gray">按开始时间倒序</span></template>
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
        <el-table-column label="上报面积" width="80" align="right"><template #default="{ row }"><span class="num">{{ row.reportedArea == null ? '未上报' : fmtArea(row.reportedArea) }}</span></template></el-table-column>
        <el-table-column label="有效面积" width="82" align="right"><template #default="{ row }"><span class="num strong">{{ fmtArea(row.effectiveArea) }}</span></template></el-table-column>
        <el-table-column label="差异率" width="78" align="right"><template #default="{ row }"><span class="num strong">{{ fmtDiffRate(row.diffRate) }}</span></template></el-table-column>
        <el-table-column label="异常" width="60" align="center">
          <template #default="{ row }">
            <span v-if="row.anomalyCount > 0" class="abn-chip"><el-icon :size="11"><Warning /></el-icon>{{ row.anomalyCount }}</span>
            <span v-else-if="row.anomalyCount === 0" class="abn-ok" title="已识别，未发现异常"><el-icon :size="12"><CircleCheckFilled /></el-icon></span>
            <span v-else class="hint" title="打开详情后自动识别">未识别</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="76"><template #default="{ row }"><StatusTag :status="webStatus(row)" /></template></el-table-column>
        <el-table-column label="操作" width="104" align="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="op-btn" @click="openDetail(row)">详情</el-button>
            <el-button link size="small" class="op-btn" :disabled="!['待核算', '已核算', '待初核', '初核通过', '初核驳回'].includes(webStatus(row))" @click="openDetail(row, 'calc')">复核</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-show="!loadError" v-model:current-page="page" :page-size="pageSize" :total="filtered.length" layout="total, prev, pager, next" background />
    </PanelCard>

    <el-drawer v-model="detailVisible" title="作业单详情" size="76%" :before-close="handleDetailBeforeClose">
      <div v-if="detail" class="wo-detail">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title mono">{{ detail.id }}</div>
            <div class="detail-sub">{{ detail.location || '作业地点未填写' }} · {{ detail.type }} · {{ detail.startAt }}</div>
            <div class="detail-sub" style="margin-top: 4px">
              农机手：{{ detail.operatorName || '—' }} · 机手电话：{{ detail.phoneNumber || '—' }}
            </div>
          </div>
          <div style="margin-left: auto; display: flex; gap: 6px; align-items: center">
            <span v-if="(detail.anomalies || []).length" class="tag red">{{ detail.anomalies.length }} 项异常</span>
            <StatusTag :status="webStatus(detail)" />
          </div>
        </div>

        <div class="top-metrics">
          <div class="mini-metric">
            <div class="v num">{{ detail.reportedArea == null ? '未上报' : fmtMu(detail.reportedArea) }}</div>
            <div class="l">上报面积</div>
            <!-- 上报面积是机手自报值，平台侧不代填：差异率的分子必须来自作业方，否则校验失去意义 -->
            <div v-if="detail.reportedArea == null" class="hint" style="font-size:10px">机手未在 App 申报，不计差异率</div>
          </div>
          <div class="mini-metric">
            <div class="v num">{{ fmtMu(detail.effectiveArea) }}</div>
            <div class="l">GPS 实际面积</div>
            <div v-if="detail.effectiveArea == null && detail.estimateArea != null" class="hint" style="font-size:10px">暂存预估 {{ fmtMu(detail.estimateArea) }} 亩</div>
          </div>
          <div class="mini-metric"><div class="v num">{{ fmtDiffRate(detail.diffRate) }}</div><div class="l">面积差异率</div></div>
          <div class="mini-metric"><div class="v num">{{ durationText(detail) }}</div><div class="l">作业时长</div></div>
        </div>

        <div class="wo-body">
          <div v-if="displayTrack.length" class="wo-left">
            <div class="map-shell">
              <AmapMap
                v-if="showRealMap"
                :lands="landShape"
                :active-track="displayTrack"
                :break-before="displayBreakBefore"
                :play-index="playIndex"
                :anomalies="mapAnomalies"
                :selected-land="String(detail.landId || '')"
                :height="352"
                :show-legend="false"
                fit-track
                :fit-key="detail.id || ''"
                live="轨迹回放"
                @error="onMapError"
              />
              <FarmMap v-else :lands="landShape" :active-track="displayTrack" :break-before="displayBreakBefore" :bounds="mapBounds" :play-index="playIndex" :anomalies="mapAnomalies" :selected-land="detail.landId" :height="352" :show-legend="false" live="轨迹回放" />
              <button class="map-mode" type="button" @click="toggleMapMode">{{ showRealMap ? '示意图' : '真实地图' }}</button>
            </div>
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
                  <div class="mono">上报面积 {{ detail.reportedArea == null ? '未上报' : fmtMu(detail.reportedArea) }} · 地块面积 {{ fmtMu(detail.landArea) }} · GPS 实际面积 {{ fmtMu(detail.effectiveArea) }}</div>
                  <div v-if="detail.reportedArea == null" class="hint">本次作业机手未在 App 申报上报面积，差异率不计算；平台侧不代填，避免自证。</div>
                  <div v-else-if="detail.effectiveArea == null" class="hint">上报面积已登记，归档核算出 GPS 实际面积后自动计算差异率。</div>
                  <div v-else class="hint">差异率按上报面积与 GPS 实际面积计算。</div>
                  <div v-if="detail.estimateArea != null && detail.effectiveArea == null" class="hint">当前为未归档暂存预估 {{ fmtMu(detail.estimateArea) }} 亩，归档后以正式核算面积为准。</div>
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
                      <div class="calc-row"><span>上报面积 / 差值(亩)</span><b class="num">{{ acctResult.recordedAreaMu == null ? '—' : `${acctResult.recordedAreaMu} 亩` }} / {{ acctResult.differenceFromRecordedAreaMu == null ? '—' : acctResult.differenceFromRecordedAreaMu }}</b></div>
                      <div class="calc-row"><span>轨迹点 / 分段</span><b class="num">{{ acctResult.pointCount ?? '—' }} / {{ acctResult.segmentCount ?? '—' }}</b></div>
                    </div>
                    <div v-for="(w, i) in acctResult.warnings" :key="i" class="hint">· {{ w }}</div>
                  </div>
                </div>
              </el-tab-pane>

              <el-tab-pane name="anomaly">
                <template #label>
                  <span>异常点位<template v-if="anomalyVerdict === 'bad'">({{ anomalyCount }})</template><template v-else-if="anomalyVerdict === 'clean'"> · 无异常</template><template v-else-if="anomalyVerdict === 'empty'"> · 待轨迹</template></span>
                </template>
                <div class="acct-actions" style="margin-bottom: 8px">
                  <el-button size="small" :loading="anomalyLoading" @click="loadAnomalies">{{ anomalyData ? '重新识别' : '开始识别' }}</el-button>
                  <span class="hint">基于有效轨迹（EFFECTIVE）逐点校验，只读，不产生任何记录</span>
                </div>
                <el-alert v-if="anomalyError" type="error" :closable="false" show-icon :title="anomalyError" style="margin-bottom: 8px" />
                <div v-if="anomalyLoading && !anomalyData" class="empty">正在按后端规则校验轨迹点…</div>
                <div v-else-if="anomalyBlocked" class="empty">当前角色没有有效轨迹查看权限，无法执行异常识别</div>
                <template v-else-if="anomalyData">
                  <div class="anom-state" :class="anomalyVerdict">
                    <el-icon :size="18"><WarningFilled v-if="anomalyVerdict === 'bad'" /><CircleCheckFilled v-else-if="anomalyVerdict === 'clean'" /><InfoFilled v-else /></el-icon>
                    <div>
                      <div class="anom-state-title">{{ anomalyVerdict === 'bad' ? `识别到 ${anomalyData.events.length} 项异常` : anomalyVerdict === 'clean' ? '未发现异常' : '暂无有效轨迹，无法判定' }}</div>
                      <div class="anom-state-desc">
                        有效轨迹点 {{ anomalyData.pointCount }} 个 · 转场检测{{ anomalyData.transferChecked ? '已开启' : '未开启（地块边界不可用或未关联地块）' }}<template v-if="anomalyData.pointCount"> · 覆盖 {{ anomalyData.startTime || '—' }} ~ {{ anomalyData.endTime || '—' }}</template>
                      </div>
                    </div>
                  </div>
                  <el-table v-if="anomalyData.events.length" :data="anomalyData.events" size="small" style="width: 100%">
                    <el-table-column label="类型" width="92"><template #default="{ row }"><span class="tag red no-dot">{{ row.label }}</span></template></el-table-column>
                    <el-table-column label="开始" width="132"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.startTime || '—' }}</span></template></el-table-column>
                    <el-table-column label="结束" width="132"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.endTime || '—' }}</span></template></el-table-column>
                    <el-table-column label="时长" width="70" align="right"><template #default="{ row }"><span class="num">{{ row.durationSeconds == null ? '—' : `${Math.round(row.durationSeconds)}s` }}</span></template></el-table-column>
                    <el-table-column label="位移" width="76" align="right"><template #default="{ row }"><span class="num">{{ row.displacementMetres == null ? '—' : `${Math.round(row.displacementMetres)}m` }}</span></template></el-table-column>
                    <el-table-column label="推断速度" width="86" align="right"><template #default="{ row }"><span class="num">{{ row.inferredSpeedKmh == null ? '—' : `${row.inferredSpeedKmh} km/h` }}</span></template></el-table-column>
                    <el-table-column label="操作" width="62" align="right"><template #default="{ row }"><el-button link type="primary" size="small" :disabled="anomalyIndex(row) < 0" @click="locateAnomaly(row)">定位</el-button></template></el-table-column>
                  </el-table>
                  <div v-else-if="anomalyVerdict === 'clean'" class="anomaly-ok">
                    <b>本单未发现异常</b>
                    <div class="hint">已对 {{ anomalyData.pointCount }} 个有效轨迹点逐点比对下方全部规则，五类异常（漏采／停留／超速／跳点／转场）命中数均为 0，因此不在地图上打点。</div>
                  </div>
                  <div v-else class="anomaly-empty">
                    <b>没有可判定的轨迹</b>
                    <div class="hint">本单尚无已保存的有效轨迹点（0 个），异常规则无从比对，因此这里不给“无异常”结论。先让机手开工上报并归档，再点「重新识别」。</div>
                  </div>
                  <div class="rule-block">
                    <div class="rule-title">本次校验所用判定规则（阈值由后端下发）</div>
                    <div class="rule-chips">
                      <span v-for="r in anomalyRuleList" :key="r.k" class="rule-chip">{{ r.label }} <b>{{ r.value }}</b></span>
                      <span v-if="!anomalyRuleList.length" class="hint">后端未下发规则阈值</span>
                    </div>
                  </div>
                  <div v-for="(w, i) in anomalyData.warnings" :key="i" class="hint">· {{ w }}</div>
                </template>
                <div v-else class="empty">尚未识别，点击「开始识别」按后端规则校验本单有效轨迹</div>
              </el-tab-pane>

              <el-tab-pane label="轨迹修正" name="correction">
                <div class="acct-actions" style="margin-bottom: 8px">
                  <el-button size="small" :loading="corrLoading" @click="retryCorrectionStatus">{{ corrData ? '刷新修正状态' : '查询修正状态' }}</el-button>
                  <span class="hint">GET /trajectory/playback/corrections · 只读，不修改任何归档数据</span>
                </div>
                <el-alert v-if="corrError" :type="corrError.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon style="margin-bottom: 8px"
                  :title="corrError.kind === 'forbidden' ? '无权限：轨迹点级修正查询需 agri:reviewRequest:review 权限' : corrError.message" />
                <template v-else-if="corrData">
                  <div class="calc-list" style="margin-bottom: 10px">
                    <div class="calc-row"><span>归档轨迹点</span><b class="num">{{ corrData.archivePointCount }} 点</b></div>
                    <div class="calc-row"><span>已标记 / 已剔除 / 已恢复</span><b class="num">{{ corrData.markedCount }} / {{ corrData.excludedCount }} / {{ corrData.restoredCount }}</b></div>
                    <div class="calc-row"><span>剔除后分段 / 点位</span><b class="num">{{ corrData.correctedSegmentCount }} 段 / {{ corrData.correctedPointCount }} 点</b></div>
                  </div>
                  <div v-if="corrData.warnings.length" class="hint" style="margin-bottom: 6px">
                    <div v-for="(w, i) in corrData.warnings" :key="i">· {{ w }}</div>
                  </div>
                  <div class="acct-actions" style="margin-bottom: 4px">
                    <span class="formula-title" style="margin: 0">归档轨迹点（原始归档，含未修正）</span>
                    <el-button link type="primary" size="small" style="margin-left: auto" @click="corrShowAllPoints = !corrShowAllPoints">
                      {{ corrShowAllPoints ? '仅看已修正' : `查看全部 ${corrData.archivePoints.length} 点` }}
                    </el-button>
                  </div>
                  <el-table v-if="corrTablePoints.length" :data="corrTablePoints" size="small" style="width: 100%" max-height="220">
                    <el-table-column label="段-点" width="72"><template #default="{ row }"><span class="mono" style="font-size: 11px">#{{ row.segmentIndex + 1 }}-{{ row.pointIndex + 1 }}</span></template></el-table-column>
                    <el-table-column label="状态" width="72"><template #default="{ row }"><span class="tag no-dot" :class="row.action === 'EXCLUDE' ? 'red' : (row.action ? 'amber' : '')">{{ row.actionLabel }}</span></template></el-table-column>
                    <el-table-column label="点位时间(原始)" width="150"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.time || '—' }}</span></template></el-table-column>
                    <el-table-column label="经度(原始)" width="100" align="right"><template #default="{ row }"><span class="num">{{ row.longitude ?? '—' }}</span></template></el-table-column>
                    <el-table-column label="纬度(原始)" width="100" align="right"><template #default="{ row }"><span class="num">{{ row.latitude ?? '—' }}</span></template></el-table-column>
                  </el-table>
                  <div v-else class="empty">{{ corrShowAllPoints ? '后端未返回归档轨迹点' : '该作业单归档点当前均无修正记录（可切换查看全部原始点）' }}</div>
                  <div class="hint" style="font-size: 11px; margin-top: 4px">表中坐标/时间为后端原值、仅作展示；点级修正提交只取 archivePoints[].point 原对象，不使用地图展示点。</div>
                </template>
                <div v-else class="empty">尚未查询。修正状态由后端按归档轨迹实时计算，点击上方按钮读取。</div>

                <div class="acct-actions" style="margin: 12px 0 8px">
                  <el-button size="small" :loading="corrHistoryLoading" :disabled="!detail?.id" @click="retryCorrectionHistory(true)">{{ corrHistory.length ? '刷新修正日志' : '查询修正日志' }}</el-button>
                  <span class="hint">GET /history · 后端游标分页（每页最多 100 条）<template v-if="corrHistoryLoaded"> · 已加载 {{ corrHistory.length }} 条 · {{ corrHistoryComplete ? '完整历史' : '分页未完成，仍有更早记录' }}</template></span>
                </div>
                <el-alert v-if="corrHistoryError" :type="corrHistoryError.kind === 'forbidden' ? 'warning' : 'error'" :closable="false" show-icon style="margin-bottom: 8px"
                  :title="corrHistoryError.kind === 'forbidden' ? '无权限：修正日志查询需 agri:reviewRequest:review 权限' : corrHistoryError.message" />
                <el-table v-if="corrHistory.length" :data="corrHistory" size="small" style="width: 100%" max-height="240">
                <el-table-column label="操作时间" width="150"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.createdAt || '—' }}</span></template></el-table-column>
                <el-table-column label="请求标识" min-width="150"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.requestId || '—' }}</span></template></el-table-column>
                <el-table-column label="动作" width="64"><template #default="{ row }"><span class="tag no-dot" :class="row.action === 'EXCLUDE' ? 'red' : 'amber'">{{ row.actionLabel }}</span></template></el-table-column>
                  <el-table-column label="原因" min-width="140"><template #default="{ row }"><span style="font-size: 11.5px">{{ row.reason || '—' }}</span></template></el-table-column>
                  <el-table-column label="操作人ID" width="76"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.actorId || '—' }}</span></template></el-table-column>
                  <el-table-column label="点位时间" width="130"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.pointTime || '—' }}</span></template></el-table-column>
                </el-table>
                <div v-if="corrHistoryLoaded && !corrHistory.length && !corrHistoryError" class="empty">后端暂无该作业单的修正日志（日志表未初始化时会在此提示错误）</div>
                <div v-if="corrHistoryNextBefore" class="acct-actions" style="margin-top: 6px">
                  <el-button size="small" :loading="corrHistoryLoading" @click="retryCorrectionHistory(false)">加载更早记录（游标 {{ corrHistoryNextBefore }}）</el-button>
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
          <span class="hint" style="margin-right: auto">复核结论记录在复核单；终审通过后可点「采纳主张面积」写入作业单面积，操作全程留痕。</span>
          <el-tag v-if="detail" type="info" effect="plain" round style="margin-right: 4px">
            当前状态：{{ webStatus(detail) }}
          </el-tag>
          <el-button v-if="canArchive" type="primary" :loading="archiveLoading" @click="runArchive">归档并核算</el-button>
          <el-tag v-else-if="hasArchivedWorkorder(detail)" type="success" effect="dark">已归档</el-tag>
          <el-button v-if="canApplyClaimedArea" type="danger" :loading="applyingArea" @click="doApplyClaimedArea">采纳主张面积</el-button>
          <el-button v-if="canSubmitReview" type="warning" :loading="reviewSubmitting" @click="openSubmitReview">提交复核申请</el-button>
          <el-button v-if="canInitialReview" type="danger" plain :disabled="reviewLocked" @click="doReview('reject')">初核驳回</el-button>
          <el-button v-if="canFinalReview" type="danger" :loading="finalLoading" @click="doFinalReview('reject')">终审驳回</el-button>
          <el-button type="info" plain :disabled="reviewLocked" @click="openCorrect">人工修正</el-button>
          <el-button v-if="canInitialReview" type="success" :disabled="reviewLocked" @click="doReview('pass')">初核通过</el-button>
          <el-button v-if="canFinalReview" type="primary" :loading="finalLoading" @click="doFinalReview('pass')">终审通过</el-button>
        </div>
      </div>
    </el-drawer>

    <!-- 提交复核申请：机手异议 → 队长初核 → 管理员终审 的第一步 -->
    <el-dialog v-model="reviewSubmitVisible" title="提交复核申请" width="480px" :close-on-click-modal="false">
      <el-form label-width="96px">
        <el-form-item label="作业单">
          <span class="mono">{{ detail?.id }}</span>
        </el-form-item>
        <el-form-item label="系统面积">
          <span class="num">{{ fmtArea(detail?.effectiveArea) }} 亩</span>
        </el-form-item>
        <el-form-item label="主张面积">
          <el-input v-model="reviewSubmitForm.claimedArea" placeholder="你主张的有效面积（亩，选填）" />
        </el-form-item>
        <el-form-item label="异议原因" required>
          <el-input v-model="reviewSubmitForm.reason" type="textarea" :rows="3"
            placeholder="如：GPS 轨迹漏采，实际作业 40 亩" />
        </el-form-item>
      </el-form>
      <div class="hint-line">
        <el-icon :size="13"><WarningFilled /></el-icon>
        <span>提交后进入「待初核」，由队长初核、管理员终审；复核结果会写入作业单并进入结算候选。</span>
      </div>
      <template #footer>
        <el-button @click="reviewSubmitVisible = false">取消</el-button>
        <el-button type="primary" :loading="reviewSubmitting" @click="doSubmitReview">提交申请</el-button>
      </template>
    </el-dialog>
    <!-- S14.27F-2：轨迹点级人工修正「准备态」。只规划数据结构与交互，不接入 POST /corrections，
         任何按钮都不发送写请求；提交入口保持不可执行，待后续明确授权。 -->
    <el-dialog v-model="correctVisible" title="轨迹点人工修正（准备态 · 暂不可提交）" width="600px" :before-close="handleCorrectBeforeClose">
      <el-alert type="warning" :closable="false" show-icon style="margin-bottom: 12px" title="点级修正 ≠ 面积修改">
        <template #default>
          <div style="font-size: 12px; line-height: 1.7">
            后端没有「直接修正有效面积」的接口。POST /trajectory/playback/corrections 只记录单个归档轨迹点的
            标记(MARK) / 剔除(EXCLUDE) / 恢复(RESTORE)，不会改写已归档面积或面积核算结果。<br />
            面积异议请通过「驳回复核」退回片区重新核算。本弹窗仅准备点级修正的数据结构与交互，
            <b>本轮不接入提交，任何按钮都不会发送写请求</b>。
          </div>
        </template>
      </el-alert>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px" title="权限与业务锁单（以后端为准）">
        <template #default>
          <div style="font-size: 12px; line-height: 1.7">
            · 权限：后端类级 @PreAuthorize('agri:reviewRequest:review') 强制校验；前端禁用/展示仅为交互保护，
            <b>不作为安全判断依据，不绕过后端</b>。<br />
            · 业务锁单：现有 reviewLocked（复核单非待初核）保护保留；但后端源码目前仅排除 status=2 逻辑删除，
            <b>终审 / 结算后是否允许修正尚未由后端确认</b>，接入提交前必须确认。<br />
            · 点位来源：仅用 GET /trajectory/playback/corrections 返回的 archiveSegments 原始归档点，
            <b>不使用地图展示点 / 抽稀点 / 格式化坐标</b>。
          </div>
        </template>
      </el-alert>

      <el-alert v-if="pendingSubmission.status !== 'READY'" :type="pendingAlertType" :closable="false" show-icon style="margin-bottom: 12px"
        :title="`提交状态：${pendingStatusLabel}`">
        <template #default>
          <div style="font-size: 12px; line-height: 1.7">
            {{ pendingSubmission.message }}
            <div v-if="pendingSubmission.requestId" class="mono">requestId：{{ pendingSubmission.requestId }}</div>
            <div v-if="pendingSubmission.localPointKey">本地点位：{{ pendingSubmission.localPointKey }} · {{ pendingSubmission.action }} · {{ pendingSubmission.reason }}</div>
            <div>下一步：{{ pendingNextAction }}</div>
            <el-button v-if="canStartNewCorrectionIntent" size="small" style="margin-top: 6px" @click="startNewCorrectionIntent">开始新的修正意图</el-button>
          </div>
        </template>
      </el-alert>

      <el-form label-width="96px">
        <el-form-item label="作业单"><span class="mono">{{ detail?.id }}</span></el-form-item>
        <el-form-item label="选择轨迹点" required>
          <template v-if="corrData && corrData.archivePoints.length">
            <el-select v-model="correctionDraft.pointKey" filterable clearable :disabled="hasUnconfirmedSubmission" placeholder="从归档原始点中选择（含未修正点）" style="width: 100%">
              <el-option v-for="p in corrData.archivePoints" :key="p.key"
                :label="`#${p.segmentIndex + 1}-${p.pointIndex + 1} · ${p.time || '(无时间)'} · ${p.actionLabel}`" :value="p.key" />
            </el-select>
            <div class="hint" style="font-size: 11px">共 {{ corrData.archivePointCount }} 个原始归档点（含未修正），需先在「轨迹修正」页签查询修正状态。</div>
          </template>
          <div v-else class="hint">尚未取得归档原始点。请先在详情页「轨迹修正」页签点击「查询修正状态」，点位仅取自后端 archiveSegments。</div>
        </el-form-item>

        <!-- 当前点原始信息：位级原样展示，不转换、不格式化；提交唯一来源是 archivePoints[].point -->
        <div v-if="selectedCorrectionPoint" style="border: 1px solid var(--border); border-radius: 6px; padding: 8px 10px; margin: 4px 0 10px">
          <div class="formula-title" style="margin-bottom: 4px">当前点原始信息（提交唯一数据来源，原样）</div>
          <div class="calc-list">
            <div class="calc-row"><span>原始经度 longitude</span><b class="mono">{{ selectedCorrectionPoint.longitude }}</b></div>
            <div class="calc-row"><span>原始纬度 latitude</span><b class="mono">{{ selectedCorrectionPoint.latitude }}</b></div>
            <div class="calc-row"><span>完整时间 time</span><b class="mono" style="font-size: 11px">{{ selectedCorrectionPoint.time }}</b></div>
            <div class="calc-row"><span>当前修正状态</span><b>{{ selectedCorrectionPoint.actionLabel }}</b></div>
          </div>
          <div class="hint" style="font-size: 11px; margin-top: 4px">以上为后端归档原值，仅作展示；提交时直接取该点的 point 原对象，不经任何坐标/时间转换。</div>
        </div>
        <div v-else class="empty" style="margin: 4px 0 10px">未选择轨迹点。</div>

        <el-form-item label="修正动作" required>
          <el-radio-group v-model="correctionDraft.action" :disabled="hasUnconfirmedSubmission">
            <el-radio value="MARK">标记 MARK</el-radio>
            <el-radio value="EXCLUDE">剔除 EXCLUDE</el-radio>
            <el-radio value="RESTORE">恢复 RESTORE</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="修正原因" required>
          <el-input v-model="correctionDraft.reason" type="textarea" :rows="3" maxlength="500" show-word-limit
            :disabled="hasUnconfirmedSubmission" placeholder="1–500 字，必填；与后端 strip() 后 1–500 校验一致" />
          <div class="hint" style="font-size: 11px">当前 {{ correctionDraft.reason.trim().length }}/500 字（去空白后）；后端按 1–500 校验，超长或空白将被拒绝。</div>
        </el-form-item>
        <el-form-item label="请求标识">
          <div>
            <div class="mono" style="font-size: 12px">{{ correctionDraft.requestId || '（未生成）' }}</div>
            <el-button size="small" :disabled="!canLockCorrectionIntent || hasUnconfirmedSubmission || pendingSubmission.status !== 'READY'" @click="lockCorrectionIntent">生成本次操作标识（本地预演）</el-button>
            <div class="hint" style="font-size: 11px; margin-top: 4px">
              每次新操作意图生成 1 个 UUID；同一意图重试复用、不同意图不复用；仅存内存，页面刷新即丢弃，不自动重放。
            </div>
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="requestCloseCorrect">关闭</el-button>
        <!-- 双保险：disabled 恒定不随任何状态变化；submitCorrect 内还有 CORRECTION_SUBMIT_ENABLED=false 硬门控。
             loading 仅绑定提交中状态（本轮门控关闭不会触发）；任何路径都不会执行真实 POST。 -->
        <el-button type="primary" disabled :loading="correctionSubmitting" @click="submitCorrect" title="提交功能待后续明确授权后接入">提交修正（待授权，不可执行）</el-button>
      </template>
    </el-dialog>

    <!-- 归档作业单：把已结束（待核算）单子的暂存点加工成正式有效轨迹并冻结面积 -->
    <el-dialog v-model="archiveVisible" title="归档作业单" width="480px" :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="作业单必须已结束（待核算）。归档会按该单的时间窗、手机号、地块和作业类型取暂存点，生成正式有效轨迹并写入核算面积。" />
      <el-form label-width="88px">
        <el-form-item label="作业单号" required>
          <el-input v-model="archiveOrderId" placeholder="WO-20261209-XXXXXX" clearable @keyup.enter="submitArchive" />
        </el-form-item>
      </el-form>
      <div class="hint" style="font-size: 12px; line-height: 1.7">
        · 归档成功后该单会出现在下方「作业单核算列表」，App 端刷新详情即可看到点数和面积。<br />
        · 同一单重复归档会返回「已归档」，不会重复计算。
      </div>
      <template #footer>
        <el-button :disabled="archiving" @click="archiveVisible = false">取消</el-button>
        <el-button type="primary" :loading="archiving" @click="submitArchive">确认归档</el-button>
      </template>
    </el-dialog>

    <!-- 补录上报面积：机手开工未填上报面积时，由本人或管理员/队长补录，作为差异率核算依据 -->
    <el-dialog v-model="reportAreaVisible" title="补录上报面积" width="420px" :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="上报面积为农户/终端自报的作业面积（亩），归档核算 GPS 实际面积后据此计算差异率。" />
      <el-form label-width="88px">
        <el-form-item label="作业单号">
          <el-input v-model="reportAreaOrderId" disabled />
        </el-form-item>
        <el-form-item label="上报面积" required>
          <el-input-number v-model="reportAreaValue" :min="0.01" :max="100000" :precision="2" :step="1" style="width: 180px" />
          <span class="hint" style="margin-left:8px">亩</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="reportAreaLoading" @click="reportAreaVisible = false">取消</el-button>
        <el-button type="primary" :loading="reportAreaLoading" @click="submitReportArea">确认补录</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheckFilled, Download, InfoFilled, MagicStick, VideoPause, VideoPlay, WarningFilled } from '@element-plus/icons-vue'
import { getWorkorder, listWorkorders, listReviewRequests, submitReviewRequest, applyReviewClaimedArea, reviewWorkorder, finalReviewWorkorder, classifyApiError, previewAccounting, archivedAccounting, archiveWorkorder, recordReportArea, getTrajectoryAnomalies, getTrajectoryPlayback, getTrajectoryCorrections, getTrajectoryCorrectionHistory, applyTrajectoryCorrection, getLand } from '@/services/api'
import { isAdminRole, isAdminUser, isSuperAdmin, isTeamLeader } from '@/stores/permission'
import { useUserStore } from '@/stores/user'
import { optionalNum } from '@/utils/adapter'
import { getAnomalyCount, setAnomalyCount } from '@/utils/anomalyCache'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'
import AmapMap from '@/components/AmapMap.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)
// 异常识别结果缓存（跨路由切换保留；刷新浏览器后重新识别，不伪造历史结论）
function hydrateAnomalyCount(rows) {
  (rows || []).forEach((r) => { r.anomalyCount = getAnomalyCount(r.id) })
}
const loadError = ref(null) // { kind, message } | null —— 区分 403 / 网络异常 / 业务错误
// 详情地图：优先真实高德底图（卫星影像），Key 缺失 / 域名白名单未配 / 网络失败时自动回退内置 SVG 示意图，
// 用户也可手动在两种模式间切换，避免"看着示意图以为没真实地图"。
const AMAP_ENABLED = import.meta.env.VITE_APP_USE_AMAP !== 'false'
const mapMode = ref(AMAP_ENABLED ? 'amap' : 'svg')
const mapBroken = ref(false)
const showRealMap = computed(() => mapMode.value === 'amap' && !mapBroken.value)
function onMapError(e) {
  mapBroken.value = true
  mapMode.value = 'svg'
  ElMessage.warning(`高德底图加载失败，已切回示意图${e?.message ? '：' + e.message : ''}`)
}
function toggleMapMode() {
  if (mapMode.value === 'amap') {
    mapMode.value = 'svg'
    return
  }
  mapBroken.value = false
  mapMode.value = 'amap'
}
const allRows = ref([])
const reviewRequests = ref([])
const reviewSubmitVisible = ref(false)
const reviewSubmitting = ref(false)
const reviewSubmitForm = reactive({ claimedArea: '', reason: '' })
const reviewError = ref(null)
const trajectoryTotal = ref(0)
const trajectoryTruncated = ref(false)
const statusFilter = ref('全部')
const districtHint = '片区筛选暂不支持'
const keyword = ref('')
const page = ref(1)
const pageSize = 8

/* S14.53C-7A（FE-2）：页面级角色门禁（fail-closed）。
 * 有效轨迹（POST /effectiveTrajectory/conditions）后端仅 hasPermi、无数据范围；
 * 复核申请（GET /reviewRequest/list）后端当前无注解。仅 admin 与 team_leader 允许进入
 * 加载流程；finance、未识别角色及角色未加载完成（isAdminUser/isTeamLeader 均 false）
 * 一律零请求。api.js 的 listWorkorders/listReviewRequests/getLand 已加同口径门禁，双层防御。
 * 权限区分：轨迹查询属 trajectory:effective:search，复核写操作属 agri:reviewRequest:review
 * （初核）/ agri:reviewRequest:final（终审），两者不混用——复核按钮仍按 canInitialRole /
 * canFinalRole 显隐，本门禁只收紧“数据加载”，不改变任何写操作权限口径。 */
const adminAll = computed(() => isAdminUser())
const tlUser = computed(() => !adminAll.value && isTeamLeader())
const canLoadWorkorders = computed(() => adminAll.value || tlUser.value)
const roleBlocked = computed(() => !canLoadWorkorders.value)

async function load() {
  // S14.53C-7A（FE-2）：finance/未识别角色/角色未加载 fail-closed，零请求并清空展示态
  if (!canLoadWorkorders.value) {
    allRows.value = []
    reviewRequests.value = []
    trajectoryTotal.value = 0
    trajectoryTruncated.value = false
    loadError.value = null
    reviewError.value = null
    return
  }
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
    hydrateAnomalyCount(allRows.value)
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

// ---- 归档作业单 ----
const archiveVisible = ref(false)
const archiveOrderId = ref('')
const archiving = ref(false)

// ---- 补录上报面积 ----
const reportAreaVisible = ref(false)
const reportAreaOrderId = ref('')
const reportAreaValue = ref(null)
const reportAreaLoading = ref(false)

function openReportArea() {
  if (!detail.value?.id) return
  reportAreaOrderId.value = detail.value.id
  reportAreaValue.value = detail.value.reportedArea ?? null
  reportAreaVisible.value = true
}

async function submitReportArea() {
  if (!reportAreaOrderId.value || reportAreaValue.value == null || reportAreaValue.value <= 0) {
    ElMessage.warning('请填写有效的上报面积')
    return
  }
  reportAreaLoading.value = true
  try {
    await recordReportArea(reportAreaOrderId.value, reportAreaValue.value)
    ElMessage.success('上报面积已补录')
    reportAreaVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '补录失败')
  } finally {
    reportAreaLoading.value = false
  }
}

function openArchiveDialog() {
  archiveOrderId.value = ''
  archiveVisible.value = true
}

async function submitArchive() {
  const id = archiveOrderId.value.trim()
  if (!/^WO-\d{8}-[A-Za-z0-9]+$/i.test(id)) {
    ElMessage.warning('请填写完整作业单号，形如 WO-20261209-XXXXXX')
    return
  }
  if (archiving.value) return
  try {
    await ElMessageBox.confirm(`确认归档作业单 ${id}？归档后轨迹点与面积会被冻结。`, '确认归档', {
      confirmButtonText: '确认归档',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  archiving.value = true
  try {
    const res = await archiveWorkorder(id)
    const area = res?.areaMu ?? res?.data?.areaMu
    const already = res?.alreadyArchived ?? res?.data?.alreadyArchived
    ElMessage.success(
      already
        ? `该单此前已归档${area != null ? `，归档面积 ${area} 亩` : ''}`
        : `归档成功${area != null ? `，核算面积 ${area} 亩` : ''}`
    )
    archiveVisible.value = false
    await reload()
  } catch (e) {
    ElMessage.error(e?.message || '归档失败，请检查单号与单据状态')
  } finally {
    archiving.value = false
  }
}
const alertType = computed(() => (loadError.value?.kind === 'forbidden' ? 'warning' : 'error'))
// S14.53C-7A（FE-2）：不再在 setup 阶段无条件加载；挂载后按角色门禁决定是否发起请求
onMounted(() => {
  if (canLoadWorkorders.value) load()
})

function reviewFor(trajectoryInfoId) {
  return reviewRequests.value.find((r) => r.trajectoryInfoId === trajectoryInfoId) || null
}
function hasArchivedWorkorder(w) {
  // 已核算只认后端正式归档标记（归档流程写入正式面积）；暂存预估（estimateArea）不改变待核算状态
  return w?.id?.startsWith('WO-') && w.archived === true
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
  if (w.paused) return '已暂停'
  if (hasArchivedWorkorder(w)) return '已核算'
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
  const reported = list.reduce((s, w) => s + (Number.isFinite(w.reportedArea) ? w.reportedArea : 0), 0)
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
    reported: +reported.toFixed(1),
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
  const head = ['作业单号', '作业地点', '作业类型', '开始时间', '时长(分钟)', '上报面积(亩)', 'GPS实际面积(亩)', '差异率(%)', '异常数', '状态']
  const rows = filtered.value.map((w) => [
    w.id, w.location || '', w.type, w.startAt,
    Number.isFinite(w.duration) ? Math.round(w.duration) : '',
    fmtArea(w.reportedArea), fmtArea(w.effectiveArea), fmtDiffRate(w.diffRate),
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
/* ---------- 异常识别（后端 /trajectory/playback/anomalies，只读） ----------
 * 图上的异常标记优先用事件自带坐标落点；只有缺坐标时才用分段下标换算，
 * 换算基准取「当前展示的轨迹」（含滤波），否则下标会对不上。
 */
const ANOMALY_SHORT = {
  GAP: '漏采',
  ARCHIVE_GAP: '归档断点',
  STOP: '停留',
  OVERSPEED: '超速',
  GPS_SPIKE: '跳点',
  TRANSFER_CANDIDATE: '转场'
}
const anomalyCount = computed(() => (
  anomalyData.value ? anomalyData.value.events.length : (detail.value?.anomalyCount ?? null)
))
// 三态：有异常 / 已逐点校验且无异常 / 没有可用轨迹（不能下“无异常”结论）
const anomalyVerdict = computed(() => {
  const d = anomalyData.value
  if (d) {
    if (d.events.length) return 'bad'
    return d.pointCount > 0 ? 'clean' : 'empty'
  }
  return typeof detail.value?.anomalyCount === 'number' ? 'clean' : 'unknown'
})
const anomalyBlocked = computed(() => roleBlocked.value)
// 分段起点：breakBefore[i] 表示第 i 个点开始新分段
const trackSegmentOffsets = computed(() => {
  const n = displayTrack.value.length
  const breaks = [...new Set(displayBreakBefore.value)].filter((i) => i > 0 && i < n).sort((a, b) => a - b)
  return [0, ...breaks]
})
function anomalyIndex(e) {
  const useSpike = Number.isInteger(e.spikePointIndex)
  const seg = useSpike ? e.spikeSegmentIndex : e.startSegmentIndex
  const idx = useSpike ? e.spikePointIndex : e.startPointIndex
  if (!Number.isInteger(seg) || !Number.isInteger(idx)) return -1
  const base = trackSegmentOffsets.value[seg]
  if (!Number.isFinite(base)) return -1
  const flat = base + idx
  return flat >= 0 && flat < displayTrack.value.length ? flat : -1
}
const mapAnomalies = computed(() => {
  const data = anomalyData.value
  if (!data) return []
  const seen = new Set()
  const out = []
  for (const e of data.events) {
    const index = anomalyIndex(e)
    const lng = Number(e.spikeLongitude ?? e.startLongitude)
    const lat = Number(e.spikeLatitude ?? e.startLatitude)
    const hasCoord = Number.isFinite(lng) && Number.isFinite(lat) && !(lng === 0 && lat === 0)
    if (!hasCoord && index < 0) continue
    const key = index >= 0 ? `#${index}` : `${lng},${lat}`
    if (seen.has(key)) continue
    seen.add(key)
    out.push({ point: index, type: ANOMALY_SHORT[e.kind] || e.label || '异常', lng: hasCoord ? lng : null, lat: hasCoord ? lat : null })
  }
  return out
})
// 规则阈值一律用后端下发值，前端不写死
const anomalyRuleList = computed(() => {
  const r = anomalyData.value?.rules
  if (!r) return []
  const n = (v) => (Number.isFinite(Number(v)) ? Number(v) : null)
  const rows = [
    { k: 'gap', label: '时间断点', value: n(r.gapSeconds) === null ? null : `> ${n(r.gapSeconds)}s` },
    { k: 'stop', label: '异常停留', value: n(r.stopSeconds) === null ? null : `≥ ${n(r.stopSeconds)}s 且半径 ≤ ${n(r.stopRadiusMetres) ?? '—'}m` },
    { k: 'over', label: '推断超速', value: n(r.overspeedKmh) === null ? null : `> ${n(r.overspeedKmh)} km/h` },
    { k: 'spike', label: '定位跳点', value: n(r.spikeLegMinMetres) === null ? null : `腿长 ≥ ${n(r.spikeLegMinMetres)}m 且折返 ≤ ${n(r.spikeReturnRadiusMetres) ?? '—'}m` },
    { k: 'transfer', label: '疑似转场', value: n(r.transferMetres) === null ? null : `出界 ≥ ${n(r.transferMetres)}m` }
  ]
  return rows.filter((x) => x.value)
})
const maxIndex = computed(() => Math.max(displayTrack.value.length - 1, 0))
// 终审通过、且有主张面积、且与当前有效面积不同 → 允许管理员显式采纳
const canApplyClaimedArea = computed(() => {
  const d = detail.value
  if (!d || d.id?.startsWith('WO-') !== true) return false
  if (!(isSuperAdmin() || isAdminRole())) return false
  const r = reviewFor(d.id)
  if (!r || r.status !== 3) return false
  const claimed = Number(r.claimedArea)
  if (!Number.isFinite(claimed) || claimed <= 0) return false
  return Math.abs(claimed - Number(d.effectiveArea || 0)) > 0.001
})
const applyingArea = ref(false)
async function doApplyClaimedArea() {
  const d = detail.value
  const r = d ? reviewFor(d.id) : null
  if (!d || !r) return
  try {
    await ElMessageBox.confirm(
      `确认采纳机手主张的 ${r.claimedArea} 亩？\n\n当前有效面积 ${fmtArea(d.effectiveArea)} 亩，采纳后将改写为该面积；\n已生成的历史结算单不会自动重算。`,
      '采纳主张面积', { type: 'warning', confirmButtonText: '确认采纳', cancelButtonText: '取消' })
  } catch { return }
  applyingArea.value = true
  try {
    await applyReviewClaimedArea(r.id)
    ElMessage.success('已采纳主张面积，作业单有效面积已更新')
    await load()
    const target = allRows.value.find((w) => w.id === d.id)
    if (target) detail.value = target
  } catch (error) {
    ElMessage.error('采纳失败：' + (error?.message || error?.payload?.msg || '未知错误'))
  } finally {
    applyingArea.value = false
  }
}
// 还没有复核申请、且作业单已核算（或已归档）时才显示「提交复核申请」
const canSubmitReview = computed(() => {
  const d = detail.value
  if (!d || !canLoadWorkorders.value) return false
  if (!d.id?.startsWith('WO-')) return false
  if (reviewFor(d.id)) return false
  const status = webStatus(d)
  return ['已核算', '待核算'].includes(status) || hasArchivedWorkorder(d)
})
function openSubmitReview() {
  reviewSubmitForm.claimedArea = ''
  reviewSubmitForm.reason = ''
  reviewSubmitVisible.value = true
}
async function doSubmitReview() {
  const d = detail.value
  if (!d) return
  if (!reviewSubmitForm.reason.trim()) {
    ElMessage.warning('请填写异议原因')
    return
  }
  if (reviewSubmitting.value) return
  reviewSubmitting.value = true
  try {
    await submitReviewRequest(d.id, reviewSubmitForm.claimedArea, reviewSubmitForm.reason)
    ElMessage.success('复核申请已提交，状态：待初核')
    reviewSubmitVisible.value = false
    await load()
    const target = allRows.value.find((w) => w.id === d.id)
    if (target) detail.value = target
  } catch (error) {
    ElMessage.error('提交复核申请失败：' + (error?.message || error?.payload?.msg || '未知错误'))
  } finally {
    reviewSubmitting.value = false
  }
}
const reviewLocked = computed(() => {
  const r = detail.value ? reviewFor(detail.value.id) : null
  if (!r) return false
  // 后端只允许 status=0 的复核单初核；终态与已初核的单据再次提交会被后端拒绝
  return r.status !== 0
})
// 终审入口（S14.53C-5C 收敛）：仅正式 admin（公司管理员兼技术超管）。
// 后端 ReviewRequestController.final 注解仍为 hasAnyRoles('admin,company_admin')（后端待收敛，本轮不改后端），
// 前端不再放行非正式 company_admin；userId=1 / 持 *:*:* 由 isSuperAdmin() 兼容，不改变 admin 既有权限。
// Service 再校验 status=1；终审不依赖 agri:reviewRequest:review（该标识属于点级修正接口）。
// 前端仅做入口显隐，安全边界仍由后端 @PreAuthorize + Service 校验决定。
const canFinalRole = computed(() => isSuperAdmin() || isAdminRole())
const finalLoading = ref(false)
const canFinalReview = computed(() => {
  const r = detail.value ? reviewFor(detail.value.id) : null
  return canFinalRole.value && !!r && r.status === 1
})
// 初审入口（S14.53C-5C 新增）：仅 admin + team_leader；finance 不显示初审操作。
// 后端 ReviewRequestController.initial 注解为 hasAnyRoles('admin,company_admin,team_leader')，
// Service 仅接受 status=0；前端收敛为正式角色并显式绑定 status=0，安全边界仍在后端。
const canInitialRole = computed(() => isSuperAdmin() || isAdminRole() || isTeamLeader())
const canInitialReview = computed(() => {
  const r = detail.value ? reviewFor(detail.value.id) : null
  return canInitialRole.value && !!r && r.status === 0
})

/* ---------- 轨迹核算与回放（S13.6，全部只读） ---------- */
const acctWidth = ref(300)
const acctLoading = ref(false)
const acctError = ref('')
const acctResult = ref(null)
const archiveLoading = ref(false)
const userStore = useUserStore()
const canArchive = computed(() => {
  const d = detail.value
  return canLoadWorkorders.value &&
    (isSuperAdmin() || userStore.permissions?.includes('trajectory:effective:generate')) &&
    d?.id?.startsWith('WO-') && Number.isFinite(Date.parse(d.endAt)) &&
    d.effectiveArea == null
})
const anomalyLoading = ref(false)
const anomalyError = ref('')
const anomalyData = ref(null)
const replayLoading = ref(false)
/* 轨迹修正只读查询（S14.27E）：状态与日志分两组状态管理，均按需加载 */
const corrLoading = ref(false)
const corrError = ref(null) // classifyApiError 结构 { kind, message } | null
const corrData = ref(null)
const corrHistoryLoading = ref(false)
const corrHistoryError = ref(null)
const corrHistory = ref([])
const corrHistoryNextBefore = ref(null)
const corrHistoryLoaded = ref(false)
/* S14.27F-7E：日志分页的可确认性标记。
 * corrHistoryScopeTrajectoryId —— 最近一次成功 GET /history 的 trajectoryId（后端按 trajectory_id 过滤，
 *   返回事件必属该单）；确认条件要求它与 pendingSubmission.trajectoryId 一致，防止跨单误确认。
 * corrHistoryComplete —— 最近一次成功分页后 nextBefore 为空即视为"完整历史已加载"；
 *   分页未完成时找不到目标事件只能提示继续翻页，不得解除未确认状态、不得允许重新 POST。 */
const corrHistoryScopeTrajectoryId = ref(null)
const corrHistoryComplete = ref(false)
/* S14.27F-2：archivePoints 现在保留全部原始归档点（含未修正）。
 * 默认只渲染已修正点，避免上千点一次性铺开；可切换查看全部原始点点位。 */
const corrShowAllPoints = ref(false)
const corrTablePoints = computed(() => {
  const list = corrData.value?.archivePoints || []
  return corrShowAllPoints.value ? list : list.filter((p) => p.action)
})

/* ---------- S14.27F-2/F-7A 轨迹点级人工修正「准备态 + 提交链路准备」 ----------
 * 目标：准备数据结构、交互与完整提交链路代码，但真实写操作保持关闭。
 * 硬约束：
 *   1) 提交按钮恒 disabled（模板中已固定 disabled）；submitCorrect 内 CORRECTION_SUBMIT_ENABLED=false 硬门控，
 *      默认不执行 applyTrajectoryCorrection；任何按钮/快捷键/watch/生命周期/自动任务都不得触发 POST。
 *   2) S14.27F-7A 已 import applyTrajectoryCorrection 并实现完整提交逻辑，但仅作为"待授权代码"存在：
 *      硬门控关闭时第一行即返回，绝不发请求；后续需明确授权才由人工开启开关。
 *   3) requestId 只在「一次新的用户操作意图」时生成；同一次意图重试复用、不同意图不复用；
 *      仅存内存（不写 sessionStorage/localStorage），页面刷新即丢弃，绝不自动重放；
 *      超时/结果不确定时保留原 requestId，不自动生成新 ID 盲目重试。
 *   4) 点位与坐标/时间只取自 getTrajectoryCorrections() 的 archivePoints[].point（后端原始归档点），
 *      不使用地图展示点 / 抽稀点 / 格式化坐标，避免后端 409。
 *   5) 后端权限 agri:reviewRequest:review 由后端强制校验；前端不做安全判断、不绕过。
 *   6) 业务锁单规则待后端确认；现有 reviewLocked 保护保留不动。
 */
const CORRECTION_DRAFT_DEFAULT = () => ({ pointKey: '', action: 'MARK', reason: '', requestId: '', intentFingerprint: '' })
const correctVisible = ref(false)
const correctionDraft = reactive(CORRECTION_DRAFT_DEFAULT())

/* ---------- S14.27F-7C 提交状态机与安全恢复 ---------- */
const CORRECTION_STATUS = Object.freeze({
  READY: 'READY',
  POSTING: 'POSTING',
  POST_SUCCESS_REFRESH_FAILED: 'POST_SUCCESS_REFRESH_FAILED',
  TIMEOUT_UNKNOWN: 'TIMEOUT_UNKNOWN',
  CONFIRMED: 'CONFIRMED',
  FAILED: 'FAILED'
})
const UNCONFIRMED_CORRECTION_STATUSES = new Set([
  CORRECTION_STATUS.POSTING,
  CORRECTION_STATUS.POST_SUCCESS_REFRESH_FAILED,
  CORRECTION_STATUS.TIMEOUT_UNKNOWN
])
const PENDING_SUBMISSION_DEFAULT = () => ({
  status: CORRECTION_STATUS.READY,
  trajectoryId: null,
  localPointKey: '',
  pointKey: '', // 后端 SHA-256 pointKey，由原始 point 计算，不依赖 corrData
  point: null,
  requestId: '',
  action: '',
  reason: '',
  intentFingerprint: '',
  event: null,
  message: '',
  error: null,
  responseValidationError: null,
  statusRefreshOk: false,
  historyRefreshOk: false
})
const pendingSubmission = reactive(PENDING_SUBMISSION_DEFAULT())
const hasUnconfirmedSubmission = computed(() => UNCONFIRMED_CORRECTION_STATUSES.has(pendingSubmission.status))
const canStartNewCorrectionIntent = computed(() =>
  pendingSubmission.status === CORRECTION_STATUS.CONFIRMED || pendingSubmission.status === CORRECTION_STATUS.FAILED
)
const pendingStatusLabel = computed(() => ({
  READY: 'READY · 等待提交',
  POSTING: 'POSTING · POST 发送中',
  POST_SUCCESS_REFRESH_FAILED: 'POST_SUCCESS_REFRESH_FAILED · 提交已成功但刷新失败',
  TIMEOUT_UNKNOWN: 'TIMEOUT_UNKNOWN · 超时/网络中断，结果不确定',
  CONFIRMED: 'CONFIRMED · 提交已确认',
  FAILED: 'FAILED · 提交已明确失败'
})[pendingSubmission.status] || pendingSubmission.status)
const pendingAlertType = computed(() => ({
  READY: 'info',
  POSTING: 'info',
  POST_SUCCESS_REFRESH_FAILED: 'warning',
  TIMEOUT_UNKNOWN: 'warning',
  CONFIRMED: 'success',
  FAILED: 'error'
})[pendingSubmission.status] || 'info')
const pendingNextAction = computed(() => ({
  READY: '可生成 requestId 并提交；真实提交仍待授权开启。',
  POSTING: '等待 POST 响应；不要关闭弹窗、切换作业单或离开页面。',
  POST_SUCCESS_REFRESH_FAILED: '仅在「轨迹修正」页签重试 GET 刷新（含「加载更早记录」翻页核对）；禁止重复 POST。',
  TIMEOUT_UNKNOWN: '结果不确定；仅重试 GET 并逐页核对日志中的 requestId（分页未完成时请继续加载更早记录），禁止更换 requestId 或重复 POST。',
  CONFIRMED: '已确认；点击「开始新的修正意图」后重新选择点位并生成 requestId。',
  FAILED: '已明确失败；调整点位/动作/原因后重新生成 requestId，或点击「开始新的修正意图」。'
})[pendingSubmission.status] || '无可用操作提示。')

function resetPendingSubmission() {
  Object.assign(pendingSubmission, PENDING_SUBMISSION_DEFAULT())
}
function setPendingStatus(status, message, extra = {}) {
  pendingSubmission.status = status
  pendingSubmission.message = message
  Object.assign(pendingSubmission, extra)
}
function setRefreshFailureMessage(kind, error) {
  const reason = error?.message || '未知错误'
  if (pendingSubmission.status === CORRECTION_STATUS.TIMEOUT_UNKNOWN) {
    pendingSubmission.message = `POST 结果不确定；${kind} GET 刷新失败：${reason}。禁止重复 POST，仅可重试 GET。`
  } else {
    pendingSubmission.message = `修正已提交；${kind} GET 刷新失败：${reason}。禁止重复 POST，仅可重试 GET。`
  }
}

/** 选中点的原始归档点对象；提交后即使 corrData 被刷新/清空，也回退到 pendingSubmission 的独立快照。 */
const selectedCorrectionPoint = computed(() => {
  const key = correctionDraft.pointKey
  if (!key) return null
  const fromData = corrData.value?.archivePoints?.find((p) => p.key === key)
  if (fromData) return fromData
  if (pendingSubmission.localPointKey === key && pendingSubmission.point) {
    const p = pendingSubmission.point
    return {
      key,
      point: p,
      longitude: p.longitude,
      latitude: p.latitude,
      time: p.time,
      action: pendingSubmission.event?.action || null,
      actionLabel: '已锁定提交快照'
    }
  }
  return null
})

/** 一次操作意图的指纹：作业单 + 点位 + 动作 + 去空白后的原因。
 *  后端幂等重放校验会比对 actorId/pointKey/action/reason，任一变化都视为不同操作，不能复用 requestId。 */
function correctionIntentFingerprint() {
  return [detail.value?.id || '', correctionDraft.pointKey, correctionDraft.action, correctionDraft.reason.trim()].join('|')
}
const correctionReasonValid = computed(() => {
  const n = correctionDraft.reason.trim().length
  return n >= 1 && n <= 500
})
const canLockCorrectionIntent = computed(() =>
  !!selectedCorrectionPoint.value && ['MARK', 'EXCLUDE', 'RESTORE'].includes(correctionDraft.action) && correctionReasonValid.value
)

/** Java Double.toHexString 等价格式：0x1.<fraction>p<exp>；用于复算后端 pointKey。 */
function javaDoubleToHexString(value) {
  const n = Number(value)
  if (!Number.isFinite(n)) return ''
  if (n === 0) return Object.is(n, -0) ? '-0x0.0p0' : '0x0.0p0'
  const buffer = new ArrayBuffer(8)
  const view = new DataView(buffer)
  view.setFloat64(0, n, false)
  const bits = (BigInt(view.getUint32(0)) << 32n) | BigInt(view.getUint32(4))
  const negative = (bits >> 63n) === 1n
  const exponentBits = Number((bits >> 52n) & 0x7ffn)
  const fractionBits = bits & 0xfffffffffffffn
  const leading = exponentBits === 0 ? '0' : '1'
  const exponent = exponentBits === 0 ? -1022 : exponentBits - 1023
  const fraction = fractionBits.toString(16).padStart(13, '0').replace(/0+$/, '') || '0'
  return `${negative ? '-' : ''}0x${leading}.${fraction}p${exponent}`
}

/** 复算后端 pointKey = SHA256(time|Double.toHexString(lng)|Double.toHexString(lat))。
 *  浏览器不支持 WebCrypto 时返回空串，提交前置校验会阻止 POST，不伪造校验通过。 */
async function computeBackendPointKey(point) {
  if (!point || !Number.isFinite(point.longitude) || !Number.isFinite(point.latitude) || !point.time) return ''
  if (!globalThis.crypto?.subtle || !globalThis.TextEncoder) return ''
  const value = `${String(point.time)}|${javaDoubleToHexString(point.longitude)}|${javaDoubleToHexString(point.latitude)}`
  const digest = await globalThis.crypto.subtle.digest('SHA-256', new TextEncoder().encode(value))
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('')
}

async function buildPendingSnapshot({ trajectoryId, point, requestId, action, reason }) {
  const backendPointKey = await computeBackendPointKey(point)
  return {
    status: CORRECTION_STATUS.READY,
    trajectoryId,
    localPointKey: correctionDraft.pointKey,
    pointKey: backendPointKey,
    point: { longitude: point.longitude, latitude: point.latitude, time: point.time },
    requestId,
    action,
    reason,
    intentFingerprint: correctionIntentFingerprint(),
    event: null,
    message: '已锁定独立提交快照，尚未发出 POST。',
    error: null,
    responseValidationError: null,
    statusRefreshOk: false,
    historyRefreshOk: false
  }
}

function verifyCorrectionEvent(event, snapshot) {
  const problems = []
  if (!event?.id) problems.push('Event.id 缺失')
  if (!event?.requestId || event.requestId !== snapshot.requestId) problems.push('Event.requestId 与快照不一致')
  if (!snapshot.pointKey) problems.push('无法计算后端 pointKey（浏览器不支持 SHA-256），不能确认')
  else if (!event?.pointKey || event.pointKey !== snapshot.pointKey) problems.push('Event.pointKey 与快照不一致')
  return { ok: problems.length === 0, problems }
}

function tryConfirmPendingFromRefresh() {
  if (!hasUnconfirmedSubmission.value || pendingSubmission.status === CORRECTION_STATUS.POSTING) return
  if (!pendingSubmission.statusRefreshOk || !pendingSubmission.historyRefreshOk) return
  // S14.27F-7E：确认依据必须来自同一作业单的日志，跨单日志不能作为确认依据
  if (corrHistoryScopeTrajectoryId.value !== pendingSubmission.trajectoryId) {
    pendingSubmission.message = '已加载的修正日志不属于待确认的作业单，不能作为确认依据；请先刷新该作业单的修正日志（禁止重复 POST）。'
    return
  }
  // 五要素比对：trajectoryId + requestId + pointKey + action + reason，全部一致才可确认
  const matched = corrHistory.value.find((e) =>
    e.requestId && e.requestId === pendingSubmission.requestId
    && e.trajectoryId === pendingSubmission.trajectoryId
  )
  if (!matched) {
    const n = corrHistory.value.length
    if (!corrHistoryComplete.value) {
      // 分页未完成：还有更早记录未核对，只能继续翻页，绝不据此判定失败或允许重新 POST
      pendingSubmission.message = pendingSubmission.status === CORRECTION_STATUS.TIMEOUT_UNKNOWN
        ? `GET 已刷新，但日志分页未完成（已加载 ${n} 条，仍有更早记录未核对）；POST 结果仍不确定，请继续「加载更早记录」核对，禁止重复 POST。`
        : `GET 已刷新，但日志分页未完成（已加载 ${n} 条，仍有更早记录未核对）；提交结果未确认，请继续核对，禁止重复 POST。`
      return
    }
    if (!n) {
      // 空结果：不得仅凭一次空历史解除 TIMEOUT_UNKNOWN / 判定失败
      pendingSubmission.message = pendingSubmission.status === CORRECTION_STATUS.TIMEOUT_UNKNOWN
        ? 'GET 已刷新，该作业单当前没有任何修正日志；POST 结果仍不确定（可能落库延迟或写库失败），不得据空结果重新 POST，仅可稍后重试 GET。'
        : 'GET 已刷新，该作业单当前没有任何修正日志；提交结果未确认，禁止重复 POST，请人工核对。'
      return
    }
    pendingSubmission.message = pendingSubmission.status === CORRECTION_STATUS.TIMEOUT_UNKNOWN
      ? `GET 已刷新，完整历史（${n} 条）中未找到同一 requestId 的记录；POST 结果仍不确定，禁止重复 POST，仅可稍后重试 GET 或人工核对后端。`
      : `GET 已刷新，完整历史（${n} 条）中未找到同一 requestId 的记录；提交结果未确认，禁止重复 POST，请人工核对。`
    return
  }
  const keyOk = !!matched.pointKey && matched.pointKey === pendingSubmission.pointKey
  const actionOk = matched.action === pendingSubmission.action
  const reasonOk = matched.reason === pendingSubmission.reason
  const trajOk = matched.trajectoryId === pendingSubmission.trajectoryId
  if (!trajOk || !keyOk || !actionOk || !reasonOk) {
    pendingSubmission.message = 'GET 日志中 requestId 存在，但 trajectoryId/pointKey/动作/原因与快照不完全一致；结果未确认，禁止重复 POST。'
    return
  }
  setPendingStatus(CORRECTION_STATUS.CONFIRMED, 'GET 刷新已确认日志中存在匹配的 trajectoryId、requestId、pointKey、动作与原因，提交结果已确认。', {
    event: matched,
    responseValidationError: null
  })
}

function isTrackingCorrectionRefresh() {
  return pendingSubmission.status === CORRECTION_STATUS.POSTING
    || pendingSubmission.status === CORRECTION_STATUS.POST_SUCCESS_REFRESH_FAILED
    || pendingSubmission.status === CORRECTION_STATUS.TIMEOUT_UNKNOWN
}

async function retryCorrectionStatus() {
  const res = await loadCorrections()
  if (isTrackingCorrectionRefresh()) {
    pendingSubmission.statusRefreshOk = res.ok
    if (!res.ok) setRefreshFailureMessage('状态', res.error)
    tryConfirmPendingFromRefresh()
  }
  return res
}

async function retryCorrectionHistory(reset = true) {
  const res = await loadCorrectionsHistory(reset)
  // S14.27F-7E：追加分页（reset=false）成功后同样触发确认核对——
  // 目标事件可能在第 100 条之后，只有翻页后继续核对才能完成 TIMEOUT_UNKNOWN 的恢复。
  if (isTrackingCorrectionRefresh()) {
    pendingSubmission.historyRefreshOk = res.ok
    if (!res.ok) setRefreshFailureMessage('日志', res.error)
    tryConfirmPendingFromRefresh()
  }
  return res
}

/** 生成 36 位标准 UUID（后端 UUID.fromString + length==36 校验）。仅本地使用，非网络请求。 */
function newCorrectionRequestId() {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID()
  const bytes = new Uint8Array(16)
  if (globalThis.crypto?.getRandomValues) globalThis.crypto.getRandomValues(bytes)
  else for (let i = 0; i < 16; i++) bytes[i] = Math.floor(Math.random() * 256)
  bytes[6] = (bytes[6] & 0x0f) | 0x40
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

/** 用户显式「锁定一次操作意图」时才生成 requestId；未确认结果与终态结果未重置时禁止复用。 */
function lockCorrectionIntent() {
  if (hasUnconfirmedSubmission.value) {
    ElMessage.warning('存在未确认提交结果，禁止修改或复用 requestId。')
    return
  }
  if (pendingSubmission.status !== CORRECTION_STATUS.READY) {
    ElMessage.warning('请先点击「开始新的修正意图」，再生成新的 requestId。')
    return
  }
  if (!canLockCorrectionIntent.value) return
  const fp = correctionIntentFingerprint()
  if (correctionDraft.requestId && correctionDraft.intentFingerprint === fp) {
    ElMessage.info('同一操作意图，复用已生成的 requestId（未发送任何请求）')
    return
  }
  correctionDraft.requestId = newCorrectionRequestId()
  correctionDraft.intentFingerprint = fp
  ElMessage.info('已为本次操作意图生成 requestId（仅内存，不持久化、不自动重放；提交未开放）')
}

/** 未确认结果时禁止意图变化；终态结果下意图变化才重置为 READY。 */
watch(
  () => [detail.value?.id, correctionDraft.pointKey, correctionDraft.action, correctionDraft.reason],
  () => {
    if (hasUnconfirmedSubmission.value) return
    const fp = correctionIntentFingerprint()
    if (correctionDraft.requestId && correctionDraft.intentFingerprint !== fp) {
      correctionDraft.requestId = ''
      correctionDraft.intentFingerprint = ''
    }
    if (pendingSubmission.status !== CORRECTION_STATUS.READY) resetPendingSubmission()
  }
)

function startNewCorrectionIntent() {
  if (hasUnconfirmedSubmission.value) return
  Object.assign(correctionDraft, CORRECTION_DRAFT_DEFAULT())
  resetPendingSubmission()
  ElMessage.info('已重置为新的修正意图；请重新选择点位并生成 requestId。')
}

function openCorrect() {
  if (hasUnconfirmedSubmission.value) {
    correctVisible.value = true
    ElMessage.warning('存在未确认提交结果，已保留原快照；请先按页面提示仅重试 GET 刷新。')
    return
  }
  // READY 状态每次打开重置草稿；CONFIRMED/FAILED 保留结果与草稿供核对。
  if (pendingSubmission.status === CORRECTION_STATUS.READY) {
    Object.assign(correctionDraft, CORRECTION_DRAFT_DEFAULT())
  }
  correctVisible.value = true
}

async function confirmUnconfirmedOperation(actionLabel, willClear) {
  if (pendingSubmission.status === CORRECTION_STATUS.POSTING) {
    ElMessage.warning('POST 正在发送，不能关闭、切换或离开，请等待响应。')
    return false
  }
  if (!hasUnconfirmedSubmission.value) return true
  const suffix = willClear
    ? '继续后内存中的 pendingSubmission 将被清除且不会持久化；请确认已记录 requestId 后再继续。'
    : '该操作不会清除内存快照；请按页面提示仅重试 GET。'
  try {
    await ElMessageBox.confirm(
      `存在未确认的轨迹修正提交（${pendingStatusLabel.value}，requestId ${pendingSubmission.requestId || '—'}）。${actionLabel}。${suffix}`,
      '未确认提交结果',
      { type: 'warning', confirmButtonText: '我已记录并继续', cancelButtonText: '留在当前页' }
    )
    return true
  } catch {
    return false
  }
}

async function requestCloseCorrect() {
  if (!(await confirmUnconfirmedOperation('关闭修正弹窗', false))) return
  correctVisible.value = false
}
function handleCorrectBeforeClose(done) {
  confirmUnconfirmedOperation('关闭修正弹窗', false).then((ok) => { if (ok) done() })
}
function handleDetailBeforeClose(done) {
  confirmUnconfirmedOperation('关闭作业单详情', false).then((ok) => { if (ok) done() })
}
async function guardUnconfirmedAction(actionLabel) {
  return confirmUnconfirmedOperation(actionLabel, true)
}
function handleBeforeUnload(event) {
  if (!hasUnconfirmedSubmission.value) return
  event.preventDefault()
  event.returnValue = ''
}
onMounted(() => window.addEventListener('beforeunload', handleBeforeUnload))
onBeforeRouteLeave(async () => {
  if (!(await guardUnconfirmedAction('离开当前页面'))) return false
  return true
})

/* ===== 真实写操作硬门控（S14.27F-7A/F-7C）=====
 * 默认 false：任何路径（按钮/快捷键/watch/生命周期/自动任务）都不得执行 applyTrajectoryCorrection。
 * F-7C 额外要求：只有 READY 状态才允许进入提交准备；未确认状态一律禁止 POST。
 */
const CORRECTION_SUBMIT_ENABLED = false
const correctionSubmitting = ref(false)

/** 提交错误分类（S14.27F-7G 修订：严格区分 HTTP status 与 AjaxResult body code）。
 *  request.js 错误契约：
 *  - HTTP 层错误（!res.ok，request.js:135-146）：err.status=HTTP状态（非200），err.code=payload?.code ?? res.status
 *    —— code 会被网关 body 污染，不可作为业务码依据。
 *  - 业务层错误（HTTP 200 + body code≠200，request.js:185-190 与 401 专属分支 :175-184）：
 *    err.status=res.status（恒为 200），err.code=jsonObject.code（真实 AjaxResult 业务码）。
 *  因此「err.status===200 && err.code 为有限数字」是后端 AjaxResult 业务错误的唯一可靠判别式。
 *
 *  FAILED 白名单（仅 HTTP 200 + body code，源码可证发生在 append 之前）：
 *  - 503：TrajectoryCorrectionService.apply() 中 requireOrder→ensureTable→lockOrder 均在 append 之前，
 *    ensureTable 是全后端唯一 503 源（:127），未执行任何写入。
 *  - 401：AuthenticationEntryPointImpl / token 校验（过滤器层，controller 之前）。
 *  - 403：@PreAuthorize（controller 方法前）或 lockOrder 数据归属校验（append 前）。
 *  - 409：归档无此点 / 已剔除需先恢复 / verifyReplay（:56/:58/:69）。
 *    【理论风险】verifyReplay 在 append 之后调用（apply :62），若其抛 409 则写入已发生；
 *    但源码证明该路径不可达（插入值即请求值、同事务、唯一约束，读取异常抛 500 而非 409），
 *    此处按后端明确拒绝处理，F-8 运行态验证时需留意。
 *
 *  其余一切（HTTP 408/429/502/503/504/其他 5xx、其他 4xx 如 400/404/408/429——来源无法证明未写入、
 *  无状态码、响应格式异常、未知业务码）一律 uncertain=true → TIMEOUT_UNKNOWN：
 *  保留原 requestId，禁止修改意图、生成新 requestId 或重复 POST，仅可重试 GET 后核对。 */
function classifyCorrectionSubmitError(err) {
  if (err?.timeout) return { kind: 'timeout', uncertain: true, message: '提交请求超时（15 秒），POST 结果不确定；已保留原 requestId，禁止重复提交。' }
  if (err?.raw || /连接异常/.test(err?.message || '')) return { kind: 'network', uncertain: true, message: '网络中断，POST 结果不确定；已保留原 requestId，禁止重复提交。' }
  const status = Number(err?.status)
  const code = Number(err?.code)
  // 仅 HTTP 200 + body 业务码（后端 AjaxResult）才可能进入 FAILED 白名单
  if (status === 200 && Number.isFinite(code)) {
    if (code === 503) return { kind: 'unavailable', message: '轨迹修正日志表尚未初始化（后端业务码 503，HTTP 200）；校验发生在写入之前，请求未执行任何写入。请联系后端/运维。' }
    if (code === 401) return { kind: 'unauthorized', message: '登录状态已过期（后端业务码 401，HTTP 200）；请求未执行任何写入。请重新登录后再提交。' }
    if (code === 403) return { kind: 'forbidden', message: '当前账号没有修正该作业单的权限（后端业务码 403，HTTP 200）；校验发生在写入之前，请求未执行任何写入。' }
    if (code === 409) return { kind: 'conflict', message: err?.msg || '操作冲突（后端业务码 409，HTTP 200）：点位不在归档、该点已剔除需先恢复，或操作标识已用于其他操作；校验发生在写入之前，请求未执行任何写入。' }
  }
  // 兜底一律结果不确定：HTTP 408/429/502/503/504/其他 5xx/其他 4xx（400/404 等来源无法证明未写入）、
  // 无状态码、响应格式异常、未知业务码——不得当作明确失败，不得允许更换 requestId 重试。
  return { kind: 'server-uncertain', uncertain: true, message: `提交结果不确定（HTTP ${Number.isFinite(status) ? status : '未知'}${Number.isFinite(code) ? ` / 业务码 ${code}` : ''}）：无法证明请求未被后端处理；已保留原 requestId，禁止重复提交。` }
}

/**
 * 提交轨迹点修正处理函数【真实写操作，硬门控默认关闭】。
 * 状态流转：READY → POSTING → (CONFIRMED | POST_SUCCESS_REFRESH_FAILED | TIMEOUT_UNKNOWN | FAILED)。
 * 未确认态只重试 GET，不重复 POST，不生成新 requestId，不修改提交意图。
 */
async function submitCorrect() {
  // 硬门控：默认关闭，立即返回，任何情况下本轮都不执行写操作
  if (!CORRECTION_SUBMIT_ENABLED) {
    ElMessage.warning('轨迹点修正提交功能尚未授权接入，本轮不执行任何写操作。')
    return false
  }
  if (correctionSubmitting.value) return false
  if (hasUnconfirmedSubmission.value) {
    ElMessage.warning('存在未确认提交结果，禁止再次 POST；请仅重试 GET 刷新。')
    return false
  }
  if (pendingSubmission.status !== CORRECTION_STATUS.READY) {
    ElMessage.warning('请先点击「开始新的修正意图」，再生成 requestId 并提交。')
    return false
  }

  const d = detail.value
  const point = selectedCorrectionPoint.value?.point
  const requestId = correctionDraft.requestId
  const action = correctionDraft.action
  const reason = correctionDraft.reason.trim()
  if (!d?.id) { ElMessage.error('缺少作业单，无法提交'); return false }
  if (!point || !Number.isFinite(point.longitude) || !Number.isFinite(point.latitude) || !point.time) {
    ElMessage.error('缺少原始归档点，请重新选择'); return false
  }
  if (!requestId || requestId.length !== 36) { ElMessage.error('请先生成操作标识'); return false }
  if (!['MARK', 'EXCLUDE', 'RESTORE'].includes(action)) { ElMessage.error('不支持的修正动作'); return false }
  if (reason.length < 1 || reason.length > 500) { ElMessage.error('修正原因需为 1–500 字'); return false }

  const snapshot = await buildPendingSnapshot({ trajectoryId: d.id, point, requestId, action, reason })
  if (!snapshot.pointKey) {
    ElMessage.error('当前浏览器不支持 SHA-256，无法复算后端 pointKey；已阻止提交。')
    return false
  }
  Object.assign(pendingSubmission, snapshot)
  setPendingStatus(CORRECTION_STATUS.POSTING, 'POST 正在发送，结果尚未确认。')
  correctionSubmitting.value = true
  try {
    // point 位级原样来自快照；trajectoryId 走 query，body 走 request body。
    const event = await applyTrajectoryCorrection({ trajectoryId: d.id, requestId, action, reason, point })
    const validation = verifyCorrectionEvent(event, pendingSubmission)
    if (!validation.ok) {
      setPendingStatus(CORRECTION_STATUS.POST_SUCCESS_REFRESH_FAILED,
        `POST 已返回成功，但响应实体校验失败：${validation.problems.join('；')}。未确认结果，禁止重复 POST；仅可重试 GET。`,
        { event, responseValidationError: validation.problems })
      ElMessage.warning('POST 已响应，但返回实体校验未通过；已保留原快照，禁止重复提交。')
    } else {
      pendingSubmission.event = event
      pendingSubmission.responseValidationError = null
    }

    // POST 成功后只执行双 GET 刷新，不再发起第二次 POST。
    const statusRes = await retryCorrectionStatus()
    if (!statusRes.ok) {
      setPendingStatus(CORRECTION_STATUS.POST_SUCCESS_REFRESH_FAILED, pendingSubmission.message || '修正已提交，但状态刷新失败。')
      return false
    }
    const historyRes = await retryCorrectionHistory(true)
    if (!historyRes.ok) {
      setPendingStatus(CORRECTION_STATUS.POST_SUCCESS_REFRESH_FAILED, pendingSubmission.message || '修正已提交，但日志刷新失败。')
      return false
    }

    if (pendingSubmission.responseValidationError?.length) {
      pendingSubmission.message = `响应实体校验失败：${pendingSubmission.responseValidationError.join('；')}。GET 已刷新，仍需按 requestId 人工核对；禁止重复 POST。`
      return false
    }
    if (pendingSubmission.status !== CORRECTION_STATUS.CONFIRMED) {
      setPendingStatus(CORRECTION_STATUS.CONFIRMED, '修正已记录，响应实体校验通过，状态与日志已刷新。')
    }
    ElMessage.success('修正已记录，状态与日志已刷新')
    return true
  } catch (e) {
    const info = classifyCorrectionSubmitError(e)
    // S14.27F-7E：超时/网络/网关/其余 5xx 一律结果不确定（TIMEOUT_UNKNOWN）；
    // 该状态下禁止修改意图、生成新 requestId、再次 POST（由 hasUnconfirmedSubmission 全链路阻断）。
    if (info.uncertain) {
      setPendingStatus(CORRECTION_STATUS.TIMEOUT_UNKNOWN,
        `${info.message} 已保留原 requestId 与完整快照；禁止修改意图或重复 POST，仅可重试 GET 后核对。`,
        { error: info })
      ElMessage.warning(info.message)
    } else {
      setPendingStatus(CORRECTION_STATUS.FAILED,
        `${info.message} 本次提交已明确失败；请调整意图后重新生成 requestId。`,
        { error: info })
      ElMessage.error(info.message)
    }
    return false
  } finally {
    correctionSubmitting.value = false
  }
}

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

async function runArchive() {
  const d = detail.value
  if (!canArchive.value || archiveLoading.value) return
  archiveLoading.value = true
  try {
    try {
      await ElMessageBox.confirm(`归档作业单 ${d.id} 的有效轨迹并回填核算面积？`, '归档并核算', {
        type: 'warning',
        confirmButtonText: '确认归档',
        cancelButtonText: '取消'
      })
    } catch {
      return
    }
    if (detail.value !== d || !detailVisible.value || !canArchive.value) return
    const result = await archiveWorkorder(d.id)
    ElMessage.success(result.alreadyArchived ? '该作业单已归档' : `归档成功，有效面积 ${fmtArea(result.areaMu)} 亩`)
    const updated = await listWorkorders().catch(() => null)
    if (updated) { allRows.value = updated; hydrateAnomalyCount(allRows.value) }
    const refreshed = updated?.find((row) => row.id === d.id)
    if (detail.value === d && detailVisible.value) {
      if (refreshed) {
        Object.assign(d, refreshed)
        void loadDetailLand(d)
      } else {
        d.effectiveArea = result.areaMu
      }
      await loadEffectiveReplay()
    }
  } catch (error) {
    ElMessage.error(error?.message || '轨迹归档失败')
  } finally {
    archiveLoading.value = false
  }
}
async function loadAnomalies() {
  // S14.53C-7A（FE-2）：受限角色零请求（异常判定数据源为有效轨迹）
  if (roleBlocked.value) return
  const d = detail.value
  if (!d || anomalyLoading.value) return
  anomalyLoading.value = true
  anomalyError.value = ''
  try {
    const result = await getTrajectoryAnomalies({ trajectoryId: d.id, type: 'EFFECTIVE' })
    if (detail.value !== d) return // 期间切了单，丢弃过期结果
    anomalyData.value = result
    // 只有真正逐点校验过（有轨迹点）的结果才回写列表，0 点不给“无异常”结论
    if (result.pointCount > 0) {
      const count = result.events.length
      d.anomalyCount = count
      setAnomalyCount(d.id, count)
      const row = allRows.value.find((r) => r.id === d.id)
      if (row) row.anomalyCount = count
    }
  } catch (e) {
    anomalyData.value = null
    anomalyError.value = e?.message || '异常识别失败'
  } finally {
    anomalyLoading.value = false
  }
}
/** 轨迹修正状态：显式返回 { ok, error }；失败时保留上次成功 corrData，避免刷新失败丢失原始点位。 */
async function loadCorrections() {
  // S14.53C-7A（FE-2）：受限角色零请求（修正状态数据源为有效轨迹归档点）
  if (roleBlocked.value) return { ok: false, error: { kind: 'forbidden', message: '当前角色没有轨迹核算数据权限' } }
  const d = detail.value
  if (!d) return { ok: false, error: { kind: 'error', message: '缺少作业单，无法刷新修正状态' } }
  if (corrLoading.value) return { ok: false, error: { kind: 'error', message: '修正状态刷新正在进行中' } }
  corrLoading.value = true
  corrError.value = null
  try {
    corrData.value = await getTrajectoryCorrections(d.id)
    return { ok: true, error: null }
  } catch (e) {
    corrError.value = classifyApiError(e, e?.message || '修正状态查询失败')
    return { ok: false, error: corrError.value }
  } finally {
    corrLoading.value = false
  }
}
/** 合并已加载事件与本次返回（按 id 去重，按 id 降序展示）。
 *  S14.27F-7E：reset 重查第一页时不得丢弃已加载的更早记录——它们是未确认提交的核对依据；
 *  日志表为 append-only（后端 ON CONFLICT DO NOTHING），已加载事件不会消失，合并安全。 */
function mergeCorrectionEvents(existing, incoming) {
  const seen = new Map()
  for (const e of [...existing, ...incoming]) {
    if (e && e.id != null && !seen.has(e.id)) seen.set(e.id, e)
  }
  return Array.from(seen.values()).sort((a, b) => {
    const an = Number(a.id)
    const bn = Number(b.id)
    if (Number.isFinite(an) && Number.isFinite(bn)) return bn - an
    return String(b.id).localeCompare(String(a.id))
  })
}

/** 修正日志：显式返回 { ok, error }；reset=true 重查第一页（与已加载记录合并去重），false 追加更早记录。
 *  成功时记录 corrHistoryScopeTrajectoryId（本次查询的作业单）与 corrHistoryComplete（nextBefore 为空=完整历史）。 */
async function loadCorrectionsHistory(reset = true) {
  // S14.53C-7A（FE-2）：受限角色零请求（修正日志数据源为有效轨迹）
  if (roleBlocked.value) return { ok: false, error: { kind: 'forbidden', message: '当前角色没有轨迹核算数据权限' } }
  const d = detail.value
  if (!d) return { ok: false, error: { kind: 'error', message: '缺少作业单，无法刷新修正日志' } }
  if (corrHistoryLoading.value) return { ok: false, error: { kind: 'error', message: '修正日志刷新正在进行中' } }
  if (!reset && !corrHistoryNextBefore.value) return { ok: false, error: { kind: 'error', message: '没有更早记录游标' } }
  corrHistoryLoading.value = true
  corrHistoryError.value = null
  try {
    const res = await getTrajectoryCorrectionHistory(d.id, reset ? null : corrHistoryNextBefore.value)
    // 失败路径不改写既有日志（保留核对依据）；只有成功才更新范围/完整性标记
    corrHistory.value = mergeCorrectionEvents(corrHistory.value, res.events)
    corrHistoryScopeTrajectoryId.value = d.id
    corrHistoryComplete.value = res.nextBefore == null
    corrHistoryNextBefore.value = res.nextBefore
    corrHistoryLoaded.value = true
    return { ok: true, error: null }
  } catch (e) {
    corrHistoryError.value = classifyApiError(e, e?.message || '修正日志查询失败')
    return { ok: false, error: corrHistoryError.value }
  } finally {
    corrHistoryLoading.value = false
  }
}
async function loadEffectiveReplay() {
  // S14.53C-7A（FE-2）：受限角色零请求（回放数据源为原始/有效轨迹）
  if (roleBlocked.value) return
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
    { label: '上报面积', value: d.reportedArea == null ? '未上报' : fmtArea(d.reportedArea), tone: '' },
    { label: 'GPS 实际面积', value: fmtArea(d.effectiveArea), tone: '' }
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
  // S14.53C-7A（FE-2）：受限角色不进入详情加载链路（getWorkorder 兜底会触发全量轨迹请求）
  if (roleBlocked.value) {
    ElMessage.warning('当前角色没有轨迹核算数据权限，未加载任何数据')
    return
  }
  if (!(await guardUnconfirmedAction('切换作业单'))) return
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
  data.anomalyCount = getAnomalyCount(data.id)
  tab.value = defaultTab
  filterOn.value = false
  playIndex.value = 0
  // 幅宽试算默认使用作业单记录的幅宽（厘米）；后端无记录（-1）时才用界面默认值
  acctWidth.value = data.width > 0 ? data.width : 300
  acctResult.value = null
  acctError.value = ''
  anomalyData.value = null
  anomalyError.value = ''
  // 修正状态/日志随作业单切换重置，避免上一单数据串显（S14.27E）
  corrData.value = null
  corrError.value = null
  corrHistory.value = []
  corrHistoryError.value = null
  corrHistoryNextBefore.value = null
  corrHistoryLoaded.value = false
  corrHistoryScopeTrajectoryId.value = null
  corrHistoryComplete.value = false
  // S14.27F-7C：切换作业单在二次确认后清空点位显示开关、修正草稿、requestId 与 pendingSubmission
  corrShowAllPoints.value = false
  Object.assign(correctionDraft, CORRECTION_DRAFT_DEFAULT())
  resetPendingSubmission()
  correctVisible.value = false
  stopPlay()
  detailVisible.value = true
}
watch(detailVisible, (v) => { if (!v) stopPlay() })
// 打开详情/切到「异常点位」页签就自动识别一次：面板不再默认空白，
// 有异常直接列条目+地图打点，没异常给出明确的「未发现异常」结论。
watch([detailVisible, tab], ([visible, current]) => {
  if (!visible || current !== 'anomaly') return
  if (anomalyData.value || anomalyLoading.value || roleBlocked.value) return
  void loadAnomalies()
})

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
function locateAnomaly(row) {
  const idx = anomalyIndex(row)
  if (idx < 0) return
  stopPlay()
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
onBeforeUnmount(() => {
  stopPlay()
  window.removeEventListener('beforeunload', handleBeforeUnload)
})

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
      await ElMessageBox.confirm(`确认队长初核通过「${d.id}」？当前上报面积 ${fmtArea(d.reportedArea)} 亩 / GPS 实际面积 ${fmtArea(d.effectiveArea)} 亩。通过后进入管理员终审。`, '复核确认', { type: 'warning', confirmButtonText: '确认通过', cancelButtonText: '取消' })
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
      ElMessage.error('当前账号无终审权限（需技术超管或公司管理员角色）：' + msg)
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

/* 注：S14.27F-2 起，correctVisible / openCorrect / submitCorrect 与修正草稿状态
 * 统一定义在文件上方的「轨迹点级人工修正准备态」区块，此处不再重复声明。 */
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
.map-shell { position: relative; }
.map-mode {
  position: absolute; right: 12px; bottom: 12px; z-index: 4;
  height: 26px; padding: 0 10px; border-radius: 6px; cursor: pointer;
  border: 1px solid var(--border); background: rgba(255, 255, 255, .94);
  color: var(--text-2); font-size: 11.5px; line-height: 1;
}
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
/* 异常识别结论条（三态：有异常 / 未发现异常 / 未识别） */
.anom-state {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 11px 13px;
  border-radius: 9px;
  margin-bottom: 10px;
  border: 1px solid var(--border);
}
.anom-state.ok {
  background: rgba(47, 168, 103, 0.08);
  border-color: rgba(47, 168, 103, 0.35);
  color: #1a7a4a;
}
.anom-state.bad {
  background: rgba(224, 75, 75, 0.07);
  border-color: rgba(224, 75, 75, 0.3);
  color: #b93a3a;
}
.anom-state.empty {
  background: rgba(214, 138, 16, 0.08);
  border-color: rgba(214, 138, 16, 0.32);
  color: #a86800;
}
.anomaly-empty {
  border: 1px dashed rgba(214, 138, 16, 0.45);
  background: rgba(214, 138, 16, 0.05);
  border-radius: 9px;
  padding: 12px 14px;
  margin-bottom: 10px;
}
.anomaly-empty b { font-size: 12.5px; color: #a86800; }
.anomaly-empty .hint { margin-top: 5px; line-height: 1.65; }
.anom-state-title { font-size: 13px; font-weight: 600; }
.anom-state-desc { font-size: 11px; color: var(--text-3); margin-top: 4px; line-height: 1.6; }
.anomaly-ok {
  border: 1px dashed rgba(47, 168, 103, 0.45);
  background: rgba(47, 168, 103, 0.05);
  border-radius: 9px;
  padding: 12px 14px;
  margin-bottom: 10px;
}
.anomaly-ok b { font-size: 12.5px; color: #1a7a4a; }
.anomaly-ok .hint { margin-top: 5px; line-height: 1.65; }
.rule-block { margin: 4px 0 8px; }
.rule-title { font-size: 11px; color: var(--text-3); margin-bottom: 6px; }
.rule-chips { display: flex; flex-wrap: wrap; gap: 6px; }
.rule-chip {
  font-size: 11px;
  padding: 3px 8px;
  border-radius: 999px;
  background: var(--surface-2, #f4f7f5);
  border: 1px solid var(--border);
  color: var(--text-2);
}
.rule-chip b { color: var(--text-1); font-weight: 600; }
.abn-ok { color: #2fa867; display: inline-flex; align-items: center; }
</style>
