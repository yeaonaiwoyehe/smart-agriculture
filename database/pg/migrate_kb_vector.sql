-- ============================================================================
-- 知识库向量存储：PostgreSQL + pgvector（最终方案）
--
-- 选型过程（供答辩说明）：
--   1. Qdrant：独立进程 + 独立卷 + 独立备份，当前百级切片属于过度设计，已移除；
--   2. 原生 real[] 数组：可行，但需要逐行 unnest 计算且无索引，规模一大就退化；
--   3. pgvector：PostgreSQL 官方生态扩展，同库同备份，HNSW 索引 + 余弦算子（<=>），
--      既能演示向量检索能力，又不引入额外组件 —— 最终采用。
--
-- 前提：PostgreSQL 镜像需内置 vector 扩展（见 deploy/postgres/Dockerfile，
--       自建镜像 agrinav/postgres:pg17-postgis-pgvector）。
-- 幂等：可重复执行；旧数组方案的表会被替换（数据由 /knowledge/rebuild 重新写入）。
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS vector;

-- 旧的数组方案表与新结构不兼容，直接替换（向量数据可由重建索引重新生成）
DROP TABLE IF EXISTS kb_chunk_vector;

CREATE TABLE kb_chunk_vector (
    chunk_id   text PRIMARY KEY,          -- 切片 ID：docId + "-" + 序号
    doc_id     text        NOT NULL,      -- 源文档编号，如 KB-AG-001
    title      text,                      -- 文档标题
    category   text,                      -- 分类（作业规范/农技农艺/政策补贴…）
    source     text,                      -- 来源名称（回答中的来源标注）
    chunk_no   integer,                   -- 切片序号
    content    text        NOT NULL,      -- 切片正文
    embedding  vector(1024) NOT NULL      -- text-embedding-v3 输出，1024 维
);

-- HNSW + 余弦距离索引：与 text-embedding-v3 的语义匹配
CREATE INDEX idx_kb_chunk_vector_hnsw
    ON kb_chunk_vector USING hnsw (embedding vector_cosine_ops);

-- 按文档检索/删除
CREATE INDEX idx_kb_chunk_vector_doc
    ON kb_chunk_vector (doc_id);

COMMENT ON TABLE kb_chunk_vector IS '知识库切片向量表（pgvector + HNSW），语义检索数据源';
COMMENT ON COLUMN kb_chunk_vector.embedding IS '1024 维文本向量，余弦相似度（<=>）';

-- 校验
-- SELECT extname, extversion FROM pg_extension WHERE extname = 'vector';
-- SELECT count(*) FROM kb_chunk_vector;
