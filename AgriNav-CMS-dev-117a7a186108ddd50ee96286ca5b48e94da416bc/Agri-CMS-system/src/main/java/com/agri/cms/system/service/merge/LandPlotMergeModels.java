package com.agri.cms.system.service.merge;

import java.math.BigDecimal;
import java.util.List;

public final class LandPlotMergeModels {
    private LandPlotMergeModels() { }
    public record Request(List<Long> ids, String name, String revision) { }
    public record Calculation(String revision, String originals, String geometry, String wkt,
                              BigDecimal originalAreaM2, BigDecimal areaM2,
                              double longitude, double latitude, boolean adjacent, boolean compatible) { }
    public record Preview(String revision, String originals, String geometry,
                          BigDecimal originalAreaMu, BigDecimal areaMu) { }
    public record Saved(String id, String code, BigDecimal areaMu) { }
    public record History(String sourceId, String snapshot, String createdBy, String createdAt) { }
}
