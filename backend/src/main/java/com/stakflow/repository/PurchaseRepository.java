package com.stakflow.repository;

import com.stakflow.entity.Purchase;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseRepository extends JpaRepository<Purchase, Long>, JpaSpecificationExecutor<Purchase> {

    boolean existsBySupplierId(Long supplierId);

    @EntityGraph(attributePaths = {"supplier", "createdBy", "items", "items.product"})
    Optional<Purchase> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"supplier", "createdBy", "items", "items.product"})
    Optional<Purchase> findWithDetailsByIdempotencyKey(String idempotencyKey);

    @Override
    @EntityGraph(attributePaths = {"supplier", "createdBy"})
    Page<Purchase> findAll(Specification<Purchase> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"supplier", "createdBy"})
    Page<Purchase> findBySupplierId(Long supplierId, Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(p.totalAmount), 0)
            FROM Purchase p
            WHERE p.purchaseDate >= :start
              AND p.purchaseDate < :endExclusive
            """)
    BigDecimal sumTotalExpenditure(@Param("start") LocalDateTime start, @Param("endExclusive") LocalDateTime endExclusive);

    @Query("""
            SELECT COUNT(p)
            FROM Purchase p
            WHERE p.purchaseDate >= :start
              AND p.purchaseDate < :endExclusive
            """)
    long countInDateRange(@Param("start") LocalDateTime start, @Param("endExclusive") LocalDateTime endExclusive);

    @Query("""
            SELECT CAST(p.purchaseDate AS LocalDate) AS trendDate,
                   COALESCE(SUM(p.totalAmount), 0) AS expenditure,
                   COUNT(p.id) AS orderCount
            FROM Purchase p
            WHERE p.purchaseDate >= :start
              AND p.purchaseDate < :endExclusive
            GROUP BY CAST(p.purchaseDate AS LocalDate)
            ORDER BY CAST(p.purchaseDate AS LocalDate) ASC
            """)
    List<PurchaseTrendProjection> findDailyPurchaseTrend(
            @Param("start") LocalDateTime start,
            @Param("endExclusive") LocalDateTime endExclusive
    );

    interface PurchaseTrendProjection {
        java.time.LocalDate getTrendDate();
        BigDecimal getExpenditure();
        long getOrderCount();
    }
}
