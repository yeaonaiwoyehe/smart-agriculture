package com.agri.cms.ai.knowledge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 知识库向量存储：PostgreSQL + pgvector。
 *
 * 选型说明：
 * <ul>
 *   <li><b>不用 Qdrant</b>：独立进程、独立卷、独立备份，对百级切片属于过度设计
 *       （老师原话"大炮打蚊子"），已移除；</li>
 *   <li><b>不自己算距离</b>：曾用 real[] + unnest 做过，可行但无索引、规模大就退化；</li>
 *   <li><b>最终用 pgvector</b>：PostgreSQL 官方生态扩展，同库同备份同事物，
 *       HNSW 索引 + 余弦距离算子（&lt;=&gt;）完成 kNN，不增加任何运维组件。</li>
 * </ul>
 *
 * 表结构见 database/pg/migrate_kb_vector.sql：
 * kb_chunk_vector(chunk_id, doc_id, title, category, source, chunk_no, content, embedding vector(1024))
 *
 * 降级约定：扩展或向量表不可用时 {@link #enabled()} 返回 false，检索层自动退化为纯 ES kNN。
 *
 * @author agrinav
 */
@Component
public class PgVectorStore {

    private static final Logger log = LoggerFactory.getLogger(PgVectorStore.class);

    /** 向量表（固定表名，便于排查与运维） */
    private static final String TABLE = "kb_chunk_vector";

    private final JdbcTemplate jdbcTemplate;

    /** 可用性缓存：null 表示尚未探测 */
    private volatile Boolean available;

    public PgVectorStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 向量路是否可用：已安装 vector 扩展且向量表存在。
     */
    public boolean enabled() {
        if (available != null) {
            return available;
        }
        synchronized (this) {
            if (available != null) {
                return available;
            }
            try {
                Integer ext = jdbcTemplate.queryForObject(
                        "select count(*) from pg_extension where extname = 'vector'", Integer.class);
                Integer table = jdbcTemplate.queryForObject(
                        "select count(*) from information_schema.tables "
                                + "where table_schema = 'public' and table_name = ?", Integer.class, TABLE);
                available = ext != null && ext > 0 && table != null && table > 0;
                if (!available) {
                    log.warn("[A-08] pgvector 未就绪（扩展或向量表缺失），语义路将回退 ES kNN；"
                            + "请执行 database/pg/migrate_kb_vector.sql");
                }
            } catch (Exception e) {
                log.warn("[A-08] pgvector 可用性探测失败，语义路回退 ES kNN：{}", e.getMessage());
                available = false;
            }
            return available;
        }
    }

    /**
     * 全量重建向量表（TRUNCATE + 批量写入），供知识库重建流程调用。
     *
     * @param docs 切片列表
     * @param dim  向量维度（需与表定义 vector(dim) 一致）
     */
    @Transactional(rollbackFor = Exception.class)
    public void replaceAll(List<KnowledgeDocument> docs, int dim) {
        List<KnowledgeDocument> valid = new ArrayList<>();
        for (KnowledgeDocument doc : docs) {
            if (doc.embedding() != null && doc.embedding().length == dim) {
                valid.add(doc);
            }
        }
        if (valid.isEmpty()) {
            throw new IllegalStateException("没有可写入 pgvector 的切片（向量为空或维度不符）");
        }

        jdbcTemplate.execute("TRUNCATE TABLE " + TABLE);
        jdbcTemplate.batchUpdate(
                "INSERT INTO " + TABLE
                        + " (chunk_id, doc_id, title, category, source, chunk_no, content, embedding)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?::vector)",
                valid, 200, (ps, doc) -> {
                    ps.setString(1, doc.id());
                    ps.setString(2, doc.docId());
                    ps.setString(3, doc.title());
                    ps.setString(4, doc.category());
                    ps.setString(5, doc.source());
                    if (doc.chunkNo() == null) {
                        ps.setNull(6, java.sql.Types.INTEGER);
                    } else {
                        ps.setInt(6, doc.chunkNo());
                    }
                    ps.setString(7, doc.content());
                    ps.setString(8, toVectorLiteral(doc.embedding()));
                });
        log.info("[A-08] pgvector 表 {} 重建完成，共 {} 个切片向量（HNSW 索引）", TABLE, valid.size());
    }

    /**
     * 余弦最近邻检索（走 HNSW 索引）。
     *
     * @param queryVector 查询向量
     * @param limit       返回条数
     * @return 命中的切片（按余弦距离升序，即相似度降序）
     */
    public List<KnowledgeDocument> search(float[] queryVector, int limit) {
        if (queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        String literal = toVectorLiteral(queryVector);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT chunk_id, doc_id, title, category, source, chunk_no, content, "
                        + "       1 - (embedding <=> ?::vector) AS score "
                        + "FROM " + TABLE + " "
                        + "ORDER BY embedding <=> ?::vector "
                        + "LIMIT ?",
                literal, literal, limit);

        List<KnowledgeDocument> result = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            result.add(new KnowledgeDocument(
                    str(row.get("chunk_id")),
                    str(row.get("doc_id")),
                    str(row.get("title")),
                    str(row.get("category")),
                    str(row.get("source")),
                    row.get("chunk_no") == null ? null : ((Number) row.get("chunk_no")).intValue(),
                    str(row.get("content")),
                    null));
        }
        return result;
    }

    /** 当前向量条数，供统计接口展示 */
    public long count() {
        try {
            Long n = jdbcTemplate.queryForObject("SELECT count(*) FROM " + TABLE, Long.class);
            return n == null ? 0L : n;
        } catch (Exception e) {
            return 0L;
        }
    }

    /** float[] → pgvector 文本字面量：[0.1,0.2,...] */
    private String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 8);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
