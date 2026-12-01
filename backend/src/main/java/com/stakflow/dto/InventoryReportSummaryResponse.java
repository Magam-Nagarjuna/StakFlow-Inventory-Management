package com.stakflow.dto;

import java.math.BigDecimal;

public record InventoryReportSummaryResponse(
        long totalActiveProducts,
        long totalStockQuantity,
        BigDecimal totalCostValuation,
        String inventoryValuationMethod,
        long lowStockCount,
        long outOfStockCount,
        boolean costRestricted,
        PagedResponse<InventoryReportItemResponse> items
) {
}
