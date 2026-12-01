package com.stakflow.dto;

import com.stakflow.enums.StockStatus;

public record StockAlertResponse(
        Long productId,
        String sku,
        String name,
        Long categoryId,
        String categoryName,
        Integer stockQuantity,
        Integer reorderLevel,
        String unit,
        StockStatus severity
) {
}
