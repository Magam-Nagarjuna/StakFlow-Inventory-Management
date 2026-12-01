package com.stakflow.dto;

import java.math.BigDecimal;

public record CategoryDistributionResponse(
        Long categoryId,
        String categoryName,
        long productCount,
        long totalStockQuantity,
        BigDecimal inventoryValuation
) {
}
