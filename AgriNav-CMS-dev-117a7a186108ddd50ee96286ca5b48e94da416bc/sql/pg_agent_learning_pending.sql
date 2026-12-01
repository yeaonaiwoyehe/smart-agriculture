-- =============================================================
-- RAG 自学习：未命中问题待学习表（PostgreSQL / PostGIS 业务库 pg）
-- 对应实体：com.agri.cms.ai.learning.AgentLearningPending
-- 闭环：未命中收集(PENDING) -> LLM 生成草稿(DRAFTED)
--      -> 人工审核 -> 通过入库(APPROVED) / 驳回(REJECTED)
-- 说明：主键 id 由应用层雪花算法生成，不使用数据库自增
-- =============================================================
CREATE TABLE IF NOT EXISTS agent_learning_pending (
    id              bigint                         NOT NULL,
    question        varchar(500),
    question_key    varchar(32)                    NOT NULL,
    ask_count       integer                        DEFAULT 1,
    status          varchar(16)                    NOT NULL DEFAULT 'PENDING',
    draft_question  varchar(500),
    draft_answer    text,
    draft_category  varchar(64),
    doc_id          varchar(64),
    last_user_id    varchar(64),
    review_by       varchar(64),
    review_time     timestamp without time zone,
    review_remark   varchar(255),
    create_time     timestamp without time zone,
    update_time     timestamp without time zone,
    CONSTRAINT pk_agent_learning_pending PRIMARY KEY (id)
);

COMMENT ON TABLE agent_learning_pending IS 'RAG 自学习未命中问题收集与审核表';

-- 归一化问题键唯一，保证同一问题只落一行、频次累加
CREATE UNIQUE INDEX IF NOT EXISTS uk_learning_question_key
    ON agent_learning_pending (question_key);
CREATE INDEX IF NOT EXISTS idx_learning_status
    ON agent_learning_pending (status);
CREATE INDEX IF NOT EXISTS idx_learning_askcount
    ON agent_learning_pending (ask_count);
