package com.stakflow.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record PurchaseResponse(
        Long id,
        String referenceNumber,
        Long supplierId,
        String supplierName,
        BigDecimal totalAmount,
        LocalDateTime purchaseDate,
        Long createdById,
        String idempotencyKey,
        List<PurchaseItemResponse> items
) {
}
