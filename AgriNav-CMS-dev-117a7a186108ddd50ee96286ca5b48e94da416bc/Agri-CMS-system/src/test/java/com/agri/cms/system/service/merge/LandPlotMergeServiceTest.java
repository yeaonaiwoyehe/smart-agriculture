package com.agri.cms.system.service.merge;

import com.agri.cms.common.core.redis.RedisCache;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.GeoJsonLandPlotImportMapper;
import com.agri.cms.system.mapper.LandPlotMergeMapper;
import com.agri.cms.system.mapper.LandPlotSplitMapper;
import com.agri.cms.system.service.boundary.BoundaryQueryService.Actor;
import com.agri.cms.system.service.split.LandPlotSplitModels.Source;
import org.junit.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.math.BigDecimal;
import java.util.List;
import static com.agri.cms.system.service.merge.LandPlotMergeModels.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class LandPlotMergeServiceTest {
    private final LandPlotMergeMapper mapper = mock(LandPlotMergeMapper.class);
    private final LandPlotSplitMapper plots = mock(LandPlotSplitMapper.class);
    private final GeoJsonLandPlotImportMapper writer = mock(GeoJsonLandPlotImportMapper.class);
    private final RedisCache redis = mock(RedisCache.class);
    private final LandPlotMergeService service = new LandPlotMergeService(mapper, plots, writer, redis);
    private final Actor actor = new Actor(42, "test", false);
    private final Request request = new Request(List.of(2L, 1L), "合并田", "revision");

    private Calculation calculation(boolean adjacent, boolean compatible) {
        return new Calculation("revision", "[]", "{}", "POLYGON EMPTY",
                new BigDecimal("6000"), new BigDecimal("6000"), 114, 38, adjacent, compatible);
    }

    private void sources(boolean lock) {
        when(plots.source(anyLong(), eq("42"), eq(lock)))
                .thenReturn(new Source("田", "{}", "revision", new BigDecimal("3000")));
        when(mapper.calculate(1, 2, false)).thenReturn(calculation(true, true));
    }

    @Test
    public void previewChecksAccessAndDoesNotWrite() {
        sources(false);
        var result = service.preview(request, actor);
        assertEquals(new BigDecimal("9.0000"), result.areaMu());
        assertEquals("revision", result.revision());
        verify(plots).source(1, "42", false);
        verify(plots).source(2, "42", false);
        verifyNoInteractions(writer, redis);
        verify(mapper, never()).recordSource(anyLong(), anyLong(), anyString());
    }

    @Test
    public void gapCornerOverlapAndAttributeConflictsRejectPreview() {
        sources(false);
        when(mapper.calculate(1, 2, false)).thenReturn(calculation(false, true), calculation(true, false));
        assertThrows(ServiceException.class, () -> service.preview(request, actor));
        assertThrows(ServiceException.class, () -> service.preview(request, actor));
        verifyNoInteractions(writer, redis);
    }

    @Test
    public void unauthorizedAndDuplicateIdsAreRejected() {
        assertThrows(ServiceException.class, () -> service.preview(request, actor));
        assertThrows(ServiceException.class, () -> service.preview(new Request(List.of(1L, 1L), "田", null), actor));
        verify(mapper, never()).calculate(anyLong(), anyLong(), anyBoolean());
    }

    @Test
    public void activeWorkOrStalePreviewStopsBeforeInserting() {
        sources(true);
        when(mapper.hasTable()).thenReturn(true);
        when(writer.hasCodeTable()).thenReturn(true);
        when(plots.hasOpenWork(1)).thenReturn(true, false);
        assertThrows(ServiceException.class, () -> service.merge(request, actor));
        assertThrows(ServiceException.class, () -> service.merge(new Request(request.ids(), "田", "stale"), actor));
        verify(mapper, never()).insertMerged(anyLong(), anyLong(), anyString(), any(), anyString(), anyBoolean());
    }

    @Test
    public void failureDuringSaveDoesNotRetireSourcePlotsOrRefreshCache() {
        sources(true);
        when(mapper.hasTable()).thenReturn(true);
        when(writer.hasCodeTable()).thenReturn(true);
        assertThrows(ServiceException.class, () -> service.merge(request, actor));
        verify(plots, never()).retireParent(anyLong(), anyString());
        verifyNoInteractions(redis);
    }

    @Test
    public void successfulSaveLocksInOrderPreservesLineageAndRefreshesOnlyAfterCommit() {
        sources(true);
        when(mapper.hasTable()).thenReturn(true);
        when(writer.hasCodeTable()).thenReturn(true);
        when(mapper.insertMerged(eq(1L), anyLong(), eq("合并田"), any(), eq("42"), eq(false))).thenReturn(1);
        when(writer.insertCode(anyString(), anyLong(), eq("42"))).thenReturn(1);
        when(writer.insertBoundary(anyLong())).thenReturn(1);
        when(mapper.recordSource(anyLong(), anyLong(), eq("42"))).thenReturn(1);
        when(plots.retireParent(anyLong(), eq("42"))).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            var result = service.merge(request, actor);
            long id = Long.parseLong(result.id());
            var order = inOrder(plots, mapper);
            order.verify(plots).source(1, "42", true);
            order.verify(plots).source(2, "42", true);
            order.verify(mapper).recordSource(1, id, "42");
            order.verify(plots).retireParent(1, "42");
            order.verify(mapper).recordSource(2, id, "42");
            order.verify(plots).retireParent(2, "42");
            assertEquals("DK-" + id, result.code());
            verifyNoInteractions(redis);
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
            verify(redis).setCacheGeoValue(anyString(), any(), eq(id));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
