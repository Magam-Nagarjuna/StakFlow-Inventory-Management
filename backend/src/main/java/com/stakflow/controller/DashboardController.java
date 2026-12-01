package com.stakflow.controller;

import com.stakflow.dto.CategoryDistributionResponse;
import com.stakflow.dto.DashboardSummaryResponse;
import com.stakflow.dto.PurchaseTrendPointResponse;
import com.stakflow.dto.RecentActivityResponse;
import com.stakflow.dto.SalesTrendPointResponse;
import com.stakflow.dto.TopProductResponse;
import com.stakflow.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
@Tag(name = "Dashboard", description = "Aggregated inventory, sales, purchase, and profit analytics")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Get aggregated dashboard KPI summary")
    public ResponseEntity<DashboardSummaryResponse> getSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(dashboardService.getSummary(startDate, endDate));
    }

    @GetMapping("/sales-trend")
    @Operation(summary = "Get daily sales revenue and gross profit trend")
    public ResponseEntity<List<SalesTrendPointResponse>> getSalesTrend(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(dashboardService.getSalesTrend(startDate, endDate));
    }

    @GetMapping("/purchase-trend")
    @Operation(summary = "Get daily purchase expenditure trend")
    public ResponseEntity<List<PurchaseTrendPointResponse>> getPurchaseTrend(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(dashboardService.getPurchaseTrend(startDate, endDate));
    }

    @GetMapping("/category-distribution")
    @Operation(summary = "Get active product counts, stock quantities, and valuations by category")
    public ResponseEntity<List<CategoryDistributionResponse>> getCategoryDistribution() {
        return ResponseEntity.ok(dashboardService.getCategoryDistribution());
    }

    @GetMapping("/top-products")
    @Operation(summary = "Get top-selling products by units sold and revenue")
    public ResponseEntity<List<TopProductResponse>> getTopProducts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "5") int limit
    ) {
        return ResponseEntity.ok(dashboardService.getTopProducts(startDate, endDate, limit));
    }

    @GetMapping("/recent-activity")
    @Operation(summary = "Get recent purchases, sales, and stock movements")
    public ResponseEntity<List<RecentActivityResponse>> getRecentActivity(
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(dashboardService.getRecentActivity(limit));
    }
}
