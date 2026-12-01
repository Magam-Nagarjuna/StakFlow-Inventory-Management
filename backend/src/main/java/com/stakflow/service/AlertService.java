package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.StockAlertResponse;
import com.stakflow.dto.StockAlertsSummaryResponse;
import com.stakflow.entity.Product;
import com.stakflow.enums.StockStatus;
import com.stakflow.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertService {

    private final ProductRepository productRepository;

    public AlertService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public StockAlertsSummaryResponse getAlerts(StockStatus severity, Pageable pageable) {
        if (severity == StockStatus.IN_STOCK) {
            throw new IllegalArgumentException("Alert severity filter must be OUT_OF_STOCK or LOW_STOCK");
        }

        long outOfStockCount = productRepository.countOutOfStockProducts();
        long lowStockCount = productRepository.countLowStockProducts();
        long totalAlerts = outOfStockCount + lowStockCount;

        Page<Product> page;
        if (severity == StockStatus.OUT_OF_STOCK) {
            page = productRepository.findOutOfStockProducts(pageable);
        } else if (severity == StockStatus.LOW_STOCK) {
            page = productRepository.findLowStockProducts(pageable);
        } else {
            page = productRepository.findAlertProducts(pageable);
        }

        PagedResponse<StockAlertResponse> alerts = PagedResponse.from(page.map(this::toAlertResponse));
        return new StockAlertsSummaryResponse(outOfStockCount, lowStockCount, totalAlerts, alerts);
    }

    private StockAlertResponse toAlertResponse(Product product) {
        return new StockAlertResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getStockQuantity(),
                product.getReorderLevel(),
                product.getUnit(),
                product.computeStockStatus()
        );
    }
}
