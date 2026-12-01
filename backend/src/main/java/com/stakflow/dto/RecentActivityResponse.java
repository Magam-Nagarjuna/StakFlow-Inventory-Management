package com.stakflow.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RecentActivityResponse(
        String activityType,
        String referenceNumber,
        String title,
        String detail,
        BigDecimal amount,
        LocalDateTime timestamp
) {
}
