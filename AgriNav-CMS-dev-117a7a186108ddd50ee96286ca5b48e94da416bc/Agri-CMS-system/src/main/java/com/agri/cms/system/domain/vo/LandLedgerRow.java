package com.agri.cms.system.domain.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.math.BigDecimal;

public record LandLedgerRow(
        @JsonSerialize(using = ToStringSerializer.class) Long id,
        String landName, String landType, Float landArea, String address,
        String boundary, String centerPoint, String plotCode,
        String village, String district, String crop, String grade, BigDecimal price, String status, boolean demo) {
}
