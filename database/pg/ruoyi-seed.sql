--
-- PostgreSQL database dump
--

-- Dumped from database version 17.5 (Debian 17.5-1.pgdg110+1)
-- Dumped by pg_dump version 17.5

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Data for Name: sys_config; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES (1, '主框架页-默认皮肤样式名称', 'sys.index.skinName', 'skin-blue', 'Y', 'admin', '2026-11-18 11:39:37', '', NULL, '蓝色 skin-blue、绿色 skin-green、紫色 skin-purple、红色 skin-red、黄色 skin-yellow');
INSERT INTO public.sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES (2, '用户管理-账号初始密码', 'sys.user.initPassword', '123456', 'Y', 'admin', '2026-11-18 11:39:37', '', NULL, '初始化密码 123456');
INSERT INTO public.sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES (3, '主框架页-侧边栏主题', 'sys.index.sideTheme', 'theme-dark', 'Y', 'admin', '2026-11-18 11:39:37', '', NULL, '深色主题theme-dark，浅色主题theme-light');
INSERT INTO public.sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES (4, '账号自助-验证码开关', 'sys.account.captchaEnabled', 'true', 'Y', 'admin', '2026-11-18 11:39:37', '', NULL, '是否开启验证码功能（true开启，false关闭）');
INSERT INTO public.sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES (5, '账号自助-是否开启用户注册功能', 'sys.account.registerUser', 'false', 'Y', 'admin', '2026-11-18 11:39:37', '', NULL, '是否开启注册用户功能（true开启，false关闭）');
INSERT INTO public.sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES (6, '用户登录-黑名单列表', 'sys.login.blackIPList', '', 'Y', 'admin', '2026-11-18 11:39:37', '', NULL, '设置登录IP黑名单限制，多个匹配项以;分隔，支持匹配（*通配、网段）');


--
-- Data for Name: sys_dept; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (100, 0, '0', '若依科技', 0, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (101, 100, '0,100', '深圳总公司', 1, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (102, 100, '0,100', '长沙分公司', 2, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (103, 101, '0,100,101', '研发部门', 1, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (104, 101, '0,100,101', '市场部门', 2, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (105, 101, '0,100,101', '测试部门', 3, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (106, 101, '0,100,101', '财务部门', 4, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (107, 101, '0,100,101', '运维部门', 5, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (108, 102, '0,100,102', '市场部门', 1, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (109, 102, '0,100,102', '财务部门', 2, '若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', '2026-11-18 11:39:36', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (200, 0, '0', '田野通', 10, NULL, NULL, NULL, '0', '0', 'admin', '2026-12-02 07:57:13', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (201, 200, '0,200', '城东片区', 1, NULL, NULL, NULL, '0', '0', 'admin', '2026-12-02 07:57:13', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (202, 200, '0,200', '城西片区', 2, NULL, NULL, NULL, '0', '0', 'admin', '2026-12-02 07:57:13', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (203, 200, '0,200', '城南片区', 3, NULL, NULL, NULL, '0', '0', 'admin', '2026-12-02 07:57:13', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (204, 200, '0,200', '河东片区', 4, '', '', '', '0', '0', 'admin', '2026-12-07 00:56:20', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (205, 200, '0,200', '河西片区', 5, '', '', '', '0', '0', 'admin', '2026-12-07 00:56:20', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (206, 200, '0,200', '南滩片区', 6, '', '', '', '0', '0', 'admin', '2026-12-07 00:56:20', '', NULL);
INSERT INTO public.sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES (207, 200, '0,200', '北塬片区', 7, '', '', '', '0', '0', 'admin', '2026-12-07 00:56:20', '', NULL);


--
-- Data for Name: sys_dict_data; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (1, 1, '男', '0', 'sys_user_sex', '', '', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '性别男');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (2, 2, '女', '1', 'sys_user_sex', '', '', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '性别女');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (3, 3, '未知', '2', 'sys_user_sex', '', '', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '性别未知');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (4, 1, '显示', '0', 'sys_show_hide', '', 'primary', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '显示菜单');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (5, 2, '隐藏', '1', 'sys_show_hide', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '隐藏菜单');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (6, 1, '正常', '0', 'sys_normal_disable', '', 'primary', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '正常状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (7, 2, '停用', '1', 'sys_normal_disable', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '停用状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (8, 1, '正常', '0', 'sys_job_status', '', 'primary', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '正常状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (9, 2, '暂停', '1', 'sys_job_status', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '停用状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (10, 1, '默认', 'DEFAULT', 'sys_job_group', '', '', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '默认分组');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (11, 2, '系统', 'SYSTEM', 'sys_job_group', '', '', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '系统分组');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (12, 1, '是', 'Y', 'sys_yes_no', '', 'primary', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '系统默认是');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (13, 2, '否', 'N', 'sys_yes_no', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '系统默认否');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (14, 1, '通知', '1', 'sys_notice_type', '', 'warning', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '通知');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (15, 2, '公告', '2', 'sys_notice_type', '', 'success', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '公告');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (16, 1, '正常', '0', 'sys_notice_status', '', 'primary', 'Y', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '正常状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (17, 2, '关闭', '1', 'sys_notice_status', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '关闭状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (18, 99, '其他', '0', 'sys_oper_type', '', 'info', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '其他操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (19, 1, '新增', '1', 'sys_oper_type', '', 'info', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '新增操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (20, 2, '修改', '2', 'sys_oper_type', '', 'info', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '修改操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (21, 3, '删除', '3', 'sys_oper_type', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '删除操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (22, 4, '授权', '4', 'sys_oper_type', '', 'primary', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '授权操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (23, 5, '导出', '5', 'sys_oper_type', '', 'warning', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '导出操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (24, 6, '导入', '6', 'sys_oper_type', '', 'warning', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '导入操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (25, 7, '强退', '7', 'sys_oper_type', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '强退操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (26, 8, '生成代码', '8', 'sys_oper_type', '', 'warning', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '生成操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (27, 9, '清空数据', '9', 'sys_oper_type', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '清空操作');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (28, 1, '成功', '0', 'sys_common_status', '', 'primary', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '正常状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (29, 2, '失败', '1', 'sys_common_status', '', 'danger', 'N', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '停用状态');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (106, 1, '农机故障', 'machine', 'sys_feedback_type', NULL, 'default', 'N', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (107, 2, '地块问题', 'plot', 'sys_feedback_type', NULL, 'default', 'N', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (108, 3, '道路受阻', 'road', 'sys_feedback_type', NULL, 'default', 'N', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (109, 4, 'GPS/设备异常', 'gps', 'sys_feedback_type', NULL, 'default', 'N', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (110, 5, '天气环境', 'weather', 'sys_feedback_type', NULL, 'default', 'N', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '');
INSERT INTO public.sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES (111, 6, '其他问题', 'other', 'sys_feedback_type', NULL, 'default', 'N', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '');


--
-- Data for Name: sys_dict_type; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (1, '用户性别', 'sys_user_sex', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '用户性别列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (2, '菜单状态', 'sys_show_hide', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '菜单状态列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (3, '系统开关', 'sys_normal_disable', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '系统开关列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (4, '任务状态', 'sys_job_status', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '任务状态列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (5, '任务分组', 'sys_job_group', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '任务分组列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (6, '系统是否', 'sys_yes_no', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '系统是否列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (7, '通知类型', 'sys_notice_type', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '通知类型列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (8, '通知状态', 'sys_notice_status', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '通知状态列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (9, '操作类型', 'sys_oper_type', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '操作类型列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (10, '系统状态', 'sys_common_status', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '登录状态列表');
INSERT INTO public.sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES (101, '反馈类型', 'sys_feedback_type', '0', 'admin', '2026-12-08 02:02:27', '', NULL, '异常上报问题类型');


--
-- Data for Name: sys_feedback; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_feedback (id, content, username, phone_number, commit_time, checked_time, is_checked, checked_by, reply) VALUES ('21483146e09134b7374524ff356c9bb0', '永安村5号地块东侧 拖拉机抛锚', '陈有福', '15888888888', '2026-12-08 02:02:51', NULL, 0, NULL, NULL);
INSERT INTO public.sys_feedback (id, content, username, phone_number, commit_time, checked_time, is_checked, checked_by, reply) VALUES ('b38d9a71b55784a21c5a6fe997114b6b', '永安村五号地块东侧，雨大道路塌陷', '陈有福', '15888888888', '2026-12-08 12:13:07', NULL, 0, NULL, NULL);


--
-- Data for Name: sys_feedback_label; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_feedback_label (id, feedback_id, label_code) VALUES ('2130120893414715394', '21483146e09134b7374524ff356c9bb0', 106);
INSERT INTO public.sys_feedback_label (id, feedback_id, label_code) VALUES ('2130274471766888450', 'b38d9a71b55784a21c5a6fe997114b6b', 108);


--
-- Data for Name: sys_job; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_job (job_id, job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, update_by, update_time, remark) VALUES (1, '系统默认（无参）', 'DEFAULT', 'ryTask.ryNoParams', '0/10 * * * * ?', '3', '1', '1', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_job (job_id, job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, update_by, update_time, remark) VALUES (2, '系统默认（有参）', 'DEFAULT', 'ryTask.ryParams(''ry'')', '0/15 * * * * ?', '3', '1', '1', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_job (job_id, job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, update_by, update_time, remark) VALUES (3, '系统默认（多参）', 'DEFAULT', 'ryTask.ryMultipleParams(''ry'', true, 2000L, 316.50D, 100)', '0/20 * * * * ?', '3', '1', '1', 'admin', '2026-11-18 11:39:37', '', NULL, '');


--
-- Data for Name: sys_menu; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1, '系统管理', 0, 1, 'system', NULL, '', '', 1, 0, 'M', '0', '0', '', 'system', 'admin', '2026-11-18 11:39:37', '', NULL, '系统管理目录');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2, '系统监控', 0, 2, 'monitor', NULL, '', '', 1, 0, 'M', '0', '0', '', 'monitor', 'admin', '2026-11-18 11:39:37', '', NULL, '系统监控目录');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (3, '系统工具', 0, 3, 'tool', NULL, '', '', 1, 0, 'M', '0', '0', '', 'tool', 'admin', '2026-11-18 11:39:37', '', NULL, '系统工具目录');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (4, '若依官网', 0, 4, 'http://ruoyi.vip', NULL, '', '', 0, 0, 'M', '0', '0', '', 'guide', 'admin', '2026-11-18 11:39:37', '', NULL, '若依官网地址');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (100, '用户管理', 1, 1, 'user', 'system/user/index', '', '', 1, 0, 'C', '0', '0', 'system:user:list', 'user', 'admin', '2026-11-18 11:39:37', '', NULL, '用户管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (101, '角色管理', 1, 2, 'role', 'system/role/index', '', '', 1, 0, 'C', '0', '0', 'system:role:list', 'peoples', 'admin', '2026-11-18 11:39:37', '', NULL, '角色管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (102, '菜单管理', 1, 3, 'menu', 'system/menu/index', '', '', 1, 0, 'C', '0', '0', 'system:menu:list', 'tree-table', 'admin', '2026-11-18 11:39:37', '', NULL, '菜单管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (103, '部门管理', 1, 4, 'dept', 'system/dept/index', '', '', 1, 0, 'C', '0', '0', 'system:dept:list', 'tree', 'admin', '2026-11-18 11:39:37', '', NULL, '部门管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (104, '岗位管理', 1, 5, 'post', 'system/post/index', '', '', 1, 0, 'C', '0', '0', 'system:post:list', 'post', 'admin', '2026-11-18 11:39:37', '', NULL, '岗位管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (105, '字典管理', 1, 6, 'dict', 'system/dict/index', '', '', 1, 0, 'C', '0', '0', 'system:dict:list', 'dict', 'admin', '2026-11-18 11:39:37', '', NULL, '字典管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (106, '参数设置', 1, 7, 'config', 'system/config/index', '', '', 1, 0, 'C', '0', '0', 'system:config:list', 'edit', 'admin', '2026-11-18 11:39:37', '', NULL, '参数设置菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (107, '通知公告', 1, 8, 'notice', 'system/notice/index', '', '', 1, 0, 'C', '0', '0', 'system:notice:list', 'message', 'admin', '2026-11-18 11:39:37', '', NULL, '通知公告菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (108, '日志管理', 1, 9, 'log', '', '', '', 1, 0, 'M', '0', '0', '', 'log', 'admin', '2026-11-18 11:39:37', '', NULL, '日志管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (109, '在线用户', 2, 1, 'online', 'monitor/online/index', '', '', 1, 0, 'C', '0', '0', 'monitor:online:list', 'online', 'admin', '2026-11-18 11:39:37', '', NULL, '在线用户菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (110, '定时任务', 2, 2, 'job', 'monitor/job/index', '', '', 1, 0, 'C', '0', '0', 'monitor:job:list', 'job', 'admin', '2026-11-18 11:39:37', '', NULL, '定时任务菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (111, '数据监控', 2, 3, 'druid', 'monitor/druid/index', '', '', 1, 0, 'C', '0', '0', 'monitor:druid:list', 'druid', 'admin', '2026-11-18 11:39:37', '', NULL, '数据监控菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (112, '服务监控', 2, 4, 'server', 'monitor/server/index', '', '', 1, 0, 'C', '0', '0', 'monitor:server:list', 'server', 'admin', '2026-11-18 11:39:37', '', NULL, '服务监控菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (113, '缓存监控', 2, 5, 'cache', 'monitor/cache/index', '', '', 1, 0, 'C', '0', '0', 'monitor:cache:list', 'redis', 'admin', '2026-11-18 11:39:37', '', NULL, '缓存监控菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (114, '缓存列表', 2, 6, 'cacheList', 'monitor/cache/list', '', '', 1, 0, 'C', '0', '0', 'monitor:cache:list', 'redis-list', 'admin', '2026-11-18 11:39:37', '', NULL, '缓存列表菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (115, '表单构建', 3, 1, 'build', 'tool/build/index', '', '', 1, 0, 'C', '0', '0', 'tool:build:list', 'build', 'admin', '2026-11-18 11:39:37', '', NULL, '表单构建菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (116, '代码生成', 3, 2, 'gen', 'tool/gen/index', '', '', 1, 0, 'C', '0', '0', 'tool:gen:list', 'code', 'admin', '2026-11-18 11:39:37', '', NULL, '代码生成菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (117, '系统接口', 3, 3, 'swagger', 'tool/swagger/index', '', '', 1, 0, 'C', '0', '0', 'tool:swagger:list', 'swagger', 'admin', '2026-11-18 11:39:37', '', NULL, '系统接口菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (500, '操作日志', 108, 1, 'operlog', 'monitor/operlog/index', '', '', 1, 0, 'C', '0', '0', 'monitor:operlog:list', 'form', 'admin', '2026-11-18 11:39:37', '', NULL, '操作日志菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (501, '登录日志', 108, 2, 'logininfor', 'monitor/logininfor/index', '', '', 1, 0, 'C', '0', '0', 'monitor:logininfor:list', 'logininfor', 'admin', '2026-11-18 11:39:37', '', NULL, '登录日志菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1000, '用户查询', 100, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1001, '用户新增', 100, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1002, '用户修改', 100, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1003, '用户删除', 100, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1004, '用户导出', 100, 5, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1005, '用户导入', 100, 6, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:import', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1006, '重置密码', 100, 7, '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:resetPwd', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1007, '角色查询', 101, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1008, '角色新增', 101, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1009, '角色修改', 101, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1010, '角色删除', 101, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1011, '角色导出', 101, 5, '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1012, '菜单查询', 102, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1013, '菜单新增', 102, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1014, '菜单修改', 102, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1015, '菜单删除', 102, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1016, '部门查询', 103, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1017, '部门新增', 103, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1018, '部门修改', 103, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1019, '部门删除', 103, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1020, '岗位查询', 104, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'system:post:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1021, '岗位新增', 104, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'system:post:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1022, '岗位修改', 104, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'system:post:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1023, '岗位删除', 104, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'system:post:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1024, '岗位导出', 104, 5, '', '', '', '', 1, 0, 'F', '0', '0', 'system:post:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1025, '字典查询', 105, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1026, '字典新增', 105, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1027, '字典修改', 105, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1028, '字典删除', 105, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1029, '字典导出', 105, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1030, '参数查询', 106, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:config:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1031, '参数新增', 106, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:config:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1032, '参数修改', 106, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:config:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1033, '参数删除', 106, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:config:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1034, '参数导出', 106, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:config:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1035, '公告查询', 107, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:notice:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1036, '公告新增', 107, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:notice:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1037, '公告修改', 107, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:notice:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1038, '公告删除', 107, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:notice:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1039, '操作查询', 500, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:operlog:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1040, '操作删除', 500, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:operlog:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1041, '日志导出', 500, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:operlog:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1042, '登录查询', 501, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:logininfor:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1043, '登录删除', 501, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:logininfor:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1044, '日志导出', 501, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:logininfor:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1045, '账户解锁', 501, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:logininfor:unlock', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1046, '在线查询', 109, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:online:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1047, '批量强退', 109, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:online:batchLogout', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1048, '单条强退', 109, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:online:forceLogout', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1049, '任务查询', 110, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:job:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1050, '任务新增', 110, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:job:add', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1051, '任务修改', 110, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:job:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1052, '任务删除', 110, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:job:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1053, '状态修改', 110, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:job:changeStatus', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1054, '任务导出', 110, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'monitor:job:export', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1055, '生成查询', 116, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'tool:gen:query', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1056, '生成修改', 116, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'tool:gen:edit', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1057, '生成删除', 116, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'tool:gen:remove', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1058, '导入代码', 116, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'tool:gen:import', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1059, '预览代码', 116, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'tool:gen:preview', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (1060, '生成代码', 116, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'tool:gen:code', '#', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2000, '农业作业管理', 0, 5, 'agri', NULL, NULL, '', 1, 0, 'M', '0', '0', NULL, 'guide', 'admin', '2026-11-18 11:39:38', '', NULL, '农业业务目录');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2001, '农机管理', 2000, 1, 'machinery', 'agriculturalMachinery/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:machinery:list', 'component', 'admin', '2026-11-18 11:39:38', '', NULL, '农机管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2002, '地块管理', 2000, 2, 'landplot', 'field/square/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:landplot:list', 'tree', 'admin', '2026-11-18 11:39:38', '', NULL, '地块管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2003, '农活管理', 2000, 3, 'farmwork', 'farmWork/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:farmwork:list', 'edit', 'admin', '2026-11-18 11:39:38', '', NULL, '农活管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2004, '作业地块', 2000, 4, 'workingplot', 'field/work/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:workingplot:list', 'guide', 'admin', '2026-11-18 11:39:38', '', NULL, '作业地块菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2005, '轨迹列表', 2000, 5, 'trajlist', 'trajaction/list/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:trajlist:list', 'list', 'admin', '2026-11-18 11:39:38', '', NULL, '轨迹列表菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2006, '轨迹地图', 2000, 6, 'trajmap', 'trajaction/map/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:trajmap:list', 'monitor', 'admin', '2026-11-18 11:39:38', '', NULL, '轨迹地图菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2007, '作业热力图', 2000, 7, 'heatmap', 'field/heatmap/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:heatmap:list', 'chart', 'admin', '2026-11-18 11:39:38', '', NULL, '作业热力图菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2008, '面积统计', 2000, 8, 'area', 'field/area/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:area:list', 'documentation', 'admin', '2026-11-18 11:39:38', '', NULL, '面积统计菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2009, '反馈管理', 2000, 9, 'feedback', 'feedback/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:feedback:list', 'message', 'admin', '2026-11-18 11:39:38', '', NULL, '反馈管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2010, '数据仪表盘', 2000, 10, 'dashboard', 'monitor/instrumentpanel/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:dashboard:list', 'dashboard', 'admin', '2026-11-18 11:39:38', '', NULL, '数据仪表盘菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2011, 'APP组件管理', 2000, 11, 'appcomponent', 'appComponent/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:appcomponent:list', 'component', 'admin', '2026-11-18 11:39:38', '', NULL, 'APP组件管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2012, '单价规则', 2000, 12, 'pricingrule', 'closure/pricingRule/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:pricingRule:list', 'coin', 'admin', '2026-11-18 11:39:38', '', NULL, '作业单价规则菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2013, '复核管理', 2000, 13, 'review', 'closure/reviewRequest/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:reviewRequest:list', 'validated', 'admin', '2026-11-18 11:39:38', '', NULL, '复核管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2014, '结算管理', 2000, 14, 'settlement', 'closure/settlement/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:settlement:list', 'money', 'admin', '2026-11-18 11:39:38', '', NULL, '结算管理菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2015, '指令审计', 2000, 15, 'agent-audit', 'ai/audit/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:audit:list', 'log', 'admin', '2026-11-23 02:34:05', '', NULL, '智能体指令审计菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2016, '会话留存', 2000, 16, 'agent-conversation', 'ai/conversation/index', NULL, '', 1, 0, 'C', '0', '0', 'agri:conversation:list', 'chat-dot-square', 'admin', '2026-11-23 02:57:32', '', NULL, '智能体会话留存菜单');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2100, '原始轨迹查询', 2005, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:original:search', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2101, '原始轨迹删除', 2005, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:original:delete', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2102, '有效轨迹列表', 2005, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:list', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2103, '有效轨迹查询', 2005, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:search', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2104, '有效轨迹生成', 2005, 5, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:generate', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2105, '作业签退', 2005, 6, '', '', '', '', 1, 0, 'F', '0', '0', 'trajectory:effective:signout', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2106, '结算生成', 2014, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:settlement:generate', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2107, '结算编辑', 2014, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:settlement:edit', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2108, '结算导出', 2014, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:settlement:export', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2109, '复核审核', 2013, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:reviewRequest:review', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2110, '单价新增', 2012, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:pricingRule:add', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2111, '单价编辑', 2012, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:pricingRule:edit', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2112, '单价删除', 2012, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:pricingRule:remove', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');
INSERT INTO public.sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES (2113, '报表查询', 2010, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'agri:report:list', '#', 'admin', '2026-12-02 08:00:05', '', NULL, '');


--
-- Data for Name: sys_notice; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_notice (notice_id, notice_title, notice_type, notice_content, status, create_by, create_time, update_by, update_time, remark) VALUES (1, '温馨提醒：2018-07-01 若依新版本发布啦', '2', '新版本内容', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '管理员');
INSERT INTO public.sys_notice (notice_id, notice_title, notice_type, notice_content, status, create_by, create_time, update_by, update_time, remark) VALUES (2, '维护通知：2018-07-01 若依系统凌晨维护', '1', '维护内容', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '管理员');


--
-- Data for Name: sys_post; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_post (post_id, post_code, post_name, post_sort, status, create_by, create_time, update_by, update_time, remark) VALUES (1, 'ceo', '董事长', 1, '0', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_post (post_id, post_code, post_name, post_sort, status, create_by, create_time, update_by, update_time, remark) VALUES (2, 'se', '项目经理', 2, '0', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_post (post_id, post_code, post_name, post_sort, status, create_by, create_time, update_by, update_time, remark) VALUES (3, 'hr', '人力资源', 3, '0', 'admin', '2026-11-18 11:39:37', '', NULL, '');
INSERT INTO public.sys_post (post_id, post_code, post_name, post_sort, status, create_by, create_time, update_by, update_time, remark) VALUES (4, 'user', '普通员工', 4, '0', 'admin', '2026-11-18 11:39:37', '', NULL, '');


--
-- Data for Name: sys_role; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES (1, '超级管理员', 'admin', 1, '1', 1, 1, '0', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '超级管理员');
INSERT INTO public.sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES (2, '普通角色', 'common', 2, '2', 1, 1, '0', '0', 'admin', '2026-11-18 11:39:37', '', NULL, '普通角色');
INSERT INTO public.sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES (3, '公司管理员', 'company_admin', 3, '1', 1, 1, '0', '0', 'admin', '2026-12-02 07:56:19', '', NULL, '全局配置、地块与单价规则维护、复核终审、全量报表');
INSERT INTO public.sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES (4, '片区生产队长', 'team_leader', 4, '3', 1, 1, '0', '0', 'admin', '2026-12-02 07:56:19', '', NULL, '本片区派单调度、进度跟踪、异常初核、本片区数据查看');
INSERT INTO public.sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES (5, '财务人员', 'finance', 5, '1', 1, 1, '0', '0', 'admin', '2026-12-02 07:56:19', '', NULL, '结算单生成与导出、对账、付款流程对接');
INSERT INTO public.sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES (105, '农机手', 'operator', 6, '5', 1, 1, '0', '0', 'admin', '2026-12-02 07:56:19', '15888888888', '2026-12-02 08:43:50', '接收任务、开始与结束作业、查看本人作业与结算、发起复核');


--
-- Data for Name: sys_role_dept; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_role_dept (role_id, dept_id) VALUES (2, 100);
INSERT INTO public.sys_role_dept (role_id, dept_id) VALUES (2, 101);
INSERT INTO public.sys_role_dept (role_id, dept_id) VALUES (2, 105);


--
-- Data for Name: sys_role_menu; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 2);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 3);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 4);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 100);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 101);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 102);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 103);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 104);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 105);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 106);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 107);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 108);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 109);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 110);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 111);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 112);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 113);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 114);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 115);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 116);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 117);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 500);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 501);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1000);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1001);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1002);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1003);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1004);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1005);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1006);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1007);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1008);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1009);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1010);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1011);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1012);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1013);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1014);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1015);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1016);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1017);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1018);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1019);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1020);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1021);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1022);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1023);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1024);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1025);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1026);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1027);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1028);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1029);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1030);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1031);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1032);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1033);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1034);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1035);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1036);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1037);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1038);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1039);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1040);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1041);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1042);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1043);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1044);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1045);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1046);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1047);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1048);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1049);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1050);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1051);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1052);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1053);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1054);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1055);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1056);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1057);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1058);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1059);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (2, 1060);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 3);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 4);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 100);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 101);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 102);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 103);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 104);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 105);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 106);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 107);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 108);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 109);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 110);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 111);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 112);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 113);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 114);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 115);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 116);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 117);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 500);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 501);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1000);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1001);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1002);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1003);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1004);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1005);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1006);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1007);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1008);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1009);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1010);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1011);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1012);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1013);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1014);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1015);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1016);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1017);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1018);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1019);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1020);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1021);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1022);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1023);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1024);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1025);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1026);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1027);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1028);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1029);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1030);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1031);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1032);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1033);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1034);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1035);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1036);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1037);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1038);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1039);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1040);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1041);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1042);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1043);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1044);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1045);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1046);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1047);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1048);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1049);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1050);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1051);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1052);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1053);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1054);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1055);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1056);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1057);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1058);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1059);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 1060);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2000);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2001);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2002);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2003);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2004);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2005);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2006);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2007);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2008);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2009);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2010);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2011);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2012);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2013);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2014);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2015);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2016);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2100);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2101);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2102);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2103);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2104);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2105);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2106);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2107);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2108);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2109);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2110);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2111);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2112);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (3, 2113);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2000);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2001);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2002);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2003);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2004);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2005);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2006);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2007);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2008);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2009);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2010);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2013);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2100);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2102);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2103);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2104);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2105);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (4, 2109);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2000);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2005);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2008);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2010);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2013);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2014);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2106);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2107);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2108);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2109);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (5, 2113);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (105, 2100);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (105, 2102);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (105, 2103);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (105, 2104);
INSERT INTO public.sys_role_menu (role_id, menu_id) VALUES (105, 2105);


--
-- Data for Name: sys_user; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (2, 105, '15666666666', '若依', '00', 'ry@qq.com', '15666666666', '1', '', '$2b$12$uZD2YbMM930DRKIJN.aqUO32DyaCU8Wf5o.uSlg5F/baXDkW9L/3m', '0', '0', '121.28.83.25', '2026-12-07 16:39:09', 'admin', '2026-11-18 11:39:36', '', '2026-12-07 08:39:08', '测试员');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (100, 201, '13900000001', '田野通0001', '00', '', '13900000001', '0', '', '$2a$10$FPmoqzLpXYDFVnd/0lV0WuwBsVdON10zfhNl9CjeX3y50V27NnTwC', '0', '0', '127.0.0.1', '2026-12-08 08:32:29', '', '2026-11-23 11:18:57', '', '2026-12-08 00:32:28', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (101, 201, '15706062338', '田野通2338', '00', '', '15706062338', '0', '', '$2a$10$41fX2PMK5/JSRj1lg0mBSesdmZQzzlG1l1h70aEX1lmkHP.NBrk6W', '0', '0', '121.28.83.22', '2026-11-24 10:27:00', '', '2026-11-24 02:26:37', '', '2026-11-24 02:27:00', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (102, 201, '19833129318', '田野通9318', '00', '', '19833129318', '0', '', '$2a$10$W0yETNWxipye.wRp0xa4BuFZiDaWwQAwAT1ZjNje1KEKBecRflCHe', '0', '0', '39.144.89.101', '2026-11-25 10:50:24', '', '2026-11-25 02:50:24', '', '2026-11-25 02:50:24', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (103, 202, '13900001234', '田野通1234', '00', '', '13900001234', '0', '', '$2a$10$dM.ebnBiXhhCUqY8o51EwesB43i7/uZfStQGTVe.A/3aQmPYpGIbC', '0', '0', '121.28.83.25', '2026-11-26 12:49:49', '', '2026-11-26 03:56:10', '', '2026-11-26 04:49:48', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (104, 202, '18617712179', '田野通2179', '00', '', '18617712179', '0', '', '$2a$10$t2mz8mcpb7SpBfkDqG.RyOnMQLWLyAlK1//lHPd8RCEylRaq8doOi', '0', '0', '218.12.18.74', '2026-11-27 08:41:01', '', '2026-11-27 00:41:00', '', '2026-11-27 00:41:01', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (105, 203, '13800000000', '田野通0000', '00', '', '13800000000', '0', '', '$2a$10$dEM0AWtHl/uvdEkyvp7r0.WvN1zGc34xu0OXMDWlTlwXFx0Ez6556', '0', '0', '111.55.24.159', '2026-12-01 09:32:27', '', '2026-12-01 01:27:27', '', '2026-12-01 01:32:26', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (106, 203, '13800001234', '田野通1234', '00', '', '13800001234', '0', '', '$2a$10$U8QY4YLOauNKqs8nK7bAFeqFQp8kS20wK7hJSm6OtenhgfIwwUtCO', '0', '0', '121.28.83.21', '2026-12-02 10:59:09', '', '2026-12-01 01:38:34', '', '2026-12-02 02:59:09', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (107, 204, 'sample-b14-20261201-01', '赵守成', '00', '', '99000140001', '0', '', '!DISABLED-d3358d93-93e2-4101-b51d-8c4a9899042a', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (108, 204, 'sample-b14-20261201-02', '韩志峰', '00', '', '99000140002', '0', '', '!DISABLED-5af3b872-9efb-4163-8eed-d15c4497840a', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (109, 204, 'sample-b14-20261201-03', '梁建林', '00', '', '99000140003', '0', '', '!DISABLED-edea2a74-e2c5-4ffd-898b-d765af09f5b9', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (110, 204, 'sample-b14-20261201-04', '郭向荣', '00', '', '99000140004', '0', '', '!DISABLED-b9b37b43-3020-4eaa-96e8-4fc2c8a081f2', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (111, 205, 'sample-b14-20261201-05', '孙立群', '00', '', '99000140005', '0', '', '!DISABLED-9d50f26c-2b75-45ec-8143-3e5e37f4dfb3', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (112, 205, '13900000012', '蒋建平', '00', '', '13900000012', '0', '', '$2a$10$FPmoqzLpXYDFVnd/0lV0WuwBsVdON10zfhNl9CjeX3y50V27NnTwC', '0', '0', '127.0.0.1', '2026-12-08 09:23:56', 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', '2026-12-08 01:23:56', '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (113, 205, 'sample-b14-20261201-07', '郑海川', '00', '', '99000140007', '0', '', '!DISABLED-a497c6ea-7eff-45ce-b2b6-40f80ecb5dc6', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:40:59', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (114, 206, 'sample-b14-20261201-08', '冯树文', '00', '', '99000140008', '0', '', '!DISABLED-1a770ab1-cea4-486e-bebf-f8838b73a33a', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (115, 206, 'sample-b14-20261201-09', '许长山', '00', '', '99000140009', '0', '', '!DISABLED-0f790cd2-7d5b-4dc8-8f61-27d257d5f51b', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (116, 206, 'sample-b14-20261201-10', '周明达', '00', '', '99000140010', '0', '', '!DISABLED-8b0de6a4-4198-4b92-97dd-8433a948b32b', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (117, 207, 'sample-b14-20261201-11', '程学林', '00', '', '99000140011', '0', '', '!DISABLED-c569ff46-6c53-4f2b-a417-2b3118b9b543', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (118, 207, 'sample-b14-20261201-12', '马志良', '00', '', '99000140012', '0', '', '!DISABLED-eee6f69e-9bd2-4303-8f41-5f6ae57c727e', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (119, 207, 'sample-b14-20261201-13', '魏冬青', '00', '', '99000140013', '0', '', '!DISABLED-abd1fd73-f5e5-4333-a6e4-f19f02ce43a2', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (120, 207, 'sample-b14-20261201-14', '鲁茂林', '00', '', '99000140014', '0', '', '!DISABLED-578a40d6-2c86-4502-8a66-acfb9fc32b51', '1', '0', '', NULL, 'B14-RICH-SAMPLE', '2026-12-01 03:41:00', '', NULL, '合成报表样本，账号停用，无业务权限');
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (203, NULL, '13900000100', '田野通0100', '00', '', '13900000100', '0', '', '$2a$10$tKWUyPVGnBHnCZX0Mw9sFOdBL7S9flO8J4j4LKuj/R0kl9vlM/CTW', '0', '0', '218.12.19.64', '2026-12-02 16:03:38', '', '2026-12-02 08:03:37', '', '2026-12-02 08:03:37', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (204, NULL, '13900000101', '田野通0101', '00', '', '13900000101', '0', '', '$2a$10$PVlj/qM1XqOv.0bQa.Gj3ehBLXfxqodevrTGyVfrIbcJxHuwM9chm', '0', '0', '121.28.83.22', '2026-12-09 08:03:39', '', '2026-12-02 08:03:37', '', '2026-12-09 00:03:38', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (205, NULL, '13900000102', '田野通0102', '00', '', '13900000102', '0', '', '$2a$10$vub8LVCA6xW5MQ.g5N/jTeONrUmoGdvY8zdxx7wDYL0k0YiJPnSja', '0', '0', '121.28.83.22', '2026-12-09 08:33:50', '', '2026-12-02 08:03:38', '', '2026-12-09 00:33:49', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (304, 200, '13910000001', '田野通0001', '00', '', '13910000001', '0', '', '$2a$10$FPmoqzLpXYDFVnd/0lV0WuwBsVdON10zfhNl9CjeX3y50V27NnTwC', '0', '0', '127.0.0.1', '2026-12-08 09:24:22', '', '2026-12-02 08:20:40', '', '2026-12-08 01:24:22', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (307, NULL, '13800138000', '田野通8000', '00', '', '13800138000', '0', '', '$2a$10$nHwweYjJyF9r9pIXDX5g3eq/qe/V3qClJcEXdhMM5FTxWHwj1pXzS', '0', '0', '121.28.83.25', '2026-12-03 16:31:01', '', '2026-12-03 08:30:35', '', '2026-12-03 08:31:01', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (305, 204, '13910000002', '田野通0002', '00', '', '13910000002', '0', '', '$2a$10$.B9fDatobmc4DeDpNElCwuMmF4xrzjGlzSq9oPoGjs0HP63571o8C', '0', '0', '218.12.23.121', '2026-12-09 02:26:41.064', '', '2026-12-02 08:20:40', '15888888888', '2026-12-09 02:26:41.068092', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (306, 200, '13910000003', '田野通0003', '00', '', '13910000003', '0', '', '$2a$10$S0ovmD1yDPbb8vjpAuGnA.djX3Z2bNzQpPwI3UKWuww1CpRQF.HuC', '0', '0', '218.12.23.121', '2026-12-09 02:26:41.751', '', '2026-12-02 08:20:41', '15888888888', '2026-12-09 02:26:41.754409', NULL);
INSERT INTO public.sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, create_by, create_time, update_by, update_time, remark) VALUES (1, 204, '15888888888', '陈有福', '00', 'ry@163.com', '15888888888', '1', '', '$2a$10$ZwUM/ohrJpYhQisk04oLwe.2wojzVBI5w/gVxdruDNJmYJSiigCcW', '0', '0', '218.12.23.121', '2026-12-09 02:31:45.409', 'admin', '2026-11-18 11:39:36', '陈有福', '2026-12-09 02:31:45.474374', '管理员');


--
-- Data for Name: sys_user_post; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_user_post (user_id, post_id) VALUES (1, 1);
INSERT INTO public.sys_user_post (user_id, post_id) VALUES (2, 2);


--
-- Data for Name: sys_user_role; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_user_role (user_id, role_id) VALUES (1, 1);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (2, 2);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (100, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (101, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (102, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (103, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (104, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (105, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (106, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (107, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (108, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (109, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (110, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (111, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (112, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (113, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (114, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (115, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (116, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (117, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (118, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (119, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (120, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (203, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (204, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (205, 105);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (304, 3);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (305, 4);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (306, 5);
INSERT INTO public.sys_user_role (user_id, role_id) VALUES (307, 105);


--
-- Name: sys_config_config_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_config_config_id_seq', 6, true);


--
-- Name: sys_dept_dept_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_dept_dept_id_seq', 207, true);


--
-- Name: sys_dict_data_dict_code_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_dict_data_dict_code_seq', 111, true);


--
-- Name: sys_dict_type_dict_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_dict_type_dict_id_seq', 101, true);


--
-- Name: sys_job_job_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_job_job_id_seq', 3, true);


--
-- Name: sys_menu_menu_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_menu_menu_id_seq', 2113, true);


--
-- Name: sys_notice_notice_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_notice_notice_id_seq', 3, true);


--
-- Name: sys_post_post_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_post_post_id_seq', 4, true);


--
-- Name: sys_role_role_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_role_role_id_seq', 105, true);


--
-- Name: sys_user_user_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_user_user_id_seq', 307, true);


--
-- PostgreSQL database dump complete
--

-- ===== 导入后重置自增序列（必须执行，否则新增数据会主键冲突）=====
SELECT setval(pg_get_serial_sequence('public.sys_user','user_id'),        COALESCE((SELECT max(user_id)    FROM public.sys_user),1),        true);
SELECT setval(pg_get_serial_sequence('public.sys_role','role_id'),        COALESCE((SELECT max(role_id)    FROM public.sys_role),1),        true);
SELECT setval(pg_get_serial_sequence('public.sys_menu','menu_id'),        COALESCE((SELECT max(menu_id)    FROM public.sys_menu),1),        true);
SELECT setval(pg_get_serial_sequence('public.sys_dept','dept_id'),        COALESCE((SELECT max(dept_id)    FROM public.sys_dept),1),        true);
SELECT setval(pg_get_serial_sequence('public.sys_post','post_id'),        COALESCE((SELECT max(post_id)    FROM public.sys_post),1),        true);
SELECT setval(pg_get_serial_sequence('public.sys_dict_type','dict_id'),   COALESCE((SELECT max(dict_id)    FROM public.sys_dict_type),1),   true);
SELECT setval(pg_get_serial_sequence('public.sys_dict_data','dict_code'), COALESCE((SELECT max(dict_code)  FROM public.sys_dict_data),1), true);
SELECT setval(pg_get_serial_sequence('public.sys_config','config_id'),    COALESCE((SELECT max(config_id)  FROM public.sys_config),1),    true);
SELECT setval(pg_get_serial_sequence('public.sys_notice','notice_id'),    COALESCE((SELECT max(notice_id)  FROM public.sys_notice),1),    true);
SELECT setval(pg_get_serial_sequence('public.sys_job','job_id'),          COALESCE((SELECT max(job_id)     FROM public.sys_job),1),       true);