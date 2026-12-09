-- ============================================================================
-- 权限补录：代码 @PreAuthorize 使用、但 sys_menu 中缺失的权限标识
--
-- 背景：控制器里用了 field:* / home:* / landplot:* / app:* / system:changelog:*
--       等 37 个权限标识，但 sys_menu 里没有对应记录。
--       后果：除超级管理员（*:*:*）外，任何角色都无法被授予这些权限，
--       角色管理界面里也看不到、配不了 —— 功能实际处于"只有 admin 能用"的状态。
--
-- 本脚本只补"权限项"，不修改任何角色的现有权限，因此不会改变当前访问效果。
-- 需要给某个角色授权时，在【系统管理 → 角色管理】里勾选即可，或按文件末尾示例插入
-- sys_role_menu。
--
-- 幂等：按 perms 判断是否已存在，可重复执行。
-- ============================================================================

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query,
                      route_name, is_frame, is_cache, menu_type, visible, status, perms,
                      icon, create_by, create_time, remark)
SELECT v.id, v.name, v.parent, v.ord, '', NULL, '', '', 1, 0, 'F', '0', '0', v.perm,
       '#', 'system', now(), '权限补录（原代码使用但菜单表缺失）'
FROM (VALUES
    (5001::bigint, '地块删除', 2002::bigint, 1, 'field:square:delete'),
    (5002::bigint, '地块新增', 2002::bigint, 2, 'field:square:save'),
    (5003::bigint, '地块修改', 2002::bigint, 3, 'field:square:update'),
    (5004::bigint, '地块注销', 2002::bigint, 4, 'field:square:signout'),
    (5005::bigint, '作物新增', 2002::bigint, 5, 'field:crop:add'),
    (5006::bigint, '作物审核', 2002::bigint, 6, 'field:crop:check'),
    (5007::bigint, '作物删除', 2002::bigint, 7, 'field:crop:delete'),
    (5008::bigint, '作物修改', 2002::bigint, 8, 'field:crop:update'),
    (5009::bigint, '地址解析校验', 2002::bigint, 9, 'field:address:check'),
    (5010::bigint, '作业记录新增', 2003::bigint, 10, 'field:work:add'),
    (5011::bigint, '作业记录审核', 2003::bigint, 11, 'field:work:check'),
    (5012::bigint, '作业记录删除', 2003::bigint, 12, 'field:work:delete'),
    (5013::bigint, '作业记录修改', 2003::bigint, 13, 'field:work:update'),
    (5014::bigint, '农活注销', 2003::bigint, 14, 'home:farmWork:signout'),
    (5015::bigint, '农机新增', 2001::bigint, 15, 'home:agriculturalMachinery:add'),
    (5016::bigint, '农机删除', 2001::bigint, 16, 'home:agriculturalMachinery:remove'),
    (5017::bigint, '农机注销', 2001::bigint, 17, 'home:agriculturalMachinery:signout'),
    (5018::bigint, '农机修改', 2001::bigint, 18, 'home:agriculturalMachinery:update'),
    (5019::bigint, '农机类型新增', 2001::bigint, 19, 'home:agriculturalMachineryType:add'),
    (5020::bigint, '农机类型删除', 2001::bigint, 20, 'home:agriculturalMachineryType:delete'),
    (5021::bigint, '农机类型查询', 2001::bigint, 21, 'home:agriculturalMachineryType:list'),
    (5022::bigint, '农机类型修改', 2001::bigint, 22, 'home:agriculturalMachineryType:update'),
    (5023::bigint, '地块排除新增', 2002::bigint, 23, 'landplot:exclude:add'),
    (5024::bigint, '地块排除批量', 2002::bigint, 24, 'landplot:exclude:batch'),
    (5025::bigint, '地块排除查询', 2002::bigint, 25, 'landplot:exclude:search'),
    (5026::bigint, '端权限新增', 1::bigint, 26, 'app:permission:add'),
    (5027::bigint, '端权限校验', 1::bigint, 27, 'app:permission:check'),
    (5028::bigint, '端权限删除', 1::bigint, 28, 'app:permission:delete'),
    (5029::bigint, '端权限详情', 1::bigint, 29, 'app:permission:get'),
    (5030::bigint, '端权限列表', 1::bigint, 30, 'app:permission:list'),
    (5031::bigint, '端权限修改', 1::bigint, 31, 'app:permission:update'),
    (5032::bigint, '变更日志新增', 1::bigint, 32, 'system:changelog:add'),
    (5033::bigint, '变更日志修改', 1::bigint, 33, 'system:changelog:edit'),
    (5034::bigint, '变更日志列表', 1::bigint, 34, 'system:changelog:list'),
    (5035::bigint, '变更日志查询', 1::bigint, 35, 'system:changelog:query'),
    (5036::bigint, '变更日志删除', 1::bigint, 36, 'system:changelog:remove'),
    (5037::bigint, '数据大屏展示', 1::bigint, 37, 'system:screen:display')
) AS v(id, name, parent, ord, perm)
WHERE NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.perms = v.perm);

-- 校验：下面应返回 0 行
-- SELECT v.perm FROM (VALUES ('field:square:delete'), ('home:farmWork:signout')) AS v(perm)
-- WHERE NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.perms = v.perm);

-- ---------------------------------------------------------------------------
-- 可选：给业务角色授权（默认注释掉，按需启用）
--
-- company_admin 与 team_leader 是 Web 端的管理角色，若希望他们能维护地块/农机/农活：
-- INSERT INTO sys_role_menu (role_id, menu_id)
-- SELECT r.role_id, m.menu_id
-- FROM sys_role r, sys_menu m
-- WHERE r.role_key IN ('company_admin', 'team_leader')
--   AND m.perms IN ('field:square:save', 'field:square:update', 'field:crop:add',
--                   'field:crop:update', 'home:agriculturalMachinery:add',
--                   'home:agriculturalMachinery:update', 'landplot:exclude:add')
--   AND NOT EXISTS (SELECT 1 FROM sys_role_menu x WHERE x.role_id = r.role_id AND x.menu_id = m.menu_id);
-- ---------------------------------------------------------------------------