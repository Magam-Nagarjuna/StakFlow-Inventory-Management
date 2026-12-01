package com.stakflow.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SalesTrendPointResponse(
        LocalDate date,
        BigDecimal revenue,
        BigDecimal grossProfit,
        long orderCount
) {
}
