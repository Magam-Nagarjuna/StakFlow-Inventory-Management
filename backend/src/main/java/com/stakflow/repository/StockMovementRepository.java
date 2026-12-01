package com.stakflow.repository;

import com.stakflow.entity.StockMovement;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long>, JpaSpecificationExecutor<StockMovement> {

    @EntityGraph(attributePaths = {"product", "createdBy"})
    Optional<StockMovement> findWithDetailsByIdempotencyKey(String idempotencyKey);

    @Override
    @EntityGraph(attributePaths = {"product", "createdBy"})
    Page<StockMovement> findAll(Specification<StockMovement> spec, Pageable pageable);
}
