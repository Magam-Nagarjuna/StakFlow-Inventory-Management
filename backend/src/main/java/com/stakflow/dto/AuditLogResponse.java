package com.stakflow.dto;

import com.stakflow.enums.AuditAction;
import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        Long userId,
        String userEmail,
        AuditAction action,
        String entityType,
        Long entityId,
        String details,
        LocalDateTime createdAt
) {
}
