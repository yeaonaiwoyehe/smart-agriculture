package com.agri.cms.system.service.impl;
import com.agri.cms.ai.agent.WorkOrderService;
import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.ai.agent.mapper.WorkOrderGeoMapper;
import com.agri.cms.ai.tool.ReceiptGenerator;
import com.agri.cms.system.domain.*;
import com.agri.cms.system.mapper.*;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.TimeZone;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
public class WorkOrderBoundaryIntegrationTest {
    private final TrajectoryInfoMapper orders=mock(TrajectoryInfoMapper.class);
    private final WorkOrderGeoMapper geo=mock(WorkOrderGeoMapper.class);
    private final LandPlotMapper plots=mock(LandPlotMapper.class);
    private final FieldWorkMapper types=mock(FieldWorkMapper.class);
    private final FarmWorkLandPlotMapper farmWorkPlots=mock(FarmWorkLandPlotMapper.class);
    private final ReceiptGenerator receipts=mock(ReceiptGenerator.class);
    // 任务绑定/完工释放依赖的 Mapper：边界测试不涉及，给 mock 即可
    private final AgentTaskClaimMapper claims=mock(AgentTaskClaimMapper.class);
    private final FarmWorkInfoMapper works=mock(FarmWorkInfoMapper.class);
    private final com.agri.cms.system.mapper.WorkDispatchMapper dispatches=mock(com.agri.cms.system.mapper.WorkDispatchMapper.class);
    private final WorkOrderService service=new WorkOrderService(orders,geo,plots,types,farmWorkPlots,receipts,claims,works,dispatches);
    @Before public void setup(){LandPlot plot=new LandPlot();plot.setId(1L);plot.setLandName("测试田");when(plots.lockForWork(1L)).thenReturn(plot);when(types.selectById(4001L)).thenReturn(new FieldWork());when(receipts.next()).thenReturn("TEST-RECEIPT");}
    @Test public void boundaryLocationStartsWorkWithoutFalseWarning(){when(geo.countPointInside(1L,114d,38d)).thenReturn(1);var result=service.startWork(1L,4001L,300,null,114d,38d,"42","15888888888");assertTrue(result.success());assertNull(result.boundaryWarning());verify(orders).insert(any(TrajectoryInfo.class));}
    @Test public void outsideWarningDoesNotChangeExistingStartPolicy(){when(geo.countPointInside(1L,114d,38d)).thenReturn(0);var result=service.startWork(1L,4001L,300,null,114d,38d,"42","15888888888");assertTrue(result.success());assertTrue(result.boundaryWarning().contains("超界"));}
    @Test public void missingBoundaryIsExplicitlyUnverifiedRatherThanOutside(){when(geo.countPointInside(1L,114d,38d)).thenThrow(new IllegalArgumentException("bad boundary"));var result=service.startWork(1L,4001L,300,null,114d,38d,"42","15888888888");assertTrue(result.success());assertTrue(result.boundaryWarning().contains("未确认"));}
    @Test public void badOrPartialCoordinatesNeverCreateOrUpdateAnOrder(){assertFalse(service.startWork(1L,4001L,300,null,Double.NaN,38d,"42","15888888888").success());assertFalse(service.endWork("WO-TEST",114d,null,"42").success());verifyNoInteractions(orders,geo,plots,types);}
    @Test public void endingInsideKeepsOriginalOrderAndCompletionStatus(){var order=new TrajectoryInfo();order.setTrajectoryInfoId("WO-TEST");order.setCreatedBy("42");order.setPlotId(1L);order.setStatus((short)0);order.setStartTime(LocalDateTime.now().minusHours(1));when(orders.selectById("WO-TEST")).thenReturn(order);when(geo.countPointInside(1L,114d,38d)).thenReturn(1);var result=service.endWork("WO-TEST",114d,38d,"42");assertTrue(result.success());assertEquals("WO-TEST",result.workOrderId());assertEquals(Short.valueOf((short)1),order.getStatus());assertNull(order.getArea());verify(orders).updateById(order);}
    @Test public void optionalCoordinatesRemainOptional(){assertTrue(service.startWork(1L,4001L,300,null,null,null,"42","15888888888").success());verifyNoInteractions(geo);}

    @Test
    public void startAndEndUseShanghaiTimeWithUtcServer() {
        TimeZone previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            ZoneId shanghai = ZoneId.of("Asia/Shanghai");
            Instant before = Instant.now();
            var started = service.startWork(1L, 4001L, 300, null, null, null, "42", "15888888888");
            assertTrue(started.success());
            var inserted = ArgumentCaptor.forClass(TrajectoryInfo.class);
            verify(orders).insert(inserted.capture());
            TrajectoryInfo order = inserted.getValue();
            when(orders.selectById(started.workOrderId())).thenReturn(order);
            assertTrue(service.endWork(started.workOrderId(), null, null, "42").success());
            Instant after = Instant.now();
            assertEquals(order.getCreatedTime(), order.getStartTime());
            assertTrue(started.workOrderId().startsWith("WO-" +
                    order.getStartTime().format(DateTimeFormatter.BASIC_ISO_DATE) + "-"));
            for (LocalDateTime local : List.of(order.getStartTime(), order.getEndTime())) {
                Instant recorded = local.atZone(shanghai).toInstant();
                assertFalse(recorded.isBefore(before));
                assertFalse(recorded.isAfter(after));
            }
        } finally {
            TimeZone.setDefault(previous);
        }
    }
}
