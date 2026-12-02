/**
 * 轻量 Markdown → rich-text HTML。
 * 只覆盖大模型回复里常见的语法：标题、加粗、行内代码、无序/有序列表、分隔线、段落。
 * 不使用第三方库，避免给 App 端增加体积；输出语义化 HTML，配合 mp-html 渲染。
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

const PARAGRAPH = 'margin:8px 0;line-height:1.8;color:#1a2e25;font-size:15px;'
const LIST_ITEM = 'margin:4px 0;line-height:1.8;color:#1a2e25;font-size:15px;'
const HEADING = 'margin:16px 0 8px;font-size:17px;font-weight:700;line-height:1.5;color:#14513d;border-left:4px solid #14513d;padding-left:10px;'
const SECTION = 'margin:16px 0 10px;font-size:16px;font-weight:700;line-height:1.5;color:#14513d;'

/** 任务卡片样式 */
const TASK_CARD = 'margin:12px 0;padding:14px 16px;background:linear-gradient(135deg,#f0f7f4,#e8f2ed);border-radius:14px;border:1px solid rgba(20,81,61,0.15);box-shadow:0 2px 8px rgba(20,81,61,0.08);'
const TASK_TITLE = 'font-weight:700;line-height:1.6;color:#14513d;font-size:16px;margin-bottom:8px;display:block;'
const TASK_META = 'margin-top:4px;font-size:14px;line-height:1.8;color:#4a6358;display:block;'
const TASK_META_LABEL = 'color:#7a8f85;font-weight:500;'

/**
 * 把一条业务记录拆成「标题 + 明细」两层。
 * 大模型的写法不固定，这两种都兼容：
 *   1) F005 大豆地旋耕整地作业 | 兴安镇合作农田A | 60 亩 | 33 元/亩
 *   2) F005 大豆地旋耕整地作业 — 兴安镇合作农田A（贾村），60 亩，33 元/亩
 * 拆不出来时按普通列表项显示。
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
    parts = [hit[1].trim(), ...hit[2].split(/[，,]\s*/).map((p) => p.trim()).filter(Boolean)]
  }
  if (parts.length < 2) return null
  return { title: parts[0], meta: parts.slice(1) }
}

/** 从文本中识别任务编号：农活 F00x 或派单号 DP-yyyymmdd-xxxx */
function matchTaskId(text: string): string | null {
  const dispatch = text.match(/\b(DP-\d{8}-[A-Za-z0-9]+)\b/)
  if (dispatch) return dispatch[1]
  const farmWork = text.match(/\b(F\d{2,4})\b/)
  return farmWork ? farmWork[1] : null
}

/** 渲染任务明细行：把"标签：值"格式美化 */
function renderMetaLine(text: string): string {
  // 匹配"标签：值"或"标签:值"
  const hit = text.match(/^([^：:]+)[：:]\s*(.*)$/)
  if (hit) {
    return `<span style="${TASK_META}"><span style="${TASK_META_LABEL}">${escapeHtml(hit[1])}：</span>${inline(hit[2])}</span>`
  }
  return `<span style="${TASK_META}">${inline(text)}</span>`
}

export interface AnswerBlock {
  kind: 'html' | 'task'
  html?: string
  /** 可点击跳转的任务编号 */
  taskId?: string
  title?: string
  meta?: string[]
}

/** 把回复拆成「普通内容」与「可点击任务卡片」两类区块 */
export function parseAnswerBlocks(markdown: string): AnswerBlock[] {
  const lines = String(markdown || '')
    .replace(/\r\n/g, '\n')
    .split('\n')

  const blocks: AnswerBlock[] = []

  // 任务卡片缓冲：有序列表项（含任务编号）+ 后续无序列表项 = 一个完整任务卡片
  let taskBuffer: { taskId: string; title: string; meta: string[] } | null = null
  // 普通列表缓冲
  let listBuffer: { ordered: boolean; items: string[] } | null = null

  const flushTask = () => {
    if (!taskBuffer) return
    blocks.push({ kind: 'task', taskId: taskBuffer.taskId, title: taskBuffer.title, meta: taskBuffer.meta })
    taskBuffer = null
  }

  const flushList = () => {
    if (!listBuffer || listBuffer.items.length === 0) { listBuffer = null; return }
    // 有序列表保留原始编号，不用 <ol> 自动编号（避免被无序列表打断后重新编号）
    const html = listBuffer.items.join('')
    blocks.push({ kind: 'html', html })
    listBuffer = null
  }

  const flushAll = () => { flushTask(); flushList() }

  for (const raw of lines) {
    const line = raw.replace(/\s+$/, '')
    if (!line.trim()) { flushAll(); continue }

    const heading = line.match(/^\s*#{1,6}\s+(.*)$/)
    if (heading) {
      flushAll()
      blocks.push({ kind: 'html', html: `<div style="${HEADING}">${inline(heading[1])}</div>` })
      continue
    }

    // 整行加粗视为小节标题
    const section = line.trim().match(/^\*\*(.+)\*\*$/)
    if (section) {
      flushAll()
      blocks.push({ kind: 'html', html: `<div style="${SECTION}">${inline(section[1])}</div>` })
      continue
    }

    if (/^\s*(-{3,}|\*{3,})\s*$/.test(line)) {
      flushAll()
      blocks.push({
        kind: 'html',
        html: '<div style="height:1px;background:rgba(20,81,61,0.15);margin:14px 0;"></div>'
      })
      continue
    }

    const bullet = line.match(/^\s*[-*•]\s+(.*)$/)
    const ordered = line.match(/^\s*(\d+)[.、)]\s+(.*)$/)

    if (ordered) {
      // 有序列表项：检查是否含任务编号
      const content = ordered[2]
      const taskId = matchTaskId(content)
      const record = splitRecord(content)

      if (taskId) {
        // 含任务编号 → 开始新的任务卡片
        flushAll()
        // 去掉标题里的 markdown 加粗符号 **...**
        const cleanTitle = (record?.title || content).replace(/\*\*([^*]+)\*\*/g, '$1').trim()
        taskBuffer = {
          taskId,
          title: cleanTitle,
          meta: record?.meta || []
        }
      } else {
        // 普通有序列表项
        flushTask()
        if (!listBuffer || !listBuffer.ordered) flushList()
        if (!listBuffer) listBuffer = { ordered: true, items: [] }
        const num = ordered[1]
        listBuffer.items.push(`<div style="${LIST_ITEM}"><span style="color:#14513d;font-weight:600;margin-right:6px;">${num}.</span>${inline(content)}</div>`)
      }
      continue
    }

    if (bullet) {
      // 无序列表项：如果有任务卡片缓冲，归入任务卡片作为明细
      const content = bullet[1]
      if (taskBuffer) {
        taskBuffer.meta.push(content)
      } else {
        // 普通无序列表项
        if (!listBuffer || listBuffer.ordered) flushList()
        if (!listBuffer) listBuffer = { ordered: false, items: [] }
        listBuffer.items.push(`<div style="${LIST_ITEM}"><span style="color:#14513d;margin-right:6px;">•</span>${inline(content)}</div>`)
      }
      continue
    }

    // 普通段落
    flushAll()
    blocks.push({ kind: 'html', html: `<div style="${PARAGRAPH}">${inline(line.trim())}</div>` })
  }
  flushAll()

  return blocks
}

export function markdownToHtml(markdown: string): string {
  return parseAnswerBlocks(markdown)
    .map((block) => {
      if (block.kind === 'html') return block.html || ''
      return (
        `<div style="${TASK_CARD}">` +
        `<span style="${TASK_TITLE}">${inline(block.title || '')}</span>` +
        (block.meta || []).map(renderMetaLine).join('') +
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
