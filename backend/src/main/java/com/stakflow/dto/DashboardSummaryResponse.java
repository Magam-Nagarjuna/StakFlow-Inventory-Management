package com.stakflow.dto;

import java.math.BigDecimal;
import java.util.List;

public record DashboardSummaryResponse(
        long totalActiveProducts,
        long totalStockQuantity,
        BigDecimal inventoryValuation,
        String inventoryValuationMethod,
        BigDecimal totalSalesRevenue,
        BigDecimal totalPurchaseExpenditure,
        BigDecimal grossProfit,
        String profitDefinition,
        long lowStockCount,
        long outOfStockCount,
        long totalSuppliers,
        boolean costAndProfitRestricted,
        List<StockMovementResponse> recentMovements
) {
}
