-- B-03 地块拆分关系。保留原地块及其编码和作业引用。
CREATE TABLE IF NOT EXISTS public.land_plot_split (
    parent_id bigint PRIMARY KEY REFERENCES public.land_plot(id),
    first_id bigint NOT NULL UNIQUE REFERENCES public.land_plot(id),
    second_id bigint NOT NULL UNIQUE REFERENCES public.land_plot(id),
    created_by varchar(64) NOT NULL,
    created_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (parent_id <> first_id AND parent_id <> second_id AND first_id <> second_id)
);
