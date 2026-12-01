package com.stakflow.dto;

import com.stakflow.enums.AdjustmentType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockAdjustmentRequest(
        @NotNull(message = "Product ID is required")
        Long productId,

        @NotNull(message = "Adjustment type is required")
        AdjustmentType adjustmentType,

        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be greater than zero")
        Integer quantity,

        @NotBlank(message = "Reason is required for manual stock adjustments")
        @Size(max = 500, message = "Reason must not exceed 500 characters")
        String reason,

        @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
        String idempotencyKey
) {
}
