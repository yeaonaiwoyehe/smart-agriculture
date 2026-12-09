package com.agri.cms.ai.conversation.mapper;

import com.agri.cms.ai.conversation.AgentConversation;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 智能体会话 Mapper（A-10），路由到 PostgreSQL 业务库。
 *
 * @author agrinav
 */
public interface AgentConversationMapper extends BaseMapper<AgentConversation> {

    /**
     * 每轮问答结束后刷新会话的活跃时间与消息条数。
     *
     * 之前只在新建会话时写 last_message_time，导致左侧列表永远按建会话时间排序，
     * 刚聊过的会话也不会浮到最前。
     *
     * @param id   会话 ID
     * @param time 本次消息时间
     * @return 影响行数
     */
    @Update("update agent_conversation "
            + "   set last_message_time = #{time}, "
            + "       message_count = coalesce(message_count, 0) + 1 "
            + " where id = #{id}")
    int touch(@Param("id") Long id, @Param("time") LocalDateTime time);
}
