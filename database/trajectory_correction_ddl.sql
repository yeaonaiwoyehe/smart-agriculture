-- B-12: apply to PostgreSQL before enabling trajectory corrections.
-- Append-only operation log. Current state is derived from the newest event of each point.
CREATE TABLE IF NOT EXISTS public.trajectory_correction_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    trajectory_id varchar(64) NOT NULL,
    request_id uuid NOT NULL,
    point_key varchar(64) NOT NULL,
    longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    point_time varchar(40) NOT NULL,
    action varchar(10) NOT NULL CHECK (action IN ('MARK', 'EXCLUDE', 'RESTORE')),
    reason varchar(500) NOT NULL,
    actor_id bigint NOT NULL CHECK (actor_id > 0),
    created_at timestamp with time zone NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (trajectory_id, request_id)
);

CREATE INDEX IF NOT EXISTS trajectory_correction_event_history_idx
    ON public.trajectory_correction_event (trajectory_id, id DESC);
CREATE INDEX IF NOT EXISTS trajectory_correction_event_point_idx
    ON public.trajectory_correction_event (trajectory_id, point_key, id DESC);
