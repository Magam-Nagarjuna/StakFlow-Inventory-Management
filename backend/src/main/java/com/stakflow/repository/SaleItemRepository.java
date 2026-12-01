package com.stakflow.repository;

import com.stakflow.entity.SaleItem;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SaleItemRepository extends JpaRepository<SaleItem, Long> {

    @Query("""
            SELECT COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0)
            FROM SaleItem si
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            """)
    BigDecimal sumGrossProfit(@Param("start") LocalDateTime start, @Param("endExclusive") LocalDateTime endExclusive);

    @Query("""
            SELECT COALESCE(SUM(si.unitCostSnapshot * si.quantity), 0)
            FROM SaleItem si
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            """)
    BigDecimal sumCostOfGoodsSold(@Param("start") LocalDateTime start, @Param("endExclusive") LocalDateTime endExclusive);

    @Query("""
            SELECT p.id AS productId,
                   p.sku AS sku,
                   p.name AS name,
                   COALESCE(SUM(si.quantity), 0) AS unitsSold,
                   COALESCE(SUM(si.subtotal), 0) AS salesRevenue,
                   COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0) AS grossProfit
            FROM SaleItem si
            JOIN si.product p
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            GROUP BY p.id, p.sku, p.name
            ORDER BY COALESCE(SUM(si.quantity), 0) DESC, COALESCE(SUM(si.subtotal), 0) DESC
            """)
    List<TopProductProjection> findTopSellingProducts(
            @Param("start") LocalDateTime start,
            @Param("endExclusive") LocalDateTime endExclusive,
            Pageable pageable
    );

    @Query(value = """
            SELECT p.id AS productId,
                   p.sku AS sku,
                   p.name AS name,
                   COALESCE(SUM(si.quantity), 0) AS unitsSold,
                   COALESCE(SUM(si.subtotal), 0) AS salesRevenue,
                   COALESCE(SUM(si.unitCostSnapshot * si.quantity), 0) AS costOfGoodsSold,
                   COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0) AS grossProfit
            FROM SaleItem si
            JOIN si.product p
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            GROUP BY p.id, p.sku, p.name
            ORDER BY COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0) DESC,
                     COALESCE(SUM(si.subtotal), 0) DESC
            """,
            countQuery = """
            SELECT COUNT(DISTINCT p.id)
            FROM SaleItem si
            JOIN si.product p
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            """)
    Page<ProductProfitProjection> findProductProfitReport(
            @Param("start") LocalDateTime start,
            @Param("endExclusive") LocalDateTime endExclusive,
            Pageable pageable
    );

    @Query("""
            SELECT p.id AS productId,
                   p.sku AS sku,
                   p.name AS name,
                   COALESCE(SUM(si.quantity), 0) AS unitsSold,
                   COALESCE(SUM(si.subtotal), 0) AS salesRevenue,
                   COALESCE(SUM(si.unitCostSnapshot * si.quantity), 0) AS costOfGoodsSold,
                   COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0) AS grossProfit
            FROM SaleItem si
            JOIN si.product p
            JOIN si.sale s
            WHERE s.saleDate >= :start
              AND s.saleDate < :endExclusive
            GROUP BY p.id, p.sku, p.name
            ORDER BY COALESCE(SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity), 0) DESC,
                     COALESCE(SUM(si.subtotal), 0) DESC
            """)
    List<ProductProfitProjection> findAllProductProfitReport(
            @Param("start") LocalDateTime start,
            @Param("endExclusive") LocalDateTime endExclusive
    );

    interface TopProductProjection {
        Long getProductId();
        String getSku();
        String getName();
        long getUnitsSold();
        BigDecimal getSalesRevenue();
        BigDecimal getGrossProfit();
    }

    interface ProductProfitProjection {
        Long getProductId();
        String getSku();
        String getName();
        long getUnitsSold();
        BigDecimal getSalesRevenue();
        BigDecimal getCostOfGoodsSold();
        BigDecimal getGrossProfit();
    }
}
