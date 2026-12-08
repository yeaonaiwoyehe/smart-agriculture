package com.agri.cms.system.domain.vo;

import java.math.BigDecimal;

public record PlotWorkOrderRow(String id, BigDecimal effectiveArea, String status, String operatorName) { }
