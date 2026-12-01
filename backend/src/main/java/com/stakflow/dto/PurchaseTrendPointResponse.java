package com.stakflow.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PurchaseTrendPointResponse(
        LocalDate date,
        BigDecimal expenditure,
        long orderCount
) {
}
