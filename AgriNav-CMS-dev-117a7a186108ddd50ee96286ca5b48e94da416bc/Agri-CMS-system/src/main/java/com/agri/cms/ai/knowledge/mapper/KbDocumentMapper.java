package com.agri.cms.ai.knowledge.mapper;

import com.agri.cms.ai.knowledge.KbDocument;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Select;

/**
 * 制度文档知识表 Mapper（B-18），路由到 PostgreSQL 业务库。
 *
 * @author agrinav
 */
public interface KbDocumentMapper extends BaseMapper<KbDocument> {

    /** 上传文档自动编号：沿用 KB-001 起的数字序列（排除 KB-AL-* 自学习编号）。 */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(doc_id FROM 4) AS INTEGER)), 0) + 1 "
            + "FROM public.kb_document WHERE doc_id ~ '^KB-[0-9]+$'")
    int nextKbNumber();

    /** 新文档排在现有文档之后。 */
    @Select("SELECT COALESCE(MAX(sort_order), 0) + 10 FROM public.kb_document")
    int nextSortOrder();
}
