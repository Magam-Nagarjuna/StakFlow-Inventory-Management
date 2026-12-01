package com.stakflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public record PurchaseCreateRequest(
        @NotNull(message = "Supplier ID is required")
        Long supplierId,

        LocalDateTime purchaseDate,

        @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
        String idempotencyKey,

        @NotEmpty(message = "Purchase must contain at least one item")
        @Valid
        List<PurchaseItemRequest> items
) {
}
