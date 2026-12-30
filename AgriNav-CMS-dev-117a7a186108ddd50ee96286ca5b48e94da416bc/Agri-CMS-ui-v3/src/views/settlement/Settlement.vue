<template>
  <div class="page" v-loading="loading || listLoading">
    <PageHeader title="内部结算管理" desc="结算单生成与付款跟踪">
      <template #actions>
        <el-button v-if="canExportStatements" :icon="Download" @click="exportCsv">导出当前页 CSV</el-button>
        <el-button v-if="canWriteStatements" type="primary" :icon="Plus" @click="openGenerate">生成结算单</el-button>
      </template>
    </PageHeader>

    <!-- S14.53C-8B（FE-2）：拒绝态独立呈现，不进入表格/空态，避免把无权限误读为“暂无数据” -->
    <el-alert v-if="roleBlocked" class="mt-3" type="warning" :closable="false" show-icon
      title="当前账号没有可用的 CMS 角色权限，已停止加载结算单与单价规则（未发起任何请求）" />

    <div v-if="!roleBlocked" class="grid cols-4 mt-3 settlement-stats">
      <StatCard label="结算单总数" :value="total ?? '—'" unit="份" icon="Tickets" foot="当前筛选范围 · 含补差单" />
      <StatCard v-for="(item, status) in summary" :key="status" :label="item.label"
        :value="money(item.amount)" unit="元" :icon="item.icon" :tone="item.tone" :foot="item.foot" />
    </div>

    <el-tabs v-if="!roleBlocked" v-model="tab" class="mt-3">
      <el-tab-pane label="结算单" name="list">
        <el-alert v-if="listError" :type="listError.kind === 'forbidden' ? 'warning' : 'error'"
          :closable="false" show-icon :title="listError.message" style="margin-bottom: 10px">
          <el-button v-if="listError.kind !== 'forbidden'" size="small" @click="loadList">重新加载</el-button>
        </el-alert>
        <div class="filter-bar">
          <el-select v-model="filters.status" placeholder="全部状态" style="width: 120px" @change="applyFilter">
            <el-option v-for="s in statusOptions" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
          <el-input v-model="filters.keyword" placeholder="结算单号 / 机手手机号" clearable style="width: 210px"
            :prefix-icon="Search" @keyup.enter="applyFilter" />
          <el-button type="primary" @click="applyFilter">查询</el-button>
          <el-button @click="resetFilters">重置筛选</el-button>
        </div>
        <PanelCard flush>
          <el-table :data="statements" size="small" style="width: 100%">
            <el-table-column label="结算单号" min-width="148"><template #default="{ row }"><span class="table-link mono" @click="openDetail(row)">{{ row.id }}</span></template></el-table-column>
            <el-table-column label="类型" width="72" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.settlementType === 1" type="warning" size="small" effect="dark">补差</el-tag>
                <el-tag v-else type="info" size="small" effect="plain">正常</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="机手手机号" min-width="110"><template #default="{ row }"><span class="cell-main">{{ row.phoneNumber || '—' }}</span></template></el-table-column>
            <el-table-column label="周期" min-width="140"><template #default="{ row }"><div>{{ row.period }}</div></template></el-table-column>
            <el-table-column label="作业面积" width="100" align="right"><template #default="{ row }"><span class="num">{{ row.area !== null && row.area !== undefined ? row.area : '—' }} 亩</span></template></el-table-column>
            <el-table-column label="结算金额" width="148" align="right"><template #default="{ row }"><b class="num">¥ {{ money(row.amount) }}</b></template></el-table-column>
            <el-table-column label="状态" width="88" align="center"><template #default="{ row }"><StatusTag :status="statusLabel(row.statusRaw)" /></template></el-table-column>
            <el-table-column label="操作" width="146">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
                <el-button v-if="canWriteStatements && row.statusRaw === 0" link type="warning" size="small" @click="reviewStatement(row)">确认</el-button>
                <el-button v-if="canWriteStatements && row.statusRaw === 1" link type="success" size="small" @click="payStatement(row)">标记已付款</el-button>
                <el-button v-if="canWriteStatements && row.settlementType !== 1" link type="warning" size="small" @click="supplementStatement(row)">补差</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="total !== null" class="panel-pager">
            <el-pagination v-model:current-page="listPage" v-model:page-size="pageSize"
              :page-sizes="[10, 20, 50]" :total="total" layout="total, sizes, prev, pager, next" size="small"
              @size-change="listPage = 1" />
          </div>
        </PanelCard>
      </el-tab-pane>

      <el-tab-pane v-if="!financeUser" label="单价规则" name="price">
        <el-alert v-if="rulesError" :type="rulesError.kind === 'forbidden' ? 'warning' : 'error'"
          :closable="false" show-icon :title="rulesError.message" style="margin-bottom: 10px">
          <el-button v-if="rulesError.kind !== 'forbidden'" size="small" @click="loadRules">重新加载</el-button>
        </el-alert>
        <div class="flex between center" style="margin-bottom: 10px">
          <span class="hint">单价变更需二次确认，保存后写入审计日志</span>
          <el-button v-if="canManagePriceRule" type="primary" plain :icon="Plus" @click="openAddRule">新增规则</el-button>
        </div>
        <PanelCard flush>
          <el-table :data="rules" size="small" style="width: 100%">
            <el-table-column prop="name" label="规则名称" min-width="150"><template #default="{ row }"><span class="cell-main">{{ row.name }}</span></template></el-table-column>
            <el-table-column label="作业项" width="96"><template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.workType === '' ? '—' : row.workType }}</span></template></el-table-column>
            <el-table-column label="面积区间（亩）" width="132"><template #default="{ row }">{{ row.minArea }} ~ {{ row.maxArea === null ? '不限' : row.maxArea }}</template></el-table-column>
            <el-table-column label="单价" width="118" align="right"><template #default="{ row }"><b class="num">{{ row.unitPrice }}</b> <span class="hint">元/亩</span></template></el-table-column>
            <el-table-column label="状态" width="88" align="center"><template #default="{ row }"><StatusTag :status="row.status" /></template></el-table-column>
            <el-table-column label="操作" width="118"><template #default="{ row }"><template v-if="canManagePriceRule"><el-button link type="primary" size="small" @click="openEditRule(row)">编辑</el-button><el-button link type="danger" size="small" :disabled="ruleRemovingId === row.id" @click="removeRule(row)">删除</el-button></template><span v-else class="hint">—</span></template></el-table-column>
          </el-table>
          <div v-if="rulesTotal !== null" class="panel-pager">
            <el-pagination v-model:current-page="rulePage" v-model:page-size="ruleSize"
              :page-sizes="[10, 20, 50]" :total="rulesTotal" layout="total, sizes, prev, pager, next" size="small"
              @current-change="loadRules" @size-change="onRuleSize" />
          </div>
        </PanelCard>
      </el-tab-pane>

      <el-tab-pane v-if="!financeUser" label="结算周期" name="cycle">
        <PanelCard title="结算周期配置" sub="配置项变更需二次确认；Agent 仅解释制度口径">
          <el-form label-width="96px" style="max-width: 620px" disabled>
            <el-form-item label="结算周期">
              <el-radio-group v-model="cycle.type"><el-radio-button value="自然月">自然月</el-radio-button><el-radio-button value="半月">半月</el-radio-button></el-radio-group>
            </el-form-item>
            <el-form-item label="出单日">
              <el-input-number v-model="cycle.issueDay" :min="1" :max="31" style="width: 140px" />
              <span class="hint" style="margin-left: 8px">次月第 {{ cycle.issueDay }} 个自然日出具结算单</span>
            </el-form-item>
            <el-form-item label="付款日">
              <el-input-number v-model="cycle.payDay" :min="1" :max="30" style="width: 140px" />
              <span class="hint" style="margin-left: 8px">出单后 {{ cycle.payDay }} 个工作日内完成付款</span>
            </el-form-item>
            <el-form-item label="宽限期">
              <el-input-number v-model="cycle.grace" :min="0" :max="15" style="width: 140px" />
              <span class="hint" style="margin-left: 8px">逾期 {{ cycle.grace }} 天内不计违约金</span>
            </el-form-item>
          </el-form>
          <div class="hint-line"><el-icon :size="13"><Lock /></el-icon><span>依据《合作农机作业结算管理办法》V2.1 第 6 条：次月 5 日前出具结算单，7 个工作日内完成付款。</span></div>
          <el-button type="primary" class="mt-3" disabled>保存周期配置</el-button>
        </PanelCard>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="genOpen" title="生成结算单" width="520px" :close-on-click-modal="false">
      <el-form label-width="96px">
        <el-form-item label="机手">
          <el-select
            v-model="genPhoneNumber"
            filterable
            clearable
            :loading="operatorLoading"
            placeholder="选择机手（可输入姓名或手机号检索）"
            style="width: 100%"
          >
            <el-option
              v-for="o in operatorOptions"
              :key="o.userName"
              :label="`${o.nickName || '机手'} · ${o.phoneNumber || o.userName}`"
              :value="o.phoneNumber || o.userName"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="结算周期类型">
          <el-select v-model="genPeriodType" style="width: 100%">
            <el-option v-for="t in periodTypeOptions" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="周期起始"><el-date-picker v-model="genPeriodStart" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        <el-form-item label="周期结束"><el-date-picker v-model="genPeriodEnd" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
      </el-form>
      <div class="hint-line"><el-icon :size="13"><Warning /></el-icon><span>可随时开单：只结算周期内尚未开过结算单的已完成作业；已结过的作业不会重复计费（面积变化走「补差」）。没有未结清作业时会提示且不生成空单。</span></div>
      <template #footer><el-button @click="genOpen = false">取消</el-button><el-button type="primary" :loading="genLoading" @click="confirmGenerate">确认生成</el-button></template>
    </el-dialog>

    <el-dialog v-model="priceOpen" title="修改单价" width="440px" :close-on-click-modal="false">
      <el-form label-width="88px">
        <el-form-item label="规则名称"><span class="strong">{{ priceEdit.name }}</span></el-form-item>
        <el-form-item label="作业项"><span class="mono">{{ priceEdit.workType === '' ? '—' : priceEdit.workType }}</span></el-form-item>
        <el-form-item label="当前单价"><span class="num">{{ priceEdit.basePrice }} 元/亩</span></el-form-item>
        <el-form-item label="调整后"><el-input-number v-model="priceEdit.price" :min="0.01" :step="0.5" :precision="2" style="width: 150px" /><span class="hint" style="margin-left: 8px">元/亩</span></el-form-item>
      </el-form>
      <div class="hint-line"><el-icon :size="13"><Warning /></el-icon><span>单价调整仅影响后续生成的结算单，历史结算单金额不变。</span></div>
      <template #footer><el-button @click="priceOpen = false">取消</el-button><el-button type="primary" @click="savePrice">保存并留痕</el-button></template>
    </el-dialog>

    <el-dialog v-model="addOpen" title="新增单价规则" width="460px" :close-on-click-modal="false">
      <el-form label-width="88px">
        <el-form-item label="规则名称"><el-input v-model="newRule.name" placeholder="如：旋耕 50-100 亩" /></el-form-item>
        <el-form-item label="作业项 ID"><el-input-number v-model="newRule.workType" :min="1" :controls="false" style="width: 150px" /></el-form-item>
        <el-form-item label="面积区间"><el-input-number v-model="newRule.minArea" :min="0" :controls="false" style="width: 110px" /><span class="hint" style="margin: 0 6px">~</span><el-input-number v-model="newRule.maxArea" :min="0" :controls="false" style="width: 110px" /><span class="hint" style="margin-left: 8px">亩</span></el-form-item>
        <el-form-item label="单价"><el-input-number v-model="newRule.price" :min="0.01" :step="0.5" :precision="2" style="width: 150px" /><span class="hint" style="margin-left: 8px">元/亩</span></el-form-item>
      </el-form>
      <template #footer><el-button @click="addOpen = false">取消</el-button><el-button type="primary" :loading="ruleSaving" @click="saveNewRule">保存规则</el-button></template>
    </el-dialog>

    <el-drawer v-model="detailOpen" size="720px" :with-header="false">
      <el-alert v-if="detailError" :type="detailError.kind === 'forbidden' ? 'warning' : 'error'"
        :closable="false" show-icon :title="detailError.message" />
      <div v-else-if="detailLoading" class="empty" style="padding: 24px; text-align: center; color: var(--text-3)">
        正在加载结算单详情…
      </div>
      <div v-if="detail">
        <div class="detail-head">
          <div><div class="detail-title">{{ detail.id }}</div><div class="detail-sub">{{ detail.phoneNumber }} · {{ detail.periodStart }} ~ {{ detail.periodEnd }}</div></div>
          <div style="margin-left: auto; display: flex; gap: 8px; align-items: center">
            <el-button v-if="canExportStatements" size="small" :icon="Download" :loading="exportingId === String(detail.settlementId)" @click="exportStatement(detail)">导出结算单</el-button>
            <StatusTag :status="statusLabel(detail.statusRaw)" />
          </div>
        </div>
        <div class="grid cols-3">
          <div class="mini-metric"><div class="v num">{{ money(detail.area) }}</div><div class="l">作业面积（亩）</div></div>
          <div class="mini-metric"><div class="v num">¥ {{ money(detail.amount) }}</div><div class="l">结算金额（元）</div></div>
          <div class="mini-metric"><div class="v num">{{ detail.periodType === 1 ? '月度' : detail.periodType === 2 ? '季度' : '—' }}</div><div class="l">结算周期</div></div>
        </div>
        <div class="row-head mt-3"><span class="strong">结算明细</span></div>
        <el-table :data="detailItems" size="small" style="width: 100%">
          <el-table-column label="轨迹ID" min-width="140"><template #default="{ row }"><span class="mono">{{ row.trajectoryInfoId || '—' }}</span></template></el-table-column>
          <el-table-column label="地块ID" width="100"><template #default="{ row }"><span class="mono">{{ row.plotId || '—' }}</span></template></el-table-column>
          <el-table-column label="类型" width="72"><template #default="{ row }">{{ row.type || '—' }}</template></el-table-column>
          <el-table-column label="面积" width="80" align="right"><template #default="{ row }"><span class="num">{{ row.area !== null && row.area !== undefined ? row.area : '—' }}</span></template></el-table-column>
          <el-table-column label="单价" width="80" align="right"><template #default="{ row }"><span class="num">{{ row.price !== null && row.price !== undefined ? row.price : '—' }}</span></template></el-table-column>
          <el-table-column label="金额" width="130" align="right"><template #default="{ row }"><span class="num">{{ money(row.amount) }}</span></template></el-table-column>
          <el-table-column label="时间" min-width="130"><template #default="{ row }"><span class="hint" style="font-size: 11px">{{ row.createTime || '—' }}</span></template></el-table-column>
        </el-table>
        <el-alert v-if="itemsError" :type="itemsError.kind === 'forbidden' ? 'warning' : 'error'"
          :closable="false" show-icon :title="'结算明细加载失败：' + itemsError.message" style="margin-top: 8px" />
        <div v-if="!detailItems.length && !itemsError" class="empty" style="padding: 20px; text-align: center; color: var(--text-3); font-size: 12.5px">
          当前结算单无明细记录。后端可能尚未生成本次 SettlementItem，或轨迹已被删除。
        </div>
        <div class="formula">
          <div class="formula-title">金额构成</div>
          <div class="formula-line"><span>结算金额</span><b class="num">¥ {{ money(detail.amount) }}</b></div>
        </div>
        <div class="row-head mt-3"><span class="strong">状态流转</span></div>
        <el-steps :active="stepActive" align-center finish-status="success" style="margin-top: 8px">
          <el-step title="已生成" :description="(detail.createdAt || '').slice(0, 10)" />
          <el-step title="已确认" :description="detail.statusRaw === 1 || detail.statusRaw === 2 ? '已确认' : '待确认'" />
          <el-step title="已付款" :description="detail.statusRaw === 2 ? '已付款' : '未付款'" />
        </el-steps>
      </div>
    </el-drawer>

    <el-drawer v-model="aiOpen" title="结算 AI 助手" size="480px" append-to-body>
      <AgentSidePanel agent-id="MA-03" title="结算 AI 助手" desc="引用制度原文解释扣减与周期，不计算金额" :height="600" />
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Lock, MagicStick, Plus, Search, Warning } from '@element-plus/icons-vue'
import { createPriceRule, confirmStatement, exportSettlementFile, generateStatements, generateSupplementStatement, getStatement, getStatementItems, listPriceRules, listStatements, listSettlementOperators, removePriceRules, updatePriceRule } from '@/services/api'
import { isAdminRole, isSuperAdmin, isFinance, isAdminUser, isTeamLeader } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AgentSidePanel from '@/components/AgentSidePanel.vue'

const loading = ref(false)
const listError = ref(null)
const rulesError = ref(null)
const tab = ref('list')
const listLoading = ref(false)
const matchedStatements = ref(null)
const total = computed(() => matchedStatements.value?.length ?? null)
const rules = ref([])
const rulesTotal = ref(null)
const detail = ref(null)
const detailItems = ref([])
const detailOpen = ref(false)
const detailLoading = ref(false)
const detailError = ref(null)
const itemsError = ref(null)
const aiOpen = ref(false)
const genOpen = ref(false)
const genLoading = ref(false)
const genPhoneNumber = ref('')
// 机手下拉：全部机手（不按片区过滤），支持按姓名/手机号检索
const operatorOptions = ref([])
const operatorLoading = ref(false)
let operatorOptionsLoaded = false
async function loadOperatorOptions() {
  if (operatorOptionsLoaded) return
  operatorLoading.value = true
  try {
    const list = await listSettlementOperators()
    operatorOptions.value = list
    operatorOptionsLoaded = true
  } catch (e) {
    operatorOptions.value = []
  } finally {
    operatorLoading.value = false
  }
}
const genPeriodType = ref(1)
const genPeriodStart = ref('')
const genPeriodEnd = ref('')
const priceOpen = ref(false)
// 与后端 PricingRule 对齐：仅 id / ruleName / workType / unitPrice / minArea / maxArea / status
const priceEdit = reactive({ id: '', name: '', workType: '', minArea: 0, maxArea: null, price: 0, basePrice: 0, status: 0 })
const addOpen = ref(false)
const ruleSaving = ref(false)
const ruleRemovingId = ref('')
const exportingId = ref('')
const newRule = reactive({ name: '', workType: null, minArea: 0, maxArea: null, price: 45, status: 0 })
const cycle = reactive({ type: '半月', issueDay: 5, payDay: 7, grace: 3 })
const filters = reactive({ status: '', keyword: '' })
const statusOptions = [
  { label: '全部', value: '' },
  { label: '已生成', value: 0 },
  { label: '已确认', value: 1 },
  { label: '已付款', value: 2 }
]
const periodTypeOptions = [
  { label: '月度', value: 1 },
  { label: '季度', value: 2 }
]
const listPage = ref(1)
const pageSize = ref(10)
const statements = computed(() => {
  const start = (listPage.value - 1) * pageSize.value
  return matchedStatements.value?.slice(start, start + pageSize.value) ?? []
})
const rulePage = ref(1)
const ruleSize = ref(10)
const money = (n) => {
  if (n === null || n === undefined || n === '') return '—'
  const num = Number(n)
  if (!Number.isFinite(num)) return '—'
  return num.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
const statusLabel = (v) => ({ 0: '已生成', 1: '已确认', 2: '已付款' }[v] ?? '')
// 单价规则维护入口（S14.53C-5C）：仅正式 admin（公司管理员兼技术超管）可见新增/编辑/删除。
// finance 保留结算生成/导出/确认/付款等财务操作，但不得获得单价规则新增/编辑/删除入口（PRD：单价仅受限查看）。
// 仅做前端入口显隐；安全边界仍由后端 PricingRuleController 的 agri:pricingRule:* 权限标识决定。
const canManagePriceRule = computed(() => isSuperAdmin() || isAdminRole())

// S14.53C-7B（FE-4）：PRD 口径——admin 与 finance 可生成/确认/标记付款；team_leader 不允许
// 生成、确认、付款（片区负责人仅查看片区结算数据），未知角色与角色未加载 fail-closed。
// 前端只收敛按钮显隐与函数入口早退；真实安全边界仍由后端 assertSettlementWritable 决定。
const canWriteStatements = computed(() => isSuperAdmin() || isAdminRole() || isFinance())

// S14.53C-7B-1：导出权限补充修正（用户明确口径）——admin 与 finance 允许导出；
// team_leader 不允许导出（含当前页 CSV 与后端结算单 Excel）；未知角色与角色未加载
// fail-closed。导出与写操作分别判断，不复用 canWriteStatements，避免两类权限互相耦合。
// 前端只做入口显隐 + 函数早退；后端结算单导出仍有 agri:settlement:export 权限标识。
const canExportStatements = computed(() => isSuperAdmin() || isAdminRole() || isFinance())

// S14.53C-8B（FE-2）：结算读取门禁——admin / team_leader / finance 可读；
// 未知角色或角色尚未加载时 fail-closed，页面不发任何结算/单价规则请求，
// 也不把“无数据”渲染成空态（与拒绝态严格区分，见模板 roleBlocked 提示）。
// 与 api.js assertSettlementReadAllowed 同口径，双层防御。
const canReadStatements = computed(() => isAdminUser() || isTeamLeader() || isFinance())
// 财务只保留核算（结算单）相关页签，单价规则 / 结算周期属于配置，不对财务开放
const financeUser = computed(() => isFinance())
const roleBlocked = computed(() => !canReadStatements.value)

const summary = computed(() => [
  { label: '待确认金额', icon: 'Warning', tone: 'amber' },
  { label: '待付款金额', icon: 'DataLine', tone: 'blue' },
  { label: '已付款金额', icon: 'CircleCheck', tone: 'green' }
].map((card, status) => {
  const rows = matchedStatements.value?.filter(row => row.statusRaw === status)
  // 按当前状态互斥汇总，补差单保留正负号，以分累加。
  const cents = rows?.reduce((sum, row) =>
    Number.isFinite(row.amount) ? sum + Math.round(row.amount * 100) : NaN, 0)
  return {
    ...card,
    amount: Number.isSafeInteger(cents) ? cents / 100 : null,
    foot: rows ? `${statusLabel(status)} · ${rows.length} 份` : '—'
  }
}))
/** 后端 status: 0 已生成 / 1 已确认 / 2 已付款 → 步骤 active index */
const stepActive = computed(() => {
  const raw = detail.value?.statusRaw
  if (raw === 2) return 3
  if (raw === 1) return 2
  if (raw === 0) return 1
  return 0
})
function toError(err) {
  if (err?.status === 403 || err?.code === 403) {
    return { kind: 'forbidden', message: '当前账号没有访问该模块的权限。' }
  }
  if (err?.raw || /连接异常/.test(err?.message || '')) {
    return { kind: 'network', message: '网络或服务异常，请稍后重试。' }
  }
  return { kind: 'error', message: err?.payload?.msg || err?.message || '加载失败，请稍后重试。' }
}

function keywordQuery() {
  const keyword = filters.keyword.trim()
  if (!keyword) return {}
  // 后端 settlementNo 为 LIKE 查询、phoneNumber 为等值查询；手机号型关键字走手机号
  return /^1\d{10}$/.test(keyword) ? { phoneNumber: keyword } : { settlementNo: keyword }
}

let listRequest = 0
const loadList = async () => {
  // S14.53C-8B（FE-2）：未知角色/未加载角色零请求，避免把“无权限”渲染成空列表
  if (roleBlocked.value) return
  const request = ++listRequest
  listLoading.value = true
  try {
    const query = { status: filters.status, ...keywordQuery(), pageSize: 100 }
    const rows = []
    const ids = new Set()
    let expected
    for (let pageNum = 1; ; pageNum++) {
      const res = await listStatements({ ...query, pageNum })
      if (request !== listRequest) return
      if (pageNum === 1) expected = res.total
      rows.push(...res.list)
      res.list.forEach(row => ids.add(row.settlementId))
      if (!Number.isSafeInteger(expected) || res.total !== expected || rows.length > expected ||
          ids.size !== rows.length || (!res.list.length && rows.length < expected)) {
        throw new Error('结算单列表不完整或发生变化，请重新加载。')
      }
      if (rows.length === expected) break
    }
    matchedStatements.value = rows
    listPage.value = Math.min(listPage.value, Math.max(1, Math.ceil(rows.length / pageSize.value)))
    listError.value = null
  } catch (err) {
    if (request !== listRequest) return
    matchedStatements.value = null
    listError.value = toError(err)
  } finally {
    if (request === listRequest) listLoading.value = false
  }
}
const loadRules = async () => {
  // S14.53C-8B（FE-2）：单价规则同属结算只读范围，未知角色零请求
  if (roleBlocked.value) return
  try {
    const res = await listPriceRules({ pageNum: rulePage.value, pageSize: ruleSize.value })
    rules.value = res.rules
    rulesTotal.value = res.total
    rulesError.value = null
  } catch (err) {
    rules.value = []
    rulesTotal.value = null
    rulesError.value = toError(err)
  }
}
async function load() {
  // S14.53C-8B（FE-2）：初始化即校验角色；未知/未加载角色直接停在拒绝态，不发任何请求
  if (roleBlocked.value) {
    loading.value = false
    return
  }
  loading.value = true
  await Promise.all([loadList(), loadRules()])
  loading.value = false
}
onMounted(load)

function applyFilter() {
  listPage.value = 1
  loadList()
}
function onRuleSize() {
  rulePage.value = 1
  loadRules()
}
function resetFilters() {
  filters.status = ''
  filters.period = undefined
  filters.keyword = ''
  listPage.value = 1
  loadList()
}
async function openDetail(row) {
  // 后端详情与明细接口都接收结算单 Long 主键；列表 VM 的 id 是业务单号 settlementNo
  const id = row.settlementId || row.raw?.id
  if (!id) return ElMessage.warning('缺少结算单记录ID，无法打开详情')
  detailOpen.value = true
  detailLoading.value = true
  detailError.value = null
  itemsError.value = null
  detail.value = null
  detailItems.value = []
  try {
    detail.value = await getStatement(id, statements.value)
    if (!detail.value) detailError.value = { kind: 'error', message: '未找到该结算单详情。' }
  } catch (err) {
    detailError.value = toError(err)
  }
  try {
    // 结算明细独立接口 GET /settlement/items/{id}；失败与空数据分开处理
    detailItems.value = await getStatementItems(id)
  } catch (err) {
    itemsError.value = toError(err)
  } finally {
    detailLoading.value = false
  }
}
async function reviewStatement(row) {
  if (!canWriteStatements.value) return ElMessage.warning('当前角色无权执行结算确认（仅管理员与财务）')
  try { await ElMessageBox.confirm(`确认结算单 ${row.id} 进入「已确认」状态？后端记录变更时间和操作人。`, '结算确认', { type: 'warning', confirmButtonText: '确认变更' }) } catch { return }
  try {
    await confirmStatement(row.settlementId || row.raw?.id, 1)
    ElMessage.success(`结算单 ${row.id} 已标记为已确认`)
  } catch (error) {
    ElMessage.error('结算状态更新失败：' + (error?.payload?.msg || error?.message || '未知错误'))
    return
  }
  await loadList()
  if (detail.value?.id === row.id) detail.value = statements.value.find((s) => s.id === row.id) || detail.value
}
async function payStatement(row) {
  if (!canWriteStatements.value) return ElMessage.warning('当前角色无权标记结算付款（仅管理员与财务）')
  try { await ElMessageBox.confirm(`确认结算单 ${row.id} 变更为「已付款」状态？后端无付款凭证回填字段，请勿视为实际到账。`, '标记已付款', { type: 'warning', confirmButtonText: '确认变更' }) } catch { return }
  try {
    await confirmStatement(row.settlementId || row.raw?.id, 2)
    ElMessage.success(`结算单 ${row.id} 已标记为已付款`)
  } catch (error) {
    ElMessage.error('结算状态更新失败：' + (error?.payload?.msg || error?.message || '未知错误'))
    return
  }
  await loadList()
  if (detail.value?.id === row.id) detail.value = statements.value.find((s) => s.id === row.id) || detail.value
}
async function supplementStatement(row) {
  if (!canWriteStatements.value) return ElMessage.warning('当前角色无权生成补差结算单（仅管理员与财务）')
  try {
    await ElMessageBox.confirm(
      `按当前有效面积重新计算手机号 ${row.phoneNumber} 在 ${row.period} 的差额，并生成一张补差结算单？\n原结算单不会改动（含已付款单据）。`,
      '生成补差结算单', { type: 'warning', confirmButtonText: '确认生成' })
  } catch { return }
  try {
    const res = await generateSupplementStatement({
      periodType: row.periodType || 1,
      periodStart: row.periodStart,
      periodEnd: row.periodEnd,
      phoneNumber: row.phoneNumber
    })
    ElMessage.success(res.message)
    await loadList()
  } catch (error) {
    ElMessage.error('生成补差结算单失败：' + (error?.payload?.msg || error?.message || '未知错误'))
  }
}
function openGenerate() {
  if (!canWriteStatements.value) {
    ElMessage.warning('当前角色无权生成结算单（仅管理员与财务）')
    return
  }
  genPhoneNumber.value = ''
  genPeriodType.value = 1
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  genPeriodStart.value = `${y}-${m}-01`
  genPeriodEnd.value = `${y}-${m}-${String(new Date(y, m, 0).getDate()).padStart(2, '0')}`
  genOpen.value = true
  loadOperatorOptions()
}
async function confirmGenerate() {
  if (!canWriteStatements.value) return ElMessage.warning('当前角色无权生成结算单（仅管理员与财务）')
  const phone = genPhoneNumber.value.trim()
  if (!phone) return ElMessage.warning('请选择机手')
  if (!genPeriodStart.value || !genPeriodEnd.value) return ElMessage.warning('请填写结算周期')
  try {
    await ElMessageBox.confirm(`将为手机号 ${phone} 生成 ${genPeriodStart.value} ~ ${genPeriodEnd.value} 的结算单。只结算尚未开过结算单的已完成作业；如果没有未结清作业，不会生成结算单。`, '生成结算单', { type: 'warning', confirmButtonText: '确认生成' })
  } catch { return }
  genLoading.value = true
  try {
    const res = await generateStatements({ periodType: genPeriodType.value, periodStart: genPeriodStart.value, periodEnd: genPeriodEnd.value, phoneNumber: phone })
    ElMessage.success(res.message)
    genOpen.value = false
    await loadList()
  } catch (error) {
    const msg = error?.payload?.msg || error?.message || '生成结算单失败'
    ElMessage.error('生成结算单失败：' + msg)
  } finally {
    genLoading.value = false
  }
}
function openEditRule(row) {
  Object.assign(priceEdit, {
    id: row.id,
    name: row.name,
    workType: row.workType,
    minArea: row.minArea,
    maxArea: row.maxArea,
    price: row.unitPrice,
    basePrice: row.unitPrice,
    status: row.status === '停用' ? 1 : 0
  })
  priceOpen.value = true
}
async function savePrice() {
  if (!priceEdit.price || priceEdit.price <= 0) return ElMessage.warning('请输入有效单价')
  try { await ElMessageBox.confirm(`将「${priceEdit.name}」单价由 ${priceEdit.basePrice} 调整为 ${priceEdit.price} 元/亩？变更将记录审计日志。`, '确认修改单价', { type: 'warning', confirmButtonText: '确认修改' }) } catch { return }
  try {
    // 请求体字段与后端 PricingRule 一致：ruleName / workType / unitPrice / minArea / maxArea / status
    const res = await updatePriceRule({
      id: priceEdit.id,
      ruleName: priceEdit.name,
      workType: priceEdit.workType,
      unitPrice: Number(priceEdit.price),
      minArea: Number(priceEdit.minArea || 0),
      maxArea: priceEdit.maxArea === null || priceEdit.maxArea === '' ? null : Number(priceEdit.maxArea),
      status: priceEdit.status
    })
    ElMessage.success(res.message)
    priceOpen.value = false
    await loadRules()
  } catch (error) {
    ElMessage.error('单价规则更新失败：' + (error?.payload?.msg || error?.message || '未知错误'))
  }
}
function openAddRule() {
  Object.assign(newRule, { name: '', workType: null, minArea: 0, maxArea: null, price: 45, status: 0 })
  addOpen.value = true
}
async function saveNewRule() {
  if (ruleSaving.value) return
  const name = newRule.name.trim()
  if (!name) return ElMessage.warning('请填写规则名称')
  if (!newRule.workType || Number(newRule.workType) <= 0) return ElMessage.warning('请填写有效的作业项 ID')
  if (!newRule.price || Number(newRule.price) <= 0) return ElMessage.warning('请输入有效单价')
  if (newRule.maxArea !== null && newRule.maxArea !== '' && Number(newRule.maxArea) <= Number(newRule.minArea || 0)) {
    return ElMessage.warning('面积上限需大于面积下限')
  }
  ruleSaving.value = true
  try {
    const res = await createPriceRule({
      ruleName: name,
      workType: Number(newRule.workType),
      unitPrice: Number(newRule.price),
      minArea: Number(newRule.minArea || 0),
      maxArea: newRule.maxArea,
      status: 0
    })
    ElMessage.success(res.message)
    addOpen.value = false
    await loadRules()
  } catch (error) {
    const msg = error?.payload?.msg || error?.message || '未知错误'
    if (/403|无权限|Forbidden|权限/i.test(msg)) {
      ElMessage.error('当前账号无「新增单价规则」权限（agri:pricingRule:add）：' + msg)
    } else {
      ElMessage.error('新增单价规则失败：' + msg)
    }
  } finally {
    ruleSaving.value = false
  }
}
async function removeRule(row) {
  if (!row?.id || ruleRemovingId.value) return
  try {
    await ElMessageBox.confirm(
      `确认删除单价规则「${row.name}」？后端执行的是物理删除且不可恢复。若只是暂停使用，请改用「编辑 → 状态：停用」。`,
      '删除单价规则',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  ruleRemovingId.value = row.id
  try {
    const res = await removePriceRules(row.id)
    ElMessage.success(res.message)
    await loadRules()
  } catch (error) {
    const msg = error?.payload?.msg || error?.message || '未知错误'
    if (/403|无权限|Forbidden|权限/i.test(msg)) ElMessage.error('当前账号无「删除单价规则」权限（agri:pricingRule:remove）：' + msg)
    else ElMessage.error('删除单价规则失败：' + msg)
  } finally {
    ruleRemovingId.value = ''
  }
}
/** 导出后端结算单（Excel 流），文件名优先取 Content-Disposition */
async function exportStatement(row) {
  if (!canExportStatements.value) return ElMessage.warning('当前角色无权导出结算单（仅管理员与财务）')
  // 导出接口按结算单 Long 主键定位，不能用业务单号 settlementNo
  const id = row?.settlementId || row?.raw?.id
  if (!id) return ElMessage.warning('缺少结算单记录ID')
  if (exportingId.value) return
  exportingId.value = String(id)
  try {
    const { blob, filename } = await exportSettlementFile(id)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = filename
    a.click()
    URL.revokeObjectURL(url)
    ElMessage.success('结算单已导出')
  } catch (error) {
    const msg = error?.payload?.msg || error?.message || '未知错误'
    if (/403|无权限|Forbidden|权限/i.test(msg)) ElMessage.error('当前账号无「结算单导出」权限（agri:settlement:export）：' + msg)
    else ElMessage.error('结算单导出失败：' + msg)
  } finally {
    exportingId.value = ''
  }
}
function downloadCsv(rows, filename) {
  const csv = '\uFEFF' + rows.map((r) => r.map((c) => `"${String(c).replace(/"/g, '""')}"`).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
function exportCsv() {
  if (!canExportStatements.value) return ElMessage.warning('当前角色无权导出结算数据（仅管理员与财务）')
  const rows = [
    ['结算单号', '机手手机号', '周期', '作业面积(亩)', '结算金额(元)', '状态'],
    ...statements.value.map((s) => [s.id, s.phoneNumber || '', s.period, s.area !== null && s.area !== undefined ? s.area : '', s.amount !== null && s.amount !== undefined ? s.amount : '', statusLabel(s.statusRaw)])
  ]
  downloadCsv(rows, `结算单_当前页_${new Date().toISOString().slice(0, 10)}.csv`)
  ElMessage.success(`已导出当前页 ${rows.length - 1} 条结算记录`)
}
</script>

<style scoped>
.settlement-stats :deep(.stat-value) { font-size: clamp(21px, 1.85vw, 28px); font-variant-numeric: tabular-nums; }
@media (max-width: 1380px) {
  .settlement-stats { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 700px) {
  .settlement-stats { grid-template-columns: minmax(0, 1fr); }
}
.panel-pager { padding: 4px 14px 10px; }
.warn { color: var(--amber-600); }
.row-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
.formula { margin-top: 14px; padding: 12px 14px; border-radius: 10px; background: var(--surface-2); border: 1px solid var(--border); }
.formula-title { font-size: 12px; font-weight: 650; margin-bottom: 7px; }
.formula-line { display: flex; justify-content: space-between; padding: 4px 0; font-size: 12px; color: var(--text-2); }
.formula-line.total { margin-top: 4px; padding-top: 7px; border-top: 1px solid var(--border); color: var(--text-1); font-weight: 650; font-size: 13px; }
</style>
