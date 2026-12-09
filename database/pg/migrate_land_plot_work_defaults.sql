CREATE TABLE IF NOT EXISTS public.land_plot_work_defaults (
    plot_id bigint PRIMARY KEY REFERENCES public.land_plot(id),
    unit_price numeric(12, 2) CHECK (unit_price >= 0),
    width_cm integer CHECK (width_cm BETWEEN 1 AND 10000),
    quality_requirement varchar(500),
    update_by varchar(64) NOT NULL,
    update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE public.land_plot_work_defaults IS '按地块维护的作业单价、幅宽及质量要求默认配置';
