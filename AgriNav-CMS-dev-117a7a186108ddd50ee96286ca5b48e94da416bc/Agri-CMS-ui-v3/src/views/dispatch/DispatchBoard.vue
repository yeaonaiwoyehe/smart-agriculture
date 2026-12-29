<template>
  <div class="page" v-loading="loading">
    <PageHeader title="作业调度管理" desc="作业派单与调度跟踪">
      <template #actions>
        <el-button v-if="canLoadTasks" :icon="Refresh" :loading="loading" @click="load()">刷新</el-button>
      </template>
    </PageHeader>
    <!-- S14.53C-7A（FE-1）：finance/未识别角色对农事与地块数据零权限（后端 BE-10/BE-13），
         不发起任何请求，也不展示可触发请求的入口 -->
    <el-alert v-if="!canLoadTasks" type="info" :closable="false" show-icon class="mt-3"
      title="当前角色数据范围受限，作业需求暂不可用"
      description="当前账号的角色未覆盖作业需求模块。" />

    <el-tabs v-model="activeTab" class="mt-3" @tab-change="handleTabChange">
      <!-- 2026-12-09：作业需求的发布/编辑与「农田作业管理」完全重复（同一张 farm_work），
           这里不再展示该页签，任务统一在「农田作业管理」维护；本页专注派单与追踪。
           页签内容暂时保留仅用于内部数据加载（tasks 仍供派单弹窗选择作业需求）。 -->
      <el-tab-pane v-if="false" label="作业需求" name="tasks">
    <!-- S14.55B-1：按要求移除顶部常驻说明，仅保留 PageHeader 标题与副标题。 -->
    <div class="grid cols-4 mt-3">
      <StatCard label="可接单" :value="stat.available" unit="条" icon="Promotion" tone="amber" foot="当前页" />
      <StatCard label="已结束" :value="stat.ended" unit="条" icon="Clock" tone="blue" foot="当前页 · 含到期与下架" />
      <StatCard label="合计面积" :value="stat.area" unit="亩" icon="MapLocation" foot="当前页求和" />
      <StatCard label="即将到期" :value="stat.soon" unit="条" icon="Warning" tone="red" foot="当前页 · 48 小时内" />
    </div>

    <PanelCard title="作业需求调度" sub="支持列表 / 看板 / 地图三种查看方式" class="mt-3">
      <template #extra>
        <div class="seg">
          <button :class="{ active: view === 'list' }" @click="switchView('list')">列表</button>
          <button :class="{ active: view === 'kanban' }" @click="switchView('kanban')">看板</button>
          <button :class="{ active: view === 'map' }" @click="switchView('map')">地图</button>
        </div>
      </template>

      <div class="filter-bar flat">
        <el-select v-model="statusFilter" size="small" style="width: 118px" @change="handleQuery">
          <el-option label="全部状态" value="" />
          <el-option v-for="s in STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-select v-model="typeFilter" size="small" style="width: 116px" @change="handleQuery" :loading="workTypeLoading">
          <el-option label="全部作业类型" value="" />
          <el-option v-for="t in workTypeOptions" :key="t.id" :label="t.name" :value="t.id" />
        </el-select>
        <el-input v-model="keyword" size="small" clearable placeholder="作业名称" style="width: 190px" @keyup.enter="handleQuery" @clear="handleQuery">
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button size="small" type="primary" @click="handleQuery">查询</el-button>
        <span class="filter-hint grow">共 {{ total === null ? tasks.length : total }} 条</span>
      </div>

      <!-- 列表加载失败：持久错误态 + 重试入口（与 FarmWorkList 的 #empty 失败态口径一致），
           不依赖一次性 ElMessage，三种视图下都能看到失败原因。 -->
      <el-alert
        v-if="loadError"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        :title="`作业需求加载失败：${loadError}`"
      >
        <template #default>
          <div class="flex center" style="gap: 8px">
            <span class="hint">当前列表/看板/地图均为空，不代表真实查询结果。</span>
            <el-button size="small" :loading="loading" @click="loadTasks">重试</el-button>
          </div>
        </template>
      </el-alert>

      <!-- 列表 -->
      <el-table v-if="view === 'list'" :data="tasks" size="small" row-key="id" style="width: 100%">
        <el-table-column label="作业名称 / ID" min-width="150">
          <template #default="{ row }">
            <div class="cell-main">{{ row.name || '-' }}</div>
            <div class="cell-sub mono" style="font-size: 10px">{{ row.id }}</div>
          </template>
        </el-table-column>
        <el-table-column label="地块 / 作业类型" min-width="150">
          <template #default="{ row }">
            <div class="cell-main">{{ joinText(row.landPlotName) }}</div>
            <div class="cell-sub">{{ joinText(row.workTypeName) }} · {{ row.area }} 亩</div>
          </template>
        </el-table-column>
        <el-table-column label="作物" min-width="86"><template #default="{ row }"><span class="cell-sub">{{ joinText(row.cropName) }}</span></template></el-table-column>
        <el-table-column label="现场联系人电话" width="130"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.phoneNumber || '-' }}</span></template></el-table-column>
        <el-table-column label="截止时间" width="126"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ fmtTime(row.endTime) }}</span></template></el-table-column>
        <el-table-column label="状态" width="80"><template #default="{ row }"><StatusTag :status="rowStatusText(row)" /></template></el-table-column>
        <el-table-column label="操作" width="86" align="right">
          <template #default="{ row }">
            <el-dropdown trigger="click" @command="(cmd) => onRowCommand(cmd, row)">
              <el-button link type="primary" size="small" class="op-btn">操作<el-icon><ArrowDown /></el-icon></el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="detail">详情</el-dropdown-item>
                  <el-dropdown-item command="edit" :disabled="isEnded(row.status) || !!row.dispatchStatus">编辑</el-dropdown-item>
                  <el-dropdown-item command="revoke" :disabled="isEnded(row.status) || !!row.dispatchStatus">下架</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
        </el-table-column>
        <template #empty>
          <div class="empty">
            <div class="empty-title">{{ loadError ? '列表加载失败' : '暂无作业需求' }}</div>
            <div class="hint">{{ loadError || '调整筛选条件后重试' }}</div>
          </div>
        </template>
      </el-table>

      <!-- 看板：只有后端真实的两态 -->
      <div v-else-if="view === 'kanban'" class="kanban">
        <div v-for="col in kanban" :key="col.status" class="kb-col">
          <div class="kb-head"><span>{{ col.label }}</span><span class="kb-count">{{ col.items.length }}</span></div>
          <div class="kb-body">
            <div v-for="t in col.items" :key="t.id" class="kb-card" @click="openDetail(t)">
              <div class="kb-title">{{ t.name || t.id }}</div>
              <div class="kb-meta">{{ joinText(t.landPlotName) }} · {{ t.area }} 亩</div>
              <div class="kb-meta">{{ joinText(t.workTypeName) }}</div>
              <div class="kb-dead">截止 {{ fmtTime(t.endTime) }}</div>
            </div>
            <div v-if="!col.items.length" class="kb-empty">暂无</div>
          </div>
        </div>
      </div>

      <!-- 地图：按地块关联展示。与其他地图页面一致，只加载第一页最多 200 块，
           不再复用表单的全量地块数据，避免地图视图触发 20 页串行抓取。 -->
      <div v-else>
        <div v-if="mapLandsError" class="hint-line" style="color: #a33a2c; margin-bottom: 8px">
          <el-icon :size="13"><InfoFilled /></el-icon>
          <span>{{ mapLandsError }}</span>
          <el-button link size="small" @click="loadMapLands(true)">重试</el-button>
        </div>
        <FarmMap :lands="mapLands" :machines="[]" :selected-land="selectedLandId" :height="428" @select-land="onMapLand" />
        <div class="hint-line mt-2">
          <el-icon :size="13"><InfoFilled /></el-icon>
          <span>点击地块可查看当前页中与其关联的作业需求。已选：{{ selectedLand?.name || '未选择' }}。</span>
          <span class="grow" />
          <span>地图展示 {{ mapLands.length }} 块（单次上限 200 块）</span>
        </div>
      </div>

      <div class="pager-wrap" v-if="total !== null">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :current-page="pageNum"
          :page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </PanelCard>
      </el-tab-pane>

      <!-- S14.53C-8B（FE-4）：派单页签仅对 admin / team_leader 开放。
           原条件 !financeUser 会让未知角色（roles 未加载或无三角色之一）看到并进入派单请求链，
           现统一收敛为 canLoadTasks（= isAdminUser || isTeamLeader，角色未加载时为 false）。
           finance 仍被拒绝；markTimeout 等写副作用接口的调用行为未改动。 -->
      <el-tab-pane v-if="canLoadTasks" label="派单调度" name="dispatch" lazy>
        <!-- S14.57B：统计数值只在 /dispatch/stats 成功返回后展示。
             首次加载、加载中或请求失败一律显示 —，不用全 0 冒充真实统计。 -->
        <el-alert
          v-if="admin && statsError"
          type="error"
          :closable="false"
          show-icon
          class="mt-3"
          :title="`派单统计加载失败：${statsError}`"
        >
          <template #default>
            <div class="flex center" style="gap: 8px">
              <span class="hint">统计数值不可用，下方以「—」显示。</span>
              <el-button size="small" :loading="statsLoading" @click="loadStats">重新加载</el-button>
            </div>
          </template>
        </el-alert>
        <div v-if="admin && statsLoading && !statsReady" class="hint mt-3">统计加载中…</div>
        <div v-if="admin" class="grid cols-4 mt-3">
          <StatCard label="总派单数" :value="statNum('total')" :unit="statsReady ? '单' : ''" icon="Tickets" foot="" />
          <StatCard label="进行中" :value="statNum('accepted')" :unit="statsReady ? '单' : ''" icon="Van" tone="blue" foot="" />
          <StatCard label="已完成" :value="statNum('completed')" :unit="statsReady ? '单' : ''" icon="CircleCheck" tone="green" foot="" />
          <StatCard label="已超时" :value="statNum('timeout')" :unit="statsReady ? '单' : ''" icon="Warning" tone="red" foot="" />
          <StatCard label="已取消" :value="statNum('cancelled')" :unit="statsReady ? '单' : ''" icon="CircleClose" foot="" />
          <StatCard label="完成率" :value="statRate('completionRate')" :unit="statsReady ? '%' : ''" icon="DataLine" foot="" />
          <StatCard label="超时率" :value="statRate('timeoutRate')" :unit="statsReady ? '%' : ''" icon="Timer" tone="amber" foot="" />
        </div>

        <PanelCard title="派单记录" sub="按派单时间倒序" class="mt-3">
          <template #extra>
            <div class="flex center" style="gap: 8px">
              <el-button v-if="canDispatch" size="small" type="primary" :icon="Plus" @click="openAssign('single')">新建派单</el-button>
              <el-button v-if="canDispatch" size="small" :icon="DocumentAdd" @click="openAssign('batch')">批量派单</el-button>
              <el-button v-if="admin" size="small" :icon="Timer" :loading="timeoutLoading" @click="refreshTimeout">刷新超时状态</el-button>
            </div>
          </template>

          <div class="filter-bar flat">
            <el-select v-model="dispatchStatus" size="small" style="width: 130px" @change="handleDispatchQuery">
              <el-option label="全部状态" value="" />
              <el-option v-for="s in DISPATCH_STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
            </el-select>
            <span class="filter-hint grow">
              共 {{ dispatchTotal ?? dispatchRows.length }} 条<template v-if="!dispatchServerPaginated"> · 已加载 {{ dispatchRows.length }} 条</template>
            </span>
          </div>

          <el-table :data="dispatches" size="small" row-key="id" style="width: 100%" v-loading="dispatchLoading">
            <el-table-column label="派单单号" min-width="152">
              <template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.dispatchNo || row.id || '-' }}</span></template>
            </el-table-column>
            <el-table-column label="作业名称" min-width="130">
              <template #default="{ row }">{{ row.farmWorkName || '-' }}</template>
            </el-table-column>
            <el-table-column label="地块 ID" min-width="110">
              <template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.plotId || '-' }}</span></template>
            </el-table-column>
            <el-table-column label="作业类型" width="94">
              <template #default="{ row }">{{ row.workTypeName || row.workType || '未登记' }}</template>
            </el-table-column>
            <el-table-column label="机手" width="118">
              <template #default="{ row }">{{ row.assigneeNick || row.assigneeName || row.assigneeId || '-' }}</template>
            </el-table-column>
            <el-table-column label="截止时间" width="126">
              <template #default="{ row }"><span class="mono" style="font-size: 11px">{{ fmtTime(row.deadline) }}</span></template>
            </el-table-column>
            <el-table-column label="状态" width="88">
              <template #default="{ row }"><span class="tag" :class="dispatchTone(row.status)">{{ row.statusLabel || row.status || '-' }}</span></template>
            </el-table-column>
            <el-table-column label="农机" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.machineName || '未指定' }}</template>
            </el-table-column>
            <el-table-column label="单价(元/亩)" width="104" align="right">
              <template #default="{ row }"><span class="mono">{{ row.unitPrice == null ? '按规则价' : row.unitPrice }}</span></template>
            </el-table-column>
            <el-table-column label="派单时间" width="126">
              <template #default="{ row }"><span class="mono" style="font-size: 11px">{{ fmtTime(row.dispatchTime) }}</span></template>
            </el-table-column>
            <el-table-column label="操作" width="156" align="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openDispatchDetail(row)">详情</el-button>
                <el-button v-if="canComplete(row)" link type="success" size="small" @click="doComplete(row)">完成</el-button>
                <el-button v-if="canCancel(row)" link type="danger" size="small" @click="doCancel(row)">取消</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pager-wrap" v-if="admin ? dispatchTotal !== null : true">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="dispatchTotal ?? dispatches.length"
              :current-page="dispatchPage"
              :page-size="dispatchPageSize"
              :page-sizes="[10, 20, 50]"
              @current-change="handleDispatchPage"
              @size-change="handleDispatchSize"
            />
          </div>
        </PanelCard>

        <PanelCard v-if="canDispatch" title="调度建议" sub="供派单参考" class="mt-3">
          <div v-if="suggestionsLoading" class="hint">加载中…</div>
          <template v-else>
            <div class="panel-title" style="font-size: 13px"><span class="dot" />待派作业（{{ pendingTasks.length }}）</div>
            <el-table :data="pendingTasks" size="small" style="width: 100%; margin-top: 6px">
              <el-table-column label="作业" min-width="150"><template #default="{ row }">{{ row.name || row.farmWorkId || '-' }}</template></el-table-column>
              <el-table-column label="面积(亩)" width="92" align="right"><template #default="{ row }">{{ row.area ?? '—' }}</template></el-table-column>
              <el-table-column label="地块" min-width="130"><template #default="{ row }">{{ row.plotName || row.plotId || '—' }}</template></el-table-column>
              <!-- 截止时间取后端 PendingTaskCard.deadline（= 作业需求 endTime 原值），空值显示 —，不在前端推算 -->
              <el-table-column label="截止时间" width="126"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.deadline ? fmtTime(row.deadline) : '—' }}</span></template></el-table-column>
              <el-table-column label="历史" min-width="160"><template #default="{ row }">{{ row.historyNote || '—' }}</template></el-table-column>
            </el-table>
            <div v-if="!pendingTasks.length" class="hint" style="padding: 6px 0">暂无待派作业</div>

            <div class="panel-title" style="font-size: 13px; margin-top: 14px"><span class="dot" />候选人员（{{ operatorCandidates.length }}）</div>
            <el-alert type="warning" :closable="false" show-icon style="margin: 6px 0">
              <template #title>候选人已按「机手」角色过滤；「空闲」仅表示当前没有在途派单，不代表在线或农机可用。</template>
            </el-alert>
            <el-table :data="operatorCandidates" size="small" style="width: 100%">
              <el-table-column label="姓名" min-width="120"><template #default="{ row }">{{ row.nickName || row.userName || row.userId }}</template></el-table-column>
              <el-table-column label="状态" width="72"><template #default="{ row }">{{ row.idle ? '空闲' : '忙碌' }}</template></el-table-column>
            <el-table-column label="在途" width="60" align="right"><template #default="{ row }">{{ row.inFlight ?? 0 }}</template></el-table-column>
              <el-table-column label="完成率" width="88" align="right"><template #default="{ row }">{{ row.completionRate ?? '—' }}%</template></el-table-column>
              <el-table-column label="进行中/完成/超时" width="150" align="center"><template #default="{ row }">{{ row.accepted ?? 0 }} / {{ row.completed ?? 0 }} / {{ row.timeout ?? 0 }}</template></el-table-column>
              <el-table-column label="说明" min-width="140"><template #default="{ row }">{{ row.note || '—' }}</template></el-table-column>
            </el-table>
            <div v-if="!operatorCandidates.length" class="hint" style="padding: 6px 0">暂无候选人员</div>

            <div class="panel-title" style="font-size: 13px; margin-top: 14px"><span class="dot" />农机信息（{{ machineryOptions.length }}）</div>
            <div v-if="machineryOptions.length" class="hint" style="line-height: 1.9">
              <span v-for="m in machineryOptions" :key="m.machineryId" class="tag violet no-dot" style="margin-right: 6px; margin-bottom: 4px">
                {{ m.name || m.machineryId }}<template v-if="m.location"> · {{ m.location }}</template>
              </span>
            </div>
            <div v-else class="hint" style="padding: 6px 0">暂无农机信息</div>

            <div class="panel-title" style="font-size: 13px; margin-top: 14px"><span class="dot" />调度建议（{{ recommendations.length }}）</div>
            <ul v-if="recommendations.length" class="hint" style="margin: 6px 0 0 18px; line-height: 1.9">
              <li v-for="(r, i) in recommendations" :key="i">{{ r }}</li>
            </ul>
            <div v-else class="hint">暂无调度建议</div>
          </template>
        </PanelCard>
      </el-tab-pane>
    </el-tabs>

    <!-- 新建 / 编辑 -->
    <el-dialog v-model="formVisible" :title="formMode === 'edit' ? '编辑作业需求' : '发布作业需求'" width="620px">
      <el-alert type="warning" :closable="false" style="margin-bottom: 12px" show-icon>
        <template #title>截止时间必须晚于当前时间。</template>
      </el-alert>
      <el-form label-width="116px">
        <div class="form-grid">
          <el-form-item label="作业名称" required>
            <el-input v-model="form.name" maxlength="40" show-word-limit placeholder="如：河东村小麦收割" />
          </el-form-item>
          <el-form-item label="亩数" required>
            <el-input-number v-model="form.area" :min="0.01" :precision="2" :step="1" style="width: 100%" />
          </el-form-item>
          <el-form-item label="截止时间" required>
            <el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm" placeholder="必须晚于当前时间" style="width: 100%" />
          </el-form-item>
          <el-form-item label="现场联系人电话" required>
            <el-input v-model="form.phoneNumber" maxlength="20" placeholder="现场联系人（农户等）电话，机手据此联系" />
          </el-form-item>
          <el-form-item label="地块" class="full">
            <el-select v-model="form.landPlotId" multiple filterable collapse-tags collapse-tags-tooltip placeholder="可多选地块" style="width: 100%" @change="onLandChange">
              <el-option v-for="l in lands" :key="l.id" :label="`${l.name} · ${l.area}亩`" :value="l.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="作物" class="full">
            <el-select v-model="form.cropId" multiple filterable collapse-tags collapse-tags-tooltip :placeholder="cropHint" style="width: 100%" :loading="cropLoading">
              <el-option v-for="c in cropOptions" :key="c.id" :label="c.name" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="作业类型" class="full">
            <el-select v-model="form.workTypeId" multiple filterable collapse-tags collapse-tags-tooltip :placeholder="workTypeHint" style="width: 100%" :loading="workTypeLoading">
              <el-option v-for="t in workTypeOptions" :key="t.id" :label="t.name" :value="t.id" />
            </el-select>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">{{ formMode === 'edit' ? '保存修改' : '发布' }}</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" title="作业需求详情" size="560px">
      <template v-if="detail">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title">{{ detail.name || '-' }}</div>
            <div class="detail-sub mono" style="font-size: 10.5px">{{ detail.id }}</div>
          </div>
          <div style="margin-left: auto"><StatusTag :status="statusText(detail.status)" /></div>
        </div>
        <div class="detail-grid">
          <div class="detail-field"><div class="detail-label">亩数</div><div class="detail-value num">{{ detail.area }} 亩</div></div>
          <div class="detail-field"><div class="detail-label">截止时间</div><div class="detail-value mono">{{ fmtTime(detail.endTime) }}</div></div>
          <div class="detail-field"><div class="detail-label">现场联系人电话</div><div class="detail-value mono">{{ detail.phoneNumber || '-' }}</div></div>
          <div class="detail-field"><div class="detail-label">发布人</div><div class="detail-value">{{ detail.createBy || '-' }}</div></div>
          <div class="detail-field"><div class="detail-label">地块</div><div class="detail-value">{{ joinText(detail.landPlotName) }}</div></div>
          <div class="detail-field"><div class="detail-label">作业类型</div><div class="detail-value">{{ joinText(detail.workTypeName) }}</div></div>
          <div class="detail-field"><div class="detail-label">作物</div><div class="detail-value">{{ joinText(detail.cropName) }}</div></div>
          <div class="detail-field"><div class="detail-label">地块地址</div><div class="detail-value">{{ joinText(detail.landAddress) }}</div></div>
          <div class="detail-field"><div class="detail-label">创建时间</div><div class="detail-value mono">{{ fmtTime(detail.createTime) }}</div></div>
          <div class="detail-field"><div class="detail-label">更新时间</div><div class="detail-value mono">{{ fmtTime(detail.updateTime) }}</div></div>
        </div>

        <div class="divider" />
        <div class="panel-title" style="font-size: 13px"><span class="dot" />时间记录</div>
        <el-timeline style="padding-left: 2px; margin-top: 12px">
          <el-timeline-item type="success" :hollow="!detail.createTime">
            <div class="strong" style="font-size: 12px">创建</div>
            <div class="hint" style="font-size: 11px">{{ fmtTime(detail.createTime) }} · {{ detail.createBy || '发布人未记录' }}</div>
          </el-timeline-item>
          <el-timeline-item type="primary" :hollow="!detail.updateTime">
            <div class="strong" style="font-size: 12px">最近更新</div>
            <div class="hint" style="font-size: 11px">
              {{ detail.updateTime ? `${fmtTime(detail.updateTime)} · ${detail.updateBy || '操作人未记录'}` : '暂无更新记录' }}
            </div>
          </el-timeline-item>
          <el-timeline-item :type="isEnded(detail.status) ? 'danger' : 'info'" :hollow="!isEnded(detail.status)">
            <div class="strong" style="font-size: 12px">当前状态</div>
            <div class="hint" style="font-size: 11px">{{ statusText(detail.status) }}</div>
          </el-timeline-item>
        </el-timeline>
      </template>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button type="warning" plain :disabled="isEnded(detail?.status)" @click="revoke(detail)">下架</el-button>
        <el-button type="primary" :disabled="isEnded(detail?.status)" @click="openEdit(detail)">编辑</el-button>
      </template>
    </el-drawer>

    <!-- 派单 -->
    <el-dialog v-model="assignVisible" :title="assignMode === 'batch' ? '批量派单' : '新建派单'" width="560px" :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px">
        <template #title>
          候选人员可能包含非机手账号，请核实身份后再派单。
        </template>
      </el-alert>
      <el-form label-width="92px">
        <el-form-item v-if="assignMode === 'single'" label="作业需求" required>
          <el-select v-model="assignForm.farmWorkId" filterable placeholder="选择待派作业需求" no-data-text="暂无可派作业（已认领/已派单/进行中的任务不会出现在这里）" style="width: 100%">
            <el-option v-for="t in assignTaskOptions" :key="t.id" :label="t.name" :value="t.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="作业需求" required>
          <el-select v-model="assignForm.farmWorkIds" multiple filterable collapse-tags collapse-tags-tooltip placeholder="可多选待派作业需求" style="width: 100%">
            <el-option v-for="t in assignTaskOptions" :key="t.id" :label="t.name" :value="t.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="机手" required>
          <el-select v-model="assignForm.assigneeId" filterable placeholder="选择机手" style="width: 100%" @change="onAssigneeChange">
            <el-option v-for="o in operatorCandidates" :key="o.userId" :label="candidateLabel(o)" :value="o.userId" />
          </el-select>
        </el-form-item>
        <el-form-item label="农机" required>
          <el-select v-model="assignForm.machineId" filterable clearable placeholder="选择具体农机（哪台车干活）" no-data-text="暂无可派农机（全部在用或已下架）" style="width: 100%">
            <el-option
              v-for="m in machineOptions"
              :key="m.id"
              :label="machineOptionLabel(m)"
              :value="m.id"
              :disabled="m.occupied"
            />
          </el-select>
          <div class="hint" style="margin-top: 4px; line-height: 1.6">
            已被进行中派单占用的农机不可选择；完成、取消或超时后自动释放。批量派单会把这台农机同时绑定到本批全部任务。
          </div>
        </el-form-item>
        <el-form-item label="截止时间" required>
          <el-date-picker v-model="assignForm.deadline" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" format="YYYY-MM-DD HH:mm" placeholder="必须晚于当前时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="单价">
          <el-input v-model="assignForm.unitPrice" placeholder="元/亩，可空；同一任务派给不同机手可不同价" style="width: 100%">
            <template #append>元/亩</template>
          </el-input>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="assignForm.remark" maxlength="120" show-word-limit placeholder="可选" />
        </el-form-item>
      </el-form>
      <div class="hint-line"><el-icon :size="13"><InfoFilled /></el-icon><span>派单后立即生效（无需机手接单）；同一作业已有进行中派单时无法重复派单，管理员可随时取消派单。</span></div>
      <template #footer>
        <el-button :disabled="assignSubmitting" @click="assignVisible = false">取消</el-button>
        <el-button type="primary" :loading="assignSubmitting" @click="submitAssign">确认派单</el-button>
      </template>
    </el-dialog>

    <!-- 派单详情 -->
    <el-drawer v-model="dispatchDetailVisible" title="派单详情" size="520px">
      <div v-loading="dispatchDetailLoading" style="min-height: 120px">
        <el-alert v-if="dispatchDetailError" type="error" :closable="false" show-icon
          :title="`派单详情加载失败：${dispatchDetailError}`">
          <template #default><el-button size="small" @click="retryDispatchDetail">重新加载</el-button></template>
        </el-alert>
        <template v-else-if="dispatchDetail">
          <div class="detail-head">
            <div style="min-width: 0">
              <div class="detail-title">{{ dispatchDetail.farmWorkName || dispatchDetail.dispatchNo || '-' }}</div>
              <div class="detail-sub mono" style="font-size: 10.5px">{{ dispatchDetail.dispatchNo || dispatchDetail.id }}</div>
            </div>
            <div style="margin-left: auto"><span class="tag" :class="dispatchTone(dispatchDetail.status)">{{ dispatchDetail.statusLabel || dispatchDetail.status || '-' }}</span></div>
          </div>
          <div class="detail-grid">
            <div class="detail-field"><div class="detail-label">机手</div><div class="detail-value">{{ dispatchDetail.assigneeNick || dispatchDetail.assigneeName || dispatchDetail.assigneeId || '-' }}</div></div>
            <div class="detail-field"><div class="detail-label">作业类型</div><div class="detail-value">{{ dispatchDetail.workTypeName || dispatchDetail.workType || '未登记' }}</div></div>
            <div class="detail-field"><div class="detail-label">农机</div><div class="detail-value">{{ dispatchDetail.machineName || '未指定' }}</div></div>
            <div class="detail-field"><div class="detail-label">派单单价</div><div class="detail-value mono">{{ dispatchDetail.unitPrice == null ? '按规则价' : dispatchDetail.unitPrice + ' 元/亩' }}</div></div>
            <div class="detail-field"><div class="detail-label">截止时间</div><div class="detail-value mono">{{ fmtTime(dispatchDetail.deadline) }}</div></div>
            <div class="detail-field"><div class="detail-label">派单时间</div><div class="detail-value mono">{{ fmtTime(dispatchDetail.dispatchTime) }}</div></div>
            <div class="detail-field"><div class="detail-label">生效时间</div><div class="detail-value mono">{{ fmtTime(dispatchDetail.dispatchTime) }}</div></div>
            <div class="detail-field"><div class="detail-label">完成时间</div><div class="detail-value mono">{{ fmtTime(dispatchDetail.completeTime) }}</div></div>
            <div class="detail-field"><div class="detail-label">作业 ID</div><div class="detail-value mono" style="font-size: 11px">{{ dispatchDetail.farmWorkId || '-' }}</div></div>
            <div class="detail-field"><div class="detail-label">地块 ID</div><div class="detail-value mono" style="font-size: 11px">{{ dispatchDetail.plotId || '-' }}</div></div>
            <div class="detail-field"><div class="detail-label">派单人 ID</div><div class="detail-value mono">{{ dispatchDetail.dispatchBy || '—' }}</div></div>
            <div class="detail-field" style="grid-column: 1 / -1"><div class="detail-label">备注</div><div class="detail-value">{{ dispatchDetail.remark || '—' }}</div></div>
          </div>
        </template>
        <el-empty v-else-if="!dispatchDetailLoading" description="暂无派单详情" />
      </div>
      <template #footer>
        <el-button @click="dispatchDetailVisible = false">关闭</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, InfoFilled, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  cancelDispatch, completeDispatch,
  createTask, dispatchBatch, dispatchOne,
  getDispatch, getDispatchStats, getDispatchSuggestions, listDispatches,
  listLands, listLandsForMap, listDispatchMachineOptions, listTasks, listWorkTypes, refreshDispatchTimeout,
  revokeTask, updateTask
} from '@/services/api'
import { useUserStore } from '@/stores/user'
import { hasAnyRole, isAdminUser, isSuperAdmin, isFinance, isTeamLeader } from '@/stores/permission'
// S14.59B：作业需求写操作按后端权限标识门禁（与 FarmWorkController 的 @ss.hasPermi 对应）
import { checkPermi } from '@/utils/permission'
import { listCrops } from '@/api/crop'
import { toLongIdList, toStringId, toStringIdList } from '@/utils/adapter'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'

/* ---------------- 后端状态常量（Constants：AVAILABLE=0 / NO_LONGER_AVAILABLE=1） ---------------- */
const STATUS_OPTIONS = [
  { value: 0, label: '可接单' },
  { value: 1, label: '已结束' }
]
const KANBAN_COLUMNS = [
  { status: 0, label: '可接单' },
  { status: 1, label: '已结束' }
]

const loading = ref(false)
const loadError = ref('')
// 支持从「农田作业管理」行内“派单”跳转：/dispatch?farmWorkId=xxx
const route = useRoute()
const tasks = ref([])
const total = ref(null)
const lands = ref([])
// 地图专用地块：与其他地图页面（Dashboard / 地块管理）一致，只取第一页最多 200 块，
// 与表单地块下拉（lands，全量）解耦，避免进入地图视图触发 20 页串行抓取。
const mapLands = ref([])
const mapLandsError = ref('')
let mapLandsLoaded = false
const workTypeOptions = ref([])
const workTypeLoading = ref(false)
const workTypeHint = ref('作业类型')
const cropOptions = ref([])
const cropLoading = ref(false)
const cropHint = ref('作物')
const view = ref('list')
const statusFilter = ref('')
const typeFilter = ref('')
const keyword = ref('')
const pageNum = ref(1)
const pageSize = ref(20)
const selectedLandId = ref('')
let listSeq = 0

const selectedLand = computed(() => mapLands.value.find((l) => l.id === selectedLandId.value))

const stat = computed(() => {
  const available = tasks.value.filter((t) => Number(t.status) === 0).length
  const ended = tasks.value.filter((t) => Number(t.status) === 1).length
  const area = tasks.value.reduce((acc, t) => acc + (Number(t.area) || 0), 0)
  const soon = tasks.value.filter((t) => {
    const ts = parseTime(t.endTime)
    return ts !== null && ts - Date.now() > 0 && ts - Date.now() <= 48 * 3600 * 1000
  }).length
  return { available, ended, area: area.toFixed(1), soon }
})

const kanban = computed(() =>
  KANBAN_COLUMNS.map((col) => ({ ...col, items: tasks.value.filter((t) => Number(t.status) === col.status) }))
)

/* ---------------- 展示工具 ---------------- */
function joinText(value) {
  if (Array.isArray(value)) {
    const items = value.filter((v) => v !== null && v !== undefined && v !== '')
    return items.length ? items.join('、') : '-'
  }
  return value || '-'
}
function statusText(status) {
  if (status === null || status === undefined || status === '') return '-'
  const n = Number(status)
  return n === 0 ? '可接单' : n === 1 ? '已结束' : `未知(${status})`
}
/* 有进行中的派单时，农活 status 仍是 0，列表应显示派单/接单状态 */
function rowStatusText(row) {
  // 取消「接收」环节：派单即生效；历史 DISPATCHED 也按进行中展示
  if (row?.dispatchStatus === 'ACCEPTED' || row?.dispatchStatus === 'DISPATCHED') return '进行中'
  return statusText(row?.status)
}
function isEnded(status) {
  if (status === null || status === undefined || status === '') return false
  const n = Number(status)
  return n === 1 || n === 2
}
const pad = (n) => String(n).padStart(2, '0')
function parseTime(value) {
  if (!value) return null
  if (Array.isArray(value)) {
    const [y, m = 1, d = 1, h = 0, mi = 0, s = 0] = value
    const dt = new Date(y, m - 1, d, h, mi, s)
    return Number.isNaN(dt.getTime()) ? null : dt.getTime()
  }
  if (typeof value === 'string') {
    // 后端 LocalDateTime 未配置自定义 Serializer，返回 ISO-8601 无时区本地时间
    const norm = /^\d{4}-\d{2}-\d{2}T/.test(value)
      ? value.replace(/(\.\d+)?(Z|[+-]\d{2}:?\d{2})$/, '').replace('T', ' ').replace(/-/g, '/')
      : value.replace(/-/g, '/')
    const dt = new Date(norm)
    return Number.isNaN(dt.getTime()) ? null : dt.getTime()
  }
  const dt = new Date(value)
  return Number.isNaN(dt.getTime()) ? null : dt.getTime()
}
function fmtTime(value) {
  const ts = parseTime(value)
  if (ts === null) return value ? String(value) : '-'
  const d = new Date(ts)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/* ---------------- 数据加载 ---------------- */
async function load() {
  // S14.53C-7A（FE-1）：finance/未识别角色/角色未加载时不发起 tasks 页签任何初始化请求
  if (!canLoadTasks.value) return
  await Promise.all([loadTasks(), loadLands(), loadWorkTypes(), loadCrops()])
  // 地图数据已加载过时同步刷新；未进入过地图视图则不额外请求
  if (mapLandsLoaded) await loadMapLands(true)
  // 页头“刷新”需要同时刷新当前可见的派单页签；未加载过或不在该页签时不额外触发
  // /dispatch/list（该 GET 会触发后端 markTimeout 写库）
  if (dispatchLoaded.value && activeTab.value === 'dispatch') await loadDispatchTab()
}

async function loadTasks() {
  // S14.53C-7A（FE-1）：finance/未识别角色零请求，清空展示态，不加载农事列表
  if (!canLoadTasks.value) {
    tasks.value = []
    total.value = null
    loadError.value = ''
    return
  }
  const seq = ++listSeq
  loading.value = true
  loadError.value = ''
  try {
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      orderByCreateTimeDesc: true
    }
    if (statusFilter.value !== '' && statusFilter.value !== null) params.status = Number(statusFilter.value)
    if (typeFilter.value) params.workTypeId = [typeFilter.value]
    if (keyword.value.trim()) params.keyword = keyword.value.trim()
    const res = await listTasks(params)
    if (seq !== listSeq) return
    tasks.value = Array.isArray(res?.list) ? res.list : []
    // 筛选条件由后端执行；仅在后端返回 total 时展示服务端分页。
    total.value = res?.total === undefined ? null : res.total
  } catch (error) {
    if (seq !== listSeq) return
    tasks.value = []
    total.value = null
    loadError.value = error?.msg || error?.payload?.msg || error?.message || '未知错误'
    ElMessage.error('查询作业需求失败：' + loadError.value)
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

/** 选地块时：现场联系人电话为空则自动带出地块户主电话（可再手动修改） */
function onLandChange() {
  if (String(form.phoneNumber || '').trim()) return
  const ids = Array.isArray(form.landPlotId) ? form.landPlotId : []
  for (const id of ids) {
    const hit = lands.value.find((l) => String(l.id) === String(id))
    if (hit?.ownerPhone) {
      form.phoneNumber = String(hit.ownerPhone)
      break
    }
  }
}

async function loadLands() {
  // S14.53C-7A（FE-1）：finance/未识别角色零请求（后端地块查询 BE-13 全量分支）
  if (!canLoadTasks.value) {
    lands.value = []
    return
  }
  try {
    // 仅服务发布/编辑表单的地块下拉；地图已改用下面的 loadMapLands（上限 200 块）
    lands.value = await listLands()
  } catch {
    // 地块失败不阻断主列表；表单地块下拉为空
    lands.value = []
  }
}

/* 地图地块：切换视图时按需加载，复用 listLandsForMap 的 200 条上限 */
async function loadMapLands(force = false) {
  if (!canLoadTasks.value) {
    mapLands.value = []
    mapLandsError.value = ''
    return
  }
  if (mapLandsLoaded && !force) return
  mapLandsError.value = ''
  try {
    mapLands.value = await listLandsForMap()
    mapLandsLoaded = true
  } catch (e) {
    mapLands.value = []
    mapLandsError.value = `地块地图加载失败：${e?.message || '未知错误'}`
  }
}

function switchView(next) {
  view.value = next
  if (next === 'map') loadMapLands()
}

async function loadWorkTypes() {
  // S14.53C-7A（FE-1）：受限角色不加载作业类型下拉（仅筛选与表单使用，入口已隐藏）
  if (!canLoadTasks.value) {
    workTypeOptions.value = []
    workTypeHint.value = '作业类型'
    return
  }
  workTypeLoading.value = true
  try {
    workTypeOptions.value = await listWorkTypes()
    workTypeHint.value = workTypeOptions.value.length ? '作业类型' : '暂无可选作业类型'
  } catch (error) {
    workTypeOptions.value = []
    const code = Number(error?.code ?? error?.payload?.code ?? error?.status)
    if (code === 403) {
      workTypeHint.value = '暂无作业类型选项：缺少 field:work:check 权限'
    } else {
      const message = error?.payload?.msg || error?.msg || error?.message || '未知错误'
      workTypeHint.value = '作业类型加载失败，请刷新重试'
      ElMessage.error('获取作业类型失败：' + message)
    }
  } finally {
    workTypeLoading.value = false
  }
}

async function loadCrops() {
  // S14.53C-7A（FE-1）：受限角色不加载作物下拉（仅筛选与表单使用，入口已隐藏）
  if (!canLoadTasks.value) {
    cropOptions.value = []
    cropHint.value = '作物'
    return
  }
  cropLoading.value = true
  try {
    const response = await listCrops()
    const rows = Array.isArray(response?.data) ? response.data : []
    cropOptions.value = rows.map((row) => ({
      id: toStringId(row?.id),
      name: row?.cropName || ''
    })).filter((row) => row.id && row.name)
    cropHint.value = cropOptions.value.length ? '作物' : '暂无可选作物'
  } catch (error) {
    cropOptions.value = []
    cropHint.value = '作物加载失败，请刷新重试'
    ElMessage.error('获取作物列表失败：' + (error?.payload?.msg || error?.msg || error?.message || '未知错误'))
  } finally {
    cropLoading.value = false
  }
}

function handleQuery() {
  pageNum.value = 1
  loadTasks()
}
function handlePageChange(page) {
  pageNum.value = Number(page)
  loadTasks()
}
function handleSizeChange(size) {
  pageSize.value = Number(size)
  pageNum.value = 1
  loadTasks()
}

onMounted(async () => {
  await load()
  // 页签默认就是「派单调度」，不会触发 tab-change，这里显式初始化一次，
  // 否则统计卡片全是「—」、派单记录显示 0 条（2026-12-09 默认页签改动引入）
  if (canLoadTasks.value && !dispatchLoaded.value) {
    dispatchLoaded.value = true
    await loadDispatchTab()
  }
  // 从「农田作业管理」行内“派单”跳转：预选该条作业需求并直接打开派单弹窗
  const presetFarmWorkId = route.query?.farmWorkId
  if (presetFarmWorkId) openAssign('single', presetFarmWorkId)
})
/* ---------------- 行操作 ---------------- */
function onRowCommand(cmd, row) {
  if (cmd === 'detail') openDetail(row)
  else if (cmd === 'edit') openEdit(row)
  else if (cmd === 'revoke') revoke(row)
}

/* ---------------- 新建 / 编辑 ---------------- */
const formVisible = ref(false)
const formMode = ref('create')
const submitting = ref(false)
const EMPTY_FORM = { id: '', name: '', area: 1, endTime: '', phoneNumber: '', landPlotId: [], cropId: [], workTypeId: [] }
const form = reactive({ ...EMPTY_FORM })

function resetForm(patch = {}) {
  Object.assign(form, EMPTY_FORM, { landPlotId: [], cropId: [], workTypeId: [] }, patch)
}
function openCreate() {
  // S14.53C-7A（FE-1）：受限角色不打开表单弹窗（表单会触发地块/作物/作业类型下拉请求）
  if (!canLoadTasks.value) return
  // S14.59B：新增校验 home:farmWork:add（后端 FarmWorkController#add）
  if (!hasFarmWorkPerm('home:farmWork:add')) return ElMessage.warning('当前账号无权发布作业需求（需要 home:farmWork:add 权限）')
  formMode.value = 'create'
  resetForm()
  formVisible.value = true
}
function openEdit(row) {
  // S14.53C-7A（FE-1）：受限角色不打开表单弹窗
  if (!canLoadTasks.value) return
  // S14.59B：编辑校验 home:farmWork:update（后端 FarmWorkController#update）
  if (!hasFarmWorkPerm('home:farmWork:update')) return ElMessage.warning('当前账号无权编辑作业需求（需要 home:farmWork:update 权限）')
  if (!row) return
  formMode.value = 'edit'
  resetForm({
    id: row.id,
    name: row.name || '',
    area: Number(row.area) || 1,
    endTime: toFormDateTime(row.endTime),
    phoneNumber: row.phoneNumber || '',
    landPlotId: toStringIdList(row.landPlotId),
    cropId: toStringIdList(row.cropId),
    workTypeId: toStringIdList(row.workTypeId)
  })
  formVisible.value = true
}

// LocalDateTime 按 ISO-8601 无时区格式回填，不做时区换算。
function toFormDateTime(value) {
  const ts = parseTime(value)
  if (ts === null) return ''
  const d = new Date(ts)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

async function submitForm() {
  // S14.59B：新增/编辑分别校验 home:farmWork:add / home:farmWork:update（函数级 fail-closed，
  // 按钮显隐不构成权限保障；被间接触发时同样不会发出写请求）。
  const writePerm = formMode.value === 'edit' ? 'home:farmWork:update' : 'home:farmWork:add'
  if (!hasFarmWorkPerm(writePerm)) {
    return ElMessage.warning(`当前账号无权${formMode.value === 'edit' ? '编辑' : '发布'}作业需求（需要 ${writePerm} 权限）`)
  }
  if (submitting.value) return
  if (!form.name.trim()) return ElMessage.warning('请填写作业名称')
  const area = Number(form.area)
  if (!Number.isFinite(area) || area <= 0) return ElMessage.warning('亩数必须为大于 0 的有效数字')
  if (!form.endTime) return ElMessage.warning('请选择截止时间')
  if (!form.phoneNumber.trim()) return ElMessage.warning('请填写现场联系人电话')
  const endTs = parseTime(form.endTime)
  // 后端会校验 endTime > now，提前本地拦截，避免一次无意义的失败请求
  if (endTs !== null && endTs <= Date.now()) return ElMessage.warning('截止时间必须晚于当前时间')

  submitting.value = true
  try {
    const payload = {
      name: form.name.trim(),
      area,
      endTime: form.endTime,
      phoneNumber: form.phoneNumber.trim(),
      landPlotId: toStringIdList(form.landPlotId),
      cropId: toLongIdList(form.cropId),
      workTypeId: toLongIdList(form.workTypeId)
    }
    if (formMode.value === 'edit') {
      const res = await updateTask({ ...payload, id: form.id })
      ElMessage.success(res?.message || '已保存')
    } else {
      const res = await createTask(payload)
      ElMessage.success(res?.message || '已发布')
    }
    formVisible.value = false
    await loadTasks()
  } catch (error) {
    ElMessage.error(writeErrorText(
      formMode.value === 'edit' ? '保存' : '发布',
      error,
      formMode.value === 'edit' ? 'home:farmWork:update' : 'home:farmWork:add'
    ))
  } finally {
    submitting.value = false
  }
}

/* ---------------- 下架（后端软删除，status -> 1） ---------------- */
async function revoke(row) {
  if (!row) return
  // S14.59B：下架 = DELETE /farmWork/{id}，校验 home:farmWork:delete（后端 FarmWorkController#delete）
  if (!hasFarmWorkPerm('home:farmWork:delete')) return ElMessage.warning('当前账号无权下架作业需求（需要 home:farmWork:delete 权限）')
  try {
    await ElMessageBox.confirm(
      `确认下架「${row.name || row.id}」？后端会将状态置为「已结束」，列表将不再可接单（不做物理删除）。`,
      '下架确认',
      { type: 'warning', confirmButtonText: '确认下架', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const res = await revokeTask(row.id)
    detailVisible.value = false
    await loadTasks()
    ElMessage.success(res?.message || '已下架')
  } catch (error) {
    ElMessage.error(writeErrorText('下架', error, 'home:farmWork:delete'))
  }
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detail = ref(null)
function openDetail(row) {
  detail.value = row
  detailVisible.value = true
}

/* ---------------- 地图 ---------------- */
/* 关联数量只在已加载的 tasks（当前页）内匹配：后端没有「按地块查作业需求」接口，
 * 分页场景下此处结果仅代表当前页，文案必须写明「当前页」，不得表述为全部作业需求。 */
function onMapLand(l) {
  if (!l) return
  selectedLandId.value = l.id
  const related = tasks.value.filter((t) => (t.landPlotId || []).includes(String(l.id)))
  if (related.length) {
    ElMessage.info(`${l.name}：当前页关联 ${related.length} 条作业需求（${related.map((t) => statusText(t.status)).join('、')}）`)
  } else {
    ElMessage.info(`${l.name}：当前页暂无关联作业需求`)
  }
}

/* ================= 派单调度（第二阶段，复用 services/api 与 adapter） =================
 * 权限（S14.53C-1）：
 *  - admin = 技术超管/通配权限（isAdminUser）：仅用于全局统计卡片、刷新超时入口、列表“查看全部”文案；
 *    后端 /dispatch/stats、/dispatch/timeout 无角色注解，前端保持原超管入口，不扩大普通角色可见范围。
 *  - canDispatch = 派单写角色：后端 DispatchController 写端点为 hasAnyRoles('admin,company_admin,team_leader')；
 *    新建/批量派单、取消派单、调度建议入口按此判断，team_leader 的片区限制由后端 Service 保证。
 *  - 接单/完成仍按本人 assigneeId 与任务状态控制（canAccept/canComplete），与是否派单角色无关。
 *  - 作业需求 CRUD 遵循各自 home:farmWork:* 权限标识，不因拥有派单角色自动放开。
 * 机手 userId 取自 userStore，列表 assigneeId 注入由 services/api.js listDispatches 保持原样（本轮不改）。
 * 副作用：GET /dispatch/list 与 /dispatch/stats 会触发后端 markTimeout()，只在切页签与写操作后按需加载，
 * 页面不做轮询，也不在初始化时无条件请求。
 */
const userStore = useUserStore()
const admin = computed(() => isAdminUser())
// S14.53C-5E：finance 对派单零权限。隐藏派单页签并阻断派单数据加载（纵深防御，
// 与 app.js 路由级拒绝、api.js 函数级门禁叠加）。admin / team_leader 不受影响。
const financeUser = computed(() => isFinance())
// S14.53C-7A（FE-1）：作业需求（tasks）页签 fail-closed 门禁。
// 后端 POST /farmWork/list 注解被注释、无数据范围（BE-10），地块查询对 finance 全量（BE-13）：
// admin 保留全量；team_leader 保留既有可用行为（farmWork 片区收敛属后端待办，前端不本地伪造过滤）；
// finance 与未识别角色零请求；角色未加载时 isAdminUser/isTeamLeader 均为 false，天然 fail-closed。
// api.js 的 listTasks/listLands 已加同口径门禁，页面与 API 双层防御。
const canLoadTasks = computed(() => isAdminUser() || isTeamLeader())
/* S14.59B：作业需求写操作的权限标识门禁。
 * 后端写端点分别要求 home:farmWork:add / :update / :delete（FarmWorkController 的 @ss.hasPermi），
 * 与 canLoadTasks（页签可见范围）不是同一依据，故在其之上再收敛一层；
 * 不改变页面角色范围，也不在 services/api.js 的封装里加限制（避免影响其他调用者）。 */
function hasFarmWorkPerm(perm) {
  return canLoadTasks.value && checkPermi([perm])
}
// 写操作失败提示：403 明确写出所需权限标识，其余原样透传后端 msg，不吞错、不伪装成功。
function writeErrorText(action, error, perm) {
  const code = Number(error?.code ?? error?.payload?.code ?? error?.status)
  const message = error?.msg || error?.payload?.msg || error?.message || '未知错误'
  return code === 403 ? `${action}失败：无权限（需要 ${perm}）· ${message}` : `${action}失败：${message}`
}
// 派单写角色：技术超管(userId=1/*:*:*) + admin/team_leader。
// 后端 DispatchController 写端点为 hasAnyRoles('admin,company_admin,team_leader')；
// company_admin 已在 getInfo 入口归一为 admin（S15.1B），页面不再重复列出。
const canDispatch = computed(() => isSuperAdmin() || hasAnyRole(['admin', 'team_leader']))
const currentUserId = computed(() => toStringId(userStore.userId ?? userStore.user?.userId))

// 作业需求页签已隐藏（任务统一在「农田作业管理」维护），默认直接进派单调度
const activeTab = ref('dispatch')
const dispatchLoaded = ref(false)
const dispatches = ref([])
const dispatchRows = ref([])
const dispatchServerPaginated = ref(true)
const dispatchTotal = ref(null)
const dispatchPage = ref(1)
const dispatchPageSize = ref(10)
const dispatchStatus = ref('')
const dispatchLoading = ref(false)
const timeoutLoading = ref(false)
const stats = ref(emptyStats())
// S14.57B：statsReady 表示“已成功拿到过真实统计”。未就绪时统计卡一律显示 —，
// 避免首次加载/失败时把 emptyStats() 的全 0 当成真实数据展示。
const statsReady = ref(false)
const statsLoading = ref(false)
const statsError = ref('')
const suggestions = ref(null)
const suggestionsLoading = ref(false)

const DISPATCH_STATUS_OPTIONS = [
  // 取消「接收」环节后派单即生效，不再有待接单状态
  { value: 'ACCEPTED', label: '进行中' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'TIMEOUT', label: '已超时' },
  { value: 'CANCELLED', label: '已取消' }
]

/* S14.55B：派单状态色。
 * 后端真实枚举：WorkDispatch.STATUS_DISPATCHED/ACCEPTED/COMPLETED/TIMEOUT/CANCELLED（WorkDispatch L25-29）。
 * 共享组件 StatusTag 的调色板缺少「进行中」「已超时」，两者会落到 gray；
 * 这里只在本页按后端枚举给色，未识别状态回退 gray（与 StatusTag 默认一致），
 * 不改共享组件，避免影响其他页面的既有配色。状态值、文案与流转均未改动。 */
const DISPATCH_TONE = {
  DISPATCHED: 'amber',
  ACCEPTED: 'blue',
  COMPLETED: 'green',
  TIMEOUT: 'red',
  CANCELLED: 'gray'
}
function dispatchTone(status) {
  return DISPATCH_TONE[status] || 'gray'
}

const pendingTasks = computed(() => suggestions.value?.pendingTasks || [])
const operatorCandidates = computed(() => suggestions.value?.operatorCandidates || [])
const machineryOptions = computed(() => suggestions.value?.machineryOptions || [])
const recommendations = computed(() => suggestions.value?.recommendations || [])
// 数据缺口模块不再作为独立区块展示；后端返回的 dataGaps 仍完整保留在 suggestions.value 中，
// 接口调用与数据能力未删除（S14.56B）。

function emptyStats() {
  return { total: 0, completed: 0, accepted: 0, dispatched: 0, timeout: 0, cancelled: 0, completionRate: null, timeoutRate: null }
}
function rateText(v) {
  return v === null || v === undefined || v === '' ? '—' : v
}
/* S14.57B：统计卡取值。statsReady=false（未加载完/失败）时返回 —，不展示全 0。 */
function statNum(key) {
  return statsReady.value ? stats.value[key] : '—'
}
function statRate(key) {
  return statsReady.value ? rateText(stats.value[key]) : '—'
}
function errText(error) {
  return error?.msg || error?.payload?.msg || error?.message || '未知错误'
}
function candidateLabel(o) {
  const name = o.nickName || o.userName || o.userId
  const inflight = Number(o.inFlight) || 0
  const idle = o.idle ? '空闲' : `忙碌（${inflight} 单在途）`
  // 没有任何履约记录的人不写 0%，避免被误读成"完成率差"
  const base = Number(o.completed) + inflight + Number(o.timeout)
  const rateText = base === 0
    ? '暂无履约记录'
    : `完成率 ${o.completionRate === null || o.completionRate === undefined ? '—' : o.completionRate}%`
  return `${name} · ${idle} · ${rateText}`
}

function handleTabChange(name) {
  // S14.53C-5E：finance 零权限；S14.53C-8B：未知角色同样不得进入派单页签的数据加载链路
  if (!canLoadTasks.value) return
  if (name !== 'dispatch' || dispatchLoaded.value) return
  dispatchLoaded.value = true
  loadDispatchTab()
}
async function loadDispatchTab() {
  // S14.53C-5E / S14.53C-8B：非 admin/TL（含 finance 与未知角色）阻断派单列表/统计/建议的统一加载入口
  if (!canLoadTasks.value) return
  await Promise.all([
    loadDispatches(),
    admin.value ? loadStats() : Promise.resolve(),
    // 调度建议后端 hasAnyRoles(admin,company_admin,team_leader)，与面板显隐口径一致
    canDispatch.value ? loadSuggestions() : Promise.resolve()
  ])
}
async function loadDispatches() {
  // S14.53C-5E / S14.53C-8B：finance 与未知角色零权限，即使被其它入口误触发也不加载派单数据
  if (!canLoadTasks.value) return
  dispatchLoading.value = true
  try {
    const res = await listDispatches({
      pageNum: dispatchPage.value,
      pageSize: dispatchPageSize.value,
      status: dispatchStatus.value
    })
    // 服务端返回的 total 原样保留，不用已返回行数覆盖（两者含义不同）。
    // /dispatch/list 的实际行为：Controller 的 PageUtils.startPage() 把分页参数放进 PageHelper 线程变量，
    // 但 Service.selectList() 先执行 markTimeout()，其内部查询先消费了这份分页参数，
    // 真正的派单查询因此拿不到分页 -> 一次返回全部行，total 为全量行数（非分页总数）。
    // 以“返回行数 > 请求页大小”识别后改为对已返回数据本地切片；
    // 页面同时展示“共 total 条”与“已加载 N 条”，不混为一谈。
    dispatchTotal.value = res.total
    const ignoredPaging = res.list.length > dispatchPageSize.value
    dispatchServerPaginated.value = !ignoredPaging
    dispatchRows.value = res.list
    if (ignoredPaging) {
      applyLocalPage()
    } else {
      dispatches.value = res.list
    }
  } catch (error) {
    dispatchRows.value = []
    dispatches.value = []
    dispatchTotal.value = null
    ElMessage.error('查询派单失败：' + errText(error))
  } finally {
    dispatchLoading.value = false
  }
}
function applyLocalPage() {
  const start = (dispatchPage.value - 1) * dispatchPageSize.value
  dispatches.value = dispatchRows.value.slice(start, start + dispatchPageSize.value)
}
async function loadStats() {
  // S14.53C-8B：统计接口为 GET 但会触发后端 markTimeout 写库，非 admin/TL 一律不请求
  if (!canLoadTasks.value) return
  statsLoading.value = true
  try {
    stats.value = await getDispatchStats()
    statsError.value = ''
    statsReady.value = true
  } catch (error) {
    // 失败时不能把 0 当成真实统计展示：回退未就绪态（界面显示 —）并持久提示错误
    stats.value = emptyStats()
    statsReady.value = false
    statsError.value = errText(error)
    ElMessage.error('派单统计加载失败：' + statsError.value)
  } finally {
    statsLoading.value = false
  }
}
async function loadSuggestions() {
  // S14.53C-8B：调度建议后端限 admin/company_admin/team_leader，前端不向其他角色发起请求
  if (!canLoadTasks.value) return
  suggestionsLoading.value = true
  try {
    suggestions.value = await getDispatchSuggestions()
  } catch (error) {
    suggestions.value = null
    ElMessage.error('调度建议加载失败：' + errText(error))
  } finally {
    suggestionsLoading.value = false
  }
}

function handleDispatchQuery() {
  dispatchPage.value = 1
  loadDispatches()
}
function handleDispatchPage(page) {
  dispatchPage.value = Number(page)
  if (dispatchServerPaginated.value) loadDispatches()
  else applyLocalPage()
}
function handleDispatchSize(size) {
  dispatchPageSize.value = Number(size)
  dispatchPage.value = 1
  if (dispatchServerPaginated.value) loadDispatches()
  else applyLocalPage()
}

/* 按钮显隐只做交互层过滤，权限仍由后端 @PreAuthorize 与本人校验决定 */
function isMine(row) {
  return !!currentUserId.value && row.assigneeId === currentUserId.value
}
                    /* 取消「接收」环节：派单即生效，不再需要机手点击接单 */
function canComplete(row) {
  // S14.53C-5E：finance 显式排除，不展示也不允许触发完成
  return !financeUser.value && !admin.value && row.status === 'ACCEPTED' && isMine(row)
}
/* 取消派单：后端 hasAnyRoles('admin,company_admin,team_leader')，且仅拒绝 COMPLETED / CANCELLED，
 * TIMEOUT 仍可取消；team_leader 的片区限制由后端 Service 保证，前端只做角色与状态过滤。 */
function canCancel(row) {
  return canDispatch.value && ['DISPATCHED', 'ACCEPTED', 'TIMEOUT'].includes(row.status)
}

async function confirmAction(text) {
  try {
    await ElMessageBox.confirm(text, '操作确认', { type: 'warning', confirmButtonText: '确认', cancelButtonText: '取消' })
    return true
  } catch {
    return false
  }
}
async function afterWrite(message) {
  if (message) ElMessage.success(message)
  await loadDispatches()
  if (admin.value) await loadStats()
}
async function doComplete(row) {
  // S14.53C-8B：写操作函数级门禁
  if (!canLoadTasks.value) return ElMessage.warning('当前角色没有派单操作权限')
  if (!(await confirmAction(`确认完成「${row.dispatchNo || row.id}」？`))) return
  try {
    await completeDispatch(row.id)
    await afterWrite('已完成')
  } catch (error) {
    ElMessage.error('完成失败：' + errText(error))
  }
}
async function doCancel(row) {
  // S14.53C-8B：取消派单为写操作，非 admin/TL 一律拒绝
  if (!canLoadTasks.value) return ElMessage.warning('当前角色没有派单操作权限')
  if (!(await confirmAction(`确认取消派单「${row.dispatchNo || row.id}」？取消后不可恢复。`))) return
  try {
    await cancelDispatch(row.id)
    await afterWrite('已取消')
  } catch (error) {
    ElMessage.error('取消失败：' + errText(error))
  }
}
async function refreshTimeout() {
  // S14.53C-8B：超时刷新是写副作用接口（后端 markTimeout），非 admin/TL 一律拒绝；
  // S14.57B：入口按钮为 v-if="admin"，此处补函数级 admin 校验与按钮口径一致
  //（非 admin 即使被其它方式触发也不会调用 POST /dispatch/timeout）。
  // 接口本身的调用行为、确认弹窗与提示文案保持不变。
  if (!canLoadTasks.value) return ElMessage.warning('当前角色没有派单操作权限')
  if (!admin.value) return ElMessage.warning('仅管理员可刷新超时状态')
  if (!(await confirmAction('确认刷新超时状态？超过截止时间仍未完成的派单将被标记为已超时。'))) return
  timeoutLoading.value = true
  try {
    const res = await refreshDispatchTimeout()
    ElMessage.success(res.message || `已标记超时派单 ${res.count} 条`)
    await loadDispatches()
    if (admin.value) await loadStats()
  } catch (error) {
    ElMessage.error('刷新超时失败：' + errText(error))
  } finally {
    timeoutLoading.value = false
  }
}

/* ---------------- 派单弹窗 ---------------- */
const assignVisible = ref(false)
const assignMode = ref('single')
const assignSubmitting = ref(false)
const assignForm = reactive({ farmWorkId: '', farmWorkIds: [], assigneeId: '', machineId: '', deadline: '', unitPrice: '', remark: '' })
// 可选农机：派单必须落到具体设备；仅上架农机，已被进行中派单占用的由后端标记并禁用
const machineOptions = ref([])
async function loadMachineOptions() {
  try {
    machineOptions.value = await listDispatchMachineOptions(assignForm.assigneeId || undefined)
  } catch (e) {
    machineOptions.value = []
  }
}
// 片区规则：换了机手，只能选该机手所在片区的农机，旧选择作废
function onAssigneeChange() {
  assignForm.machineId = ''
  loadMachineOptions()
}
function machineOptionLabel(m) {
  if (!m) return ''
  if (m.occupied) {
    return `${m.name} · 已占用（${m.dispatchNo || '派单中'}${m.assigneeNick ? ' / ' + m.assigneeNick : ''}）`
  }
  return m.name
}
const assignTaskOptions = computed(() => {
  // 只使用后端下发的「待派作业」：已排除已认领、已派单、进行中、已完成的任务。
  // 不再回退到全部 status=0 任务，否则"正在跑的任务"照样能被选中再派一次。
  return pendingTasks.value.map((t) => ({ id: t.farmWorkId, name: t.name || t.farmWorkId }))
})

function openAssign(mode, presetFarmWorkId) {
  assignMode.value = mode
  Object.assign(assignForm, { farmWorkId: '', farmWorkIds: [], assigneeId: '', machineId: '', deadline: '', unitPrice: '', remark: '' })
  // 从「农田作业管理」行内“派单”跳转过来时，直接预选该条作业需求
  if (presetFarmWorkId) assignForm.farmWorkId = String(presetFarmWorkId)
  assignVisible.value = true
  loadMachineOptions()
  if (canDispatch.value && !suggestions.value && !suggestionsLoading.value) loadSuggestions()
}

async function submitAssign() {
  // S14.58B：写操作函数级门禁（与按钮 v-if="canDispatch" 同口径），
  // 即使通过非按钮途径触发，也不会向 POST /dispatch 或 /dispatch/batch 发请求。
  if (!canDispatch.value) return ElMessage.warning('当前角色没有派单权限')
  if (assignSubmitting.value) return
  if (assignMode.value === 'single' && !assignForm.farmWorkId) return ElMessage.warning('请选择作业需求')
  if (assignMode.value === 'batch' && !assignForm.farmWorkIds.length) return ElMessage.warning('请至少选择一条作业需求')
  if (!assignForm.assigneeId) return ElMessage.warning('请选择机手')
  if (!assignForm.machineId) return ElMessage.warning('请选择农机（哪台车干活），否则无法确认实际作业设备')
  const selectedMachine = machineOptions.value.find((m) => m.id === assignForm.machineId)
  if (selectedMachine?.occupied) return ElMessage.warning('所选农机已被其他进行中派单占用，请重新选择')
  if (!assignForm.deadline) return ElMessage.warning('请选择截止时间')
  const deadlineTs = parseTime(assignForm.deadline)
  if (deadlineTs === null || deadlineTs <= Date.now()) return ElMessage.warning('截止时间必须晚于当前时间')

  const batch = assignMode.value === 'batch'
  const target = operatorCandidates.value.find((o) => o.userId === assignForm.assigneeId)
  const who = target ? (target.nickName || target.userName || target.userId) : assignForm.assigneeId
  if (!(await confirmAction(batch ? `确认向「${who}」批量派单？` : `确认向「${who}」派单？`))) return

  assignSubmitting.value = true
  try {
    if (batch) {
      const res = await dispatchBatch({
        farmWorkIds: assignForm.farmWorkIds,
        assigneeId: assignForm.assigneeId,
        machineId: assignForm.machineId,
        deadline: assignForm.deadline,
        remark: assignForm.remark
      })
      ElMessage.success(res.message || `批量派单成功，共 ${res.count} 单`)
    } else {
      const res = await dispatchOne({
        farmWorkId: assignForm.farmWorkId,
        assigneeId: assignForm.assigneeId,
        machineId: assignForm.machineId,
        deadline: assignForm.deadline,
        // 单价可空；填了必须是非负数字
        unitPrice: assignForm.unitPrice === '' ? null : Number(assignForm.unitPrice),
        remark: assignForm.remark
      })
      ElMessage.success(res.message || '派单成功')
    }
    assignVisible.value = false
    await loadDispatches()
    if (admin.value) await loadStats()
  } catch (error) {
    if (batch) {
      // 后端批量派单可能部分成功且不回滚：不得提示“全部失败”，必须让管理员刷新核对
      ElMessage.error(`${errText(error)}。后端可能已部分成功，请刷新列表核对实际结果。`)
      assignVisible.value = false
      await loadDispatches()
      if (admin.value) await loadStats()
    } else {
      ElMessage.error('派单失败：' + errText(error))
    }
  } finally {
    assignSubmitting.value = false
    await loadMachineOptions()
  }
}

/* ---------------- 派单详情（GET /dispatch/{id}，真实只读查询） ---------------- */
const dispatchDetailVisible = ref(false)
const dispatchDetail = ref(null)
const dispatchDetailLoading = ref(false)
const dispatchDetailError = ref('')
const dispatchDetailId = ref('')

async function loadDispatchDetail(id) {
  dispatchDetailLoading.value = true
  dispatchDetailError.value = ''
  try {
    dispatchDetail.value = await getDispatch(id)
  } catch (error) {
    dispatchDetail.value = null
    dispatchDetailError.value = errText(error)
  } finally {
    dispatchDetailLoading.value = false
  }
}

function openDispatchDetail(row) {
  dispatchDetailId.value = row.id
  dispatchDetail.value = null
  dispatchDetailError.value = ''
  dispatchDetailVisible.value = true
  loadDispatchDetail(row.id)
}

function retryDispatchDetail() {
  if (dispatchDetailId.value) loadDispatchDetail(dispatchDetailId.value)
}
</script>

<style scoped>
.filter-bar.flat { background: var(--surface-2); margin-bottom: 12px; padding: 9px 11px; }
.op-btn { padding: 0 3px; }
.warn-text { color: var(--amber-600); font-weight: 600; }
.kanban { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.kb-col { background: var(--surface-2); border: 1px solid var(--border); border-radius: 10px; padding: 8px; min-height: 300px; }
.kb-head { display: flex; align-items: center; gap: 5px; font-size: 11.5px; font-weight: 650; padding: 2px 3px 7px; }
.kb-count { margin-left: auto; min-width: 17px; height: 17px; padding: 0 4px; border-radius: 9px; background: #fff; border: 1px solid var(--border); color: var(--text-2); font-size: 10px; display: grid; place-items: center; }
.kb-body { display: flex; flex-direction: column; gap: 6px; max-height: 420px; overflow-y: auto; }
.kb-card { background: #fff; border: 1px solid var(--border); border-radius: 8px; padding: 7px 8px; cursor: pointer; transition: border-color 0.16s, box-shadow 0.16s; }
.kb-card:hover { border-color: var(--brand-300); box-shadow: var(--shadow-sm); }
.kb-title { font-size: 11.5px; font-weight: 650; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.kb-meta, .kb-dead { font-size: 10px; color: var(--text-3); margin-top: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.kb-dead { color: var(--text-2); }
.kb-empty { padding: 22px 0; text-align: center; font-size: 10.5px; color: var(--text-3); }
/* 空态/失败态：与 FarmWorkList 的 #empty 文案层级一致（该页为 scoped 样式，这里按同口径声明） */
.empty-title { font-size: 13px; font-weight: 600; color: var(--text-2); }
.empty .hint { margin-top: 4px; }
.form-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 14px; }
.form-grid .full { grid-column: 1 / -1; }
.pager-wrap { display: flex; justify-content: flex-end; margin-top: 12px; }
</style>
