<template>
  <div class="page">
    <PageHeader
      title="地块管理"
      desc="地块信息与边界管理"
    >
      <template #actions>
        <!-- S14.53C-6D：写操作后端依赖 field:square:*（sys_menu 未落地，非管理员必 403），按钮仅管理员可见 -->
        <el-button v-if="adminUser" type="primary" :icon="Upload" @click="importVisible = true">Excel 导入（推荐）</el-button>
        <el-button v-if="adminUser" :icon="Plus" @click="openCreate">精确新增（高级）</el-button>
        <el-button v-if="adminUser" :icon="OfficeBuilding" @click="openRegionManager">片区管理</el-button>
        <!-- 地块 AI 助手：finance/未识别角色整页不加载地块数据，入口一并关闭 -->
        <el-button v-if="!blocked" :icon="MagicStick" @click="agentVisible = true">地块 AI 助手</el-button>
      </template>
    </PageHeader>

    <!-- S14.53C-6D：finance/未识别角色 fail-closed，零请求；地块数据非财务职责 -->
    <el-alert v-if="blocked" type="info" :closable="false" show-icon class="mt-3"
      title="地块管理暂不可用"
      description="地块档案属于生产业务数据，不属于财务职责范围，当前角色不加载、不展示地块数据。" />

    <el-alert v-if="loadError || summaryError" type="error" :closable="false" show-icon class="mt-3" :title="loadError || summaryError">
      <template #default><el-button size="small" type="primary" @click="loadLands">重试</el-button></template>
    </el-alert>

    <div v-if="!blocked" class="grid cols-3">
      <StatCard label="地块总数" :value="overview?.total ?? '—'" unit="块" icon="MapLocation" :foot="hasFilter ? '当前筛选结果' : '当前账号可见地块'" />
      <StatCard label="总面积" :value="overview ? overview.area.toFixed(2) : '—'" unit="亩" icon="DataLine" :foot="hasFilter ? '当前筛选结果' : '当前账号可见地块'" />
      <StatCard label="一地一码覆盖率"
        :value="overview?.total ? (overview.codedCount / overview.total * 100).toFixed(2) : '—'"
        unit="%" icon="CircleCheck" :foot="hasFilter ? '当前筛选结果' : '当前账号可见地块'" />
    </div>

    <div v-if="!blocked" class="filter-bar mt-3">
      <el-input v-model="keyword" placeholder="搜索名称 / 编码 / 地址 / 片区" clearable style="width: 250px" />
      <el-select v-model="district" placeholder="片区" clearable style="width: 158px">
        <el-option label="全部片区" value="" />
        <el-option v-for="d in overview?.districts ?? []" :key="d.name" :label="`${d.name}（${d.plotCount}块 / ${d.area.toFixed(2)}亩）`" :value="d.name" />
      </el-select>
      <div class="grow" />
      <span v-if="hasFilter" class="filter-hint" data-testid="ledger-filter-result">
        筛选结果：{{ overview?.total ?? 0 }} 块 · {{ (overview?.area ?? 0).toFixed(2) }} 亩
      </span>
      <span class="filter-hint">已选 {{ selectedRows.length }} 块</span>
      <el-button :disabled="selectedRows.length !== 1" @click="batchSplit">拆分</el-button>
      <el-button :disabled="selectedRows.length !== 2" @click="batchMerge">合并</el-button>
      <el-button v-if="adminUser" :disabled="!selectedRows.length" @click="openAssignRegion">调整片区</el-button>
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

      <PanelCard v-loading="loading" title="地块台账"
        :sub="`共 ${landPageTotal} 块${hasFilter ? ` · 筛选合计 ${(overview?.area ?? 0).toFixed(2)} 亩` : ''}`" tight>
        <el-table
          :data="lands"
          size="small"
          row-key="id"
          highlight-current-row
          style="width: 100%"
          @row-click="onRowClick"
          @selection-change="onSelectionChange"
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
      <el-table-column label="片区" min-width="98">
        <template #default="{ row }"><span class="cell-main">{{ row.district || '未分片区' }}</span></template>
      </el-table-column>
          <el-table-column label="面积（亩）" width="77" align="right">
            <template #default="{ row }"><span class="num ledger-number">{{ row.area === null ? '—' : row.area.toFixed(3) }}</span></template>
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
    <LandBoundaryDialog v-if="boundaryTarget" :land="boundaryTarget" :version="boundaryVersion" @close="boundaryTarget = null" @saved="onBoundarySaved" />
    <LandWorkDefaultsDialog v-if="defaultsTarget" :land="defaultsTarget" @close="defaultsTarget = null" @saved="onDefaultsSaved" />

    <el-drawer v-model="detailVisible" title="地块详情" :size="640" destroy-on-close>
      <div v-if="detail">
        <div class="detail-head">
          <div style="min-width: 0">
            <div class="detail-title">{{ detail.name }}</div>
      <div class="detail-sub mono">{{ detail.code || '未返回编码' }} · {{ detail.address || '地址未填写' }} · {{ detail.district || '未分片区' }} · 当前版本 {{ detail.version || '—' }}</div>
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
      <div class="detail-field"><div class="detail-label">片区</div><div class="detail-value">{{ detail.district || '未分片区' }}</div></div>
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
              <div class="mini-metric"><div class="v num">{{ detail.version || '—' }}</div><div class="l">当前版本</div></div>
            </div>
          </el-tab-pane>
          <el-tab-pane v-if="adminUser" label="历史版本" name="history">
            <div v-if="boundaryHistoryLoading && !boundaryHistory.length" class="empty" role="status">边界版本加载中…</div>
            <el-alert v-if="boundaryHistoryError" :title="boundaryHistoryError" type="error" :closable="false" />
            <el-table v-if="boundaryHistory.length" :data="boundaryHistory" size="small">
              <el-table-column prop="id" label="边界版本" min-width="86" />
              <el-table-column prop="areaMu" label="面积（亩）" min-width="90" />
              <el-table-column prop="changedBy" label="操作人" min-width="86" />
              <el-table-column prop="changedAt" label="变更时间" min-width="160" />
              <el-table-column label="操作" width="100">
                <template #default="{ row }">
                  <el-button link type="primary" @click="adjustBoundary(row)">查看对比</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button v-if="hasMoreBoundaryVersions" text size="small" :loading="boundaryHistoryLoading" @click="loadBoundaryVersions(true)">加载更多</el-button>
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
              <el-timeline-item v-for="h in detail.history" :key="h.version" :timestamp="h.at" placement="top">
                <div class="strong" style="font-size: 12.5px">{{ h.version }} · {{ h.user }}</div>
                <div class="hint" style="font-size: 11.5px">{{ h.note }}</div>
              </el-timeline-item>
            </el-timeline>
            <div v-if="!boundaryHistoryLoading && !boundaryHistoryError && !boundaryHistory.length && !mergeHistoryLoading && !mergeHistoryError && !mergeHistory.length && !detail.history.length" class="empty">
              暂无历史记录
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
      <template #footer>
        <el-button @click="defaultsTarget = detail">作业配置</el-button>
        <el-button @click="adjustBoundary()">边界微调</el-button>
        <el-button @click="splitCurrent">拆分地块</el-button>
        <el-button type="primary" @click="mergeCurrent">合并地块</el-button>
      </template>
    </el-drawer>

    <el-dialog v-model="importVisible" title="导入地块" width="520px">
      <div class="upload-zone">
        <el-icon :size="26"><UploadFilled /></el-icon>
        <div class="upload-title">{{ fileName || '支持 Excel(.xlsx/.xls) 批量导入（推荐）' }}</div>
        <div class="hint" style="font-size: 11px">单文件不超过 10MB；示例已预填「河北师范大学」演示地块，可直接导入；规则/不规则写法见「更多示例」；确认后先预检（dryRun），预检通过才写入地块</div>
        <input ref="fileInput" type="file" accept=".xlsx,.xls,.zip,.json,.geojson" hidden @change="onFilePicked" />
        <el-button size="small" class="mt-2" @click="pickFile">选择文件</el-button>
      </div>
      <div class="import-sample">
        <el-icon :size="13"><Download /></el-icon>
        <span class="hint">没有现成文件？下载示例：</span>
        <a class="primary" :href="sampleExcelUrl" download="地块导入示例.xlsx">Excel 示例（河北师范大学）</a>
        <span class="sample-sep">|</span>
        <span class="hint">进阶：</span>
        <a :href="sampleGeoJsonUrl" download="地块导入示例.geojson">GeoJSON</a>
        <span class="sample-sep">/</span>
        <a :href="sampleShapefileUrl" download="地块导入示例-Shapefile.zip">Shapefile ZIP</a>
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

    <!-- 精确新增/编辑地块：普通新增请优先用 Excel 导入；本表单面向 WKT 边界/影像/权属等专业信息 -->
    <el-dialog v-model="formVisible" :title="formMode === 'create' ? '精确新增地块（高级）' : '编辑地块'" width="620px" :close-on-click-modal="false">
      <el-alert v-if="formMode === 'create'" type="info" :closable="false" show-icon class="land-form-tip">
        <template #title>普通新增/批量录入，推荐用 Excel 导入（更简单）</template>
        <template #default>
          一行一块地：填地块编号、名称、地址、中心点+面积即可；本表单用于精确边界 WKT、权属等专业数据。
          <el-button link type="primary" size="small" @click="switchToExcelImport">改用 Excel 导入 →</el-button>
        </template>
      </el-alert>
      <el-alert v-if="formError" type="error" :closable="false" show-icon :title="formError" style="margin-bottom: 10px" />
      <el-form label-width="92px">
        <el-form-item label="地块名称" required><el-input v-model="landForm.landName" maxlength="50" placeholder="如：示范田-13 规则矩形" /></el-form-item>
        <el-form-item label="地块类型" required><el-input v-model="landForm.landType" placeholder="后端取值示例：新增 / 插花地" /></el-form-item>
        <el-form-item label="所属片区" required>
          <div style="width: 100%">
            <el-select v-model="landForm.deptId" placeholder="请选择所属片区" style="width: 100%" :loading="regionLoading">
              <el-option v-for="r in regions" :key="r.deptId" :label="r.deptName" :value="r.deptId" />
            </el-select>
            <div class="hint" style="margin-top: 4px">片区由你直接选择，保存后即按该片区统计，并影响队长数据权限范围；也可在台账勾选后批量「调整片区」。</div>
          </div>
        </el-form-item>
        <el-form-item label="所属行政村" required>
          <div style="width: 100%">
            <div style="display: flex; gap: 8px; width: 100%">
              <el-select v-model="landForm.villageCode" placeholder="请选择所属行政村" style="flex: 1" :loading="villageLoading">
                <el-option v-for="v in villages" :key="v.code" :label="v.plotCount ? `${v.name}（${v.plotCount}块）` : v.name" :value="v.code" />
              </el-select>
              <el-button :loading="villageCreating" @click="promptAddVillage">新增行政村</el-button>
            </div>
            <div class="hint" style="margin-top: 4px">行政村用于台账按村筛选统计/管理归属（一个村可跨多个片区）；与下方地址的「省市区乡镇」分开维护，地址不再选到村；没有目标村时可点「新增行政村」。</div>
          </div>
        </el-form-item>
        <el-form-item label="地块地址" required>
          <div style="width: 100%">
            <AddressCascade ref="addressCascadeRef" v-model="landForm.address" />
            <div v-if="legacyAddress && !landForm.address" class="hint" style="margin-top: 4px">
              历史地址：{{ legacyAddress }}（后端未保存行政区划编码，重新选择将覆盖原地址）
            </div>
          </div>
        </el-form-item>
        <el-form-item label="地块面积" required>
          <div style="width: 100%">
            <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap">
              <el-input-number v-model="landForm.landArea" :min="0.01" :precision="2" :step="0.5" style="width: 160px" />
              <span class="hint">亩，必须大于 0</span>
              <el-button link type="primary" size="small" @click="calcAreaFromBoundary()">按边界算面积</el-button>
            </div>
            <div class="hint" style="margin-top: 4px">用「地图描边」或粘贴有效边界 WKT 后，会自动按边界计算并回填亩数；如你有实测面积，也可以手动修正。</div>
          </div>
        </el-form-item>
        <el-collapse v-model="advancedOpen" class="land-advanced">
          <el-collapse-item name="advanced">
            <template #title>
              <span class="adv-title">高级信息：边界 WKT / 中心点 / 测量方法 / 权属</span>
              <span class="adv-sub">（可点「地图描边」自动生成，不用手写 WKT）</span>
            </template>
            <el-form-item label="边界 WKT" required>
              <div style="width: 100%">
                <div class="wkt-row">
                  <el-input v-model="landForm.boundary" type="textarea" :rows="3" placeholder="POLYGON((lng lat, lng lat, ...))" style="flex: 1" @blur="calcAreaFromBoundary(true)" />
                  <el-button :icon="MapLocation" @click="openDrawBoundary">地图描边</el-button>
                </div>
                <div class="hint" style="margin-top: 4px; line-height: 1.6">
                  推荐点「地图描边」：在卫星图上沿田块边界依次点选，自动回填 WKT 与中心点；也可粘贴已有测绘 WKT。
                </div>
              </div>
            </el-form-item>
            <el-form-item label="中心点 WKT" required><el-input v-model="landForm.centerPoint" placeholder="POINT(lng lat)" /></el-form-item>
            <el-form-item label="测量方法" required><el-input v-model="landForm.measurementMethod" placeholder="默认：人工录入；可改为地图描边 / 无人机测绘 / RTK 打点" /></el-form-item>
            <el-form-item label="所属者" required><el-input v-model="landForm.ownerName" placeholder="权属人姓名" /></el-form-item>
            <el-form-item label="所属者电话" required><el-input v-model="landForm.ownerPhone" maxlength="20" placeholder="联系电话" /></el-form-item>
          </el-collapse-item>
        </el-collapse>
      </el-form>
      <div class="hint-line">
        <el-icon :size="13"><InfoFilled /></el-icon>
        <span>带 * 为必填；边界/中心点等高级信息在折叠区。日常/演示建议直接点「Excel 导入（推荐）」。</span>
      </div>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="submitLandForm">{{ formMode === 'create' ? '确认新增' : '保存修改' }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="drawVisible" title="地图描边生成边界" width="900px" append-to-body destroy-on-close :close-on-click-modal="false">
      <div class="draw-hint">
        <el-icon :size="14"><InfoFilled /></el-icon>
        <span>在卫星图上沿地块边界依次点击，双击结束，再点右侧「回填到表单」；边界 WKT、中心点和按边界计算的亩数会自动写入表单。</span>
      </div>
      <iframe :src="drawUrl" class="draw-frame" title="地图描边工具" />
    </el-dialog>

    <el-drawer v-model="agentVisible" :size="520" :with-header="false">
      <AgentSidePanel agent-id="MA-05" title="地块 AI 助手" desc="基于地块主数据回答，不修改正式数据" :height="660" />
    </el-drawer>

    <!-- 片区管理：统一为组织部门（田野通下二级部门），和地块/账号的片区数据权限同一口径 -->
    <el-drawer v-model="regionManagerVisible" title="片区管理" :size="860" destroy-on-close>
      <div class="region-toolbar">
        <el-alert type="info" :closable="false" show-icon
          title="片区统一为组织部门中的片区（田野通下的二级部门），与地块归属、账号所属片区及队长数据权限共用同一套数据。" />
        <el-button type="primary" :icon="Plus" @click="openRegionForm()">新增片区</el-button>
      </div>
      <el-table :data="regions" v-loading="regionLoading" size="small" style="width: 100%">
        <el-table-column prop="deptName" label="片区名称" min-width="130" />
        <el-table-column label="负责人" width="90">
          <template #default="{ row }">{{ row.leader || '—' }}</template>
        </el-table-column>
        <el-table-column label="联系电话" width="128">
          <template #default="{ row }"><span class="mono">{{ row.phone || '—' }}</span></template>
        </el-table-column>
        <el-table-column prop="orderNum" label="排序" width="62" />
        <el-table-column label="状态" width="70">
          <template #default="{ row }">
            <span class="tag" :class="row.status === '0' ? 'green' : 'gray'">{{ row.status === '0' ? '正常' : '停用' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="地块" width="78">
          <template #default="{ row }">{{ row.plotCount }} 块</template>
        </el-table-column>
        <el-table-column label="面积" width="96">
          <template #default="{ row }">{{ row.plotArea.toFixed(2) }} 亩</template>
        </el-table-column>
        <el-table-column label="账号" width="68">
          <template #default="{ row }">{{ row.userCount }} 个</template>
        </el-table-column>
        <el-table-column label="操作" width="118" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openRegionForm(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="removeRegionRow(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="hint-line" style="margin-top: 12px">
        <el-icon :size="13"><InfoFilled /></el-icon>
        <span>删除片区前，需先把该片区下的地块（在地块台账勾选后「调整片区」）和账号（在权限与审计中调整所属部门）转移到其他片区。</span>
      </div>
    </el-drawer>

    <el-dialog v-model="regionFormVisible" :title="regionForm.deptId ? '编辑片区' : '新增片区'" width="460px" destroy-on-close>
      <el-form :model="regionForm" label-width="88px">
        <el-form-item label="片区名称" required>
          <el-input v-model="regionForm.deptName" maxlength="30" show-word-limit placeholder="如：城东片区" />
        </el-form-item>
        <el-form-item label="负责人">
          <div style="width: 100%">
            <el-select v-model="regionForm.leader" filterable clearable placeholder="请选择队长角色账号" :loading="teamLeaderLoading" style="width: 100%" @change="onLeaderChange">
              <el-option v-for="l in leaderOptions" :key="l.userId" :label="l.legacy ? `${l.name}（历史填写，建议改选队长账号）` : `${l.name}（${l.phone || '未填手机号'}${l.deptName ? ' · ' + l.deptName : ''}）`" :value="l.name" />
            </el-select>
            <div class="hint" style="margin-top: 4px">只能从队长角色账号中选择；选中后联系电话自动带出，不需要手填。</div>
          </div>
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="regionForm.phone" maxlength="20" disabled placeholder="选择负责人后自动带出" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="regionForm.orderNum" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="regionForm.status">
            <el-radio value="0">正常</el-radio>
            <el-radio value="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="regionFormVisible = false">取消</el-button>
        <el-button type="primary" :loading="regionSaving" @click="submitRegionForm">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="assignVisible" title="调整所属片区" width="480px" destroy-on-close>
      <div class="assign-tip">
        已选 {{ selectedRows.length }} 块地块：{{ selectedRows.map((r) => r.name).join('、') }}
      </div>
      <el-form label-width="84px" style="margin-top: 14px">
        <el-form-item label="目标片区" required>
          <el-select v-model="assignDeptId" placeholder="请选择片区" style="width: 100%" :loading="regionLoading">
            <el-option v-for="r in regions" :key="r.deptId" :label="`${r.deptName}（当前 ${r.plotCount} 块）`" :value="r.deptId" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="assignVisible = false">取消</el-button>
        <el-button type="primary" :loading="assigning" @click="submitAssignRegion">确认调整</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CopyDocument, Download, InfoFilled, MagicStick, MapLocation, OfficeBuilding, Picture, Plus, Upload } from '@element-plus/icons-vue'
import AddressCascade from '@/components/AddressCascade.vue'
import {
  getLandLedgerPage,
  getLandLedgerOverview,
    listLandRegions,
    listLandTeamLeaders,
    createLandRegion,
  updateLandRegion,
  deleteLandRegion,
  assignLandRegion,
  listLandVillages,
  createLandVillage,
  listLandsForMap,
  getLand,
  getPlotWorkOrders,
  importLands,
  createLand,
  updateLand,
  removeLand,
  getLandMergeSources,
  getLandBoundaryVersions,
  checkLandBoundary
} from '@/services/api'
// S14.53C-6D：三角色数据范围收敛
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'
import { areaMuFromWkt } from '@/utils/plotArea'
import { useUserStore } from '@/stores/user'

import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import FarmMap from '@/components/FarmMap.vue'
import LandSplitDialog from './LandSplitDialog.vue'
import LandMergeDialog from './LandMergeDialog.vue'
import LandBoundaryDialog from './LandBoundaryDialog.vue'
import LandWorkDefaultsDialog from './LandWorkDefaultsDialog.vue'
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
const landPageTotal = ref(0)
const keyword = ref('')
const district = ref('')
const overview = ref(null)
const hasFilter = computed(() => !!(keyword.value.trim() || district.value))
const page = ref(1)
const pageSize = 8
let pageRequest = 0
let summaryRequest = 0
let filterTimer

/* ---------- 片区管理（统一到组织部门片区） ---------- */
const regionManagerVisible = ref(false)
const regions = ref([])
const regionLoading = ref(false)
const regionFormVisible = ref(false)
const regionSaving = ref(false)
const regionForm = reactive({ deptId: '', deptName: '', leader: '', phone: '', orderNum: 0, status: '0' })
const teamLeaders = ref([])
const teamLeaderLoading = ref(false)
const regionOriginal = ref({ leader: '', phone: '' })
const leaderOptions = computed(() => {
  const list = teamLeaders.value.map((u) => ({
    userId: u.userId || `leader-${u.name}-${u.phone}`,
    name: u.name,
    phone: u.phone,
    deptName: u.deptName,
    legacy: false
  }))
  // 兼容旧数据：仅当表单仍是打开时的历史负责人/电话（且不是队长账号）时，保留历史选项；
  // 避免改选队长账号的过渡瞬间把新选值误判成历史值。
  const isOriginalLegacy = Boolean(regionForm.leader)
    && regionOriginal.value.leader === regionForm.leader
    && regionOriginal.value.phone === regionForm.phone
  if (isOriginalLegacy && !list.some((l) => l.name === regionForm.leader && l.phone === regionForm.phone)) {
    list.unshift({
      userId: '__legacy_leader__',
      name: regionForm.leader,
      phone: regionForm.phone,
      deptName: '',
      legacy: true
    })
  }
  return list
})
const assignVisible = ref(false)
const assigning = ref(false)
const assignDeptId = ref('')
const villages = ref([])
const villageLoading = ref(false)
const villageCreating = ref(false)
const selectedLandId = ref('')

/* ---------- S14.53C-6D：三角色数据范围收敛 ----------
 * 后端源码核实（本轮只读审计）：
 *  - 地块列表/台账/地图（/landPlot、/landPlot/ledger*）：team_leader 按 deptId 片区过滤 ✓，
 *    finance 被并入全量分支（BE-13，后端待修复）→ finance 前端 fail-closed 零请求。
 *  - 农机与有效轨迹（作业记录数据源）无片区数据范围 → 仅管理员加载。
 *  - 边界检查 /landPlot/boundary/check：后端 access.canRead 归属校验（403）✓，对 TL 可用。
 * 未识别角色与 finance 同口径拒绝（fail-closed）。
 */
const adminUser = computed(() => isAdminUser())
const tlUser = computed(() => isTeamLeader())
// blocked：完全拒绝加载与展示（finance + 未识别角色）
const blocked = computed(() => !adminUser.value && !tlUser.value)

// 地块拆分/合并（develop 新增功能）
const selectedRows = ref([])
// 表格勾选结果：拆分要求选中 1 块、合并要求选中 2 块，
// 缺了这条绑定 selectedRows 永远是空数组，两个按钮会一直置灰（2026-12-09 修复）
function onSelectionChange(rows) {
  selectedRows.value = Array.isArray(rows) ? rows : []
}
const splitTarget = ref(null)
const mergeTargets = ref(null)
const boundaryTarget = ref(null)
const defaultsTarget = ref(null)
const boundaryVersion = ref(null)
const boundaryHistory = ref([])
const boundaryHistoryLoading = ref(false)
const boundaryHistoryError = ref('')
const hasMoreBoundaryVersions = ref(false)
let boundaryHistoryRequest = 0
const mergeHistory = ref([])
const mergeHistoryLoading = ref(false)
const mergeHistoryError = ref('')
let mergeHistoryRequest = 0

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
const detailTab = ref('base')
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
// 导入弹窗内的可下载示例文件（放在 public/，构建后随站点静态资源发布）
const sampleExcelUrl = `${import.meta.env.BASE_URL || '/'}land-plots-example.xlsx`
const sampleGeoJsonUrl = `${import.meta.env.BASE_URL || '/'}land-plots-example.geojson`
const sampleShapefileUrl = `${import.meta.env.BASE_URL || '/'}land-plots-example.zip`
const agentVisible = ref(false)

/* ---------- 地块分组归属与边界检查（S14.3A，只读） ----------
 * GET /landPlot/groups/assignments 地块的行政村/片区归属（台账列与详情抽屉使用）
 * GET /landPlot/boundary/check     点位定位判断（INSIDE/BOUNDARY/OUTSIDE/EXCLUDED/UNAVAILABLE）
 * 以上均失败即抛错展示真实原因，不做兜底假数据。
 */

const boundaryVisible = ref(false)
const boundaryLoading = ref(false)
const boundaryError = ref('')
const boundaryResult = ref(null)
const boundaryForm = reactive({ plotId: '', landName: '', longitude: '', latitude: '' })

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
 * 契约：POST/PUT /landPlot 均为 multipart：landPlot(JSON 字符串) + file(可选；地块影像不再强制)
 * 字段来自 LandPlotVO：landName/landType/address/boundary/landArea/centerPoint/measurementMethod/ownerName/ownerPhone
 * 详情接口 GET /landPlot/{id} 返回 LandPlot 实体；实体 @JsonInclude(NON_NULL)，所属者等字段为空时不会出现在响应中，
 * 有值时原样回填，无值时需用户重新填写。
 */
const formVisible = ref(false)
const formMode = ref('create')
const formSaving = ref(false)
const formError = ref('')
const advancedOpen = ref([])
const drawVisible = ref(false)
const drawUrl = `${import.meta.env.BASE_URL || '/'}plot_draw.html`
const editingId = ref('')
const addressCascadeRef = ref(null)
// 后端 LandPlotVO 只保存 address 文本，不含行政区划编码；旧地址无法反解，编辑时原样保留
const legacyAddress = ref('')
const store = useUserStore()
  const landForm = reactive({
    landName: '', landType: '', deptId: '', villageCode: '', address: '', landArea: null,
    boundary: '', centerPoint: '', measurementMethod: '人工录入', ownerName: '', ownerPhone: ''
})

function resetLandForm() {
  Object.assign(landForm, {
    landName: '', landType: '', deptId: '', villageCode: '', address: '', landArea: null,
    boundary: '', centerPoint: '', measurementMethod: '人工录入', ownerName: '', ownerPhone: ''
  })
  advancedOpen.value = []
  formError.value = ''
  editingId.value = ''
  legacyAddress.value = ''
  addressCascadeRef.value?.reset()
}
  async function openCreate() {
    formMode.value = 'create'
    resetLandForm()
    advancedOpen.value = []
  formVisible.value = true
  await Promise.all([loadRegions(), loadVillages()])
  // 默认归到当前账号所属片区（若是有效片区）；用户可自行改选
  const currentDeptId = String(store.deptId ?? '')
  const match = regions.value.find((r) => String(r.deptId) === currentDeptId)
    if (match) landForm.deptId = match.deptId
  }

  function switchToExcelImport() {
    formVisible.value = false
    importVisible.value = true
  }

  function openDrawBoundary() {
    drawVisible.value = true
  }

  // 地图描边子页面回填：plot_draw.html 通过 postMessage 回传边界 WKT 与中心点
  function onPlotWktMessage(event) {
    if (event.origin !== window.location.origin) return
    const data = event.data || {}
    if (data.type !== 'agrinav-plot-wkt' || !data.boundary) return
    landForm.boundary = data.boundary
    if (data.center) landForm.centerPoint = data.center
    // 地图描边回传的亩数优先；没有则按 WKT 现场计算，避免用户还要手填面积
    let area = Number(data.areaMu)
    if (!Number.isFinite(area) || area <= 0) {
      const auto = areaMuFromWkt(data.boundary)
      area = auto || 0
    }
    if (area > 0) landForm.landArea = Number(area.toFixed(2))
    if (!landForm.measurementMethod || landForm.measurementMethod === '人工录入') {
      landForm.measurementMethod = '地图描边'
    }
    advancedOpen.value = ['advanced']
    drawVisible.value = false
    ElMessage.success(`已回填边界、中心点，并按边界计算面积：${landForm.landArea || '—'} 亩`)
  }

  // 粘贴/修改边界 WKT 后，按边界重新计算亩数；silent=true 用于输入框失焦自动更新
  function calcAreaFromBoundary(silent = false) {
    const area = areaMuFromWkt(landForm.boundary)
    if (area == null || area <= 0) {
      if (!silent) ElMessage.warning('请先填写有效的边界 WKT（POLYGON((经度 纬度, ...))）')
      return null
    }
    landForm.landArea = Number(area.toFixed(2))
    if (!silent) ElMessage.success(`已按边界计算面积：${landForm.landArea} 亩`)
    return landForm.landArea
  }
  async function openEdit(row) {
    formMode.value = 'edit'
    resetLandForm()
    advancedOpen.value = ['advanced']
  editingId.value = row.id
  formVisible.value = true
  await Promise.all([loadRegions(), loadVillages()])
  try {
    const d = await getLand(row.id)
    const raw = d?.raw || {}
    const regionMatch = regions.value.find((r) => r.deptName === (row.district || d?.district || ''))
    const villageMatch = villages.value.find((v) => v.name === (row.village || d?.village || ''))
    Object.assign(landForm, {
      landName: raw.landName || d?.name || '',
      landType: raw.landType || d?.landType || '',
      // 详情实体带 deptId；缺失时按台账行的片区名称匹配；都缺则留空让用户选择
      deptId: raw.deptId != null && raw.deptId !== '' ? String(raw.deptId) : (regionMatch?.deptId || ''),
      // 行政村归属需按台账行/分组名称匹配村编码；缺失则留空让用户选择
      villageCode: villageMatch?.code || '',
      address: '',
      landArea: d?.area ?? null,
      // 后端详情返回 WKT 原文，编辑时原样回填，避免重新构造几何
      boundary: d?.boundaryWkt || '',
      centerPoint: raw.centerPoint || '',
        measurementMethod: raw.measurementMethod || '人工录入',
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
function validateLandForm() {
  if (!landForm.landName.trim()) return '请填写地块名称'
  if (!landForm.landType.trim()) return '请填写地块类型'
  if (!landForm.deptId) return '请选择所属片区'
  if (!landForm.villageCode) return '请选择所属行政村'
  const cascadeAddress = landForm.address.trim()
  if (!cascadeAddress && !legacyAddress.value.trim()) return '请选择地块地址（至少选择省 / 市 / 区县）'
  if (cascadeAddress && (addressCascadeRef.value?.getDepth?.() || 0) < 3) return '地块地址至少需选择到区县一级'
  if (!landForm.landArea || Number(landForm.landArea) <= 0) return '地块面积必须大于 0'
  if (!/^POLYGON\s*\(\(/i.test(landForm.boundary.trim())) return '边界需为 WKT POLYGON 格式，例如 POLYGON((lng lat, ...))'
  if (!/^POINT\s*\(/i.test(landForm.centerPoint.trim())) return '中心点需为 WKT POINT 格式，例如 POINT(lng lat)'
  if (!landForm.measurementMethod.trim()) return '请填写测量方法'
  if (!landForm.ownerName.trim()) return '请填写所属者'
  if (!landForm.ownerPhone.trim()) return '请填写所属者联系电话'
  return ''
}
  async function submitLandForm() {
    if (formSaving.value) return
    const err = validateLandForm()
    if (err) {
      if (/边界|中心点|测量方法|所属者/.test(err)) advancedOpen.value = ['advanced']
      formError.value = err
      return
    }
  formSaving.value = true
  formError.value = ''
  const payload = {
    landName: landForm.landName.trim(),
    landType: landForm.landType.trim(),
    deptId: landForm.deptId,
    villageCode: landForm.villageCode,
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
      ? await createLand(payload)
      : await updateLand(payload)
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

async function loadLandOverview() {
  if (blocked.value) return // S14.53C-6D：finance/未识别角色零请求
  const request = ++summaryRequest
  summaryError.value = ''
  try {
    const result = await getLandLedgerOverview({
      keyword: keyword.value.trim(),
      district: district.value
    })
    if (request === summaryRequest) overview.value = result
  } catch (e) {
    if (request !== summaryRequest) return
    overview.value = null
    summaryError.value = `地块统计加载失败：${e.message}`
  }
}

function loadLands() {
  // 地图独立发起，不阻塞台账与统计；写操作后调用本函数即可同时刷新三块数据
  loadMapLands()
  return Promise.all([loadLandPage(), loadLandOverview()])
}

/* ---------- 片区管理（统一到组织部门片区） ---------- */
async function loadRegions() {
  regionLoading.value = true
  try {
    regions.value = await listLandRegions()
  } catch (e) {
    ElMessage.error(`片区列表加载失败：${e?.message || '未知错误'}`)
  } finally {
    regionLoading.value = false
  }
}

async function loadTeamLeaders(force = false) {
  if (!force && teamLeaders.value.length) return
  teamLeaderLoading.value = true
  try {
    teamLeaders.value = await listLandTeamLeaders()
  } catch (e) {
    ElMessage.error(`队长账号加载失败：${e?.message || '未知错误'}`)
  } finally {
    teamLeaderLoading.value = false
  }
}

async function loadVillages() {
  villageLoading.value = true
  try {
    villages.value = await listLandVillages()
  } catch (e) {
    ElMessage.error(`行政村列表加载失败：${e?.message || '未知错误'}`)
  } finally {
    villageLoading.value = false
  }
}

async function promptAddVillage() {
  let value
  try {
    const res = await ElMessageBox.prompt('请输入行政村名称（2-30 个字符）', '新增行政村', {
      confirmButtonText: '新增并选择',
      cancelButtonText: '取消',
      inputPattern: /^.{2,30}$/,
      inputErrorMessage: '行政村名称长度需为 2-30 位'
    })
    value = String(res.value || '').trim()
  } catch {
    return
  }
  villageCreating.value = true
  try {
    const created = await createLandVillage(value)
    await loadVillages()
    const found = villages.value.find((v) => v.name === created.name) || villages.value.find((v) => v.name === value)
    if (found) landForm.villageCode = found.code
    ElMessage.success('行政村已新增')
  } catch (e) {
    ElMessage.error(`新增行政村失败：${e?.message || '未知错误'}`)
  } finally {
    villageCreating.value = false
  }
}

function openRegionManager() {
  regionManagerVisible.value = true
  loadRegions()
  loadTeamLeaders(true)
}

function openRegionForm(row) {
  const target = row || {}
  regionForm.deptId = target.deptId ? String(target.deptId) : ''
  regionForm.deptName = target.deptName || ''
  regionForm.leader = target.leader || ''
  regionForm.phone = target.phone || ''
  regionForm.orderNum = Number(target.orderNum ?? 0) || 0
  regionForm.status = target.status || '0'
  regionOriginal.value = { leader: regionForm.leader, phone: regionForm.phone }
  loadTeamLeaders()
  regionFormVisible.value = true
}

function onLeaderChange(name) {
  // 优先匹配真实队长账号，其次才是历史值，确保选中后电话立即自动带出
  const picked = leaderOptions.value.find((l) => !l.legacy && l.name === name)
    || leaderOptions.value.find((l) => l.name === name)
  regionForm.phone = picked ? (picked.phone || '') : ''
}

async function submitRegionForm() {
  if (!String(regionForm.deptName || '').trim()) {
    ElMessage.warning('请填写片区名称')
    return
  }
  const leaderText = String(regionForm.leader || '').trim()
  const phoneText = String(regionForm.phone || '').trim()
  if (leaderText) {
    const matched = teamLeaders.value.some((l) => l.name === leaderText && l.phone === phoneText)
    const legacyUnchanged = Boolean(regionForm.deptId)
      && regionOriginal.value.leader === leaderText && regionOriginal.value.phone === phoneText
    if (!matched && !legacyUnchanged) {
      ElMessage.warning('负责人请从队长角色账号中选择')
      return
    }
    if (!phoneText) {
      ElMessage.warning('所选队长账号未填写手机号，请先在账号管理中补充')
      return
    }
  } else if (phoneText) {
    ElMessage.warning('请先选择负责人，联系电话会自动带出')
    return
  }
  regionSaving.value = true
  try {
    const payload = {
      deptName: regionForm.deptName.trim(),
      leader: String(regionForm.leader || '').trim(),
      phone: String(regionForm.phone || '').trim(),
      orderNum: Number(regionForm.orderNum) || 0,
      status: regionForm.status || '0'
    }
    if (regionForm.deptId) await updateLandRegion(regionForm.deptId, payload)
    else await createLandRegion(payload)
    ElMessage.success(regionForm.deptId ? '片区已保存' : '片区已新增')
    regionFormVisible.value = false
    await loadRegions()
    await Promise.all([loadLandPage(), loadLandOverview()])
  } catch (e) {
    ElMessage.error(`保存失败：${e?.message || '未知错误'}`)
  } finally {
    regionSaving.value = false
  }
}

async function removeRegionRow(row) {
  if (!row?.deptId) return
  try {
    await ElMessageBox.confirm(
      `确认删除片区「${row.deptName}」？\n该片区下有 ${row.plotCount} 块地块、${row.userCount} 个账号；有地块或账号时系统会拒绝删除。`,
      '删除片区',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    await deleteLandRegion(row.deptId)
    ElMessage.success('片区已删除')
    await loadRegions()
    await Promise.all([loadLandPage(), loadLandOverview()])
  } catch (e) {
    ElMessage.error(`删除失败：${e?.message || '未知错误'}`)
  }
}

async function openAssignRegion() {
  if (!adminUser.value || !selectedRows.value.length) return
  assignDeptId.value = ''
  assignVisible.value = true
  if (!regions.value.length) await loadRegions()
}

async function submitAssignRegion() {
  if (!assignDeptId.value) {
    ElMessage.warning('请选择目标片区')
    return
  }
  assigning.value = true
  try {
    await assignLandRegion(assignDeptId.value, selectedRows.value.map((r) => String(r.id)))
    ElMessage.success('已调整所属片区')
    assignVisible.value = false
    await Promise.all([loadLandPage(), loadLandOverview(), loadRegions()])
  } catch (e) {
    ElMessage.error(`调整失败：${e?.message || '未知错误'}`)
  } finally {
    assigning.value = false
  }
}

const route = useRoute()

onMounted(async () => {
  window.addEventListener('message', onPlotWktMessage)
  if (blocked.value) return // S14.53C-6D：finance/未识别角色不发起任何地块请求
  await loadLands()
  // 从地图点进来时带 ?focus=<地块id>：自动打开该地块详情
  const focusId = route.query.focus
  if (focusId) {
    const row = lands.value.find((l) => String(l.id) === String(focusId))
    if (row) {
      openDetail(row)
    } else {
      // 列表未命中（可能不在当前分页），按 id 再拉一次
      try {
        const detailRow = await getLand(String(focusId))
        if (detailRow) openDetail(detailRow)
      } catch (e) {
        ElMessage.warning('未找到该地块，可能已删除或不在当前权限范围')
      }
    }
  }
})

  watch([keyword, district], () => {
  clearTimeout(filterTimer)
  pageRequest++
  loading.value = true
  filterTimer = setTimeout(() => {
    filterTimer = undefined
    loadLandOverview()
    if (page.value === 1) loadLandPage()
    else page.value = 1
  }, 250)
}, { flush: 'sync' })

watch(page, () => {
  if (!filterTimer) loadLandPage()
})

onBeforeUnmount(() => {
  window.removeEventListener('message', onPlotWktMessage)
  clearTimeout(filterTimer)
  pageRequest++
  summaryRequest++
  detailRequest++
  landOrdersRequest++
  mapRequest++
  mergeHistoryRequest++
  boundaryHistoryRequest++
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
  boundaryHistoryRequest++
  boundaryHistory.value = []
  boundaryHistoryLoading.value = false
  boundaryHistoryError.value = ''
  hasMoreBoundaryVersions.value = false
  mergeHistory.value = []
  mergeHistoryLoading.value = false
  mergeHistoryError.value = ''
  selectedLandId.value = row.id
  detailTab.value = 'base'
  detail.value = row
  detailVisible.value = true
  detailLoading.value = true
  landOrders.value = []
  landOrdersTotal.value = 0
  landOrdersPage.value = 1
  landOrdersLoading.value = false
  landOrdersError.value = ''
  try {
    const loaded = await getLand(row.id)
    if (request !== detailRequest) return
    detail.value = {
      ...loaded,
      code: row.code || loaded.code,
      village: row.village || loaded.village,
      district: row.district || loaded.district,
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

async function loadBoundaryVersions(more = false) {
  const id = detail.value?.id
  if (!id || !detailVisible.value || detailTab.value !== 'history') return
  const request = ++boundaryHistoryRequest
  boundaryHistoryLoading.value = true
  boundaryHistoryError.value = ''
  try {
    const before = more ? boundaryHistory.value.at(-1)?.id : undefined
    const versions = await getLandBoundaryVersions(id, before)
    if (request !== boundaryHistoryRequest) return
    boundaryHistory.value = more ? [...boundaryHistory.value, ...versions] : versions
    hasMoreBoundaryVersions.value = versions.length === 20
  } catch (failure) {
    if (request === boundaryHistoryRequest) boundaryHistoryError.value = failure.message || '边界版本加载失败'
  } finally {
    if (request === boundaryHistoryRequest) boundaryHistoryLoading.value = false
  }
}
watch(detailTab, loadMergeHistory)
watch(detailTab, () => loadBoundaryVersions())
watch([detailTab, landOrdersPage], loadLandOrders)
watch(detailVisible, visible => {
  if (!visible) {
    detailRequest++
    landOrdersRequest++
    mergeHistoryRequest++
    boundaryHistoryRequest++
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

function adjustBoundary(version = null) {
  if (!detail.value) return
  boundaryVersion.value = version
  boundaryTarget.value = detail.value
}

async function onBoundarySaved(result) {
  boundaryTarget.value = null
  detailVisible.value = false
  ElMessage.success(`边界已${boundaryVersion.value ? '恢复' : '保存'} · 核算面积 ${result.areaMu} 亩`)
  boundaryVersion.value = null
  await loadLands()
}

function onDefaultsSaved() {
  defaultsTarget.value = null
  ElMessage.success('默认作业配置已保存')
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
.import-sample {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--brand-600);
}
.import-sample .hint {
  font-size: 11px;
}
.import-sample a {
  color: var(--brand-600);
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 2px;
  cursor: pointer;
}
.import-sample a:hover {
  color: var(--brand-700, var(--brand-600));
}
.import-sample a.primary {
  display: inline-block;
  padding: 1px 9px;
  border-radius: 10px;
  background: var(--brand-600);
  color: #fff;
  text-decoration: none;
  font-weight: 600;
}
.import-sample a.primary:hover {
  color: #fff;
  filter: brightness(0.95);
}
.import-sample .sample-sep {
  color: var(--border-strong);
}
.land-form-tip {
  margin-bottom: 10px;
}
.land-advanced {
  margin-top: 4px;
  border-top: 1px dashed var(--border);
  border-bottom: 0;
}
.land-advanced :deep(.el-collapse-item__header) {
  height: auto;
  min-height: 42px;
  line-height: 1.5;
  padding: 6px 0;
  background: transparent;
}
.land-advanced :deep(.el-collapse-item__wrap) {
  border-bottom: 0;
}
.adv-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-1);
}
.adv-sub {
  margin-left: 6px;
  font-size: 10.5px;
  color: var(--text-3);
  font-weight: 400;
}
.wkt-row {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  width: 100%;
}
.draw-hint {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  color: var(--text-2);
  font-size: 12px;
}
.draw-frame {
  width: 100%;
  height: 62vh;
  min-height: 440px;
  border: 1px solid var(--border);
  border-radius: 10px;
  display: block;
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
.region-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}
.region-toolbar .el-alert {
  flex: 1;
  min-width: 0;
}
.assign-tip {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--surface-2);
  border: 1px solid var(--border);
  color: var(--text-2);
  font-size: 12px;
  line-height: 1.6;
  word-break: break-all;
}
</style>
