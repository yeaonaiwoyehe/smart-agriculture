package com.agri.cms.ai.routing;

import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.ai.tool.ToolConversation;
import com.agri.cms.common.constant.Constants;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.mapper.BoundaryAccessMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 按地块名称回答位置问题，地址取自当前账号可查看的业务记录。 */
@Service
public class PlotLocationQuery {

    private static final String NAME = "([^，。！？；、,!?;\\r\\n]{1,80}?)";
    private static final String PUNCTUATION = "[？?。！!]*";
    private static final String INTRO = "(?:(?:请问|请帮我查一下|帮我查一下|帮我查|查一下)[，,]?)?\\s*";
    private static final Pattern QUESTION = Pattern.compile(INTRO + NAME
            + "(?:在哪儿|在哪里|在哪|在什么地方|位于哪里|位于何处|怎么走|怎么去"
            + "|的?(?:具体)?(?:地址|位置)(?:是什么|在哪儿|在哪里|在哪))"
            + "(?:[呀啊呢])?\\s*" + PUNCTUATION);
    private static final Pattern LOOKUP = Pattern.compile(
            "(?:请帮我查一下|帮我查一下|帮我查|查一下|查询|查看)\\s*" + NAME
                    + "的?(?:地址|位置)\\s*" + PUNCTUATION);
    private static final Pattern PLOT_SUFFIX = Pattern.compile("(?:这[个块]|那[个块])?地块$");
    private static final Pattern QUOTED_NAME = Pattern.compile("^[“「『\"'《]|[”」』\"'》]$");

    private final LandPlotMapper plots;
    private final WorkDispatchMapper dispatches;
    private final BoundaryAccessMapper boundaryAccess;

    public PlotLocationQuery(LandPlotMapper plots, WorkDispatchMapper dispatches,
                             BoundaryAccessMapper boundaryAccess) {
        this.plots = plots;
        this.dispatches = dispatches;
        this.boundaryAccess = boundaryAccess;
    }

    /** 未命中可见地块且用户未明确问地块时，交还原有问答路由。 */
    public RoutedAnswer answer(String message) {
        Matcher matcher = QUESTION.matcher(message.strip());
        if (!matcher.matches()) {
            matcher = LOOKUP.matcher(message.strip());
            if (!matcher.matches()) {
                return null;
            }
        }
        String mentioned = matcher.group(1).strip();
        String name = unquote(mentioned);
        String withoutSuffix = unquote(PLOT_SUFFIX.matcher(name).replaceFirst("").strip());
        boolean explicitPlot = !name.equals(withoutSuffix);
        if (withoutSuffix.isEmpty()) {
            return reply("你想查哪块地？可以告诉我任务详情里显示的地块名称。");
        }

        LoginScope scope = LoginScope.current();
        String userId = scope.getUserId().toString();
        Set<String> names = new LinkedHashSet<>();
        names.add(name);
        names.add(withoutSuffix);
        Set<String> addresses = new LinkedHashSet<>();
        boolean found = false;
        for (LandPlot plot : plots.selectList(Wrappers.<LandPlot>lambdaQuery()
                .select(LandPlot::getId, LandPlot::getLandName, LandPlot::getAddress,
                        LandPlot::getDeptId, LandPlot::getCreateBy)
                .eq(LandPlot::getIsDeleted, Constants.NOT_DELETED)
                .in(LandPlot::getLandName, names)
                .orderByAsc(LandPlot::getLandName, LandPlot::getId))) {
            if (!canRead(plot, scope, userId)) {
                continue;
            }
            found = true;
            if (plot.getAddress() != null && !plot.getAddress().isBlank()) {
                addresses.add(plot.getAddress().strip());
            }
        }
        if (!found) {
            return explicitPlot ? reply("当前账号的地块记录里没有查到「" + withoutSuffix + "」。"
                    + "可以核对任务详情里的地块名称。") : null;
        }
        if (addresses.isEmpty()) {
            return reply("找到了「" + withoutSuffix + "」地块，地块档案里暂未登记地址。");
        }
        if (addresses.size() == 1) {
            return reply("「" + withoutSuffix + "」地块的登记地址是**" + addresses.iterator().next() + "**。");
        }
        return reply("「" + withoutSuffix + "」对应多个地块地址，请按你的任务确认。\n\n- "
                + String.join("\n- ", addresses));
    }

    private boolean canRead(LandPlot plot, LoginScope scope, String userId) {
        boolean adminSide = AiSideContext.ADMIN.equals(AiSideContext.get());
        if (adminSide && scope.isFullScope()) {
            return true;
        }
        if (adminSide && scope.isTeamLeader()) {
            return plot.getDeptId() != null && plot.getDeptId().equals(scope.getDeptId());
        }
        if (userId.equals(plot.getCreateBy())) {
            return true;
        }
        // 派单覆盖已领和已完工的任务。较早的任务可能只有当前机手的作业轨迹。
        return dispatches.exists(Wrappers.<WorkDispatch>lambdaQuery()
                .eq(WorkDispatch::getPlotId, plot.getId())
                .eq(WorkDispatch::getAssigneeId, userId)
                .in(WorkDispatch::getStatus, WorkDispatch.STATUS_DISPATCHED,
                        WorkDispatch.STATUS_ACCEPTED, WorkDispatch.STATUS_COMPLETED))
                || boundaryAccess.canRead(plot.getId(), userId, SecurityUtils.getUsername());
    }

    private static String unquote(String name) {
        return QUOTED_NAME.matcher(name).replaceAll("").strip();
    }

    private static RoutedAnswer reply(String answer) {
        return RoutedAnswer.fromTool(ToolConversation.reply(answer).withTool("query_plot_location", "{}"));
    }
}
