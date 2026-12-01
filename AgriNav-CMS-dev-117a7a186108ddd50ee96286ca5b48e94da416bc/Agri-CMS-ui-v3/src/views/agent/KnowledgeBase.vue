<template>
  <div class="page" v-loading="loading">
    <PageHeader
      title="Agent 知识库管理"
      code="AI-CENTER"
      group="AI 智能体"
      desc="知识切片来自后端 Elasticsearch 索引（/knowledge/*）。检索与问答均由后端返回，前端不做角色过滤、不计算相似度。"
    >
      <template #actions>
        <el-button :icon="Refresh" @click="refreshAll">刷新</el-button>
        <el-tooltip content="后端未提供文档上传接口" placement="bottom">
          <span><el-button type="primary" :icon="Upload" disabled>上传文档</el-button></span>
        </el-tooltip>
      </template>
    </PageHeader>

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
        <div class="kb-filter">
          <div class="seg">
            <button v-for="c in categoryOptions" :key="c" :class="{ active: category === c }" @click="category = c">{{ c }}</button>
          </div>
          <el-input v-model="keyword" size="small" placeholder="搜索标题或正文" clearable style="width: 200px" :prefix-icon="Search" />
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
            <div class="panel-sub">检索：GET /knowledge/search · 回答：GET /knowledge/ask</div>
          </div>
        </div>
        <div class="kb-test-body">
          <el-input v-model="query" type="textarea" :rows="3" placeholder="例如：质量不达标如何扣减？" />
          <div class="kb-actions">
            <el-button type="primary" size="small" :loading="searching" @click="doSearch">检索切片</el-button>
            <el-button size="small" disabled title="权限、计费和限流契约尚未确认">生成回答（暂不可用）</el-button>
          </div>
          <div class="hint" style="font-size: 10.5px; margin-top: 6px">
            命中切片由后端返回；后端不提供相似度分数，本页不展示评分。「生成回答」的权限、计费与限流契约尚未确认，当前不发起模型请求。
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
      :sub="faqError
        ? 'GET /knowledge/faq/list 加载失败'
        : `共 ${faqs.length} 条 · 来源 GET /knowledge/faq/list · 后端最多返回 500 条 · 只读`"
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
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Refresh, Search, Upload } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getKnowledge, searchKnowledge, getKnowledgeFaqs } from '@/services/api'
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
const filteredFaqs = computed(() => {
  const k = faqKeyword.value.trim()
  return faqs.value.filter(
    (f) =>
      (faqCategory.value === '全部' || f.category === faqCategory.value) &&
      (!k || f.question.includes(k) || f.answer.includes(k) || f.keywords.some((w) => w.includes(k)))
  )
})

const categories = computed(() => [...new Set(docs.value.map((d) => d.category).filter(Boolean))])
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

function refreshAll() {
  load()
  loadFaqs()
}

function openFaq(row) {
  currentFaq.value = row
  faqOpen.value = true
}

onMounted(() => {
  load()
  loadFaqs()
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
