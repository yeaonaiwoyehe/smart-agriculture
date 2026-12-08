import * as api from '@/services/api'
// S14.53C-6E：工具角色门禁需要完整三角色能力层
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

// 工具展示名：仅用于执行步骤 UI，后端暂无 Agent 工具配置接口，元数据待补充。
// 不再从 mock/tools 读取，避免把示例工具配置当成真实配置。
const TOOL_NAMES = {
  T01: '查询地块',
  T02: '查询农机信息',
  T03: '查询待作业任务',
  T04: '查询历史作业效率',
  T05: '创建调度建议',
  T06: '查询作业单',
  T07: '查询异常记录',
  T08: '查询结算单',
  T09: '查询统计报表',
  T10: '检索制度知识库'
}
const toolName = (id) => TOOL_NAMES[id] || id

export const QUICK_ASKS = {
  'MA-01': ['当前有哪些可接单作业需求？', '如何查看调度看板？', '派单建议为什么需要后端补接口？'],
  'MA-02': ['最近有哪些疑似异常轨迹？', '这条轨迹的面积差异怎么看？', '哪些轨迹还未完成复核？'],
  'MA-03': ['制度知识库当前可用吗？', '为什么检索不到制度条款？'],
  'MA-04': ['当前作业完成率与用户活跃率', '哪些作业需求已超期？', '地块总面积与有效轨迹数'],
  'MA-05': ['汇总待复核与待确认结算', '当前运营待办概览', '协调调度与结算待办']
}

const AGENT_GREETING = {
  'MA-01': '我是调度建议 Agent。后端暂未提供农机实时位置、机手档案与历史效率的关联接口，我目前只能列出可接单作业需求，无法生成匹配建议，也不会伪造方案。',
  'MA-02': '我是异常研判 Agent。我只会基于轨迹点位、边界与核算结果解释异常，不会估算面积或直接修改复核状态。',
  'MA-03': '我是制度与口径问答 Agent。制度切片检索已由后端 /knowledge/search 提供，请到「知识库管理」页检索；本对话不会自动调用模型生成回答。',
  'MA-04': '我是数据分析 Agent。只展示后端统计接口真实返回的指标；片区排行、7 日趋势等后端未提供的维度会明确标注暂不可用。',
  'MA-05': '我是综合运营 Agent。可汇总有效轨迹、复核申请与结算待确认项；异常/待复核判定后端未提供，不会估算。'
}

export function agentGreeting(agentId) {
  return AGENT_GREETING[agentId] || AGENT_GREETING['MA-05']
}

// 寒暄 / 非业务意图识别：命中后不调用任何业务工具，仅做礼貌回应与提问引导
const GREETING_WORDS = ['你好', '您好', '嗨', '哈喽', '哈啰', '在吗', '在不在', '有人吗', '早上好', '上午好', '中午好', '下午好', '晚上好', '早', 'hi', 'hello', 'halo', 'hey']
const THANKS_WORDS = ['谢谢', '感谢', '多谢', '辛苦了', 'thx', 'thanks', 'thankyou']
const BYE_WORDS = ['再见', '拜拜', '拜', 'bye', 'goodbye', 'byebye']
const CAPABILITY_WORDS = ['你是谁', '你能做什么', '你会什么', '你有什么功能', '帮助', '怎么用', '能干嘛', '能干什么', '有什么用', 'help']

// 归一化：去标点/空格/语气词，英文统一小写，便于匹配“你好啊”“thank you”这类变体
function normalizeTalk(message) {
  return String(message)
    .trim()
    .toLowerCase()
    .replace(/[\s，。！？、~!?,.…\-—]/g, '')
    .replace(/[啊呀呢吧哦嘛哇啦喽诶]/g, '')
}

function detectSmallTalk(message) {
  const n = normalizeTalk(message)
  if (!n) return null
  if (GREETING_WORDS.includes(n)) return 'greeting'
  if (THANKS_WORDS.includes(n)) return 'thanks'
  if (BYE_WORDS.includes(n)) return 'bye'
  if (CAPABILITY_WORDS.includes(n)) return 'capability'
  return null
}

function smallTalkReply(kind, agentId) {
  const greeting = AGENT_GREETING[agentId] || AGENT_GREETING['MA-05']
  const quick = (QUICK_ASKS[agentId] || []).map((q) => `· ${q}`).join('<br>')
  if (kind === 'thanks') {
    return '不客气，能帮上忙就好！如果还有其他业务问题，随时告诉我。'
  }
  if (kind === 'bye') {
    return '再见！后续有调度、异常研判、结算或数据分析的需要，随时回来找我。'
  }
  if (kind === 'capability') {
    return `${greeting}<br><br>我可以帮你处理这些事，例如：<br>${quick}`
  }
  return `你好呀，很高兴见到你！<br><br>${greeting}<br><br>直接用自然语言告诉我你想处理什么就行，也可以点击下方的快捷问题试试。`
}

function plan(agentId, message, role) {
  const base = [
    { text: `识别意图并校验权限（角色：${roleLabel(role)}）`, status: 'pending' },
    { text: '解析业务实体与查询参数', status: 'pending' }
  ]
  const tail = {
    'MA-01': [
      { text: '查询待接单作业需求 T03', status: 'pending' },
      { text: '确认后端能力边界（无农机位置/效率接口）', status: 'pending' },
      { text: '返回可接单需求与能力说明', status: 'pending' }
    ],
    'MA-02': [
      { text: '查询有效轨迹与面积 T06', status: 'pending' },
      { text: '检查后端异常判定结果 T07', status: 'pending' },
      { text: '比对面积并生成可追溯说明', status: 'pending' }
    ],
    'MA-03': [
      { text: '检查知识库检索接口可用性', status: 'pending' },
      { text: '返回能力可用性说明（不伪造检索结果）', status: 'pending' }
    ],
    'MA-04': [
      { text: '调用统计接口（地块/完成率/活跃率）', status: 'pending' },
      { text: '返回真实指标与暂不可用维度', status: 'pending' }
    ],
    'MA-05': [
      { text: '查询有效轨迹总数 T06', status: 'pending' },
      { text: '查询复核申请待办', status: 'pending' },
      { text: '查询结算待确认 T08', status: 'pending' },
      { text: '汇总协同处置清单', status: 'pending' }
    ]
  }[agentId] || [{ text: '生成回答', status: 'pending' }]
  return [...base, ...tail]
}

// 仅用于执行步骤的展示文案，不参与任何权限放行（真实权限由 userStore.roles + 后端鉴权决定）。
// 三角色模型（S14.53C-4A），展示名与 stores/app.js ROLE_META 保持一致：
// admin=管理员、team_leader=生产队长、finance=财务人员。
// 兼容兜底：company_admin 历史别名、operator(App 身份)、unassigned 未分配，均不作为 CMS Web 角色。
function roleLabel(role) {
  return {
    admin: '管理员',
    team_leader: '生产队长',
    finance: '财务人员',
    company_admin: '管理员',
    operator: 'App 农机手',
    unassigned: '未分配角色'
  }[role] || '未知'
}

/* ---------- S14.53C-6E：Agent 工具角色门禁（fail-closed） ----------
 * 依据后端源码只读审计（S14.53C-6A/C-6C/C-6D）确定每个工具数据源的真实数据范围：
 *  - T01 地块 /landPlot：TL 按 deptId 片区过滤 ✓；finance 被并入全量分支（BE-13）→ admin+TL
 *  - T02 农机 /agriculturalMachinery/list：注解被注释、无数据范围（BE-11）→ 仅 admin
 *  - T03 农事 /farmWork/list：注解被注释、无数据范围（BE-10）→ 仅 admin
 *  - T06 有效轨迹 /effectiveTrajectory/conditions：仅 hasPermi、无数据范围 → 仅 admin
 *  - T07 异常研判（数据源同 T06）→ 仅 admin
 *  - T08 结算：TL 按片区手机号、finance 属财务职责（SettlementServiceImpl）✓ → admin+TL+finance
 *  - T09 报表：TL 按片区手机号（deptPhones）✓；finance 全平台（BE-14）→ admin+TL
 *  - T10 知识库：对话内不调用业务数据 → 全角色
 * 未识别角色（roles 未加载/无三角色之一）一律拒绝敏感业务数据（fail-closed）。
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
    T03: '农事作业接口后端未提供片区数据范围（BE-10），仅管理员可用',
    T06: '有效轨迹接口后端未提供片区数据范围，仅管理员可用',
    T07: '异常研判的数据源（有效轨迹）无片区数据范围，仅管理员可用',
    T08: (tl || fin) ? null : '结算数据仅管理员、片区负责人与财务人员可用',
    T09: tl ? null : '统计报表仅管理员与片区负责人可用（后端报表对财务角色为全平台数据，BE-14 修复前不对财务开放）',
    T10: null
  }
  const reason = deny[toolId]
  if (reason) throw denyTool(toolId, reason)
}

/**
 * 以事件流方式执行 Agent，模拟 LangGraph 工作流。
 * emit(event): step / tool / reply
 */
export async function runAgent({ agentId, message, role = 'admin', emit = () => {} }) {
  const smallTalkKind = detectSmallTalk(message)
  if (smallTalkKind) {
    const steps = [
      { text: '识别为寒暄/非业务诉求，无需调用业务工具', status: 'done' },
      { text: '生成礼貌回应并引导业务提问', status: 'done' }
    ]
    emit({ type: 'plan', steps })
    emit({ type: 'step', index: 0, steps })
    await sleep(320)
    emit({ type: 'step', index: 1, steps })
    await sleep(320)
    const reply = { content: smallTalkReply(smallTalkKind, agentId), steps }
    emit({ type: 'reply', reply })
    return reply
  }

  const steps = plan(agentId, message, role)
  emit({ type: 'plan', steps })

  const mark = async (index, status = 'done', delay = 520) => {
    steps[index].status = status
    emit({ type: 'step', index, steps })
    await sleep(delay)
  }

  const tool = async (index, toolId, payload, result, delay = 640) => {
    emit({ type: 'tool-start', index, toolId, name: toolName(toolId), payload })
    await sleep(delay)
    emit({ type: 'tool-end', index, toolId, name: toolName(toolId), payload, result })
    steps[index].tool = { toolId, name: toolName(toolId), payload, result }
  }

  await mark(0, 'done', 420)
  await mark(1, 'done', 380)

  let reply
  // S14.53C-6E：权限拒绝不当作普通错误上抛（避免被调用方当成网络/业务失败），
  // 而是生成明确、可识别的“权限拒绝”回答并标记剩余步骤，正常结束本轮对话。
  try {
    if (agentId === 'MA-01') reply = await runDispatch(steps, mark, tool, message)
    else if (agentId === 'MA-02') reply = await runAnomaly(steps, mark, tool, message)
    else if (agentId === 'MA-03') reply = await runKnowledge(steps, mark, tool, message)
    else if (agentId === 'MA-04') reply = await runAnalysis(steps, mark, tool, message)
    else reply = await runOrchestrator(steps, mark, tool, message)
  } catch (err) {
    if (err?.permissionDenied) {
      steps.forEach((s) => { if (s.status === 'pending') s.status = 'error' })
      emit({ type: 'step', index: steps.length - 1, steps })
      reply = {
        plainText: true,
        content: `<b>权限拒绝（工具 ${err.toolId}）：</b>${err.message}。本次已拒绝调用该工具，不会请求或返回任何全量业务数据；后续多步骤流程也已中止。`,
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

async function runDispatch(steps, mark, tool, message) {
  // S14.53C-6E：农事作业接口无片区数据范围（BE-10），仅管理员可经 Agent 查询
  ensureToolAllowed('T03')
  // 后端无调度建议/推荐接口，无法基于真实距离与历史效率生成建议。
  // 这里改为读取真实待接单作业需求（FarmWork status=0），如实说明"无匹配建议能力"，
  // 不再用硬编码的建议列表制造"AI 已给出方案"的假象。
  // 查询异常必须向上传递，不能把接口失败误报成“没有可接单需求”。
  const { list: pending } = await api.listTasks({ status: 0 })
  await tool(2, 'T03', { status: '可接单', scope: '按后端权限' }, { count: pending.length, sample: pending.slice(0, 3).map((t) => t.landName || t.name) })
  await mark(2)
  await tool(3, 'T02', { source: 'agriculturalMachinery' }, { note: '后端无农机实时位置/作业态接口' })
  await mark(3)
  await mark(4, 'done', 600)

  const content = pending.length
    ? `当前有 <b>${pending.length} 条</b>可接单作业需求（来自 /farmWork/list，status=0）。` +
      '但后端未提供农机位置、机手档案与历史作业效率的关联接口，' +
      '因此我不能给出「哪台农机、哪位机手、多远、多少效率」的匹配建议——这部分属于<b>后端待补充</b>能力。' +
      '请前往调度管理查看作业需求；实际派单能力仍待后端补充。'
    : '当前没有状态为「可接单」的作业需求。若列表为空，请先在农田作业管理发布作业需求。'

  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['作业需求', '地块', '面积', '截止时间', '状态'],
        rows: pending.slice(0, 8).map((t) => [
          t.name || t.id,
          (t.landPlotName || []).join('、') || '-',
          `${t.area ?? '-'} 亩`,
          t.endTime || '-',
          t.status === 0 ? '可接单' : t.status === 1 ? '已结束' : '-'
        ])
      },
      // S14.53C-5E：finance 对派单零权限，不提供 /dispatch 跳转入口
      links: isFinance() ? [] : [{ text: '前往调度管理', route: '/dispatch' }]
    }
  }
}

async function runAnomaly(steps, mark, tool, message) {
  // S14.53C-6E：有效轨迹接口无片区数据范围，仅管理员可经 Agent 查询
  ensureToolAllowed('T06')
  const idMatch = message.match(/ZY-\d{8}-\d{3}/)
  let targetId = idMatch ? idMatch[0] : null
  if (!targetId) {
    // 真实轨迹没有“异常”状态字段，只能按后端返回的异常判定结果挑选；为空则取第一条
    const list = await api.listWorkorders()
    targetId = (list.find((w) => (w.anomalies || []).length) || list[0])?.id || null
  }
  await tool(2, 'T06', { workorderId: targetId }, { found: !!targetId })
  await mark(2)
  if (!targetId) {
    await mark(3, 'done', 300)
    await mark(4, 'done', 300)
    return {
      content: '当前没有可研判的有效轨迹记录（/effectiveTrajectory 未返回数据）。',
      steps,
      artifacts: { links: [{ text: '前往核算列表', route: '/workorders' }] }
    }
  }
  const order = await api.getWorkorder(targetId)
  await tool(3, 'T07', { workorderId: targetId }, { anomalies: order?.anomalies?.length || 0 })
  await mark(3)
  await mark(4, 'done', 760)

  if (!order) {
    return { content: '暂时查不到这条轨迹记录，请确认单据号。', steps, artifacts: { links: [{ text: '前往核算列表', route: '/workorders' }] } }
  }
  const a = order.anomalies || []
  const show = (v, unit = '') => (v === null || v === undefined || v === '' ? '暂无数据' : `${v}${unit}`)
  const diff = order.diffRate === null || order.diffRate === undefined ? null : `${order.diffRate}%`
  const content = `轨迹 <b>${order.id}</b>（作业地点 ${order.location || '未填写'}）上报面积 <b>${show(order.reportedArea, ' 亩')}</b>，GPS 轨迹面积 <b>${show(order.gpsArea, ' 亩')}</b>，有效作业面积 <b>${show(order.effectiveArea, ' 亩')}</b>，差异率 <b>${show(diff)}</b>。<br/>` +
    (a.length
      ? `后端返回 ${a.length} 处异常判定：<br/>${a.map((x) => `· <b>${x.type}</b>｜${x.at}（第 ${x.point} 个轨迹点）：${x.desc}`).join('<br/>')}`
      : '后端当前<b>未返回异常判定结果</b>，因此无法认定“无异常”；以上仅为轨迹面积与有效面积的原始对比，不做模型估算。')

  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['指标', '数值'],
        rows: [
          ['上报面积', show(order.reportedArea, ' 亩')],
          ['GPS 实际面积', show(order.effectiveArea, ' 亩')],
          ['面积差异率', show(diff)],
          ['轨迹点数', show(order.pointCount, ' 点')],
          ['异常判定', a.length ? `${a.length} 处` : '后端未返回']
        ]
      },
      links: [{ text: '打开作业单详情', route: '/workorders' }]
    },
    approval: {
      id: `AP-${Date.now()}`,
      title: '研判结果需在业务页面确认',
      desc: 'Agent 仅提供面积对比说明。复核申请与初核必须在「轨迹与面积核算」页面由你核对后提交，对话内不会写入任何业务数据。',
      payload: { workorderId: order.id }
    }
  }
}

async function runKnowledge(steps, mark, tool, message) {
  await mark(2, 'done', 380)
  // 对话内不调用 /knowledge/search 与 /knowledge/ask（后者为模型生成接口），
  // 统一引导到知识库页面由用户主动检索，避免静默触发模型调用。
  await tool(3, 'T10', { query: message }, { available: false, reason: '对话内不调用知识库与模型接口，请前往知识库管理页检索' })
  await mark(3)

  return {
    content: '制度与口径检索请前往「知识库管理」页，使用后端 <b>/knowledge/search</b> 获取真实制度切片。' +
      '本对话不会自动调用模型接口（/knowledge/ask），也不会用本地示例内容冒充检索结果；具体口径仍以线下制度文件与业务数据为准。',
    steps,
    artifacts: { links: [{ text: '打开知识库管理', route: '/agent/knowledge' }] }
  }
}

async function runAnalysis(steps, mark, tool, message) {
  // S14.53C-6E：报表工具 admin+TL（TL 后端有片区范围）；finance/未识别在引擎入口即拒绝，
  // 与 api.js getReport 门禁（C-6B）双层一致
  ensureToolAllowed('T09')
  const dimension = message.includes('本月') ? 'month' : message.includes('本季度') ? 'quarter' : 'week'
  const report = await api.getReport(dimension)
  const range = report.scope
  await tool(2, 'T09', { metric: '作业面积/效率/异常作业', range }, { districts: report.district.length })
  await mark(2)
  await mark(3, 'done', 760)

  const isTrend = /趋势|变化|七天|7\s*天/.test(message)
  if (isTrend) {
    const trend = report.trend7
    const isAnomaly = message.includes('异常')
    const days = trend.days || []
    const data = (isAnomaly ? trend.abnormal : trend.area) || []
    const label = isAnomaly ? '已识别异常作业数' : '有效作业面积（亩）'
    const values = days.map((day, i) => `${day}：${data[i] ?? '未判定'}`).join('，')
    const details = isAnomaly ? '数值来自已判定作业。若某日只有部分作业完成判定，实际异常数可能更高。' : ''
    return {
      plainText: true,
      content: values && trend.tasks?.some((count) => count > 0)
        ? `${range}。截至区间结束日的近 7 天${label}为 ${values}。${details}`
        : `${range}。截至区间结束日的近 7 天暂无作业记录。`,
      steps,
      artifacts: { chart: { type: 'line', categories: days, series: [{ name: label, data }] },
        links: [{ text: '查看统计报表', route: '/reports' }] }
    }
  }

  if (message.includes('机手')) {
    const totals = new Map()
    for (const row of report.operator) {
      if (row.name === '未关联机手') continue
      totals.set(row.name, (totals.get(row.name) || 0) + Number(row.area))
    }
    const leaders = [...totals].sort((a, b) => b[1] - a[1]).slice(0, 3)
    const names = leaders.map(([name, area]) => `${name} ${area.toFixed(2)} 亩`).join('，')
    return { plainText: true, content: names ? `${range}。机手作业面积排行：${names}。`
      : `${range}。暂无可归属的机手作业数据。`, steps }
  }

  const top = report.district.filter((d) => d.eff != null).sort((a, b) => b.eff - a.eff)[0]
  return {
    plainText: true,
    content: top ? `${range}。${top.name}的平均作业效率最高，为 ${top.eff} 亩/小时。`
      : `${range}。暂无可计算效率的片区作业。`,
    steps,
    artifacts: {
      table: {
        columns: ['片区', '作业面积（亩）', '派单完成率', '平均效率（亩/小时）', '已识别异常数'],
        rows: report.district.map((d) => [d.name, d.area, d.rate == null ? '—' : `${d.rate}%`, d.eff ?? '—', d.abnormal ?? '—'])
      },
      links: [{ text: '查看统计报表', route: '/reports' }]
    }
  }
}

async function runOrchestrator(steps, mark, tool, message) {
  // S14.53C-6E：编排工具混合轨迹（无片区范围，仅 admin）与结算/复核数据；
  // 以最严格的 T06 门禁为准，TL/finance 不得经编排工具间接获取全量轨迹
  ensureToolAllowed('T06')
  const [workorders, reviewRes, statements] = await Promise.all([
    api.listWorkorders(),
    // 复核申请为辅助数据：失败时保留错误标记，回答中明确“加载失败”，不伪装成 0 条
    api.listReviewRequests({ pageNum: 1, pageSize: 1000 }).catch((e) => e),
    api.listStatements({ status: 0, pageNum: 1, pageSize: 5 })
  ])
  const reviewsFailed = !Array.isArray(reviewRes)
  const reviews = reviewsFailed ? [] : reviewRes
  const pendingReview = reviews.filter((r) => r.status === 0 || r.status === 1)
  const pendingReviewText = reviewsFailed ? '加载失败' : `${pendingReview.length} 份`
  await tool(2, 'T06', { source: '有效轨迹' }, { trajectories: workorders.length })
  await mark(2)
  await tool(3, 'T07', { scope: '复核申请' }, { pendingReview: reviewsFailed ? null : pendingReview.length })
  await mark(3)
  await tool(4, 'T08', { status: '已生成（待确认）' }, { pending: statements.total ?? null })
  await mark(4)
  await mark(5, 'done', 900)

  const pendingText = statements.total === null || statements.total === undefined ? '暂无数据' : `${statements.total} 份`
  const reviewNote = reviewsFailed ? '复核申请接口加载失败，待复核数量暂不可用。' : ''
  const content = `当前共 <b>${workorders.length} 条</b>有效轨迹（来自 /effectiveTrajectory，非作业单）；复核申请中待初核/初核通过 <b>${pendingReviewText}</b>；结算单待确认（已生成）<b>${pendingText}</b>。` +
    `<br/>说明：后端未返回异常判定结果，也没有「待复核作业单」状态字段，因此异常/待复核作业单数量暂不可用，不做估算。${reviewNote}建议先核对复核申请与结算待确认项。`

  return {
    content,
    steps,
    artifacts: {
      table: {
        columns: ['类型', '单据号', '主体', '状态', '处理建议'],
        rows: [
          ...pendingReview.slice(0, 3).map((r) => ['复核申请', r.id, r.trajectoryInfoId || '—', r.statusLabel || '—', '完成初核/终审']),
          ...statements.list.slice(0, 2).map((s) => ['结算待确认', s.id, s.phoneNumber || '—', s.status, '核对后确认结算'])
        ]
      },
      links: [
        { text: '去处理复核', route: '/workorders' },
        { text: '去核对结算', route: '/settlement' }
      ]
    }
  }
}
