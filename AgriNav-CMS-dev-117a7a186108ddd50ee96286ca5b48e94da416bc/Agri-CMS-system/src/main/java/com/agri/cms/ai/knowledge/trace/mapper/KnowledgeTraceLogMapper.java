package com.agri.cms.ai.knowledge.trace.mapper;

import com.agri.cms.ai.knowledge.trace.KnowledgeTraceLog;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * 知识问答检索追溯 Mapper，路由到 PostgreSQL 业务库。
 *
 * @author agrinav
 */
@DS("pg")
public interface KnowledgeTraceLogMapper extends BaseMapper<KnowledgeTraceLog> {
}
