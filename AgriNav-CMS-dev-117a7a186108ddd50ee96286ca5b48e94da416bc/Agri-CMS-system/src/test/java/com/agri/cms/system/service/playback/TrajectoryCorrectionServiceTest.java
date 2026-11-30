package com.agri.cms.system.service.playback;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.TrajectoryCorrectionMapper;
import com.agri.cms.system.mapper.TrajectoryCorrectionMapper.Event;
import com.agri.cms.system.mapper.TrajectoryCorrectionMapper.PointState;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.LongStream;

import static com.agri.cms.system.service.playback.PlaybackModels.*;
import static com.agri.cms.system.service.playback.TrajectoryCorrectionService.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class TrajectoryCorrectionServiceTest {
    private final Actor worker = new Actor(42, "15888888888", false);
    private final TrajectoryPlaybackService playback = mock(TrajectoryPlaybackService.class);
    private final TrajectoryCorrectionMapper mapper = mock(TrajectoryCorrectionMapper.class);
    private final TrajectoryCorrectionService service = new TrajectoryCorrectionService(playback, mapper);
    private final Query query = new Query("EFFECTIVE", "WO-1", null, null, null);
    private static final String REQUEST_ID = "123e4567-e89b-42d3-a456-426614174000";
    private static final String TIME = "2026-11-27T08:00:10+08:00";
    private static final Point TARGET = new Point(114.0001, 38, TIME);
    private static final Point FIRST = new Point(114, 38, "2026-11-27T08:00:00+08:00");
    private static final Point END = new Point(114.0002, 38, "2026-11-27T08:00:20+08:00");
    private static final Point OTHER_SEGMENT = new Point(114.0003, 38, "2026-11-27T08:10:00+08:00");

    @Before public void setup() {
        when(mapper.tableAvailable()).thenReturn(true);
        when(mapper.lockOrder("WO-1", false, "42", worker.phone())).thenReturn("WO-1");
        when(playback.query(query, worker)).thenReturn(new Result("EFFECTIVE", "WGS84", "Asia/Shanghai",
                worker.phone(), FIRST.time(), OTHER_SEGMENT.time(), List.of(
                new Track("WO-1", "1", "POSTGIS_ARCHIVE",
                        List.of(List.of(FIRST, TARGET, END), List.of(OTHER_SEGMENT)), 4)), 4, 0, 0, List.of()));
    }

    @Test public void removingMiddlePointRetainsEvidenceAndSplitsWithoutJoiningNeighbours() throws Exception {
        when(mapper.states("WO-1")).thenReturn(List.of(new PointState(key(TARGET), "EXCLUDE")));
        var view = service.review("WO-1", worker);
        assertEquals(1, view.excludedCount());
        assertEquals(Action.EXCLUDE, view.archiveSegments().get(0).get(1).action());
        assertEquals(List.of(List.of(FIRST), List.of(END), List.of(OTHER_SEGMENT)), view.correctedSegments());
    }

    @Test public void markAndRestoreRemainInTheirOriginalSegments() throws Exception {
        when(mapper.states("WO-1")).thenReturn(List.of(new PointState(key(TARGET), "MARK")))
                .thenReturn(List.of(new PointState(key(TARGET), "RESTORE")));
        for (Action expected : List.of(Action.MARK, Action.RESTORE)) {
            var view = service.review("WO-1", worker);
            assertEquals(expected, view.archiveSegments().get(0).get(1).action());
            assertEquals(List.of(List.of(FIRST, TARGET, END), List.of(OTHER_SEGMENT)), view.correctedSegments());
        }
    }

    @Test public void firstOperationAppendsAndItsRetryReturnsSameReceipt() throws Exception {
        Event saved = event("1", "EXCLUDE", "定位跳点");
        when(mapper.event("WO-1", REQUEST_ID)).thenReturn(null, saved, saved);
        var request = request(Action.EXCLUDE, " 定位跳点 ");
        assertEquals(saved, service.apply("WO-1", request, worker));
        assertEquals(saved, service.apply("WO-1", request, worker));
        verify(mapper, times(1)).append("WO-1", REQUEST_ID, key(TARGET), TARGET.longitude(), TARGET.latitude(),
                TIME, "EXCLUDE", "定位跳点", worker.userId());
    }

    @Test public void reusingAnotherOperationIdAndMarkingExcludedPointAreRejected() throws Exception {
        when(mapper.event("WO-1", REQUEST_ID)).thenReturn(event("1", "RESTORE", "复查后恢复"), null);
        when(mapper.currentAction("WO-1", key(TARGET))).thenReturn("EXCLUDE");
        for (Action action : List.of(Action.EXCLUDE, Action.MARK)) {
            var failure = assertThrows(ServiceException.class, () -> service.apply("WO-1", request(action, "定位跳点"), worker));
            assertEquals(Integer.valueOf(409), failure.getCode());
        }
        verify(mapper, never()).append(any(), any(), any(), anyDouble(), anyDouble(), any(), any(), any(), anyLong());
    }

    @Test public void stalePointAndMissingCoordinatesCannotRecordAnOperation() {
        for (PointInput point : List.of(new PointInput(114d, 38d, TIME), new PointInput(null, 38d, TIME))) {
            assertThrows(ServiceException.class, () -> service.apply("WO-1",
                    new Request(REQUEST_ID, Action.EXCLUDE, "定位跳点", point), worker));
        }
        verify(mapper, never()).append(any(), any(), any(), anyDouble(), anyDouble(), any(), any(), any(), anyLong());
    }

    @Test public void orderDenialAndMissingLogTableFailBeforeAnyWrite() {
        doThrow(new ServiceException("作业单不存在或无权访问", 403)).when(playback).requireOrder("WO-2", worker);
        assertEquals(Integer.valueOf(403), assertThrows(ServiceException.class,
                () -> service.apply("WO-2", request(Action.MARK, "待核对"), worker)).getCode());
        verifyNoInteractions(mapper);
        when(mapper.tableAvailable()).thenReturn(false);
        assertEquals(Integer.valueOf(503), assertThrows(ServiceException.class,
                () -> service.apply("WO-1", request(Action.MARK, "待核对"), worker)).getCode());
        verify(mapper, never()).lockOrder(any(), anyBoolean(), any(), any());
    }

    @Test public void historyKeepsPreviousActionsAndUsesExclusiveCursorWithoutReadingArchive() throws Exception {
        Event saved = event("101", "RESTORE", "复查后恢复");
        List<Event> page = LongStream.iterate(101, n -> n - 1).limit(101)
                .mapToObj(id -> new Event(Long.toString(id), saved.requestId(), saved.pointKey(), saved.longitude(),
                        saved.latitude(), saved.pointTime(), saved.action(), saved.reason(), saved.actorId(), saved.createdAt()))
                .toList();
        when(mapper.history("WO-1", Long.MAX_VALUE)).thenReturn(page);
        when(mapper.history("WO-1", 2)).thenReturn(List.of(event("1", "EXCLUDE", "定位跳点")));
        var first = service.history("WO-1", null, worker);
        assertEquals(100, first.events().size());
        assertEquals("2", first.nextBefore());
        var next = service.history("WO-1", 2L, worker);
        assertEquals("EXCLUDE", next.events().get(0).action());
        assertNull(next.nextBefore());
        verify(playback, never()).query(any(), any());
    }

    private static Request request(Action action, String reason) {
        return new Request(REQUEST_ID, action, reason, new PointInput(TARGET.longitude(), TARGET.latitude(), TIME));
    }
    private static Event event(String id, String action, String reason) throws Exception {
        return new Event(id, REQUEST_ID, key(TARGET), TARGET.longitude(), TARGET.latitude(), TIME, action,
                reason, "42", OffsetDateTime.parse(TIME));
    }
    private static String key(Point p) throws Exception {
        String value = p.time() + "|" + Double.toHexString(p.longitude()) + "|" + Double.toHexString(p.latitude());
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
