-- 作业单暂停/继续：作业单保持进行中（不结束、不核算），暂停期间不计工时、不接收实时轨迹点
-- 适用：一块地跨天作业，干不完先暂停，第二天继续累加同一张作业单
ALTER TABLE trajectory_info ADD COLUMN IF NOT EXISTS paused boolean NOT NULL DEFAULT false;
ALTER TABLE trajectory_info ADD COLUMN IF NOT EXISTS paused_at timestamp;
ALTER TABLE trajectory_info ADD COLUMN IF NOT EXISTS paused_seconds bigint NOT NULL DEFAULT 0;

COMMENT ON COLUMN trajectory_info.paused IS '是否暂停中：1/true 暂停，0/false 正常作业中';
COMMENT ON COLUMN trajectory_info.paused_at IS '当前暂停开始时间（仅 paused=true 时有效）';
COMMENT ON COLUMN trajectory_info.paused_seconds IS '已累计暂停秒数（不含当前暂停段），用于扣减净作业时长';
