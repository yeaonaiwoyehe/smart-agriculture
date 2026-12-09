<template>
  <div class="page">
    <el-alert v-if="!isAdmin" class="mt-3" type="warning" :closable="false" show-icon
      title="当前账号没有访问系统管理的权限，管理查询已被阻止。" />
    <template v-else>
    <PageHeader title="权限与审计" desc="用户、角色与操作审计">
      <template #actions>
        <el-button :icon="Refresh" :loading="currentLoading" @click="reloadCurrent">刷新</el-button>
      </template>
    </PageHeader>

    <el-tabs v-model="tab" class="mt-3">
      <!-- ==================== 用户管理 ==================== -->
      <el-tab-pane label="用户管理" name="users">
        <div class="filter-bar">
          <el-input v-model="userFilters.userName" placeholder="用户账号" clearable style="width: 170px"
            :prefix-icon="Search" @keyup.enter="apply('users')" />
          <el-input v-model="userFilters.phonenumber" placeholder="手机号" clearable style="width: 160px"
            @keyup.enter="apply('users')" />
          <el-select v-model="userFilters.status" style="width: 120px" @change="apply('users')">
            <el-option label="全部状态" value="" />
            <el-option label="正常" value="0" />
            <el-option label="停用" value="1" />
          </el-select>
          <!-- 部门筛选来自后端 /system/user/deptTree，按 deptId 过滤（含下级部门，由后端 SQL 决定） -->
          <el-tree-select v-model="userFilters.deptId" :data="userDeptTree" node-key="id"
            :props="{ label: 'label', children: 'children' }" check-strictly clearable
            placeholder="所属部门" style="width: 190px" :loading="userDeptLoading" @change="apply('users')" />
          <el-button type="primary" @click="apply('users')">查询</el-button>
          <el-button @click="resetUsers">重置</el-button>
          <span v-if="userDeptError" class="filter-hint">{{ userDeptError }}</span>
          <span class="filter-hint grow">数据范围由角色决定；支持编辑昵称、手机号、部门、角色与状态</span>
        </div>

        <div v-if="state.users.error" class="state-block">
          <el-alert :type="alertType(state.users.error)" :closable="false" show-icon :title="state.users.error.message" />
          <el-button v-if="state.users.error.kind !== 'forbidden'" size="small" @click="loadUsers">重新加载</el-button>
        </div>
        <PanelCard v-else flush>
          <div v-loading="state.users.loading">
            <el-table v-if="state.users.list.length" :data="state.users.list" size="small" style="width: 100%">
              <el-table-column prop="userName" label="用户账号" min-width="120" />
              <el-table-column prop="nickName" label="昵称" min-width="100" />
              <el-table-column label="手机号" min-width="126">
                <template #default="{ row }"><span class="mono">{{ row.phone || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="email" label="邮箱" min-width="150" show-overflow-tooltip />
              <el-table-column prop="deptName" label="部门" min-width="110">
                <template #default="{ row }">{{ row.deptName || '—' }}</template>
              </el-table-column>
              <el-table-column label="状态" width="90" align="center">
                <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
              </el-table-column>
              <el-table-column label="最后登录" min-width="140">
                <template #default="{ row }"><span class="mono">{{ row.loginDate || '—' }}</span></template>
              </el-table-column>
              <el-table-column label="登录IP" min-width="120">
                <template #default="{ row }"><span class="mono">{{ row.loginIp || '—' }}</span></template>
              </el-table-column>
              <el-table-column label="操作" width="130" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" @click="openUserEdit(row)">编辑</el-button>
                  <el-button link type="primary" size="small" @click="openUserDetail(row)">详情</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-else-if="!state.users.loading" description="暂无数据" />
          </div>
          <div v-if="state.users.total !== null" class="panel-pager">
            <el-pagination v-model:current-page="state.users.page" v-model:page-size="state.users.size"
              :page-sizes="[10, 20, 50]" :total="state.users.total"
              layout="total, sizes, prev, pager, next" size="small"
              @current-change="loadUsers" @size-change="onSize('users')" />
          </div>
        </PanelCard>

        <!-- 用户详情：真实 /system/user/{userId}，角色/岗位按 roleIds/postIds 精确匹配 -->
        <el-drawer v-model="userDetail.visible" title="用户详情" size="520px" destroy-on-close>
          <div v-if="userDetail.error" class="state-block">
            <el-alert :type="alertType(userDetail.error)" :closable="false" show-icon
              :title="userDetail.error.message" />
            <el-button v-if="userDetail.error.kind !== 'forbidden'" size="small"
              @click="loadUserDetail(userDetail.userId)">重新加载</el-button>
          </div>
          <div v-else v-loading="userDetail.loading">
            <el-descriptions :column="1" border size="small">
              <el-descriptions-item label="用户账号">{{ userDetail.data.userName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="用户昵称">{{ userDetail.data.nickName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="用户ID">{{ userDetail.data.userId || '—' }}</el-descriptions-item>
              <el-descriptions-item label="所属部门">{{ userDetail.data.deptName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="手机号码">
                <span class="mono">{{ userDetail.data.phone || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="用户邮箱">{{ userDetail.data.email || '—' }}</el-descriptions-item>
              <el-descriptions-item label="用户性别">{{ userDetail.data.sexLabel || '—' }}</el-descriptions-item>
              <el-descriptions-item label="用户状态">
                <StatusTag v-if="userDetail.data.statusLabel" :status="userDetail.data.statusLabel" />
                <span v-else>—</span>
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">
                <span class="mono">{{ userDetail.data.createTime || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="最后登录IP">
                <span class="mono">{{ userDetail.data.loginIp || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="已分配角色">
                <template v-if="userDetail.data.roles.length">
                  <el-tag v-for="item in userDetail.data.roles" :key="item.id" size="small" class="mr-1">
                    {{ item.name }}<span v-if="item.key" class="tag-key">（{{ item.key }}）</span>
                  </el-tag>
                </template>
                <span v-else>后端未返回已分配角色</span>
              </el-descriptions-item>
              <el-descriptions-item label="已分配岗位">
                <template v-if="userDetail.data.posts.length">
                  <el-tag v-for="item in userDetail.data.posts" :key="item.id" size="small" class="mr-1">
                    {{ item.name }}<span v-if="item.code" class="tag-key">（{{ item.code }}）</span>
                  </el-tag>
                </template>
                <span v-else>后端未返回已分配岗位</span>
              </el-descriptions-item>
            </el-descriptions>
            <p class="drawer-tip">
              角色/岗位取自 GET /system/user/{userId} 的 roleIds/postIds 与同响应中的角色、岗位列表精确匹配；
              本页不推断关联关系，也不展示 password、delFlag 等内部字段。
            </p>
          </div>
        </el-drawer>

        <!-- 编辑用户：PUT /system/user，仅提交基础信息、部门与角色（密码不在此修改） -->
        <el-drawer v-model="userEdit.visible" title="编辑用户" size="520px" destroy-on-close>
          <div v-loading="userEdit.loading">
            <el-alert v-if="userEdit.error" :type="alertType(userEdit.error)" :closable="false" show-icon
              :title="userEdit.error.message" style="margin-bottom: 12px" />
            <el-form ref="userEditFormRef" :model="userEdit.form" :rules="userEditRules"
              label-width="92px" size="default">
              <el-form-item label="用户账号">
                <el-input v-model="userEdit.form.userName" disabled />
              </el-form-item>
              <el-form-item label="用户昵称" prop="nickName">
                <el-input v-model="userEdit.form.nickName" maxlength="30" show-word-limit />
              </el-form-item>
              <el-form-item label="手机号码" prop="phonenumber">
                <el-input v-model="userEdit.form.phonenumber" maxlength="11" />
              </el-form-item>
              <el-form-item label="用户邮箱" prop="email">
                <el-input v-model="userEdit.form.email" maxlength="50" />
              </el-form-item>
              <el-form-item label="所属部门" prop="deptId">
                <el-tree-select v-model="userEdit.form.deptId" :data="userDeptTree" node-key="id"
                  :props="{ label: 'label', children: 'children' }" check-strictly clearable
                  placeholder="请选择部门" style="width: 100%" :loading="userDeptLoading" />
              </el-form-item>
              <el-form-item label="角色" prop="roleIds">
                <el-select v-model="userEdit.form.roleIds" multiple collapse-tags collapse-tags-tooltip
                  placeholder="请选择角色" style="width: 100%" :loading="roleOptionsLoading">
                  <el-option v-for="item in roleOptions" :key="item.id" :value="item.id"
                    :label="item.status === '1' ? item.roleName + '（停用）' : item.roleName" />
                </el-select>
              </el-form-item>
              <el-form-item label="性别" prop="sex">
                <el-radio-group v-model="userEdit.form.sex">
                  <el-radio value="0">男</el-radio>
                  <el-radio value="1">女</el-radio>
                  <el-radio value="2">未知</el-radio>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="状态" prop="status">
                <el-radio-group v-model="userEdit.form.status">
                  <el-radio value="0">正常</el-radio>
                  <el-radio value="1">停用</el-radio>
                </el-radio-group>
              </el-form-item>
            </el-form>
            <p class="drawer-tip">
              保存调用 PUT /system/user；后端会按 roleIds 重建角色关联，因此角色为必填项。
              用户账号是登录名，此处只读；密码请在「重置密码」等专用入口处理。
            </p>
          </div>
          <template #footer>
            <el-button @click="userEdit.visible = false">取消</el-button>
            <el-button type="primary" :loading="userEdit.saving" @click="submitUserEdit">保存</el-button>
          </template>
        </el-drawer>
      </el-tab-pane>

      <!-- ==================== 角色权限 ==================== -->
      <el-tab-pane label="角色权限" name="roles">
        <div class="filter-bar">
          <el-input v-model="roleFilters.roleName" placeholder="角色名称" clearable style="width: 170px"
            :prefix-icon="Search" @keyup.enter="apply('roles')" />
          <el-input v-model="roleFilters.roleKey" placeholder="角色权限字符" clearable style="width: 170px"
            @keyup.enter="apply('roles')" />
          <el-select v-model="roleFilters.status" style="width: 120px" @change="apply('roles')">
            <el-option label="全部状态" value="" />
            <el-option label="正常" value="0" />
            <el-option label="停用" value="1" />
          </el-select>
          <el-button type="primary" @click="apply('roles')">查询</el-button>
          <el-button @click="resetRoles">重置</el-button>
          <span class="filter-hint grow">菜单授权保存已接入（updateRole + menuIds）；角色新增、基础信息编辑与数据范围调整暂未开放</span>
        </div>

        <div v-if="state.roles.error" class="state-block">
          <el-alert :type="alertType(state.roles.error)" :closable="false" show-icon :title="state.roles.error.message" />
          <el-button v-if="state.roles.error.kind !== 'forbidden'" size="small" @click="loadRoles">重新加载</el-button>
        </div>
        <PanelCard v-else flush>
          <div v-loading="state.roles.loading">
            <el-table v-if="state.roles.list.length" :data="state.roles.list" size="small" style="width: 100%">
              <el-table-column prop="roleName" label="角色名称" min-width="140" />
              <el-table-column prop="roleKey" label="权限字符" min-width="140">
                <template #default="{ row }"><span class="mono">{{ row.roleKey || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="roleSort" label="排序" width="80" align="center">
                <template #default="{ row }">{{ row.roleSort ?? '—' }}</template>
              </el-table-column>
              <el-table-column prop="dataScopeLabel" label="数据范围" min-width="130" />
              <el-table-column label="状态" width="90" align="center">
                <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
              </el-table-column>
              <el-table-column label="操作" width="210">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" @click="openRoleDialog(row, true)">查看权限</el-button>
                  <el-button link type="success" size="small" @click="openRoleDialog(row, false)">配置权限</el-button>
                  <el-button link type="primary" size="small" @click="openRoleDetail(row)">详情</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-else-if="!state.roles.loading" description="暂无数据" />
          </div>
          <div v-if="state.roles.total !== null" class="panel-pager">
            <el-pagination v-model:current-page="state.roles.page" v-model:page-size="state.roles.size"
              :page-sizes="[10, 20, 50]" :total="state.roles.total"
              layout="total, sizes, prev, pager, next" size="small"
              @current-change="loadRoles" @size-change="onSize('roles')" />
          </div>
        </PanelCard>
<!-- 角色详情：真实 /system/role/{roleId} + /system/role/authUser/allocatedList -->
        <el-drawer v-model="roleDetail.visible" title="角色详情" size="640px" destroy-on-close>
          <div v-if="roleDetail.error" class="state-block">
            <el-alert :type="alertType(roleDetail.error)" :closable="false" show-icon
              :title="roleDetail.error.message" />
            <el-button v-if="roleDetail.error.kind !== 'forbidden'" size="small"
              @click="loadRoleDetail(roleDetail.id)">重新加载</el-button>
          </div>
          <div v-else v-loading="roleDetail.loading">
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="角色名称">{{ roleDetail.data.roleName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="权限字符">
                <span class="mono">{{ roleDetail.data.roleKey || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="角色ID">{{ roleDetail.data.id || '—' }}</el-descriptions-item>
              <el-descriptions-item label="显示顺序">{{ roleDetail.data.roleSort ?? '—' }}</el-descriptions-item>
              <el-descriptions-item label="数据范围">{{ roleDetail.data.dataScopeLabel || '—' }}</el-descriptions-item>
              <el-descriptions-item label="状态">
                <StatusTag v-if="roleDetail.data.statusLabel" :status="roleDetail.data.statusLabel" />
                <span v-else>—</span>
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">
                <span class="mono">{{ roleDetail.data.createTime || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="备注">{{ roleDetail.data.remark || '—' }}</el-descriptions-item>
            </el-descriptions>
            <p class="drawer-tip">
              菜单授权明细以「查看权限」矩阵为准（来源 /system/menu/roleMenuTreeselect）。
              /system/role/{roleId} 的 menuIds、deptIds 在本环境恒为空，不作为授权数量展示；
              超级管理员（admin）不受菜单限制。
            </p>

            <div class="drawer-sub-title">已分配用户（{{ roleDetail.users.total ?? 0 }}）</div>
            <div v-if="roleDetail.users.error" class="state-block">
              <el-alert :type="alertType(roleDetail.users.error)" :closable="false" show-icon
                :title="roleDetail.users.error.message" />
              <el-button size="small" @click="loadRoleUsers">重新加载</el-button>
            </div>
            <div v-else v-loading="roleDetail.users.loading">
              <el-table v-if="roleDetail.users.list.length" :data="roleDetail.users.list" size="small"
                style="width: 100%">
                <el-table-column label="用户账号" min-width="120">
                  <template #default="{ row }"><span class="mono">{{ row.userName || '—' }}</span></template>
                </el-table-column>
                <el-table-column label="用户昵称" min-width="100">
                  <template #default="{ row }">{{ row.nickName || '—' }}</template>
                </el-table-column>
                <el-table-column label="部门" min-width="110">
                  <template #default="{ row }">{{ row.deptName || '—' }}</template>
                </el-table-column>
                <el-table-column label="手机号" min-width="120">
                  <template #default="{ row }"><span class="mono">{{ row.phone || '—' }}</span></template>
                </el-table-column>
                <el-table-column label="状态" width="80" align="center">
                  <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
                </el-table-column>
              </el-table>
              <el-empty v-else-if="!roleDetail.users.loading" description="该角色暂无已分配用户" />
            </div>
            <div v-if="roleDetail.users.total !== null" class="panel-pager">
              <el-pagination v-model:current-page="roleDetail.users.page" v-model:page-size="roleDetail.users.size"
                :page-sizes="[10, 20, 50]" :total="roleDetail.users.total"
                layout="total, sizes, prev, pager, next" size="small"
                @current-change="loadRoleUsers" @size-change="onRoleUserSize" />
            </div>
          </div>
        </el-drawer>
      </el-tab-pane>

      <!-- ==================== 部门管理（只读，S14.11B） ==================== -->
      <el-tab-pane label="部门管理" name="dept">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起部门请求 -->
        <DeptPanel v-if="loaded.dept" ref="deptPanelRef" />
      </el-tab-pane>

      <!-- ==================== 岗位管理（只读，S14.11C） ==================== -->
      <el-tab-pane label="岗位管理" name="post">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起岗位请求 -->
        <PostPanel v-if="loaded.post" ref="postPanelRef" />
      </el-tab-pane>

      <!-- ==================== 个人中心（只读，S14.11E） ==================== -->
      <el-tab-pane label="个人中心" name="profile">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起个人资料请求 -->
        <ProfilePanel v-if="loaded.profile" ref="profilePanelRef" />
      </el-tab-pane>

      <!-- ==================== 通知公告（只读，S14.11D） ==================== -->
      <el-tab-pane label="通知公告" name="notice">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起公告请求 -->
        <NoticePanel v-if="loaded.notice" ref="noticePanelRef" />
      </el-tab-pane>

      <!-- ==================== 系统字典（/system/dict，只读，S14.11A） ==================== -->
      <el-tab-pane label="系统字典" name="sysdict">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起字典请求 -->
        <SystemDictPanel v-if="loaded.sysdict" ref="sysDictPanelRef" />
      </el-tab-pane>

      <!-- ==================== 业务字典（field 模块：作物 / 作业项） ==================== -->
      <el-tab-pane label="业务字典" name="dict">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起字典请求 -->
        <BusinessDictPanel v-if="loaded.dict" ref="dictPanelRef" />
      </el-tab-pane>

      <!-- ==================== 参数配置（S14.16A，只读） ==================== -->
      <el-tab-pane label="参数配置" name="config">
        <!-- 首次进入该页签才挂载，避免在其它页签时也发起参数请求 -->
        <SystemConfigPanel v-if="loaded.config" ref="configPanelRef" />
      </el-tab-pane>

      <el-tab-pane label="在线用户" name="online">
        <!-- S14.21B：只读面板，GET /monitor/online/list（权限 monitor:online:list），无强退写操作 -->
        <OnlineUsersPanel v-if="loaded.online" ref="onlinePanelRef" />
      </el-tab-pane>

      <el-tab-pane label="服务器监控" name="server">
        <!-- S14.50B：只读面板，GET /monitor/server + /monitor/cache + getNames（权限 monitor:server:list / monitor:cache:list），
             无缓存键/值浏览、无清理写操作；仅超管可见（页签门禁 + 后端权限双重）。 -->
        <ServerMonitorPanel v-if="loaded.server" ref="serverPanelRef" />
      </el-tab-pane>

      <!-- ==================== 登录日志 ==================== -->
      <el-tab-pane label="登录日志" name="login">
        <div class="filter-bar">
          <el-input v-model="loginFilters.userName" placeholder="用户账号" clearable style="width: 160px"
            :prefix-icon="Search" @keyup.enter="apply('login')" />
          <el-input v-model="loginFilters.ipaddr" placeholder="登录 IP" clearable style="width: 150px"
            @keyup.enter="apply('login')" />
          <el-select v-model="loginFilters.status" style="width: 120px" @change="apply('login')">
            <el-option label="全部结果" value="" />
            <el-option label="成功" value="0" />
            <el-option label="失败" value="1" />
          </el-select>
          <el-date-picker v-model="loginFilters.dateRange" type="datetimerange" value-format="YYYY-MM-DD HH:mm:ss"
            start-placeholder="开始时间" end-placeholder="结束时间" style="width: 340px" />
          <el-button type="primary" @click="apply('login')">查询</el-button>
          <el-button @click="resetLogin">重置</el-button>
        </div>

        <div v-if="state.login.error" class="state-block">
          <el-alert :type="alertType(state.login.error)" :closable="false" show-icon :title="state.login.error.message" />
          <el-button v-if="state.login.error.kind !== 'forbidden'" size="small" @click="loadLogin">重新加载</el-button>
        </div>
        <PanelCard v-else flush>
          <div v-loading="state.login.loading">
            <el-table v-if="state.login.list.length" :data="state.login.list" size="small" style="width: 100%">
              <el-table-column label="登录时间" min-width="140">
                <template #default="{ row }"><span class="mono">{{ row.loginTime || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="userName" label="用户账号" min-width="110" />
              <el-table-column label="IP" min-width="112">
                <template #default="{ row }"><span class="mono">{{ row.ip || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="location" label="登录地点" min-width="120">
                <template #default="{ row }">{{ row.location || '—' }}</template>
              </el-table-column>
              <el-table-column prop="browserInfo" label="浏览器 / 系统" min-width="150">
                <template #default="{ row }">{{ row.browserInfo || '—' }}</template>
              </el-table-column>
              <el-table-column label="结果" width="86" align="center">
                <template #default="{ row }"><StatusTag :status="row.result" /></template>
              </el-table-column>
              <el-table-column prop="message" label="消息" min-width="150" show-overflow-tooltip>
                <template #default="{ row }">{{ row.message || '—' }}</template>
              </el-table-column>
            </el-table>
            <el-empty v-else-if="!state.login.loading" description="暂无数据" />
          </div>
          <div v-if="state.login.total !== null" class="panel-pager">
            <el-pagination v-model:current-page="state.login.page" v-model:page-size="state.login.size"
              :page-sizes="[10, 20, 50]" :total="state.login.total"
              layout="total, sizes, prev, pager, next" size="small"
              @current-change="loadLogin" @size-change="onSize('login')" />
          </div>
        </PanelCard>
      </el-tab-pane>

      <!-- ==================== 操作日志 ==================== -->
      <el-tab-pane label="操作日志" name="oper">
        <div class="filter-bar">
          <el-input v-model="operFilters.title" placeholder="操作模块" clearable style="width: 150px"
            :prefix-icon="Search" @keyup.enter="apply('oper')" />
          <el-input v-model="operFilters.operName" placeholder="操作人" clearable style="width: 130px"
            @keyup.enter="apply('oper')" />
          <el-select v-model="operFilters.businessType" style="width: 130px" @change="apply('oper')">
            <el-option label="全部类型" value="" />
            <el-option v-for="t in BUSINESS_TYPES" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
          <el-select v-model="operFilters.status" style="width: 120px" @change="apply('oper')">
            <el-option label="全部状态" value="" />
            <el-option label="正常" value="0" />
            <el-option label="异常" value="1" />
          </el-select>
          <el-date-picker v-model="operFilters.dateRange" type="datetimerange" value-format="YYYY-MM-DD HH:mm:ss"
            start-placeholder="开始时间" end-placeholder="结束时间" style="width: 340px" />
          <el-button type="primary" @click="apply('oper')">查询</el-button>
          <el-button @click="resetOper">重置</el-button>
        </div>

        <div v-if="state.oper.error" class="state-block">
          <el-alert :type="alertType(state.oper.error)" :closable="false" show-icon :title="state.oper.error.message" />
          <el-button v-if="state.oper.error.kind !== 'forbidden'" size="small" @click="loadOper">重新加载</el-button>
        </div>
        <PanelCard v-else flush>
          <div v-loading="state.oper.loading">
            <el-table v-if="state.oper.list.length" :data="state.oper.list" size="small" style="width: 100%">
              <el-table-column label="操作时间" min-width="140">
                <template #default="{ row }"><span class="mono">{{ row.operTime || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="title" label="操作模块" min-width="120" />
              <el-table-column prop="operator" label="操作人" min-width="100">
                <template #default="{ row }">{{ row.operator || '—' }}</template>
              </el-table-column>
              <el-table-column prop="businessTypeLabel" label="操作类型" width="100" />
              <el-table-column label="IP" min-width="112">
                <template #default="{ row }"><span class="mono">{{ row.ip || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="location" label="操作地点" min-width="120">
                <template #default="{ row }">{{ row.location || '—' }}</template>
              </el-table-column>
              <el-table-column label="状态" width="86" align="center">
                <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
              </el-table-column>
              <el-table-column label="耗时" width="90" align="right">
                <template #default="{ row }"><span class="mono">{{ msText(row.costTime) }}</span></template>
              </el-table-column>
              <el-table-column label="操作" width="80">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" @click="openOperDetail(row)">详情</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-else-if="!state.oper.loading" description="暂无数据" />
          </div>
          <div v-if="state.oper.total !== null" class="panel-pager">
            <el-pagination v-model:current-page="state.oper.page" v-model:page-size="state.oper.size"
              :page-sizes="[10, 20, 50]" :total="state.oper.total"
              layout="total, sizes, prev, pager, next" size="small"
              @current-change="loadOper" @size-change="onSize('oper')" />
          </div>
        </PanelCard>
      </el-tab-pane>

      <!-- ==================== 权限审计（只读快照） ==================== -->
      <el-tab-pane label="权限审计" name="audit">
        <div v-if="!isAdmin" class="state-block">
          <el-alert type="warning" :closable="false" show-icon title="当前账号没有访问该模块的权限。" />
        </div>
        <template v-else>
          <div v-if="state.audit.error" class="state-block">
            <el-alert :type="alertType(state.audit.error)" :closable="false" show-icon :title="state.audit.error.message" />
            <el-button v-if="state.audit.error.kind !== 'forbidden'" size="small" @click="loadAudit">重新加载</el-button>
          </div>
          <div v-else v-loading="state.audit.loading">
            <template v-if="state.audit.snapshot">
              <div class="grid cols-4">
                <div class="card stat"><div class="stat-label">用户总数</div><div class="stat-value">{{ numText(state.audit.snapshot.summary?.userCount) }}</div></div>
                <div class="card stat"><div class="stat-label">角色总数</div><div class="stat-value">{{ numText(state.audit.snapshot.summary?.roleCount) }}</div></div>
                <div class="card stat"><div class="stat-label">无有效角色用户</div><div class="stat-value">{{ numText(state.audit.snapshot.summary?.usersWithoutRole) }}</div></div>
                <div class="card stat"><div class="stat-label">越权告警数</div><div class="stat-value">{{ numText(state.audit.snapshot.summary?.violationCount) }}</div></div>
              </div>

              <PanelCard class="mt-3" title="用户权限分配" sub="只读 · 来自 /permission/audit" flush>
                <el-table v-if="state.audit.snapshot.userPermissions.length" :data="state.audit.snapshot.userPermissions" size="small" style="width: 100%">
                  <el-table-column prop="userName" label="用户账号" min-width="110" />
                  <el-table-column prop="nickName" label="昵称" min-width="100" />
                  <el-table-column prop="roleName" label="角色" min-width="130">
                    <template #default="{ row }">{{ row.roleName || '—' }}</template>
                  </el-table-column>
                  <el-table-column prop="roleKey" label="权限字符" min-width="120">
                    <template #default="{ row }"><span class="mono">{{ row.roleKey || '—' }}</span></template>
                  </el-table-column>
                  <el-table-column prop="dataScopeLabel" label="数据范围" min-width="130" />
                  <el-table-column label="角色有效" width="90" align="center">
                    <template #default="{ row }">{{ row.validRole ? '是' : '否' }}</template>
                  </el-table-column>
                  <el-table-column prop="risk" label="风险说明" min-width="200" show-overflow-tooltip />
                </el-table>
                <el-empty v-else description="暂无数据" />
              </PanelCard>

              <PanelCard class="mt-3" title="角色概况" sub="只读 · 角色与实际用户数" flush>
                <el-table v-if="state.audit.snapshot.roles.length" :data="state.audit.snapshot.roles" size="small" style="width: 100%">
                  <el-table-column prop="roleName" label="角色名称" min-width="140" />
                  <el-table-column prop="roleKey" label="权限字符" min-width="140">
                    <template #default="{ row }"><span class="mono">{{ row.roleKey || '—' }}</span></template>
                  </el-table-column>
                  <el-table-column prop="dataScopeLabel" label="数据范围" min-width="140" />
                  <el-table-column prop="userCount" label="用户数" width="90" align="right">
                    <template #default="{ row }"><span class="mono">{{ numText(row.userCount) }}</span></template>
                  </el-table-column>
                </el-table>
                <el-empty v-else description="暂无数据" />
              </PanelCard>

              <PanelCard class="mt-3" title="越权告警" sub="只读 · 来自智能体审计记录中的权限拒绝" flush>
                <el-table v-if="state.audit.snapshot.violations.length" :data="state.audit.snapshot.violations" size="small" style="width: 100%">
                  <el-table-column label="时间" min-width="140">
                    <template #default="{ row }"><span class="mono">{{ row.createTime || '—' }}</span></template>
                  </el-table-column>
                  <el-table-column prop="userName" label="用户账号" min-width="110">
                    <template #default="{ row }">{{ row.userName || row.userId || '—' }}</template>
                  </el-table-column>
                  <el-table-column prop="toolName" label="工具" min-width="120">
                    <template #default="{ row }">{{ row.toolName || '—' }}</template>
                  </el-table-column>
                  <el-table-column label="状态" width="110" align="center">
                    <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
                  </el-table-column>
                  <el-table-column prop="detail" label="详情" min-width="240" show-overflow-tooltip />
                </el-table>
                <el-empty v-else description="暂无越权告警" />
              </PanelCard>

              <PanelCard class="mt-3" title="风险提示">
                <ul v-if="state.audit.snapshot.risks.length" class="risk-list">
                  <li v-for="(risk, i) in state.audit.snapshot.risks" :key="i">{{ risk }}</li>
                </ul>
                <div v-else class="pad-tip">暂无风险提示。</div>
              </PanelCard>
            </template>
            <el-empty v-else-if="!state.audit.loading" description="暂无数据" />
          </div>
        </template>
      </el-tab-pane>

      <!-- ==================== Agent 调用日志 ==================== -->
      <el-tab-pane label="Agent 调用日志" name="agent">
        <div class="filter-bar">
          <el-input v-model="agentFilters.userName" placeholder="用户账号" clearable style="width: 150px"
            :prefix-icon="Search" @keyup.enter="apply('agent')" />
          <el-input v-model="agentFilters.intent" placeholder="意图" clearable style="width: 130px"
            @keyup.enter="apply('agent')" />
          <el-select v-model="agentFilters.status" style="width: 140px" @change="apply('agent')">
            <el-option label="全部状态" value="" />
            <el-option label="已回复" value="REPLY" />
            <el-option label="待确认" value="NEED_CONFIRM" />
            <el-option label="待补充参数" value="NEED_PARAMS" />
            <el-option label="失败" value="FAILED" />
          </el-select>
          <el-select v-model="agentFilters.side" style="width: 120px" @change="apply('agent')">
            <el-option label="全部端" value="" />
            <el-option label="农机端" value="ag" />
            <el-option label="管理端" value="ma" />
          </el-select>
          <el-date-picker v-model="agentFilters.dateRange" type="datetimerange" value-format="YYYY-MM-DD HH:mm:ss"
            start-placeholder="开始时间" end-placeholder="结束时间" style="width: 330px" />
          <el-button type="primary" @click="apply('agent')">查询</el-button>
          <el-button @click="resetAgent">重置</el-button>
        </div>

        <div v-if="state.agent.error" class="state-block">
          <el-alert :type="alertType(state.agent.error)" :closable="false" show-icon :title="state.agent.error.message" />
          <el-button v-if="state.agent.error.kind !== 'forbidden'" size="small" @click="loadAgent">重新加载</el-button>
        </div>
        <PanelCard v-else flush>
          <div v-loading="state.agent.loading">
            <el-table v-if="state.agent.list.length" :data="state.agent.list" size="small" style="width: 100%">
              <el-table-column label="时间" min-width="140">
                <template #default="{ row }"><span class="mono">{{ row.createTime || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="user" label="用户" min-width="100" />
              <el-table-column label="端" width="86" align="center">
                <template #default="{ row }">{{ sideText(row.side) }}</template>
              </el-table-column>
              <el-table-column prop="intent" label="意图" min-width="110">
                <template #default="{ row }">{{ row.intent || '—' }}</template>
              </el-table-column>
              <el-table-column prop="question" label="用户问题" min-width="200" show-overflow-tooltip />
              <el-table-column label="工具" min-width="120">
                <template #default="{ row }">{{ row.toolName || '—' }}</template>
              </el-table-column>
              <el-table-column label="状态" width="110" align="center">
                <template #default="{ row }"><StatusTag :status="row.statusLabel" /></template>
              </el-table-column>
              <el-table-column label="耗时" width="90" align="right">
                <template #default="{ row }"><span class="mono">{{ msText(row.costMs) }}</span></template>
              </el-table-column>
              <el-table-column label="回执号" min-width="120">
                <template #default="{ row }"><span class="mono">{{ row.receiptNo || '—' }}</span></template>
              </el-table-column>
              <el-table-column prop="reply" label="回复" min-width="200" show-overflow-tooltip>
                <template #default="{ row }">{{ row.reply || '—' }}</template>
              </el-table-column>
              <el-table-column prop="error" label="错误信息" min-width="180" show-overflow-tooltip>
                <template #default="{ row }">{{ row.error || '—' }}</template>
              </el-table-column>
            </el-table>
            <el-empty v-else-if="!state.agent.loading" description="暂无数据" />
          </div>
          <div v-if="state.agent.total !== null" class="panel-pager">
            <el-pagination v-model:current-page="state.agent.page" v-model:page-size="state.agent.size"
              :page-sizes="[10, 20, 50]" :total="state.agent.total"
              layout="total, sizes, prev, pager, next" size="small"
              @current-change="loadAgent" @size-change="onSize('agent')" />
          </div>
        </PanelCard>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="operDetailOpen" size="420px" title="操作日志详情">
      <template v-if="operDetail">
        <div class="detail-row"><span class="detail-label">操作模块</span><span>{{ operDetail.title || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">操作类型</span><span>{{ operDetail.businessTypeLabel || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">操作人</span><span>{{ operDetail.operator || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">操作时间</span><span class="mono">{{ operDetail.operTime || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">IP / 地点</span><span class="mono">{{ operDetail.ip || '—' }} · {{ operDetail.location || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">状态</span><StatusTag :status="operDetail.statusLabel" /></div>
        <div class="detail-row"><span class="detail-label">耗时</span><span class="mono">{{ msText(operDetail.costTime) }}</span></div>
        <div class="detail-row"><span class="detail-label">请求地址</span><span class="mono break">{{ operDetail.operUrl || '—' }}</span></div>
        <div class="detail-row"><span class="detail-label">错误信息</span><span class="break">{{ operDetail.errorMsg || '—' }}</span></div>
        <div class="hint-line mt-3">请求参数可能含敏感信息，本页不展示 operParam。</div>
      </template>
      <el-empty v-else description="暂无数据" />
    </el-drawer>

    <el-dialog v-model="permDialog.visible"
      :title="`${permDialog.readonly ? '查看' : '配置'}菜单权限 · ${permDialog.roleName}`" width="640px"
      append-to-body destroy-on-close>
      <el-alert type="info" :closable="false" show-icon :title="permAlertText" />
      <div v-if="permDialog.loading" v-loading="true" class="perm-loading" />
      <el-tree
        v-else
        ref="permTreeRef"
        :data="permDialog.menus"
        node-key="id"
        show-checkbox
        default-expand-all
        :props="treeProps"
        class="perm-tree mt-2"
      />
      <template #footer>
        <el-button @click="permDialog.visible = false">{{ permDialog.readonly ? '关闭' : '取消' }}</el-button>
        <el-button v-if="showSave" type="primary" :loading="permDialog.saving" @click="savePerm">保存</el-button>
      </template>
    </el-dialog>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import { isAdminUser } from '@/stores/permission'
import {
  listSysUsers, listSysRoles, listLoginLogs, listOperationLogs,
  getPermissionAuditSnapshot, listAgentAuditLogs,
  getSysUserDetail, listSysUserDeptTree, classifyApiError,
  getSysRoleDetail, listRoleAllocatedUsers
} from '@/services/api'
import { roleMenuTreeselect } from '@/api/system/menu'
import { getRole, updateRole } from '@/api/system/role'
import { updateUser } from '@/api/system/user'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import PanelCard from '@/components/PanelCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import BusinessDictPanel from '@/views/system/BusinessDictPanel.vue'
import SystemDictPanel from '@/views/system/SystemDictPanel.vue'
import SystemConfigPanel from '@/views/system/SystemConfigPanel.vue'
import DeptPanel from '@/views/system/DeptPanel.vue'
import PostPanel from '@/views/system/PostPanel.vue'
import NoticePanel from '@/views/system/NoticePanel.vue'
import ProfilePanel from '@/views/system/ProfilePanel.vue'
import OnlineUsersPanel from '@/views/system/OnlineUsersPanel.vue'
import ServerMonitorPanel from '@/views/system/ServerMonitorPanel.vue'

const BUSINESS_TYPES = [
  { value: 0, label: '其他' },
  { value: 1, label: '新增' },
  { value: 2, label: '修改' },
  { value: 3, label: '删除' },
  { value: 4, label: '授权' },
  { value: 5, label: '导出' },
  { value: 6, label: '导入' },
  { value: 7, label: '强退' },
  { value: 8, label: '生成代码' },
  { value: 9, label: '清空数据' }
]

const tab = ref('users')
const isAdmin = computed(() => isAdminUser())

const listState = () => ({ loading: false, error: null, list: [], total: null, page: 1, size: 10 })
const state = reactive({
  users: listState(),
  roles: listState(),
  login: listState(),
  oper: listState(),
  agent: listState(),
  audit: { loading: false, error: null, snapshot: null }
})

const userFilters = reactive({ userName: '', phonenumber: '', status: '', deptId: '' })

/* ---------------- 用户部门筛选树与详情（S14.11F，只读） ---------------- */
const userDeptTree = ref([])
const userDeptLoading = ref(false)
const userDeptError = ref('')

function emptyUserDetail() {
  return {
    userId: '', userName: '', nickName: '', phone: '', email: '', sex: '', sexLabel: '',
    status: '', statusLabel: '', deptId: '', deptName: '', createTime: '', loginIp: '', remark: '',
    roles: [], posts: []
  }
}
const userDetail = reactive({
  visible: false, loading: false, error: null, userId: '', data: emptyUserDetail()
})

async function loadUserDeptTree() {
  if (userDeptTree.value.length) return
  userDeptLoading.value = true
  userDeptError.value = ''
  try {
    userDeptTree.value = await listSysUserDeptTree()
  } catch (err) {
    // 部门树失败不阻断用户列表，但必须显式提示，避免用户误以为没有部门数据
    userDeptTree.value = []
    userDeptError.value = classifyApiError(err, '部门树加载失败').message
  } finally {
    userDeptLoading.value = false
  }
}

async function loadUserDetail(userId) {
  userDetail.loading = true
  userDetail.error = null
  try {
    userDetail.data = await getSysUserDetail(userId)
  } catch (err) {
    userDetail.data = emptyUserDetail()
    userDetail.error = toError(err)
  } finally {
    userDetail.loading = false
  }
}

function openUserDetail(row) {
  userDetail.visible = true
  userDetail.userId = row.id
  userDetail.data = emptyUserDetail()
  userDetail.error = null
  loadUserDetail(row.id)
}
/* ---------------- 编辑用户（PUT /system/user） ---------------- */
const userEditFormRef = ref(null)
const roleOptions = ref([])
const roleOptionsLoading = ref(false)

const userEditRules = {
  nickName: [
    { required: true, message: '昵称不能为空', trigger: 'blur' },
    { max: 30, message: '昵称不能超过 30 个字符', trigger: 'blur' }
  ],
  phonenumber: [{ max: 11, message: '手机号不能超过 11 位', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  // 后端 updateUser 会先删后建角色关联，空数组会把用户角色清空，因此必填
  roleIds: [{ type: 'array', required: true, message: '至少选择一个角色', trigger: 'change' }]
}

function emptyUserEditForm() {
  return {
    userId: '', userName: '', nickName: '', phonenumber: '', email: '',
    sex: '2', status: '0', deptId: '', roleIds: [], postIds: []
  }
}

const userEdit = reactive({
  visible: false, loading: false, saving: false, error: null, form: emptyUserEditForm()
})

async function loadRoleOptions() {
  if (roleOptions.value.length) return
  roleOptionsLoading.value = true
  try {
    const { list } = await listSysRoles({ pageNum: 1, pageSize: 100 })
    roleOptions.value = Array.isArray(list) ? list : []
  } catch (err) {
    roleOptions.value = []
  } finally {
    roleOptionsLoading.value = false
  }
}

async function openUserEdit(row) {
  userEdit.visible = true
  userEdit.error = null
  userEdit.loading = true
  userEdit.form = emptyUserEditForm()
  userEdit.form.userId = row.id
  await loadRoleOptions()
  try {
    const detail = await getSysUserDetail(row.id)
    userEdit.form = {
      userId: detail.userId || String(row.id),
      userName: detail.userName,
      nickName: detail.nickName,
      phonenumber: detail.phone,
      email: detail.email,
      sex: detail.sex || '2',
      status: detail.status || '0',
      // deptTree 的 id 是数字，详情里的 deptId 是字符串，类型不统一会导致部门回显空白
      deptId: detail.deptId && Number.isFinite(Number(detail.deptId)) ? Number(detail.deptId) : '',
      roleIds: Array.isArray(detail.roleIds) ? detail.roleIds : [],
      postIds: Array.isArray(detail.postIds) ? detail.postIds : []
    }
  } catch (err) {
    userEdit.error = toError(err)
  } finally {
    userEdit.loading = false
  }
}

async function submitUserEdit() {
  if (!userEditFormRef.value) return
  try {
    await userEditFormRef.value.validate()
  } catch (invalid) {
    return
  }
  userEdit.saving = true
  userEdit.error = null
  try {
    await updateUser({
      userId: userEdit.form.userId,
      userName: userEdit.form.userName,
      nickName: userEdit.form.nickName,
      phonenumber: userEdit.form.phonenumber,
      email: userEdit.form.email,
      sex: userEdit.form.sex,
      status: userEdit.form.status,
      deptId: userEdit.form.deptId || null,
      roleIds: userEdit.form.roleIds,
      postIds: userEdit.form.postIds
    })
    ElMessage.success('用户信息已保存')
    userEdit.visible = false
    await loadUsers()
  } catch (err) {
    userEdit.error = toError(err)
  } finally {
    userEdit.saving = false
  }
}

const roleFilters = reactive({ roleName: '', roleKey: '', status: '' })
const loginFilters = reactive({ userName: '', ipaddr: '', status: '', dateRange: [] })
const operFilters = reactive({ title: '', operName: '', businessType: '', status: '', dateRange: [] })
const agentFilters = reactive({ userName: '', intent: '', status: '', side: '', dateRange: [] })

const operDetailOpen = ref(false)
const operDetail = ref(null)

/* ---------------- 角色详情与已分配用户（S14.11G，只读） ---------------- */
function emptyRoleDetail() {
  return {
    id: '', roleName: '', roleKey: '', roleSort: null, status: '', statusLabel: '',
    dataScope: '', dataScopeLabel: '', remark: '', createTime: ''
  }
}
const roleDetail = reactive({
  visible: false, loading: false, error: null, id: '',
  data: emptyRoleDetail(),
  users: { loading: false, error: null, list: [], total: null, page: 1, size: 10 }
})

async function loadRoleDetail(id) {
  roleDetail.loading = true
  roleDetail.error = null
  try {
    roleDetail.data = await getSysRoleDetail(id)
  } catch (err) {
    roleDetail.data = emptyRoleDetail()
    roleDetail.error = toError(err)
  } finally {
    roleDetail.loading = false
  }
}

async function loadRoleUsers() {
  if (!roleDetail.id) return
  roleDetail.users.loading = true
  roleDetail.users.error = null
  try {
    const { list, total } = await listRoleAllocatedUsers({
      roleId: roleDetail.id,
      pageNum: roleDetail.users.page,
      pageSize: roleDetail.users.size
    })
    roleDetail.users.list = Array.isArray(list) ? list : []
    roleDetail.users.total = total
  } catch (err) {
    roleDetail.users.list = []
    roleDetail.users.total = null
    roleDetail.users.error = toError(err)
  } finally {
    roleDetail.users.loading = false
  }
}

function onRoleUserSize() {
  roleDetail.users.page = 1
  loadRoleUsers()
}

function openRoleDetail(row) {
  roleDetail.visible = true
  roleDetail.id = row.id
  roleDetail.data = emptyRoleDetail()
  roleDetail.error = null
  Object.assign(roleDetail.users, { loading: false, error: null, list: [], total: null, page: 1 })
  loadRoleDetail(row.id)
  loadRoleUsers()
}

/* ---------------- 通用工具 ---------------- */
function toError(err) {
  if (err?.status === 403 || err?.code === 403) {
    return { kind: 'forbidden', message: '当前账号没有访问该模块的权限。' }
  }
  if (err?.raw || /连接异常/.test(err?.message || '')) {
    return { kind: 'network', message: '网络或服务异常，加载失败，请稍后重试。' }
  }
  return { kind: 'error', message: err?.payload?.msg || err?.message || '加载失败，请稍后重试。' }
}
function alertType(error) {
  if (error.kind === 'forbidden') return 'warning'
  if (error.kind === 'network') return 'error'
  return 'error'
}
function numText(value) {
  return value === null || value === undefined || value === '' ? '—' : String(value)
}
function msText(value) {
  return value === null || value === undefined || value === '' ? '—' : `${value} ms`
}
function sideText(side) {
  return { ag: '农机端', ma: '管理端' }[side] || side || '—'
}

/** 筛选条件统一转查询参：只带后端契约字段，日期区间转为 beginTime/endTime。 */
function queryOf(filters, st) {
  const { dateRange, ...rest } = filters
  const query = { ...rest, pageNum: st.page, pageSize: st.size }
  if (Array.isArray(dateRange) && dateRange.length === 2) {
    query.beginTime = dateRange[0]
    query.endTime = dateRange[1]
  }
  return query
}

async function runList(key, fetcher) {
  const st = state[key]
  if (!isAdminUser()) {
    st.list = []
    st.total = null
    st.error = { kind: 'forbidden', message: '当前账号没有访问该模块的权限。' }
    return
  }
  st.loading = true
  st.error = null
  try {
    const { list, total } = await fetcher()
    st.list = Array.isArray(list) ? list : []
    st.total = total
  } catch (err) {
    st.list = []
    st.total = null
    st.error = toError(err)
  } finally {
    st.loading = false
  }
}

/* ---------------- 列表加载 ---------------- */
function loadUsers() { return runList('users', () => listSysUsers(queryOf(userFilters, state.users))) }
function loadRoles() { return runList('roles', () => listSysRoles(queryOf(roleFilters, state.roles))) }
function loadLogin() { return runList('login', () => listLoginLogs(queryOf(loginFilters, state.login))) }
function loadOper() { return runList('oper', () => listOperationLogs(queryOf(operFilters, state.oper))) }
function loadAgent() { return runList('agent', () => listAgentAuditLogs(queryOf(agentFilters, state.agent))) }

async function loadAudit() {
  const st = state.audit
  st.loading = true
  st.error = null
  st.snapshot = null
  // 管理员门禁：登录信息未加载或非管理员时不发送请求（isAdminUser 未加载时为 false）。
  if (!isAdminUser()) {
    st.error = { kind: 'forbidden', message: '当前账号没有访问该模块的权限。' }
    st.loading = false
    return
  }
  try {
    st.snapshot = await getPermissionAuditSnapshot()
  } catch (err) {
    st.error = toError(err)
  } finally {
    st.loading = false
  }
}

/* ---------------- 角色菜单权限配置（可编辑） ---------------- */
const permTreeRef = ref(null)
const treeProps = { label: 'label', children: 'children' }
const permDialog = reactive({
  visible: false,
  readonly: false,
  loading: false,
  saving: false,
  roleId: null,
  roleName: '',
  role: null,
  menus: []
})

// 超级管理员（role_id=1 / roleKey=admin）判定：其权限由后端写死为全量，不依赖角色菜单关联表
function isSuperAdminRole(role) {
  return String(role?.roleId ?? role?.id) === '1' || role?.roleKey === 'admin'
}

// 递归收集树中所有节点 id（用于超级管理员全选）
function collectIds(nodes, acc = []) {
  (nodes || []).forEach((n) => {
    acc.push(n.id)
    if (n.children) collectIds(n.children, acc)
  })
  return acc
}

// 复制树并把每个节点置为禁用（只读展示 / 超管不可取消）
function cloneDisabledTree(nodes) {
  return (nodes || []).map((n) => ({
    ...n,
    disabled: true,
    children: n.children ? cloneDisabledTree(n.children) : n.children
  }))
}

// 弹窗提示文案
const permAlertText = computed(() => {
  const superAdmin = isSuperAdminRole(permDialog.role)
  if (permDialog.readonly) {
    return superAdmin
      ? '超级管理员默认拥有全部菜单与按钮权限，此处仅作只读展示。'
      : '该角色已授权的菜单与按钮如下，仅作只读展示。'
  }
  return superAdmin
    ? '超级管理员默认拥有全部权限且不可取消，无需单独配置。'
    : '勾选菜单与按钮，父菜单随子项自动联动；保存后该角色立即生效。'
})

// 仅普通角色在可编辑模式下才显示保存按钮
const showSave = computed(() => !permDialog.readonly && !isSuperAdminRole(permDialog.role))

async function openRoleDialog(row, readonly) {
  if (!row) return
  const roleId = row.id
  permDialog.visible = true
  permDialog.readonly = !!readonly
  permDialog.loading = true
  permDialog.saving = false
  permDialog.roleId = roleId
  permDialog.roleName = row.roleName || ''
  permDialog.role = null
  permDialog.menus = []
  try {
    const [roleRes, treeRes] = await Promise.all([
      getRole(roleId),
      roleMenuTreeselect(roleId)
    ])
    const role = roleRes.data
    permDialog.role = role
    permDialog.roleName = role.roleName
    const rawMenus = Array.isArray(treeRes.menus) ? treeRes.menus : []
    const superAdmin = isSuperAdminRole(role)
    // 只读模式或超级管理员：节点禁用；普通角色配置时可编辑
    permDialog.menus = (readonly || superAdmin) ? cloneDisabledTree(rawMenus) : rawMenus
    // 超级管理员全选；普通角色按后端返回的已选回显
    const checked = superAdmin
      ? collectIds(rawMenus)
      : (Array.isArray(treeRes.checkedKeys) ? treeRes.checkedKeys : [])
    // 先关闭 loading 让 el-tree 真正挂载，再回显勾选；
    // 否则 loading 期间树未渲染、ref 为空，setCheckedKeys 会被静默跳过
    permDialog.loading = false
    await nextTick()
    await nextTick()
    permTreeRef.value?.setCheckedKeys(checked)
  } catch (err) {
    ElMessage.error(err?.msg || err?.message || '加载角色信息失败')
    permDialog.visible = false
  } finally {
    permDialog.loading = false
  }
}

async function savePerm() {
  const tree = permTreeRef.value
  if (!tree || !permDialog.role) return
  const checked = tree.getCheckedKeys()
  const halfChecked = tree.getHalfCheckedKeys()
  const menuIds = [...checked, ...halfChecked]
  permDialog.saving = true
  try {
    await updateRole({ ...permDialog.role, menuIds })
    ElMessage.success('权限已保存并立即生效')
    permDialog.visible = false
    loadRoles()
  } catch (err) {
    ElMessage.error(err?.msg || err?.message || '保存失败，请稍后重试')
  } finally {
    permDialog.saving = false
  }
}

/* ---------------- 按需加载 ---------------- */
const dictPanelRef = ref(null)
const sysDictPanelRef = ref(null)
const configPanelRef = ref(null)
const deptPanelRef = ref(null)
const postPanelRef = ref(null)
const noticePanelRef = ref(null)
const profilePanelRef = ref(null)
const onlinePanelRef = ref(null)
const serverPanelRef = ref(null)
const loaders = {
  users: loadUsers,
  roles: loadRoles,
  login: loadLogin,
  oper: loadOper,
  audit: loadAudit,
  agent: loadAgent,
  // 部门、岗位、公告、个人中心、系统字典、业务字典与参数配置由子面板自身在挂载时加载，这里保持占位，避免 ensure 调用空函数报错。
  dept: () => {},
  post: () => {},
  notice: () => {},
  profile: () => {},
  sysdict: () => {},
  dict: () => {},
  config: () => {},
  online: () => {},
  // S14.50B：服务器监控由 ServerMonitorPanel 自身在挂载时加载，这里保持占位
  server: () => {}
}
const loaded = reactive({ users: false, roles: false, login: false, oper: false, audit: false, agent: false, dept: false, post: false, notice: false, profile: false, sysdict: false, dict: false, config: false, online: false, server: false })

function ensure(key) {
  if (!isAdminUser() || loaded[key]) return
  loaded[key] = true
  if (key === 'users') loadUserDeptTree()
  loaders[key]()
}
watch(tab, (value) => ensure(value))
onMounted(() => ensure('users'))

/* ---------------- 查询 / 分页 / 重置 ---------------- */
function apply(key) {
  state[key].page = 1
  loaders[key]()
}
function onSize(key) {
  state[key].page = 1
  loaders[key]()
}
function resetUsers() {
  Object.assign(userFilters, { userName: '', phonenumber: '', status: '', deptId: '' })
  apply('users')
}
function resetRoles() {
  Object.assign(roleFilters, { roleName: '', roleKey: '', status: '' })
  apply('roles')
}
function resetLogin() {
  Object.assign(loginFilters, { userName: '', ipaddr: '', status: '', dateRange: [] })
  apply('login')
}
function resetOper() {
  Object.assign(operFilters, { title: '', operName: '', businessType: '', status: '', dateRange: [] })
  apply('oper')
}
function resetAgent() {
  Object.assign(agentFilters, { userName: '', intent: '', status: '', side: '', dateRange: [] })
  apply('agent')
}

/* ---------------- 顶部刷新 ---------------- */
const currentLoading = computed(() => {
  if (tab.value === 'audit') return state.audit.loading
  return state[tab.value]?.loading || false
})
function reloadCurrent() {
  if (!isAdminUser()) return
  if (tab.value === 'dept') {
    deptPanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'post') {
    postPanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'notice') {
    noticePanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'profile') {
    profilePanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'sysdict') {
    sysDictPanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'dict') {
    dictPanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'config') {
    configPanelRef.value?.reloadAll?.()
    return
  }
  if (tab.value === 'server') {
    serverPanelRef.value?.reloadAll?.()
    return
  }
  loaders[tab.value]()
}

/* ---------------- 操作日志详情 ---------------- */
function openOperDetail(row) {
  operDetail.value = row
  operDetailOpen.value = true
}
</script>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-bottom: 10px; }
.filter-hint { font-size: 11.5px; color: var(--text-3); }
.grow { flex: 1; }
.state-block { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; margin: 8px 0; }
.pad-tip { padding: 14px 16px; font-size: 12.5px; color: var(--text-2); }
.drawer-tip { margin: 12px 0 0; font-size: 11.5px; line-height: 1.7; color: var(--text-3); }
.drawer-sub-title { margin: 16px 0 8px; font-size: 13px; font-weight: 600; }
.tag-key { opacity: .65; }
.mr-1 { margin-right: 6px; margin-bottom: 4px; }
.perm-loading { min-height: 220px; }
.perm-tree { max-height: 46vh; overflow: auto; padding: 4px 4px 8px; }
.panel-pager { padding: 6px 14px 10px; display: flex; justify-content: flex-end; }
.stat { padding: 12px 14px; }
.stat-label { font-size: 11.5px; color: var(--text-2); }
.stat-value { font-size: 22px; font-weight: 700; margin-top: 4px; }
.risk-list { margin: 0; padding-left: 18px; font-size: 12.5px; line-height: 1.8; color: var(--text-2); }
.detail-row { display: flex; gap: 10px; padding: 8px 0; border-bottom: 1px dashed var(--border); font-size: 12.5px; }
.detail-label { flex: none; width: 88px; color: var(--text-2); }
.break { word-break: break-all; }
.mono { font-variant-numeric: tabular-nums; }
</style>
