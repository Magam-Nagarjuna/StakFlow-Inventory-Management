package com.stakflow.repository;

import com.stakflow.entity.Sale;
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

public interface SaleRepository extends JpaRepository<Sale, Long>, JpaSpecificationExecutor<Sale> {

    @EntityGraph(attributePaths = {"createdBy", "items", "items.product"})
    Optional<Sale> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"createdBy", "items", "items.product"})
    Optional<Sale> findWithDetailsByIdempotencyKey(String idempotencyKey);

    @Override
    @EntityGraph(attributePaths = {"createdBy"})
    Page<Sale> findAll(Specification<Sale> spec, Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(s.totalAmount), 0)
            FROM Sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            """)
    BigDecimal sumTotalRevenue(@Param("start") LocalDateTime start, @Param("endExclusive") LocalDateTime endExclusive);

    @Query("""
            SELECT COUNT(s)
            FROM Sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            """)
    long countInDateRange(@Param("start") LocalDateTime start, @Param("endExclusive") LocalDateTime endExclusive);

    @Query("""
            SELECT CAST(s.saleDate AS LocalDate) AS trendDate,
                   COALESCE(SUM(si.subtotal), 0) AS revenue,
                   COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0) AS grossProfit,
                   COUNT(DISTINCT s.id) AS orderCount
            FROM SaleItem si
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            GROUP BY CAST(s.saleDate AS LocalDate)
            ORDER BY CAST(s.saleDate AS LocalDate) ASC
            """)
    List<SalesTrendProjection> findDailySalesTrend(
            @Param("start") LocalDateTime start,
            @Param("endExclusive") LocalDateTime endExclusive
    );

    interface SalesTrendProjection {
        java.time.LocalDate getTrendDate();
        BigDecimal getRevenue();
        BigDecimal getGrossProfit();
        long getOrderCount();
    }
}
