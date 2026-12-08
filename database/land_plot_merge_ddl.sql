-- B-04，两块共边地块合并。源地块继续供历史作业引用。
CREATE TABLE IF NOT EXISTS public.land_plot_merge_source (
    source_id bigint PRIMARY KEY REFERENCES public.land_plot(id),
    merged_id bigint NOT NULL REFERENCES public.land_plot(id),
    source_snapshot jsonb NOT NULL,
    created_by varchar(64) NOT NULL,
    created_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (source_id <> merged_id)
);
CREATE INDEX IF NOT EXISTS ix_land_plot_merge_result ON public.land_plot_merge_source(merged_id);
