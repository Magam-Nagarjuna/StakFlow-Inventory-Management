package com.stakflow.service;

import com.stakflow.dto.PagedResponse;
import com.stakflow.dto.StaffCreateRequest;
import com.stakflow.dto.UserResponse;
import com.stakflow.entity.User;
import com.stakflow.enums.AuditAction;
import com.stakflow.enums.UserRole;
import com.stakflow.exception.BusinessConflictException;
import com.stakflow.exception.DuplicateResourceException;
import com.stakflow.exception.ResourceNotFoundException;
import com.stakflow.repository.RefreshTokenRepository;
import com.stakflow.repository.UserRepository;
import com.stakflow.security.CurrentUserService;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    public UserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            CurrentUserService currentUserService,
            AuditLogService auditLogService
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.currentUserService = currentUserService;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public UserResponse createStaff(StaffCreateRequest request) {
        if (request.role() != null && request.role() != UserRole.STAFF) {
            throw new AccessDeniedException("Role escalation is not permitted; only STAFF users can be created");
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("User with email '" + normalizedEmail + "' already exists");
        }

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.STAFF);
        user.setActive(true);

        User saved = userRepository.save(user);
        auditLogService.log(AuditAction.USER_CREATED, "USER", saved.getId(),
                "Created STAFF user '" + saved.getEmail() + "'");
        return AuthService.toUserResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<UserResponse> getAll(Pageable pageable) {
        Page<UserResponse> page = userRepository.findAll(pageable).map(AuthService::toUserResponse);
        return PagedResponse.from(page);
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        User user = getEntityById(id);
        return AuthService.toUserResponse(user);
    }

    @Transactional
    public UserResponse activate(Long id) {
        User user = getEntityById(id);
        if (user.getRole() == UserRole.ADMIN) {
            throw new BusinessConflictException("Administrator accounts cannot be modified via staff activation");
        }
        user.setActive(true);
        User saved = userRepository.save(user);
        auditLogService.log(AuditAction.USER_ACTIVATED, "USER", saved.getId(),
                "Activated user '" + saved.getEmail() + "'");
        return AuthService.toUserResponse(saved);
    }

    @Transactional
    public UserResponse deactivate(Long id) {
        User user = getEntityById(id);
        if (user.getRole() == UserRole.ADMIN) {
            throw new BusinessConflictException("Administrator accounts cannot be deactivated via staff management");
        }
        currentUserService.getAuthenticatedPrincipal().ifPresent(principal -> {
            if (principal.getId().equals(id)) {
                throw new BusinessConflictException("You cannot deactivate your own account");
            }
        });

        user.setActive(false);
        user.incrementTokenVersion();
        User saved = userRepository.save(user);
        refreshTokenRepository.revokeAllActiveByUserId(id, LocalDateTime.now());

        auditLogService.log(AuditAction.USER_DEACTIVATED, "USER", saved.getId(),
                "Deactivated user '" + saved.getEmail() + "'");
        return AuthService.toUserResponse(saved);
    }

    private User getEntityById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));
    }
}
