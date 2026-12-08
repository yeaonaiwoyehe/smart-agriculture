<template>
  <div class="page">
    <PageHeader
      title="地块管理"
      desc="地块信息与边界管理"
    >
      <template #actions>
        <!-- S14.53C-6D：写操作后端依赖 field:square:*（sys_menu 未落地，非管理员必 403），按钮仅管理员可见 -->
        <el-button v-if="adminUser" :icon="Plus" @click="openCreate">新增地块</el-button>
        <el-button v-if="adminUser" :icon="Upload" @click="importVisible = true">导入地块</el-button>
        <!-- 地块 AI 助手：finance/未识别角色整页不加载地块数据，入口一并关闭 -->
        <el-button v-if="!blocked" type="primary" :icon="MagicStick" @click="agentVisible = true">地块 AI 助手</el-button>
      </template>
    </PageHeader>

    <!-- S14.53C-6D：finance/未识别角色 fail-closed，零请求；地块数据非财务职责 -->
    <el-alert v-if="blocked" type="info" :closable="false" show-icon class="mt-3"
      title="地块管理暂不可用"
      description="地块档案属于生产业务数据，不属于财务职责范围，当前角色不加载、不展示地块数据。" />

    <el-alert v-if="loadError || summaryError" type="error" :closable="false" show-icon class="mt-3" :title="loadError || summaryError">
      <template #default><el-button size="small" type="primary" @click="loadLands">重试</el-button></template>
    </el-alert>

    <el-alert v-if="!blocked && summary?.demoCount" type="info" :closable="false" show-icon class="mt-3"
      :title="`当前账号含 ${summary.demoCount.toLocaleString('zh-CN')} 块模拟地块，作物、等级、单价和状态用于演示。`" />

    <div v-if="!blocked" class="grid cols-4">
      <StatCard label="地块总数" :value="summary?.total ?? '—'" unit="块" icon="MapLocation" foot="当前账号可见地块" />
      <StatCard label="总面积" :value="summary?.area.toFixed(1) ?? '—'" unit="亩" icon="DataLine" foot="当前账号可见地块" />
      <StatCard label="一地一码覆盖率"
        :value="summary?.total ? (summary.codedCount / summary.total * 100).toFixed(2) : '—'"
        unit="%" icon="CircleCheck" foot="当前账号可见地块" />
      <StatCard label="待作业地块" :value="summary?.demoCount ? summary.pendingCount : '—'"
        unit="块" icon="Warning" tone="amber" :foot="summary?.demoCount ? '按模拟作业状态统计' : '暂无地块作业状态'" />
    </div>

    <div v-if="!blocked" class="filter-bar mt-3">
      <el-input v-model="keyword" placeholder="搜索名称 / 编码 / 地址" clearable style="width: 242px" />
      <el-select v-model="district" placeholder="片区" style="width: 118px">
        <el-option label="全部" value="" />
        <el-option v-for="d in summary?.districts ?? []" :key="d" :label="d" :value="d" />
      </el-select>
      <div class="grow" />
      <span class="filter-hint">已选 {{ selectedRows.length }} 块</span>
      <el-button :disabled="selectedRows.length !== 1" @click="batchSplit">拆分</el-button>
      <el-button :disabled="selectedRows.length !== 2" @click="batchMerge">合并</el-button>
    </div>

    <div v-if="!blocked" class="land-grid">
      <PanelCard title="地块分布" sub="独立加载最多 200 条可用边界，点击可聚焦边界">
        <template #extra><span class="tag green">{{ mapLands.length }} 块</span></template>
        <div v-loading="mapLoading">
          <el-alert v-if="mapError" type="error" :closable="false" show-icon class="mb-2" :title="mapError">
            <el-button size="small" @click="loadMapLands">重新加载</el-button>
          </el-alert>
          <el-empty v-else-if="!mapLoading && !mapLands.length" description="暂无可展示的地块边界数据" />
          <FarmMap
            v-else
            :lands="mapLands"
            fit-lands
            :selected-land="selectedLandId"
            :height="430"
            @select-land="onMapSelect"
          />
        </div>
      </PanelCard>

      <PanelCard v-loading="loading" title="地块台账" :sub="`共 ${landPageTotal} 块`" tight>
        <el-table
          :data="lands"
          size="small"
          row-key="id"
          highlight-current-row
          style="width: 100%"
          @row-click="onRowClick"
        >
          <el-table-column type="selection" width="30" />
          <el-table-column label="编码" width="94" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="code-cell">{{ row.code || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="名称" min-width="108" show-overflow-tooltip>
            <template #default="{ row }"><span class="cell-main">{{ row.name }}</span></template>
          </el-table-column>
          <el-table-column label="村/片区" min-width="98">
            <template #default="{ row }">
              <div v-if="row.village" class="name-cell">{{ row.village }}</div>
              <div class="sub-cell">{{ row.district }}</div>
            </template>
          </el-table-column>
          <el-table-column prop="crop" label="作物" width="62" />
          <el-table-column label="面积（亩）" width="77" align="right">
            <template #default="{ row }"><span class="num ledger-number">{{ row.area === null ? '—' : row.area.toFixed(3) }}</span></template>
          </el-table-column>
          <el-table-column label="分组归属" min-width="132">
            <template #default="{ row }">
              <div class="sub-cell">行政村：{{ villageGroupLabel(row) }}</div>
              <div class="sub-cell">片区：{{ regionGroupLabel(row) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="等级" width="48">
            <template #default="{ row }"><span :class="row.grade ? '' : 'hint'">{{ row.grade || '—' }}</span></template>
          </el-table-column>
          <el-table-column label="单价（元/亩）" width="91" align="right">
            <template #default="{ row }"><span class="num ledger-number">{{ row.price === null ? '—' : row.price.toFixed(2) }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="74">
            <template #default="{ row }">
              <StatusTag v-if="row.status" :status="row.status" />
              <span v-else class="hint">—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="150">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click.stop="openDetail(row)">详情</el-button>
              <el-button link type="primary" size="small" @click.stop="openBoundary(row)">边界</el-button>
              <!-- 写操作 field:square:update/delete 未在 sys_menu 落地，非管理员必 403，按钮仅管理员可见 -->
              <el-button v-if="adminUser" link type="primary" size="small" @click.stop="openEdit(row)">编辑</el-button>
              <el-button v-if="adminUser" link type="danger" size="small" @click.stop="removeLandRow(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-model:current-page="page"
          :page-size="pageSize"
          :total="landPageTotal"
          layout="total, prev, pager, next"
          size="small"
          background
        />
      </PanelCard>
    </div>

    <div ref="groupsAnchor" aria-hidden="true"></div>
    <PanelCard
      v-if="!blocked"
      class="mt-3"
      title="地块分组统计"
      sub="GET /landPlot/groups · 仅统计当前账号创建（create_by=当前账号）且未删除的地块"
    >
      <template #extra>
        <el-select v-model="groupType" size="small" style="width: 118px" @change="loadGroups">
          <el-option label="行政村" value="VILLAGE" />
          <el-option label="片区" value="REGION" />
        </el-select>
        <el-button size="small" :loading="groupsLoading" @click="loadGroups">刷新</el-button>
      </template>

      <div v-if="groupsError" class="state-block">
        <el-alert type="error" :closable="false" show-icon :title="`分组数据加载失败：${groupsError}`" />
        <el-button size="small" @click="loadGroups">重新加载</el-button>
      </div>
      <el-alert v-else-if="!groupsAvailable" type="warning" :closable="false" show-icon
        title="分组功能尚未初始化"
        description="后端 land_plot_group / land_plot_group_assignment 表不存在，需先应用 database/land_plot_grouping_ddl.sql。" />
      <div v-else v-loading="groupsLoading">
        <!-- 字典为空不是接口故障：未分组行仍来自真实统计，继续展示 -->
        <el-alert
          v-if="!groupsLoading && !dictGroups.length"
          class="mb-2"
          type="info"
          :closable="false"
          show-icon
          :title="`尚未建立${groupTypeLabel}分组`"
          :description="`后端 ${groupType} 字典当前没有任何记录，因此${groupTypeLabel}类分组暂无明细行；下方“未分组”仍为后端实时统计结果。本阶段只读，未接入创建分组入口。`"
        />

        <p v-if="groups.length && !groupsLoading" class="hint" style="font-size: 11.5px; margin: 0 0 8px">
          {{ groupTypeLabel }}分组 {{ dictGroups.length }} 个 ·
          未分组地块 {{ ungroupedRow && ungroupedRow.plotCount !== null ? ungroupedRow.plotCount : '—' }} 块
        </p>

        <el-table v-if="groups.length" :data="groups" size="small" style="width: 100%">
          <el-table-column label="分组名称" min-width="150">
            <template #default="{ row }">
              <span :class="row.groupCode ? 'cell-main' : 'hint'">{{ row.groupName }}</span>
            </template>
          </el-table-column>
          <el-table-column label="分组编号" min-width="150">
            <template #default="{ row }">
              <span class="mono">{{ row.groupCode || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="地块数" width="96" align="right">
            <template #default="{ row }"><span class="num">{{ row.plotCount === null ? '—' : row.plotCount }}</span></template>
          </el-table-column>
          <el-table-column label="面积（后端原值）" width="160" align="right">
            <template #default="{ row }"><span class="num">{{ row.totalArea === null ? '—' : row.totalArea }}</span></template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!groupsLoading" :description="`后端未返回${groupTypeLabel}统计行（含未分组）`" />
      </div>

      <p class="hint" style="font-size: 11.5px; margin: 8px 0 0">
        统计口径：仅统计当前账号创建（create_by=当前账号）且未删除的地块，与“地块台账 / 看板”的数据权限口径不同，
        两者数量不保证一致；行政村与片区各自独立统计，切换后“未分组”数量可能不同。
      </p>
      <p class="hint" style="font-size: 11.5px; margin: 4px 0 0">
        “面积”为后端 SUM(land_area) 原值，单位尚未经后端确认，本页不标注单位、不做换算、不做四舍五入。
        分组创建与批量归组接口（POST /landPlot/groups、PUT /landPlot/groups/assignment）依赖 field:square:update
        且未在系统菜单落地，本阶段不接入任何写操作。
      </p>
    </PanelCard>

    <el-dialog v-model="boundaryVisible" title="地块边界检查" width="440px" :close-on-click-modal="false" destroy-on-close>
      <el-alert v-if="boundaryError" class="mb-2" type="error" :closable="false" show-icon :title="boundaryError" />
      <el-form label-width="92px">
        <el-form-item label="地块"><el-input :model-value="boundaryForm.landName" disabled /></el-form-item>
        <el-form-item label="经度"><el-input v-model="boundaryForm.longitude" placeholder="如 113.264385" /></el-form-item>
        <el-form-item label="纬度"><el-input v-model="boundaryForm.latitude" placeholder="如 23.129112" /></el-form-item>
      </el-form>
      <el-alert v-if="boundaryResult" class="mt-2" :closable="false" show-icon
        :type="boundaryResult.inBounds === true ? 'success' : boundaryResult.position === 'UNAVAILABLE' ? 'warning' : 'info'"
        :title="`定位结果：${boundaryResult.label}`"
        :description="boundaryResult.inBounds === null
          ? '后端未返回是否可作业判定'
          : boundaryResult.inBounds ? '该点可用于作业核算' : '该点不在可作业范围内'" />
      <p class="hint" style="font-size: 11.5px; margin: 8px 0 0">
        只读接口 GET /landPlot/boundary/check，后端按当前账号校验地块归属，不写入任何核算结果。
      </p>
      <template #footer>
        <el-button @click="boundaryVisible = false">关闭</el-button>
        <el-button type="primary" :loading="boundaryLoading" @click="submitBoundary">开始检查</el-button>
      </template>
    </el-dialog>

    <LandSplitDialog v-if="splitTarget" :land="splitTarget" @close="splitTarget = null" @saved="onSplitSaved" />
    <LandMergeDialog v-if="mergeTargets" :lands="mergeTargets" @close="mergeTargets = null" @saved="onMergeSaved" />

    <el-drawer v-model="detailVisible" title="地块详情" :size="640" destroy-on-close>
      <div v-if="detail">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title">{{ detail.name }}</div>
            <div class="detail-sub mono">{{ detail.code || '未返回编码' }} · {{ detail.address || '地址未填写' }} · {{ detail.village || '—' }} · 当前版本 {{ detail.version || '—' }}</div>
            <div v-if="detailLoading" class="hint" role="status">补充信息加载中…</div>
          </div>
          <StatusTag v-if="detail.status" :status="detail.status" />
          <span v-if="detail.demo" class="tag">模拟地块</span>
          <el-button size="small" :icon="CopyDocument" class="copy-btn" @click="copyCode">复制一地一码</el-button>
        </div>

        <div class="detail-grid">
          <div v-if="detail.raw.address" class="detail-field"><div class="detail-label">地址</div><div class="detail-value">{{ detail.raw.address }}</div></div>
          <div v-if="detail.owner" class="detail-field"><div class="detail-label">权属</div><div class="detail-value">{{ detail.owner }}</div></div>
          <div v-if="detail.soil" class="detail-field"><div class="detail-label">土壤类型</div><div class="detail-value">{{ detail.soil }}</div></div>
          <div v-if="detail.slope" class="detail-field"><div class="detail-label">坡度</div><div class="detail-value">{{ detail.slope }}</div></div>
          <div v-if="detail.width !== null" class="detail-field"><div class="detail-label">标准幅宽</div><div class="detail-value">{{ detail.width }} 米</div></div>
          <div v-if="detail.quality" class="detail-field"><div class="detail-label">质量要求</div><div class="detail-value">{{ detail.quality }}</div></div>
          <div v-if="detail.updatedAt" class="detail-field"><div class="detail-label">更新时间</div><div class="detail-value">{{ detail.updatedAt }}</div></div>
          <div class="detail-field"><div class="detail-label">核算面积</div><div class="detail-value">{{ detail.area === null ? '—' : detail.area.toFixed(3) + ' 亩' }}</div></div>
          <div class="detail-field"><div class="detail-label">作业单价</div><div class="detail-value">{{ detail.price === null ? '—' : detail.price.toFixed(2) + ' 元/亩' }}</div></div>
          <div class="detail-field"><div class="detail-label">作物</div><div class="detail-value">{{ detail.crop }}</div></div>
          <div class="detail-field"><div class="detail-label">分组归属</div><div class="detail-value">{{ detailGroupText }}</div></div>
        </div>

        <div v-if="detail.image" class="detail-photo mt-3">
          <el-image
            :src="detail.image"
            :preview-src-list="[detail.image]"
            fit="cover"
            style="width: 100%; height: 170px; border-radius: 10px"
          >
            <template #error><div class="photo-fallback">照片加载失败</div></template>
          </el-image>
          <div class="photo-caption">
            <el-icon><Picture /></el-icon>
            <span>地块实拍照片</span>
          </div>
        </div>
        <div v-else-if="!detailLoading" class="photo-caption mt-3">
          <el-icon><Picture /></el-icon>
          <span>暂无实拍照片</span>
        </div>

        <FarmMap
          :lands="[detail]"
          fit-lands
          :selected-land="detail.id"
          :height="220"
          :show-labels="false"
          :show-legend="false"
          class="mt-3"
        />

        <el-tabs v-model="detailTab" class="mt-3">
          <el-tab-pane label="基础信息" name="base">
            <div class="grid cols-2">
              <div class="mini-metric"><div class="v num">{{ detail.workCount === null ? '—' : detail.workCount }}</div><div class="l">累计作业次数</div></div>
              <div class="mini-metric"><div class="v num">{{ detail.lastWork || '—' }}</div><div class="l">最近作业日期</div></div>
              <div class="mini-metric"><div class="v num">{{ detail.grade || '—' }}</div><div class="l">地力等级</div></div>
              <div class="mini-metric"><div class="v num">{{ detail.version || '—' }}</div><div class="l">当前版本</div></div>
            </div>
            <div class="hint-line mt-2">
              <el-icon :size="13"><Lock /></el-icon>
              <span>后端未提供地力等级、版本号与累计作业次数字段时，此处显示“—”，不做推算。</span>
            </div>
          </el-tab-pane>
          <el-tab-pane label="历史版本" name="history">
            <div v-if="mergeHistoryLoading" class="empty" role="status">合并来源加载中…</div>
            <el-alert v-else-if="mergeHistoryError" :title="mergeHistoryError" type="error" :closable="false" />
            <el-table v-else-if="mergeHistory.length" :data="mergeHistory" size="small">
              <el-table-column label="合并前地块" min-width="130">
                <template #default="{ row }">{{ row.snapshot.land_name }}</template>
              </el-table-column>
              <el-table-column label="原编码" min-width="150">
                <template #default="{ row }">{{ row.snapshot.plot_code || row.sourceId }}</template>
              </el-table-column>
              <el-table-column prop="createdAt" label="合并时间" min-width="150" />
            </el-table>
            <el-timeline>
              <el-timeline-item v-for="h in (detail.history || [])" :key="h.version" :timestamp="h.at" placement="top">
                <div class="strong" style="font-size: 12.5px">{{ h.version }} · {{ h.user }}</div>
                <div class="hint" style="font-size: 11.5px">{{ h.note }}</div>
              </el-timeline-item>
            </el-timeline>
            <div v-if="!mergeHistoryLoading && !mergeHistoryError && !mergeHistory.length && !(detail.history || []).length" class="empty" style="line-height: 1.9; text-align: left">
              暂无可展示的版本记录。GET /landPlot/history 返回的是已删除地块列表（非版本历史），GET /landPlot/remeasure 依赖 Elasticsearch（当前不可用），均未接入。
            </div>
          </el-tab-pane>
          <el-tab-pane label="作业记录" name="orders" lazy>
            <!-- S14.53C-6D：作业记录数据源无片区数据范围，仅管理员加载；team_leader 显示明确暂不可用 -->
            <template v-if="adminUser">
              <el-alert v-if="landOrdersError" :title="landOrdersError" :closable="false" type="error" show-icon />
              <div v-else-if="landOrdersLoading" class="empty" role="status">作业记录加载中…</div>
              <el-table v-else-if="landOrders.length" :data="landOrders" size="small">
                <el-table-column prop="id" label="作业单号" width="132" />
                <el-table-column label="作业面积" width="86">
                  <template #default="{ row }"><span class="num">{{ row.effectiveArea == null ? '—' : row.effectiveArea + ' 亩' }}</span></template>
                </el-table-column>
                <el-table-column prop="operatorName" label="农机手" min-width="76" />
                <el-table-column label="状态" width="76">
                  <template #default="{ row }"><StatusTag :status="row.status" /></template>
                </el-table-column>
              </el-table>
              <div v-else class="empty">该地块暂无作业记录</div>
              <el-pagination v-if="landOrdersTotal > landOrdersPageSize" v-model:current-page="landOrdersPage"
                :page-size="landOrdersPageSize" :total="landOrdersTotal" layout="prev, pager, next" small />
            </template>
            <div v-else class="empty">作业记录暂不可用：数据源接口未提供片区数据范围，无法确认记录归属，不加载展示。</div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-drawer>

    <el-dialog v-model="importVisible" title="导入地块" width="520px">
      <div class="upload-zone">
        <el-icon :size="26"><UploadFilled /></el-icon>
        <div class="upload-title">{{ fileName || '支持 GeoJSON(.geojson/.json) 或 Shapefile ZIP(.zip)' }}</div>
        <div class="hint" style="font-size: 11px">单文件不超过 10MB；确认后先由后端预检（dryRun），预检通过才写入地块</div>
        <input ref="fileInput" type="file" accept=".zip,.json,.geojson" hidden @change="onFilePicked" />
        <el-button size="small" class="mt-2" @click="pickFile">选择文件</el-button>
      </div>
      <div v-if="importPreview" class="hint-line mt-2">
        <el-icon :size="13"><InfoFilled /></el-icon>
        <span>
          预检结果：共 {{ importPreview.totalCount }} 条，有效 {{ importPreview.validCount }} 条，无效 {{ importPreview.invalidCount }} 条<template v-if="importPreview.importedCount">，已导入 {{ importPreview.importedCount }} 条</template>
        </span>
      </div>
      <div v-if="importPreview?.items?.length" class="import-items">
        <div v-for="it in importPreview.items.slice(0, 5)" :key="it.index" class="import-item">
          <span class="mono" style="font-size: 10.5px">{{ it.plotCode || `#${it.index + 1}` }}</span>
          <span :class="it.status === 'INVALID' ? 'imp-err' : 'imp-ok'">{{ importStatusText(it.status) }}</span>
          <span class="hint" style="font-size: 10.5px">{{ it.landName }} {{ it.message }}</span>
        </div>
        <div v-if="importPreview.items.length > 5" class="hint" style="font-size: 10.5px">…共 {{ importPreview.items.length }} 条，仅显示前 5 条</div>
      </div>
      <div class="hint-line mt-2">
        <el-icon :size="13"><InfoFilled /></el-icon>
        <span>预检不写库；写入成功后自动赋码，历史版本与作业单关联不受影响。</span>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button type="primary" :loading="importing" @click="confirmImport">确认导入</el-button>
      </template>
    </el-dialog>

    <!-- 新增 / 编辑地块：字段与后端 LandPlotVO 校验注解一致，file 为后端必填参数 -->
    <el-dialog v-model="formVisible" :title="formMode === 'create' ? '新增地块' : '编辑地块'" width="580px" :close-on-click-modal="false">
      <el-alert v-if="formError" type="error" :closable="false" show-icon :title="formError" style="margin-bottom: 10px" />
      <el-form label-width="92px">
        <el-form-item label="地块名称" required><el-input v-model="landForm.landName" maxlength="50" placeholder="如：示范田-13 规则矩形" /></el-form-item>
        <el-form-item label="地块类型" required><el-input v-model="landForm.landType" placeholder="后端取值示例：新增 / 插花地" /></el-form-item>
        <el-form-item label="地块地址" required>
          <div style="width: 100%">
            <AddressCascade ref="addressCascadeRef" v-model="landForm.address" />
            <div v-if="legacyAddress && !landForm.address" class="hint" style="margin-top: 4px">
              历史地址：{{ legacyAddress }}（后端未保存行政区划编码，重新选择将覆盖原地址）
            </div>
          </div>
        </el-form-item>
        <el-form-item label="地块面积" required>
          <el-input-number v-model="landForm.landArea" :min="0.01" :precision="2" :step="0.5" style="width: 160px" />
          <span class="hint" style="margin-left: 8px">亩，必须大于 0</span>
        </el-form-item>
        <el-form-item label="边界 WKT" required><el-input v-model="landForm.boundary" type="textarea" :rows="3" placeholder="POLYGON((lng lat, lng lat, ...))" /></el-form-item>
        <el-form-item label="中心点 WKT" required><el-input v-model="landForm.centerPoint" placeholder="POINT(lng lat)" /></el-form-item>
        <el-form-item label="测量方法" required><el-input v-model="landForm.measurementMethod" placeholder="如：无人机测绘 / RTK 打点" /></el-form-item>
        <el-form-item label="所属者" required><el-input v-model="landForm.ownerName" placeholder="权属人姓名" /></el-form-item>
        <el-form-item label="所属者电话" required><el-input v-model="landForm.ownerPhone" maxlength="20" placeholder="联系电话" /></el-form-item>
        <el-form-item label="地块影像" required>
          <input ref="formFileInput" type="file" accept="image/*" style="display: none" @change="onPickFormFile" />
          <el-button :icon="Picture" @click="formFileInput?.click()">选择图片</el-button>
          <span class="hint" style="margin-left: 8px">{{ formFileName || '后端 file 参数必填，不可省略' }}</span>
        </el-form-item>
      </el-form>
      <div class="hint-line">
        <el-icon :size="13"><InfoFilled /></el-icon>
        <span>校验规则与后端 LandPlotVO 一致；后端新增/修改均要求 multipart 的 landPlot(JSON) 与 file 两个参数。</span>
      </div>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="submitLandForm">{{ formMode === 'create' ? '确认新增' : '保存修改' }}</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="agentVisible" :size="520" :with-header="false">
      <AgentSidePanel agent-id="MA-05" title="地块 AI 助手" desc="基于地块主数据回答，不修改正式数据" :height="660" />
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CopyDocument, InfoFilled, MagicStick, Picture, Plus, Upload } from '@element-plus/icons-vue'
import AddressCascade from '@/components/AddressCascade.vue'
import {
  getLandLedgerPage,
  getLandLedgerSummary,
  listLandsForMap,
  getLand,
  getPlotWorkOrders,
  importLands,
  createLand,
  updateLand,
  removeLand,
  getLandMergeSources,
  checkLandBoundary,
  listLandGroups,
  listLandGroupAssignments
} from '@/services/api'
// S14.53C-6D：三角色数据范围收敛
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'

import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'
import LandSplitDialog from './LandSplitDialog.vue'
import LandMergeDialog from './LandMergeDialog.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const lands = ref([])
const loading = ref(false)
const loadError = ref('')
// 地图与台账解耦：地图使用 Dashboard 同源的首屏 200 条数据，台账始终只保留当前页 8 条
const mapLands = ref([])
const mapLoading = ref(false)
const mapError = ref('')
let mapRequest = 0
const summaryError = ref('')
const summary = ref(null)
const landPageTotal = ref(0)
const keyword = ref('')
const district = ref('')
const page = ref(1)
const pageSize = 8
let pageRequest = 0
let summaryRequest = 0
let filterTimer
const selectedLandId = ref('')

/* ---------- S14.53C-6D：三角色数据范围收敛 ----------
 * 后端源码核实（本轮只读审计）：
 *  - 地块列表/台账/地图（/landPlot、/landPlot/ledger*）：team_leader 按 deptId 片区过滤 ✓，
 *    finance 被并入全量分支（BE-13，后端待修复）→ finance 前端 fail-closed 零请求。
 *  - 农机与有效轨迹（作业记录数据源）无片区数据范围 → 仅管理员加载。
 *  - 边界检查 /landPlot/boundary/check：后端 access.canRead 归属校验（403）✓，对 TL 可用。
 *  - 分组统计 /landPlot/groups：按 create_by 本人 ✓。
 * 未识别角色与 finance 同口径拒绝（fail-closed）。
 */
const adminUser = computed(() => isAdminUser())
const tlUser = computed(() => isTeamLeader())
// blocked：完全拒绝加载与展示（finance + 未识别角色）
const blocked = computed(() => !adminUser.value && !tlUser.value)

// 地块拆分/合并（develop 新增功能）
const selectedRows = ref([])
const splitTarget = ref(null)
const mergeTargets = ref(null)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
const detailTab = ref('base')
const mergeHistory = ref([])
const mergeHistoryLoading = ref(false)
const mergeHistoryError = ref('')
let mergeHistoryRequest = 0
const landOrders = ref([])
const landOrdersTotal = ref(0)
const landOrdersPage = ref(1)
const landOrdersPageSize = 20
const landOrdersLoading = ref(false)
const landOrdersError = ref('')
let detailRequest = 0
let landOrdersRequest = 0

const importVisible = ref(false)
const importing = ref(false)
const fileName = ref('')
const fileInput = ref(null)
const pickedFile = ref(null)
const importPreview = ref(null)
const agentVisible = ref(false)

/* ---------- 地块分组与边界检查（S14.3A，只读） ----------
 * GET /landPlot/groups            分组统计（按 create_by 统计本人地块）
 * GET /landPlot/groups/assignments 地块的行政村/片区归属
 * GET /landPlot/boundary/check     点位定位判断（INSIDE/BOUNDARY/OUTSIDE/EXCLUDED/UNAVAILABLE）
 * 以上均失败即抛错展示真实原因，不做兜底假数据。
 */
const groupType = ref('VILLAGE')
const groupsAnchor = ref(null)
let groupsObserver
let groupsRequest = 0
const groups = ref([])
const groupsLoading = ref(true)
const groupsError = ref('')
const groupsAvailable = ref(true)
const detailGroupText = ref('—')
const groupTypeLabel = computed(() => (groupType.value === 'REGION' ? '片区' : '行政村'))
// S14.54B：字典行（有编号）与“未分组”合成行（groupCode 为 null）分开判断。
// 字典为空只代表尚未建立分组，不是接口故障；未分组行仍来自后端真实统计，需继续展示。
const dictGroups = computed(() => groups.value.filter((g) => !!g.groupCode))
// 后端固定返回一行 groupCode=null 的“未分组”合成行；仅供概览展示，数值原样使用
const ungroupedRow = computed(() => groups.value.find((g) => !g.groupCode) || null)

const boundaryVisible = ref(false)
const boundaryLoading = ref(false)
const boundaryError = ref('')
const boundaryResult = ref(null)
const boundaryForm = reactive({ plotId: '', landName: '', longitude: '', latitude: '' })

async function loadGroups() {
  if (blocked.value) return // S14.53C-6D：finance/未识别角色零请求
  groupsObserver?.disconnect()
  const request = ++groupsRequest
  groupsLoading.value = true
  groupsError.value = ''
  try {
    const res = await listLandGroups(groupType.value)
    if (request !== groupsRequest) return
    groupsAvailable.value = res.available
    groups.value = res.groups
  } catch (e) {
    if (request !== groupsRequest) return
    groups.value = []
    groupsAvailable.value = false
    groupsError.value = e?.message || '未知错误'
  } finally {
    if (request === groupsRequest) groupsLoading.value = false
  }
}

function openBoundary(row) {
  if (!row) return
  boundaryError.value = ''
  boundaryResult.value = null
  boundaryForm.plotId = row.id
  boundaryForm.landName = row.name
  // 预填地块中心点（仅使用后端返回的真实坐标，0/NaN 不预填）
  const center = Array.isArray(row.centerLngLat) ? row.centerLngLat : []
  boundaryForm.longitude = Number.isFinite(center[0]) && center[0] !== 0 ? String(center[0]) : ''
  boundaryForm.latitude = Number.isFinite(center[1]) && center[1] !== 0 ? String(center[1]) : ''
  boundaryVisible.value = true
}

async function submitBoundary() {
  if (boundaryLoading.value) return
  boundaryLoading.value = true
  boundaryError.value = ''
  boundaryResult.value = null
  try {
    boundaryResult.value = await checkLandBoundary(boundaryForm.plotId, boundaryForm.longitude, boundaryForm.latitude)
  } catch (e) {
    boundaryError.value = e?.message || '未知错误'
  } finally {
    boundaryLoading.value = false
  }
}

/* ---------- 新增 / 编辑 / 删除（S13.4）----------
 * 契约：POST/PUT /landPlot 均为 multipart：landPlot(JSON 字符串) + file(必填)
 * 字段来自 LandPlotVO：landName/landType/address/boundary/landArea/centerPoint/measurementMethod/ownerName/ownerPhone
 * 详情接口 GET /landPlot/{id} 返回 LandPlot 实体；实体 @JsonInclude(NON_NULL)，所属者等字段为空时不会出现在响应中，
 * 有值时原样回填，无值时需用户重新填写。
 */
const formVisible = ref(false)
const formMode = ref('create')
const formSaving = ref(false)
const formError = ref('')
const formFileInput = ref(null)
const formFile = ref(null)
const formFileName = ref('')
const editingId = ref('')
const addressCascadeRef = ref(null)
// 后端 LandPlotVO 只保存 address 文本，不含行政区划编码；旧地址无法反解，编辑时原样保留
const legacyAddress = ref('')
const landForm = reactive({
  landName: '', landType: '', address: '', landArea: null,
  boundary: '', centerPoint: '', measurementMethod: '', ownerName: '', ownerPhone: ''
})

function resetLandForm() {
  Object.assign(landForm, {
    landName: '', landType: '', address: '', landArea: null,
    boundary: '', centerPoint: '', measurementMethod: '', ownerName: '', ownerPhone: ''
  })
  formFile.value = null
  formFileName.value = ''
  formError.value = ''
  editingId.value = ''
  legacyAddress.value = ''
  addressCascadeRef.value?.reset()
}
function openCreate() {
  formMode.value = 'create'
  resetLandForm()
  formVisible.value = true
}
async function openEdit(row) {
  formMode.value = 'edit'
  resetLandForm()
  editingId.value = row.id
  formVisible.value = true
  try {
    const d = await getLand(row.id)
    const raw = d?.raw || {}
    Object.assign(landForm, {
      landName: raw.landName || d?.name || '',
      landType: raw.landType || d?.landType || '',
      address: '',
      landArea: d?.area ?? null,
      // 后端详情返回 WKT 原文，编辑时原样回填，避免重新构造几何
      boundary: d?.boundaryWkt || '',
      centerPoint: raw.centerPoint || '',
      measurementMethod: raw.measurementMethod || '',
      // 详情接口有值时回填所属者与电话；为空时字段不会返回，由用户重新填写
      ownerName: raw.ownerName || '',
      ownerPhone: raw.ownerPhone || ''
    })
    // 旧地址仅存文本、无编码，无法可靠反解为省/市/区县，此处保留原文供提交时回退
    legacyAddress.value = raw.address || ''
  } catch (error) {
    formError.value = '地块详情加载失败：' + (error?.payload?.msg || error?.message || '未知错误')
  }
}
function onPickFormFile(e) {
  const file = e?.target?.files?.[0] || null
  formFile.value = file
  formFileName.value = file ? file.name : ''
}
function validateLandForm() {
  if (!landForm.landName.trim()) return '请填写地块名称'
  if (!landForm.landType.trim()) return '请填写地块类型'
  const cascadeAddress = landForm.address.trim()
  if (!cascadeAddress && !legacyAddress.value.trim()) return '请选择地块地址（至少选择省 / 市 / 区县）'
  if (cascadeAddress && (addressCascadeRef.value?.getDepth?.() || 0) < 3) return '地块地址至少需选择到区县一级'
  if (!landForm.landArea || Number(landForm.landArea) <= 0) return '地块面积必须大于 0'
  if (!/^POLYGON\s*\(\(/i.test(landForm.boundary.trim())) return '边界需为 WKT POLYGON 格式，例如 POLYGON((lng lat, ...))'
  if (!/^POINT\s*\(/i.test(landForm.centerPoint.trim())) return '中心点需为 WKT POINT 格式，例如 POINT(lng lat)'
  if (!landForm.measurementMethod.trim()) return '请填写测量方法'
  if (!landForm.ownerName.trim()) return '请填写所属者'
  if (!landForm.ownerPhone.trim()) return '请填写所属者联系电话'
  if (!formFile.value) return '后端 landPlot 新增/修改接口的 file 参数为必填，请选择地块影像'
  return ''
}
async function submitLandForm() {
  if (formSaving.value) return
  const err = validateLandForm()
  if (err) { formError.value = err; return }
  formSaving.value = true
  formError.value = ''
  const payload = {
    landName: landForm.landName.trim(),
    landType: landForm.landType.trim(),
    address: landForm.address.trim() || legacyAddress.value.trim(),
    landArea: Number(landForm.landArea),
    boundary: landForm.boundary.trim(),
    centerPoint: landForm.centerPoint.trim(),
    measurementMethod: landForm.measurementMethod.trim(),
    ownerName: landForm.ownerName.trim(),
    ownerPhone: landForm.ownerPhone.trim()
  }
  // 后端 VO.id 为 Long，雪花 ID 以字符串提交，避免 JS Number 精度丢失
  if (formMode.value === 'edit') payload.id = editingId.value
  try {
    const msg = formMode.value === 'create'
      ? await createLand(payload, formFile.value)
      : await updateLand(payload, formFile.value)
    ElMessage.success(msg || (formMode.value === 'create' ? '地块已新增' : '地块已更新'))
    formVisible.value = false
    await loadLands()
  } catch (error) {
    const m = error?.payload?.msg || error?.message || '未知错误'
    const perm = formMode.value === 'create' ? 'field:square:save' : 'field:square:update'
    formError.value = /403|无权限|Forbidden|权限/i.test(m) ? `无权限（${perm}）：${m}` : m
  } finally {
    formSaving.value = false
  }
}
async function removeLandRow(row) {
  try {
    await ElMessageBox.confirm(
      `确认删除地块「${row.name}」？后端执行逻辑删除（isDeleted=1），地块从列表与地图移除；后端提供恢复接口，但本页暂未开放恢复入口。`,
      '删除地块',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const msg = await removeLand(row.id)
    ElMessage.success(msg || '地块已删除')
    await loadLands()
  } catch (error) {
    const m = error?.payload?.msg || error?.message || '未知错误'
    ElMessage.error(/403|无权限|Forbidden|权限/i.test(m) ? `无权限（field:square:delete）：${m}` : `删除失败：${m}`)
  }
}

/* 列表分组列：仅对当前页地块（pageSize=8，远小于后端 1000 上限）批量查真实归属。
 * GET /landPlot/groups/assignments 只返回已归组记录，未返回即“未分组”；失败显示“—”并提示，不推测。
 * S14.54B：该接口不按 group_type 过滤，同一地块可能同时返回行政村与片区两条记录；
 * 因此按 groupType 分别落两张 Map，禁止再用单张 Map.set 让后到的一条随机覆盖前一条。 */
const villageNameById = ref(new Map())
const regionNameById = ref(new Map())
const groupMapLoading = ref(false)
const groupMapError = ref('')

async function loadPageGroupNames(rows) {
  const ids = (rows || []).map((r) => r.id).filter(Boolean)
  if (!ids.length) {
    villageNameById.value = new Map()
    regionNameById.value = new Map()
    groupMapError.value = ''
    return
  }
  if (ids.length > 1000) {
    villageNameById.value = new Map()
    regionNameById.value = new Map()
    groupMapError.value = '当前页地块数超过 1000，无法查询分组'
    return
  }
  groupMapLoading.value = true
  groupMapError.value = ''
  try {
    const list = await listLandGroupAssignments(ids)
    const villageMap = new Map()
    const regionMap = new Map()
    for (const item of list) {
      const id = String(item.plotId)
      if (item.groupType === 'VILLAGE') villageMap.set(id, item.groupName || '')
      else if (item.groupType === 'REGION') regionMap.set(id, item.groupName || '')
    }
    villageNameById.value = villageMap
    regionNameById.value = regionMap
  } catch (e) {
    villageNameById.value = new Map()
    regionNameById.value = new Map()
    groupMapError.value = e?.message || '未知错误'
  } finally {
    groupMapLoading.value = false
  }
}

watch(lands, (rows) => { loadPageGroupNames(rows) }, { immediate: true })

function villageGroupLabel(row) {
  if (groupMapLoading.value) return '…'
  if (groupMapError.value) return '—'
  return villageNameById.value.get(String(row.id)) || '未分组'
}

function regionGroupLabel(row) {
  if (groupMapLoading.value) return '…'
  if (groupMapError.value) return '—'
  return regionNameById.value.get(String(row.id)) || '未分组'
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

async function loadMapLands() {
  if (blocked.value) return // S14.53C-6D：finance/未识别角色零请求
  const request = ++mapRequest
  mapLoading.value = true
  mapError.value = ''
  try {
    const rows = await listLandsForMap()
    if (request !== mapRequest) return
    // 上限由 listLandsForMap 复用 Dashboard 的 200 条配置，此处不再重复维护常量
    mapLands.value = rows.filter(hasRenderableBoundary)
  } catch (e) {
    if (request !== mapRequest) return
    mapLands.value = []
    mapError.value = `地块地图加载失败：${e?.message || '未知错误'}`
  } finally {
    if (request === mapRequest) mapLoading.value = false
  }
}

async function loadLandPage() {
  if (blocked.value) return // S14.53C-6D：finance/未识别角色零请求
  const request = ++pageRequest
  loading.value = true
  loadError.value = ''
  try {
    const { rows, total } = await getLandLedgerPage({
      pageNum: page.value,
      pageSize,
      keyword: keyword.value.trim(),
      district: district.value
    })
    if (request !== pageRequest) return
    const lastPage = Math.max(1, Math.ceil(total / pageSize))
    if (page.value > lastPage) {
      page.value = lastPage
      return
    }
    lands.value = rows
    landPageTotal.value = total
  } catch (e) {
    if (request !== pageRequest) return
    lands.value = []
    landPageTotal.value = 0
    loadError.value = `地块列表加载失败：${e.message}`
  } finally {
    if (request === pageRequest) loading.value = false
  }
}

async function loadLandSummary() {
  if (blocked.value) return // S14.53C-6D：finance/未识别角色零请求
  const request = ++summaryRequest
  summaryError.value = ''
  try {
    const result = await getLandLedgerSummary()
    if (request === summaryRequest) summary.value = result
  } catch (e) {
    if (request !== summaryRequest) return
    summary.value = null
    summaryError.value = `地块统计加载失败：${e.message}`
  }
}

function loadLands() {
  // 地图独立发起，不阻塞台账与统计；写操作后调用本函数即可同时刷新三块数据
  loadMapLands()
  return Promise.all([loadLandPage(), loadLandSummary()])
}

onMounted(() => {
  if (blocked.value) return // S14.53C-6D：finance/未识别角色不发起任何地块请求
  loadLands()
  if (typeof IntersectionObserver === 'undefined' || !groupsAnchor.value) {
    loadGroups()
    return
  }
  groupsObserver = new IntersectionObserver(entries => {
    if (entries.some(entry => entry.isIntersecting)) loadGroups()
  }, { rootMargin: '200px' })
  groupsObserver.observe(groupsAnchor.value)
})

watch([keyword, district], () => {
  clearTimeout(filterTimer)
  pageRequest++
  loading.value = true
  filterTimer = setTimeout(() => {
    filterTimer = undefined
    if (page.value === 1) loadLandPage()
    else page.value = 1
  }, 250)
}, { flush: 'sync' })

watch(page, () => {
  if (!filterTimer) loadLandPage()
})

onBeforeUnmount(() => {
  clearTimeout(filterTimer)
  pageRequest++
  summaryRequest++
  groupsObserver?.disconnect()
  groupsRequest++
  detailRequest++
  landOrdersRequest++
  mergeHistoryRequest++
  mapRequest++
})

function onMapSelect(land) {
  selectedLandId.value = land.id
}
function onRowClick(row) {
  openDetail(row)
}

async function openDetail(row) {
  if (!row) return
  const request = ++detailRequest
  landOrdersRequest++
  mergeHistoryRequest++
  mergeHistory.value = []
  mergeHistoryLoading.value = false
  mergeHistoryError.value = ''
  selectedLandId.value = row.id
  detailTab.value = 'base'
  detail.value = row
  detailVisible.value = true
  detailLoading.value = true
  detailGroupText.value = '加载中…'
  landOrders.value = []
  landOrdersTotal.value = 0
  landOrdersPage.value = 1
  landOrdersLoading.value = false
  landOrdersError.value = ''
  loadDetailGroup(row.id, request)
  try {
    const loaded = await getLand(row.id)
    if (request !== detailRequest) return
    detail.value = {
      ...loaded,
      code: row.code || loaded.code,
      village: row.village || loaded.village,
      crop: row.demo ? row.crop : loaded.crop,
      grade: row.grade || loaded.grade,
      price: row.price ?? loaded.price,
      status: row.status || loaded.status,
      demo: row.demo
    }
  } catch (e) {
    // fail-closed：详情主请求失败即清空，不展示半份数据（保留 HEAD 语义）
    if (request === detailRequest) {
      detail.value = null
      landOrders.value = []
      ElMessage.error(`地块详情加载失败：${e.message}`)
    }
  } finally {
    if (request === detailRequest) detailLoading.value = false
  }
}

async function loadDetailGroup(id, request) {
  try {
    const [assignment] = await listLandGroupAssignments([id])
    if (request !== detailRequest) return
    detailGroupText.value = assignment ? `${assignment.groupName}（${assignment.groupCode}）` : '未归组'
  } catch (e) {
    if (request === detailRequest) detailGroupText.value = '分组加载失败'
  }
}

async function loadLandOrders() {
  const id = detail.value?.id
  if (!id || !detailVisible.value || detailTab.value !== 'orders') return
  const request = ++landOrdersRequest
  landOrdersLoading.value = true
  landOrdersError.value = ''
  try {
    const { rows, total } = await getPlotWorkOrders(id, landOrdersPage.value, landOrdersPageSize)
    if (request !== landOrdersRequest) return
    landOrders.value = rows
    landOrdersTotal.value = total
  } catch (e) {
    if (request !== landOrdersRequest) return
    landOrders.value = []
    landOrdersError.value = `作业记录加载失败：${e.message}`
  } finally {
    if (request === landOrdersRequest) landOrdersLoading.value = false
  }
}

async function loadMergeHistory() {
  if (!detailVisible.value || detailTab.value !== 'history') return
  if (!detail.value?.id) return
  const request = ++mergeHistoryRequest
  mergeHistoryLoading.value = true
  mergeHistoryError.value = ''
  try {
    const sources = await getLandMergeSources(detail.value.id)
    if (request === mergeHistoryRequest) mergeHistory.value = sources
  } catch (failure) {
    if (request === mergeHistoryRequest) mergeHistoryError.value = failure.message || '合并来源加载失败'
  } finally {
    if (request === mergeHistoryRequest) mergeHistoryLoading.value = false
  }
}
watch(detailTab, loadMergeHistory)
watch([detailTab, landOrdersPage], loadLandOrders)
watch(detailVisible, visible => {
  if (!visible) {
    detailRequest++
    landOrdersRequest++
    mergeHistoryRequest++
  }
}, { flush: 'sync' })

async function copyCode() {
  if (!detail.value) return
  try {
    if (!navigator.clipboard) throw new Error('clipboard unavailable')
    await navigator.clipboard.writeText(detail.value.code)
    ElMessage.success(`已复制一地一码 ${detail.value.code}`)
  } catch (e) {
    ElMessage.warning('复制失败，请手动选择编码')
  }
}

function batchSplit() {
  if (selectedRows.value.length === 1) splitTarget.value = selectedRows.value[0]
}

async function onSplitSaved(result) {
  splitTarget.value = null
  detailVisible.value = false
  ElMessage.success(`已保存 2 个子地块 · ${result.children.map(child => child.code).join('、')}`)
  selectedRows.value = []
  await loadLands()
}

function batchMerge() {
  if (selectedRows.value.length === 2) mergeTargets.value = [...selectedRows.value]
}

async function onMergeSaved(result) {
  mergeTargets.value = null
  detailVisible.value = false
  ElMessage.success(`已保存合并地块 · ${result.code}`)
  selectedRows.value = []
  await loadLands()
}

function splitCurrent() {
  if (detail.value) splitTarget.value = detail.value
}

function mergeCurrent() {
  if (!detail.value) return
  const others = selectedRows.value.filter((r) => r.id !== detail.value.id)
  if (others.length !== 1) {
    ElMessage.warning('请在列表中勾选另一块相邻地块')
    return
  }
  mergeTargets.value = [detail.value, others[0]]
}

async function adjustBoundary() {
  // 后端 LandPlotController 没有“单地块边界微调”接口：
  // 导入接口只接受完整矢量文件（整文件预检/导入），不能用于就地微调，因此这里明确提示而不伪造成功。
  ElMessage.warning('边界微调：后端暂未提供该接口（现有导入接口仅支持整份矢量文件导入）')
}

function pickFile() {
  if (fileInput.value) fileInput.value.value = ''
  fileInput.value?.click()
}
function onFilePicked(e) {
  const file = e.target.files?.[0] || null
  pickedFile.value = file
  fileName.value = file ? `${file.name} · ${(file.size / 1024 / 1024).toFixed(2)} MB` : ''
  importPreview.value = null
}
// 后端 GeoJsonImportResult.Item.status 取值：READY（待导入）/ INVALID（无效）/ IMPORTED（已导入）
function importStatusText(status) {
  if (status === 'INVALID') return '无效'
  if (status === 'IMPORTED') return '已导入'
  if (status === 'READY') return '待导入'
  return status || '—'
}
async function confirmImport() {
  // 防重复点击：按钮 loading 期间直接忽略再次触发
  if (importing.value) return
  if (!pickedFile.value) return ElMessage.warning('请选择要导入的文件')
  importing.value = true
  try {
    // 第一步：dryRun=true 仅预检，不写库（扩展名与 10MB 限制在 importLands 内再次校验）
    const pre = await importLands(pickedFile.value, { dryRun: true })
    importPreview.value = pre.result
    if (pre.result?.invalidCount > 0) {
      ElMessage.warning(`预检发现 ${pre.result.invalidCount} 条无效地块，本次未写入任何地块`)
      return
    }
    // 第二步：预检通过后才真实导入，使用同一文件对象并再次走 importLands 校验
    const res = await importLands(pickedFile.value, { dryRun: false })
    importPreview.value = res.result
    ElMessage.success(`${res.message}：成功 ${res.result?.importedCount ?? 0} 块`)
    importVisible.value = false
    pickedFile.value = null
    fileName.value = ''
    await loadLands()
  } catch (err) {
    importPreview.value = err.result || importPreview.value
    const invalid = err.result?.invalidCount || 0
    if (invalid > 0) {
      ElMessage.warning(`预检发现 ${invalid} 条无效地块，本次未写入任何地块`)
    } else {
      ElMessage.error(err.message || '地块导入失败')
    }
  } finally {
    importing.value = false
  }
}
</script>

<style scoped>
.land-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.55fr);
  gap: 14px;
  align-items: start;
}
.state-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
  margin: 8px 0;
}
.code-cell {
  font-family: var(--font-mono);
  font-size: 10.5px;
  color: var(--text-2);
}
.ledger-number {
  white-space: nowrap;
}
.name-cell {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-1);
}
.sub-cell {
  font-size: 10px;
  color: var(--text-3);
}
:deep(.el-table .cell) {
  padding: 0 5px;
}
:deep(.el-table .el-button.is-link) {
  font-size: 11.5px;
  padding: 0;
}
.copy-btn {
  margin-left: auto;
  flex: none;
}
.upload-zone {
  border: 1px dashed var(--border-strong);
  border-radius: 12px;
  background: var(--surface-2);
  padding: 24px 18px;
  text-align: center;
  color: var(--brand-600);
}
.upload-title {
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--text-1);
  font-weight: 550;
}
.detail-photo {
  position: relative;
}
.photo-fallback {
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  background: var(--surface-2);
  color: var(--text-3);
  font-size: 12px;
}
.photo-caption {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--text-3);
}
/* 导入预检结果（仅展示后端返回的逐条校验状态） */
.import-items {
  margin-top: 8px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--surface-2);
  max-height: 150px;
  overflow-y: auto;
}
.import-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 3px 0;
  font-size: 11px;
  color: var(--text-2);
}
.imp-ok {
  color: var(--brand-600);
  font-size: 10px;
}
.imp-err {
  color: var(--danger-600, #c0392b);
  font-size: 10px;
}
</style>
