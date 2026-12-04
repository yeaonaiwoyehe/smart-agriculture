# CMS 接口审计统计（S14.1）

> 以下所有数字均可从《CMS前后端接口对账总表.md》逐项复核（编号 E001–E344）。

## 一、后端规模

| 指标 | 数值 | 说明 |
| --- | --- | --- |
| Controller 总数 | 69 | GlobalExceptionHandler(@RestControllerAdvice 异常处理器)不计入 |
| 后端接口总数 | 344 | 方法级映射注解数；含 1 个 ANY(@RequestMapping 无方法限定)×2 |
| Spring Security 额外端点 | 1 | POST /logout（LogoutFilter logoutUrl，非 Controller） |
| GPS 采集端 Controller | 4 | jtt808-server: JT808/JT1078/Other/Exception，全部归 F |

## 二、各业务模块接口数量

| 模块 | 接口数 |
| --- | --- |
| 系统管理 | 121 |
| 地块与田间作业 | 44 |
| 系统监控 | 32 |
| AI智能体 | 27 |
| 轨迹管理 | 19 |
| 结算管理 | 16 |
| 数据大屏 | 16 |
| 农机与农事 | 14 |
| 代码生成 | 13 |
| 通用/文件/版本 | 10 |
| 作业调度 | 10 |
| 数据分析 | 9 |
| 工具(测试) | 5 |
| 用户统计 | 4 |
| 密钥交换 | 2 |
| 报表 | 1 |
| 数据同步 | 1 |
| **合计** | **344** |

## 三、A–H 状态分布

| 状态 | 含义 | 数量 |
| --- | --- | --- |
| A | 已完整接入 | 87 |
| B | 已接入不完整 | 4 |
| C | 前端完全未接入 | 191 |
| D | 契约不匹配 | 0 |
| E | 安全/业务阻塞 | 17 |
| F | 范围外排除 | 45 |
| G | 前端调用不存在的后端 | 8 |
| H | 接入但结果错误(待浏览器验证) | 0 |
| **合计（后端接口）** | | **344** |

## 四、关键口径

| 口径 | 数值 | 计算 |
| --- | --- | --- |
| CMS 可接入接口（排除 F） | 299 | 344 - 45 |
| 已完整接入 A | 87 | |
| 已接入不完整 B | 4 | |
| 已接入合计（A+B） | 91 | |
| 尚未接入 C | 191 | 其中 167 个已有封装但无页面调用 |
| 阻塞 E | 17 | 需后端先修复 |
| 排除 F | 45 | |
| 前端无效调用 G | 8 | 8 个页面函数无对应后端（详见阻塞清单） |

## 五、前端侧规模

| 指标 | 数值 |
| --- | --- |
| src/api/* 文件 | 24 个（含子目录） |
| services/remote.js 导出函数 | ~70 个 |
| services/api.js 导出函数 | 95 个 |
| 页面/组件实际调用的 API 函数 | 98 个（去重后） |
| 有前端 URL 封装的后端接口 | 297 / 344 |
| 有页面级调用的后端接口 | 96 / 344 |

## 六、与 S14.0 及历史文档的差异

| 项 | S14.0/文档值 | 本轮源码值 | 差异原因 |
| --- | --- | --- | --- |
| Controller 数 | 68（上一轮清单口径） | 69 | GlobalExceptionHandler 为 @RestControllerAdvice 异常处理器，上轮误计入 Controller，本轮剔除；LlmTestController 上轮遗漏 |
| 接口总数 | ~326（上一轮估算） | 344 | 上一轮为逐控制器人工分组估算，普遍低估 1（类前缀行未单独计数导致部分控制器漏计 1 个无路径方法）；本轮由脚本逐注解统计 |
| 《AgriNav接口清单.md》 | 317 行(声明308) | 344 | 缺 43 个接口：agent/alert(5)、knowledge(7)、learning(4)、tool/gen(13)、dispatch/suggestion、report/statistics、permission/audit、register、captchaQR/validate/validateQR、anomalies demo(2)、refreshLandPlots 等（后加模块未回写文档）；16 行“多出”实为 @RequestMapping 多方法展开(render×5、originalTrajectory×10)+GET /system/user/{userId} 合并映射差异，非虚构接口 |
| 《后台管理系统后端接口清单.md》(S14.0) | ~326 | 344 | 分组估算误差约 18；且未给出逐接口 HTTP 方法粒度 |