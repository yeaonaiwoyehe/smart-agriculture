-- 为已有地块库补齐部门字段，历史地块的部门归属保留为空。
ALTER TABLE public.land_plot
    ADD COLUMN IF NOT EXISTS dept_id bigint;

COMMENT ON COLUMN public.land_plot.dept_id IS '所属片区部门 ID，未划分片区时为空';
