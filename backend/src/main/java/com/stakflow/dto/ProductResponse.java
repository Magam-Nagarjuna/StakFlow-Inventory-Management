package com.stakflow.dto;

import com.stakflow.enums.StockStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String description,
        Long categoryId,
        String categoryName,
        BigDecimal costPrice,
        BigDecimal sellingPrice,
        Integer stockQuantity,
        Integer reorderLevel,
        String unit,
        boolean active,
        StockStatus stockStatus,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
