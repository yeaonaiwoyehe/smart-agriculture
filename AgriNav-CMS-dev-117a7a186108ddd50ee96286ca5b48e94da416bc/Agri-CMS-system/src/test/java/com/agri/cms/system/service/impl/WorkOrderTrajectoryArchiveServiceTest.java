package com.agri.cms.system.service.impl;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.EffectivePointBuffer;
import com.agri.cms.system.domain.TrajectoryInfo;
import com.agri.cms.system.domain.TrajectoryPoints;
import com.agri.cms.system.mapper.EffectivePointBufferMapper;
import com.agri.cms.system.mapper.TrajectoryInfoMapper;
import com.agri.cms.system.mapper.TrajectoryPlaybackMapper;
import com.agri.cms.system.mapper.TrajectoryPointsMapper;
import com.agri.cms.system.service.accounting.TrajectoryAccountingService;
import com.agri.cms.system.service.accounting.WorkOrderTrajectoryArchiveService;
import com.agri.cms.system.service.boundary.BoundaryQueryService;
import com.agri.cms.system.service.playback.PlaybackModels;
import com.agri.cms.system.service.playback.RawPlaybackReader;
import com.agri.cms.system.service.playback.TrajectoryPlaybackService;
import org.junit.Before;
import org.junit.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class WorkOrderTrajectoryArchiveServiceTest {
    private static final String ID = "WO-20261202-TEST";
    private static final String PHONE = "15888888888";
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 2, 16, 0);
    private static final LocalDateTime END = START.plusMinutes(5);
    private static final BigDecimal EXPECTED_AREA = new BigDecimal("0.4500");
    private static final BigDecimal STORED_AREA = new BigDecimal("0.45");
    private final BoundaryQueryService.Actor actor = new BoundaryQueryService.Actor(42, PHONE, false);
    private final TrajectoryInfo order = new TrajectoryInfo();
    private final TrajectoryInfoMapper orders = mock(TrajectoryInfoMapper.class);
    private final EffectivePointBufferMapper buffer = mock(EffectivePointBufferMapper.class);
    private final TrajectoryPointsMapper points = mock(TrajectoryPointsMapper.class);
    private final TrajectoryPlaybackMapper archives = mock(TrajectoryPlaybackMapper.class);
    private final BoundaryQueryService boundaries = mock(BoundaryQueryService.class);
    private final TrajectoryPlaybackService playback = new TrajectoryPlaybackService(archives, mock(RawPlaybackReader.class));
    private final TrajectoryPointsServiceImpl storage = new TrajectoryPointsServiceImpl() {
        @Override
        public TrajectoryPointsMapper getBaseMapper() {
            return points;
        }
    };
    private final TrajectoryAccountingService accounting =
            new TrajectoryAccountingService(boundaries, new AreaCalculationServiceImpl(), archives, playback);
    private final WorkOrderTrajectoryArchiveService service =
            new WorkOrderTrajectoryArchiveService(orders, buffer, storage, accounting);

    @Before
    public void prepareOrder() {
        order.setTrajectoryInfoId(ID);
        order.setPhoneNumber(PHONE);
        order.setCreatedBy("42");
        order.setPlotId(1L);
        order.setWidth(300);
        order.setWorkType("4002");
        order.setStartTime(START);
        order.setEndTime(END);
        order.setStatus((short) 1);
        when(orders.lockForArchive(ID)).thenReturn(order);
        when(archives.order(ID)).thenReturn(order);
    }

    @Test
    public void twoPointsCanBeArchivedAndReplayedUnderTheOriginalWorkOrder() throws Exception {
        preparePath();
        when(orders.recordArchivedArea(ID, EXPECTED_AREA)).thenAnswer(invocation -> {
            order.setArea(STORED_AREA);
            return STORED_AREA;
        });
        when(buffer.deleteBatchIds(List.of(7L, 8L))).thenReturn(2);

        var first = service.archive(ID, actor);
        assertEquals(ID, first.trajectoryId());
        assertEquals(STORED_AREA, first.areaMu());
        assertFalse(first.alreadyArchived());

        var query = new PlaybackModels.Query("EFFECTIVE", ID, null, null, null);
        var replay = playback.query(query, new PlaybackModels.Actor(42, PHONE, false));
        assertEquals(2, replay.pointCount());
        assertEquals(ID, replay.tracks().get(0).trajectoryId());
        assertEquals(new WorkOrderTrajectoryArchiveService.Result(ID, STORED_AREA, true), service.archive(ID, actor));

        var writes = inOrder(buffer, points, orders);
        writes.verify(buffer).lockWorkOrderPoints(PHONE, 1L, 4002, 300, START, END,
                TrajectoryAccountingService.MAX_POINTS + 1);
        writes.verify(points).insert(any(TrajectoryPoints.class));
        writes.verify(orders).recordArchivedArea(ID, EXPECTED_AREA);
        writes.verify(buffer).deleteBatchIds(List.of(7L, 8L));
        verifyNoMoreInteractions(buffer);
        verify(points, times(1)).insert(any(TrajectoryPoints.class));
    }

    @Test
    public void missingMatchingPointsDoNotWriteAnArchiveOrArea() {
        assertThrows(ServiceException.class, () -> service.archive(ID, actor));
        verify(points, never()).insert(any(TrajectoryPoints.class));
        verify(orders, never()).recordArchivedArea(anyString(), any());
        verify(buffer, never()).deleteBatchIds(any());
    }

    @Test
    public void failedAreaUpdateDoesNotDeleteTemporaryPoints() throws Exception {
        preparePath();
        assertThrows(ServiceException.class, () -> service.archive(ID, actor));
        verify(orders).recordArchivedArea(ID, EXPECTED_AREA);
        verify(buffer, never()).deleteBatchIds(any());
    }

    @Test
    public void activeAndUnownedOrdersCannotReadOrConsumeTemporaryPoints() {
        order.setStatus((short) 0);
        assertThrows(ServiceException.class, () -> service.archive(ID, actor));
        order.setStatus((short) 1);
        var other = new BoundaryQueryService.Actor(99, "13900000000", false);
        assertEquals(Integer.valueOf(403),
                assertThrows(ServiceException.class, () -> service.archive(ID, other)).getCode());
        verifyNoInteractions(buffer, points);
    }

    @Test
    public void liveTrackReturnsTheLatestMatchingPointsInTimeOrderWithoutArchiving() {
        when(orders.selectById(ID)).thenReturn(order);
        var newestFirst = IntStream.iterate(500, i -> i >= 0, i -> i - 1)
                .mapToObj(i -> sample(i, i, START.plusNanos(i * 500_000_000L)))
                .toList();
        when(buffer.recentWorkOrderPoints(PHONE, 1L, 4002, 300, START, END, 501)).thenReturn(newestFirst);

        var result = service.liveTrack(ID, actor);

        assertTrue(result.truncated());
        assertEquals(500, result.points().size());
        long firstTimestamp = START.toInstant(ZoneOffset.ofHours(8)).toEpochMilli();
        assertEquals(firstTimestamp + 500, result.points().get(0).timestamp());
        assertEquals(firstTimestamp + 250_000, result.points().get(499).timestamp());
        verify(buffer).recentWorkOrderPoints(PHONE, 1L, 4002, 300, START, END, 501);
        verifyNoMoreInteractions(buffer);
        verifyNoInteractions(points);
    }

    @Test
    public void liveTrackDeniesOtherUsersEvenWhenThePhoneMatches() {
        when(orders.selectById(ID)).thenReturn(order);
        var other = new BoundaryQueryService.Actor(99, PHONE, false);

        assertEquals(Integer.valueOf(403),
                assertThrows(ServiceException.class, () -> service.liveTrack(ID, other)).getCode());
        verifyNoInteractions(buffer, points);
    }

    private void preparePath() throws Exception {
        when(boundaries.accountingBoundary(1L, actor)).thenReturn(new BoundaryQueryService.AccountingBoundary(
                WidthAccountingTest.box(-10, -10, 210, 10), List.of()));
        when(buffer.lockWorkOrderPoints(PHONE, 1L, 4002, 300, START, END,
                TrajectoryAccountingService.MAX_POINTS + 1))
                .thenReturn(List.of(sample(7L, 0, START), sample(8L, 100, START.plusSeconds(30))));
        when(points.insert(any(TrajectoryPoints.class))).thenAnswer(invocation -> {
            TrajectoryPoints saved = invocation.getArgument(0);
            when(points.selectById(ID)).thenReturn(saved);
            when(archives.archive(ID)).thenReturn(
                    new TrajectoryPlaybackMapper.Archive(saved.getPoints().toString(), saved.getTimes()));
            return 1;
        });
    }

    private EffectivePointBuffer sample(long id, double distance, LocalDateTime time) {
        var coordinate = WidthAccountingTest.point(distance, 0);
        var row = new EffectivePointBuffer();
        row.setId(id);
        row.setLongitude(coordinate.getLongitude());
        row.setLatitude(coordinate.getLatitude());
        row.setDeviceTime(time);
        return row;
    }
}
