-- ============================================================
-- RBAC 角色验证测试账号（分别绑定角色 3/4/5）
-- 可重复执行：先清关联与用户，再插入
-- 密码复用现有账号的 BCrypt 值；登录走手机号免验证码方式
-- ============================================================

-- 清理
DELETE FROM sys_user_role WHERE user_id IN (200, 201, 202);
DELETE FROM sys_user WHERE user_id IN (200, 201, 202);

-- 插入测试用户
INSERT INTO sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber,
    sex, avatar, password, status, del_flag, create_by, create_time, remark) VALUES
 (200, 200, '13900000100', '测试-公司管理员', '00', '', '13900000100', '0', '',
  '$2a$10$AHVCN5A7195T7k/Gtqj2zudMEX7vHsN6eA445Lerlou8DXrh8x45u', '0', '0', 'admin', NOW(), '公司管理员角色验证'),
 (201, 201, '13900000101', '测试-片区队长', '00', '', '13900000101', '0', '',
  '$2a$10$AHVCN5A7195T7k/Gtqj2zudMEX7vHsN6eA445Lerlou8DXrh8x45u', '0', '0', 'admin', NOW(), '片区生产队长角色验证'),
 (202, 200, '13900000102', '测试-财务', '00', '', '13900000102', '0', '',
  '$2a$10$AHVCN5A7195T7k/Gtqj2zudMEX7vHsN6eA445Lerlou8DXrh8x45u', '0', '0', 'admin', NOW(), '财务人员角色验证');

-- 绑定角色
INSERT INTO sys_user_role (user_id, role_id) VALUES
 (200, 3),
 (201, 4),
 (202, 5);
