-- ============================================================================
-- 知识问答切片级追溯表（agent_knowledge_log）
--
-- 目的：把每次「制度知识问答」的检索证据落库——命中了哪几片、分数与名次、
--       哪些切片因低于相关性阈值被丢弃、模型最终是否判定资料足以回答。
--       用于事后核对「为什么这样回答」「为什么这个问题答不上来」。
--
-- 数据库：PostgreSQL 业务库（与 agent_audit_log、kb_document 同库，代码侧 @DS("pg")）
-- 写入方：KnowledgeQaService → KnowledgeTraceService（异步写，失败不影响问答）
-- 查询方：GET /knowledge/trace（管理员，最近 N 条）
-- 幂等：可重复执行
--
-- 执行示例：
--   psql -h 127.0.0.1 -U postgres -d agrinav -f migrate_agent_knowledge_log.sql
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.agent_knowledge_log (
    id              BIGINT       NOT NULL,
    user_id         VARCHAR(64)  DEFAULT NULL,
    user_name       VARCHAR(64)  DEFAULT NULL,
    nick_name       VARCHAR(64)  DEFAULT NULL,
    question        TEXT         NOT NULL,
    hit             SMALLINT     DEFAULT 0,
    answerable      SMALLINT     DEFAULT NULL,
    top_k           INTEGER      DEFAULT NULL,
    candidate_count INTEGER      DEFAULT NULL,
    hit_count       INTEGER      DEFAULT NULL,
    rerank_applied  SMALLINT     DEFAULT 0,
    hit_detail      TEXT         DEFAULT NULL,
    dropped_detail  TEXT         DEFAULT NULL,
    source_label    VARCHAR(512) DEFAULT NULL,
    cost_ms         BIGINT       DEFAULT NULL,
    create_time     TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_agent_knowledge_log PRIMARY KEY (id)
);

COMMENT ON TABLE  public.agent_knowledge_log IS '知识问答切片级追溯：命中切片、分数、阈值丢弃、可答判定';
COMMENT ON COLUMN public.agent_knowledge_log.id              IS '雪花ID';
COMMENT ON COLUMN public.agent_knowledge_log.user_id         IS '提问用户ID';
COMMENT ON COLUMN public.agent_knowledge_log.user_name       IS '提问账号';
COMMENT ON COLUMN public.agent_knowledge_log.nick_name       IS '提问人昵称';
COMMENT ON COLUMN public.agent_knowledge_log.question        IS '用户原始提问';
COMMENT ON COLUMN public.agent_knowledge_log.hit             IS '1=命中切片，0=未命中（零召回或全部低于阈值）';
COMMENT ON COLUMN public.agent_knowledge_log.answerable      IS '模型判定是否可答：1可答/0不可答/NULL未走到判定';
COMMENT ON COLUMN public.agent_knowledge_log.top_k           IS '本次生效的返回条数上限';
COMMENT ON COLUMN public.agent_knowledge_log.candidate_count IS 'RRF 融合后进入重排的候选数量';
COMMENT ON COLUMN public.agent_knowledge_log.hit_count       IS '最终保留的切片数量';
COMMENT ON COLUMN public.agent_knowledge_log.rerank_applied  IS '1=已应用重排，0=退化为 RRF 名次（此时无分数）';
COMMENT ON COLUMN public.agent_knowledge_log.hit_detail      IS '命中明细 JSON：[{id,docId,chunkNo,title,source,score,rank}]';
COMMENT ON COLUMN public.agent_knowledge_log.dropped_detail  IS '低于阈值被丢弃切片 JSON，结构同上';
COMMENT ON COLUMN public.agent_knowledge_log.source_label    IS '回答引用的文档出处（顿号分隔）';
COMMENT ON COLUMN public.agent_knowledge_log.cost_ms         IS '本轮检索+生成耗时（毫秒）';
COMMENT ON COLUMN public.agent_knowledge_log.create_time     IS '记录时间';

CREATE INDEX IF NOT EXISTS idx_agent_knowledge_log_time
    ON public.agent_knowledge_log (create_time);

CREATE INDEX IF NOT EXISTS idx_agent_knowledge_log_user
    ON public.agent_knowledge_log (user_name, create_time);

CREATE INDEX IF NOT EXISTS idx_agent_knowledge_log_hit
    ON public.agent_knowledge_log (hit, create_time);

-- ----------------------------------------------------------------------------
-- 验证
-- ----------------------------------------------------------------------------
-- 表结构：
-- SELECT column_name, data_type FROM information_schema.columns
--  WHERE table_name = 'agent_knowledge_log' ORDER BY ordinal_position;

-- 最近的未命中问题（用于补充知识库或调阈值）：
-- SELECT create_time, user_name, question, hit_count, candidate_count, dropped_detail
--   FROM public.agent_knowledge_log WHERE hit = 0 ORDER BY create_time DESC LIMIT 20;

-- 阈值是否误杀：看被丢弃切片里是否出现"看起来相关"的分数
-- SELECT create_time, question, dropped_detail
--   FROM public.agent_knowledge_log
--  WHERE dropped_detail IS NOT NULL AND dropped_detail <> '[]'
--  ORDER BY create_time DESC LIMIT 20;

-- 保留策略（按需人工执行，默认不自动清理）：
-- DELETE FROM public.agent_knowledge_log WHERE create_time < now() - interval '90 days';
