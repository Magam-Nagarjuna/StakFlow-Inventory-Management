package com.stakflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stakflow.entity.User;
import com.stakflow.enums.AuditAction;
import com.stakflow.enums.UserRole;
import com.stakflow.repository.UserRepository;
import com.stakflow.service.AuditLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminBootstrapInitializerTest {

    @Test
    void skipsWhenAdminAlreadyExistsOrEnvNotConfigured() {
        UserRepository userRepo = mock(UserRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();

        when(userRepo.countByRole(UserRole.ADMIN)).thenReturn(1L);
        AdminBootstrapInitializer existingAdmin = new AdminBootstrapInitializer(
                userRepo, encoder, auditLogService, "Admin", "admin@stakflow.test", "StrongPass123!");
        existingAdmin.run(new DefaultApplicationArguments());
        verify(userRepo, never()).save(any());

        when(userRepo.countByRole(UserRole.ADMIN)).thenReturn(0L);
        AdminBootstrapInitializer missingEnv = new AdminBootstrapInitializer(
                userRepo, encoder, auditLogService, "", "", "");
        missingEnv.run(new DefaultApplicationArguments());
        verify(userRepo, never()).save(any());
    }

    @Test
    void rejectsWeakBootstrapPassword() {
        UserRepository userRepo = mock(UserRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        when(userRepo.countByRole(UserRole.ADMIN)).thenReturn(0L);

        AdminBootstrapInitializer weak = new AdminBootstrapInitializer(
                userRepo, new BCryptPasswordEncoder(), auditLogService, "Admin", "admin@stakflow.test", "short");

        assertThatThrownBy(() -> weak.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BOOTSTRAP_ADMIN_PASSWORD");
    }

    @Test
    void bootstrapsAdminFromEnvironmentVariablesWithBCryptHash() {
        UserRepository userRepo = mock(UserRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();

        when(userRepo.countByRole(UserRole.ADMIN)).thenReturn(0L);
        when(userRepo.existsByEmailIgnoreCase("admin@stakflow.test")).thenReturn(false);
        when(userRepo.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(1L);
            return u;
        });

        AdminBootstrapInitializer initializer = new AdminBootstrapInitializer(
                userRepo, encoder, auditLogService, "Initial Admin", "ADMIN@stakflow.test", "BootstrapPass123!");
        initializer.run(new DefaultApplicationArguments());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepo).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("admin@stakflow.test");
        assertThat(saved.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(saved.isActive()).isTrue();
        assertThat(encoder.matches("BootstrapPass123!", saved.getPasswordHash())).isTrue();
        verify(auditLogService).log(eq(saved), eq(AuditAction.ADMIN_BOOTSTRAPPED), eq("USER"), eq(1L), any());
    }
}
