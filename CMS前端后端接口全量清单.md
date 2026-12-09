# 田界智航 · CMS 前端对应后端接口全量清单

> 生成日期：2026-12-09
> 权威来源：`AgriNav接口清单.md`（springdoc OpenAPI 自动生成的前后端统一契约）
> 前端核对：`Agri-CMS-ui-v3/src/api/*.js` 12 个接口文件逐条比对

## 一、总数与核对结果

| 项 | 数量 |
|---|---|
| **后端接口总数（契约清单）** | **317** |
| 前端已封装（可在下表『前端』列看到 ✓） | 286 |
| 前端未封装（平台/测试类，见附录） | 31 |
| 前端封装函数总数（含重载同一路径的不同方法） | 282 |

> 口径提示：`AgriNav接口清单.md` 的『分组统计』合计写 **315**，但各组明细表逐条相加为 **317** 条——差异在 04-地块管理（标称 30，明细实为 32）。本表以**明细为准**，逐条列出。
> 『前端』列：`✓` 表示前端有对应封装（`api/*.js` 或 `services/remote.js` 直连），空白表示前端未封装。

### 按分组汇总

| 分组 | 接口数 | 前端已封装 |
|---|---|---|
| 01-认证与登录 | 14 | 5 |
| 02-农机管理 | 9 | 9 |
| 03-农活招工 | 7 | 5 |
| 04-地块管理 | 32 | 32 |
| 05-作业类型与作物 | 10 | 9 |
| 06-轨迹管理 | 25 | 17 |
| 07-作业调度 | 9 | 9 |
| 08-内部结算 | 16 | 16 |
| 09-智能体 | 10 | 10 |
| 10-系统管理 | 113 | 113 |
| 11-监控运维 | 32 | 32 |
| 12-统计分析 | 29 | 29 |
| 13-通用与测试 | 11 | 0 |
| **合计** | **317** | **286** |

### 按 HTTP 方法分布

| 方法 | 数量 |
|---|---|
| DELETE | 44 |
| GET | 152 |
| PATCH | 3 |
| POST | 74 |
| PUT | 44 |

## 01、认证与登录（14 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 1 | GET | `/captcha` | 给指定手机号发送验证码，有效时长3min | ✓ |
| 2 | GET | `/getInfo` | 获取当前用户信息 | ✓ |
| 3 | GET | `/getRouters` | 获取路由信息 | ✓ |
| 4 | POST | `/login` | 手机号登录注册 | ✓ |
| 5 | GET | `/loginOAuth` | loginOAuth | ✓ |
| 6 | POST | `/loginQR` | loginByQRCode |  |
| 7 | GET | `/loginWechatMobile` | loginWechatMobile |  |
| 8 | GET | `/loginWithoutSecret` | 免密登录 |  |
| 9 | DELETE | `/render` | render_5 |  |
| 10 | GET | `/render` | render |  |
| 11 | PATCH | `/render` | render_4 |  |
| 12 | POST | `/render` | render_2 |  |
| 13 | PUT | `/render` | render_3 |  |
| 14 | DELETE | `/signOut/{username}` | 注销用户 |  |

## 02、农机管理（9 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 15 | PUT | `/agriculturalMachinery` | 更新农机找活信息 | ✓ |
| 16 | DELETE | `/agriculturalMachinery/{id}` | 下架农机找活信息 | ✓ |
| 17 | POST | `/agriculturalMachinery/add` | 新增农机找活信息 | ✓ |
| 18 | POST | `/agriculturalMachinery/list` | 查询农机找活信息 | ✓ |
| 19 | DELETE | `/agriculturalMachinery/signOut/{username}` | 注销该用户的农机找活信息 | ✓ |
| 20 | PUT | `/agriculturalMachineryType` | 更新农机类型 | ✓ |
| 21 | DELETE | `/agriculturalMachineryType/{id}` | 删除农机类型 | ✓ |
| 22 | POST | `/agriculturalMachineryType/add` | 新增农机类型 | ✓ |
| 23 | GET | `/agriculturalMachineryType/list` | 查询农机类型列表 | ✓ |

## 03、农活招工（7 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 24 | PUT | `/farmWork` | 更新寻找农机 | ✓ |
| 25 | DELETE | `/farmWork/{id}` | 下架寻找农机 | ✓ |
| 26 | POST | `/farmWork/add` | 新增寻找农机 | ✓ |
| 27 | POST | `/farmWork/list` | 查询寻找农机 | ✓ |
| 28 | DELETE | `/farmWork/signOut/{username}` | 注销该用户的地块 |  |
| 29 | GET | `/workingLandPlot` | queryWorkingLandPlot | ✓ |
| 30 | POST | `/workingLandPlot/workingTrajectory` | queryWorkingTrajectoryOfLandPlot |  |

## 04、地块管理（32 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 31 | POST | `/landAddress/getCity` | 获取城市列表 | ✓ |
| 32 | POST | `/landAddress/getDistrict` | 获取区县列表 | ✓ |
| 33 | POST | `/landAddress/getHamlet` | 获取村镇列表 | ✓ |
| 34 | GET | `/landAddress/getProvince` | 获取省份列表 | ✓ |
| 35 | POST | `/landAddress/getVillage` | 获取乡镇列表 | ✓ |
| 36 | GET | `/landPlot` | 查询当前用户或部门下所有地块信息 | ✓ |
| 37 | POST | `/landPlot` | 新增地块 | ✓ |
| 38 | PUT | `/landPlot` | 修改地块信息 | ✓ |
| 39 | DELETE | `/landPlot/{id}` | 删除地块 | ✓ |
| 40 | GET | `/landPlot/{id}` | 根据地块id查询地块信息 | ✓ |
| 41 | PUT | `/landPlot/{id}` | restoreLandPlot | ✓ |
| 42 | GET | `/landPlot/area` | 返回总体面积 | ✓ |
| 43 | GET | `/landPlot/areaByAddress` | 根据地址返回该地址内地块的面积之和 | ✓ |
| 44 | GET | `/landPlot/byCoordinate` | 根据经纬度查询地块信息 | ✓ |
| 45 | GET | `/landPlot/boundary/check` | B-09：点在界内／边界／界外／排除区判断，边界不可用时明确返回未知 | ✓ |
| 46 | POST | `/landPlot/boundary/clip` | B-09：只读轨迹线段裁剪与米制长度，详见 database/B09边界裁剪接口说明.md | ✓ |
| 47 | GET | `/landPlot/groups` | 团队分组字典及本人有效地块的分组统计 | ✓ |
| 48 | POST | `/landPlot/groups` | 创建行政村或片区字典项，相同编号不得使用不同名称 | ✓ |
| 49 | PUT | `/landPlot/groups/assignment` | 整批归组，groupCode为null时移出该类分组；只允许修改本人有效地块 | ✓ |
| 50 | GET | `/landPlot/groups/assignments` | 查询指定本人地块的行政村与片区 | ✓ |
| 51 | GET | `/landPlot/heatmap` | 获取地块热力图 | ✓ |
| 52 | GET | `/landPlot/history` | findHistoryLandPlots | ✓ |
| 53 | POST | `/landPlot/import/geojson` | GeoJSON 地块导入或文件预检（默认仅预检） | ✓ |
| 54 | POST | `/landPlot/import/shapefile` | Shapefile ZIP 预检或导入（默认仅预检） | ✓ |
| 55 | GET | `/landPlot/query` | 根据条件查询地块信息 | ✓ |
| 56 | GET | `/landPlot/queryByAddress` | 根据位置模糊查询地块信息 | ✓ |
| 57 | GET | `/landPlot/queryByAddressAll` | 根据地址查询所有地块 | ✓ |
| 58 | GET | `/landPlot/remeasure` | 查询当前指定地块的复测历史信息 | ✓ |
| 59 | DELETE | `/landPlot/signOut/{username}` | deleteByUsername | ✓ |
| 60 | POST | `/landPlotExclude/addLandPlotExclude` | 新增无用区域 | ✓ |
| 61 | POST | `/landPlotExclude/batchQuery` | 批量查询无用区域 | ✓ |
| 62 | GET | `/landPlotExclude/queryByLandPlotId` | 通过地块id查询无用区域 | ✓ |

## 05、作业类型与作物（10 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 63 | POST | `/crop/addCrop` | 添加新的作物 | ✓ |
| 64 | DELETE | `/crop/deleteCrop` | 删除作物 | ✓ |
| 65 | GET | `/crop/getCrop` | 查看数据库中可用的作物列表 | ✓ |
| 66 | POST | `/crop/updateCrop` | 修改作物信息 | ✓ |
| 67 | POST | `/fieldWork/addWork` | 添加新的工作类型 |  |
| 68 | DELETE | `/fieldWork/deleteWork` | 删除工作类型 | ✓ |
| 69 | GET | `/fieldWork/getWork` | 查看数据库中可用的工作类型列表 | ✓ |
| 70 | GET | `/fieldWork/list` | 获取全部可用工作类型 | ✓ |
| 71 | GET | `/fieldWork/listUnique` | 查询所有唯一的工作类型 | ✓ |
| 72 | POST | `/fieldWork/updateWork` | 修改工作类型 | ✓ |

## 06、轨迹管理（25 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 73 | POST | `/effectiveTrajectory` | 查询当前用户的轨迹 | ✓ |
| 74 | GET | `/effectiveTrajectory/byPhoneNumber` | 生成轨迹 | ✓ |
| 75 | POST | `/effectiveTrajectory/conditions` | 通过条件查询轨迹信息 | ✓ |
| 76 | DELETE | `/effectiveTrajectory/signOut/{username}` | 注销该用户所有轨迹 | ✓ |
| 77 | DELETE | `/originalTrajectory/deleteByUserName` | 删除用户轨迹 | ✓ |
| 78 | DELETE | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |  |
| 79 | GET | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 | ✓ |
| 80 | PATCH | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |  |
| 81 | POST | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |  |
| 82 | PUT | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |  |
| 83 | DELETE | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |  |
| 84 | GET | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 | ✓ |
| 85 | PATCH | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |  |
| 86 | POST | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |  |
| 87 | PUT | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |  |
| 88 | POST | `/trajectoryInfo` | 上传轨迹信息 | ✓ |
| 89 | GET | `/trajectoryInfo/create` | 生成轨迹id | ✓ |
| 90 | GET | `/trajectoryInfo/picture` | getTrajectoryPictures | ✓ |
| 91 | GET | `/trajectory/playback` | B-08：分别查询原始或已归档有效轨迹，按作业单或终端时间段回放；详见 database/B08轨迹回放接口说明.md | ✓ |
| 92 | GET | `/trajectory/playback/anomalies` | B-11：按作业单标记疑似漏采、归档断点、停留、定位跳点、推断超速和疑似转场；详见 database/B11轨迹异常识别接口说明.md | ✓ |
| 93 | GET | `/trajectory/playback/corrections` | B-12：查询归档点的修正状态和可回放片段 | ✓ |
| 94 | POST | `/trajectory/playback/corrections` | B-12：按作业单标记、剔除或恢复归档点，记录操作原因 | ✓ |
| 95 | GET | `/trajectory/playback/corrections/history` | B-12：分页查询人工修正日志；详见 database/B12轨迹人工修正接口说明.md | ✓ |
| 96 | POST | `/trajectory/accounting/preview` | B-10：按地块、厘米幅宽及分段轨迹只读试算，返回覆盖去重及边界扣减明细；详见 database/B10幅宽核算接口说明.md | ✓ |
| 97 | GET | `/trajectory/accounting` | B-10：按作业单归档与记录幅宽重算，返回历史面积差值，不回填结算 | ✓ |

## 07、作业调度（9 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 98 | POST | `/dispatch` | 单选派单 | ✓ |
| 99 | GET | `/dispatch/{id}` | 派单详情 | ✓ |
| 100 | PUT | `/dispatch/{id}/accept` | 机手接单 | ✓ |
| 101 | PUT | `/dispatch/{id}/cancel` | 取消派单 | ✓ |
| 102 | PUT | `/dispatch/{id}/complete` | 完成派单 | ✓ |
| 103 | POST | `/dispatch/batch` | 批量派单 | ✓ |
| 104 | GET | `/dispatch/list` | 派单列表 | ✓ |
| 105 | GET | `/dispatch/stats` | 完成率统计 | ✓ |
| 106 | POST | `/dispatch/timeout` | 手动刷新超时标记 | ✓ |

## 08、内部结算（16 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 107 | POST | `/pricingRule` | 新增单价规则 | ✓ |
| 108 | PUT | `/pricingRule` | 修改单价规则 | ✓ |
| 109 | GET | `/pricingRule/{id}` | 查询单价规则详情 | ✓ |
| 110 | DELETE | `/pricingRule/{ids}` | 删除单价规则 | ✓ |
| 111 | GET | `/pricingRule/list` | 查询单价规则列表 | ✓ |
| 112 | POST | `/reviewRequest` | 提交复核申请 | ✓ |
| 113 | GET | `/reviewRequest/{id}` | 查询复核申请详情 | ✓ |
| 114 | PUT | `/reviewRequest/final` | 管理员终审 | ✓ |
| 115 | PUT | `/reviewRequest/initial` | 队长初核 | ✓ |
| 116 | GET | `/reviewRequest/list` | 查询复核申请列表 | ✓ |
| 117 | GET | `/settlement/{id}` | 查询结算单详情 | ✓ |
| 118 | POST | `/settlement/export/{id}` | 导出结算明细Excel | ✓ |
| 119 | POST | `/settlement/generate` | 生成结算单 | ✓ |
| 120 | GET | `/settlement/items/{id}` | 查询结算单明细 | ✓ |
| 121 | GET | `/settlement/list` | 查询结算单列表 | ✓ |
| 122 | PUT | `/settlement/status` | 更新结算单状态 | ✓ |

## 09、智能体（10 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 123 | GET | `/agent/audit/{id}` | 查询审计记录详情 | ✓ |
| 124 | GET | `/agent/audit/list` | 分页查询审计记录 | ✓ |
| 125 | GET | `/agent/conversation/{id}` | 查询会话详情（含全部消息） | ✓ |
| 126 | GET | `/agent/conversation/list` | 分页查询会话列表 | ✓ |
| 127 | GET | `/llm/agent` | agent | ✓ |
| 128 | GET | `/llm/chat` | chat | ✓ |
| 129 | GET | `/llm/intent` | intent | ✓ |
| 130 | GET | `/llm/route` | route | ✓ |
| 131 | GET | `/llm/tool` | tool | ✓ |
| 132 | GET | `/llm/tool/confirm` | toolConfirm | ✓ |

## 10、系统管理（113 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 133 | POST | `/permission/add` | 添加组件 | ✓ |
| 134 | GET | `/permission/check` | 返回当前的所有组件 | ✓ |
| 135 | DELETE | `/permission/delete` | 删除组件 | ✓ |
| 136 | GET | `/permission/get/{id}` | 根据id获取组件 | ✓ |
| 137 | GET | `/permission/list` | 返回所有的组件 | ✓ |
| 138 | POST | `/permission/update` | 更新组件是否可见 | ✓ |
| 139 | POST | `/system/changelog` | add_10 | ✓ |
| 140 | PUT | `/system/changelog` | edit_10 | ✓ |
| 141 | DELETE | `/system/changelog/{id}` | remove_10 | ✓ |
| 142 | GET | `/system/changelog/{id}` | getInfo_11 | ✓ |
| 143 | GET | `/system/changelog/list/{releaseNoteId}` | list_10 | ✓ |
| 144 | POST | `/system/config` | add_9 | ✓ |
| 145 | PUT | `/system/config` | edit_9 | ✓ |
| 146 | GET | `/system/config/{configId}` | getInfo_10 | ✓ |
| 147 | DELETE | `/system/config/{configIds}` | remove_9 | ✓ |
| 148 | GET | `/system/config/configKey/{configKey}` | getConfigKey | ✓ |
| 149 | POST | `/system/config/export` | export_5 | ✓ |
| 150 | GET | `/system/config/list` | list_9 | ✓ |
| 151 | DELETE | `/system/config/refreshCache` | refreshCache_1 | ✓ |
| 152 | POST | `/system/dept` | add_8 | ✓ |
| 153 | PUT | `/system/dept` | edit_8 | ✓ |
| 154 | DELETE | `/system/dept/{deptId}` | remove_8 | ✓ |
| 155 | GET | `/system/dept/{deptId}` | getInfo_9 | ✓ |
| 156 | GET | `/system/dept/list` | list_8 | ✓ |
| 157 | GET | `/system/dept/list/exclude/{deptId}` | excludeChild | ✓ |
| 158 | POST | `/system/dict/data` | add_7 | ✓ |
| 159 | PUT | `/system/dict/data` | edit_7 | ✓ |
| 160 | GET | `/system/dict/data/{dictCode}` | getInfo_8 | ✓ |
| 161 | DELETE | `/system/dict/data/{dictCodes}` | remove_7 | ✓ |
| 162 | POST | `/system/dict/data/export` | export_4 | ✓ |
| 163 | GET | `/system/dict/data/list` | list_7 | ✓ |
| 164 | GET | `/system/dict/data/type/{dictType}` | dictType | ✓ |
| 165 | POST | `/system/dict/type` | add_6 | ✓ |
| 166 | PUT | `/system/dict/type` | edit_6 | ✓ |
| 167 | GET | `/system/dict/type/{dictId}` | getInfo_7 | ✓ |
| 168 | DELETE | `/system/dict/type/{dictIds}` | remove_6 | ✓ |
| 169 | POST | `/system/dict/type/export` | export_3 | ✓ |
| 170 | GET | `/system/dict/type/list` | list_6 | ✓ |
| 171 | GET | `/system/dict/type/optionselect` | optionselect_2 | ✓ |
| 172 | DELETE | `/system/dict/type/refreshCache` | refreshCache | ✓ |
| 173 | POST | `/system/feedback` | 提交反馈信息 | ✓ |
| 174 | POST | `/system/feedback/check` | 确认反馈 | ✓ |
| 175 | GET | `/system/feedback/labels` | getLabels | ✓ |
| 176 | POST | `/system/feedback/list` | 获取反馈列表 | ✓ |
| 177 | GET | `/system/feedback/myFeedback` | 获取我的反馈 | ✓ |
| 178 | POST | `/system/key/exchange` | exchangeKey | ✓ |
| 179 | GET | `/system/key/public` | getPublicKey | ✓ |
| 180 | POST | `/system/menu` | add_5 | ✓ |
| 181 | PUT | `/system/menu` | edit_5 | ✓ |
| 182 | DELETE | `/system/menu/{menuId}` | remove_5 | ✓ |
| 183 | GET | `/system/menu/{menuId}` | getInfo_6 | ✓ |
| 184 | GET | `/system/menu/list` | list_5 | ✓ |
| 185 | GET | `/system/menu/roleMenuTreeselect/{roleId}` | roleMenuTreeselect | ✓ |
| 186 | GET | `/system/menu/treeselect` | treeselect | ✓ |
| 187 | POST | `/system/notice` | add_4 | ✓ |
| 188 | PUT | `/system/notice` | edit_4 | ✓ |
| 189 | GET | `/system/notice/{noticeId}` | getInfo_5 | ✓ |
| 190 | DELETE | `/system/notice/{noticeIds}` | remove_4 | ✓ |
| 191 | GET | `/system/notice/list` | list_4 | ✓ |
| 192 | DELETE | `/system/notification` | clearNotification | ✓ |
| 193 | GET | `/system/notification` | getNotificationList | ✓ |
| 194 | PUT | `/system/notification` | readAllNotification | ✓ |
| 195 | DELETE | `/system/notification/{id}` | deleteNotification | ✓ |
| 196 | PUT | `/system/notification/{id}` | readNotification | ✓ |
| 197 | GET | `/system/notification/unread` | getUnreadNotificationList | ✓ |
| 198 | POST | `/system/post` | add_3 | ✓ |
| 199 | PUT | `/system/post` | edit_3 | ✓ |
| 200 | GET | `/system/post/{postId}` | getInfo_4 | ✓ |
| 201 | DELETE | `/system/post/{postIds}` | remove_3 | ✓ |
| 202 | POST | `/system/post/export` | export_2 | ✓ |
| 203 | GET | `/system/post/list` | list_3 | ✓ |
| 204 | GET | `/system/post/optionselect` | optionselect_1 | ✓ |
| 205 | POST | `/system/releaseNote` | add_2 | ✓ |
| 206 | PUT | `/system/releaseNote` | edit_2 | ✓ |
| 207 | DELETE | `/system/releaseNote/{id}` | remove_2 | ✓ |
| 208 | GET | `/system/releaseNote/{id}` | getInfo_3 | ✓ |
| 209 | GET | `/system/releaseNote/list` | list_2 | ✓ |
| 210 | POST | `/system/role` | add_1 | ✓ |
| 211 | PUT | `/system/role` | edit_1 | ✓ |
| 212 | GET | `/system/role/{roleId}` | getInfo_2 | ✓ |
| 213 | DELETE | `/system/role/{roleIds}` | remove_1 | ✓ |
| 214 | GET | `/system/role/authUser/allocatedList` | allocatedList | ✓ |
| 215 | PUT | `/system/role/authUser/cancel` | cancelAuthUser | ✓ |
| 216 | PUT | `/system/role/authUser/cancelAll` | cancelAuthUserAll | ✓ |
| 217 | PUT | `/system/role/authUser/selectAll` | selectAuthUserAll | ✓ |
| 218 | GET | `/system/role/authUser/unallocatedList` | unallocatedList | ✓ |
| 219 | PUT | `/system/role/changeStatus` | changeStatus_1 | ✓ |
| 220 | PUT | `/system/role/dataScope` | dataScope | ✓ |
| 221 | GET | `/system/role/deptTree/{roleId}` | deptTree_1 | ✓ |
| 222 | POST | `/system/role/export` | export_1 | ✓ |
| 223 | GET | `/system/role/list` | list_1 | ✓ |
| 224 | GET | `/system/role/optionselect` | optionselect | ✓ |
| 225 | POST | `/system/user` | add | ✓ |
| 226 | PUT | `/system/user` | edit | ✓ |
| 227 | GET | `/system/user/` | getInfo_1 | ✓ |
| 228 | GET | `/system/user/{userId}` | getInfo | ✓ |
| 229 | DELETE | `/system/user/{userIds}` | remove | ✓ |
| 230 | PUT | `/system/user/authRole` | insertAuthRole | ✓ |
| 231 | GET | `/system/user/authRole/{userId}` | authRole | ✓ |
| 232 | POST | `/system/user/bind` | bindingUser | ✓ |
| 233 | PUT | `/system/user/changeStatus` | changeStatus | ✓ |
| 234 | GET | `/system/user/check/{phoneNumber}` | checkUser | ✓ |
| 235 | GET | `/system/user/deptTree` | deptTree | ✓ |
| 236 | POST | `/system/user/export` | export | ✓ |
| 237 | POST | `/system/user/importData` | importData | ✓ |
| 238 | POST | `/system/user/importTemplate` | importTemplate | ✓ |
| 239 | GET | `/system/user/list` | list | ✓ |
| 240 | GET | `/system/user/profile` | 获取个人信息 | ✓ |
| 241 | PUT | `/system/user/profile` | 修改用户 | ✓ |
| 242 | POST | `/system/user/profile/avatar` | 更新头像 | ✓ |
| 243 | PUT | `/system/user/profile/phoneNumber` | 修改手机号 | ✓ |
| 244 | PUT | `/system/user/profile/updatePwd` | 重置密码 | ✓ |
| 245 | PUT | `/system/user/resetPwd` | resetPwd | ✓ |

## 11、监控运维（32 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 246 | GET | `/monitor/cache` | getInfo_3 | ✓ |
| 247 | DELETE | `/monitor/cache/clearCacheAll` | clearCacheAll | ✓ |
| 248 | DELETE | `/monitor/cache/clearCacheKey/{cacheKey}` | clearCacheKey | ✓ |
| 249 | DELETE | `/monitor/cache/clearCacheName/{cacheName}` | clearCacheName | ✓ |
| 250 | GET | `/monitor/cache/getKeys/{cacheName}` | getCacheKeys | ✓ |
| 251 | GET | `/monitor/cache/getNames` | cache | ✓ |
| 252 | GET | `/monitor/cache/getValue/{cacheName}/{cacheKey}` | getCacheValue | ✓ |
| 253 | POST | `/monitor/job` | add | ✓ |
| 254 | PUT | `/monitor/job` | edit | ✓ |
| 255 | GET | `/monitor/job/{jobId}` | getInfo_2 | ✓ |
| 256 | DELETE | `/monitor/job/{jobIds}` | remove_3 | ✓ |
| 257 | PUT | `/monitor/job/changeStatus` | changeStatus | ✓ |
| 258 | POST | `/monitor/job/export` | export_3 | ✓ |
| 259 | GET | `/monitor/job/list` | list_4 | ✓ |
| 260 | PUT | `/monitor/job/run` | run | ✓ |
| 261 | GET | `/monitor/jobLog/{jobLogId}` | getInfo_1 | ✓ |
| 262 | DELETE | `/monitor/jobLog/{jobLogIds}` | remove_2 | ✓ |
| 263 | DELETE | `/monitor/jobLog/clean` | clean_2 | ✓ |
| 264 | POST | `/monitor/jobLog/export` | export_2 | ✓ |
| 265 | GET | `/monitor/jobLog/list` | list_3 | ✓ |
| 266 | DELETE | `/monitor/logininfor/{infoIds}` | remove_1 | ✓ |
| 267 | DELETE | `/monitor/logininfor/clean` | clean_1 | ✓ |
| 268 | POST | `/monitor/logininfor/export` | export_1 | ✓ |
| 269 | GET | `/monitor/logininfor/list` | list_2 | ✓ |
| 270 | GET | `/monitor/logininfor/unlock/{userName}` | unlock | ✓ |
| 271 | DELETE | `/monitor/online/{tokenId}` | forceLogout | ✓ |
| 272 | GET | `/monitor/online/list` | list_1 | ✓ |
| 273 | DELETE | `/monitor/operlog/{operIds}` | remove | ✓ |
| 274 | DELETE | `/monitor/operlog/clean` | clean | ✓ |
| 275 | POST | `/monitor/operlog/export` | export | ✓ |
| 276 | GET | `/monitor/operlog/list` | list | ✓ |
| 277 | GET | `/monitor/server` | getInfo | ✓ |

## 12、统计分析（29 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 278 | GET | `/analysis/trajectory/overview` | getTrajectoryAnalysisOverview | ✓ |
| 279 | GET | `/analysis/trajectory/quality/{plotId}` | getTrajectoryQuality | ✓ |
| 280 | GET | `/analysis/trajectory/time-range` | getTrajectoryAnalysisByTimeRange | ✓ |
| 281 | GET | `/analysis/user/authenticity` | analyzeOneUserAuthenticity | ✓ |
| 282 | GET | `/analysis/user/authenticity/all` | analyzeAllUsersAuthenticity | ✓ |
| 283 | GET | `/analysis/user/high-risk` | getHighRiskUsers | ✓ |
| 284 | GET | `/analysis/user/one` | analyzeUserActivity | ✓ |
| 285 | GET | `/analysis/user/overview` | getOverview | ✓ |
| 286 | GET | `/analysis/user/top-active` | getTopActiveUsers | ✓ |
| 287 | GET | `/screen/getActiveUserPercentage` | getActiveUserPercentage | ✓ |
| 288 | GET | `/screen/getBiggestFieldWorkType` | getBiggestFieldWorkType | ✓ |
| 289 | GET | `/screen/getCropSituation` | getCropSituation | ✓ |
| 290 | GET | `/screen/getFarmWorkInfo` | getFarmWorkInfo | ✓ |
| 291 | GET | `/screen/getFinishedFarmWorkPercentage` | getFinishedFarmWorkPercentage | ✓ |
| 292 | GET | `/screen/getLandPlotCountByProvice` | getLandPlotCountInProvince | ✓ |
| 293 | GET | `/screen/getLandPlotCountInDetailedProvince` | getLandPlotCountInDetailedProvince | ✓ |
| 294 | GET | `/screen/getLandPlotNumByMonth` | getLandPlotNumByMonth | ✓ |
| 295 | GET | `/screen/getLandPlotsTotalArea` | getLandPlotsTotalArea | ✓ |
| 296 | GET | `/screen/getLandPlotsWithinProvince` | getLandPlotsWithinProvince | ✓ |
| 297 | GET | `/screen/getMostCrop` | getMostCrop | ✓ |
| 298 | GET | `/screen/getMostFarmWorkProvince` | getMostFarmWorkProvince | ✓ |
| 299 | GET | `/screen/getMostFieldWorkType` | getMostFieldWorkType | ✓ |
| 300 | GET | `/screen/getScreenStatistics` | getScreenStatistics | ✓ |
| 301 | GET | `/screen/getTrajectoryNumByMonth` | getTrajectoryNumByMonth | ✓ |
| 302 | GET | `/screen/refresh` | refreshScreenStatistics | ✓ |
| 303 | GET | `/static/user/dau` | getUserStatistics | ✓ |
| 304 | GET | `/static/user/lc` | getUserLoginCount | ✓ |
| 305 | GET | `/static/user/location` | getUserLocation | ✓ |
| 306 | GET | `/static/user/rc` | getUserRegisterCount | ✓ |

## 13、通用与测试（11 个）

| # | 方法 | 路径 | 说明 | 前端 |
|---|---|---|---|---|
| 307 | GET | `/common/download` | fileDownload |  |
| 308 | GET | `/common/download/resource` | resourceDownload |  |
| 309 | POST | `/common/upload` | uploadFile |  |
| 310 | POST | `/common/uploads` | uploadFiles |  |
| 311 | DELETE | `/test/user/{userId}` | 删除用户信息 |  |
| 312 | GET | `/test/user/{userId}` | 获取用户详细 |  |
| 313 | GET | `/test/user/list` | 获取用户列表 |  |
| 314 | POST | `/test/user/save` | 新增用户 |  |
| 315 | PUT | `/test/user/update` | 更新用户 |  |
| 316 | GET | `/version` | getVersionCode |  |
| 317 | POST | `/version` | updateVersionCode |  |

---

## 附录 A · 前端 api 文件与模块对应

| 前端文件 | 接口函数数 | 对应业务域 |
|---|---|---|
| `02-machinery.js` | 9 | 农机管理 |
| `04-land.js` | 32 | 地块管理 |
| `06-trajectory.js` | 10 | 轨迹与核算 |
| `07-dispatch.js` | 10 | 作业调度 |
| `08-settlement.js` | 16 | 内部结算 |
| `09-agent.js` | 12 | 智能体与知识库 |
| `10-system.js` | 113 | 系统管理 |
| `11-monitor.js` | 32 | 监控运维 |
| `12-analysis.js` | 29 | 统计分析 |
| `crop.js` | 4 | 作物字典 |
| `fieldWork.js` | 3 | 作业项字典 |
| `login.js` | 11 | 认证与登录 |
| `menu.js` | 1 | 菜单与路由 |

## 附录 B · 前端未封装的接口（页面未涉及）

> 主要是测试类 `/test/*`、通用上传下载 `/common/*`、版本 `/version`、Swagger 生成的 `/render` 占位，以及原始轨迹的 PATCH/DELETE/POST/PUT 等价动词（后端一个查询接口被 OpenAPI 展开成 5 个方法，前端只用 GET）。

| 分组 | 方法 | 路径 | 说明 |
|---|---|---|---|
| 认证与登录 | POST | `/loginQR` | loginByQRCode |
| 认证与登录 | GET | `/loginWechatMobile` | loginWechatMobile |
| 认证与登录 | GET | `/loginWithoutSecret` | 免密登录 |
| 认证与登录 | DELETE | `/render` | render_5 |
| 认证与登录 | GET | `/render` | render |
| 认证与登录 | PATCH | `/render` | render_4 |
| 认证与登录 | POST | `/render` | render_2 |
| 认证与登录 | PUT | `/render` | render_3 |
| 认证与登录 | DELETE | `/signOut/{username}` | 注销用户 |
| 农活招工 | DELETE | `/farmWork/signOut/{username}` | 注销该用户的地块 |
| 农活招工 | POST | `/workingLandPlot/workingTrajectory` | queryWorkingTrajectoryOfLandPlot |
| 作业类型与作物 | POST | `/fieldWork/addWork` | 添加新的工作类型 |
| 轨迹管理 | DELETE | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |
| 轨迹管理 | PATCH | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |
| 轨迹管理 | POST | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |
| 轨迹管理 | PUT | `/originalTrajectory/queryOriginalTrajectory` | 查询原始轨迹 |
| 轨迹管理 | DELETE | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |
| 轨迹管理 | PATCH | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |
| 轨迹管理 | POST | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |
| 轨迹管理 | PUT | `/originalTrajectory/queryOriginalTrajectoryByPhoneAndTime` | 根据手机号时间查询原始轨迹 |
| 通用与测试 | GET | `/common/download` | fileDownload |
| 通用与测试 | GET | `/common/download/resource` | resourceDownload |
| 通用与测试 | POST | `/common/upload` | uploadFile |
| 通用与测试 | POST | `/common/uploads` | uploadFiles |
| 通用与测试 | DELETE | `/test/user/{userId}` | 删除用户信息 |
| 通用与测试 | GET | `/test/user/{userId}` | 获取用户详细 |
| 通用与测试 | GET | `/test/user/list` | 获取用户列表 |
| 通用与测试 | POST | `/test/user/save` | 新增用户 |
| 通用与测试 | PUT | `/test/user/update` | 更新用户 |
| 通用与测试 | GET | `/version` | getVersionCode |
| 通用与测试 | POST | `/version` | updateVersionCode |

## 附录 B2 · 前端有封装、但契约清单未收录的接口

> 这些路径在前端代码里真实存在，但 `AgriNav接口清单.md` 没有列出（多为新增页面用的业务接口，清单尚未同步）。

| 方法 | 路径 | 前端文件 |
|---|---|---|
| GET | `/agent/alert/${encodeURIComponent(id)}` | `09-agent.js` |
| GET | `/agent/alert/list` | `09-agent.js` |
| GET | `/captchaImage` | `login.js` |
| GET | `/captchaQR` | `login.js` |
| GET | `/dispatch/suggestion` | `07-dispatch.js` |
| POST | `/loginByPassword` | `login.js` |
| POST | `/logout` | `login.js` |
| POST | `/register` | `login.js` |
| GET | `/validateQR` | `login.js` |

## 附录 C · 答辩口径（怎么报数字）

1. 被问『一共多少个接口』：答 **317 个**，分 **13 个业务分组**，来源是 springdoc 自动生成的 OpenAPI 契约，不是手写文档。
2. 被追问『前端用了多少』：答 **前端已封装 286 个**，其余是测试类 `/test/*`、通用上传下载 `/common/*`、版本 `/version` 等平台接口，CMS 业务页面不涉及。
3. 所有请求统一走 `utils/request.js`：自动注入 `Authorization: Bearer {token}`，401 统一跳登录，业务错误按 body.code 分类，HTTP 状态统一 200。
4. 分页统一 `pageNum / pageSize`；后端地块接口只认 `current / size`，在 `services/remote.js` 做了入参映射——这是接口对接里踩过的真实坑。
5. 每个分组内的方法分布可直接背：GET 类查询、POST 类新增/列表检索、PUT 类更新、DELETE 类删除，与若依后端 RestFul 风格一致。

