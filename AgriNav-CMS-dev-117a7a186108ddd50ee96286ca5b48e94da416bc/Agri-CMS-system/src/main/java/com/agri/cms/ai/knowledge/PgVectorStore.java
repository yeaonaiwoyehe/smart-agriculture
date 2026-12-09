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
 * 知识库向量存储：PostgreSQL 原生数组（real[]），不依赖任何扩展。
 *
 * 为什么不上 Qdrant / pgvector：
 * <ul>
 *   <li>Qdrant 是独立进程，需要额外部署、备份与排障，而当前知识库只有百级切片，
 *       属于"大炮打蚊子"；</li>
 *   <li>pgvector 需要给 PostgreSQL 镜像装扩展，服务器 PGDG 的 bullseye 源已 404，
 *       自建镜像在依赖下载环节卡住，收益不足以覆盖运维复杂度；</li>
 *   <li>百级切片的精确余弦检索是毫秒级，不需要 HNSW 近似索引。</li>
 * </ul>
 *
 * 实现要点：
 * <ol>
 *   <li>写入前对向量做 L2 归一化，因此检索时的点积即余弦相似度；</li>
 *   <li>向量以 real[] 存储，检索用 unnest 做逐维相乘再求和；</li>
 *   <li>表结构与业务数据同库，共用同一套备份与事务，零额外组件。</li>
 * </ol>
 *
 * 规模上限：切片数到万级后建议迁移到 pgvector + HNSW，本类的接口保持不变即可平滑替换。
 *
 * @author agrinav
 */
@Component
public class PgVectorStore {

    private static final Logger log = LoggerFactory.getLogger(PgVectorStore.class);

    /** 向量表（固定表名，便于排查与运维） */
    private static final String TABLE = "kb_chunk_vector";

    private final JdbcTemplate jdbcTemplate;

    /** 表可用性缓存：null 表示尚未探测 */
    private volatile Boolean available;

    public PgVectorStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 向量路是否可用：向量表存在即认为可用（不依赖扩展）。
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
                Integer table = jdbcTemplate.queryForObject(
                        "select count(*) from information_schema.tables "
                                + "where table_schema = 'public' and table_name = ?", Integer.class, TABLE);
                available = table != null && table > 0;
                if (!available) {
                    log.warn("[A-08] 向量表 {} 不存在，语义路将回退 ES kNN；"
                            + "请执行 database/pg/migrate_kb_vector.sql", TABLE);
                }
            } catch (Exception e) {
                log.warn("[A-08] 向量表可用性探测失败，语义路回退 ES kNN：{}", e.getMessage());
                available = false;
            }
            return available;
        }
    }

    /**
     * 全量重建向量表（TRUNCATE + 批量写入），供知识库重建流程调用。
     *
     * @param docs 切片列表
     * @param dim  向量维度（需与查询时一致）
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
            throw new IllegalStateException("没有可写入向量表的切片（向量为空或维度不符）");
        }

        jdbcTemplate.execute("TRUNCATE TABLE " + TABLE);
        jdbcTemplate.batchUpdate(
                "INSERT INTO " + TABLE
                        + " (chunk_id, doc_id, title, category, source, chunk_no, content, embedding, norm)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?::real[], ?)",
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
                    float[] normalized = normalize(doc.embedding());
                    ps.setString(8, toArrayLiteral(normalized));
                    ps.setFloat(9, (float) norm(doc.embedding()));
                });
        log.info("[A-08] 向量表 {} 重建完成，共 {} 个切片向量（PostgreSQL 原生数组）", TABLE, valid.size());
    }

    /**
     * 精确余弦检索：向量已归一化，点积即相似度。
     *
     * @param queryVector 查询向量
     * @param limit       返回条数
     * @return 命中的切片（按相似度降序）
     */
    public List<KnowledgeDocument> search(float[] queryVector, int limit) {
        if (queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        String literal = toArrayLiteral(normalize(queryVector));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT chunk_id, doc_id, title, category, source, chunk_no, content, score FROM ("
                        + "  SELECT chunk_id, doc_id, title, category, source, chunk_no, content,"
                        + "         (SELECT COALESCE(sum(e * q), 0)"
                        + "            FROM unnest(embedding, ?::real[]) AS t(e, q)) AS score"
                        + "    FROM " + TABLE
                        + ") t ORDER BY score DESC LIMIT ?",
                literal, limit);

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

    /** L2 归一化；零向量原样返回 */
    private float[] normalize(float[] vector) {
        double norm = norm(vector);
        if (norm <= 1e-12) {
            return vector;
        }
        float[] out = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            out[i] = (float) (vector[i] / norm);
        }
        return out;
    }

    private double norm(float[] vector) {
        double sum = 0;
        for (float v : vector) {
            sum += (double) v * v;
        }
        return Math.sqrt(sum);
    }

    /** float[] → PostgreSQL real[] 文本字面量：{0.1,0.2,...} */
    private String toArrayLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 8);
        sb.append('{');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append('}');
        return sb.toString();
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
