package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.ProductCreateRequest;
import com.stakflow.dto.ProductResponse;
import com.stakflow.dto.ProductUpdateRequest;
import com.stakflow.entity.Category;
import com.stakflow.entity.Product;
import com.stakflow.entity.StockMovement;
import com.stakflow.enums.AuditAction;
import com.stakflow.enums.MovementType;
import com.stakflow.enums.StockStatus;
import com.stakflow.enums.UserRole;
import com.stakflow.exception.DuplicateResourceException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.CategoryRepository;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.security.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final StockMovementRepository stockMovementRepository;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            StockMovementRepository stockMovementRepository,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public ProductResponse create(ProductCreateRequest request) {
        String normalizedSku = request.sku().trim();
        if (productRepository.existsBySkuIgnoreCase(normalizedSku)) {
            throw new DuplicateResourceException("Product with SKU '" + normalizedSku + "' already exists");
        }
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + request.categoryId()));

        int initialStock = request.stockQuantity() != null ? request.stockQuantity() : 0;

        Product product = new Product();
        product.setSku(normalizedSku);
        product.setName(request.name().trim());
        product.setDescription(trimToNull(request.description()));
        product.setCategory(category);
        product.setCostPrice(request.costPrice().setScale(2, RoundingMode.HALF_UP));
        product.setSellingPrice(request.sellingPrice().setScale(2, RoundingMode.HALF_UP));
        product.setStockQuantity(initialStock);
        product.setReorderLevel(request.reorderLevel());
        product.setUnit(request.unit().trim());
        product.setActive(true);

        Product saved = productRepository.save(product);

        if (initialStock > 0) {
            StockMovement movement = new StockMovement();
            movement.setProduct(saved);
            movement.setMovementType(MovementType.ADJUSTMENT_IN);
            movement.setQuantity(initialStock);
            movement.setPreviousStock(0);
            movement.setCurrentStock(initialStock);
            movement.setReferenceNumber("INIT-" + saved.getSku());
            movement.setReason("Initial stock on product creation");
            movement.setCreatedBy(currentUserService.getCurrentUserOrNull());
            stockMovementRepository.save(movement);
        }

        auditLogService.log(AuditAction.PRODUCT_CREATED, "PRODUCT", saved.getId(),
                "Created product SKU '" + saved.getSku() + "' (" + saved.getName() + "), initialStock=" + initialStock);

        return toResponse(saved);
    }

    @Transactional
    public ProductResponse update(Long id, ProductUpdateRequest request) {
        Product product = productRepository.findWithCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));

        String normalizedSku = request.sku().trim();
        if (productRepository.existsBySkuIgnoreCaseAndIdNot(normalizedSku, id)) {
            throw new DuplicateResourceException("Product with SKU '" + normalizedSku + "' already exists");
        }
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + request.categoryId()));

        product.setSku(normalizedSku);
        product.setName(request.name().trim());
        product.setDescription(trimToNull(request.description()));
        product.setCategory(category);
        product.setCostPrice(request.costPrice().setScale(2, RoundingMode.HALF_UP));
        product.setSellingPrice(request.sellingPrice().setScale(2, RoundingMode.HALF_UP));
        product.setReorderLevel(request.reorderLevel());
        product.setUnit(request.unit().trim());
        if (request.active() != null) {
            product.setActive(request.active());
        }

        Product saved = productRepository.save(product);
        auditLogService.log(AuditAction.PRODUCT_UPDATED, "PRODUCT", saved.getId(),
                "Updated product SKU '" + saved.getSku() + "' (" + saved.getName() + ")");

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public ProductResponse getById(Long id) {
        Product product = productRepository.findWithCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        return toResponse(product);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> search(
            String search,
            Long categoryId,
            StockStatus stockStatus,
            Boolean active,
            Pageable pageable
    ) {
        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("sku")), pattern)
                ));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (stockStatus != null) {
                switch (stockStatus) {
                    case OUT_OF_STOCK -> predicates.add(cb.equal(root.get("stockQuantity"), 0));
                    case LOW_STOCK -> predicates.add(cb.and(
                            cb.greaterThan(root.get("stockQuantity"), 0),
                            cb.lessThanOrEqualTo(root.get("stockQuantity"), root.get("reorderLevel"))
                    ));
                    case IN_STOCK -> predicates.add(
                            cb.greaterThan(root.get("stockQuantity"), root.get("reorderLevel"))
                    );
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<ProductResponse> page = productRepository.findAll(spec, pageable).map(this::toResponse);
        return PagedResponse.from(page);
    }

    @Transactional
    public ProductResponse deactivate(Long id) {
        Product product = productRepository.findWithCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        product.setActive(false);
        Product saved = productRepository.save(product);
        auditLogService.log(AuditAction.PRODUCT_DEACTIVATED, "PRODUCT", saved.getId(),
                "Deactivated product SKU '" + saved.getSku() + "'");
        return toResponse(saved);
    }

    public ProductResponse toResponse(Product product) {
        boolean includeCost = currentUserService.getAuthenticatedPrincipal()
                .map(p -> p.getRole() == UserRole.ADMIN)
                .orElse(false);

        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getDescription(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                includeCost ? product.getCostPrice() : null,
                product.getSellingPrice(),
                product.getStockQuantity(),
                product.getReorderLevel(),
                product.getUnit(),
                product.isActive(),
                product.computeStockStatus(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
