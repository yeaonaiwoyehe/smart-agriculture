# CMS 前端待接入接口清单（S14.1）

> 仅收录真正值得由 CMS 前端接入的未接入接口（C 状态，共 191 个），E/F 状态不列入。
按业务模块和优先级排序：P0=系统管理补全（页面已存在仅缺功能），P1=核心业务补全，P2=分析/增强。


## 优先级 P0


### 系统管理（110 个）

- 推荐接入页面：views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页）
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `POST /system/changelog`（SysChangeLogController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/changelog/list/{releaseNoteId}`（SysChangeLogController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/changelog/{id}`（SysChangeLogController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/changelog`（SysChangeLogController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/changelog/{id}`（SysChangeLogController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/config/list`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/config/export`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/config/{configId}`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/config/configKey/{configKey}`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/config`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/config`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/config/{configIds}`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/config/refreshCache`（SysConfigController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dept/list`（SysDeptController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dept/list/exclude/{deptId}`（SysDeptController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dept/{deptId}`（SysDeptController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/dept`（SysDeptController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/dept`（SysDeptController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/dept/{deptId}`（SysDeptController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dict/data/list`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/dict/data/export`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dict/data/{dictCode}`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dict/data/type/{dictType}`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/dict/data`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/dict/data`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/dict/data/{dictCodes}`（SysDictDataController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dict/type/list`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/dict/type/export`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dict/type/{dictId}`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/dict/type`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/dict/type`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/dict/type/{dictIds}`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/dict/type/refreshCache`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/dict/type/optionselect`（SysDictTypeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/feedback`（SysFeedbackController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/feedback/myFeedback`（SysFeedbackController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/feedback/list`（SysFeedbackController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/feedback/check`（SysFeedbackController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/feedback/labels`（SysFeedbackController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `ANY /`（SysIndexController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /loginQR`（SysLoginController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `ANY /render`（SysLoginController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /loginOAuth`（SysLoginController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /loginWechatMobile`（SysLoginController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /loginWithoutSecret`（SysLoginController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /signOut/{username}`（SysLoginController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/menu/list`（SysMenuController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/menu/{menuId}`（SysMenuController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/menu/roleMenuTreeselect/{roleId}`（SysMenuController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/menu`（SysMenuController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/menu`（SysMenuController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/menu/{menuId}`（SysMenuController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/notice/list`（SysNoticeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/notice/{noticeId}`（SysNoticeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/notice`（SysNoticeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/notice`（SysNoticeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/notice/{noticeIds}`（SysNoticeController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/notification/{id}`（SysNotificationController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/notification`（SysNotificationController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/notification/unread`（SysNotificationController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/notification`（SysNotificationController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/notification/{id}`（SysNotificationController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/notification`（SysNotificationController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /permission/check`（SysPermissionController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/post/list`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/post/export`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/post/{postId}`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/post`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/post`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/post/{postIds}`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/post/optionselect`（SysPostController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/user/profile`（SysProfileController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user/profile`（SysProfileController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user/profile/updatePwd`（SysProfileController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/user/profile/avatar`（SysProfileController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user/profile/phoneNumber`（SysProfileController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /register`（SysRegisterController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/releaseNote`（SysReleaseNoteController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/releaseNote/list`（SysReleaseNoteController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/releaseNote/{id}`（SysReleaseNoteController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/releaseNote`（SysReleaseNoteController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/releaseNote/{id}`（SysReleaseNoteController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/role/export`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/role/{roleId}`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/role`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/role`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/role/dataScope`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/role/changeStatus`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/role/{roleIds}`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/role/optionselect`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/role/authUser/allocatedList`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/role/authUser/unallocatedList`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/role/authUser/cancel`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/role/authUser/cancelAll`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/role/authUser/selectAll`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/role/deptTree/{roleId}`（SysRoleController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/user/export`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/user/importData`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/user/importTemplate`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/user/check/{phoneNumber}`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/user/bind`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/user/`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `POST /system/user`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `DELETE /system/user/{userIds}`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user/resetPwd`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user/changeStatus`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/user/authRole/{userId}`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `PUT /system/user/authRole`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |
| `GET /system/user/deptTree`（SysUserController） | views/system/SystemManage.vue（扩展用户/角色/字典/参数/公告/通知/反馈标签页） | 在 SystemManage.vue 对应标签页补表格+表单，走 api/system/* 现有封装 |

## 优先级 P1


### 地块与田间作业（26 个）

- 推荐接入页面：views/land/LandList.vue / views/workorder/WorkorderList.vue
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `POST /landPlot/boundary/clip`（BoundaryQueryController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /crop/addCrop`（CropController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /crop/updateCrop`（CropController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /fieldWork/addWork`（FieldWorkController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /fieldWork/updateWork`（FieldWorkController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landAddress/getCity`（LandAddressController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landAddress/getDistrict`（LandAddressController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landAddress/getVillage`（LandAddressController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landAddress/getHamlet`（LandAddressController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/remeasure`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/history`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `PUT /landPlot/{id}`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/byCoordinate`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/query`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/queryByAddress`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/queryByAddressAll`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/area`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlot/areaByAddress`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /landPlot/signOut/{username}`（LandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landPlotExclude/addLandPlotExclude`（LandPlotExcludeController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /landPlotExclude/queryByLandPlotId`（LandPlotExcludeController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landPlotExclude/batchQuery`（LandPlotExcludeController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /landPlot/groups`（LandPlotGroupingController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `PUT /landPlot/groups/assignment`（LandPlotGroupingController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /workingLandPlot`（WorkingLandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /workingLandPlot/workingTrajectory`（WorkingLandPlotController） | views/land/LandList.vue / views/workorder/WorkorderList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 轨迹管理（12 个）

- 推荐接入页面：views/workorder/WorkorderList.vue（轨迹回放面板扩展）
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `POST effectiveTrajectory`（EffectiveTrajectoryController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET effectiveTrajectory/byPhoneNumber`（EffectiveTrajectoryController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE effectiveTrajectory/signOut/{username}`（EffectiveTrajectoryController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `ANY /originalTrajectory/queryOriginalTrajectory`（OriginalTrajectoryController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /originalTrajectory/deleteByUserName`（OriginalTrajectoryController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /trajectory/playback/anomalies/demo`（TrajectoryAnomalyDemoController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /trajectory/playback/anomalies/demo/workorder`（TrajectoryAnomalyDemoController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /trajectory/playback/corrections`（TrajectoryCorrectionController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /trajectory/playback/corrections`（TrajectoryCorrectionController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /trajectory/playback/corrections/history`（TrajectoryCorrectionController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /trajectoryInfo`（TrajectoryInfoController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /trajectoryInfo/picture`（TrajectoryInfoController） | views/workorder/WorkorderList.vue（轨迹回放面板扩展） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 通用/文件/版本（9 个）

- 推荐接入页面：通用上传组件 / 登录页
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `GET /validate`（CaptchaController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /validateQR`（CaptchaController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /captchaQR`（CaptchaController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /common/download`（CommonController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /common/upload`（CommonController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /common/uploads`（CommonController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /common/download/resource`（CommonController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /version`（VersionCodeController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /version`（VersionCodeController） | 通用上传组件 / 登录页 | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 农机与农事（2 个）

- 推荐接入页面：views/machine/MachineList.vue / views/farmWork/FarmWorkList.vue
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `DELETE /agriculturalMachinery/signOut/{username}`（AgriculturalMachineryController） | views/machine/MachineList.vue / views/farmWork/FarmWorkList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /farmWork/signOut/{username}`（FarmWorkController） | views/machine/MachineList.vue / views/farmWork/FarmWorkList.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

## 优先级 P2


### 数据分析（9 个）

- 推荐接入页面：views/report/Report.vue（扩展分析标签页）
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `GET /analysis/trajectory/quality/{plotId}`（TrajectoryAnalysisController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/trajectory/time-range`（TrajectoryAnalysisController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/trajectory/overview`（TrajectoryAnalysisController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/user/one`（UserBehaviorController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/user/overview`（UserBehaviorController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/user/top-active`（UserBehaviorController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/user/high-risk`（UserBehaviorController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/user/authenticity`（UserBehaviorController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /analysis/user/authenticity/all`（UserBehaviorController） | views/report/Report.vue（扩展分析标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 系统监控（9 个）

- 推荐接入页面：views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `POST /monitor/logininfor/export`（SysLogininforController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /monitor/logininfor/{infoIds}`（SysLogininforController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /monitor/logininfor/clean`（SysLogininforController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /monitor/logininfor/unlock/{userName}`（SysLogininforController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /monitor/operlog/export`（SysOperlogController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /monitor/operlog/{operIds}`（SysOperlogController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /monitor/operlog/clean`（SysOperlogController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /monitor/online/list`（SysUserOnlineController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `DELETE /monitor/online/{tokenId}`（SysUserOnlineController） | views/system/SystemManage.vue（监控标签页）或新建 views/monitor/Online.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### AI智能体（5 个）

- 推荐接入页面：views/agent/KnowledgeBase.vue / Workbench.vue
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `GET /knowledge/ask`（KnowledgeBaseController） | views/agent/KnowledgeBase.vue / Workbench.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /knowledge/faq/rebuild`（KnowledgeBaseController） | views/agent/KnowledgeBase.vue / Workbench.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /learning/list`（LearningController） | views/agent/KnowledgeBase.vue / Workbench.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /learning/draft`（LearningController） | views/agent/KnowledgeBase.vue / Workbench.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `POST /learning/approve/{id}`（LearningController） | views/agent/KnowledgeBase.vue / Workbench.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 用户统计（4 个）

- 推荐接入页面：views/report/Report.vue（用户统计标签页）
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `GET /static/user/dau`（UserStaticController） | views/report/Report.vue（用户统计标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /static/user/lc`（UserStaticController） | views/report/Report.vue（用户统计标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /static/user/rc`（UserStaticController） | views/report/Report.vue（用户统计标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /static/user/location`（UserStaticController） | views/report/Report.vue（用户统计标签页） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 密钥交换（2 个）

- 推荐接入页面：utils/request.js（请求加密开关）
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `POST /system/key/exchange`（KeyExchangeController） | utils/request.js（请求加密开关） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /system/key/public`（KeyExchangeController） | utils/request.js（请求加密开关） | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

### 数据大屏（1 个）

- 推荐接入页面：views/dashboard/Dashboard.vue
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `GET /screen/getLandPlotCountByProvice`（ScreenController） | views/dashboard/Dashboard.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

## 优先级 P3


### 结算管理（2 个）

- 推荐接入页面：views/settlement/Settlement.vue
- 前置条件：登录态可用（Bearer token），`/prod-api` 代理正常；模块权限菜单若缺失需先在角色管理勾选对应 perms
- 后端确认：无需（接口已稳定，直接按契约接入）（个别接口见行内标注）

| 接口契约 | 推荐接入页面 | 具体工作 |
| --- | --- | --- |
| `GET /pricingRule/{id}`（PricingRuleController） | views/settlement/Settlement.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |
| `GET /reviewRequest/{id}`（ReviewRequestController） | views/settlement/Settlement.vue | 在页面补调用与展示，封装可在 src/api 或 remote.js 补函数 |

## 最值得优先接入的三个业务模块

1. **系统管理写操作补全（P0）**：SystemManage.vue 目前只有只读列表（用户/角色/登录日志/操作日志）+菜单树+权限审计，缺用户增删改/重置密码/角色授权、字典、参数、公告、通知、反馈处理等全部写页面——这是 CMS 最核心的管理能力缺口。
2. **地块业务查询与维护补全（P1）**：LandList.vue 已接基础 CRUD/导入/分组只读，但 queryByAddress 系列、area 统计、history、remeasure、排除区（landPlotExclude）、边界裁剪 /clip、分组写接口均未接，直接影响地图作业体验。
3. **数据分析接入（P2）**：/analysis/trajectory、/analysis/user、/static/user 共 13 个只读接口后端已稳定，Report.vue/Dashboard.vue 有现成图表组件，接入成本低、展示价值高。