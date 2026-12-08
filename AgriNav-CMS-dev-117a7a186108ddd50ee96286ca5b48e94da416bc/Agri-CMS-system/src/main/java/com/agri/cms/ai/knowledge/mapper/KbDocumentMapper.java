package com.agri.cms.ai.knowledge.mapper;

import com.agri.cms.ai.knowledge.KbDocument;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * 制度文档知识表 Mapper（B-18），路由到 PostgreSQL 业务库。
 *
 * @author agrinav
 */
@DS("pg")
public interface KbDocumentMapper extends BaseMapper<KbDocument> {
}
