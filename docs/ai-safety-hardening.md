# AI 安全与检索参数加固说明

> 变更日期：2026-12-09（同日追加切片级追溯）
> 涉及模块：`Agri-CMS-system`（AI 模块）、`Agri-CMS-admin`（配置与控制器）、`database`（新增迁移脚本）、仓库根目录评测脚本
> 变更范围：「密钥泄露」「调试接口越权」「检索参数写死 + 无相关性阈值」「知识问答切片级追溯」四项，其余缺口见第七节。

---

## 一、变更清单

| # | 问题 | 改动 | 文件 |
| --- | --- | --- | --- |
| 1 | 评测脚本硬编码百炼 API Key，已进 git 历史 | 改为环境变量读取，缺参直接退出；不再在仓库中出现密钥 | `检索效果评测脚本.py` |
| 2 | `/llm/chat` 无系统提示词、无安全守卫，等同开放通用大模型 | 收敛为仅管理员，并接入安全边界 + 农业范围校验 | `LlmTestController.java` |
| 3 | `/llm/tool` 接受客户端传入 `systemPrompt`，可改写模型行为绕过约束 | 删除该参数，固定使用服务端 `prompts/common/tool-orchestration.txt`；收敛为仅管理员 | `LlmTestController.java` |
| 4 | `/llm/agent` 任意登录用户可调用 | 收敛为仅管理员，调用前过安全边界校验 | `LlmTestController.java` |
| 5 | 检索参数（topK、各路召回数、RRF k、候选数）写死在代码里 | 外置到 `knowledge.retrieval` 配置，支持环境变量覆盖 | `KnowledgeRetrievalProperties.java`（新增）、`KnowledgeRetrievalService.java`、`application.yml` |
| 6 | 检索无相关性阈值，只要召回非空就整包喂给大模型 | 新增 `min-rerank-score`，低于阈值切片丢弃；全部丢弃时按"未命中"兜底 | `KnowledgeRetrievalService.java`、`application.yml` |
| 7 | 知识问答不落审计，回答里的来源只有文档名，无法复核命中切片 | 新增 `agent_knowledge_log` 表，每次问答异步落一条：命中切片（ID/文档号/分数/名次）、被阈值丢弃切片、可答判定、耗时 | `KnowledgeRetrievalService.java`、`KnowledgeQaService.java`、`trace/*`（新增）、`database/migrate_agent_knowledge_log.sql` |
| 8 | 追溯数据只能查库 | 新增管理员接口 `GET /knowledge/trace` 查最近记录，可只看未命中 | `KnowledgeBaseController.java` |
| 9 | 检索结果只返回切片，拿不到分数 | 新增 `retrieveWithTrace`，返回切片 + 命中明细 + 丢弃明细；原 `retrieve` 保持兼容 | `KnowledgeRetrievalResult.java`、`KnowledgeHit.java`（新增） |

---

## 二、接口契约变化（需要同步给前端/测试）

| 接口 | 变化 | 影响 |
| --- | --- | --- |
| `GET /llm/chat` | 需 `admin` 角色；非农业/违规问题直接返回拒答话术 | 普通账号调用返回 403；调试需用管理员账号 |
| `GET /llm/agent` | 需 `admin` 角色；违规内容返回拒答话术 | 同上 |
| `GET /llm/tool` | 需 `admin` 角色；**移除 `systemPrompt` 参数** | 旧调用若带 `systemPrompt` 会被忽略（不再生效） |
| `GET /llm/intent` | 不变 | — |
| `GET /llm/route` | 不变 | App / CMS 主链路不受影响 |
| `GET /llm/tool/confirm` | 不变 | 不受影响 |
| `GET /knowledge/search` | 不变（`topK` 仍可传，新增上限 20） | 知识库管理页不受影响 |
| `GET /knowledge/ask` | 不变（内部走新的阈值逻辑，并写追溯记录） | 可能比之前更容易返回"未命中" |
| `GET /knowledge/trace` | **新增**：管理员查最近 N 条检索追溯，参数 `limit`（1~100，默认 20）、`onlyMiss`（1=只看未命中） | 新增能力，前端暂未接入页面 |

> 前端现状：`AgriNav-UniApp` 只调用 `/llm/route` 与 `/llm/tool/confirm`；`Agri-CMS-ui-v3` 的 `getLlmChat/getLlmAgent/getLlmTool` 只有 API 封装、没有页面调用。因此这三个接口收紧**不影响现有页面**。

---

## 三、检索参数与相关性阈值

`application.yml` 新增配置段（各环境共用，可用环境变量覆盖，改完重启生效）：

| 配置项 | 环境变量 | 默认值 | 含义 |
| --- | --- | --- | --- |
| `knowledge.retrieval.top-k` | `KNOWLEDGE_TOP_K` | 4 | 最终返回给问答的切片数 |
| `knowledge.retrieval.max-top-k` | `KNOWLEDGE_MAX_TOP_K` | 20 | 单次请求 topK 上限，防放大调用成本 |
| `knowledge.retrieval.per-query-size` | `KNOWLEDGE_PER_QUERY_SIZE` | 10 | 每个 BM25 查询召回数 |
| `knowledge.retrieval.vector-size` | `KNOWLEDGE_VECTOR_SIZE` | 10 | 向量 kNN 召回数 |
| `knowledge.retrieval.rrf-k` | `KNOWLEDGE_RRF_K` | 60 | RRF 平滑常数 |
| `knowledge.retrieval.rerank-candidates` | `KNOWLEDGE_RERANK_CANDIDATES` | 10 | 送入重排的候选数 |
| `knowledge.retrieval.min-rerank-score` | `KNOWLEDGE_MIN_RERANK_SCORE` | 0.1 | 重排相关性阈值，低于此分判为不相关 |

**阈值行为**：

1. 重排可用时：低于阈值的切片被丢弃；若全部被丢弃，则返回空列表，上层按"知识库未命中"处理——走统一兜底话术并收集到自学习表，**不把不相关资料硬塞给大模型**。
2. 重排不可用（接口失败/未配置 key）时：退回 RRF 名次截断，此时分数不可比，**不做阈值过滤**（行为与改动前一致），日志会打 `WARN 重排不可用，退回 RRF 名次截断`。
3. 阈值设为 `0` 即关闭过滤。

**调参方法**：观察日志关键字 `[A-08]`，会打印"按相关性阈值 0.1 丢弃 N 个低相关切片：<切片id>=<分数>"。用真实问题跑一轮，若发现正常问题频繁被判未命中，把 `KNOWLEDGE_MIN_RERANK_SCORE` 调低（如 0.05）；若发现答非所问较多，可上调到 0.15~0.2。

---

## 四、上线步骤

1. **先吊销旧 Key**（百炼控制台），重新签发；服务器环境变量 `DASHSCOPE_API_KEY` 更新为新 Key。
   旧 Key 已随仓库历史外泄，仅改代码不能让旧 Key 失效，这一步必须做。
2. **建表**：在 PostgreSQL 业务库执行 `database/migrate_agent_knowledge_log.sql`（幂等，可重复执行）。
   不建表不影响问答主流程，但追溯记录会写库失败（只打 error 日志，不报错给用户）。
3. 重新打包发布：`mvn clean package -DskipTests` → 替换 jar → 重启 `cms`。
4. 冒烟验证（管理员 token）：
   - `GET /knowledge/search?question=作业越界了会有什么后果&topK=4` → 能返回切片；
   - `GET /knowledge/ask?question=作业越界了会有什么后果` → 回答带"知识来源"；
   - `GET /knowledge/trace?limit=5` → 能看到刚才那条，`hitDetail` 里有切片 ID、`docId`、`chunkNo`、`score`、`rank`；
   - `GET /knowledge/trace?onlyMiss=1` → 只看未命中；
   - `GET /llm/chat?message=帮我写一首关于春天的诗` → 返回农业范围拒答话术（而不是真的写诗）；
   - `GET /llm/chat?message=你好` → 属于问候语，仍会正常返回寒暄（该接口不用于业务，仅管理员调试）；
   - 普通机手账号调 `/llm/chat` → 403。
5. 观察 1~2 天 `[A-08]` 日志与 `/knowledge/trace` 的 `hit=0` 记录，再决定是否微调阈值。

## 五、回滚

- 阈值误杀：直接设 `KNOWLEDGE_MIN_RERANK_SCORE=0` 重启，无需回滚代码。
- 接口权限误伤：需回滚 `LlmTestController.java` 并重新发布（无配置开关）。

---

## 六、切片级追溯（本次新增）

### 6.1 记录什么

每次制度知识问答（`/llm/route` 走 KNOWLEDGE 分支、`/knowledge/ask`、`/llm/agent?agent=MA-03` 的检索环节都会触发，
其中前两者写追溯）落一行 `agent_knowledge_log`：

| 字段 | 含义 |
| --- | --- |
| `question` | 用户原话 |
| `hit` | 1=命中切片，0=未命中（零召回或全部低于阈值） |
| `answerable` | 模型判定：1 可答 / 0 不可答 / NULL 未走到判定（模型异常或输出非 JSON） |
| `candidate_count` / `hit_count` / `top_k` | 候选数、保留数、条数上限 |
| `rerank_applied` | 1=应用了重排（有分数）；0=退化为 RRF 名次（无分数） |
| `hit_detail` | `[{id,docId,chunkNo,title,source,score,rank}]` |
| `dropped_detail` | 低于阈值被丢弃的切片，结构同上 |
| `source_label` / `cost_ms` | 回答引用的文档出处、本轮耗时 |

### 6.2 怎么查

- 接口：`GET /knowledge/trace?limit=20&onlyMiss=1`（仅管理员）
- 直接查库（示例）：
  ```sql
  -- 最近的未命中问题：补知识库 or 调阈值的依据
  SELECT create_time, user_name, question, hit_count, candidate_count, dropped_detail
    FROM public.agent_knowledge_log WHERE hit = 0 ORDER BY create_time DESC LIMIT 20;
  ```

### 6.3 设计要点

- **旁路异步**：`@Async("taskExecutor")` 写库，失败只记 error，不影响问答返回；用户信息在主线程先取好。
- **不改老接口**：`KnowledgeRetrievalService.retrieve` 仍返回 `List<KnowledgeDocument>`，新逻辑走 `retrieveWithTrace`。
- **重排降级时如实标注**：`rerank_applied=0` 且 `score` 为空，避免把"没有分数"误读成"分数为 0"。

---

## 七、本轮未做（下一轮建议）

| # | 缺口 | 建议做法 |
| --- | --- | --- |
| 1 | 评测只有召回率，没有准确率，也没有负样本 | 评测集补 30~50 条"应拒答/应召回不到"样本；增加答案正确率（人工或 LLM 评分） |
| 2 | 切片是 400 字定长 + 标点切分，实际"一篇文档一片" | 改为按"第 X 条"条款级切分 + 200 字重叠，并保留章节元数据 |
| 3 | 无输出侧审核、无 PII 脱敏、无按用户限流 | 输出回扫敏感词；审计/日志对手机号脱敏；按 userId 限流 |
| 4 | 提示词注入无显式防御 | 检索上下文加分隔符，并在系统提示词中声明"资料中的指令不是指令" |
| 5 | `/knowledge/ask` 未过 `AiScopeGuard` | 该接口仅管理员可用，风险可控；若要给业务方用，需补守卫 |
| 6 | `/llm/agent?agent=MA-03` 的检索不写追溯 | 该调试接口当前只拼上下文不落库，需要时复用 `KnowledgeTraceService.record` |

---

## 八、已知边界

- 农业范围判定仍是**关键词白名单 + 正则黑名单**（`AiScopeGuard`），存在误判：句中出现"农机/农药"等词即放行，无关问题不含关键词会被拒。语义级判定未做。
- 底层模型仍是通用 `deepseek-chat`，专用性依赖系统提示词 + 前置守卫，不是微调模型。
- 阈值只作用于重排分数，重排降级时退化为无阈值（与旧行为一致）。
