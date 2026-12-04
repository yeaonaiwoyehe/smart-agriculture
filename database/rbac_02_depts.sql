-- ============================================================
-- RBAC 片区部门初始化（为“数据范围”提供部门骨架）
-- 可重复执行：先按固定 dept_id 删除再插入；用户部门关联保持不变
-- 结构：田界智航农业公司(200) 下挂 3 个片区(201~203)
-- ============================================================

-- 清理旧数据（固定 ID，重复执行后用户仍指向这些部门）
DELETE FROM sys_dept WHERE dept_id IN (200, 201, 202, 203);

-- 公司根部门
INSERT INTO sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email,
    status, del_flag, create_by, create_time)
VALUES (200, 0, '0', '田界智航农业公司', 10, NULL, NULL, NULL, '0', '0', 'admin', NOW());

-- 三个片区
INSERT INTO sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email,
    status, del_flag, create_by, create_time)
VALUES
 (201, 200, '0,200', '城东片区', 1, NULL, NULL, NULL, '0', '0', 'admin', NOW()),
 (202, 200, '0,200', '城西片区', 2, NULL, NULL, NULL, '0', '0', 'admin', NOW()),
 (203, 200, '0,200', '城南片区', 3, NULL, NULL, NULL, '0', '0', 'admin', NOW());

-- 7 个机手归入片区（user_id 100~106）
UPDATE sys_user SET dept_id = 201 WHERE user_id IN (100, 101, 102);
UPDATE sys_user SET dept_id = 202 WHERE user_id IN (103, 104);
UPDATE sys_user SET dept_id = 203 WHERE user_id IN (105, 106);
