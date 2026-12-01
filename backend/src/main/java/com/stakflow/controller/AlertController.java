package com.stakflow.controller;

import com.stakflow.dto.StockAlertsSummaryResponse;
import com.stakflow.enums.StockStatus;
import com.stakflow.service.AlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/alerts")
@PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
@Tag(name = "Stock Alerts", description = "Derived real-time low-stock and out-of-stock alerts")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping
    @Operation(summary = "Get derived low-stock and out-of-stock alerts for active products")
    public ResponseEntity<StockAlertsSummaryResponse> getAlerts(
            @RequestParam(required = false) StockStatus severity,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(alertService.getAlerts(severity, pageable));
    }
}
