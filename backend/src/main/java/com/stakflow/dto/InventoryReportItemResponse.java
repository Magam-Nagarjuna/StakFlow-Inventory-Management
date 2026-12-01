package com.stakflow.dto;

import com.stakflow.enums.StockStatus;
import java.math.BigDecimal;

public record InventoryReportItemResponse(
        Long productId,
        String sku,
        String name,
        String categoryName,
        Integer stockQuantity,
        Integer reorderLevel,
        String unit,
        BigDecimal sellingPrice,
        BigDecimal costPrice,
        BigDecimal costValuation,
        StockStatus stockStatus
) {
}
