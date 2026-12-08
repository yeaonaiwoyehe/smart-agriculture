package com.agri.cms.system.service.split;

import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.GeoJsonLandPlotImportMapper;
import com.agri.cms.system.mapper.LandPlotSplitMapper;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import org.junit.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.math.BigDecimal;
import java.util.List;

import static com.agri.cms.system.service.split.LandPlotSplitModels.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class LandPlotSplitServiceTest {
    private final LandPlotSplitMapper mapper = mock(LandPlotSplitMapper.class);
    private final GeoJsonLandPlotImportMapper writer = mock(GeoJsonLandPlotImportMapper.class);
    private final RedisCache redis = mock(RedisCache.class);
    private final LandPlotSplitService service = new LandPlotSplitService(mapper, writer, redis);
    private final Actor actor = new Actor(42, "test", false);
    private final Request request = new Request(new Point(114d, 38d), new Point(114.1, 38.1), "preview");
    private final Source original = new Source("测试田", "{}", "preview", new BigDecimal("6000"));
    private final Piece first = new Piece("{}", "polygon1", new BigDecimal("2400"), 114d, 38d);
    private final Piece second = new Piece("{}", "polygon2", new BigDecimal("3600"), 114.1, 38.1);

    @Test
    public void previewConvertsAreaToMuWithoutWriting() {
        when(mapper.source(7L, "42", false)).thenReturn(original);
        when(mapper.cut(eq(7L), anyString())).thenReturn(List.of(first, second));
        Preview preview = service.preview(7L, request, actor);
        assertEquals(new BigDecimal("9.0000"), preview.originalAreaMu());
        assertEquals(new BigDecimal("3.6000"), preview.parts().get(0).areaMu());
        verifyNoInteractions(writer, redis);
        verify(mapper, never()).retireParent(anyLong(), anyString());
    }

    @Test
    public void lineThatDoesNotSplitCannotBeSaved() {
        when(mapper.source(7L, "42", false)).thenReturn(original);
        when(mapper.cut(eq(7L), anyString())).thenReturn(List.of(first));
        assertThrows(ServiceException.class, () -> service.preview(7L, request, actor));
        verifyNoInteractions(writer, redis);
    }

    @Test
    public void changedBoundaryAndActiveWorkStopBeforeAnyWrites() {
        prepareSave();
        when(mapper.hasOpenWork(7L)).thenReturn(true, false);
        assertThrows(ServiceException.class, () -> service.split(7L, request, actor));
        assertThrows(ServiceException.class, () -> service.split(7L,
                new Request(request.start(), request.end(), "stale"), actor));
        verify(mapper, never()).cut(anyLong(), anyString());
        verify(writer, never()).insertCode(anyString(), anyLong(), anyString());
    }

    @Test
    public void savesBothChildrenBeforeRetiringParentAndUpdatesCacheAfterCommit() {
        prepareSave();
        when(mapper.cut(eq(7L), anyString())).thenReturn(List.of(first, second));
        when(mapper.insertChild(eq(7L), anyLong(), anyString(), any(), eq("42"))).thenReturn(1);
        when(writer.insertCode(anyString(), anyLong(), eq("42"))).thenReturn(1);
        when(writer.insertBoundary(anyLong())).thenReturn(1);
        when(mapper.recordSplit(eq(7L), anyLong(), anyLong(), eq("42"))).thenReturn(1);
        when(mapper.retireParent(7L, "42")).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            Saved saved = service.split(7L, request, actor);
            long firstId = Long.parseLong(saved.children().get(0).id());
            long secondId = Long.parseLong(saved.children().get(1).id());
            assertNotEquals(firstId, secondId);
            var order = inOrder(mapper);
            order.verify(mapper).insertChild(7L, firstId, "-1", first, "42");
            order.verify(mapper).insertChild(7L, secondId, "-2", second, "42");
            order.verify(mapper).recordSplit(7L, firstId, secondId, "42");
            order.verify(mapper).retireParent(7L, "42");
            verifyNoInteractions(redis);
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
            verify(redis).deleteCacheGeoValue(anyString(), eq(7L));
            verify(redis, times(2)).setCacheGeoValue(anyString(), any(), anyLong());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void prepareSave() {
        when(mapper.source(7L, "42", true)).thenReturn(original);
        when(mapper.hasSplitTable()).thenReturn(true);
        when(writer.hasCodeTable()).thenReturn(true);
    }
}
