package com.stakflow.security;

import com.stakflow.entity.User;
import com.stakflow.repository.UserRepository;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public Optional<AuthenticatedUser> getAuthenticatedPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthenticatedUser authenticatedUser) {
            return Optional.of(authenticatedUser);
        }
        return Optional.empty();
    }

    public User getCurrentUserOrNull() {
        return getAuthenticatedPrincipal()
                .map(principal -> userRepository.getReferenceById(principal.getId()))
                .orElse(null);
    }

    public User requireCurrentUser() {
        AuthenticatedUser principal = getAuthenticatedPrincipal()
                .orElseThrow(() -> new IllegalStateException("No authenticated user in security context"));
        return userRepository.findById(principal.getId())
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found: " + principal.getId()));
    }
}
