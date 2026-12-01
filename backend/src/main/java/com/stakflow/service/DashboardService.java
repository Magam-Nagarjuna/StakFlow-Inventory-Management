package com.stakflow.service;

import com.stakflow.dto.CategoryDistributionResponse;
import com.stakflow.dto.DashboardSummaryResponse;
import com.stakflow.dto.PurchaseTrendPointResponse;
import com.stakflow.dto.RecentActivityResponse;
import com.stakflow.dto.SalesTrendPointResponse;
import com.stakflow.dto.StockMovementResponse;
import com.stakflow.dto.TopProductResponse;
import com.stakflow.entity.Purchase;
import com.stakflow.entity.Sale;
import com.stakflow.entity.StockMovement;
import com.stakflow.enums.UserRole;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.PurchaseRepository;
import com.stakflow.repository.SaleItemRepository;
import com.stakflow.repository.SaleRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.repository.SupplierRepository;
import com.stakflow.security.CurrentUserService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {

    public static final String VALUATION_METHOD =
            "STOCK_QUANTITY_X_RECORDED_COST_PRICE (current active stock multiplied by product costPrice; not FIFO/weighted-average)";
    public static final String PROFIT_DEFINITION =
            "GROSS_PROFIT_HISTORICAL_UNIT_COST_SNAPSHOT (sum of (unitPrice - unitCostSnapshot) * quantity; excludes operating expenses and taxes, not net profit)";

    private final ProductRepository productRepository;
    private final SaleRepository saleRepository;
    private final PurchaseRepository purchaseRepository;
    private final SaleItemRepository saleItemRepository;
    private final SupplierRepository supplierRepository;
    private final StockMovementRepository stockMovementRepository;
    private final CurrentUserService currentUserService;

    public DashboardService(
            ProductRepository productRepository,
            SaleRepository saleRepository,
            PurchaseRepository purchaseRepository,
            SaleItemRepository saleItemRepository,
            SupplierRepository supplierRepository,
            StockMovementRepository stockMovementRepository,
            CurrentUserService currentUserService
    ) {
        this.productRepository = productRepository;
        this.saleRepository = saleRepository;
        this.purchaseRepository = purchaseRepository;
        this.saleItemRepository = saleItemRepository;
        this.supplierRepository = supplierRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(LocalDate startDate, LocalDate endDate) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        boolean isAdmin = isCurrentUserAdmin();

        long totalActiveProducts = productRepository.countActiveProducts();
        long totalStockQuantity = productRepository.sumActiveStockQuantity();
        long lowStockCount = productRepository.countLowStockProducts();
        long outOfStockCount = productRepository.countOutOfStockProducts();
        long totalSuppliers = supplierRepository.count();

        BigDecimal totalSalesRevenue = scaleMoney(saleRepository.sumTotalRevenue(range.start(), range.endExclusive()));
        BigDecimal totalPurchaseExpenditure = scaleMoney(
                purchaseRepository.sumTotalExpenditure(range.start(), range.endExclusive()));

        BigDecimal inventoryValuation = isAdmin
                ? scaleMoney(productRepository.sumActiveInventoryCostValuation())
                : null;
        BigDecimal grossProfit = isAdmin
                ? scaleMoney(saleItemRepository.sumGrossProfit(range.start(), range.endExclusive()))
                : null;

        List<StockMovementResponse> recentMovements = stockMovementRepository
                .findAll((root, q, cb) -> cb.conjunction(),
                        PageRequest.of(0, 6, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(this::toMovementResponse)
                .getContent();

        return new DashboardSummaryResponse(
                totalActiveProducts,
                totalStockQuantity,
                inventoryValuation,
                VALUATION_METHOD,
                totalSalesRevenue,
                totalPurchaseExpenditure,
                grossProfit,
                PROFIT_DEFINITION,
                lowStockCount,
                outOfStockCount,
                totalSuppliers,
                !isAdmin,
                recentMovements
        );
    }

    @Transactional(readOnly = true)
    public List<SalesTrendPointResponse> getSalesTrend(LocalDate startDate, LocalDate endDate) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        boolean isAdmin = isCurrentUserAdmin();

        return saleRepository.findDailySalesTrend(range.start(), range.endExclusive()).stream()
                .map(row -> new SalesTrendPointResponse(
                        row.getTrendDate(),
                        scaleMoney(row.getRevenue()),
                        isAdmin ? scaleMoney(row.getGrossProfit()) : null,
                        row.getOrderCount()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PurchaseTrendPointResponse> getPurchaseTrend(LocalDate startDate, LocalDate endDate) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);

        return purchaseRepository.findDailyPurchaseTrend(range.start(), range.endExclusive()).stream()
                .map(row -> new PurchaseTrendPointResponse(
                        row.getTrendDate(),
                        scaleMoney(row.getExpenditure()),
                        row.getOrderCount()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryDistributionResponse> getCategoryDistribution() {
        boolean isAdmin = isCurrentUserAdmin();

        return productRepository.findCategoryDistribution().stream()
                .map(row -> new CategoryDistributionResponse(
                        row.getCategoryId(),
                        row.getCategoryName(),
                        row.getProductCount(),
                        row.getTotalStockQuantity(),
                        isAdmin ? scaleMoney(row.getInventoryValuation()) : null
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TopProductResponse> getTopProducts(LocalDate startDate, LocalDate endDate, int limit) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        int safeLimit = Math.max(1, Math.min(limit, 25));
        boolean isAdmin = isCurrentUserAdmin();

        return saleItemRepository.findTopSellingProducts(
                        range.start(), range.endExclusive(), PageRequest.of(0, safeLimit))
                .stream()
                .map(row -> new TopProductResponse(
                        row.getProductId(),
                        row.getSku(),
                        row.getName(),
                        row.getUnitsSold(),
                        scaleMoney(row.getSalesRevenue()),
                        isAdmin ? scaleMoney(row.getGrossProfit()) : null
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RecentActivityResponse> getRecentActivity(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 30));
        PageRequest topPage = PageRequest.of(0, safeLimit);
        List<RecentActivityResponse> activities = new ArrayList<>();

        for (Sale s : saleRepository.findAll(
                (r, q, cb) -> cb.conjunction(),
                PageRequest.of(0, safeLimit, Sort.by(Sort.Direction.DESC, "saleDate")))) {
            activities.add(new RecentActivityResponse(
                    "SALE",
                    s.getReferenceNumber(),
                    "Sale " + s.getReferenceNumber(),
                    s.getCustomerName() != null ? "Customer: " + s.getCustomerName() : "Walk-in sale",
                    scaleMoney(s.getTotalAmount()),
                    s.getSaleDate()
            ));
        }

        for (Purchase p : purchaseRepository.findAll(
                (r, q, cb) -> cb.conjunction(),
                PageRequest.of(0, safeLimit, Sort.by(Sort.Direction.DESC, "purchaseDate")))) {
            activities.add(new RecentActivityResponse(
                    "PURCHASE",
                    p.getReferenceNumber(),
                    "Purchase " + p.getReferenceNumber(),
                    "Supplier: " + p.getSupplier().getName(),
                    scaleMoney(p.getTotalAmount()),
                    p.getPurchaseDate()
            ));
        }

        for (StockMovement m : stockMovementRepository.findAll(
                (r, q, cb) -> cb.conjunction(),
                PageRequest.of(0, topPage.getPageSize(), Sort.by(Sort.Direction.DESC, "createdAt")))) {
            activities.add(new RecentActivityResponse(
                    "STOCK_MOVEMENT",
                    m.getReferenceNumber(),
                    m.getMovementType() + " · " + m.getProduct().getSku(),
                    m.getProduct().getName() + " (" + m.getPreviousStock() + " -> " + m.getCurrentStock() + ")",
                    null,
                    m.getCreatedAt()
            ));
        }

        return activities.stream()
                .sorted(Comparator.comparing(RecentActivityResponse::timestamp).reversed())
                .limit(safeLimit)
                .toList();
    }

    private boolean isCurrentUserAdmin() {
        return currentUserService.getAuthenticatedPrincipal()
                .map(p -> p.getRole() == UserRole.ADMIN)
                .orElse(false);
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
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
