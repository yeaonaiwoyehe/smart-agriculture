# CMS 接口阻塞与排除清单（S14.1）

> 每项均给出具体依据（源码位置/注解/调用链），不笼统标记。

## 一、权限问题（E）

| 编号 | 接口 | 问题 | 依据 |
| --- | --- | --- | --- |
| E-P1 | GET /agent/audit/list、GET /agent/audit/{id} | 审计日志无权限注解，任意登录用户可见全部审计数据 | AgentAuditController.java 无 @PreAuthorize；AgentMonitor.vue/Dashboard.vue 已在用 |
| E-P2 | GET/POST /permission/list、/get/{id}、/update、/add、DELETE /delete | 权限注解被注释，任意登录用户可读写 APP 权限配置 | SysPermissionController.java L42/52/65/77/88 `//@PreAuthorize` |
| E-P3 | POST /knowledge/rebuild | 重建知识库索引无 admin 注解（同类 /faq/rebuild 有） | KnowledgeBaseController.java L91 vs L83 |
| E-P4 | POST /learning/reject/{id} | 驳回学习条目无 admin 注解（approve/draft 有） | LearningController.java |
| E-P5 | POST /agent/alert、GET /agent/alert/insight | 上报/研判无权限注解且归属依赖前端 | AgentAlertController.java L72/L104 |
| E-P6 | /landPlot/** 在 SecurityConfig permitAll | 地块模块整体放行匿名（17 个方法均有 @PreAuthorize 兜底，但无注解的未来新增方法将真正匿名暴露） | SecurityConfig.java L112 `.requestMatchers("/login",...,"/landPlot/**",...).permitAll()` |
| E-P7 | /version（@Anonymous 类级） | GET/POST /version 全部匿名：POST 可匿名写入版本记录 | VersionCodeController.java L26 @Anonymous |

## 二、数据归属与数据范围问题（E）

| 编号 | 接口 | 问题 | 依据 |
| --- | --- | --- | --- |
| E-D1 | GET /agent/alert/list | 管理员判定硬编码 userId==1（SecurityUtils.isAdmin），非标准角色体系 | remote.js S13.8 备注 + AgentAlertController |
| E-D2 | GET /agent/conversation/list、GET /agent/conversation/{id} | 会话归属鉴权未确认；前端 Workbench 默认关闭该开关 | remote.js S13 备注 ConversationController |
| E-D3 | GET /llm/route | 每次调用写会话记录，写入身份未校验归属 | QuestionRoutingService.route（remote.js 备注） |

## 三、契约问题（D=0，风险备注）

本轮静态审计未发现前后端契约**不匹配**（历史 current/size vs pageNum/pageSize 问题已在 S12.5 由 remote.js 适配）。以下为契约**不规范但双方一致**的备注：

| 接口 | 备注 |
| --- | --- |
| POST /login | 登录参数 phoneNumber/captcha 走 query 而非 body，非常规但前后端一致 |
| ANY /originalTrajectory/queryOriginalTrajectory、/queryOriginalTrajectoryByPhoneAndTime | @RequestMapping 未限定 HTTP 方法，任何方法都可命中，建议后端补 GET 限定 |
| GET /landPlot | 分页参数 current/size，与全站 pageNum/pageSize 不同（remote.js 已映射） |
| POST /xxx/list（agriculturalMachinery/farmWork/system/feedback） | 用 POST 做条件查询，双方一致，注意不要改成 GET |

## 四、后端实现异常

- 静态源码审计未发现实现级异常（不调用真实接口）。运行期问题（H 类）待浏览器验证轮次确认。

## 五、GET 写副作用及其他危险操作（E）

| 编号 | 接口 | 副作用 | 依据 |
| --- | --- | --- | --- |
| E-S1 | GET `/screen/refresh` | GET 重建 screen_statistics 表 + Redis 缓存 | Controller 源码 |
| E-S2 | GET `/llm/route` | GET 新建/续写 agent 会话记录 | Controller 源码 |
| E-S3 | GET `/trajectoryInfo/create` | GET 向 trajectory_info 表插入记录 | Controller 源码 |
| E-S4 | DELETE /landPlot/signOut/{username}、DELETE /farmWork/signOut/{username}、DELETE /agriculturalMachinery/signOut/{username}、DELETE /effectiveTrajectory/signOut/{username} | 按用户名整批清退业务数据，误用影响面大；前端均未封装 | 各 Controller |
| E-S5 | POST /trajectory/accounting/preview | 幅宽核算预览触发计算任务（POST，合规），注意计算成本 | TrajectoryAccountingController |

## 六、GPS 内部接口（F，全部不接入）

| Controller | 前缀 | 说明 |
| --- | --- | --- |
| JT808Controller | /device | JT808 终端指令下发，采集端专用 |
| JT1078Controller | /device | JT1078 音视频指令，采集端专用 |
| OtherController | / | 消息解释等内部调试 |
| ExceptionController | / | 异常处理 |
> 归属判断：这些接口服务于 jtt808-server（GPS 采集端），CMS 前端严禁直接调用；轨迹数据经 CMS 后端落库后由 CMS 接口提供。

## 七、不属于 CMS 当前职责的运维/调试接口（F）

| 组 | 接口 | 数量 |
| --- | --- | --- |
| 代码生成器 | /tool/gen/*（GenController） | 13 |
| Redis 缓存运维 | /monitor/cache/* | 7 |
| 服务器监控 | /monitor/server | 1 |
| 定时任务运维 | /monitor/job/*、/monitor/jobLog/* | 14 |
| Swagger 演示 | /test/user/* | 5 |
| LLM 调试 | /llm/chat、/agent、/intent、/tool、/tool/confirm（/llm/route 除外→E） | 5 |
| 数据同步触发 | PUT /refreshLandPlots | 1 |
| 根路径 | GET /（SysIndexController 欢迎信息） | 1 |

## 八、前端无效调用/不存在的后端接口（G）

| 编号 | 前端函数 | 调用位置 | 问题 |
| --- | --- | --- | --- |
| G1 | getAgents、saveAgent | GlobalAssistant.vue、AgentManage.vue、Workbench.vue、WorkflowDesigner.vue | Agent 配置读写无后端接口；api.js 明确返回空列表/显式失败（非 mock 假数据） |
| G2 | getWorkflows、saveWorkflow | WorkflowDesigner.vue | 工作流配置无后端接口，返回空/显式失败 |
| G3 | mergeLands、splitLand | LandList.vue（地块合并/拆分按钮） | 后端无地块合并/拆分接口，按钮为无效占位 |
| G4 | listOperators | MachineList.vue（操作员下拉） | 后端无操作员枚举接口，函数返回空 |
| G5 | getProvinceDetailed | Report.vue（省份明细） | 函数无真实请求路径（对应数据由 /screen/getLandPlotCountInDetailedProvince 提供，但未走通） |
| G6 | remoteMachineGet → GET /agriculturalMachinery/{id} | remote.js L104（无页面调用） | 后端无按 id 查询农机接口（仅 POST /list） |
| G7 | getCodeImg → GET /captchaImage | api/login.js（无页面调用） | 后端验证码实际为 GET /captcha、/captchaQR；/captchaImage 不存在（遗留封装） |
| G8 | exportLandPlot → GET /landPlot/export | api/field/square.js L78（无页面调用） | 后端无地块导出接口 |
| G9 | POST /logout | stores/user.js（Topbar 退出） | **存在但非 Controller**：由 Spring Security LogoutFilter 提供（SecurityConfig L123 logoutUrl("/logout")），可用，非无效调用，特此说明 |