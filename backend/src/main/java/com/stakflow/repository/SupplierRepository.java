package com.stakflow.repository;

import com.stakflow.entity.Supplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    @Query("""
            SELECT s FROM Supplier s
            WHERE (:search IS NULL OR :search = ''
                OR LOWER(s.name) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(COALESCE(s.email, '')) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(COALESCE(s.phone, '')) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Supplier> searchSuppliers(@Param("search") String search, Pageable pageable);
}
