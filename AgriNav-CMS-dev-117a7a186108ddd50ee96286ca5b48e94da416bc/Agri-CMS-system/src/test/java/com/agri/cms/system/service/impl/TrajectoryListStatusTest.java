package com.agri.cms.system.service.impl;

import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.vo.SortMessage;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** 直接捕获旧查询入口的 SQL 条件，防止把已完成状态误当成已删除。 */
public class TrajectoryListStatusTest {
    @Test public void bothLegacyListsKeepCompletedRecordsAndExcludeOnlyDeleted() throws Exception {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),"status-test"),TrajectoryInfo.class);
        var mapper=mock(TrajectoryInfoMapper.class);var seen=new ArrayList<String>();
        when(mapper.selectPage(any(Page.class),any())).thenAnswer(call->{
            LambdaQueryWrapper<TrajectoryInfo> filter=call.getArgument(1);
            String sql=filter.getSqlSegment();assertTrue(sql.contains("status IS NULL"));assertTrue(sql.contains("status <>"));
            assertTrue(filter.getParamNameValuePairs().containsValue(2));assertFalse(sql.contains("status ="));seen.add(sql);
            return new Page<TrajectoryInfo>(1,10,0);
        });
        var service=new TrajectoryPointsServiceImpl();var field=TrajectoryPointsServiceImpl.class.getDeclaredField("trajectoryInfoMapper");field.setAccessible(true);field.set(service,mapper);
        service.queryAll("15888888888",1,10);service.queryByConditions(new SortMessage(),"15888888888",1,10);assertEquals(2,seen.size());
    }

    @Test
    public void plotHistoryUsesOneBoundedMetadataQueryScopedToTheUsersTerminal() throws Exception {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "plot-history"), TrajectoryInfo.class);
        var mapper = mock(TrajectoryInfoMapper.class);
        long plotId = 2130116000000000123L;
        String terminal = "15500000000";
        when(mapper.selectPage(any(Page.class), any())).thenAnswer(call -> {
            Page<TrajectoryInfo> page = call.getArgument(0);
            LambdaQueryWrapper<TrajectoryInfo> filter = call.getArgument(1);
            String sql = filter.getSqlSegment();
            assertTrue(sql.contains("plot_id ="));
            assertTrue(sql.contains("phone_number ="));
            assertTrue(sql.contains("status IS NULL"));
            assertTrue(filter.getParamNameValuePairs().containsValue(plotId));
            assertTrue(filter.getParamNameValuePairs().containsValue(terminal));
            assertEquals("trajectory_info_id,area,status", filter.getSqlSelect());
            assertEquals(2, page.getCurrent());
            assertEquals(20, page.getSize());
            var order = new TrajectoryInfo();
            order.setTrajectoryInfoId("WO-TEST");
            order.setArea(new BigDecimal("12.34"));
            order.setStatus((short) 1);
            page.setTotal(21);
            page.setRecords(List.of(order));
            return page;
        });
        var service = new TrajectoryPointsServiceImpl();
        var dependency = TrajectoryPointsServiceImpl.class.getDeclaredField("trajectoryInfoMapper");
        dependency.setAccessible(true);
        dependency.set(service, mapper);
        var result = service.listPlotWorkOrders(plotId, terminal, "测试机手", 2, 20);
        assertEquals(21, result.getTotal());
        assertEquals("WO-TEST", result.getRecords().get(0).id());
        assertEquals("已完成", result.getRecords().get(0).status());
        assertEquals(new BigDecimal("12.34"), result.getRecords().get(0).effectiveArea());
        verify(mapper).selectPage(any(Page.class), any());
        verifyNoMoreInteractions(mapper);
    }
}
