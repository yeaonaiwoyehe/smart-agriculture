<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="Agent 知识库管理"
      desc="知识切片检索与管理"
    >
      <template #actions>
        <el-button :icon="Refresh" @click="refreshAll">刷新</el-button>
        <el-tooltip v-if="!canUploadKnowledge" content="仅管理员可上传文档" placement="bottom">
          <span><el-button type="primary" :icon="Upload" disabled>上传文档</el-button></span>
        </el-tooltip>
        <el-button v-else type="primary" :icon="Upload" @click="openUpload">上传文档</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="!canUseKnowledge" type="warning" :closable="false" show-icon class="mt-3"
      title="当前账号没有可用的 CMS 角色权限"
      description="知识库仅对管理员、片区负责人、财务人员开放；自学习队列与 AI 草稿仅对管理员开放。" />

    <el-alert v-if="loadError" type="error" :closable="false" show-icon class="mt-3" :title="loadError.message">
      <template #default><el-button size="small" @click="load">重试</el-button></template>
    </el-alert>

    <div class="grid cols-4 mt-3">
      <StatCard label="知识切片" :value="loadError ? '—' : sliceCount" unit="段" icon="Files"
        :foot="statsTotal === null ? '来自 /knowledge/list 实际条数' : '与 /knowledge/stats 一致'" />
      <StatCard label="来源文档" :value="loadError ? '—' : docCount" unit="份" icon="Collection"
        foot="按 docId 去重" />
      <StatCard label="知识分类" :value="loadError ? '—' : categories.length" unit="类" icon="Files" tone="blue"
        foot="来自切片 category 字段" />
      <StatCard label="检索命中" :value="hits.length" unit="段" icon="Search" tone="amber"
        foot="最近一次检索返回的切片数" />
    </div>

    <div class="kb-grid mt-3">
      <PanelCard title="知识切片" :sub="`共 ${filteredDocs.length} 段 · 后端未提供文档级版本与权限维护接口`" flush>
        <div class="kb-filter kb-slice-filter">
          <div class="seg">
            <button v-for="c in categoryOptions" :key="c" :class="{ active: category === c }" @click="category = c">{{ c }}</button>
          </div>
          <el-input v-model="keyword" size="small" placeholder="搜索标题或正文" clearable :prefix-icon="Search" />
        </div>
        <el-table :data="filteredDocs" size="small" height="440">
          <el-table-column label="文档" min-width="210">
            <template #default="{ row }">
              <div class="doc-name">
                <div class="doc-icon"><el-icon :size="14"><Document /></el-icon></div>
                <div style="min-width: 0">
                  <div class="cell-main" style="font-size: 12px">{{ row.title }}</div>
                  <div class="cell-sub">{{ row.docId }} · {{ row.source || '未标注来源' }}</div>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="category" label="分类" width="116" />
          <el-table-column label="切片" width="66" align="right"><template #default="{ row }"><span class="mono" style="font-size: 11px">#{{ row.chunkNo }}</span></template></el-table-column>
          <el-table-column label="字数" width="70" align="right"><template #default="{ row }"><span class="num">{{ row.contentSize }}</span></template></el-table-column>
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }"><el-button link type="primary" size="small" @click="openChunk(row)">查看片段</el-button></template>
          </el-table-column>
        </el-table>
      </PanelCard>

      <div class="card kb-test">
        <div class="panel-head">
          <div>
            <div class="panel-title"><span class="dot" />知识检索与问答</div>
          </div>
        </div>
        <div class="kb-test-body">
          <el-input v-model="query" type="textarea" :rows="3" placeholder="例如：质量不达标如何扣减？" />
          <div class="kb-actions">
            <el-button type="primary" size="small" :loading="searching" @click="doSearch">检索切片</el-button>
          </div>

          <div v-if="hits.length" class="kb-hits">
            <div class="hint" style="font-size: 10.5px; margin-bottom: 6px">命中 {{ hits.length }} 段切片</div>
            <div v-for="(h, i) in hits" :key="h.id || i" class="kb-hit">
              <div class="kb-hit-head">
                <span>{{ h.title }}</span>
                <span class="mono hint" style="font-size: 9.5px">#{{ h.chunkNo }}</span>
              </div>
              <div class="kb-hit-clause">{{ h.docId }} · {{ h.category }}</div>
              <div class="kb-hit-text">{{ h.content }}</div>
            </div>
          </div>
          <div v-else-if="searched" class="empty" style="padding: 24px 6px; font-size: 11.5px">
            后端未返回命中切片（可能知识库尚未建索引，或该问题没有匹配条款）。
          </div>
        </div>
      </div>
    </div>

    <PanelCard
      title="常见问题标准话术"
      :sub="faqError ? '加载失败' : `共 ${faqs.length} 条`"
      flush
      class="mt-3"
    >
      <div class="kb-filter">
        <div class="seg">
          <button v-for="c in faqCategoryOptions" :key="c" :class="{ active: faqCategory === c }" @click="faqCategory = c">{{ c }}</button>
        </div>
        <el-input v-model="faqKeyword" size="small" placeholder="搜索问题、话术或关键词" clearable style="width: 220px" :prefix-icon="Search" />
        <span class="hint" style="font-size: 10.5px; margin-left: auto">
          后端为固定话术，无新增/编辑/发布接口；重建索引需管理员权限且会写库，本页不提供入口。
        </span>
      </div>
      <div v-loading="faqLoading" element-loading-text="加载常见问题话术…" class="faq-wrap">
        <el-alert v-if="faqError" type="error" :closable="false" show-icon :title="faqError.message">
          <template #default><el-button size="small" @click="loadFaqs">重试</el-button></template>
        </el-alert>
        <el-table
          v-else
          :data="filteredFaqs"
          size="small"
          height="360"
          :empty-text="faqs.length ? '当前筛选条件下没有匹配的话术' : '后端 /knowledge/faq/list 未返回话术（索引可能为空，需管理员重建）'"
        >
          <el-table-column label="编号" width="104">
            <template #default="{ row }"><span class="mono" style="font-size: 11px">{{ row.faqId || '—' }}</span></template>
          </el-table-column>
          <el-table-column prop="category" label="分类" width="112" />
          <el-table-column label="标准问题" min-width="240">
            <template #default="{ row }">
              <div class="cell-main" style="font-size: 12px">{{ row.question }}</div>
              <div class="cell-sub">话术 {{ row.answerSize }} 字</div>
            </template>
          </el-table-column>
          <el-table-column label="检索关键词" min-width="180">
            <template #default="{ row }">
              <span v-if="!row.keywords.length" class="hint" style="font-size: 10.5px">后端未配置关键词</span>
              <span v-for="k in row.keywords" :key="k" class="tag no-dot gray" style="font-size: 10px; margin: 0 4px 2px 0">{{ k }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }"><el-button link type="primary" size="small" @click="openFaq(row)">查看话术</el-button></template>
          </el-table-column>
        </el-table>
      </div>
    </PanelCard>

    <PanelCard
      title="自学习管理（RAG 闭环）"
      :sub="learningError ? '加载失败' : `共 ${learning.length} 条`"
      flush
      class="mt-3"
    >
      <div class="kb-filter">
        <div class="seg">
          <button
            v-for="s in learningStatusOptions"
            :key="s.value"
            :class="{ active: learningStatusFilter === s.value }"
            @click="learningStatusFilter = s.value"
          >{{ s.label }}</button>
        </div>
        <span class="hint" style="font-size: 10.5px; margin-left: auto">
          待生成草稿 {{ learningStats.PENDING }} · 待审核 {{ learningStats.DRAFTED }} · 已入库 {{ learningStats.APPROVED }} · 已驳回 {{ learningStats.REJECTED }} · 累计提问 {{ learningStats.totalAsk }} 次
        </span>
        <template v-if="draftEnabled">
          <el-select
            v-model="draftLimit"
            size="small"
            style="width: 92px; margin-left: 10px"
            :disabled="draftLoading"
            aria-label="每批生成条数"
          >
            <el-option v-for="n in DRAFT_LIMIT_OPTIONS" :key="n" :label="`${n} 条/批`" :value="n" />
          </el-select>
          <el-button
            type="primary"
            size="small"
            style="margin-left: 8px"
            :loading="draftLoading"
            :disabled="draftBlocked"
            @click="openDraftConfirm"
          >{{ draftLoading ? '生成中…' : 'AI 生成草稿' }}</el-button>
        </template>
      </div>
      <div v-loading="learningLoading" element-loading-text="加载自学习队列…" class="faq-wrap">
        <el-alert v-if="learningError" type="error" :closable="false" show-icon :title="learningError.message">
          <template #default><el-button size="small" @click="loadLearning">重试</el-button></template>
        </el-alert>
        <el-alert
          v-if="draftNotice"
          :type="draftNotice.type"
          :closable="true"
          show-icon
          :title="draftNotice.title"
          style="margin: 0 0 10px"
          @close="draftNotice = null"
        >
          <template #default>
            <el-button v-if="draftNotice && draftNotice.verify" size="small" style="margin-top: 4px" @click="clearDraftVerify">解除守卫（需风险确认）</el-button>
          </template>
        </el-alert>
        <el-alert
          v-if="reviewNotice"
          :type="reviewNotice.type"
          :closable="true"
          show-icon
          :title="reviewNotice.title"
          style="margin: 0 0 10px"
          @close="reviewNotice = null"
        />
        <el-table
          v-if="!learningError"
          :data="displayedLearning"
          size="small"
          height="360"
          :empty-text="learning.length
            ? '当前筛选条件下没有匹配的记录'
            : '后端 /learning/list 未返回记录（知识问答尚未产生未命中问题，或运行库尚未建表）'"
        >
          <el-table-column label="未命中问题原文" min-width="240">
            <template #default="{ row }">
              <div class="cell-main" style="font-size: 12px">{{ row.question }}</div>
              <div class="cell-sub">首次收集 {{ row.createTime || '—' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="提问次数" width="90" align="right" sortable :sort-method="(a, b) => b.askCount - a.askCount">
            <template #default="{ row }"><span class="num">{{ row.askCount }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="96">
            <template #default="{ row }">
              <el-tag :type="learningStatusMeta(row.status).type" size="small" effect="light">
                {{ learningStatusMeta(row.status).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="草稿分类" width="112">
            <template #default="{ row }">
              <span v-if="row.draftCategory" style="font-size: 11.5px">{{ row.draftCategory }}</span>
              <span v-else class="hint" style="font-size: 10.5px">未生成</span>
            </template>
          </el-table-column>
          <el-table-column label="草稿" width="80">
            <template #default="{ row }">
              <span v-if="row.draftQuestion" class="hint" style="font-size: 10.5px">已生成</span>
              <span v-else class="hint" style="font-size: 10.5px">—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="92" fixed="right">
            <template #default="{ row }"><el-button link type="primary" size="small" @click="openLearning(row)">查看详情</el-button></template>
          </el-table-column>
        </el-table>
        <div v-if="learningTruncated" class="hint" style="font-size: 10.5px; padding: 6px 2px 0">
          记录共 {{ learning.length }} 条，当前仅展示前 {{ LEARNING_DISPLAY_LIMIT }} 条（按后端返回顺序）；请用状态过滤缩小范围。
        </div>
      </div>
    </PanelCard>

    <el-dialog v-model="uploadVisible" title="上传知识文档" width="560px" :close-on-click-modal="false" destroy-on-close>
      <el-form label-width="88px">
        <el-form-item label="选择文件" required>
          <div style="width: 100%">
            <input ref="uploadInput" type="file" accept=".txt,.md,.markdown,.docx,.doc,.pdf" style="display: none" @change="onUploadFilePicked" />
            <el-button :icon="Upload" @click="uploadInput?.click()">选择文件</el-button>
            <span class="hint" style="margin-left: 8px">{{ uploadFileName || '支持 .txt / .md / .docx / .doc / .pdf，单文件不超过 10MB' }}</span>
          </div>
        </el-form-item>
        <el-form-item label="文档标题" required>
          <el-input v-model="uploadForm.title" maxlength="100" show-word-limit placeholder="默认取文件名，可修改" />
        </el-form-item>
        <el-form-item label="知识分类" required>
          <el-select v-model="uploadForm.category" filterable allow-create default-first-option style="width: 100%" placeholder="选择或输入分类">
            <el-option v-for="c in uploadCategoryOptions" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="来源说明">
          <el-input v-model="uploadForm.source" maxlength="120" placeholder="如：《田野通农机作业管理办法》第三章；默认“上传文档”" />
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" show-icon
        title="上传后自动解析正文、按约 400 字切片并加入知识检索；编号自动生成（KB-xxx），可在知识切片列表与检索中立即查看。" />
      <template #footer>
        <el-button @click="uploadVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="submitUpload">上传并入库</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="faqOpen" :title="`常见问题话术 · ${currentFaq?.faqId || ''}`" size="520px">
      <div v-if="currentFaq">
        <div class="hint" style="font-size: 11px; margin-bottom: 8px">
          {{ currentFaq.faqId }} · {{ currentFaq.category }} · 话术 {{ currentFaq.answerSize }} 字
        </div>
        <div class="strong" style="font-size: 13px; margin-bottom: 6px">{{ currentFaq.question }}</div>
        <div style="margin-bottom: 10px">
          <span v-if="!currentFaq.keywords.length" class="hint" style="font-size: 10.5px">后端未配置关键词</span>
          <span v-for="k in currentFaq.keywords" :key="k" class="tag no-dot gray" style="font-size: 10px; margin: 0 4px 2px 0">{{ k }}</span>
        </div>
        <div class="kb-content">{{ currentFaq.answer || '后端未返回标准话术正文' }}</div>
      </div>
    </el-drawer>

    <el-drawer v-model="chunkOpen" :title="`切片详情 · ${currentChunk?.title || ''}`" size="520px">
      <div v-if="currentChunk">
        <div class="hint" style="font-size: 11px; margin-bottom: 8px">
          {{ currentChunk.docId }} · {{ currentChunk.category }} · {{ currentChunk.source || '未标注来源' }} · 切片 #{{ currentChunk.chunkNo }}
        </div>
        <div class="kb-content">{{ currentChunk.content || '后端未返回切片正文' }}</div>
      </div>
    </el-drawer>

    <el-drawer v-model="learningOpen" :title="`自学习记录 · ${currentLearning?.id || ''}`" size="560px">
      <div v-if="currentLearning">
        <div class="hint" style="font-size: 11px; margin-bottom: 8px">
          状态：{{ learningStatusMeta(currentLearning.status).label }} · 提问 {{ currentLearning.askCount }} 次 · 首次收集 {{ currentLearning.createTime || '—' }}
        </div>
        <div class="strong" style="font-size: 13px; margin-bottom: 4px">未命中问题原文</div>
        <div class="kb-content" style="margin-bottom: 12px">{{ currentLearning.question || '—' }}</div>
        <template v-if="currentLearning.draftQuestion || currentLearning.draftAnswer">
          <div class="strong" style="font-size: 13px; margin-bottom: 4px">
            大模型草稿{{ currentLearning.draftCategory ? `（建议分类：${currentLearning.draftCategory}）` : '' }}
          </div>
          <div class="kb-content" style="margin-bottom: 10px"><b>标准问题：</b>{{ currentLearning.draftQuestion || '—' }}</div>
          <div class="kb-content" style="margin-bottom: 10px"><b>标准答案：</b>{{ currentLearning.draftAnswer || '—' }}</div>
        </template>
        <el-alert v-else type="info" :closable="false" show-icon title="该记录尚未生成草稿（状态为待处理，需管理员触发草稿生成后才会产生草稿内容）。" style="margin-bottom: 12px" />
        <template v-if="currentLearning.status === 'APPROVED' || currentLearning.status === 'REJECTED'">
          <div class="hint" style="font-size: 11px">
            {{ currentLearning.status === 'APPROVED'
              ? `已入库${currentLearning.docId ? ` · 知识编号 ${currentLearning.docId}` : ''}`
              : '已驳回，未写入知识库' }}{{ currentLearning.reviewBy ? ` · 审核人 ${currentLearning.reviewBy}` : '' }}{{ currentLearning.reviewTime ? ` · ${currentLearning.reviewTime}` : '' }}
          </div>
        </template>
        <template v-if="currentLearning && canReviewRow(currentLearning)">
          <div style="margin-top: 12px; display: flex; gap: 8px">
            <el-button
              type="primary"
              size="small"
              :loading="reviewLoadingId === currentLearning.id"
              @click="approveLearning(currentLearning)"
            >通过入库</el-button>
            <el-button type="danger" plain size="small" :disabled="!!reviewLoadingId" @click="rejectLearning(currentLearning)">驳回</el-button>
          </div>
          <div class="hint" style="font-size: 10.5px; margin-top: 6px">
            审核仅对待审核状态记录开放：通过入库会写入数据库与 ES 知识索引并产生少量 embedding 费用，终态不可撤销；驳回需填写原因，不写入知识库。
          </div>
        </template>
        <div class="hint" style="font-size: 10.5px; margin-top: 10px">
          草稿生成（POST /learning/draft）与人工审核（approve / reject）均为真实写接口，仅管理员可见：生成入口在列表上方；审核入口在草稿内容下方，仅对待审核状态记录开放。审核通过写入数据库与 ES 知识切片索引（真实 embedding 调用，可产生少量费用）；驳回仅记录原因，不写入知识库。
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { Refresh, Search, Upload } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getKnowledge, searchKnowledge, uploadKnowledgeDocument, getKnowledgeFaqs, getLearningQueue, generateLearningDrafts, approveLearningDraft, rejectLearningDraft } from '@/services/api'
import { isAdminUser, isSuperAdmin, isAdminRole, isTeamLeader, isFinance } from '@/stores/permission'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import PanelCard from '@/components/PanelCard.vue'

const docs = ref([])
const statsTotal = ref(null)
const loading = ref(false)
const loadError = ref(null)
const category = ref('全部')
const keyword = ref('')
const query = ref('')
const hits = ref([])
const searching = ref(false)
const searched = ref(false)
const chunkOpen = ref(false)
const currentChunk = ref(null)

// ===== 上传知识文档（管理员，POST /knowledge/upload） =====
const uploadVisible = ref(false)
const uploadInput = ref(null)
const uploadFile = ref(null)
const uploadFileName = ref('')
const uploading = ref(false)
const uploadForm = reactive({ title: '', category: '平台使用', source: '' })
const UPLOAD_EXTS = ['.txt', '.md', '.markdown', '.docx', '.doc', '.pdf']
const canUploadKnowledge = computed(() => isAdminUser() || isAdminRole())

// 常见问题标准话术（GET /knowledge/faq/list，只读）
const faqs = ref([])
const faqLoading = ref(false)
const faqError = ref(null)
const faqCategory = ref('全部')
const faqKeyword = ref('')
const faqOpen = ref(false)
const currentFaq = ref(null)

const faqCategories = computed(() => [...new Set(faqs.value.map((f) => f.category).filter(Boolean))])
const faqCategoryOptions = computed(() => ['全部', ...faqCategories.value])

// ===== 自学习队列（GET /learning/list，只读，S14.28D） =====
// 后端真实状态：PENDING(待生成草稿) / DRAFTED(待审核) / APPROVED(已入库) / REJECTED(已驳回)
const LEARNING_STATUS_META = {
  PENDING: { label: '待生成草稿', type: 'warning' },
  DRAFTED: { label: '待审核', type: 'primary' },
  APPROVED: { label: '已入库', type: 'success' },
  REJECTED: { label: '已驳回', type: 'info' }
}
const learningStatusOptions = [
  { label: '全部', value: '全部' },
  { label: '待生成草稿', value: 'PENDING' },
  { label: '待审核', value: 'DRAFTED' },
  { label: '已入库', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' }
]
// 非分页全量返回，前端限制展示条数并明确提示总数（不虚构服务端分页）
const LEARNING_DISPLAY_LIMIT = 100

const learning = ref([])
const learningLoading = ref(false)
const learningError = ref(null)
const learningStatusFilter = ref('全部')
const learningOpen = ref(false)
const currentLearning = ref(null)

const learningStatusMeta = (status) =>
  LEARNING_STATUS_META[status] || { label: status || '未知状态', type: 'info' }

const filteredLearning = computed(() =>
  learningStatusFilter.value === '全部'
    ? learning.value
    : learning.value.filter((r) => r.status === learningStatusFilter.value)
)
const displayedLearning = computed(() => filteredLearning.value.slice(0, LEARNING_DISPLAY_LIMIT))
const learningTruncated = computed(() => filteredLearning.value.length > LEARNING_DISPLAY_LIMIT)

// 学习处理统计：各状态条数与累计提问次数。这是处理量口径，不是问答正确率/命中率。
const learningStats = computed(() => {
  const stats = { PENDING: 0, DRAFTED: 0, APPROVED: 0, REJECTED: 0, totalAsk: 0 }
  for (const r of learning.value) {
    if (stats[r.status] !== undefined) stats[r.status] += 1
    stats.totalAsk += Number(r.askCount) || 0
  }
  return stats
})

/**
 * 自学习队列加载：独立 loading/error，失败不影响知识切片与 FAQ 区。
 * 失败时清空列表并保留错误原因，不使用示例数据兜底。
 */
async function loadLearning() {
  // 非 admin 不请求 /learning/list（后端 admin-only，BE 侧无注解但按 PRD 口径前端收敛）
  if (!draftEnabled) {
    learning.value = []
    learningError.value = null
    return
  }
  learningLoading.value = true
  learningError.value = null
  try {
    learning.value = await getLearningQueue()
  } catch (err) {
    learning.value = []
    learningError.value = err instanceof Error ? err : new Error('自学习队列加载失败')
  } finally {
    learningLoading.value = false
  }
}

function openLearning(row) {
  currentLearning.value = row
  learningOpen.value = true
}

// ===== AI 草稿生成（POST /learning/draft，S14.28G；守卫加固 S14.28G-2） =====
// 真实调用 DeepSeek 大模型，产生实际 API 费用并修改记录状态（运行态尚未验证）。
// 后端无幂等/并发锁，前端守卫只能降低风险、不能彻底解决后端并发问题：
// 「管理员门禁 + 二次确认 + loading 防重 + localStorage 跨标签页任务守卫 + 结果待确认锁定」。
// 超时/网络异常/HTTP 5xx/业务 500 一律视为「结果待确认」，重新拉取队列不代表后端任务已结束。
const DRAFT_LIMIT_OPTIONS = [1] // S14.28G-2：单次生成数量暂时限制为 1 条（后端整批同步执行，批量会显著放大超时与重复提交风险）
const DRAFT_GUARD_KEY = 'learning_draft_guard'
const DRAFT_TIMEOUT_MS = 180000 // 与 api.js 生成请求超时保持一致（不擅自延长）
const draftEnabled = isAdminUser()

// S14.53C-7B（FE-3）页面级门禁：
// ① 知识切片/FAQ 检索属共享知识资源，admin / team_leader / finance 三类 CMS 角色均可浏览
//   （对应 Agent 工具 T01/T08 等的知识读取能力），未知角色与角色未加载 fail-closed。
// ② 自学习队列 /learning/list、AI 草稿、草稿审核为 admin 专属（后端 LearningController 仅
//   放行 admin）；非 admin 不发起该请求，避免 403 噪音。draftEnabled 原有按钮门禁保持不变。
const canUseKnowledge = computed(() => isAdminUser() || isTeamLeader() || isFinance())
const draftLimit = ref(1)
const draftLoading = ref(false)
const draftNeedsVerify = ref(false)
const draftNotice = ref(null) // { type, title, verify }

// PENDING 为 0（无可处理记录）、生成中、结果待确认时均禁止再次提交
const draftBlocked = computed(
  () => draftLoading.value || draftNeedsVerify.value || learningStats.value.PENDING === 0
)

/* ---------- localStorage 任务守卫（刷新/重进恢复 + 多标签页共享） ----------
 * 仅是前端本地标记，不是任务 ID、不查询后端状态；存清失败（如隐私模式）时静默降级为页内锁定。 */
function readDraftGuard() {
  try {
    const raw = window.localStorage.getItem(DRAFT_GUARD_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    return parsed && Number.isFinite(Number(parsed.startedAt)) ? parsed : null
  } catch {
    return null
  }
}
function saveDraftGuard(verify) {
  try {
    window.localStorage.setItem(
      DRAFT_GUARD_KEY,
      JSON.stringify({ startedAt: Date.now(), verify: !!verify })
    )
  } catch { /* 隐私模式等写入失败时降级为仅页内状态 */ }
}
function clearDraftGuard() {
  try {
    window.localStorage.removeItem(DRAFT_GUARD_KEY)
  } catch { /* 同上 */ }
}
function formatGuardTime(startedAt) {
  const ts = Number(startedAt)
  if (!Number.isFinite(ts)) return '未知时间'
  return new Date(ts).toLocaleString()
}

/** 错误分类（S14.28G-2）：区分「明确发生在后端执行前」与「可能已进入执行/结果不确定」。
 * guard: 'clear' = 请求未进入生成执行，可安全清除守卫；
 *        'keep'  = 后端可能仍在执行或结果不确定，保持待确认锁定。 */
function classifyDraftError(err) {
  if (err?.timeout) {
    return { guard: 'keep', verify: true, type: 'warning', title: '生成结果待确认：前端等待超时，后端任务可能仍在执行。重新拉取队列不代表任务已结束，提交保持锁定' }
  }
  const codeNum = Number(err?.code)
  if (err?.status && Number(err.status) >= 500) {
    return { guard: 'keep', verify: true, type: 'warning', title: `生成结果待确认：网关/服务端返回 ${err.status}，后端可能已部分执行。重新拉取队列不代表任务已结束，提交保持锁定` }
  }
  if (!err?.status && !Number.isFinite(codeNum)) {
    return { guard: 'keep', verify: true, type: 'warning', title: '生成结果待确认：网络连接异常或响应格式异常，请求可能已到达后端。重新拉取队列不代表任务已结束，提交保持锁定' }
  }
  if (codeNum === 403) {
    // RuoYi 权限拒绝发生在 Controller 方法执行之前，未产生生成动作与费用
    return { guard: 'clear', verify: false, type: 'error', title: '无权限：草稿生成仅限管理员（后端返回 403）。请求在进入生成执行前被拒绝，无记录变更' }
  }
  if (codeNum === 401) {
    return { guard: 'clear', verify: false, type: 'error', title: '登录状态已过期（后端返回 401），请求未进入生成执行' }
  }
  if (codeNum === 400) {
    return { guard: 'clear', verify: false, type: 'error', title: '请求被后端拒绝（400 参数/请求校验失败），发生在生成执行前，无记录变更' }
  }
  if (Number.isFinite(codeNum)) {
    // 业务 500 等可能是后端执行过程中抛出的异常，记录状态不确定，不能当作安全可解除的失败
    return { guard: 'keep', verify: true, type: 'warning', title: `后端返回业务错误（code=${codeNum}）：可能发生在生成执行过程中，记录状态不确定。提交保持锁定，请核对队列后决定是否解除` }
  }
  return { guard: 'keep', verify: true, type: 'warning', title: '生成结果待确认：响应异常，提交保持锁定' }
}

/** 手动解除守卫：必须二次风险确认，且不得声称解除代表后端任务已结束。 */
async function clearDraftVerify() {
  const guard = readDraftGuard()
  const startedAtText = guard ? formatGuardTime(guard.startedAt) : '未知时间'
  try {
    await ElMessageBox.confirm(
      `解除守卫仅代表您已核对学习队列，<b>不代表后端任务已结束</b>。<br>若上一笔请求仍在执行，再次提交可能产生<b>重复的模型 API 费用</b>，并<b>覆盖</b>刚生成的草稿内容。<br>上次请求发起时间：${startedAtText}。建议等待一段时间后再操作。`,
      '解除待确认守卫 · 风险确认',
      { confirmButtonText: '我已知晓风险，解除', cancelButtonText: '保持锁定', type: 'warning', dangerouslyUseHTMLString: true }
    )
  } catch {
    return
  }
  draftNeedsVerify.value = false
  draftNotice.value = null
  clearDraftGuard()
}

async function openDraftConfirm() {
  if (!draftEnabled || draftLoading.value || draftNeedsVerify.value) return
  // 多标签页守卫：存在未决守卫（可能来自另一标签页或刷新前的请求）时直接锁定并阻止提交
  const existingGuard = readDraftGuard()
  if (existingGuard) {
    draftNeedsVerify.value = true
    draftNotice.value = {
      verify: true,
      type: 'warning',
      title: `检测到一笔未决的草稿生成请求（发起于 ${formatGuardTime(existingGuard.startedAt)}）：后端可能仍在执行或结果未知，提交已锁定。请核对队列后按需解除守卫`
    }
    return
  }
  const pending = learningStats.value.PENDING
  try {
    await ElMessageBox.confirm(
      `将真实调用 DeepSeek 大模型，为待处理问题生成 FAQ 草稿，并产生实际 API 费用。<br>本次处理 <b>${draftLimit.value}</b> 条（当前待生成 ${pending} 条）；成功后记录转为「待审核」，失败保留待处理。<br>后端无幂等机制，请勿在其他标签页或页面并发提交。`,
      'AI 生成草稿 · 二次确认',
      { confirmButtonText: '确认生成', cancelButtonText: '取消', type: 'warning', dangerouslyUseHTMLString: true }
    )
  } catch {
    return
  }
  // 确认通过后、发起请求前先持久化守卫：刷新/重进/其他标签页都能看到未决请求
  saveDraftGuard(false)
  draftLoading.value = true
  draftNotice.value = null
  try {
    const res = await generateLearningDrafts(draftLimit.value)
    clearDraftGuard()
    const allFailed = res.success === 0
    draftNotice.value = {
      verify: false,
      type: allFailed ? 'warning' : 'success',
      title: allFailed
        ? `草稿生成结束：成功 0 条、失败 ${res.fail} 条（失败记录保留待处理，可再次发起）`
        : res.message || `草稿生成完成：成功 ${res.success} 条、失败 ${res.fail} 条`
    }
    if (allFailed) {
      ElMessage.warning(`本次没有草稿生成成功（失败 ${res.fail} 条）`)
    } else {
      ElMessage.success(`草稿生成完成：成功 ${res.success} 条、失败 ${res.fail} 条`)
    }
  } catch (err) {
    const c = classifyDraftError(err)
    draftNotice.value = c
    if (c.guard === 'clear') {
      // 明确发生在后端执行前的失败：清除守卫，允许正常重试
      clearDraftGuard()
    } else {
      // 超时/网络/5xx/业务 500：保持待确认锁定
      draftNeedsVerify.value = true
      saveDraftGuard(true)
    }
    if (!c.verify) ElMessage.error(c.title)
  } finally {
    // 先完成学习队列刷新，再解除 loading（刷新不代表后端任务结束，仅同步已回写的变化）
    await loadLearning()
    draftLoading.value = false
  }
}

// 多标签页共享守卫：另一标签页写入守卫时，本页同步进入锁定
function handleDraftStorageEvent(e) {
  if (e.key !== DRAFT_GUARD_KEY || !e.newValue) return
  draftNeedsVerify.value = true
  draftNotice.value = {
    verify: true,
    type: 'warning',
    title: '检测到其他标签页发起了草稿生成请求：后端可能仍在执行或结果未知，本页提交已锁定'
  }
}

function restoreDraftGuardOnMount() {
  const guard = readDraftGuard()
  if (!guard) return
  draftNeedsVerify.value = true
  draftNotice.value = {
    verify: true,
    type: 'warning',
    title: `检测到一笔未决的草稿生成请求（发起于 ${formatGuardTime(guard.startedAt)}）：刷新或重新进入页面不会解除锁定；后端可能仍在执行或结果未知，请核对队列后按需解除守卫`
  }
}

// ===== 草稿人工审核（approve / reject，S14.28I） =====
// approve：写 DB（APPROVED + KB-AL 编号）+ 写 ES 知识索引（真实 embedding 调用）；reject：纯 DB 更新。
// 后端 requireDrafted 状态门禁保证重复提交必返回业务错误；前端以 loading 防重 + 二次确认降低误操作。
// 审核成功后刷新自学习队列与知识切片列表，以真实 GET 返回为准，不在前端伪造状态。
const reviewLoadingId = ref('') // 当前正在审核的记录 id（防重复点击）
const reviewNotice = ref(null) // { type, title }

const canReviewRow = (row) => draftEnabled && row?.status === 'DRAFTED'

/** 审核错误分类：区分「后端可能已执行、结果不确定」与「明确失败」。
 * approve 超时时 ES/DB 可能已写入，但重试是安全的（后端状态门禁 + ES 同 _id 覆盖），故无需持久锁定，仅提示核对。 */
function classifyReviewError(err, actionText) {
  const codeNum = Number(err?.code)
  if (err?.timeout) {
    return { type: 'warning', title: `${actionText}结果待确认：前端等待超时，后端可能已执行写入，请刷新队列核对实际状态后再决定是否重试（重试受后端状态门禁保护）` }
  }
  if (err?.status && Number(err.status) >= 500) {
    return { type: 'warning', title: `${actionText}结果待确认：服务端/网关返回 ${err.status}，请刷新队列核对实际状态后再决定是否重试` }
  }
  if (!err?.status && !Number.isFinite(codeNum)) {
    return { type: 'warning', title: `${actionText}结果待确认：网络连接异常，请求可能已到达后端，请刷新队列核对实际状态` }
  }
  if (codeNum === 403) {
    return { type: 'error', title: '无权限：审核操作仅限管理员（后端返回 403），未产生变更' }
  }
  if (codeNum === 401) {
    return { type: 'error', title: '登录状态已过期，请重新登录后再操作（未产生变更）' }
  }
  if (Number.isFinite(codeNum)) {
    return { type: 'error', title: `${actionText}失败：${err?.message || '后端返回业务错误'}` }
  }
  return { type: 'warning', title: `${actionText}结果待确认：响应异常，请刷新队列核对实际状态` }
}

/** 审核成功后的双列表刷新：自学习队列 + 知识切片，均以真实 GET 返回为准。
 * 返回 false 表示某个刷新失败（不误报审核失败，由调用方提示）。 */
async function refreshAfterReview() {
  await loadLearning()
  await load()
  // 同步抽屉中的记录快照：以刷新后的真实数据为准，按钮随状态自动消失
  if (currentLearning.value) {
    const fresh = learning.value.find((r) => r.id === currentLearning.value.id)
    if (fresh) currentLearning.value = fresh
  }
  if (learningError.value || loadError.value) {
    reviewNotice.value = { type: 'warning', title: '审核操作已成功，但页面数据刷新失败，请手动刷新页面核对实际状态' }
    ElMessage.warning('审核操作已成功，但页面数据刷新失败')
    return false
  }
  return true
}

/** 审核明确失败（未产生变更或已被他人处理）时也刷新队列，让用户看到真实状态。 */
async function refreshQueueQuietly() {
  try {
    await loadLearning()
  } catch { /* 刷新失败不覆盖审核结果提示 */ }
}

async function approveLearning(row) {
  if (!canReviewRow(row) || reviewLoadingId.value) return
  try {
    await ElMessageBox.confirm(
      `审核通过后将对以下记录执行入库：<br>① 状态变为「已入库」，<b>终态不可撤销</b>（无恢复接口）；<br>② 真实写入<b>数据库</b>并写入 <b>ES 知识切片索引</b>，分配知识编号（来源标注「自学习入库」），上方「知识切片」区将可见；<br>③ 生成语义向量会真实调用阿里云百炼 embedding 接口，可能产生<b>少量 API 费用</b>。<br><br>记录：${row.question}`,
      '审核通过 · 入库二次确认',
      { confirmButtonText: '确认入库', cancelButtonText: '取消', type: 'warning', dangerouslyUseHTMLString: true }
    )
  } catch {
    return
  }
  reviewLoadingId.value = row.id
  reviewNotice.value = null
  try {
    const res = await approveLearningDraft(row.id)
    const refreshed = await refreshAfterReview()
    if (refreshed) {
      reviewNotice.value = { type: 'success', title: `${res.message}（知识切片列表已刷新，可在上方「知识切片」区查看新切片）` }
      ElMessage.success('审核通过，已写入知识库')
    }
  } catch (err) {
    const c = classifyReviewError(err, '审核通过')
    reviewNotice.value = c
    if (c.type === 'error') ElMessage.error(c.title)
    await refreshQueueQuietly()
  } finally {
    reviewLoadingId.value = ''
  }
}

async function rejectLearning(row) {
  if (!canReviewRow(row) || reviewLoadingId.value) return
  let reason = ''
  try {
    const { value } = await ElMessageBox.prompt(
      '请填写驳回原因（必填，将记录为审核备注，不会写入知识库）：',
      `驳回草稿 · ${row.question}`,
      {
        confirmButtonText: '确认驳回',
        cancelButtonText: '取消',
        inputPlaceholder: '例如：答案与现行制度不符 / 内容过于简单，不适合入库',
        inputValidator: (v) => (v && v.trim() ? true : '驳回原因不能为空'),
        type: 'warning'
      }
    )
    reason = value
  } catch {
    return
  }
  reviewLoadingId.value = row.id
  reviewNotice.value = null
  try {
    const res = await rejectLearningDraft(row.id, reason)
    const refreshed = await refreshAfterReview()
    if (refreshed) {
      reviewNotice.value = { type: 'success', title: `${res.message}（驳回原因已记录，未写入知识库）` }
      ElMessage.success('已驳回该条草稿')
    }
  } catch (err) {
    const c = classifyReviewError(err, '驳回')
    reviewNotice.value = c
    if (c.type === 'error') ElMessage.error(c.title)
    await refreshQueueQuietly()
  } finally {
    reviewLoadingId.value = ''
  }
}
const filteredFaqs = computed(() => {
  const k = faqKeyword.value.trim()
  return faqs.value.filter(
    (f) =>
      (faqCategory.value === '全部' || f.category === faqCategory.value) &&
      (!k || f.question.includes(k) || f.answer.includes(k) || f.keywords.some((w) => w.includes(k)))
  )
})

const categories = computed(() => [...new Set(docs.value.map((d) => d.category).filter(Boolean))])
const uploadCategoryOptions = computed(() => [...new Set([
  ...categories.value,
  '作业规范', '安全管理', '结算制度', '异常处理', '平台使用', '农技农艺', '平台操作', '政策补贴'
])])
const categoryOptions = computed(() => ['全部', ...categories.value])
// 切片数优先使用后端 /knowledge/stats；统计接口不可用时退回列表实际条数（不伪造）
const sliceCount = computed(() => (statsTotal.value === null ? docs.value.length : statsTotal.value))
const docCount = computed(() => new Set(docs.value.map((d) => d.docId || d.id)).size)
const filteredDocs = computed(() =>
  docs.value.filter(
    (d) =>
      (category.value === '全部' || d.category === category.value) &&
      (!keyword.value || d.title.includes(keyword.value) || d.content.includes(keyword.value))
  )
)

async function load() {
  loading.value = true
  loadError.value = null
  try {
    const data = await getKnowledge()
    docs.value = data.list
    statsTotal.value = data.statsTotal
  } catch (err) {
    // 接口失败保持空态与错误提示，不使用示例文档
    docs.value = []
    statsTotal.value = null
    loadError.value = err instanceof Error ? err : new Error('知识库列表加载失败')
  } finally {
    loading.value = false
  }
}

async function doSearch() {
  if (!canUseKnowledge.value) return ElMessage.warning('当前账号没有可用的 CMS 角色权限')
  if (!query.value.trim()) return ElMessage.warning('请输入要检索的问题')
  searching.value = true
  searched.value = true
  try {
    hits.value = await searchKnowledge(query.value, 4)
  } catch (err) {
    hits.value = []
    ElMessage.error(err?.message || '知识库检索失败：请确认后端 /knowledge/search 可用')
  } finally {
    searching.value = false
  }
}

function openChunk(row) {
  currentChunk.value = row
  chunkOpen.value = true
}

/**
 * 常见问题话术加载：独立 loading/error，FAQ 接口失败不影响知识切片区。
 * 失败时清空列表并保留错误原因，不使用示例话术兜底。
 */
async function loadFaqs() {
  faqLoading.value = true
  faqError.value = null
  try {
    faqs.value = await getKnowledgeFaqs()
  } catch (err) {
    faqs.value = []
    faqError.value = err instanceof Error ? err : new Error('常见问题话术加载失败')
  } finally {
    faqLoading.value = false
  }
}

function openUpload() {
  if (!canUploadKnowledge.value) {
    ElMessage.warning('仅管理员可上传文档')
    return
  }
  uploadForm.title = ''
  uploadForm.category = categories.value.includes('平台使用') ? '平台使用' : (categories.value[0] || '平台使用')
  uploadForm.source = ''
  uploadFile.value = null
  uploadFileName.value = ''
  uploadVisible.value = true
}

function onUploadFilePicked(event) {
  const file = event?.target?.files?.[0] || null
  if (!file) {
    uploadFile.value = null
    uploadFileName.value = ''
    return
  }
  const ext = `.${String(file.name || '').split('.').pop().toLowerCase()}`
  if (!UPLOAD_EXTS.includes(ext)) {
    ElMessage.warning('仅支持 .txt / .md / .docx / .doc / .pdf 文档')
    event.target.value = ''
    return
  }
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.warning('文档不能超过 10MB')
    event.target.value = ''
    return
  }
  uploadFile.value = file
  uploadFileName.value = file.name
  if (!uploadForm.title.trim()) {
    uploadForm.title = file.name.replace(/\.[^.]+$/, '').slice(0, 100)
  }
}

async function submitUpload() {
  if (uploading.value) return
  if (!uploadFile.value) return ElMessage.warning('请选择要上传的文档')
  if (!uploadForm.title.trim()) return ElMessage.warning('请填写文档标题')
  if (!String(uploadForm.category || '').trim()) return ElMessage.warning('请选择知识分类')
  uploading.value = true
  try {
    const result = await uploadKnowledgeDocument({
      file: uploadFile.value,
      title: uploadForm.title.trim(),
      category: String(uploadForm.category).trim(),
      source: uploadForm.source.trim() || '上传文档'
    })
    ElMessage.success(`已上传并加入知识库：${result?.docId || ''} ${result?.title || ''}`.trim())
    uploadVisible.value = false
    await load()
  } catch (err) {
    ElMessage.error(err?.message || '文档上传失败')
  } finally {
    uploading.value = false
  }
}

function refreshAll() {
  if (!canUseKnowledge.value) return
  load()
  loadFaqs()
  loadLearning()
}

function openFaq(row) {
  currentFaq.value = row
  faqOpen.value = true
}

onMounted(() => {
  if (canUseKnowledge.value) {
    load()
    loadFaqs()
    loadLearning()
    restoreDraftGuardOnMount()
    window.addEventListener('storage', handleDraftStorageEvent)
  }
})
onBeforeUnmount(() => {
  window.removeEventListener('storage', handleDraftStorageEvent)
})
</script>

<style scoped>
.kb-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.62fr) minmax(0, 1fr);
  gap: 14px;
}
.kb-filter {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--border);
}
.kb-slice-filter {
  flex-wrap: wrap;
}
.kb-slice-filter .seg {
  max-width: 100%;
  overflow-x: auto;
}
.kb-slice-filter .seg button {
  flex: none;
  white-space: nowrap;
  padding-inline: 6px;
}
.kb-slice-filter .el-input {
  flex: 1 1 160px;
  max-width: 200px;
}
.kb-test {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.kb-test-body {
  padding: 12px 16px 16px;
}
.kb-actions {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}
.kb-answer {
  margin-top: 12px;
  padding: 10px 12px;
  border: 1px solid var(--brand-200, var(--border));
  border-radius: 9px;
  background: var(--brand-50, #f6fbf8);
}
.kb-answer-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
}
.kb-answer-text {
  margin-top: 6px;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--text-2);
  white-space: pre-wrap;
}
.kb-answer-sources {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 8px;
}
.kb-hits {
  margin-top: 12px;
  max-height: 300px;
  overflow-y: auto;
}
.kb-hit {
  padding: 9px 10px;
  border: 1px solid var(--border);
  border-radius: 9px;
  margin-bottom: 7px;
  background: #fff;
}
.kb-hit:hover {
  border-color: var(--brand-300);
}
.kb-hit-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  font-weight: 600;
}
.kb-hit-clause {
  font-size: 10px;
  color: var(--text-3);
  margin-top: 2px;
}
.kb-hit-text {
  font-size: 11px;
  color: var(--text-2);
  line-height: 1.6;
  margin-top: 4px;
  display: -webkit-box;
  -webkit-line-clamp: 4;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.faq-wrap {
  min-height: 180px;
  padding: 10px 14px 14px;
}
.kb-content {
  font-size: 12px;
  line-height: 1.8;
  color: var(--text-2);
  white-space: pre-wrap;
  word-break: break-word;
}
.doc-name {
  display: flex;
  align-items: center;
  gap: 8px;
}
.doc-icon {
  width: 26px;
  height: 26px;
  border-radius: 7px;
  background: var(--brand-50);
  color: var(--brand-600);
  display: grid;
  place-items: center;
  flex: none;
}
</style>
