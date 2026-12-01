package com.stakflow.service;

import com.stakflow.dto.AuditLogResponse;
import com.stakflow.dto.PagedResponse;
import com.stakflow.entity.AuditLog;
import com.stakflow.entity.User;
import com.stakflow.enums.AuditAction;
import com.stakflow.repository.AuditLogRepository;
import com.stakflow.security.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final CurrentUserService currentUserService;

    public AuditLogService(AuditLogRepository auditLogRepository, CurrentUserService currentUserService) {
        this.auditLogRepository = auditLogRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public void log(AuditAction action, String entityType, Long entityId, String details) {
        log(currentUserService.getCurrentUserOrNull(), action, entityType, entityId, details);
    }

    @Transactional
    public void log(User user, AuditAction action, String entityType, Long entityId, String details) {
        AuditLog entry = new AuditLog();
        entry.setUser(user);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDetails(details != null && details.length() > 1000 ? details.substring(0, 1000) : details);
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> findAll(String entityType, AuditAction action, Long entityId, Pageable pageable) {
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("entityType")), entityType.trim().toUpperCase()));
            }
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (entityId != null) {
                predicates.add(cb.equal(root.get("entityId"), entityId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<AuditLogResponse> page = auditLogRepository.findAll(spec, pageable).map(this::toResponse);
        return PagedResponse.from(page);
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getUser() != null ? log.getUser().getId() : null,
                log.getUser() != null ? log.getUser().getEmail() : null,
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getDetails(),
                log.getCreatedAt()
        );
    }
}
