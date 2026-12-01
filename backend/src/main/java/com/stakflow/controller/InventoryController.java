package com.stakflow.controller;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.ProductResponse;
import com.stakflow.dto.StockAdjustmentRequest;
import com.stakflow.dto.StockMovementResponse;
import com.stakflow.enums.StockStatus;
import com.stakflow.service.StockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inventory")
@Tag(name = "Inventory", description = "Query current inventory levels and perform manual stock adjustments")
public class InventoryController {

    private final StockService stockService;

    public InventoryController(StockService stockService) {
        this.stockService = stockService;
    }

    @GetMapping
    @Operation(summary = "Get current active inventory levels")
    public ResponseEntity<PagedResponse<ProductResponse>> getCurrentInventory(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) StockStatus stockStatus,
            @ParameterObject @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(stockService.getCurrentInventory(search, categoryId, stockStatus, pageable));
    }

    @GetMapping("/low-stock")
    @Operation(summary = "Get active products at or below reorder level")
    public ResponseEntity<PagedResponse<ProductResponse>> getLowStockProducts(
            @ParameterObject @PageableDefault(size = 20, sort = "stockQuantity", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(stockService.getLowStockProducts(pageable));
    }

    @GetMapping("/out-of-stock")
    @Operation(summary = "Get active out-of-stock products")
    public ResponseEntity<PagedResponse<ProductResponse>> getOutOfStockProducts(
            @ParameterObject @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(stockService.getOutOfStockProducts(pageable));
    }

    @PostMapping("/adjustments")
    @Operation(summary = "Perform a manual stock adjustment")
    public ResponseEntity<StockMovementResponse> adjustStock(
            @Valid @RequestBody StockAdjustmentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(stockService.adjustStock(request, idempotencyKey));
    }
}
