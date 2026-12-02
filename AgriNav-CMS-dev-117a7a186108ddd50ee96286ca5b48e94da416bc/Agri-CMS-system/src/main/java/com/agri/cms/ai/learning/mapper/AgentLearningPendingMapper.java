package com.agri.cms.ai.learning.mapper;

import com.agri.cms.ai.learning.AgentLearningPending;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * RAG 自学习待学习记录 Mapper，路由到 PostgreSQL 业务库。
 *
 * @author agrinav
 */
@DS("pg")
public interface AgentLearningPendingMapper extends BaseMapper<AgentLearningPending> {
}
