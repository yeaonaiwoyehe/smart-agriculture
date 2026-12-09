-- ============================================================================
-- 知识库向量存储：直接使用 PostgreSQL 原生数组（real[]），不引入任何扩展
--
-- 背景：老师指出 Qdrant 对当前规模是"大炮打蚊子"。评估后确认：
--   1. pgvector 需要在镜像里编译/安装扩展，而服务器 PGDG 的 bullseye 源已 404，
--      构建二合一镜像又因依赖下载卡住，性价比不成立；
--   2. 当前知识库只有约 100 个切片，精确余弦检索成本极低（毫秒级），
--      完全不需要 HNSW 近似索引，更不需要独立向量库。
--
-- 方案：向量以 real[] 存在 PostgreSQL 表里，检索时用 unnest + sum 计算点积
--      （写入前已做归一化，因此点积即为余弦相似度）。
--      数据与业务同库、同备份、同事物，零额外组件。
--
-- 规模建议：切片数超过 1 万后，再考虑安装 pgvector 并加 HNSW 索引。
-- 幂等：可重复执行。
-- ============================================================================

CREATE TABLE IF NOT EXISTS kb_chunk_vector (
    chunk_id   text PRIMARY KEY,          -- 切片 ID：docId + "-" + 序号
    doc_id     text  NOT NULL,            -- 源文档编号，如 KB-AG-001
    title      text,                      -- 文档标题
    category   text,                      -- 分类
    source     text,                      -- 来源名称（回答中的来源标注）
    chunk_no   integer,                   -- 切片序号
    content    text  NOT NULL,            -- 切片正文
    embedding  real[] NOT NULL,           -- 1024 维已归一化向量（点积=余弦相似度）
    norm       real                       -- 归一化前的模长，仅供排查
);

CREATE INDEX IF NOT EXISTS idx_kb_chunk_vector_doc ON kb_chunk_vector (doc_id);

COMMENT ON TABLE kb_chunk_vector IS '知识库切片向量表（PostgreSQL 原生数组，无需扩展）';
COMMENT ON COLUMN kb_chunk_vector.embedding IS '归一化后的 1024 维向量，余弦相似度 = 点积';

-- 校验
-- SELECT count(*) FROM kb_chunk_vector;
