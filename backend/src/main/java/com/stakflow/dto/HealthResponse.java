package com.stakflow.dto;

import java.time.LocalDateTime;

public record HealthResponse(
        String status,
        String service,
        String database,
        LocalDateTime timestamp
) {
}
