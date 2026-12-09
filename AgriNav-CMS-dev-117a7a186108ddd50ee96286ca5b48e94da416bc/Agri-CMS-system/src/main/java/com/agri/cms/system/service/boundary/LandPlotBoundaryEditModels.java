package com.agri.cms.system.service.boundary;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class LandPlotBoundaryEditModels {
    private LandPlotBoundaryEditModels() { }

    public record Source(String name, String geometry, String revision, BigDecimal areaMu) { }
    public record Request(String revision, List<List<List<Double>>> coordinates) { }
    public record Candidate(String geometry, BigDecimal areaMu, boolean exclusionsCovered, boolean changed,
                            double longitude, double latitude) { }
    public record Preview(String revision, String geometry, BigDecimal originalAreaMu, BigDecimal areaMu) { }
    public record Version(String id, String geometry, BigDecimal areaMu, String changedBy, LocalDateTime changedAt) { }
}
