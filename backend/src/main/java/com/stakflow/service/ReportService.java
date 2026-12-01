package com.stakflow.service;

import com.stakflow.dto.InventoryReportItemResponse;
import com.stakflow.dto.InventoryReportSummaryResponse;
import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.ProfitReportItemResponse;
import com.stakflow.dto.ProfitReportResponse;
import com.stakflow.dto.PurchaseReportSummaryResponse;
import com.stakflow.dto.PurchaseResponse;
import com.stakflow.dto.SaleResponse;
import com.stakflow.dto.SalesReportSummaryResponse;
import com.stakflow.dto.StockMovementResponse;
import com.stakflow.entity.Product;
import com.stakflow.enums.MovementType;
import com.stakflow.enums.StockStatus;
import com.stakflow.enums.UserRole;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.PurchaseRepository;
import com.stakflow.repository.SaleItemRepository;
import com.stakflow.repository.SaleRepository;
import com.stakflow.security.CurrentUserService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int EXPORT_BATCH_SIZE = 500;

    private final SaleService saleService;
    private final PurchaseService purchaseService;
    private final StockService stockService;
    private final SaleRepository saleRepository;
    private final PurchaseRepository purchaseRepository;
    private final SaleItemRepository saleItemRepository;
    private final ProductRepository productRepository;
    private final CurrentUserService currentUserService;
    private final CsvExportSupport csvExportSupport;

    public ReportService(
            SaleService saleService,
            PurchaseService purchaseService,
            StockService stockService,
            SaleRepository saleRepository,
            PurchaseRepository purchaseRepository,
            SaleItemRepository saleItemRepository,
            ProductRepository productRepository,
            CurrentUserService currentUserService,
            CsvExportSupport csvExportSupport
    ) {
        this.saleService = saleService;
        this.purchaseService = purchaseService;
        this.stockService = stockService;
        this.saleRepository = saleRepository;
        this.purchaseRepository = purchaseRepository;
        this.saleItemRepository = saleItemRepository;
        this.productRepository = productRepository;
        this.currentUserService = currentUserService;
        this.csvExportSupport = csvExportSupport;
    }

    @Transactional(readOnly = true)
    public SalesReportSummaryResponse getSalesReport(
            LocalDate startDate,
            LocalDate endDate,
            String search,
            Pageable pageable
    ) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        PagedResponse<SaleResponse> sales = saleService.search(search, range.start(), range.endExclusive(), pageable);
        long totalOrders = saleRepository.countInDateRange(range.start(), range.endExclusive());
        BigDecimal totalRevenue = scaleMoney(saleRepository.sumTotalRevenue(range.start(), range.endExclusive()));
        return new SalesReportSummaryResponse(totalOrders, totalRevenue, sales);
    }

    @Transactional(readOnly = true)
    public String exportSalesCsv(LocalDate startDate, LocalDate endDate, String search) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        List<List<Object>> rows = new ArrayList<>();
        int pageNum = 0;
        PagedResponse<SaleResponse> page;
        do {
            page = saleService.search(
                    search,
                    range.start(),
                    range.endExclusive(),
                    PageRequest.of(pageNum++, EXPORT_BATCH_SIZE, Sort.by(Sort.Direction.DESC, "saleDate"))
            );
            for (SaleResponse s : page.content()) {
                rows.add(List.of(
                        s.referenceNumber(),
                        s.customerName() != null ? s.customerName() : "Walk-in",
                        s.saleDate(),
                        scaleMoney(s.totalAmount())
                ));
            }
        } while (!page.last());

        return csvExportSupport.toCsv(
                List.of("Reference Number", "Customer", "Sale Date (UTC)", "Total Amount"),
                rows
        );
    }

    @Transactional(readOnly = true)
    public PurchaseReportSummaryResponse getPurchaseReport(
            LocalDate startDate,
            LocalDate endDate,
            Long supplierId,
            Pageable pageable
    ) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        PagedResponse<PurchaseResponse> purchases =
                purchaseService.search(supplierId, range.start(), range.endExclusive(), pageable);
        long totalOrders = purchaseRepository.countInDateRange(range.start(), range.endExclusive());
        BigDecimal totalExpenditure = scaleMoney(
                purchaseRepository.sumTotalExpenditure(range.start(), range.endExclusive()));
        return new PurchaseReportSummaryResponse(totalOrders, totalExpenditure, purchases);
    }

    @Transactional(readOnly = true)
    public String exportPurchasesCsv(LocalDate startDate, LocalDate endDate, Long supplierId) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        List<List<Object>> rows = new ArrayList<>();
        int pageNum = 0;
        PagedResponse<PurchaseResponse> page;
        do {
            page = purchaseService.search(
                    supplierId,
                    range.start(),
                    range.endExclusive(),
                    PageRequest.of(pageNum++, EXPORT_BATCH_SIZE, Sort.by(Sort.Direction.DESC, "purchaseDate"))
            );
            for (PurchaseResponse p : page.content()) {
                rows.add(List.of(
                        p.referenceNumber(),
                        p.supplierName(),
                        p.purchaseDate(),
                        scaleMoney(p.totalAmount())
                ));
            }
        } while (!page.last());

        return csvExportSupport.toCsv(
                List.of("Reference Number", "Supplier", "Purchase Date (UTC)", "Total Amount"),
                rows
        );
    }

    @Transactional(readOnly = true)
    public InventoryReportSummaryResponse getInventoryReport(
            Long categoryId,
            StockStatus stockStatus,
            Pageable pageable
    ) {
        boolean isAdmin = isCurrentUserAdmin();
        Specification<Product> spec = buildActiveInventorySpec(categoryId, stockStatus);
        Page<InventoryReportItemResponse> page = productRepository.findAll(spec, pageable)
                .map(p -> toInventoryItem(p, isAdmin));

        long totalActiveProducts = productRepository.countActiveProducts();
        long totalStockQuantity = productRepository.sumActiveStockQuantity();
        long lowStockCount = productRepository.countLowStockProducts();
        long outOfStockCount = productRepository.countOutOfStockProducts();
        BigDecimal totalCostValuation = isAdmin ? scaleMoney(productRepository.sumActiveInventoryCostValuation()) : null;

        return new InventoryReportSummaryResponse(
                totalActiveProducts,
                totalStockQuantity,
                totalCostValuation,
                DashboardService.VALUATION_METHOD,
                lowStockCount,
                outOfStockCount,
                !isAdmin,
                PagedResponse.from(page)
        );
    }

    @Transactional(readOnly = true)
    public String exportInventoryCsv(Long categoryId, StockStatus stockStatus) {
        boolean isAdmin = isCurrentUserAdmin();
        Specification<Product> spec = buildActiveInventorySpec(categoryId, stockStatus);
        List<List<Object>> rows = new ArrayList<>();
        int pageNum = 0;
        Page<Product> page;
        do {
            page = productRepository.findAll(
                    spec, PageRequest.of(pageNum++, EXPORT_BATCH_SIZE, Sort.by(Sort.Direction.ASC, "name")));
            for (Product p : page.getContent()) {
                InventoryReportItemResponse item = toInventoryItem(p, isAdmin);
                if (isAdmin) {
                    rows.add(List.of(
                            item.sku(),
                            item.name(),
                            item.categoryName(),
                            item.stockQuantity(),
                            item.reorderLevel(),
                            item.unit(),
                            item.sellingPrice(),
                            item.costPrice(),
                            item.costValuation(),
                            item.stockStatus().name()
                    ));
                } else {
                    rows.add(List.of(
                            item.sku(),
                            item.name(),
                            item.categoryName(),
                            item.stockQuantity(),
                            item.reorderLevel(),
                            item.unit(),
                            item.sellingPrice(),
                            item.stockStatus().name()
                    ));
                }
            }
        } while (!page.isLast());

        List<String> headers = isAdmin
                ? List.of("SKU", "Product", "Category", "Stock", "Reorder Level", "Unit",
                        "Selling Price", "Cost Price", "Cost Valuation", "Status")
                : List.of("SKU", "Product", "Category", "Stock", "Reorder Level", "Unit",
                        "Selling Price", "Status");

        return csvExportSupport.toCsv(headers, rows);
    }

    @Transactional(readOnly = true)
    public ProfitReportResponse getProfitReport(LocalDate startDate, LocalDate endDate, Pageable pageable) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        BigDecimal totalRevenue = scaleMoney(saleRepository.sumTotalRevenue(range.start(), range.endExclusive()));
        BigDecimal totalCogs = scaleMoney(saleItemRepository.sumCostOfGoodsSold(range.start(), range.endExclusive()));
        BigDecimal totalGrossProfit = scaleMoney(saleItemRepository.sumGrossProfit(range.start(), range.endExclusive()));
        BigDecimal margin = computeMarginPercent(totalGrossProfit, totalRevenue);

        Page<ProfitReportItemResponse> items = saleItemRepository
                .findProductProfitReport(range.start(), range.endExclusive(), pageable)
                .map(this::toProfitItem);

        return new ProfitReportResponse(
                totalRevenue,
                totalCogs,
                totalGrossProfit,
                margin,
                DashboardService.PROFIT_DEFINITION,
                PagedResponse.from(items)
        );
    }

    @Transactional(readOnly = true)
    public String exportProfitCsv(LocalDate startDate, LocalDate endDate) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        List<List<Object>> rows = saleItemRepository
                .findAllProductProfitReport(range.start(), range.endExclusive())
                .stream()
                .map(this::toProfitItem)
                .<List<Object>>map(item -> List.of(
                        item.sku(),
                        item.name(),
                        item.unitsSold(),
                        item.salesRevenue(),
                        item.costOfGoodsSold(),
                        item.grossProfit(),
                        item.grossMarginPercent() + "%"
                ))
                .toList();

        return csvExportSupport.toCsv(
                List.of("SKU", "Product", "Units Sold", "Sales Revenue",
                        "Cost of Goods Sold (Snapshot)", "Gross Profit", "Gross Margin"),
                rows
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<StockMovementResponse> getStockMovementReport(
            LocalDate startDate,
            LocalDate endDate,
            Long productId,
            MovementType movementType,
            String direction,
            Pageable pageable
    ) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        return stockService.getMovements(
                productId, movementType, direction, range.start(), range.endExclusive(), pageable);
    }

    @Transactional(readOnly = true)
    public String exportStockMovementsCsv(
            LocalDate startDate,
            LocalDate endDate,
            Long productId,
            MovementType movementType,
            String direction
    ) {
        AnalyticsDateRange range = AnalyticsDateRange.from(startDate, endDate);
        List<List<Object>> rows = new ArrayList<>();
        int pageNum = 0;
        PagedResponse<StockMovementResponse> page;
        do {
            page = stockService.getMovements(
                    productId,
                    movementType,
                    direction,
                    range.start(),
                    range.endExclusive(),
                    PageRequest.of(pageNum++, EXPORT_BATCH_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"))
            );
            for (StockMovementResponse m : page.content()) {
                rows.add(List.of(
                        m.createdAt(),
                        m.productSku(),
                        m.productName(),
                        m.movementType().name(),
                        m.quantity(),
                        m.previousStock(),
                        m.currentStock(),
                        m.referenceNumber() != null ? m.referenceNumber() : "",
                        m.reason() != null ? m.reason() : ""
                ));
            }
        } while (!page.last());

        return csvExportSupport.toCsv(
                List.of("Timestamp (UTC)", "SKU", "Product", "Movement Type", "Quantity",
                        "Previous Stock", "Current Stock", "Reference", "Reason"),
                rows
        );
    }

    private Specification<Product> buildActiveInventorySpec(Long categoryId, StockStatus stockStatus) {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("active")));
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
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
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    private InventoryReportItemResponse toInventoryItem(Product product, boolean includeCost) {
        BigDecimal costPrice = includeCost ? scaleMoney(product.getCostPrice()) : null;
        BigDecimal costValuation = includeCost
                ? scaleMoney(product.getCostPrice().multiply(BigDecimal.valueOf(product.getStockQuantity())))
                : null;
        return new InventoryReportItemResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getCategory().getName(),
                product.getStockQuantity(),
                product.getReorderLevel(),
                product.getUnit(),
                scaleMoney(product.getSellingPrice()),
                costPrice,
                costValuation,
                product.computeStockStatus()
        );
    }

    private ProfitReportItemResponse toProfitItem(SaleItemRepository.ProductProfitProjection row) {
        BigDecimal rev = scaleMoney(row.getSalesRevenue());
        BigDecimal cogs = scaleMoney(row.getCostOfGoodsSold());
        BigDecimal profit = scaleMoney(row.getGrossProfit());
        return new ProfitReportItemResponse(
                row.getProductId(),
                row.getSku(),
                row.getName(),
                row.getUnitsSold(),
                rev,
                cogs,
                profit,
                computeMarginPercent(profit, rev)
        );
    }

    private BigDecimal computeMarginPercent(BigDecimal grossProfit, BigDecimal revenue) {
        if (revenue == null || revenue.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return grossProfit.multiply(HUNDRED).divide(revenue, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private boolean isCurrentUserAdmin() {
        return currentUserService.getAuthenticatedPrincipal()
                .map(p -> p.getRole() == UserRole.ADMIN)
                .orElse(false);
    }
}
