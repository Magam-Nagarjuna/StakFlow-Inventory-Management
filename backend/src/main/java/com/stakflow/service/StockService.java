package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.ProductResponse;
import com.stakflow.dto.StockAdjustmentRequest;
import com.stakflow.dto.StockMovementResponse;
import com.stakflow.entity.Product;
import com.stakflow.entity.StockMovement;
import com.stakflow.enums.AdjustmentType;
import com.stakflow.enums.AuditAction;
import com.stakflow.enums.MovementType;
import com.stakflow.enums.StockStatus;
import com.stakflow.exception.InsufficientStockException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.security.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockService {

    private static final DateTimeFormatter REF_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ProductService productService;
    private final AuditLogService auditLogService;
    private final IdempotencySupport idempotencySupport;
    private final CurrentUserService currentUserService;

    public StockService(
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository,
            ProductService productService,
            AuditLogService auditLogService,
            IdempotencySupport idempotencySupport,
            CurrentUserService currentUserService
    ) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.productService = productService;
        this.auditLogService = auditLogService;
        this.idempotencySupport = idempotencySupport;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getCurrentInventory(
            String search,
            Long categoryId,
            StockStatus stockStatus,
            Pageable pageable
    ) {
        return productService.search(search, categoryId, stockStatus, true, pageable);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getLowStockProducts(Pageable pageable) {
        Page<ProductResponse> page = productRepository.findLowStockProducts(pageable)
                .map(productService::toResponse);
        return PagedResponse.from(page);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getOutOfStockProducts(Pageable pageable) {
        Page<ProductResponse> page = productRepository.findOutOfStockProducts(pageable)
                .map(productService::toResponse);
        return PagedResponse.from(page);
    }

    public StockMovementResponse adjustStock(StockAdjustmentRequest request, String headerIdempotencyKey) {
        String idempotencyKey = idempotencySupport.resolveKey(headerIdempotencyKey, request.idempotencyKey());
        String requestHash = computeRequestHash(request);

        return idempotencySupport.execute(
                idempotencyKey,
                requestHash,
                key -> stockMovementRepository.findWithDetailsByIdempotencyKey(key)
                        .map(m -> new IdempotencySupport.ExistingIdempotentRecord<>(
                                m.getRequestHash(), toMovementResponse(m))),
                () -> executeAdjust(request, idempotencyKey, requestHash)
        );
    }

    private StockMovementResponse executeAdjust(
            StockAdjustmentRequest request,
            String idempotencyKey,
            String requestHash
    ) {
        if (request.quantity() == null || request.quantity() <= 0) {
            throw new IllegalArgumentException("Adjustment quantity must be greater than zero");
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new IllegalArgumentException("Reason is required for manual stock adjustments");
        }

        Product product = productRepository.findByIdForUpdate(request.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + request.productId()));

        int previousStock = product.getStockQuantity();
        int newStock;
        MovementType movementType;

        if (request.adjustmentType() == AdjustmentType.INCREASE) {
            newStock = previousStock + request.quantity();
            movementType = MovementType.ADJUSTMENT_IN;
        } else {
            if (previousStock < request.quantity()) {
                throw new InsufficientStockException(
                        "Cannot decrease stock below zero for SKU '" + product.getSku()
                                + "': available=" + previousStock + ", requestedDecrease=" + request.quantity());
            }
            newStock = previousStock - request.quantity();
            movementType = MovementType.ADJUSTMENT_OUT;
        }

        product.setStockQuantity(newStock);
        productRepository.save(product);

        String referenceNumber = "ADJ-" + LocalDate.now().format(REF_DATE_FORMAT) + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();

        StockMovement movement = new StockMovement();
        movement.setProduct(product);
        movement.setMovementType(movementType);
        movement.setQuantity(request.quantity());
        movement.setPreviousStock(previousStock);
        movement.setCurrentStock(newStock);
        movement.setReferenceNumber(referenceNumber);
        movement.setReason(request.reason().trim());
        movement.setIdempotencyKey(idempotencyKey);
        movement.setRequestHash(requestHash);
        movement.setCreatedBy(currentUserService.getCurrentUserOrNull());
        StockMovement saved = stockMovementRepository.saveAndFlush(movement);

        auditLogService.log(AuditAction.STOCK_ADJUSTED, "PRODUCT", product.getId(),
                "Manual stock adjustment " + movementType + " qty=" + request.quantity()
                        + " (" + previousStock + " -> " + newStock + "), reason='" + movement.getReason() + "'");

        return toMovementResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<StockMovementResponse> getMovements(
            Long productId,
            MovementType movementType,
            String direction,
            LocalDateTime startDate,
            LocalDateTime endDate,
            Pageable pageable
    ) {
        Specification<StockMovement> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (productId != null) {
                predicates.add(cb.equal(root.get("product").get("id"), productId));
            }
            if (movementType != null) {
                predicates.add(cb.equal(root.get("movementType"), movementType));
            }
            if (direction != null && !direction.isBlank()) {
                String dir = direction.trim().toUpperCase();
                if ("IN".equals(dir)) {
                    predicates.add(root.get("movementType").in(MovementType.PURCHASE_IN, MovementType.ADJUSTMENT_IN));
                } else if ("OUT".equals(dir)) {
                    predicates.add(root.get("movementType").in(MovementType.SALE_OUT, MovementType.ADJUSTMENT_OUT));
                } else {
                    throw new IllegalArgumentException("Invalid movement direction filter: " + direction + " (use IN or OUT)");
                }
            }
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), startDate));
            }
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), endDate));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<StockMovementResponse> page = stockMovementRepository.findAll(spec, pageable)
                .map(this::toMovementResponse);
        return PagedResponse.from(page);
    }

    private String computeRequestHash(StockAdjustmentRequest request) {
        String reason = request.reason() != null ? request.reason().trim() : "";
        return idempotencySupport.sha256(
                "ADJUST|" + request.productId() + "|" + request.adjustmentType() + "|" + request.quantity() + "|" + reason);
    }

    private StockMovementResponse toMovementResponse(StockMovement movement) {
        return new StockMovementResponse(
                movement.getId(),
                movement.getProduct().getId(),
                movement.getProduct().getSku(),
                movement.getProduct().getName(),
                movement.getMovementType(),
                movement.getQuantity(),
                movement.getPreviousStock(),
                movement.getCurrentStock(),
                movement.getReferenceNumber(),
                movement.getReason(),
                movement.getCreatedBy() != null ? movement.getCreatedBy().getId() : null,
                movement.getCreatedAt()
        );
    }
}
