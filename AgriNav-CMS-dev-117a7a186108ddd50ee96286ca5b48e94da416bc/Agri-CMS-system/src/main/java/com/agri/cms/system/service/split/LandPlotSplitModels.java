package com.agri.cms.system.service.split;

import java.math.BigDecimal;
import java.util.List;

public final class LandPlotSplitModels {
    private LandPlotSplitModels() { }

    public record Point(Double longitude, Double latitude) { }
    public record Request(Point start, Point end, String revision) { }
    public record Source(String name, String geometry, String revision, BigDecimal areaM2) { }
    public record Piece(String geometry, String wkt, BigDecimal areaM2, double longitude, double latitude) { }
    public record Part(String geometry, BigDecimal areaMu) { }
    public record Preview(String revision, BigDecimal originalAreaMu, List<Part> parts) { }
    public record Child(String id, String code, BigDecimal areaMu) { }
    public record Saved(List<Child> children) { }
}
