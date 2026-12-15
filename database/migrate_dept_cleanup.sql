-- 部门数据清理：删除 RuoYi 演示组织，仅保留农业公司 + 片区；公司更名「田野行」
-- 适用数据库：PostgreSQL（AgriNav）
-- 说明：
--   1) 演示部门 100~109（若依科技/深圳总公司/长沙分公司及其下级）下无任何用户，
--      但「普通角色(common)」的自定义数据范围引用了 100/101/105，需先解除引用再删除；
--   2) 公司部门 dept_id=200 的显示名称由「田界智航农业公司」改为「田野行」。

BEGIN;
DELETE FROM sys_role_dept WHERE dept_id BETWEEN 100 AND 109;
DELETE FROM sys_dept WHERE dept_id BETWEEN 100 AND 109;
UPDATE sys_dept SET dept_name = '田野行' WHERE dept_id = 200;
COMMIT;
