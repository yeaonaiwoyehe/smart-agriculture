-- 补差结算单支持：复核采纳主张面积后，已结算金额与当前有效面积不一致时，
-- 重新计算差价并生成一张「补差结算单」，不改动原已付款单据。
-- 适用数据库：PostgreSQL（AgriNav）

ALTER TABLE settlement ADD COLUMN IF NOT EXISTS settlement_type smallint NOT NULL DEFAULT 0;
ALTER TABLE settlement ADD COLUMN IF NOT EXISTS source_settlement_id bigint;
ALTER TABLE settlement ADD COLUMN IF NOT EXISTS remark varchar(255);

COMMENT ON COLUMN settlement.settlement_type IS '结算单类型：0 正常结算单，1 补差结算单';
COMMENT ON COLUMN settlement.source_settlement_id IS '补差结算单对应的源结算单主键（正常单为空）';
COMMENT ON COLUMN settlement.remark IS '备注（补差原因等）';
