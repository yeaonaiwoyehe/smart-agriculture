import * as api from '@/services/api'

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

function roleLabel(role) {
  return { admin: '公司管理员', leader: '片区生产队长', finance: '财务人员', operator: '农机手' }[role] || '未知'
}

/**
 * 以事件流方式执行 Agent，模拟 LangGraph 工作流。
 * emit(event): step / tool / reply
 */
export async function runAgent({ agentId, message, role = 'admin', emit = () => {} }) {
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
  if (agentId === 'MA-01') reply = await runDispatch(steps, mark, tool, message)
  else if (agentId === 'MA-02') reply = await runAnomaly(steps, mark, tool, message)
  else if (agentId === 'MA-03') reply = await runKnowledge(steps, mark, tool, message)
  else if (agentId === 'MA-04') reply = await runAnalysis(steps, mark, tool, message)
  else reply = await runOrchestrator(steps, mark, tool, message)

  emit({ type: 'reply', reply })
  return reply
}

async function runDispatch(steps, mark, tool, message) {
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
      links: [{ text: '前往调度管理', route: '/dispatch' }]
    }
  }
}

async function runAnomaly(steps, mark, tool, message) {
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
  const content = `轨迹 <b>${order.id}</b>（${order.landName || '未关联地块'}）GPS 轨迹面积 <b>${show(order.gpsArea, ' 亩')}</b>，有效作业面积 <b>${show(order.effectiveArea, ' 亩')}</b>，差异率 <b>${show(diff)}</b>。<br/>` +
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
          ['GPS 轨迹面积', show(order.gpsArea, ' 亩')],
          ['有效作业面积', show(order.effectiveArea, ' 亩')],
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
  // 只调用已有真实统计接口；片区效率排行、7 日趋势后端未提供，明确标注暂不可用，
  // 不再用 mock 报表数据（db.reportData）冒充统计结果。
  const [dash, tasks] = await Promise.all([
    api.getDashboard(),
    api.listTaskRows().catch(() => null)
  ])
  const valueOf = (mod) => (mod && !mod.error ? mod.value : null)
  const totalArea = valueOf(dash.totalArea)
  const completion = valueOf(dash.completionRate)
  const activeRate = valueOf(dash.activeRate)
  const landCount = dash.lands.error ? null : dash.lands.list.length
  const failedModules = [
    ['地块', dash.lands.error],
    ['地块总面积', dash.totalArea.error],
    ['作业完成率', dash.completionRate.error],
    ['用户活跃率', dash.activeRate.error]
  ].filter(([, e]) => e).map(([name, e]) => `${name}（${e.message}）`)
  if (!tasks) failedModules.push('作业需求（加载失败，超期数量暂不可用）')

  const now = Date.now()
  const overdue = tasks
    ? tasks.filter((t) => {
        const end = Array.isArray(t.endTime)
          ? new Date(t.endTime[0], (t.endTime[1] || 1) - 1, t.endTime[2] || 1, t.endTime[3] || 0, t.endTime[4] || 0, t.endTime[5] || 0).getTime()
          : new Date(t.endTime).getTime()
        return Number(t.status) === 0 && Number.isFinite(end) && end <= now
      })
    : []

  await tool(2, 'T09', { source: '/screen/* 与列表接口' }, { totalArea, completion, activeRate, landCount, overdue: tasks ? overdue.length : null })
  await mark(2)
  await mark(3, 'done', 760)

  const show = (v, unit = '') => (v === null || v === undefined ? '暂无数据' : `${v}${unit}`)
  const rows = [
    ['地块数量（当前账号可见）', landCount === null ? '暂无数据' : landCount],
    ['地块总面积', show(totalArea, ' 亩')],
    ['作业完成率', show(completion, '%')],
    ['用户活跃率', show(activeRate, '%')],
    ['超期未接单作业需求', tasks ? overdue.length : '暂无数据']
  ]
  const scopeNote = '统计口径：来自后端 /screen 统计接口与 /landPlot、/farmWork 列表，前端不做任何估算。' +
    (failedModules.length ? `<br/>以下模块本次请求失败：${failedModules.join('、')}。` : '')

  const isTrend = /趋势|变化|七天|7天|近7|周/.test(message)
  const isRank = /排行|排名|最高|哪个片区|效率/.test(message)

  if (isTrend || isRank) {
    const dim = isTrend ? '7 日作业面积趋势' : '片区作业效率排行'
    return {
      content: `后端暂未提供「${dim}」统计接口，因此无法给出该维度的真实数据，也不会用示例数据代替。<br/>当前可通过真实接口获取的指标如下：`,
      steps,
      artifacts: { table: { columns: ['指标', '数值'], rows }, links: [{ text: '查看统计报表', route: '/reports' }] }
    }
  }

  return {
    content: `当前真实统计指标如下（片区排行与 7 日趋势后端暂未提供，未纳入）：<br/>${scopeNote}`,
    steps,
    artifacts: { table: { columns: ['指标', '数值'], rows }, links: [{ text: '查看统计报表', route: '/reports' }] }
  }
}

async function runOrchestrator(steps, mark, tool, message) {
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
          ...statements.list.slice(0, 2).map((s) => ['结算待确认', s.id, s.operatorName || '—', s.status, '核对后确认结算'])
        ]
      },
      links: [
        { text: '去处理复核', route: '/workorders' },
        { text: '去核对结算', route: '/settlement' }
      ]
    }
  }
}
