package com.stakflow.controller;

import com.stakflow.dto.InventoryReportSummaryResponse;
import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.ProfitReportResponse;
import com.stakflow.dto.PurchaseReportSummaryResponse;
import com.stakflow.dto.SalesReportSummaryResponse;
import com.stakflow.dto.StockMovementResponse;
import com.stakflow.enums.MovementType;
import com.stakflow.enums.StockStatus;
import com.stakflow.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports", description = "Operational and financial reports with CSV export")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/sales")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Get paginated sales report with date-range filtering")
    public ResponseEntity<SalesReportSummaryResponse> getSalesReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String search,
            @ParameterObject @PageableDefault(size = 20, sort = "saleDate", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(reportService.getSalesReport(startDate, endDate, search, pageable));
    }

    @GetMapping("/sales/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Export sales report as CSV")
    public ResponseEntity<byte[]> exportSalesCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String search
    ) {
        return csvResponse("stakflow-sales-report.csv", reportService.exportSalesCsv(startDate, endDate, search));
    }

    @GetMapping("/purchases")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Get paginated purchase report with date-range filtering")
    public ResponseEntity<PurchaseReportSummaryResponse> getPurchaseReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long supplierId,
            @ParameterObject @PageableDefault(size = 20, sort = "purchaseDate", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(reportService.getPurchaseReport(startDate, endDate, supplierId, pageable));
    }

    @GetMapping("/purchases/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Export purchase report as CSV")
    public ResponseEntity<byte[]> exportPurchasesCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long supplierId
    ) {
        return csvResponse("stakflow-purchases-report.csv",
                reportService.exportPurchasesCsv(startDate, endDate, supplierId));
    }

    @GetMapping("/inventory")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Get paginated current inventory report")
    public ResponseEntity<InventoryReportSummaryResponse> getInventoryReport(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) StockStatus stockStatus,
            @ParameterObject @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(reportService.getInventoryReport(categoryId, stockStatus, pageable));
    }

    @GetMapping("/inventory/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Export current inventory report as CSV")
    public ResponseEntity<byte[]> exportInventoryCsv(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) StockStatus stockStatus
    ) {
        return csvResponse("stakflow-inventory-report.csv", reportService.exportInventoryCsv(categoryId, stockStatus));
    }

    @GetMapping("/profit")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get gross profit report using historical SaleItem cost snapshots (ADMIN only)")
    public ResponseEntity<ProfitReportResponse> getProfitReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(reportService.getProfitReport(startDate, endDate, pageable));
    }

    @GetMapping("/profit/export")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Export gross profit report as CSV (ADMIN only)")
    public ResponseEntity<byte[]> exportProfitCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return csvResponse("stakflow-gross-profit-report.csv", reportService.exportProfitCsv(startDate, endDate));
    }

    @GetMapping("/stock-movements")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Get paginated stock movement report with date-range filtering")
    public ResponseEntity<PagedResponse<StockMovementResponse>> getStockMovementReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) String direction,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(reportService.getStockMovementReport(
                startDate, endDate, productId, movementType, direction, pageable));
    }

    @GetMapping("/stock-movements/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    @Operation(summary = "Export stock movement report as CSV")
    public ResponseEntity<byte[]> exportStockMovementsCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) String direction
    ) {
        return csvResponse("stakflow-stock-movements-report.csv",
                reportService.exportStockMovementsCsv(startDate, endDate, productId, movementType, direction));
    }

    private ResponseEntity<byte[]> csvResponse(String filename, String content) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).body(content.getBytes(StandardCharsets.UTF_8));
    }
}
