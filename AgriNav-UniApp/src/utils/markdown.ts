/**
 * 轻量 Markdown → rich-text HTML。
 * 只覆盖大模型回复里常见的语法：标题、加粗、行内代码、无序/有序列表、分隔线、段落。
 * 不使用第三方库，避免给 App 端增加体积；输出内联样式，保证 App 与 H5 表现一致。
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
      '<span style="background:rgba(20,81,61,0.08);border-radius:4px;padding:0 4px;font-size:14px;">$1</span>'
    )
    .replace(/\*\*([^*]+)\*\*/g, '<span style="font-weight:700;">$1</span>')
    .replace(/__([^_]+)__/g, '<span style="font-weight:700;">$1</span>')
}

const PARAGRAPH = 'margin:3px 0;line-height:1.75;'
const LIST_ITEM = 'margin:3px 0 3px 2px;line-height:1.7;'
const HEADING = 'margin:10px 0 4px;font-size:16px;font-weight:800;line-height:1.5;'
const SECTION = 'margin:12px 0 6px;font-size:16px;font-weight:800;line-height:1.5;color:#14513d;'
const ITEM = 'margin:8px 0;padding:10px 12px;background:rgba(20,81,61,0.05);border-radius:10px;'
const ITEM_TITLE = 'font-weight:700;line-height:1.55;'
const ITEM_META = 'margin-top:4px;font-size:13px;line-height:1.7;color:#5f7168;'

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

function renderListItem(marker: string, content: string): string {
  const record = splitRecord(content)
  if (!record) {
    return `<div style="${LIST_ITEM}">${marker}${inline(content)}</div>`
  }
  return (
    `<div style="${ITEM}">` +
    `<div style="${ITEM_TITLE}">${marker}${inline(record.title)}</div>` +
    `<div style="${ITEM_META}">${inline(record.meta.join(' · '))}</div>` +
    `</div>`
  )
}

/** 从文本中识别任务编号：农活 F00x 或派单号 DP-yyyymmdd-xxxx */
function matchTaskId(text: string): string | null {
  const dispatch = text.match(/\b(DP-\d{8}-[A-Za-z0-9]+)\b/)
  if (dispatch) return dispatch[1]
  const farmWork = text.match(/\b(F\d{2,4})\b/)
  return farmWork ? farmWork[1] : null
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
  for (const raw of lines) {
    const line = raw.replace(/\s+$/, '')
    if (!line.trim()) continue

    const heading = line.match(/^\s*#{1,6}\s+(.*)$/)
    if (heading) {
      blocks.push({ kind: 'html', html: `<div style="${HEADING}">${inline(heading[1])}</div>` })
      continue
    }

    // 整行加粗视为小节标题（大模型常用 **我认领的任务** 这种写法）
    const section = line.trim().match(/^\*\*(.+)\*\*$/)
    if (section) {
      blocks.push({ kind: 'html', html: `<div style="${SECTION}">${inline(section[1])}</div>` })
      continue
    }

    if (/^\s*(-{3,}|\*{3,})\s*$/.test(line)) {
      blocks.push({
        kind: 'html',
        html: '<div style="height:1px;background:rgba(20,81,61,0.12);margin:8px 0;"></div>'
      })
      continue
    }

    const bullet = line.match(/^\s*[-*•]\s+(.*)$/)
    const ordered = line.match(/^\s*(\d+)[.、)]\s+(.*)$/)
    if (bullet || ordered) {
      const content = bullet ? bullet[1] : ordered![2]
      const record = splitRecord(content)
      const taskId = matchTaskId(record?.title || content)
      if (record && taskId) {
        blocks.push({ kind: 'task', taskId, title: record.title, meta: record.meta })
      } else {
        blocks.push({ kind: 'html', html: renderListItem(bullet ? '• ' : `${ordered![1]}. `, content) })
      }
      continue
    }

    blocks.push({ kind: 'html', html: `<div style="${PARAGRAPH}">${inline(line.trim())}</div>` })
  }

  return blocks
}

export function markdownToHtml(markdown: string): string {
  return parseAnswerBlocks(markdown)
    .map((block) => {
      if (block.kind === 'html') return block.html || ''
      return (
        `<div style="${ITEM}">` +
        `<div style="${ITEM_TITLE}">• ${inline(block.title || '')}</div>` +
        `<div style="${ITEM_META}">${inline((block.meta || []).join(' · '))}</div>` +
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
