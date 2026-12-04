-- ============================================================
-- RBAC 业务角色初始化（对应文档“3 角色与权限”的 4 个业务角色）
-- 可重复执行：先按固定 role_id 删除再插入
-- data_scope 口径：1=全部数据 2=自定义 3=本部门 4=本部门及以下 5=仅本人
-- 注意：农机手固定 role_id=105，与现有 7 个机手账号的授权对应，修复悬空绑定
-- ============================================================

-- 清理旧数据（这些角色当前无角色菜单关联，可直接删除）
DELETE FROM sys_role WHERE role_id IN (3, 4, 5, 105);

INSERT INTO sys_role (role_id, role_name, role_key, role_sort, data_scope,
    menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark)
VALUES
 (3,   '公司管理员',   'company_admin', 3, '1', 1, 1, '0', '0', 'admin', NOW(),
  '全局配置、地块与单价规则维护、复核终审、全量报表'),
 (4,   '片区生产队长', 'team_leader',   4, '3', 1, 1, '0', '0', 'admin', NOW(),
  '本片区派单调度、进度跟踪、异常初核、本片区数据查看'),
 (5,   '财务人员',     'finance',       5, '1', 1, 1, '0', '0', 'admin', NOW(),
  '结算单生成与导出、对账、付款流程对接'),
 (105, '农机手',       'operator',      6, '5', 1, 1, '0', '0', 'admin', NOW(),
  '接收任务、开始与结束作业、查看本人作业与结算、发起复核');
