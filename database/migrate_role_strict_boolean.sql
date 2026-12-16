-- sys_role.menu_check_strictly / dept_check_strictly 原为 smallint，
-- 但 Java 实体 SysRole 中对应字段为 boolean，新增/修改角色时 PostgreSQL 报
-- "column menu_check_strictly is of type smallint but expression is of type boolean"。
-- 将两列改为 boolean（1=true，0=false），与实体和 RuoYi 语义一致，支持角色新增/编辑。
ALTER TABLE public.sys_role
  ALTER COLUMN menu_check_strictly DROP DEFAULT,
  ALTER COLUMN menu_check_strictly TYPE boolean USING (menu_check_strictly <> 0),
  ALTER COLUMN menu_check_strictly SET DEFAULT true;

ALTER TABLE public.sys_role
  ALTER COLUMN dept_check_strictly DROP DEFAULT,
  ALTER COLUMN dept_check_strictly TYPE boolean USING (dept_check_strictly <> 0),
  ALTER COLUMN dept_check_strictly SET DEFAULT true;
