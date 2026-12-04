-- ============================================================
-- RBAC 按钮级权限注册与授权（menu_type='F'）
-- 可重复执行：先清关联与按钮，再插入，再按角色授权
-- 按钮 menu_id 2100~2113，挂在对应业务页面下
-- ============================================================

-- 1. 清理旧数据（先清角色关联，再清按钮）
DELETE FROM sys_role_menu WHERE menu_id BETWEEN 2100 AND 2113;
DELETE FROM sys_menu WHERE menu_id BETWEEN 2100 AND 2113;

-- 2. 注册按钮（轨迹类挂 2005 轨迹列表）
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time) VALUES
 (2100, '原始轨迹查询', 2005, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:original:search',   '#', 'admin', NOW()),
 (2101, '原始轨迹删除', 2005, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:original:delete',   '#', 'admin', NOW()),
 (2102, '有效轨迹列表', 2005, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:list',    '#', 'admin', NOW()),
 (2103, '有效轨迹查询', 2005, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:search',  '#', 'admin', NOW()),
 (2104, '有效轨迹生成', 2005, 5, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:generate','#', 'admin', NOW()),
 (2105, '作业签退',     2005, 6, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:signout', '#', 'admin', NOW()),
-- 结算类挂 2014 结算管理
 (2106, '结算生成', 2014, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:settlement:generate', '#', 'admin', NOW()),
 (2107, '结算编辑', 2014, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:settlement:edit',     '#', 'admin', NOW()),
 (2108, '结算导出', 2014, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:settlement:export',   '#', 'admin', NOW()),
-- 复核类挂 2013 复核管理
 (2109, '复核审核', 2013, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:reviewRequest:review', '#', 'admin', NOW()),
-- 单价类挂 2012 单价规则
 (2110, '单价新增', 2012, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:pricingRule:add',    '#', 'admin', NOW()),
 (2111, '单价编辑', 2012, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:pricingRule:edit',   '#', 'admin', NOW()),
 (2112, '单价删除', 2012, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:pricingRule:remove', '#', 'admin', NOW()),
-- 报表类挂 2010 数据仪表盘
 (2113, '报表查询', 2010, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:report:list', '#', 'admin', NOW());

-- 3. 公司管理员(3)：补全部新按钮
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 3, menu_id FROM sys_menu WHERE menu_id BETWEEN 2100 AND 2113;

-- 4. 片区生产队长(4)：轨迹作业相关 + 复核审核（异常初核）
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
 (4, 2100), (4, 2102), (4, 2103), (4, 2104), (4, 2105), (4, 2109);

-- 5. 财务人员(5)：结算操作 + 报表 + 复核
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
 (5, 2106), (5, 2107), (5, 2108), (5, 2113), (5, 2109);

-- 6. 农机手(105)：本人作业相关（查询、开始/结束作业），不含删除/结算写/单价
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
 (105, 2100), (105, 2102), (105, 2103), (105, 2104), (105, 2105);
