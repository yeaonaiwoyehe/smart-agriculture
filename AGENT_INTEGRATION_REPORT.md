# Agent 助手模块前后端对接报告

生成时间：2026-11-26
前端：`AgriNav-UniApp`（uni-app + Vue3 + TS + Vite + Pinia）
后端：`AgriNav-CMS`（Spring Boot / 若依架构）
真实服务地址：`http://82.156.224.217/prod-api`（nginx 80 端口，API 前缀 `/prod-api`）
检查依据：**本地源码 + 真实服务器实测**。本地后端源码与服务器行为一致（`/llm/*`、`/agent/conversation/*` 实测均有响应）。

---

## 一、实际存在的 Agent 与接口清单

### 1.1 前端 Agent 现状
前端**只有 1 个助手页面**，没有按智能体拆分多套页面：

| 页面 | 文件 | 说明 |
|---|---|---|
| 作业助手（对话页） | `src/pages/agent/index.vue` | 聊天、工具调用展示、写操作二次确认、语音输入（演示） |
| 历史会话 | `src/pages/agent/history.vue` | 会话列表、加载历史消息 |

> 后端 `AgentType` 里登记了 AG-01~AG-05（任务/作业/结算/异常/常见问题）与 MA-01~MA-03（调度/研判/制度口径）共 8 个智能体，但前端只有一个入口，由后端 `/llm/route` 自动做意图识别后分发，不按页面区分。因此**没有把不同 Agent 合并成一个接口**，而是走后端已有的路由链路；按智能体调用（`/llm/agent?agent=AG-0x`）后端有，但前端尚无对应页面，本次未使用。

### 1.2 接口映射表

| Agent 功能 | 前端页面 | 后端接口 | 请求方式 | 流式输出 | 对接状态 |
|---|---|---|---|---|---|
| 智能问答主入口（意图识别+工具取数+会话留存） | `pages/agent/index.vue` | `/llm/route` | GET | 否 | ✅ 已对接并实测通过 |
| 写操作二次确认（接单/开工/完工/报异常） | `pages/agent/index.vue` | `/llm/tool/confirm` | GET | 否 | ✅ 已对接，确认框展示+取消实测通过（未执行真实写操作） |
| 会话列表 | `pages/agent/history.vue` | `/agent/conversation/list` | GET | 否 | ✅ 已对接并实测通过 |
| 会话详情（历史消息） | `pages/agent/history.vue` | `/agent/conversation/{id}` | GET | 否 | ✅ 已对接并实测通过 |
| 原始对话 | — | `/llm/chat` | GET | 否 | 未使用（调试接口） |
| 指定智能体对话 | — | `/llm/agent` | GET | 否 | 未使用（前端无多 Agent 页面） |
| 意图识别 | — | `/llm/intent` | GET | 否 | 未使用（`/llm/route` 内部已做） |
| 工具调用 | — | `/llm/tool` | GET | 否 | 未使用（`/llm/route` 内部已覆盖） |
| 语音识别 | `pages/agent/index.vue` | 无 | — | — | ❌ 后端无接口，保留演示识别 |
| 删除会话 | `pages/agent/history.vue` | 无 | — | — | ❌ 后端无删除接口 |

### 1.3 接口细节（来自 Controller 源码 + 实测）

**GET `/llm/route`**（`LlmTestController#route`）

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| message | String | 是 | 用户问题 |
| side | String | 否 | 所属端，前端传 `ag` |
| conversationId | Long | 否 | 续接会话；不传则新建 |

响应 `data`（`RoutedAnswer`）：`routeType` / `routeName` / `status`(REPLY、NEED_CONFIRM、NEED_PARAMS、FAILED) / `answer` / `source` / `confirmToken` / `receiptNo` / `toolName` / `costMs` / `conversationId`

实测返回（节选）：
```json
{"code":200,"data":{"routeType":"BUSINESS_DATA","status":"REPLY",
"answer":"今天共有 6 个任务，其中 1 个是你已接的，5 个待认领...",
"source":"数据来源：业务系统（工具：query_today_tasks）","toolName":"query_today_tasks",
"costMs":4068,"conversationId":"2125824670917464066"}}
```

**GET `/llm/tool/confirm`**（`LlmTestController#toolConfirm`）

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| token | String | 是 | 上一步 `confirmToken` |

响应 `data`（`ToolConversation`）：`status` / `reply` / `summary` / `receiptNo` / `toolName` / `toolArguments`

**GET `/agent/conversation/list`**（`ConversationController#list`）
参数：`pageNum` / `pageSize` / `userName` / `nickName` / `side` / `beginTime` / `endTime`；返回若依 `TableDataInfo`（`rows` / `total`）。
前端固定带 `userName`（取当前登录账号）做归属过滤。

**GET `/agent/conversation/{id}`**（`ConversationController#getInfo`）
返回 `{ conversation, messages }`，messages 按时间升序，含 `role` / `content` / `routeType` / `sourceLabel` / `status` / `receiptNo`。

**鉴权**：全部接口需登录，`Authorization: Bearer <token>`（沿用项目现有 Token 机制，`src/api/request.ts` 自动携带，未改登录逻辑）。

---

## 二、已实际测试成功的功能

测试方式：① 直接用 HTTP 打真实服务器；② 启动 H5 开发服务器 + 浏览器自动化走完整 UI 流程。

| 能力 | 状态 | 证据 |
|---|---|---|
| 前端代码接入真实接口 | ✅ 完成 | 见「修改文件清单」 |
| 请求成功到达服务器 | ✅ | HTTP 200，`code:200` |
| 成功调用真实 Agent（工具取数） | ✅ | `/llm/route` 返回 `toolName: query_today_tasks` |
| 真实回复展示到气泡 | ✅ | 浏览器实测：发送「今天有哪些任务」后气泡显示 6 个任务（F005 已接、F007/F006/F004/F003/F002 待认领） |
| 多轮对话上下文 | ✅ | 同一会话第二条「我现在有几张结算单」实际请求携带 `conversationId=2125828822561198082`，返回结算单 ST-20261123-894 / ¥6598.80 / 3 条明细 |
| 会话列表 | ✅ | 历史会话页显示 11 个后端会话，含「今天有哪些任务？」「帮我接F007这个任务」及消息条数 |
| 会话详情 / 历史消息 | ✅ | 点开历史会话可加载后端保存的问答记录 |
| 写操作二次确认展示 | ✅ | 发送「帮我接F007这个任务」后出现确认框（取消后返回"已取消本次操作，没有产生任何变更"） |
| 写操作真实执行 | ⚠️ 未执行 | 为避免改动生产业务数据（真实接单），未点击「确认执行」；链路代码已对接 |
| 流式输出 | ❌ 不支持 | 后端无 SSE/Flux/SseEmitter（全仓库搜索无匹配），前端**未伪造**打字机效果 |
| 中止生成 | ❌ 不支持 | 依赖流式能力，后端无 |
| Token 使用 | ✅ | 沿用 `app.token`，请求头 `Authorization: Bearer ...` |
| 错误处理 | ✅ | 401 跳登录、403 提示无权限、网络异常/超时提示在气泡内展示 |

---

## 三、尚未对接的功能与原因

| 功能 | 原因 |
|---|---|
| 流式输出（SSE） | 后端 `Agri-CMS` 全部源码中不存在 SSE 接口（无 `SseEmitter`、`Flux`、`text/event-stream`）。按要求使用真实普通请求，未伪造流式 |
| 停止生成 | 同上，后端无流式/取消接口 |
| 删除会话 | 后端 `ConversationController` 只有 `list` 与 `{id}` 两个方法，无 DELETE。前端保留删除按钮，但对后端会话提示「后端暂未提供删除会话接口」 |
| 语音识别 | 后端无 ASR 接口，保留本地演示识别，并在页面标注「演示」 |
| 结构化卡片（任务/结算卡片） | `/llm/route` 只返回自然语言 `answer`，不回传工具的结构化结果（`TaskQueryResult` 等内部转 JSON 后只发给大模型）。因此不渲染结构化卡片，避免前端自行解析文本并"编造"数据 |
| 分智能体页面（AG-01~05） | 前端无对应页面设计，本次不新增页面 |
| 写操作确认摘要 | `RoutedAnswer` 未包含 `summary` 字段（`answer` 在 NEED_CONFIRM 时为 null），前端只能按工具名生成确认提示 |
| 后端会话列表按当前用户强制过滤 | 后端 `list` 仅在传入 `userName` 时过滤，未强制取登录用户。前端已主动传 `userName` 兜底；建议后端改为从 `SecurityUtils` 取当前用户 |

---

## 四、Mock 数据清理情况

| 项目 | 处理 | 说明 |
|---|---|---|
| 对话回复（`mockAgent.agentAnswer`） | 仅在「演示数据」开关开启时使用 | 默认 `VITE_USE_MOCK=false`，正式请求走 `/llm/route` |
| 写操作执行（`mockAgent.agentExecute`） | 仅演示模式使用 | 真实模式必须凭 `confirmToken` 调 `/llm/tool/confirm`，否则抛错 |
| 会话本地缓存（`mock.db` 内的 `agentSessions`） | 已替换 | 改为独立本地缓存键 `app.agentSessions`，仅作当前会话暂存/离线恢复，真实历史以后端为准 |
| 语音识别（`mockSpeechToText`） | **保留** | 后端无 ASR 接口，无法替换，页面已标注演示 |
| 快捷提问文案（`AGENT_SUGGESTIONS`） | 保留 | 纯 UI 文案，非业务数据 |

> 说明：`src/mock/agent.ts` 仍然存在，但正式（非演示）链路不再用它作为数据来源。

---

## 五、遇到的问题与处理

1. **19 位雪花 ID 精度丢失（关键）**
   `/llm/route` 的 `conversationId` 是 `Long`，未做 `ToStringSerializer`，JSON 里是裸数字，JS 解析后末尾会变（`...4066` → `...4000`），导致多轮对话每次都新建会话。
   处理：`src/api/request.ts` 新增 `raw` 选项，以文本接收后用正则把 15 位以上整数转成字符串再解析。实测第二条消息携带的 `conversationId=2125828822561198082` 完全正确。

2. **NEED_CONFIRM 时 `answer` 为 null**
   后端 `RoutedAnswer.fromTool` 未透传 `summary`，确认阶段前端拿不到参数摘要。
   处理：前端按 `toolName` 合成中文提示（如「即将执行「接单」（工具：claim_task）」），并明确告知"后端未返回参数摘要"。**建议后端在 RoutedAnswer 增加 `summary` 字段。**

3. **后端回复是 Markdown**
   回复含 `**加粗**`、`- ` 列表。`<text>` 不渲染 Markdown，直接展示会出现星号。
   处理：展示前去除 `**` / `__` 标记，保留换行。

4. **历史会话页原本是同步本地列表**
   改为异步请求后端；本地会话与后端会话用 `remote:` 前缀区分 ID，避免混用。

5. **后端会话列表未按登录用户强制过滤**
   前端已带 `userName` 参数兜底；建议后端加固（属后端安全事项，本次未改后端）。

6. **`/llm/route` 耗时较长（实测 1.6~4 秒，双次模型调用可能更久）**
   Agent 请求超时单独放宽到 90 秒，其余接口仍为 15 秒。

7. **`npm run type-check` 无法执行**
   `vue-tsc@1.8` 与 `typescript@5.4` 不兼容（`Search string not found: "/supportedTSExtensions = .*(?=;)/"`），与本次改动无关。改用 `npm run build:h5` 验证，构建通过（`DONE Build complete`）。

8. **未修改登录/注册**：沿用现有手机号登录与 `app.token`，未改任何认证逻辑。

---

## 六、修改文件清单

### 前端（本次修改）
| 文件 | 改动 |
|---|---|
| `src/api/request.ts` | 新增 `raw` 选项与长数字安全解析，避免雪花 ID 精度丢失 |
| `src/api/agent.ts` | **重写**：`askAgent` → `/llm/route`；`confirmAgentAction` → `/llm/tool/confirm`；新增 `fetchRemoteSessions` / `fetchRemoteSessionDetail`；本地会话缓存独立；保留演示模式分支 |
| `src/stores/agent.ts` | 发送时携带 `side=ag` 与 `conversationId`，保存后端会话 ID；`confirm` 优先用 `confirmToken`；`loadSession` 支持后端会话（异步） |
| `src/pages/agent/index.vue` | 顶部提示文案改为真实接入状态；工具图标兼容后端 snake_case 工具名；确认失败提示；保留原布局与样式 |
| `src/pages/agent/history.vue` | 列表改为后端接口（演示模式仍读本地）；打开会话异步加载后端详情；后端会话不支持删除时给出提示；条数/预览兼容后端字段 |
| `src/types/index.ts` | `AgentSession` 增加 `remoteId` / `messageCount`；`pendingConfirm` 增加 `token` |

### 后端
无改动（本次只做前端对接）。

### 交付文档
- `AGENT_INTEGRATION_REPORT.md`（本文件）

---

## 七、建议后端补充（按优先级）

1. **`RoutedAnswer` 增加 `summary` 字段**：让写操作确认框能显示真实参数摘要（当前 `answer=null`，前端只能按工具名提示）。
2. **`/agent/conversation/list` 强制按当前登录用户过滤**，不要依赖前端传 `userName`。
3. **`conversationId` 加 `@JsonSerialize(using = ToStringSerializer.class)`**，从协议层消除精度风险（前端已用 `raw` 解析兜底）。
4. **新增 `DELETE /agent/conversation/{id}`**：历史会话页删除按钮才能完整可用。
5. **如需流式体验**：增加 SSE 接口（如 `/llm/route/stream`，`text/event-stream`），前端再改为流式增量渲染。
6. **如需结构化卡片**：`/llm/route` 返回中附带工具结果的精简结构（如任务列表、结算金额），前端可直接渲染业务卡片，避免从自然语言里解析数字。
