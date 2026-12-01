package com.stakflow.dto;

import java.math.BigDecimal;

public record ProfitReportItemResponse(
        Long productId,
        String sku,
        String name,
        long unitsSold,
        BigDecimal salesRevenue,
        BigDecimal costOfGoodsSold,
        BigDecimal grossProfit,
        BigDecimal grossMarginPercent
) {
}
