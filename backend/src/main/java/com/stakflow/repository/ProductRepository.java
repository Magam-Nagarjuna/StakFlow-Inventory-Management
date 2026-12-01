package com.stakflow.repository;

import com.stakflow.entity.Product;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    boolean existsByCategoryId(Long categoryId);

    boolean existsBySkuIgnoreCase(String sku);

    boolean existsBySkuIgnoreCaseAndIdNot(String sku, Long id);

    @EntityGraph(attributePaths = {"category"})
    Optional<Product> findWithCategoryById(Long id);

    @Override
    @EntityGraph(attributePaths = {"category"})
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id ASC")
    List<Product> findAllByIdInForUpdate(@Param("ids") Collection<Long> ids);

    @EntityGraph(attributePaths = {"category"})
    @Query("SELECT p FROM Product p WHERE p.active = true AND p.stockQuantity > 0 AND p.stockQuantity <= p.reorderLevel")
    Page<Product> findLowStockProducts(Pageable pageable);

    @EntityGraph(attributePaths = {"category"})
    @Query("SELECT p FROM Product p WHERE p.active = true AND p.stockQuantity = 0")
    Page<Product> findOutOfStockProducts(Pageable pageable);

    @Query("SELECT COUNT(p) FROM Product p WHERE p.active = true")
    long countActiveProducts();

    @Query("SELECT COALESCE(SUM(p.stockQuantity), 0) FROM Product p WHERE p.active = true")
    long sumActiveStockQuantity();

    @Query("SELECT COALESCE(SUM(p.costPrice * p.stockQuantity), 0) FROM Product p WHERE p.active = true")
    BigDecimal sumActiveInventoryCostValuation();

    @Query("SELECT COUNT(p) FROM Product p WHERE p.active = true AND p.stockQuantity > 0 AND p.stockQuantity <= p.reorderLevel")
    long countLowStockProducts();

    @Query("SELECT COUNT(p) FROM Product p WHERE p.active = true AND p.stockQuantity = 0")
    long countOutOfStockProducts();

    @EntityGraph(attributePaths = {"category"})
    @Query("""
            SELECT p FROM Product p
            WHERE p.active = true
              AND (p.stockQuantity = 0 OR p.stockQuantity <= p.reorderLevel)
            ORDER BY CASE WHEN p.stockQuantity = 0 THEN 0 ELSE 1 END ASC, p.stockQuantity ASC, p.name ASC
            """)
    Page<Product> findAlertProducts(Pageable pageable);

    @Query("""
            SELECT c.id AS categoryId,
                   c.name AS categoryName,
                   COUNT(p.id) AS productCount,
                   COALESCE(SUM(p.stockQuantity), 0) AS totalStockQuantity,
                   COALESCE(SUM(p.costPrice * p.stockQuantity), 0) AS inventoryValuation
            FROM Category c
            LEFT JOIN Product p ON p.category = c AND p.active = true
            GROUP BY c.id, c.name
            ORDER BY c.name ASC
            """)
    List<CategoryDistributionProjection> findCategoryDistribution();

    interface CategoryDistributionProjection {
        Long getCategoryId();
        String getCategoryName();
        long getProductCount();
        long getTotalStockQuantity();
        BigDecimal getInventoryValuation();
    }
}
