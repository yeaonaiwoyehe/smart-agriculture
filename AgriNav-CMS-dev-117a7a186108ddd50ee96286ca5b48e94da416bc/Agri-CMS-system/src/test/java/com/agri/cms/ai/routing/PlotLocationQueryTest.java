package com.agri.cms.ai.routing;

import com.agri.cms.ai.agent.AiFarmWorkCreateService;
import com.agri.cms.ai.conversation.AgentConversation;
import com.agri.cms.ai.conversation.ConversationService;
import com.agri.cms.ai.guard.AiScopeGuard;
import com.agri.cms.ai.intent.IntentRecognitionService;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.core.domain.model.LoginUser;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.mapper.BoundaryAccessMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class PlotLocationQueryTest {
    private static final String SCHOOL = "河北师范大学";
    private final LandPlotMapper plots = mock(LandPlotMapper.class);
    private final WorkDispatchMapper dispatches = mock(WorkDispatchMapper.class);
    private final BoundaryAccessMapper boundaryAccess = mock(BoundaryAccessMapper.class);
    private final PlotLocationQuery query = new PlotLocationQuery(plots, dispatches, boundaryAccess);

    @BeforeClass
    public static void initMybatisMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "plot-location");
        TableInfoHelper.initTableInfo(assistant, LandPlot.class);
        TableInfoHelper.initTableInfo(assistant, WorkDispatch.class);
    }

    @Before
    public void signIn() {
        SysRole role = new SysRole();
        role.setRoleKey("operator");
        SysUser user = new SysUser(42L);
        user.setUserName("test-operator");
        user.setRoles(List.of(role));
        LoginUser login = new LoginUser(42L, 10L, user, Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, List.of()));
        AiSideContext.set(AiSideContext.APP);
    }

    @After
    public void signOut() {
        AiSideContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    public void appAnswersLocationBeforeScopeAndIntentClassification() {
        when(plots.selectList(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<LandPlot> filter = invocation.getArgument(0);
            assertTrue(filter.getSqlSegment().contains("is_deleted ="));
            assertTrue(filter.getParamNameValuePairs().containsValue(SCHOOL));
            return List.of(plot(1L, "河北省石家庄市裕华区"));
        });
        when(boundaryAccess.canRead(1L, "42", "test-operator")).thenReturn(true);
        ConversationService conversations = mock(ConversationService.class);
        AgentConversation conversation = new AgentConversation();
        conversation.setId(1L);
        String question = SCHOOL + "在哪里？";
        when(conversations.getOrCreateConversation(null, question, AiSideContext.APP)).thenReturn(conversation);
        IntentRecognitionService intent = mock(IntentRecognitionService.class);
        QuestionRoutingService routing = new QuestionRoutingService(intent, null, null, null,
                conversations, null, null, null, mock(AiFarmWorkCreateService.class), null,
                query, new AiScopeGuard(), null, null);

        RoutedAnswer answer = routing.route(question, AiSideContext.APP);
        assertTrue(answer.answer().contains("河北省石家庄市裕华区"));
        assertEquals("数据来源：业务系统", answer.source());
        verifyNoInteractions(intent);
    }

    @Test
    public void explicitPlotQuestionDoesNotExposeAnotherAccountsAddress() {
        when(plots.selectList(any())).thenReturn(List.of(plot(2L, "其他账号的地址")));
        assertNull(query.answer(SCHOOL + "在哪里？"));
        assertTrue(query.answer(SCHOOL + "这个地块在哪？").answer().contains("没有查到"));
    }

    @Test
    public void returnsAssignedPlotAndReportsMissingAddress() {
        when(plots.selectList(any())).thenReturn(List.of(plot(3L, "")));
        when(dispatches.exists(any())).thenReturn(true);
        String answer = query.answer("查一下「河北师范大学」的位置").answer();
        assertTrue(answer.contains("暂未登记地址"));
    }

    @Test
    public void otherQuestionsKeepTheirExistingRoute() {
        assertNull(query.answer("今天有哪些任务？"));
        assertNull(query.answer("河北师范大学在哪里，有哪些专业？"));
        verifyNoInteractions(plots);
    }

    private static LandPlot plot(long id, String address) {
        LandPlot plot = new LandPlot();
        plot.setId(id);
        plot.setLandName(SCHOOL);
        plot.setAddress(address);
        return plot;
    }
}
