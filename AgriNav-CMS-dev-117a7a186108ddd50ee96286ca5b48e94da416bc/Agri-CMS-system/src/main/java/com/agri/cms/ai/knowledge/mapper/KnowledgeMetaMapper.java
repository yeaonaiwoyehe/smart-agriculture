package com.agri.cms.ai.knowledge.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 知识文档时效元数据查询。
 *
 * 向量索引里只放正文与向量，不放时效字段；问答命中后按 docId 回查这篇文档的
 * 权威级别（authority）与复核期限（review_due），用于在答案末尾生成
 * "资料截至 X；政策以最新为准；部分资料已过复核期" 这类声明。
 *
 * 这样做的原因：避免为了几个元数据字段去改 ES 映射并全量重建索引，
 * 命中切片最多 4 篇，回查成本可以忽略。
 *
 * @author agrinav
 */
@Mapper
public interface KnowledgeMetaMapper {

    /** 按文档编号批量查询时效元数据（命中数量很少，直接用 IN 查询） */
    @Select("<script>"
            + "select doc_id as \"docId\", authority, "
            + "       effective_date as \"effectiveDate\", review_due as \"reviewDue\" "
            + "from kb_document where doc_id in "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    List<Map<String, Object>> selectMeta(@Param("ids") List<String> ids);
}
