package com.stakflow.dto;

import java.math.BigDecimal;

public record PurchaseReportSummaryResponse(
        long totalOrders,
        BigDecimal totalExpenditure,
        PagedResponse<PurchaseResponse> purchases
) {
}
