# 作业助手（AI）接口需求文档

> 发给后端同学的文档 —— 请先修复打包依赖、补齐数据库表、配置环境变量，重新部署后即可生效。
> 生成日期：2026-11-25
> 涉及代码：前端 `AgriNav-UniApp` / 后端 `AgriNav-CMS`

---

## 一、背景 & 当前问题

### 1.1 前端 AI 助手功能已经完整实现
前端有两个 AI 页面：
- `pages/agent/index.vue` — 对话主界面（实时聊天、工具调用卡片、写操作二次确认、语音输入、快捷建议）
- `pages/agent/history.vue` — 历史会话列表（会话留存、消息查看、删除）

当前所有功能**全部走本地 Mock**（`src/api/agent.ts` + `src/mock/agent.ts`），页面上有提示「助手后端尚未接入」。

### 1.2 后端源码 AI 模块完整，但部署缺失
后端源码（`Agri-CMS-system`）里 AI 模块代码**完整**（88 个 Java 文件），包括：
- 6 个 Controller 接口（`LlmTestController` + `ConversationController`）
- 20+ 个业务工具类（开工、完工、查任务、查结算、报异常等）
- DeepSeek 大模型接入、RAG 知识库检索、意图识别、多轮对话会话留存

但**部署到服务器的 jar 包不包含 AI 模块**，实测远程返回 `No static resource llm/chat.`，根因是：

### ⚠️ 根因：`Agri-CMS-admin/pom.xml` 未引入 `Agri-CMS-system`

后端入口模块 `Agri-CMS-admin` 的 pom.xml 依赖列表里**没有** `Agri-CMS-system`：

```xml
<!-- Agri-CMS-admin/pom.xml 当前缺失 -->
<dependencies>
    <!-- 只有 framework / quartz / generator -->
    <!-- ❌ 缺：<artifactId>Agri-CMS-system</artifactId> -->
</dependencies>
```

而 AI 模块的核心代码（`LlmTestController`、所有工具类、Mappers、实体）全部在 `Agri-CMS-system` 里，打包时这部分被完全漏掉了。

---

## 二、后端修复清单（3 件事）

### ✅ 修复 1：pom.xml 加依赖（必做）

文件：`Agri-CMS-admin/pom.xml`

在 `<dependencies>` 里加入：

```xml
<!-- 系统模块：包含 AI Agent、农机、地块、结算等全部业务代码 -->
<dependency>
    <groupId>com.agri</groupId>
    <artifactId>Agri-CMS-system</artifactId>
</dependency>
```

### ✅ 修复 2：补齐数据库表（必做）

AI 模块依赖以下 3 张表（源码里有实体类但 SQL 脚本里没看到，需要手动建）：

#### 表 1：agent_conversation（会话）

```sql
CREATE TABLE IF NOT EXISTS agent_conversation (
    id              BIGINT        NOT NULL COMMENT '雪花ID',
    user_id         VARCHAR(64)   DEFAULT NULL COMMENT '用户ID',
    user_name       VARCHAR(64)   DEFAULT NULL COMMENT '账号（手机号）',
    nick_name       VARCHAR(64)   DEFAULT NULL COMMENT '昵称',
    side            VARCHAR(32)   DEFAULT 'farmer' COMMENT '端：farmer/manager',
    title           VARCHAR(128)  DEFAULT NULL COMMENT '会话标题（首条用户消息截取）',
    message_count   INT           DEFAULT 0 COMMENT '消息数',
    last_message_time DATETIME    DEFAULT NULL COMMENT '最近消息时间',
    create_time     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    expire_time     DATETIME      DEFAULT NULL COMMENT '留存到期时间（创建+180天）',
    PRIMARY KEY (id),
    KEY idx_user_id (user_id),
    KEY idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体会话';
```

#### 表 2：agent_conversation_message（会话消息）

```sql
CREATE TABLE IF NOT EXISTS agent_conversation_message (
    id              BIGINT        NOT NULL COMMENT '雪花ID',
    conversation_id BIGINT        NOT NULL COMMENT '会话ID',
    role            VARCHAR(16)   NOT NULL COMMENT 'user / assistant',
    content         TEXT          COMMENT '消息内容',
    route_type      VARCHAR(32)   DEFAULT NULL COMMENT '路由类型：BUSINESS_DATA/KNOWLEDGE/CHITCHAT/UNKNOWN',
    source_label    VARCHAR(255)  DEFAULT NULL COMMENT '来源标注',
    status          VARCHAR(32)   DEFAULT NULL COMMENT '处理状态：REPLY/NEED_CONFIRM/NEED_PARAMS/FAILED',
    tool_name       VARCHAR(64)   DEFAULT NULL COMMENT '命中的工具名',
    receipt_no      VARCHAR(64)   DEFAULT NULL COMMENT '业务回执编号',
    biz_ref_no      VARCHAR(64)   DEFAULT NULL COMMENT '关联业务单号（作业单号等）',
    biz_ref_type    VARCHAR(32)   DEFAULT NULL COMMENT '关联业务类型',
    confirm_token   VARCHAR(128)  DEFAULT NULL COMMENT '二次确认令牌',
    cost_ms         BIGINT        DEFAULT NULL COMMENT '本轮耗时（毫秒）',
    create_time     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_conversation_id (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体会话消息';
```

#### 表 3：agent_audit_log（工具调用审计）

```sql
CREATE TABLE IF NOT EXISTS agent_audit_log (
    id              BIGINT        NOT NULL COMMENT '雪花ID',
    user_id         VARCHAR(64)   DEFAULT NULL COMMENT '用户ID',
    tool_name       VARCHAR(64)   DEFAULT NULL COMMENT '工具名',
    tool_args       TEXT          COMMENT '工具参数（JSON）',
    result_status   VARCHAR(32)   DEFAULT NULL COMMENT '结果状态',
    receipt_no      VARCHAR(64)   DEFAULT NULL COMMENT '回执编号',
    create_time     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_user_id (user_id),
    KEY idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工具调用审计日志';
```

> 如果 AI 模块运行时发现还有其他缺表，请按同样方式建（实体类名 → `@TableName` 注解 → 字段看 Java 类）。

### ✅ 修复 3：配置大模型 API Key（必做）

服务器上**必须设置**环境变量（不在代码里硬编码）：

```bash
# Docker 容器里或 systemd 配置中
DEEPSEEK_API_KEY=sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
```

对应的 yml 配置（已在源码里，确认一下就行）：

```yaml
# application.yml 已有，不用改
llm:
  base-url: https://api.deepseek.com
  model: deepseek-chat
  connect-timeout: 10
  read-timeout: 60
  temperature: 0.7
  max-retries: 2
  max-concurrent: 5
  fallback-message: "抱歉，智能助手暂时无法响应，请稍后再试，或联系人工客服。"
```

---

## 三、AI 接口完整清单

> 以下接口**源码已全部实现**，修复上面 3 件事 + 重新打包部署后即可生效。
> 鉴权：所有接口需登录（JWT），`Authorization: Bearer <token>`。
> 通用响应体：若依 `AjaxResult` → `{ code: 200, msg: "操作成功", data: ... }`

### 3.1 多轮对话（主入口）⭐ 前端对接首选

#### GET /llm/route — 智能体问答路由（推荐主入口）

> 内部自动判断是业务数据问答（走工具取数）、制度知识问答（走 RAG 检索）还是闲聊，返回统一结构。支持多轮会话续接。

**请求参数：**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| message | String | ✅ | 用户问题 |
| side | String | ❌ | 端标识，默认 `farmer`（前端传这个） |
| conversationId | Long | ❌ | 已有会话 ID，不传则新建会话 |

**响应 `data` 结构：**

```json
{
  "routeType": "BUSINESS_DATA",    // BUSINESS_DATA=业务数据 / KNOWLEDGE=制度问答 / CHITCHAT=闲聊 / UNKNOWN=无法识别
  "routeName": "业务数据问答",
  "status": "REPLY",              // REPLY=直接回复 / NEED_CONFIRM=需二次确认（写操作）/ NEED_PARAMS=缺参追问 / FAILED=失败
  "answer": "你今天有 2 个待办任务...",
  "source": "数据来源：业务系统（工具：QueryTodayTasksTool）",
  "confirmToken": null,           // 状态为 NEED_CONFIRM 时返回，前端带此 token 调 /llm/tool/confirm 执行
  "receiptNo": null,              // 写操作执行成功后返回的业务回执编号
  "toolName": "QueryTodayTasksTool",
  "costMs": 342,                  // 本轮处理耗时（毫秒）
  "conversationId": 1234567890123 // 会话ID，前端下次续接对话时传回来
}
```

**写操作（开工/完工）的二次确认流程：**

```
前端发：  GET /llm/route?message=帮我开始作业&conversationId=xxx
后端回：  status=NEED_CONFIRM, confirmToken="abc123", answer="已找到可开工的任务：兴安镇耕地一号..."
前端展示：弹窗让用户「确认开工」
前端发：  GET /llm/tool/confirm?token=abc123
后端回：  status=REPLY, receiptNo="RK-20261125-001", answer="开工成功，作业单号 xxx..."
```

---

#### GET /llm/tool — 工具调用（不推荐前端直接调，内部用）

> 可以传入 `systemPrompt` + `message`，让大模型选择并执行业务工具。返回 `ToolConversation`。前端一般不用直接调，`/llm/route` 内部已经覆盖了。

**请求参数：**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| message | String | ✅ | 用户消息 |
| systemPrompt | String | ❌ | 自定义系统提示词 |

**响应 `data`（`ToolConversation`）：**

```json
{
  "status": "REPLY",              // REPLY / NEED_CONFIRM / NEED_PARAMS / FAILED
  "reply": "开工成功...",
  "confirmToken": null,           // NEED_CONFIRM 时有值
  "summary": null,                // 写操作的确认摘要
  "receiptNo": "RK-20261125-001",
  "toolName": "StartWorkTool",
  "toolArguments": "{\"taskId\":\"T001\"}"
}
```

---

#### GET /llm/tool/confirm — 写操作二次确认

> 前端拿到 `confirmToken` 后调此接口执行实际写操作（开工、完工、提交异常等）。

**请求参数：**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| token | String | ✅ | 上一步返回的 confirmToken |

**响应同 `/llm/tool` 的 `ToolConversation` 结构。**

---

### 3.2 原始对话 & 智能体对话（测试/调试用）

#### GET /llm/chat — 原始对话（不带系统提示词）

```
GET /llm/chat?message=你好
响应 data: "你好！我是作业助手..."
```

#### GET /llm/agent — 指定智能体对话

```
GET /llm/agent?agent=MA_01&message=今天有什么任务
# agent 可选值：MA_01(作业助手) / MA_02(结算助手) / MA_03(制度问答助手)
```

#### GET /llm/intent — 意图识别（返回结构化结果）

```
GET /llm/intent?message=帮我开始作业
响应 data:
{
  "intent": "START_WORK",
  "intentName": "开工",
  "confidence": 0.92,
  "parameters": { "taskId": null },
  "missingParams": ["taskId"],
  "needFollowUp": true,
  "followUpQuestion": "请问你要开哪一个作业单？"
}
```

---

### 3.3 会话留存（历史记录）

#### GET /agent/conversation/list — 分页查询当前用户的会话列表

**请求参数：**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| pageNum | int | ❌ | 页码，默认 1 |
| pageSize | int | ❌ | 每页条数，默认 10 |
| nickName | String | ❌ | 按昵称模糊过滤 |
| side | String | ❌ | 端过滤 |
| beginTime | String | ❌ | 开始时间 yyyy-MM-dd HH:mm:ss |
| endTime | String | ❌ | 结束时间 |

**响应（若依 TableDataInfo）：**

```json
{
  "code": 200,
  "msg": "操作成功",
  "rows": [
    {
      "id": "1234567890123",
      "userId": "15888888888",
      "userName": "15888888888",
      "nickName": "陈有福",
      "side": "farmer",
      "title": "今天有哪些任务",
      "messageCount": 8,
      "lastMessageTime": "2026-11-25 10:30:00",
      "createTime": "2026-11-25 10:28:00",
      "expireTime": "2027-05-24 10:28:00"
    }
  ],
  "total": 1
}
```

#### GET /agent/conversation/{id} — 查询会话详情（含全部消息）

```
GET /agent/conversation/1234567890123

响应 data:
{
  "conversation": { /* 同上会话对象 */ },
  "messages": [
    {
      "id": "1234567890124",
      "conversationId": "1234567890123",
      "role": "user",
      "content": "今天有哪些任务？",
      "routeType": null,
      "sourceLabel": null,
      "status": null,
      "toolName": null,
      "receiptNo": null,
      "bizRefNo": null,
      "bizRefType": null,
      "confirmToken": null,
      "costMs": null,
      "createTime": "2026-11-25 10:28:10"
    },
    {
      "id": "1234567890125",
      "conversationId": "1234567890123",
      "role": "assistant",
      "content": "你今天有 2 个待办任务...",
      "routeType": "BUSINESS_DATA",
      "sourceLabel": "数据来源：业务系统（工具：QueryTodayTasksTool）",
      "status": "REPLY",
      "toolName": "QueryTodayTasksTool",
      "receiptNo": null,
      "bizRefNo": "T-20261125-001",
      "bizRefType": "TASK",
      "confirmToken": null,
      "costMs": 342,
      "createTime": "2026-11-25 10:28:12"
    }
  ]
}
```

---

## 四、已注册的业务工具清单

Spring 启动时会自动扫描所有实现 `AgentTool` 接口的 Bean，当前已注册（从源码确认）：

| 工具类 | name() | 类型 | 说明 |
|---|---|---|---|
| QueryTodayTasksTool | 查询今日任务 | 读 | 取当前用户待作业/进行中任务 |
| ClaimTaskTool | 接单 | 写（需确认） | 用户接收任务，状态变 claimed |
| StartWorkTool | 开工 | 写（需确认） | 开始作业，生成作业单，轨迹开始记录 |
| EndWorkTool | 完工 | 写（需确认） | 结束作业，提交核算 |
| QueryMyWorkOrdersTool | 查询我的作业单 | 读 | 作业单列表与状态 |
| QueryWorkOrderBillingTool | 作业单计费查询 | 读 | 作业单面积/金额明细 |
| QuerySettlementTool | 查询结算 | 读 | 结算单列表、待结算金额、扣减明细 |
| QueryMyAlertsTool | 查询我的异常 | 读 | 用户上报的异常列表 |
| QueryAlertDetailTool | 查询异常详情 | 读 | 异常工单详情 |
| SubmitAlertTool | 提交异常 | 写（需确认） | 发起异常工单 |
| QueryFaqTool | FAQ 搜索 | 读 | 帮助/常见问题 |
| CheckOutOfBoundTool | 越界检查 | 读 | 作业轨迹是否越出地块边界 |
| AnalyzeAnomalyTool | 异常分析 | 读 | 对作业异常做原因分析 |
| GetDispatchSuggestionTool | 派单建议 | 读 | 基于农机/地块/时间给派单建议 |
| QueryPricingRuleTool | 计价规则查询 | 读 | 单价、面积换算、扣减规则 |

> 所有写工具自动进入二次确认流程（`NEED_CONFIRM` → `confirmToken` → `/tool/confirm`），不需要每个工具单独实现确认逻辑。

---

## 五、部署步骤

修复完上面 3 件事（pom.xml + SQL + 环境变量）后：

```bash
# 1. 本地构建（在后端源码根目录，包含 pom.xml 的那个目录）
mvn clean package -DskipTests

# 2. 确认打包产物大小（应比之前大很多，包含 AI 模块类）
ls -lh Agri-CMS-admin/target/Agri-CMS-admin.jar

# 3. 上传到服务器并重启 cms 服务
# Docker 方式：
docker cp Agri-CMS-admin/target/Agri-CMS-admin.jar <容器名>:/app/
docker restart <容器名>

# systemd 方式：
scp Agri-CMS-admin/target/Agri-CMS-admin.jar <user>@<host>:/path/to/service/
systemctl restart cms
```

## 六、前端对接侧的变化

后端部署完成后，前端只做一件事：把 `src/api/agent.ts` 里的 Mock 调用替换为真实请求。

核心映射：

| 前端函数 | 替换为真实接口 |
|---|---|
| `askAgent(text)` | `GET /llm/route?message={text}&conversationId={sessionId}` |
| `executeAgentAction(action, params)` | `GET /llm/tool/confirm?token={confirmToken}` |
| `listSessions()` | `GET /agent/conversation/list` |
| `getSession(id)` | `GET /agent/conversation/{id}` |
| `saveSession()` | 可不调（后端自动留存，前端本地仍存一份） |
| `deleteSession(id)` | 需后端补 `DELETE /agent/conversation/{id}`（当前后端源码没有这个，可选） |

前端具体怎么改可以等后端部署好之后再联调，现在**先让后端把部署搞定**。

---

## 七、快速验证清单

后端部署好之后，前端同学可以用以下 URL 快速验证 AI 模块是否生效：

```bash
# 登录拿 token
curl -X POST "http://82.156.224.217/prod-api/login?phoneNumber=15888888888"

# 验证 AI 模块是否加载（不再返回 "No static resource"）
curl -H "Authorization: Bearer <token>" \
     "http://82.156.224.217/prod-api/llm/chat?message=hello"

# 验证主入口（应该返回 RoutedAnswer 结构）
curl -H "Authorization: Bearer <token>" \
     "http://82.156.224.217/prod-api/llm/route?message=今天有什么任务"

# 验证会话留存接口
curl -H "Authorization: Bearer <token>" \
     "http://82.156.224.217/prod-api/agent/conversation/list?pageNum=1&pageSize=10"
```

预期：不再是 `{"msg":"No static resource...","code":500}`，而是返回 `{"code":200,"msg":"操作成功","data":...}`。
