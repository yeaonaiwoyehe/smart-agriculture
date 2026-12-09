/**
 * 轻量 Markdown → rich-text HTML。
 * 只覆盖大模型回复里常见的语法：标题、加粗、行内代码、无序/有序列表、分隔线、段落。
 * 不使用第三方库，避免给 App 端增加体积；输出语义化 HTML，配合 mp-html 渲染。
 *
 * 任务列表会被识别成结构化卡片（编号 + 标题 + 地块/面积/单价/金额/截止），
 * 由页面用原生 <view> 渲染，比纯文本列表更整齐。
 */

function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
}

function inline(text: string): string {
  return escapeHtml(text)
    .replace(
      /`([^`]+)`/g,
      '<code style="background:rgba(20,81,61,0.08);border-radius:4px;padding:1px 6px;font-size:13px;color:#c2410c;">$1</code>'
    )
    .replace(/\*\*([^*]+)\*\*/g, '<strong style="color:#14513d;font-weight:700;">$1</strong>')
    .replace(/__([^_]+)__/g, '<strong style="color:#14513d;font-weight:700;">$1</strong>')
}

const PARAGRAPH = 'margin:10px 0;line-height:1.85;color:#1a2e25;font-size:15px;'
const LIST_ITEM =
  'margin:6px 0;line-height:1.8;color:#1a2e25;font-size:15px;padding-left:18px;text-indent:-18px;'
const ORDERED_ITEM =
  'margin:6px 0;line-height:1.8;color:#1a2e25;font-size:15px;padding-left:24px;text-indent:-24px;'
const HEADING =
  'margin:18px 0 10px;font-size:17px;font-weight:700;line-height:1.5;color:#14513d;border-left:4px solid #14513d;padding-left:10px;'
/** 小节标题（**可接任务** 这种整行加粗）：带一个绿色圆点 */
const SECTION = 'margin:20px 0 6px;font-size:16px;font-weight:700;line-height:1.5;color:#14513d;'

/** 任务卡片样式（markdownToHtml 输出时使用） */
const TASK_CARD =
  'margin:14px 0;padding:16px 16px 14px;background:#ffffff;border-radius:16px;border:1px solid rgba(20,81,61,0.14);box-shadow:0 2px 10px rgba(20,81,61,0.06);'
const TASK_TITLE = 'font-weight:700;line-height:1.55;color:#10231b;font-size:16px;display:block;'
const TASK_META = 'margin-top:6px;font-size:14px;line-height:1.7;color:#4a6358;display:block;'
const TASK_META_LABEL = 'color:#8a9c93;font-weight:500;'

export type TaskFieldKind = 'location' | 'area' | 'price' | 'amount' | 'deadline' | 'receipt' | 'other'

export interface TaskField {
  kind: TaskFieldKind
  label: string
  value: string
}

export interface AnswerBlock {
  kind: 'html' | 'task'
  html?: string
  /** 可点击跳转的任务编号 */
  taskId?: string
  /** 卡片左上角编号（如 F006 / DP-20261122-A1） */
  taskCode?: string
  /** 去掉编号后的任务名 */
  title?: string
  /** 结构化明细（按展示顺序） */
  fields?: TaskField[]
  /** 右上角状态标签：可接单 / 已认领 */
  badge?: string
}

/** UUID 形式的农活主键（后端 farm_work.id），识别后用于卡片跳转，但不直接展示 */
const UUID_RE = /\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b/

function isUuid(text: string): boolean {
  return UUID_RE.test(text)
}

/** 从文本中识别任务编号：农活 F00x / 派单号 DP-yyyymmdd-xxxx / 农活 UUID */
function matchTaskId(text: string): string | null {
  const dispatch = text.match(/\b(DP-\d{8}-[A-Za-z0-9]+)\b/)
  if (dispatch) return dispatch[1]
  const farmWork = text.match(/\b(F\d{2,4})\b/)
  if (farmWork) return farmWork[1]
  const uuid = text.match(UUID_RE)
  return uuid ? uuid[0] : null
}

function matchReceipt(text: string): string | null {
  const m = text.match(/\b(RC-\d{8}-[A-Za-z0-9]+)\b/)
  return m ? m[1] : null
}

/**
 * 判断整行是否是任务标题行（模型常把「大豆地旋耕整地作业（工单号 F005）」单独写一行）。
 * 限定：含任务编号，且以编号开头，或整行较短并出现「作业/任务/农活」字样，
 * 避免正文里顺带提到编号时被误判成卡片。
 */
function isTaskTitleLine(text: string): boolean {
  const code = matchTaskId(text)
  if (!code) return false
  const plain = text.replace(/\*\*/g, '').replace(/^[-*•]\s*/, '').trim()
  if (plain.startsWith(code)) return true
  return plain.length <= 42 && /(作业|任务|农活)/.test(plain)
}

/** 按分隔符切分，但忽略括号内的分隔符（地块名里的（xx区xx镇）不拆开） */
function splitTopLevel(text: string, seps: RegExp): string[] {
  const out: string[] = []
  let depth = 0
  let buf = ''
  for (const ch of text) {
    if (ch === '（' || ch === '(') depth += 1
    else if (ch === '）' || ch === ')') depth = Math.max(0, depth - 1)
    if (depth === 0 && seps.test(ch)) {
      if (buf.trim()) out.push(buf.trim())
      buf = ''
      continue
    }
    buf += ch
  }
  if (buf.trim()) out.push(buf.trim())
  return out
}

/**
 * 把一条业务记录拆成「标题 + 明细」两层。
 * 大模型的写法不固定，这几种都兼容：
 *   1) F005 大豆地旋耕整地作业 | 兴安镇合作农田A | 60 亩 | 33 元/亩
 *   2) F005 大豆地旋耕整地作业 — 兴安镇合作农田A（贾村），60 亩，33 元/亩
 * 拆不出来时当普通标题处理。
 */
function splitRecord(content: string): { title: string; meta: string[] } | null {
  let parts: string[]
  if (/[|｜]/.test(content)) {
    parts = content
      .split(/\s*[|｜]\s*/)
      .map((p) => p.trim())
      .filter(Boolean)
  } else {
    const hit = content.match(/^(.+?)\s+[—–-]{1,2}\s+(.+)$/)
    if (!hit) return null
    parts = [hit[1].trim(), ...splitTopLevel(hit[2], /[，,；;]/)]
  }
  if (parts.length < 2) return null
  return { title: parts[0], meta: parts.slice(1) }
}

/** 拆出"正文 +（括号备注）" */
function splitNote(text: string): { main: string; note: string } {
  const m = text.match(/^(.*?)[（(]([^）)]*)[）)]\s*$/)
  if (m) return { main: m[1].trim(), note: m[2].trim() }
  return { main: text.trim(), note: '' }
}

/** 一行明细归类：地点 / 面积 / 单价 / 金额 / 截止 / 回执 / 其它 */
function classifyField(raw: string): TaskField {
  const text = raw.replace(/\*\*/g, '').replace(/^[-*•]\s*/, '').trim()
  const { main } = splitNote(text)

  if (/^(截止|最晚)/.test(main)) {
    return { kind: 'deadline', label: '截止', value: main.replace(/^(截止时间|截止|最晚)[：:\s]*/, '') }
  }
  if (/^单价/.test(main) || /^[\d.]+\s*元\s*\/\s*亩$/.test(main)) {
    return { kind: 'price', label: '单价', value: main.replace(/^单价[：:\s]*/, '') }
  }
  if (/^(预计|合计|总额)/.test(main)) {
    return { kind: 'amount', label: '预计', value: main.replace(/^(预计金额|预计收入|预计|合计|总额)[：:\s]*/, '') }
  }
  if (/^[\d.]+\s*亩$/.test(main) || /^面积[：:]/.test(main)) {
    return { kind: 'area', label: '面积', value: main.replace(/^面积[：:\s]*/, '') }
  }
  // 整行只是回执号
  const onlyReceipt = matchReceipt(main)
  if (onlyReceipt && /^[（(]?已认领|回执/.test(text)) {
    return { kind: 'receipt', label: '回执号', value: onlyReceipt }
  }
  if (/[镇乡村]|地块|农田|农场|片区|园区/.test(main)) {
    // 地点保留括号里的详细地址，去掉「地块：」这类前缀
    return { kind: 'location', label: '地块', value: text.replace(/^(地块|地点|位置)[：:\s]*/, '') }
  }
  return { kind: 'other', label: '', value: main }
}

interface RawTask {
  taskId: string
  rawTitle: string
  metas: string[]
}

/** 把原始任务缓冲组装成可直接渲染的结构化卡片 */
function assembleTask(task: RawTask): AnswerBlock {
  const code = matchTaskId(task.rawTitle) || task.taskId
  let title = task.rawTitle.replace(/\*\*/g, '').replace(/\s+/g, ' ').trim()
  // 去掉标题开头的编号（编号单独显示为 chip）
  if (title.indexOf(code) === 0) {
    title = title.slice(code.length).replace(/^[\s:：、.·\-—]+/, '')
  }
  // 去掉标题尾部的「（工单 F005）」「（工单号 F005）」备注，编号已在 chip 展示
  if (code) {
    title = title
      .replace(new RegExp(`[（(]\\s*(?:工单号?|任务号?)\\s*${code}\\s*[）)]`), '')
      .trim()
  }
  if (!title) title = '作业任务'

  // 标题尾部重复的作业类型括号（"水稻收割作业（水稻收割）"）去掉，避免卡片标题啰嗦
  title = title.replace(/[（(]([^）)]{2,12})[）)]\s*$/, (whole, inner: string) =>
    title.replace(whole, '').includes(inner) ? '' : whole
  ).trim()
  if (!title) title = '作业任务'

  // 标题里也可能带明细（"F005 xxx — 地块，面积"拆分失败时）
  const allText = [...task.metas]
  // 复合明细行拆分：「面积：60 亩，单价 38 元/亩，预计金额 2280 元」一行含多类信息
  const expandedText: string[] = []
  for (const raw of allText) {
    const plain = raw.replace(/\*\*/g, '').trim()
    if (/^面积[：:]/.test(plain) && /(单价|金额)/.test(plain)) {
      expandedText.push(...splitTopLevel(plain, /[，,]/))
      continue
    }
    expandedText.push(raw)
  }
  const fields: TaskField[] = []
  const seen = new Set<TaskFieldKind>()
  let badge = ''
  let location = ''

  for (const raw of expandedText) {
    const f = classifyField(raw)
    if (f.kind === 'location') {
      if (!location) location = f.value
      continue
    }
    // 状态（已认领/可接单）由卡片右上角标签呈现，不再作为明细行重复展示
    if (f.kind === 'other' && /^状态[：:]/.test(f.value)) continue
    if (seen.has(f.kind)) continue
    seen.add(f.kind)
    fields.push(f)
  }

  // 回执号常跟在「截止 xx（已认领，回执号 RC-xxx）」里，上面按截止归类后会丢掉，这里全局补一次
  if (!seen.has('receipt')) {
    const receipt = matchReceipt(allText.join(' '))
    if (receipt) {
      seen.add('receipt')
      fields.push({ kind: 'receipt', label: '回执号', value: receipt })
    }
  }

  // 地点置顶，其余按 面积 → 单价 → 预计 → 截止 → 回执 → 其它
  const order: TaskFieldKind[] = ['area', 'price', 'amount', 'deadline', 'receipt', 'other']
  fields.sort((a, b) => order.indexOf(a.kind) - order.indexOf(b.kind))
  const ordered = location
    ? [{ kind: 'location' as TaskFieldKind, label: '地块', value: location }, ...fields]
    : fields

  const joined = `${title} ${allText.join(' ')}`
  if (/已认领|已接单|已接下|已领取/.test(joined)) badge = '已认领'
  else if (/可接|可认领|待认领|未认领/.test(joined)) badge = '可接单'

  return {
    kind: 'task',
    taskId: code,
    // UUID 主键只用于跳转，不在卡片上展示，避免一长串乱码影响阅读
    taskCode: isUuid(code) ? '' : code,
    title,
    fields: ordered,
    badge
  }
}

/** 把回复拆成「普通内容」与「可点击任务卡片」两类区块 */
export function parseAnswerBlocks(markdown: string): AnswerBlock[] {
  const lines = String(markdown || '')
    .replace(/\r\n/g, '\n')
    .split('\n')

  const blocks: AnswerBlock[] = []

  // 任务卡片缓冲：列表项（含任务编号）+ 后续子列表项 = 一张完整任务卡片
  let taskBuffer: RawTask | null = null
  // 普通列表缓冲
  let listBuffer: { ordered: boolean; items: string[] } | null = null

  const flushTask = () => {
    if (!taskBuffer) return
    blocks.push(assembleTask(taskBuffer))
    taskBuffer = null
  }

  const flushList = () => {
    if (!listBuffer || listBuffer.items.length === 0) {
      listBuffer = null
      return
    }
    // 有序列表保留原始编号，不用 <ol> 自动编号（避免被无序列表打断后重新编号）
    blocks.push({ kind: 'html', html: listBuffer.items.join('') })
    listBuffer = null
  }

  const flushAll = () => {
    flushTask()
    flushList()
  }

  const startTask = (content: string) => {
    flushAll()
    const record = splitRecord(content)
    taskBuffer = {
      taskId: matchTaskId(content) as string,
      rawTitle: (record?.title || content).replace(/\*\*/g, '').trim(),
      metas: record?.meta ? [...record.meta] : []
    }
  }

  for (const raw of lines) {
    const line = raw.replace(/\s+$/, '')
    if (!line.trim()) {
      flushAll()
      continue
    }

    const heading = line.match(/^\s*#{1,6}\s+(.*)$/)
    if (heading) {
      flushAll()
      blocks.push({ kind: 'html', html: `<div style="${HEADING}">${inline(heading[1])}</div>` })
      continue
    }

    // 整行加粗视为小节标题；若含任务编号，则作为任务卡片标题处理（模型常用「**任务名（工单 F005）**」+ 列表明细的写法）
    const section = line.trim().match(/^\*\*(.+)\*\*$/)
    if (section) {
      if (matchTaskId(section[1])) {
        startTask(section[1])
        continue
      }
      flushAll()
      blocks.push({
        kind: 'html',
        html: `<div style="${SECTION}"><span style="display:inline-block;width:6px;height:6px;border-radius:50%;background:#1c6a4f;margin-right:8px;vertical-align:middle;"></span>${inline(
          section[1]
        )}</div>`
      })
      continue
    }

    if (/^\s*(-{3,}|\*{3,})\s*$/.test(line)) {
      flushAll()
      blocks.push({
        kind: 'html',
        html: '<div style="height:1px;background:rgba(20,81,61,0.12);margin:16px 0;"></div>'
      })
      continue
    }

    const bullet = line.match(/^\s*[-*•]\s+(.*)$/)
    const ordered = line.match(/^\s*(\d+)[.、)]\s+(.*)$/)

    if (ordered) {
      const content = ordered[2]
      if (matchTaskId(content)) {
        startTask(content)
      } else {
        // 普通有序列表项
        flushTask()
        if (!listBuffer || !listBuffer.ordered) flushList()
        if (!listBuffer) listBuffer = { ordered: true, items: [] }
        const num = ordered[1]
        listBuffer.items.push(
          `<div style="${ORDERED_ITEM}"><span style="color:#14513d;font-weight:700;margin-right:6px;">${num}.</span>${inline(
            content
          )}</div>`
        )
      }
      continue
    }

    if (bullet) {
      const content = bullet[1]
      if (matchTaskId(content)) {
        // 列表项本身带任务编号 → 新卡片（"我的任务"常写成单条 bullet）
        startTask(content)
      } else if (taskBuffer) {
        // 子列表项 → 归入当前任务卡片的明细
        taskBuffer.metas.push(content)
      } else {
        if (!listBuffer || listBuffer.ordered) flushList()
        if (!listBuffer) listBuffer = { ordered: false, items: [] }
        listBuffer.items.push(
          `<div style="${LIST_ITEM}"><span style="display:inline-block;width:6px;height:6px;border-radius:50%;background:#9fb3a9;margin-right:10px;vertical-align:middle;"></span>${inline(
            content
          )}</div>`
        )
      }
      continue
    }

    // 普通段落：若整行是任务标题（含任务编号），同样转成卡片，避免模型换写法后退化成长文本列表
    const trimmedLine = line.trim()
    if (isTaskTitleLine(trimmedLine)) {
      startTask(trimmedLine)
      continue
    }

    // 普通段落
    flushAll()
    blocks.push({ kind: 'html', html: `<div style="${PARAGRAPH}">${inline(trimmedLine)}</div>` })
  }
  flushAll()

  return blocks
}

function renderFieldHtml(field: TaskField): string {
  if (field.kind === 'location') {
    return `<span style="${TASK_META}">${escapeHtml(field.value)}</span>`
  }
  return `<span style="${TASK_META}"><span style="${TASK_META_LABEL}">${escapeHtml(
    field.label
  )}：</span>${escapeHtml(field.value)}</span>`
}

export function markdownToHtml(markdown: string): string {
  return parseAnswerBlocks(markdown)
    .map((block) => {
      if (block.kind === 'html') return block.html || ''
      return (
        `<div style="${TASK_CARD}">` +
        `<span style="${TASK_TITLE}">${inline(block.title || '')}</span>` +
        (block.fields || []).map(renderFieldHtml).join('') +
        `</div>`
      )
    })
    .join('')
}

/** 纯文本版本，用于会话列表预览等不需要排版的场景 */
export function markdownToPlain(markdown: string): string {
  return String(markdown || '')
    .replace(/^\s*#{1,6}\s+/gm, '')
    .replace(/^\s*[-*•]\s+/gm, '')
    .replace(/^\s*(\d+)[.、)]\s+/gm, '')
    .replace(/\s*[|｜]\s*/g, ' · ')
    .replace(/\*\*([^*]+)\*\*/g, '$1')
    .replace(/__([^_]+)__/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/\s*\n+\s*/g, ' ')
    .trim()
}
