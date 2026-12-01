package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.PurchaseResponse;
import com.stakflow.dto.SupplierRequest;
import com.stakflow.dto.SupplierResponse;
import com.stakflow.entity.Purchase;
import com.stakflow.entity.Supplier;
import com.stakflow.enums.AuditAction;
import com.stakflow.exception.BusinessConflictException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.PurchaseRepository;
import com.stakflow.repository.SupplierRepository;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final PurchaseRepository purchaseRepository;
    private final AuditLogService auditLogService;

    public SupplierService(
            SupplierRepository supplierRepository,
            PurchaseRepository purchaseRepository,
            AuditLogService auditLogService
    ) {
        this.supplierRepository = supplierRepository;
        this.purchaseRepository = purchaseRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public SupplierResponse create(SupplierRequest request) {
        Supplier supplier = new Supplier();
        applyFields(supplier, request);
        Supplier saved = supplierRepository.save(supplier);
        auditLogService.log(AuditAction.SUPPLIER_CREATED, "SUPPLIER", saved.getId(),
                "Created supplier '" + saved.getName() + "'");
        return toResponse(saved);
    }

    @Transactional
    public SupplierResponse update(Long id, SupplierRequest request) {
        Supplier supplier = getEntityById(id);
        applyFields(supplier, request);
        Supplier saved = supplierRepository.save(supplier);
        auditLogService.log(AuditAction.SUPPLIER_UPDATED, "SUPPLIER", saved.getId(),
                "Updated supplier '" + saved.getName() + "'");
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public SupplierResponse getById(Long id) {
        return toResponse(getEntityById(id));
    }

    @Transactional(readOnly = true)
    public PagedResponse<SupplierResponse> search(String search, Pageable pageable) {
        Page<SupplierResponse> page = supplierRepository.searchSuppliers(search, pageable).map(this::toResponse);
        return PagedResponse.from(page);
    }

    @Transactional
    public void delete(Long id) {
        Supplier supplier = getEntityById(id);
        if (purchaseRepository.existsBySupplierId(id)) {
            throw new BusinessConflictException("Cannot delete supplier with existing purchase records");
        }
        supplierRepository.delete(supplier);
        auditLogService.log(AuditAction.SUPPLIER_DELETED, "SUPPLIER", id,
                "Deleted supplier '" + supplier.getName() + "'");
    }

    @Transactional(readOnly = true)
    public PagedResponse<PurchaseResponse> getPurchaseHistory(Long supplierId, Pageable pageable) {
        getEntityById(supplierId);
        Page<PurchaseResponse> page = purchaseRepository.findBySupplierId(supplierId, pageable)
                .map(this::toPurchaseSummaryResponse);
        return PagedResponse.from(page);
    }

    private Supplier getEntityById(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found with id: " + id));
    }

    private void applyFields(Supplier supplier, SupplierRequest request) {
        supplier.setName(request.name().trim());
        supplier.setContactPerson(trimToNull(request.contactPerson()));
        supplier.setEmail(trimToNull(request.email()));
        supplier.setPhone(trimToNull(request.phone()));
        supplier.setAddress(trimToNull(request.address()));
    }

    private SupplierResponse toResponse(Supplier supplier) {
        return new SupplierResponse(
                supplier.getId(),
                supplier.getName(),
                supplier.getContactPerson(),
                supplier.getEmail(),
                supplier.getPhone(),
                supplier.getAddress()
        );
    }

    private PurchaseResponse toPurchaseSummaryResponse(Purchase purchase) {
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

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
