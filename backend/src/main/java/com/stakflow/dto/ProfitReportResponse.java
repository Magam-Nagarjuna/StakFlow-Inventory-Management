package com.stakflow.dto;

import java.math.BigDecimal;

public record ProfitReportResponse(
        BigDecimal totalRevenue,
        BigDecimal totalCostOfGoodsSold,
        BigDecimal totalGrossProfit,
        BigDecimal grossMarginPercent,
        String profitDefinition,
        PagedResponse<ProfitReportItemResponse> items
) {
}
