package com.stakflow.service;

import com.stakflow.dto.CategoryRequest;
import com.stakflow.dto.CategoryResponse;
import com.stakflow.entity.Category;
import com.stakflow.enums.AuditAction;
import com.stakflow.exception.BusinessConflictException;
import com.stakflow.exception.DuplicateResourceException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.CategoryRepository;
import com.stakflow.repository.ProductRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final AuditLogService auditLogService;

    public CategoryService(
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            AuditLogService auditLogService
    ) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String normalizedName = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new DuplicateResourceException("Category with name '" + normalizedName + "' already exists");
        }
        Category category = new Category();
        category.setName(normalizedName);
        category.setDescription(trimToNull(request.description()));
        Category saved = categoryRepository.save(category);

        auditLogService.log(AuditAction.CATEGORY_CREATED, "CATEGORY", saved.getId(),
                "Created category '" + saved.getName() + "'");
        return toResponse(saved);
    }

    @Transactional
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = getEntityById(id);
        String normalizedName = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw new DuplicateResourceException("Category with name '" + normalizedName + "' already exists");
        }
        category.setName(normalizedName);
        category.setDescription(trimToNull(request.description()));
        Category saved = categoryRepository.save(category);

        auditLogService.log(AuditAction.CATEGORY_UPDATED, "CATEGORY", saved.getId(),
                "Updated category '" + saved.getName() + "'");
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public CategoryResponse getById(Long id) {
        return toResponse(getEntityById(id));
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> getAll() {
        return categoryRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void delete(Long id) {
        Category category = getEntityById(id);
        if (productRepository.existsByCategoryId(id)) {
            throw new BusinessConflictException("Cannot delete category assigned to existing products");
        }
        categoryRepository.delete(category);
        auditLogService.log(AuditAction.CATEGORY_DELETED, "CATEGORY", id,
                "Deleted category '" + category.getName() + "'");
    }

    public Category getEntityById(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
    }

    private CategoryResponse toResponse(Category category) {
        return new CategoryResponse(category.getId(), category.getName(), category.getDescription());
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
