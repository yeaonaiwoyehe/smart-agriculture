-- ============================================================================
-- B-18 制度文档知识表（kb_document）
-- 用途：制度文档的唯一维护入口。RAG（A-08）加载切片时优先读本表，
--       仅初始化空索引时，表未入库或不可用才回退 classpath knowledge/knowledge-base.json。
-- 维护方式：直接 INSERT/UPDATE 本表后，调用 POST /knowledge/rebuild 重建索引；
--          新增/修改文档的向量在带 DASHSCOPE_API_KEY 的环境启动时自动回填。
-- 幂等：可重复执行；种子数据见 migrate_kb_document_seed.sql（ON CONFLICT 不覆盖已有修改）。
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.kb_document (
    doc_id       varchar(24)  NOT NULL,
    title        varchar(500) NOT NULL,
    category     varchar(64)  NOT NULL,
    source       varchar(128) NOT NULL,
    content      text         NOT NULL,
    sort_order   integer      NOT NULL DEFAULT 0,
    enabled      smallint     NOT NULL DEFAULT 1,
    created_time timestamp    NOT NULL DEFAULT now(),
    updated_time timestamp    NOT NULL DEFAULT now(),
    CONSTRAINT pk_kb_document PRIMARY KEY (doc_id)
);

ALTER TABLE public.kb_document
    ALTER COLUMN doc_id TYPE varchar(24),
    ALTER COLUMN title TYPE varchar(500),
    ALTER COLUMN category TYPE varchar(64);

COMMENT ON TABLE  public.kb_document IS 'B-18 制度文档知识表：RAG 知识库源文档，切片后写入 ES 索引 agri_knowledge';
COMMENT ON COLUMN public.kb_document.doc_id       IS '文档编号，如 KB-001，ES 切片主键前缀';
COMMENT ON COLUMN public.kb_document.title        IS '文档标题，参与检索与向量化';
COMMENT ON COLUMN public.kb_document.category     IS '分类：作业规范/安全管理/结算制度/异常处理/平台使用';
COMMENT ON COLUMN public.kb_document.source       IS '制度出处，用于回答中的来源标注';
COMMENT ON COLUMN public.kb_document.content      IS '制度正文，按约400字切片';
COMMENT ON COLUMN public.kb_document.sort_order   IS '加载排序，小号在前';
COMMENT ON COLUMN public.kb_document.enabled      IS '1=启用参与RAG；0=停用（重建后从索引移除）';
COMMENT ON COLUMN public.kb_document.updated_time IS '最近修改时间，维护后需重建索引生效';

CREATE INDEX IF NOT EXISTS idx_kb_document_category ON public.kb_document (category);
CREATE INDEX IF NOT EXISTS idx_kb_document_enabled  ON public.kb_document (enabled, sort_order);

-- 校验：
-- SELECT doc_id, title, category, enabled FROM public.kb_document ORDER BY sort_order, doc_id;
