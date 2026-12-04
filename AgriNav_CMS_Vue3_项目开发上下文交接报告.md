# AgriNav CMS Vue3 项目开发上下文交接报告

> 生成时间：2026-12-03
> 审计基线：`smart-agriculture` @ `develop` / `6ca09c8`
> 适用对象：接续本项目的前端/全栈模型或开发者
> 本轮性质：**只读核实 + 文档编写**。未修改业务代码与配置，未调用任何接口，未执行 Git 修改操作，未启动或重启服务。

---

## 0. 如何使用本报告

1. 第 1–2 章是"项目是什么、现在在哪"；第 3–5 章是"已经做了什么"；第 6 章是"还差什么"；第 7–8 章是"怎么干活"。
2. 第 9 章「长期开发约束」是硬性红线，任何任务开始前必须先读。
3. 全文结论均标注证据来源，标记含义：

| 标记 | 含义 |
|---|---|
| 【源码·本轮】 | 本次交接时直接读取源码/配置核对 |
| 【Git·本轮】 | 本次 `git status / log / rev-parse` 只读查询 |
| 【历史构建】 | 此前轮次的 `npm run build` 结果，**不代表本轮构建** |
| 【历史浏览器】 | 此前轮次真实登录后的页面操作验证 |
| 【历史 Network】 | 此前轮次真实请求观测到的状态码/响应 |
| 【待核实】 | 尚未验证，不得当作事实使用 |

4. 若历史报告与当前源码冲突，**以当前源码为准**，冲突点已集中记录在第 11 章。

---

## 1. 项目概览

### 1.1 路径与仓库

| 项 | 值 | 证据 |
|---|---|---|
| 工作区根目录 | `d:\HBNU\3-1\PBL_agri`（**不是 Git 仓库**） | 【源码·本轮】 |
| Git 仓库根 | `D:\HBNU\3-1\PBL_agri\smart-agriculture` | 【Git·本轮】 |
| 远程 | `origin` → GitHub `yeaonaiwoyehe/smart-agriculture` | 【Git·本轮】 |
| CMS 后端根 | `smart-agriculture/AgriNav-CMS-dev-117a7a186108ddd50ee96286ca5b48e94da416bc` | 【源码·本轮】 |
| CMS 前端根 | 上述目录下 `Agri-CMS-ui-v3` | 【源码·本轮】 |
| 其他同级目录 | `AgriNav-APP-master-*`（App）、`AgriNav-GPS-dev-*`（GPS）、`AgriNav-UniApp`（**本项目禁止触碰**）、`database`、`deploy`、`docs`、`output` | 【源码·本轮】 |

### 1.2 后端模块划分（仅只读了解，不修改）

`AgriNav-CMS-dev-.../` 下：`Agri-CMS-admin`（Web 层 Controller）、`Agri-CMS-common`、`Agri-CMS-framework`（Security/DataScope/AOP）、`Agri-CMS-system`（领域 Service/Mapper/VO）、`Agri-CMS-quartz`（定时任务）、`Agri-CMS-generator`、`sql/`、`doc/`。

- 系统管理相关 Controller 位于 `Agri-CMS-admin/src/main/java/com/agri/cms/web/controller/{system,monitor,ai}`。
- 权限与数据范围核心：`SecurityConfig`、`DataScopeAspect`、`SysUserServiceImpl`、`SysDeptServiceImpl` 等。

### 1.3 前端技术栈与规模

| 项 | 值 | 证据 |
|---|---|---|
| Node / npm | v24.8.0 / 11.6.0 | 【源码·本轮】 |
| 框架 | Vue 3.5（`<script setup>` 组合式 API）+ Vite 5.4 | 【源码·本轮】 |
| UI | Element Plus 2.8.8 + `@element-plus/icons-vue` | 【源码·本轮】 |
| 图表 / 地图 | ECharts 5.5、`@amap/amap-jsapi-loader` | 【源码·本轮】 |
| 状态 / 路由 | Pinia 2.2、vue-router 4.4（**hash 模式**） | 【源码·本轮】 |
| 其他 | `js-cookie`（仅存 `size`/`sidebarStatus` 等 UI 偏好，**不存 Token**）、`sass`、`vite-plugin-svg-icons` | 【源码·本轮】 |
| 构建产物 | `dist/`，静态资源在 `dist/static/` | 【源码·本轮】 |
| 视图规模 | `src/views` 共 **21 个 .vue**，合计 **9836 行**（本轮实测） | 【源码·本轮】 |
| 服务层规模 | `services/api.js` 96 个函数 + 3 常量；`services/remote.js` 90 个导出；`utils/adapter.js` 43 个转换函数 | 【源码·本轮】 |
| 最大文件 | `FarmWorkList.vue 1236`、`DispatchBoard.vue 1041`、`SystemManage.vue 1003`、`LandList.vue 842`、`WorkorderList.vue 801` | 【源码·本轮】 |

### 1.4 前端分层架构（必须遵守）

```
HTTP 请求链路（请求方向）：
views / layouts / components
        │  只调用 services/api.js 导出的业务函数（个别旧页面仍直连 @/api/*，见 4.3）
        ▼
services/api.js          业务语义层：参数整形、响应解包、错误分类(classifyApiError)
        │
        ▼
services/remote.js       后端路径层：函数名 ↔ HTTP 路径/方法（按《AgriNav接口清单.md》生成）
        │
        ▼
api/xx-module.js         接口清单层（02-machinery / 04-land / 07-dispatch / 10-system …），api/index.js 统一 re-export
        │
        ▼
utils/request.js         HTTP 请求层：**原生 fetch 实现（无 axios 依赖）**：注入 token、统一错误、返回完整 AjaxResult

响应转换旁路（不在 HTTP 请求链路上）：
utils/adapter.js         services/api.js 的响应转换依赖：后端实体/VO → 视图模型（**白名单映射**，禁止透传敏感字段）
```

- 上图为**调用方向**：请求自上而下沿 `views → services/api.js → services/remote.js → api/* → utils/request.js` 到达后端；响应原路返回后由 `api.js` 解包，再交给 `adapter.js` 转成视图模型。
- `adapter.js` 是 `services/api.js` 的**响应转换依赖**，负责后端数据到视图模型的白名单映射，**不属于 HTTP 请求链路**；请求链路与数据转换职责分开描述。
- `utils/request.js` 基于原生 `fetch` 实现（`package.json` 无 axios 依赖），导出 `get/post/put/patch/del/download`，返回**完整** `{ code, msg, data }`，业务层自行解包。
- 目录职责：`src/api`（按模块的接口封装）、`src/services`（业务编排 + 后端路径）、`src/utils`（request/adapter/amap/权限工具）、`src/views`（页面）、`src/router`（静态路由与菜单分组）、`src/stores`（user/permission/app 等）、`src/layouts`（MainLayout/Sidebar/Topbar/GlobalAssistant）、`src/components`（通用组件，如 FarmMap/AmapMap/ImageUpload）。

### 1.5 登录与权限链路

```
login.vue → api/login.js(getCaptcha, login)  → POST /login
  → 存 token（sessionStorage，key=`Admin-Token`，按浏览器标签页隔离；
     首次读取时一次性清理 localStorage 遗留旧 Token；
     隐私模式/存储不可用时降级为内存态，认证仍依赖后端校验）
  → stores/user getUserInfo → GET /getInfo（userId/userName/nickName/avatar/deptId/roles/permissions）
  → stores/permission generateRoutes → GET /getRouters
  → 管理员：注册全部 businessRoutes
     非管理员：按后端菜单字符串模糊匹配出 allowedMenuKeys，仅注册命中的页面
  → Sidebar 通过 stores/app.visible(key) 过滤菜单
```
证据：【源码·本轮】`src/utils/request.js`（Token 读写与 401 统一出口）、`src/utils/auth.js`（兼容 shim，委托 request.js）、`src/stores/permission.js`、`src/stores/app.js`、`src/router/index.js`。

> Token 存储实现（2026-12-03 源码核实）：唯一存储位置在 `utils/request.js`（sessionStorage，key=`Admin-Token`）；`utils/auth.js` 仅是兼容 shim（`getToken/setToken/removeToken` 委托给 `request.js`）；`js-cookie` 只存 `size`/`sidebarStatus` 等 UI 偏好，**不存 Token**。

> 注意：非管理员的路由可用性是"字符串别名匹配"推导（`ROUTE_ALIASES` / `SYSTEM_MENU_PATTERN`），不是后端菜单与前端路由的严格映射，存在漏页/误开风险，**从未用受限账号验证**【待核实】。

---

## 2. 当前项目实际状态

### 2.1 Git（只读查询，未做任何修改）

| 项 | 值 | 证据 |
|---|---|---|
| 当前分支 | `develop`（upstream `origin/develop`，ahead/behind = `0 0`，无偏离） | 【Git·本轮】 |
| HEAD | `6ca09c8` · 2026-12-02 07:26 · `feat(cms): 字典维护入口接入与地块边界分组接入` | 【Git·本轮】 |
| 工作区变更（统计时点：**本文档生成前**） | **37 项**：21 修改 / 3 删除 / 13 未跟踪 | 【Git·本轮】 |
| 工作区变更（统计时点：**本文档生成后**） | **38 条 porcelain 记录** = 既有 37 项 + 本次新增的 1 个交接文档（未跟踪） | 【Git·本轮】 |

> 时间点说明：37 项是生成交接文档之前的既有变更；本文档写入后工作区新增 1 个未跟踪文件，`git status --porcelain` 共 38 条记录。两者不是矛盾，而是统计时点不同。

关键变更（节选，完整清单请以 `git status` 为准）：

- 修改：`services/{api,remote}.js`、`utils/adapter.js`、`stores/permission.js`、`router/index.js`、`views/system/SystemManage.vue`、`views/system/BusinessDictPanel.vue`、`views/{land,machine,dispatch,monitor,workorder,settlement,agent}/*`、`components/{AmapMap,FarmMap}.vue` 等。
- 删除（已完成清理）：`views/agent/AgentManage.vue`、`ToolManage.vue`、`WorkflowDesigner.vue`（无后端契约的 Agent 配置页）。
- 新增未跟踪：`views/system/{DeptPanel,PostPanel,NoticePanel,ProfilePanel,SystemDictPanel}.vue`、`components/AddressCascade.vue`、`api/field/square.js` 相关改动、5 份 CMS 审计 md、`.workbuddy/`、`vite.config.js.timestamp-*.mjs`（构建临时产物）。

> 交接提示：这些变更**尚未提交**。是否提交、如何拆分 commit 由用户决定；新模型不得擅自执行 Git 写操作。

### 2.2 最近完成的开发阶段

S14.11A–S14.11I（系统字典 / 部门 / 岗位 / 通知公告 / 个人中心 / 用户 / 角色只读接入 + 超管权限矩阵纠偏）与 S14.12 全量审计。详见第 5 章。

### 2.3 运行状态

- 开发服务器端口 **5180**，本轮**未启动、未重启、未访问**；是否有历史实例在跑未知【待核实】。
- 生产配置与地图 Key 现状见 7.3。

---

## 3. 页面与业务模块

### 3.1 路由统计（口径：`src/router/index.js` 当前源码）

| 类别 | 数量 | 说明 |
|---|---|---|
| 常量路由 | **2** | `/login`、`/`（RootLayout，redirect 到 /login，内含 `/dashboard`） |
| 业务路由（动态注册） | **12** | lands / machines / farmwork / dispatch / monitor / workorders / settlement / reports / agent×3 / system |
| 兜底路由 | **1** | `:pathMatch(.*)*` → NotFound，挂载在 RootLayout 下 |
| **路由总数** | **15** | **2 条常量 + 12 条业务 + 1 条兜底** |
| 侧边栏入口 | **13** | **Dashboard 1 个 + 业务入口 12 个**（业务管理 8 + AI 智能体 3 + 系统管理 1） |

结论：**菜单、路由、页面文件三者一一对应，未发现悬空菜单项**【源码·本轮】。

### 3.2 模块明细

| 模块 | 路由 / 组件 | 核心功能 | 主要真实接口 | 已完成 | 验证状态 |
|---|---|---|---|---|---|
| 运营总览 | `/dashboard` · `views/dashboard/Dashboard.vue` | 地块/农机/热力/完成率/活跃率/审计量 | `GET /landPlot`、`POST /agriculturalMachinery/list`、`/landPlot/heatmap`、`/screen/*`、`/agent/audit/list` | 真实数据 + 分模块错误隔离 | 【历史浏览器】页签级验证；【历史 Network】接口可用 |
| 地块管理 | `/lands` · `views/land/LandList.vue` | 列表、地图、边界校验、分组、删除、导入 | `/landPlot`、`/landPlot/{id}`、`/landPlot/boundary/check`、`/landPlot/groups`、`/landPlot/import/*` | 分页全量抓取、边界校验、分组只读 | 【历史浏览器】列表/地图；写操作未验证 |
| 农机与农机手 | `/machines` · `views/machine/MachineList.vue` | 农机列表、类型维护、上下架、图片 | `/agriculturalMachinery/*`、`/agriculturalMachineryType/*`、`/crop` | 真实 CRUD（含写）、图片多图适配 | 【历史浏览器】列表/编辑回填；【历史 Network】字段核对 |
| 农田作业管理 | `/farmwork` · `views/farmWork/FarmWorkList.vue` | 作业需求增删改查、作物/作业项 | `/farmWork/*`、`/crop`、`/fieldWork/*` | 真实 CRUD（**直连 `@/api`**） | 【历史浏览器】列表；写未验证 |
| 作业调度 | `/dispatch` · `views/dispatch/DispatchBoard.vue` | 需求列表、派单/改派/接单/退回、统计 | `/dispatch/list`、`/dispatch/stats` 等 | 按后端数据归属约束接入；避免写副作用 | 【历史浏览器】列表；写未验证 |
| 实时作业监控 | `/monitor` · `views/monitor/Monitor.vue` | 农机位置、地块叠加、作业单联动 | `listMachines/listLands/listWorkorders`、轨迹接口 | 真实数据组合展示 | 【历史浏览器】页面渲染 |
| 轨迹与面积核算 | `/workorders` · `views/workorder/WorkorderList.vue` | 工单审核/退回、轨迹回放、异常、面积核算 | `/workOrder/*`、`/effectiveTrajectory/*`、`/reviewRequest/*` | 真实只读 + 审核写操作 | 【历史浏览器】列表/详情；审核写未验证 |
| 内部结算 | `/settlement` · `views/settlement/Settlement.vue` | 对账单、明细、价格规则、导出 | `/settlement/*`、`/pricingRule/*` | 真实接入；扣减规则无后端契约已明示 | 【历史浏览器】列表 |
| 统计报表 | `/reports` · `views/report/Report.vue` | 区域统计、省份下钻 | `/screen/*`、`/landPlot/province*` | 真实接入 | 【历史浏览器】图表渲染 |
| Agent 工作台 | `/agent/workbench` · `views/agent/Workbench.vue` | 多 Agent 对话、调度建议 | `/agent/conversation/*`、`/llm/route`（**受开关控制**） | 无后端契约的配置页已删除；会话/LLM 默认关闭 | 【历史浏览器】页面；开关未开启验证 |
| Agent 知识库 | `/agent/knowledge` · `views/agent/KnowledgeBase.vue` | 知识检索、FAQ | `/knowledge/*` | 真实接入 | 【历史浏览器】检索 |
| Agent 运行监控 | `/agent/monitor` · `views/agent/AgentMonitor.vue` | 调用审计、告警 | `/agent/audit/list`、`/agent/alert/list` | 审计真实；聚合统计无契约已明示 | 【历史浏览器】列表 |
| 系统管理 | `/system` · `views/system/SystemManage.vue` + 6 个子面板 | 用户/角色/部门/岗位/系统字典/业务字典/通知公告/个人中心/登录日志/操作日志/权限审计/Agent 日志 | 见 4.2 | 全部**只读**；写操作显式关闭 | 【历史浏览器】各页签逐个验证；【历史 Network】逐接口核对 |

---

## 4. 真实接口接入情况

### 4.1 统计口径说明

- 历史报告中的 A/B/C/D/E/F/X 计数**仅覆盖"系统管理域"**（`controller/system` + profile + `/permission/audit` + 同域日志，不含 monitor 运维 30 个），不能代表全站。
- 本报告不复制旧计数，按"模块 + 状态"重新表述；需要具体条目时以第 4.2 表与源码为准。

### 4.2 系统管理域（本轮源码核对 + 历史 Network 佐证）

| 状态 | 内容 |
|---|---|
| 已完整接入 | 用户列表/详情/部门树、角色列表/详情/已分配用户、菜单树/角色菜单树、部门列表、岗位列表、系统字典类型/数据、通知公告列表/正文、个人中心、登录日志、操作日志、权限审计、Agent 审计日志 |
| 已接入但展示不完整 | 超管权限矩阵（已用"通配"语义纠偏，**已完成**，不再列为待办） |
| 后端存在、前端未接（有价值） | `GET /system/config/list` 参数配置只读 —— **唯一值得补的一项** |
| 后端存在、前端未接（低价值/写前置） | `role/authUser/unallocatedList`、`role/deptTree/{roleId}`、`dept/list/exclude`、各类 `optionselect` |
| 重复接口 | `user/authRole/{userId}`、`user/`（空路径 detail）、`post/{postId}`、`role/optionselect`、`dictType/optionselect` |
| 后端异常（实测 500） | `/system/notification/**`（SpEL 缺 `@`）、`/system/changelog/**`、`/system/releaseNote/**`（表不存在） |
| 安全阻塞（不接入） | `/system/feedback/**`（类级 `@Anonymous`）、`/system/user/check/{phone}`（permitAll）、`POST /system/user/bind`（permitAll）、`DELETE /signOut/{username}`（无权限注解） |
| 非 CMS 职责 | `/permission/*`、`/system/key/*`、登录方式类、注册/首页；monitor 的缓存/服务器/在线用户/定时任务（共 30 个） |
| 写操作（本轮统一不开放） | 用户/角色/部门/岗位/菜单/字典/参数/公告的增删改、重置密码、启停、授权、refreshCache |

### 4.3 其他业务域（源码核对，未做全量接口清点）

- 各业务页均有真实调用，未发现"空壳页"；但存在**明确的"后端无契约"占位**（第 5.3 节）。
- 农活模块直接 `import '@/api/farmWork/farmWork'`，调度/农机/登录也各有一处直连 `@/api/*`，共 **7 个视图文件绕过 `api.js`**（功能正常，属分层债务）【源码·本轮】。

### 4.4 必须区分的四类"没有接入"

| 类型 | 示例 | 正确处理 |
|---|---|---|
| 后端不存在 | 系统运行告警、结算扣减规则、Agent 聚合统计、全局搜索 | 页面明示"后端未提供"，**不得 Mock** |
| 后端存在但前端未接 | `GET /system/config/list` | 评估后有价值再接 |
| 后端存在但暂缓 | feedback / check / bind / signOut / notification | 记录阻塞，**不得绕过** |
| 已接入但未运行验证 | 绝大多数写操作、受限账号视角 | 标注"未验证"，不得宣称通过 |

---

## 5. 已完成的重点阶段成果

> 以下均为**已完成项**，不要重新列为待办。

### 5.1 治理类
1. 全站清理 Mock / 假数据 / 假成功；无数据即空态或显式错误提示（当前 `Math.random` 仅出现在 `utils/index.js` 的 `createUniqueString`，与业务数据无关）【源码·本轮】。
2. 建立 `views → api.js → remote.js → api/* → request.js` 分层，以及 `adapter.js` 白名单转换。
3. 统一错误分类 `classifyApiError`（403 / 网络 / 业务错误），页面区分展示。
4. 删除无后端契约的 Agent 配置页（AgentManage / ToolManage / WorkflowDesigner）。

### 5.2 业务模块
5. 地块：分页全量抓取（`current/size` 映射）、边界校验、分组只读、导入；边界微调与恢复入口按无接口明示。
6. 农机：列表/类型/上下架/图片多图适配；作物字典空值阻断无效提交。
7. 农活、派单、工单/轨迹、结算、报表：按后端真实契约接入，GET 写副作用接口（如 `markTimeout`）已识别并规避。
8. 地图：`VITE_APP_USE_AMAP` 双模式（高德 / 内置 SVG 示意图），Key 从环境变量读取。

### 5.3 占位明示（合规，不是缺陷）
全局搜索、Dashboard 扩展统计、结算扣减规则、Agent 聚合统计、系统运行告警、业务字典新增/编辑、地块边界微调、地块恢复入口。

### 5.4 系统管理（S14.11A–I）
9. A：系统字典只读（`/system/dict/type` + `/system/dict/data`），与"业务字典"分栏并标注来源。
10. B：部门管理只读（树形、筛选、真实 `parentId` 层级；纠正了"部门无 DataScope"的早期误判——Service 层实为有）。
11. C：岗位管理只读（真实分页；`optionselect` 无权限注解，未接入）。
12. D：通知公告只读（列表 + 正文纯文本；发现 `status` 参数被 Mapper 忽略，未提供状态筛选）。
13. E：个人中心只读（白名单过滤 profile 返回的 password 等内部字段；4 个写接口仅审计不开放）。
14. F：用户管理补齐（部门筛选树、用户详情抽屉、已分配角色/岗位按 roleIds/postIds 精确匹配）。
15. G：角色管理补齐（角色详情、已分配用户；发现 `menuIds/deptIds` 不回填，未用其统计授权数）。
16. H：全量覆盖复核（形成 A–X 分类与后端待办）。
17. I：超级管理员权限矩阵纠偏（`roleKey==='admin'` 时显示"通配"并说明，普通角色逻辑不变）。

### 5.5 S14.12 最终审计结论
达到**内部联调/演示**条件，未达**生产交付**条件（原因见第 10 章）。

---

## 6. 问题清单

### 6.1 后端安全与契约（交后端负责人）

| # | 问题 | 模块 | 证据 | 优先级 | 状态 | 阻塞前端？ |
|---|---|---|---|---|---|---|
| B1 | `/system/feedback/**` 类级 `@Anonymous`，匿名可读、`POST /check` 可写回复并触发短信 | 反馈 | 【历史 Network】无 token 返回 200 | P0 | 未修复 | 是（禁止接入） |
| B2 | `/system/user/check/{phoneNumber}` 在 `permitAll` 白名单，可匿名枚举手机号 | 用户 | 源码 SecurityConfig +【历史 Network】 | P0 | 未修复 | 是 |
| B3 | `DELETE /signOut/{username}` 无权限注解，可注销任意账号 | 登录 | 源码 | P0 | 未修复 | 是 |
| B4 | `GET /system/user/profile`、`/system/user/{id}`、`role/authUser/allocatedList` 返回 `password` BCrypt 哈希 | 用户/角色 | 【历史 Network】长度 60 | P1 | 未修复（前端已白名单拦截） | 否，但属数据泄露 |
| B5 | `/system/notification/**` 6 个接口 500（`@PreAuthorize` 缺 `@`） | 通知 | 【历史 Network】 | P1 | 未修复 | 是（不接入） |
| B6 | `/system/changelog/**`、`/system/releaseNote/**` 500（`sys_release_note` 表不存在） | 版本记录 | 【历史 Network】 | P1 | 未修复 | 是（不接入） |
| B7 | `/system/role/list` 无 DataScope；`post/optionselect`、`dictType/optionselect` 无权限注解 | 角色/岗位/字典 | 源码 | P2 | 未修复 | 否（已记录风险） |
| B8 | `notice/list` 的 `status` 参数被 Mapper 忽略；`role/{id}` 的 `menuIds/deptIds` 恒空 | 公告/角色 | 【历史 Network】 | P2 | 未修复（前端已规避） | 否 |

### 6.2 前端问题

| # | 问题 | 证据 | 优先级 | 状态 | 处理方 |
|---|---|---|---|---|---|
| F1 | `SystemManage.vue` 1003 行，超出 200–300 行规范 | 【源码·本轮】 | P2 | 待重构（页签可再拆） | 前端 |
| F2 | 7 个视图直连 `@/api/*`，分层不统一 | 【源码·本轮】 | P3 | 待统一 | 前端 |
| F3 | `.env.development` 存放真实高德 Key 与安全密钥（**本报告不输出值**） | 【源码·本轮】 | P1 | 待移出仓库 | 前端/用户 |
| F4 | `.env.production` 地图 Key 为占位 `your_amap_js_key`，且未定义 `VITE_APP_USE_AMAP`（默认 false，生产走 SVG） | 【源码·本轮】 | P1 | 待配置 | 前端/部署 |
| F5 | `src/api/10-system.js` 114 个导出，仅 11 个被 `remote.js` 使用（约 103 个死封装） | 【源码·本轮】 | P3 | 待清理 | 前端 |
| F6 | `api/system/{appPermission,changeLog,releaseNote}.js` 无引用；`VITE_APP_FALLBACK_MOCK` 零引用 | 【源码·本轮】 | P3 | 待清理 | 前端 |
| F7 | 非管理员菜单由字符串模糊匹配推导，可能漏页/误开 | 【源码·本轮】 | P1 | **未验证** | 前端（需受限账号） |

### 6.3 运行验证缺口（不是缺陷，是"没验证"）

- 所有受限账号（非 admin）场景：菜单可见性、403 表现、DataScope 收窄 —— 【待核实】。
- 所有写操作（地块/农机/农活/派单/工单审核/结算/公告/用户/角色写接口）—— 【待核实】，本轮及前序均未调用。
- 生产环境构建产物、Nginx 反代、地图真实加载 —— 【待核实】。
- Agent 会话历史与 LLM 路由开关打开后的行为 —— 【待核实】（默认关闭）。

---

## 7. 运行与开发方法

### 7.1 环境

| 项 | 值 |
|---|---|
| Node / npm | v24.8.0 / 11.6.0（`engines` 要求 node ≥ 18） |
| 安装 | 在 `Agri-CMS-ui-v3` 下执行 `npm install` |
| 开发启动 | `npm run dev` → `vite --port 5180 --strictPort`（host 0.0.0.0） |
| 生产构建 | `npm run build` → `dist/`（资源在 `dist/static/`） |
| 本地预览 | `npm run preview`（5181） |

### 7.2 代理与环境变量

- `VITE_APP_BASE_API = /prod-api`（开发与生产一致；相对路径走代理）
- `VITE_APP_API_TARGET = http://82.156.224.217`（**仅开发环境**，vite.config.js 中转发生效）
- 代理规则：`/prod-api → target`，**`rewrite` 保留前缀**（云端 Nginx 以 `/prod-api` 为前缀，strip 会 404）
- 请求基址：`utils/request.js` 读取 `VITE_APP_BASE_API`

### 7.3 敏感配置现状（一律脱敏）

| 变量 | 开发环境 | 生产环境 |
|---|---|---|
| `VITE_APP_AMAP_KEY` | **已配置（真实值，脱敏）** | **占位 `your_amap_js_key`** |
| `VITE_APP_AMAP_SECURITY_CODE` | **已配置（真实值，脱敏）** | **占位 `your_amap_security_code`** |
| `VITE_APP_USE_AMAP` | `true` | 未定义（默认 false） |
| `VITE_APP_USE_REAL_API` | `true` | 未定义（代码默认 true） |
| `VITE_APP_FALLBACK_MOCK` | `false`（**源码未引用**） | 未定义 |

### 7.4 验证方法（本轮未执行）

- **浏览器验证**：登录后逐页进入，检查真实数据/空态/错误态；记录页面字段与来源。
- **Network 验证**：核对请求路径、参数、HTTP 状态、业务 `code`、`total`/行数；写接口一律不调用。
- **权限验证**：需用真实受限账号（非 admin）登录，观察菜单、403、DataScope 结果。
- **构建验证**：`npm run build` 通过仅代表编译成功，**不等于接口联调通过**。

---

## 8. Trae 与新模型协作方式

1. 用户主要通过 **Trae** 执行代码任务；新模型负责：分析问题 → 拆分任务 → 写 Trae 提示词 → 审核 Trae 报告 → 给出下一步。
2. 提示词要求：**简短、具体、一次只聚焦一个目标**，包含范围、禁止项、验收标准。
3. 标准节奏：**先只读审计 → 再决定是否实施**；未经审计不得直接改代码。
4. 每轮必须显式区分：源码检查 / 构建 / 浏览器验证 / Network 实测；构建通过不得描述为联调通过。
5. 每轮结束核对：改了哪些文件、调了哪些接口、有没有 Mock、有没有新增数据。
6. 用户贴出 Trae 报告后，新模型应直接审核（指出夸大、遗漏、未验证项），并明确"下一步做/不做"。
7. 不允许 Trae 擅自扩大范围（例如"顺手"接写接口或新增页面）。

---

## 9. 长期开发约束（红线，任何任务前必读）

1. 用户主要负责 **CMS Vue3 前端 + 真实后端接口对接**；后端由其他成员负责。
2. 后端真实存在且属于 CMS 职责的接口，应尽可能完整对接。
3. 后端没有接口时，**不允许**虚构接口、Mock 数据或假成功。
4. 接口存在但有权限、数据范围、安全或副作用问题时，**记录阻塞，不绕过**。
5. 不修改后端 Java、SQL、数据库、GPS、App 和部署文件。
6. **UniApp 完全排除：不检查、不读取、不修改、不引用、不安排相关任务。**
7. 不新增数据库用户、角色或用户角色关联数据。
8. 不创建演示账号、测试账号或测试角色。
9. 不执行初始化 SQL、种子数据或补数据脚本。
10. 未经用户明确授权，不调用会修改数据库的写接口。
11. 不新增自动化测试文件或测试目录。
12. 不执行 Git 修改操作（提交/推送/合并/切分支/PR），除非用户明确授权。
13. 不把构建成功描述为接口联调成功。
14. 不重复完成已经有充分证据的工作。
15. 不记录、复制或输出真实密码、Token、密钥。
16. 不为了提高接口覆盖率而增加没有实际业务价值的功能。

---

## 10. 当前阶段结论与下一步

### 10.1 交付阶段判定

**已达到：内部联调 / 演示条件。**
理由：13 个页面全部接真实接口，无 Mock/假成功；错误、空态、403 分支齐备；核心业务链路无空壳页；系统管理域只读能力完整。

**未达到：生产交付条件。**
理由：① 3 项 P0 后端安全缺陷（feedback 匿名、手机号枚举、signOut 无鉴权）；② profile 等接口泄露密码哈希；③ 生产地图 Key 为占位且未启用 AMap；④ 非管理员菜单/DataScope 从未在受限账号下验证。

### 10.2 必须交后端负责人

B1–B8（第 6.1 节），其中 **B1/B2/B3 为 P0**，B4/B5/B6 为 P1。

### 10.3 必须用真实受限账号验证（前端）

- 菜单可见性是否符合预期（F7）
- 各列表 403 提示与重试
- DataScope 收窄后的数据量与分页

### 10.4 有价值的前端任务（按优先级）

1. 生产环境地图配置补齐 + 开发环境真实 Key 移出仓库（F3/F4）。
2. 受限账号全链路验证（F7，需要用户提供账号）。
3. `GET /system/config/list` 参数配置只读页签（唯一有价值的 C 类补口）。
4. `SystemManage.vue` 拆分（F1）、死封装清理（F5/F6）——低优先、可延后。

### 10.5 暂时不应开展

- 继续堆接口覆盖率、为占位区造数据、开放系统管理写操作、重构业务页 UI、接入 notification/feedback/changelog 等已知异常或安全问题接口。

---

## 11. 核实边界与差异记录

### 11.1 本轮已核实

- 目录结构、技术栈、依赖、分层、登录/权限链路（源码）。
- 路由总数 **15 条**（2 常量 + 12 业务 + 1 兜底）与 **13 个菜单入口**（Dashboard 1 + 业务入口 12）的对应关系（源码）。
- 页面/组件清单与行数、服务层函数数量（源码实测）。
- Git 分支/HEAD/远程/同步状态/工作区变更（文档生成前 37 项，生成后 38 条 porcelain 记录）（只读）。
- 环境变量与代理配置、敏感值"是否配置/是否占位"（源码）。
- Mock/假数据/占位检索结果（源码）。
- Node/npm 版本（运行时读取）。

### 11.2 仅依据历史报告/历史实测

- 所有 Network 结论：分页行为、字段结构、`password` 哈希、500 错误、`status` 参数被忽略、`menuIds=0`、`checkedKeys` 差异。
- 所有浏览器验证结论：Dashboard/Land/Machine/Monitor/Workorder/Settlement/Report/Agent/SystemManage 各页签。
- 构建体积（S14.11I，`SystemManage 65.58 kB`）与耗时。

### 11.3 历史报告与当前源码的差异（以当前源码为准）

| 项 | 历史说法 | 当前事实 |
|---|---|---|
| HTTP 请求层实现 | "utils/request.js Axios 封装" | **原生 `fetch` 实现**，`package.json` 无 axios 依赖（2026-12-03 源码核实） |
| Token 存储位置 | "存 token（Cookie）" | **sessionStorage，key=`Admin-Token`**，按标签页隔离；首次读取清理 localStorage 旧 Token；隐私模式降级内存态；`utils/auth.js` 为兼容 shim；`js-cookie` 不存 Token（2026-12-03 源码核实） |
| 部门数据范围 | S14.11 初判"无 DataScope" | Service 层有 `@DataScope(deptAlias="d")`，S14.11B 已纠正 |
| 角色菜单授权数 | S14.11G 前曾计划用 `menuIds` | `menuIds` 恒空，已改为不统计 |
| Agent 配置页 | 曾存在 3 个页面 | 已删除（git 状态为 D） |
| 系统管理大小 | 早期约 700 行 | 现 1003 行 |
| 工作区状态 | 历史报告未记录 | 文档生成前 37 项既有未提交变更；文档生成后共 38 条 porcelain 记录 |

### 11.4 尚未核实（不得当作事实）

- 受限账号的所有行为（菜单、403、DataScope）。
- 任何写接口的真实执行结果。
- 生产构建产物与 Nginx 部署、生产地图加载。
- 当前是否有开发服务器实例在运行。
- 历史删除页面对应的后端接口是否仍存在（未读后端 Agent 控制器）。

---

## 12. 文档维护

- 本报告基线为 commit `6ca09c8` + 当前未提交工作区。
- 若后续提交了工作区变更，请更新第 2 章（HEAD/工作区状态）与第 11.3 章（差异记录）。
- 若后端修复了 B1–B8，请同步更新 6.1 的"状态"列，并将对应条目从"阻塞"中移除，避免误导后续模型重复排查。

*（本文件是本轮唯一新增文件；未修改任何代码、配置、数据库或部署文件。）*
