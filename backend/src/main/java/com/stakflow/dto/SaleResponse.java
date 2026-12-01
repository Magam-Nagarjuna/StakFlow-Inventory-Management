package com.stakflow.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record SaleResponse(
        Long id,
        String referenceNumber,
        String customerName,
        BigDecimal totalAmount,
        LocalDateTime saleDate,
        Long createdById,
        String idempotencyKey,
        List<SaleItemResponse> items
) {
}
