package com.agri.cms.web.controller.ai;

import com.agri.cms.ai.conversation.AgentConversation;
import com.agri.cms.ai.conversation.AgentConversationMessage;
import com.agri.cms.ai.conversation.mapper.AgentConversationMapper;
import com.agri.cms.ai.conversation.mapper.AgentConversationMessageMapper;
import com.agri.cms.common.core.controller.BaseController;
import com.agri.cms.common.core.domain.AjaxResult;
import com.agri.cms.common.core.page.TableDataInfo;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.service.DataScopeService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能体会话留存查询接口（A-10）。
 *
 * 提供会话分页列表与会话详情（含全部消息，按时间排序），
 * 支持按用户、所属端与时间范围过滤。查询需登录，并按数据范围限制：
 * 全量角色看全部、队长看本片区、其余角色仅本人，不能枚举他人会话。
 *
 * @author agrinav
 */
@RestController
@RequestMapping("/agent/conversation")
@Tag(name = "智能体会话留存")
public class ConversationController extends BaseController {

    private final AgentConversationMapper conversationMapper;
    private final AgentConversationMessageMapper messageMapper;
    private final DataScopeService dataScopeService;

    public ConversationController(AgentConversationMapper conversationMapper,
                                  AgentConversationMessageMapper messageMapper,
                                  DataScopeService dataScopeService) {
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.dataScopeService = dataScopeService;
    }

    @Operation(summary = "分页查询会话列表")
    @GetMapping("/list")
    public TableDataInfo list(AgentConversation query,
                              @RequestParam(required = false) String beginTime,
                              @RequestParam(required = false) String endTime) {
        QueryWrapper<AgentConversation> wrapper = new QueryWrapper<>();
        wrapper.eq(query.getUserName() != null, "user_name", query.getUserName());
        wrapper.like(query.getNickName() != null, "nick_name", query.getNickName());
        wrapper.eq(query.getSide() != null, "side", query.getSide());
        wrapper.ge(beginTime != null, "create_time", beginTime);
        wrapper.le(endTime != null, "create_time", endTime);
        applyScope(wrapper);
        wrapper.orderByDesc("last_message_time");

        startPage();
        List<AgentConversation> list = conversationMapper.selectList(wrapper);
        return getDataTable(list);
    }

    @Operation(summary = "分页查询我的历史会话")
    @GetMapping("/my")
    public TableDataInfo myList(@RequestParam(required = false) String side) {
        QueryWrapper<AgentConversation> wrapper = new QueryWrapper<>();
        // 强制按当前登录用户过滤，避免通过参数查看他人会话
        wrapper.eq("user_id", String.valueOf(SecurityUtils.getUserId()));
        wrapper.eq(side != null && !side.isBlank(), "side", side);
        wrapper.orderByDesc("last_message_time");

        startPage();
        List<AgentConversation> list = conversationMapper.selectList(wrapper);
        return getDataTable(list);
    }

    @Operation(summary = "查询我的会话详情（含全部消息）")
    @GetMapping("/my/{id}")
    public AjaxResult myInfo(@PathVariable Long id) {
        AgentConversation conversation = conversationMapper.selectById(id);
        if (conversation == null) {
            return AjaxResult.error("会话不存在或已被清理");
        }
        if (!String.valueOf(SecurityUtils.getUserId()).equals(conversation.getUserId())) {
            return AjaxResult.error("无权查看该会话");
        }
        return AjaxResult.success("操作成功", buildDetail(id, conversation));
    }

    @Operation(summary = "查询会话详情（含全部消息）")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        AgentConversation conversation = conversationMapper.selectById(id);
        if (conversation == null) {
            return AjaxResult.error("会话不存在或已被清理");
        }
        assertCanRead(conversation);
        return AjaxResult.success("操作成功", buildDetail(id, conversation));
    }

    @Operation(summary = "重命名会话")
    @PutMapping("/{id}")
    public AjaxResult rename(@PathVariable Long id, @RequestBody Map<String, String> body) {
        AgentConversation conversation = conversationMapper.selectById(id);
        if (conversation == null) {
            return AjaxResult.error("会话不存在或已被清理");
        }
        assertCanWrite(conversation);
        String title = body == null ? null : body.get("title");
        title = title == null ? "" : title.trim();
        if (title.isEmpty()) {
            return AjaxResult.error("会话标题不能为空");
        }
        if (title.length() > 60) {
            title = title.substring(0, 60);
        }
        AgentConversation update = new AgentConversation();
        update.setId(id);
        update.setTitle(title);
        conversationMapper.updateById(update);
        return AjaxResult.success("已重命名");
    }

    @Operation(summary = "删除会话（含全部消息）")
    @DeleteMapping("/{id}")
    public AjaxResult remove(@PathVariable Long id) {
        AgentConversation conversation = conversationMapper.selectById(id);
        if (conversation == null) {
            return AjaxResult.error("会话不存在或已被清理");
        }
        assertCanWrite(conversation);
        // 消息表按会话级联清理，避免留下孤儿记录
        messageMapper.delete(new QueryWrapper<AgentConversationMessage>().eq("conversation_id", id));
        conversationMapper.deleteById(id);
        return AjaxResult.success("已删除");
    }

    private Map<String, Object> buildDetail(Long id, AgentConversation conversation) {
        QueryWrapper<AgentConversationMessage> wrapper = new QueryWrapper<>();
        wrapper.eq("conversation_id", id).orderByAsc("create_time").orderByAsc("id");
        List<AgentConversationMessage> messages = messageMapper.selectList(wrapper);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conversation", conversation);
        data.put("messages", messages);
        return data;
    }

    /**
     * 会话数据范围：全量角色不加条件；队长限本片区用户；其余角色仅本人。
     */
    private void applyScope(QueryWrapper<AgentConversation> wrapper) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> userIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            if (userIds.isEmpty()) {
                wrapper.eq("user_id", "-1");
            } else {
                wrapper.in("user_id", userIds);
            }
            return;
        }
        wrapper.eq("user_id", String.valueOf(scope.getUserId()));
    }

    /**
     * 写操作权限：超级管理员可操作任意会话；其他角色只能改自己的会话。
     */
    private void assertCanWrite(AgentConversation conversation) {
        if (SecurityUtils.isAdmin(SecurityUtils.getUserId())) {
            return;
        }
        if (!String.valueOf(SecurityUtils.getUserId()).equals(conversation.getUserId())) {
            throw new ServiceException("只能操作自己的会话", 403);
        }
    }


    /**
     * 会话详情所有权：全量角色放行；队长限本片区；其余角色仅本人。
     */
    private void assertCanRead(AgentConversation conversation) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (dataScopeService.listUserIdsByDept(scope.getDeptId()).contains(conversation.getUserId())) {
                return;
            }
            throw new ServiceException("无权查看其他片区的会话", 403);
        }
        if (!String.valueOf(scope.getUserId()).equals(conversation.getUserId())) {
            throw new ServiceException("无权查看该会话", 403);
        }
    }
}
