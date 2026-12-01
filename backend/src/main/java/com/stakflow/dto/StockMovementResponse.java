package com.stakflow.dto;

import com.stakflow.enums.MovementType;
import java.time.LocalDateTime;

public record StockMovementResponse(
        Long id,
        Long productId,
        String productSku,
        String productName,
        MovementType movementType,
        Integer quantity,
        Integer previousStock,
        Integer currentStock,
        String referenceNumber,
        String reason,
        Long createdById,
        LocalDateTime createdAt
) {
}
