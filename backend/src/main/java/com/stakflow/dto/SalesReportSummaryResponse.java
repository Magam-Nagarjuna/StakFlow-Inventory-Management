package com.stakflow.dto;

import java.math.BigDecimal;

public record SalesReportSummaryResponse(
        long totalOrders,
        BigDecimal totalRevenue,
        PagedResponse<SaleResponse> sales
) {
}
