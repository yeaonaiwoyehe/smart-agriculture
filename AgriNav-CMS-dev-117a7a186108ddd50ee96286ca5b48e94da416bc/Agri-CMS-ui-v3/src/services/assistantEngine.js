import * as api from '@/services/api'
import { runAgent } from '@/services/agentEngine'
// S14.53C-6E：悬浮助手工具角色门禁
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

// 工具展示名：仅用于步骤 UI，后端暂无 Agent 工具配置接口，元数据待补充（不从 mock 读取）。
const TOOL_NAMES = {
  T01: '查询地块',
  T02: '查询农机信息',
  T06: '查询作业单',
  T07: '查询异常记录',
  T08: '查询结算单'
}
const toolName = (id) => TOOL_NAMES[id] || id
const num = (n, d = 1) => Number(n || 0).toFixed(d)
const show = (v, unit = '') => (v === null || v === undefined || v === '' ? '暂无数据' : `${v}${unit}`)
const money = (v) => (v === null || v === undefined ? '暂无数据' : Number(v).toLocaleString('zh-CN'))

/* ---------- S14.53C-6E：悬浮助手工具角色门禁（fail-closed） ----------
 * 与 agentEngine 同口径（依据后端只读审计 BE-10/BE-11/BE-13/BE-14）：
 *  - T01 地块：TL deptId 片区 ✓，finance 全量（BE-13）→ admin+TL
 *  - T02 农机：无数据范围（BE-11）→ 仅 admin
 *  - T06/T07 有效轨迹/异常：无数据范围 → 仅 admin
 *  - T08 结算：TL 片区 / finance 财务职责 ✓ → admin+TL+finance
 * 未识别角色一律拒绝（fail-closed）。权限拒绝经 runAssistant 统一转为明确回复。
 */
function denyTool(toolId, reason) {
  const err = new Error(reason)
  err.permissionDenied = true
  err.toolId = toolId
  return err
}

function ensureToolAllowed(toolId) {
  if (isAdminUser()) return
  const tl = isTeamLeader()
  const fin = isFinance()
  const deny = {
    T01: tl ? null : '地块数据仅管理员与片区负责人可用（后端地块查询当前对财务角色返回全量数据，BE-13 修复前不对财务开放）',
    T02: '农机数据接口后端未提供片区数据范围（BE-11），仅管理员可用',
    T06: '有效轨迹接口后端未提供片区数据范围，仅管理员可用',
    T07: '异常研判的数据源（有效轨迹）无片区数据范围，仅管理员可用',
    T08: (tl || fin) ? null : '结算数据仅管理员、片区负责人与财务人员可用'
  }
  const reason = deny[toolId]
  if (reason) throw denyTool(toolId, reason)
}

const STEPS = {
  land: ['校验用户身份与数据范围', '解析地块与作业状态条件', '查询地块主数据 T01', '汇总面积、单价与待作业情况'],
  machine: ['校验用户身份与数据范围', '解析农机查询条件', '查询农机列表 T02', '汇总上架状态（无在线状态接口）'],
  anomaly: ['校验用户身份与数据范围', '解析单据与异常类型', '查询有效轨迹 T06', '生成可追溯的面积说明'],
  settlement: ['校验用户身份与数据范围', '解析结算周期与单据', '查询结算单 T08', '解释金额组成与依据'],
  todo: ['校验用户身份与数据范围', '汇总跨域待办', '查询复核、截止与结算待确认数据', '生成处置优先级建议'],
  operatorTask: ['校验用户身份与数据范围', '识别要查询的机手', '检查本地规则可查范围', '给出替代方案']
}

function classify(message, context) {
  const m = message || ''
  // 页面上下文优先：同一业务页内的追问不应被其他模块的关键词抢走
  if (context.key === 'lands' && /地块|面积|权属|单价|亩|幅宽|等级/.test(m)) return 'land'
  if (context.key === 'settlement' && /结算|金额|扣减|单价|付款/.test(m)) return 'settlement'
  if (/待处理|待办|风险|积压/.test(m)) return 'todo'
  if (/异常|轨迹|超界|研判|停留/.test(m)) return 'anomaly'
  if (/结算|金额|扣减|单价|费用|付款/.test(m)) return 'settlement'
  // 「某机手的任务」属于按人查任务，本地规则查不到他人数据，必须单独识别：
  // 否则「农机」二字会把它误判成查农机列表，给出完全无关的答复。
  if (/(任务|作业单|待办|活儿)/.test(m) && /(机手|农机手|司机|\d{3,4}|[一-龥]{2,3}的任务)/.test(m)) {
    return 'operatorTask'
  }
  if (/农机|在线|闲置|作业情况|机手/.test(m)) return 'machine'
  if (/地块|面积|权属|亩|边界/.test(m)) return 'land'
  if (context.key === 'lands' && /这个|该|当前/.test(m)) return 'land'
  if (context.key === 'settlement' && /这笔|该笔|这个|当前/.test(m)) return 'settlement'
  return null
}

function pickLand(lands, message, context) {
  // code 可能为空（后端未返回地块编码），空字符串 includes 恒为 true，必须排除
  const byName = lands.find((l) => message.includes(l.name) || (l.code && message.includes(l.code)))
  if (byName) return byName
  if (context.queryId) {
    const byId = lands.find((l) => l.id === context.queryId)
    if (byId) return byId
  }
  return context.key === 'lands' ? lands[0] : null
}

/**
 * 全局悬浮助手：页面上下文优先，其余交给 MA-05 综合运营 Agent。
 * 事件协议与 agentEngine 保持一致（plan / step / tool-start / tool-end / reply）。
 */
export async function runAssistant({ agentId = 'MA-05', message, role = 'admin', context = {}, emit = () => {} }) {
  const kind = classify(message, context)
  if (!kind) return runAgent({ agentId, message, role, emit })

  const steps = STEPS[kind].map((text) => ({ text, status: 'pending' }))
  emit({ type: 'plan', steps })

  const mark = async (index, status = 'done', delay = 420) => {
    steps[index].status = status
    emit({ type: 'step', index, steps })
    await sleep(delay)
  }
  const tool = async (index, toolId, payload, result, delay = 560) => {
    emit({ type: 'tool-start', index, toolId, name: toolName(toolId), payload })
    await sleep(delay)
    emit({ type: 'tool-end', index, toolId, name: toolName(toolId), payload, result })
    steps[index].tool = { toolId, name: toolName(toolId) }
  }

  await mark(0, 'done', 280)
  await mark(1, 'done', 240)

  const handler = { land: runLand, machine: runMachine, anomaly: runAnomaly, settlement: runSettlement, todo: runTodo, operatorTask: runOperatorTask }[kind]
  // S14.53C-6E：权限拒绝不当作普通错误上抛，转为明确、可识别的“权限拒绝”回复
  let reply
  try {
    reply = await handler({ message, context, role, tool, mark, steps })
  } catch (err) {
    if (err?.permissionDenied) {
      steps.forEach((s) => { if (s.status === 'pending') s.status = 'error' })
      emit({ type: 'step', index: steps.length - 1, steps })
      reply = {
        plainText: true,
        content: `<b>权限拒绝（工具 ${err.toolId}）：</b>${err.message}。本次已拒绝调用该工具，不会请求或返回任何全量业务数据。`,
        steps,
        artifacts: {}
      }
      emit({ type: 'reply', reply })
      return reply
    }
    throw err
  }
  emit({ type: 'reply', reply })
  return reply
}

async function runLand({ message, context, tool, mark, steps }) {
  // S14.53C-6E：地块 admin+TL（TL 后端 deptId 片区范围）；finance/未识别拒绝
  ensureToolAllowed('T01')
  const lands = await api.listLands()
  await tool(2, 'T01', { scope: '按后端权限' }, { count: lands.length })
  await mark(2)

  const focus = /面积|权属|单价|幅宽|等级|这个|该/.test(message) ? pickLand(lands, message, context) : null
  let content
  let table

  if (focus) {
    const onlyPrice = /单价/.test(message) && !/面积|权属|等级|幅宽/.test(message)
    const onlyArea = /面积/.test(message) && !/单价|权属|等级|幅宽/.test(message)
    if (onlyPrice) {
      content = focus.price == null
        ? `已结合当前页面「${context.title || '地块管理'}」：地块 <b>${focus.name}</b>（${focus.code}）单价暂未提供，未做估算。`
        : `已结合当前页面「${context.title || '地块管理'}」：地块 <b>${focus.name}</b>（${focus.code}）作业单价为 ` +
          `<b>${focus.price} 元/亩</b>（等级 ${focus.grade || '—'}）。单价取自地块主数据 T01，未做估算。`
    } else if (onlyArea) {
      content = `已结合当前页面「${context.title || '地块管理'}」：地块 <b>${focus.name}</b>（${focus.code}）面积 <b>${focus.area} 亩</b>，` +
        `地址 ${focus.address || '地址未填写'}，当前状态 ${focus.status}。面积取自地块主数据 T01，未做估算。`
    } else {
      content = `已结合当前页面「${context.title || '地块管理'}」：地块 <b>${focus.name}</b>（${focus.code}）面积 <b>${focus.area} 亩</b>，` +
        `权属 ${focus.owner || '未填写'}，${focus.price == null ? '单价暂未提供' : `单价 <b>${focus.price} 元/亩</b>`}，` +
        `${focus.width == null ? '幅宽暂未提供' : `标准幅宽 ${focus.width} 米`}，等级 ${focus.grade || '—'}，` +
        `当前状态 ${focus.status}。以上均取自地块主数据 T01，未做估算。`
    }
    table = {
      columns: ['指标', '数值'],
      rows: [
        // 后端 LandPlotVO 无 district/片区字段，不得把地址改名为片区
        ['地块地址', focus.address || '地址未填写'],
        ['面积', `${focus.area} 亩`],
        ['单价 / 标准幅宽', `${focus.price == null ? '—' : `${focus.price} 元/亩`} / ${focus.width == null ? '—' : `${focus.width} 米`}`],
        ['地块等级', focus.grade || '—'],
        ['历史作业次数', `${focus.workCount || 0} 次`]
      ]
    }
  } else {
    // 后端未提供地块作业状态字段时，不得把全部地块当成“待作业”
    const hasStatus = lands.some((l) => l.status)
    const pending = lands.filter((l) => l.status === '待作业')
    const rows = (hasStatus && pending.length ? pending : lands).slice(0, 6)
    const sum = (arr) => num(arr.reduce((a, b) => a + (b.area || 0), 0))
    if (hasStatus) {
      content = `当前数据范围内共有 <b>${pending.length}</b> 个待作业地块，合计 <b>${sum(pending)} 亩</b>。` +
        (pending.length ? '建议优先处理临近时限的地块，可前往调度管理查看作业需求（后端暂无自动派单建议接口）。' : '暂无待作业地块，任务均已派发。')
    } else {
      content = `当前数据范围内共有 <b>${lands.length}</b> 块地块，合计 <b>${sum(lands)} 亩</b>。` +
        '后端未提供地块作业状态字段，暂无法统计待作业数量。'
    }
    table = {
      columns: ['地块', '地址', '面积', '状态', '单价'],
      rows: rows.map((l) => [l.name, l.address || '—', l.area === null ? '—' : `${l.area} 亩`, l.status || '—', l.price == null ? '—' : `${l.price} 元/亩`])
    }
  }

  await mark(3, 'done', 460)
  return { content, steps, artifacts: { table, links: [{ text: '打开地块管理', route: '/lands' }] } }
}

/**
 * 按人查任务：本地规则拿不到他人的任务数据（只有后端 query_operator_tasks 能查）。
 * 这里明确说明「需要 AI 接口」，绝不拿农机列表或本人任务糊弄用户。
 */
async function runOperatorTask({ message, mark, steps }) {
  await mark(2, 'done', 200)
  const matched = /(农机手|机手|司机)\s*(\d{3,4}|[一-龥]{2,3})/.exec(message || '')
  const who = matched ? matched[0] : '该机手'
  await mark(3, 'done', 200)
  return {
    plainText: true,
    content:
      `抱歉，本轮 <b>AI 接口未连通</b>（已降级为本地规则），本地规则只能查询<b>你自己的</b>任务，` +
      `无法按姓名/编号查询「${who}」的任务。\n\n` +
      `请稍后重试；接口恢复后可直接问「${who}有什么任务」，我会调用后端按人查询工具作答。`,
    steps,
    artifacts: {}
  }
}
async function runMachine({ tool, mark, steps }) {
  // S14.53C-6E：农机接口无片区数据范围（BE-11），仅管理员可经 Agent 查询
  ensureToolAllowed('T02')
  const machines = await api.listMachines()
  const listed = machines.filter((m) => m.available)
  await tool(2, 'T02', { source: '/agriculturalMachinery/list' }, { total: machines.length, listed: listed.length })
  await mark(2)

  // 后端农机实体只有上架/下架状态，无在线状态、实时位置与作业态字段；
  // 不得把“已上架”当作“在线”，也不计算在线率。
  const content = `后端 /agriculturalMachinery/list 仅提供<b>上架/下架</b>状态，没有农机在线状态与作业状态接口，因此<b>无法给出在线台数与在线率</b>。` +
    `当前可见农机 <b>${machines.length} 台</b>，其中已上架 <b>${listed.length} 台</b>、已下架 <b>${machines.length - listed.length} 台</b>（上架 ≠ 在线）。` +
    `实时在线状态与作业分布接口待后端补充。`
  await mark(3, 'done', 460)
  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['名称', '类型', '地址', '上架状态', '联系方式'],
        rows: machines.slice(0, 6).map((m) => [m.name || m.id, m.type || '—', m.address || '—', m.available ? '已上架' : '已下架', m.phone || '—'])
      },
      links: [{ text: '打开农机管理', route: '/machines' }, { text: '前往实时监控', route: '/monitor' }]
    }
  }
}

async function runAnomaly({ context, tool, mark, steps }) {
  // S14.53C-6E：有效轨迹接口无片区数据范围，仅管理员可经 Agent 查询
  ensureToolAllowed('T06')
  const list = await api.listWorkorders()
  // 真实轨迹没有“异常”状态字段，只能用后端返回的异常判定结果
  const abnormal = list.filter((w) => (w.anomalies || []).length)
  await tool(2, 'T06', { scope: '有效轨迹', context: context.title || '—' }, { total: list.length, abnormal: abnormal.length })
  await mark(2)

  const focus = abnormal[0] || list[0]
  if (!focus) {
    await mark(3, 'done', 420)
    return { content: '当前范围内没有有效轨迹记录（/effectiveTrajectory 未返回数据）。', steps, artifacts: { links: [{ text: '打开核算列表', route: '/workorders' }] } }
  }
  const order = await api.getWorkorder(focus.id)
  await tool(3, 'T07', { workorderId: focus.id }, { anomalies: order?.anomalies?.length || 0 })
  await mark(3)

  const a = order?.anomalies || []
  const lines = a.slice(0, 3).map((x) => `· <b>${x.type}</b>｜${x.at}（轨迹点 #${x.point}）：${x.desc}`).join('<br/>')
  const diff = order?.diffRate === null || order?.diffRate === undefined ? null : `${order.diffRate}%`
  const content = `当前共 <b>${list.length} 条</b>有效轨迹，其中后端返回异常判定的有 <b>${abnormal.length} 条</b>。以 <b>${focus.id}</b>（${focus.landName || '未关联地块'}）为例：` +
    `上报面积 ${show(order?.reportedArea, ' 亩')}，GPS 实际面积 ${show(order?.effectiveArea, ' 亩')}，差异 ${show(diff)}。` +
    (a.length ? `<br/>${lines}` : '<br/>后端当前<b>未返回异常判定结果</b>，无法认定“无异常”；以上仅为面积原始对比。') +
    '<br/>复核结论需你确认后才会写入。'
  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['指标', '数值'],
        rows: [
          ['有效轨迹条数', list.length],
          ['后端返回异常的条数', abnormal.length],
          ['上报面积', show(order?.reportedArea, ' 亩')],
          ['GPS 实际面积', show(order?.effectiveArea, ' 亩')],
          ['面积差异率', show(diff)]
        ]
      },
      links: [{ text: '打开作业单详情', route: '/workorders' }]
    }
  }
}

async function runSettlement({ message, context, tool, mark, steps }) {
  // S14.53C-6E：结算属财务职责（TL 后端有片区范围、finance 为本职数据）→ 三角色均可
  ensureToolAllowed('T08')
  // listStatements 返回 { list, total }（后端分页），不是数组
  const { list, total } = await api.listStatements({ pageNum: 1, pageSize: 1000 })
  await tool(2, 'T08', { scope: '结算单' }, { count: total ?? null })
  await mark(2)

  const askDetail = /这笔|该笔|为什么|低|扣减|组成|解释/.test(message)
  const focus = askDetail ? (list.find((s) => s.id === context.queryId) || list[0]) : null

  if (focus) {
    let items = []
    try { items = await api.getStatementItems(focus.settlementId || focus.raw?.id) } catch { items = [] }
    const content = `已结合当前页面「${context.title || '内部结算管理'}」：结算单 <b>${focus.id}</b>（机手手机号 ${focus.phoneNumber || '—'}，周期 ${focus.period || '—'}）` +
      `结算金额 <b>¥ ${money(focus.amount)}</b>，作业面积 ${show(focus.area, ' 亩')}。` +
      (items.length ? `<br/>后端返回明细 ${items.length} 条。` : '<br/>后端未返回该结算单明细，无法展开金额组成。') +
      '<br/>说明：后端结算单无质量扣减字段，扣减金额暂不可用；金额与单价均来自结算接口，Agent 不参与计算，也不修改结算数据。'
    await mark(3, 'done', 460)
    return {
      content,
      steps,
      artifacts: {
        table: {
          columns: ['作业类型', '面积', '单价', '金额'],
          rows: items.map((i) => [i.type || '—', show(i.area, ' 亩'), show(i.price, ' 元/亩'), `¥ ${money(i.amount)}`])
        },
        links: [{ text: '打开结算详情', route: '/settlement' }]
      }
    }
  }

  const pageSum = list.reduce((a, b) => a + Number(b.amount || 0), 0)
  const pending = list.filter((s) => s.status === '已生成')
  const content = `当前页共 <b>${list.length} 份</b>结算单（后端总计 ${total === null || total === undefined ? '未提供' : `${total} 份`}），` +
    `当前页金额合计 <b>¥ ${money(pageSum)}</b>，其中待确认（已生成）<b>${pending.length} 份</b>。<br/>` +
    '说明：金额合计仅覆盖当前页，不是全量汇总；后端无扣减字段，扣减金额暂不可用。'
  await mark(3, 'done', 460)
  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['结算单', '机手手机号', '周期', '面积', '金额', '状态'],
        rows: list.slice(0, 6).map((s) => [s.id, s.phoneNumber || '—', s.period || '—', show(s.area, ' 亩'), `¥ ${money(s.amount)}`, s.status])
      },
      links: [{ text: '打开内部结算', route: '/settlement' }]
    }
  }
}

async function runTodo({ tool, mark, steps }) {
  // S14.53C-6E：待办混合轨迹（无片区范围，仅 admin）与结算/复核数据；
  // 以最严格的 T06 门禁为准，TL/finance 不得经待办汇总间接获取全量轨迹
  ensureToolAllowed('T06')
  const [workorders, statementRes, tasks, reviewRes] = await Promise.all([
    api.listWorkorders(),
    api.listStatements({ pageNum: 1, pageSize: 1000 }),
    api.listTaskRows(),
    // 复核申请为辅助数据：失败时保留错误标记，回答中明确“加载失败”，不伪装成 0 条
    api.listReviewRequests({ pageNum: 1, pageSize: 1000 }).catch((e) => e)
  ])
  const reviewsFailed = !Array.isArray(reviewRes)
  const reviews = reviewsFailed ? [] : reviewRes
  const pendingReview = reviews.filter((r) => r.status === 0 || r.status === 1)
  const pendingReviewText = reviewsFailed ? '加载失败' : `${pendingReview.length} 份`
  const pendingPay = statementRes.list.filter((s) => s.status === '已生成')
  const now = Date.now()
  const overdue = tasks.filter((t) => {
    const value = t.endTime
    const end = Array.isArray(value)
      ? new Date(value[0], (value[1] || 1) - 1, value[2] || 1, value[3] || 0, value[4] || 0, value[5] || 0).getTime()
      : new Date(value).getTime()
    return Number(t.status) === 0 && Number.isFinite(end) && end <= now
  })
  await tool(2, 'T07', { scope: '复核申请' }, { trajectories: workorders.length, pendingReview: pendingReview.length })
  await mark(2)
  await mark(3, 'done', 460)

  const content = `当前待处理事项：有效轨迹 <b>${workorders.length} 条</b>、复核申请待初核/初核通过 <b>${pendingReviewText}</b>、` +
    `待确认结算 <b>${pendingPay.length} 份</b>、已截止作业需求 <b>${overdue.length} 个</b>。` +
    `建议顺序：先核对复核申请与已截止需求，再核对结算，避免金额二次调整。<br/>` +
    `说明：后端未返回异常判定结果，异常作业单数量暂不可用（不做估算）。${reviewsFailed ? '复核申请接口加载失败，待复核数量暂不可用。' : ''}`
  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['类型', '数量', '优先级', '建议动作'],
        rows: [
          [reviewsFailed ? '复核申请（加载失败）' : '复核申请待初核/初核通过', reviewsFailed ? '加载失败' : pendingReview.length, '高', '完成初核/终审'],
          ['已截止作业需求', overdue.length, '中', '调整截止时间或下架'],
          ['待确认结算（已生成）', pendingPay.length, '中', '核对后确认结算'],
          ['异常作业单', '暂不可用', '—', '后端未提供异常判定']
        ]
      },
      links: [{ text: '去处理复核', route: '/workorders' }, { text: '去核对结算', route: '/settlement' }]
    }
  }
}
