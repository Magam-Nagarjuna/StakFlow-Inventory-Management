package com.stakflow.service;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record AnalyticsDateRange(LocalDateTime start, LocalDateTime endExclusive) {

    private static final LocalDateTime MIN_BOUND = LocalDateTime.of(1970, 1, 1, 0, 0);
    private static final LocalDateTime MAX_BOUND = LocalDateTime.of(9999, 12, 31, 23, 59, 59);

    public static AnalyticsDateRange from(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("startDate must not be after endDate");
        }
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : MIN_BOUND;
        LocalDateTime endExclusive = endDate != null ? endDate.plusDays(1).atStartOfDay() : MAX_BOUND;
        return new AnalyticsDateRange(start, endExclusive);
    }
}
