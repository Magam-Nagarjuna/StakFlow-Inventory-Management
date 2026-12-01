package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.SaleCreateRequest;
import com.stakflow.dto.SaleItemRequest;
import com.stakflow.dto.SaleItemResponse;
import com.stakflow.dto.SaleResponse;
import com.stakflow.entity.Product;
import com.stakflow.entity.Sale;
import com.stakflow.entity.SaleItem;
import com.stakflow.entity.StockMovement;
import com.stakflow.entity.User;
import com.stakflow.enums.AuditAction;
import com.stakflow.enums.MovementType;
import com.stakflow.enums.UserRole;
import com.stakflow.exception.BusinessConflictException;
import com.stakflow.exception.InsufficientStockException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.SaleRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.security.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SaleService {

    private static final DateTimeFormatter REF_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final SaleRepository saleRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final AuditLogService auditLogService;
    private final IdempotencySupport idempotencySupport;
    private final CurrentUserService currentUserService;

    public SaleService(
            SaleRepository saleRepository,
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository,
            AuditLogService auditLogService,
            IdempotencySupport idempotencySupport,
            CurrentUserService currentUserService
    ) {
        this.saleRepository = saleRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.auditLogService = auditLogService;
        this.idempotencySupport = idempotencySupport;
        this.currentUserService = currentUserService;
    }

    public SaleResponse create(SaleCreateRequest request, String headerIdempotencyKey) {
        String idempotencyKey = idempotencySupport.resolveKey(headerIdempotencyKey, request.idempotencyKey());
        String requestHash = computeRequestHash(request);

        return idempotencySupport.execute(
                idempotencyKey,
                requestHash,
                key -> saleRepository.findWithDetailsByIdempotencyKey(key)
                        .map(s -> new IdempotencySupport.ExistingIdempotentRecord<>(
                                s.getRequestHash(), toDetailedResponse(s))),
                () -> executeCreate(request, idempotencyKey, requestHash)
        );
    }

    private SaleResponse executeCreate(SaleCreateRequest request, String idempotencyKey, String requestHash) {
        List<Long> sortedProductIds = request.items().stream()
                .map(SaleItemRequest::productId)
                .distinct()
                .sorted()
                .toList();

        Map<Long, Product> lockedProducts = productRepository.findAllByIdInForUpdate(sortedProductIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        for (Long productId : sortedProductIds) {
            Product p = lockedProducts.get(productId);
            if (p == null) {
                throw new ResourceNotFoundException("Product not found with id: " + productId);
            }
            if (!p.isActive()) {
                throw new BusinessConflictException("Cannot sell inactive product SKU '" + p.getSku() + "'");
            }
        }

        User actor = currentUserService.getCurrentUserOrNull();

        Sale sale = new Sale();
        sale.setReferenceNumber(generateReferenceNumber());
        sale.setCustomerName(trimToNull(request.customerName()));
        sale.setSaleDate(request.saleDate() != null ? request.saleDate() : LocalDateTime.now());
        sale.setCreatedBy(actor);
        sale.setIdempotencyKey(idempotencyKey);
        sale.setRequestHash(requestHash);

        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<StockMovement> movements = new ArrayList<>();

        for (SaleItemRequest itemReq : request.items()) {
            if (itemReq.quantity() == null || itemReq.quantity() <= 0) {
                throw new IllegalArgumentException("Sale item quantity must be greater than zero");
            }

            Product product = lockedProducts.get(itemReq.productId());
            int previousStock = product.getStockQuantity();
            if (previousStock < itemReq.quantity()) {
                throw new InsufficientStockException(
                        "Insufficient stock for product SKU '" + product.getSku()
                                + "': available=" + previousStock + ", requested=" + itemReq.quantity());
            }

            int currentStock = previousStock - itemReq.quantity();
            product.setStockQuantity(currentStock);

            BigDecimal unitPrice = product.getSellingPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal costSnapshot = product.getCostPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(itemReq.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(subtotal);

            SaleItem item = new SaleItem();
            item.setProduct(product);
            item.setQuantity(itemReq.quantity());
            item.setUnitPrice(unitPrice);
            item.setUnitCostSnapshot(costSnapshot);
            item.setSubtotal(subtotal);
            sale.addItem(item);

            StockMovement movement = new StockMovement();
            movement.setProduct(product);
            movement.setMovementType(MovementType.SALE_OUT);
            movement.setQuantity(itemReq.quantity());
            movement.setPreviousStock(previousStock);
            movement.setCurrentStock(currentStock);
            movement.setReferenceNumber(sale.getReferenceNumber());
            movement.setReason("Sale stock out" + (sale.getCustomerName() != null ? " to " + sale.getCustomerName() : ""));
            movement.setCreatedBy(actor);
            movements.add(movement);
        }

        sale.setTotalAmount(totalAmount);
        productRepository.saveAll(lockedProducts.values());
        Sale saved = saleRepository.saveAndFlush(sale);
        stockMovementRepository.saveAll(movements);

        auditLogService.log(AuditAction.SALE_CREATED, "SALE", saved.getId(),
                "Created sale " + saved.getReferenceNumber() + ", total=" + saved.getTotalAmount()
                        + ", items=" + saved.getItems().size());

        return toDetailedResponse(saved);
    }

    @Transactional(readOnly = true)
    public SaleResponse getById(Long id) {
        Sale sale = saleRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Sale not found with id: " + id));
        return toDetailedResponse(sale);
    }

    @Transactional(readOnly = true)
    public PagedResponse<SaleResponse> search(
            String search,
            LocalDateTime startDate,
            LocalDateTime endDate,
            Pageable pageable
    ) {
        Specification<Sale> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("referenceNumber")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("customerName"), "")), pattern)
                ));
            }
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("saleDate"), startDate));
            }
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("saleDate"), endDate));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<SaleResponse> page = saleRepository.findAll(spec, pageable)
                .map(this::toSummaryResponse);
        return PagedResponse.from(page);
    }

    private String computeRequestHash(SaleCreateRequest request) {
        String customer = request.customerName() != null ? request.customerName().trim() : "";
        String itemsCanonical = request.items().stream()
                .map(i -> i.productId() + ":" + i.quantity())
                .collect(Collectors.joining(","));
        return idempotencySupport.sha256("SALE|" + customer + "|" + itemsCanonical);
    }

    private SaleResponse toDetailedResponse(Sale sale) {
        boolean includeCost = currentUserService.getAuthenticatedPrincipal()
                .map(p -> p.getRole() == UserRole.ADMIN)
                .orElse(false);

        List<SaleItemResponse> itemResponses = sale.getItems().stream()
                .map(item -> new SaleItemResponse(
                        item.getId(),
                        item.getProduct().getId(),
                        item.getProduct().getSku(),
                        item.getProduct().getName(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        includeCost ? item.getUnitCostSnapshot() : null,
                        item.getSubtotal()
                ))
                .toList();

        return new SaleResponse(
                sale.getId(),
                sale.getReferenceNumber(),
                sale.getCustomerName(),
                sale.getTotalAmount(),
                sale.getSaleDate(),
                sale.getCreatedBy() != null ? sale.getCreatedBy().getId() : null,
                sale.getIdempotencyKey(),
                itemResponses
        );
    }

    private SaleResponse toSummaryResponse(Sale sale) {
        return new SaleResponse(
                sale.getId(),
                sale.getReferenceNumber(),
                sale.getCustomerName(),
                sale.getTotalAmount(),
                sale.getSaleDate(),
                sale.getCreatedBy() != null ? sale.getCreatedBy().getId() : null,
                sale.getIdempotencyKey(),
                List.of()
        );
    }

    private String generateReferenceNumber() {
        String datePart = LocalDate.now().format(REF_DATE_FORMAT);
        String randomPart = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "SAL-" + datePart + "-" + randomPart;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
