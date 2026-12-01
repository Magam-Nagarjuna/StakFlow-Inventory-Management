package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.PurchaseCreateRequest;
import com.stakflow.dto.PurchaseItemRequest;
import com.stakflow.dto.PurchaseItemResponse;
import com.stakflow.dto.PurchaseResponse;
import com.stakflow.entity.Product;
import com.stakflow.entity.Purchase;
import com.stakflow.entity.PurchaseItem;
import com.stakflow.entity.StockMovement;
import com.stakflow.entity.Supplier;
import com.stakflow.entity.User;
import com.stakflow.enums.AuditAction;
import com.stakflow.enums.MovementType;
import com.stakflow.exception.BusinessConflictException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.PurchaseRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.repository.SupplierRepository;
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
public class PurchaseService {

    private static final DateTimeFormatter REF_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final PurchaseRepository purchaseRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final AuditLogService auditLogService;
    private final IdempotencySupport idempotencySupport;
    private final CurrentUserService currentUserService;

    public PurchaseService(
            PurchaseRepository purchaseRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository,
            AuditLogService auditLogService,
            IdempotencySupport idempotencySupport,
            CurrentUserService currentUserService
    ) {
        this.purchaseRepository = purchaseRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.auditLogService = auditLogService;
        this.idempotencySupport = idempotencySupport;
        this.currentUserService = currentUserService;
    }

    public PurchaseResponse create(PurchaseCreateRequest request, String headerIdempotencyKey) {
        String idempotencyKey = idempotencySupport.resolveKey(headerIdempotencyKey, request.idempotencyKey());
        String requestHash = computeRequestHash(request);

        return idempotencySupport.execute(
                idempotencyKey,
                requestHash,
                key -> purchaseRepository.findWithDetailsByIdempotencyKey(key)
                        .map(p -> new IdempotencySupport.ExistingIdempotentRecord<>(
                                p.getRequestHash(), toDetailedResponse(p))),
                () -> executeCreate(request, idempotencyKey, requestHash)
        );
    }

    private PurchaseResponse executeCreate(PurchaseCreateRequest request, String idempotencyKey, String requestHash) {
        Supplier supplier = supplierRepository.findById(request.supplierId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found with id: " + request.supplierId()));

        List<Long> sortedProductIds = request.items().stream()
                .map(PurchaseItemRequest::productId)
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
                throw new BusinessConflictException("Cannot purchase inactive product SKU '" + p.getSku() + "'");
            }
        }

        User actor = currentUserService.getCurrentUserOrNull();

        Purchase purchase = new Purchase();
        purchase.setReferenceNumber(generateReferenceNumber());
        purchase.setSupplier(supplier);
        purchase.setPurchaseDate(request.purchaseDate() != null ? request.purchaseDate() : LocalDateTime.now());
        purchase.setCreatedBy(actor);
        purchase.setIdempotencyKey(idempotencyKey);
        purchase.setRequestHash(requestHash);

        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<StockMovement> movements = new ArrayList<>();

        for (PurchaseItemRequest itemReq : request.items()) {
            if (itemReq.quantity() == null || itemReq.quantity() <= 0) {
                throw new IllegalArgumentException("Purchase item quantity must be greater than zero");
            }
            if (itemReq.unitCost() == null || itemReq.unitCost().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Purchase unit cost must be non-negative");
            }

            Product product = lockedProducts.get(itemReq.productId());
            BigDecimal unitCost = itemReq.unitCost().setScale(2, RoundingMode.HALF_UP);
            BigDecimal subtotal = unitCost.multiply(BigDecimal.valueOf(itemReq.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(subtotal);

            PurchaseItem item = new PurchaseItem();
            item.setProduct(product);
            item.setQuantity(itemReq.quantity());
            item.setUnitCost(unitCost);
            item.setSubtotal(subtotal);
            purchase.addItem(item);

            int previousStock = product.getStockQuantity();
            int currentStock = previousStock + itemReq.quantity();
            product.setStockQuantity(currentStock);

            StockMovement movement = new StockMovement();
            movement.setProduct(product);
            movement.setMovementType(MovementType.PURCHASE_IN);
            movement.setQuantity(itemReq.quantity());
            movement.setPreviousStock(previousStock);
            movement.setCurrentStock(currentStock);
            movement.setReferenceNumber(purchase.getReferenceNumber());
            movement.setReason("Purchase stock in from supplier " + supplier.getName());
            movement.setCreatedBy(actor);
            movements.add(movement);
        }

        purchase.setTotalAmount(totalAmount);
        productRepository.saveAll(lockedProducts.values());
        Purchase saved = purchaseRepository.saveAndFlush(purchase);
        stockMovementRepository.saveAll(movements);

        auditLogService.log(AuditAction.PURCHASE_CREATED, "PURCHASE", saved.getId(),
                "Created purchase " + saved.getReferenceNumber() + " for supplier '" + supplier.getName()
                        + "', total=" + saved.getTotalAmount() + ", items=" + saved.getItems().size());

        return toDetailedResponse(saved);
    }

    @Transactional(readOnly = true)
    public PurchaseResponse getById(Long id) {
        Purchase purchase = purchaseRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase not found with id: " + id));
        return toDetailedResponse(purchase);
    }

    @Transactional(readOnly = true)
    public PagedResponse<PurchaseResponse> search(
            Long supplierId,
            LocalDateTime startDate,
            LocalDateTime endDate,
            Pageable pageable
    ) {
        Specification<Purchase> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (supplierId != null) {
                predicates.add(cb.equal(root.get("supplier").get("id"), supplierId));
            }
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("purchaseDate"), startDate));
            }
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("purchaseDate"), endDate));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<PurchaseResponse> page = purchaseRepository.findAll(spec, pageable)
                .map(this::toSummaryResponse);
        return PagedResponse.from(page);
    }

    private String computeRequestHash(PurchaseCreateRequest request) {
        String itemsCanonical = request.items().stream()
                .map(i -> i.productId() + ":" + i.quantity() + ":"
                        + (i.unitCost() != null ? i.unitCost().setScale(2, RoundingMode.HALF_UP) : "null"))
                .collect(Collectors.joining(","));
        return idempotencySupport.sha256("PURCHASE|" + request.supplierId() + "|" + itemsCanonical);
    }

    private PurchaseResponse toDetailedResponse(Purchase purchase) {
        List<PurchaseItemResponse> itemResponses = purchase.getItems().stream()
                .map(item -> new PurchaseItemResponse(
                        item.getId(),
                        item.getProduct().getId(),
                        item.getProduct().getSku(),
                        item.getProduct().getName(),
                        item.getQuantity(),
                        item.getUnitCost(),
                        item.getSubtotal()
                ))
                .toList();

        return new PurchaseResponse(
                purchase.getId(),
                purchase.getReferenceNumber(),
                purchase.getSupplier().getId(),
                purchase.getSupplier().getName(),
                purchase.getTotalAmount(),
                purchase.getPurchaseDate(),
                purchase.getCreatedBy() != null ? purchase.getCreatedBy().getId() : null,
                purchase.getIdempotencyKey(),
                itemResponses
        );
    }

    private PurchaseResponse toSummaryResponse(Purchase purchase) {
        return new PurchaseResponse(
                purchase.getId(),
                purchase.getReferenceNumber(),
                purchase.getSupplier().getId(),
                purchase.getSupplier().getName(),
                purchase.getTotalAmount(),
                purchase.getPurchaseDate(),
                purchase.getCreatedBy() != null ? purchase.getCreatedBy().getId() : null,
                purchase.getIdempotencyKey(),
                List.of()
        );
    }

    private String generateReferenceNumber() {
        String datePart = LocalDate.now().format(REF_DATE_FORMAT);
        String randomPart = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "PUR-" + datePart + "-" + randomPart;
    }
}
