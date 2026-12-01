package com.stakflow.dto;

public record StockAlertsSummaryResponse(
        long outOfStockCount,
        long lowStockCount,
        long totalAlerts,
        PagedResponse<StockAlertResponse> alerts
) {
}
