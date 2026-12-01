package com.stakflow.service;

import com.stakflow.dto.AuthResponse;
import com.stakflow.dto.ChangePasswordRequest;
import com.stakflow.dto.LoginRequest;
import com.stakflow.dto.UserResponse;
import com.stakflow.entity.RefreshToken;
import com.stakflow.entity.User;
import com.stakflow.enums.AuditAction;
import com.stakflow.repository.RefreshTokenRepository;
import com.stakflow.repository.UserRepository;
import com.stakflow.security.CurrentUserService;
import com.stakflow.security.JwtTokenProvider;
import com.stakflow.security.LoginRateLimiter;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    public static final String REFRESH_COOKIE_NAME = "stakflow_refresh_token";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";
    private static final int REFRESH_TOKEN_BYTES = 48;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final CurrentUserService currentUserService;
    private final LoginRateLimiter loginRateLimiter;
    private final AuditLogService auditLogService;
    private final SecureRandom secureRandom = new SecureRandom();
    private final long refreshExpirationMs;
    private final boolean cookieSecure;
    private final String cookieSameSite;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            CurrentUserService currentUserService,
            LoginRateLimiter loginRateLimiter,
            AuditLogService auditLogService,
            @Value("${app.jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs,
            @Value("${app.cookie.secure:false}") boolean cookieSecure,
            @Value("${app.cookie.same-site:Lax}") String cookieSameSite
    ) {
        if (refreshExpirationMs <= 0) {
            throw new IllegalStateException("Refresh token expiration must be positive");
        }
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.currentUserService = currentUserService;
        this.loginRateLimiter = loginRateLimiter;
        this.auditLogService = auditLogService;
        this.refreshExpirationMs = refreshExpirationMs;
        this.cookieSecure = cookieSecure;
        this.cookieSameSite = cookieSameSite;
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, DisabledException.class})
    public AuthResponse login(LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        loginRateLimiter.checkAllowed(httpRequest, normalizedEmail);

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            loginRateLimiter.recordFailure(httpRequest, normalizedEmail);
            if (user != null) {
                auditLogService.log(user, AuditAction.USER_LOGIN_FAILED, "USER", user.getId(),
                        "Failed login attempt for '" + user.getEmail() + "'");
            }
            throw new BadCredentialsException("Invalid email or password");
        }

        if (!user.isActive()) {
            loginRateLimiter.recordFailure(httpRequest, normalizedEmail);
            auditLogService.log(user, AuditAction.USER_LOGIN_FAILED, "USER", user.getId(),
                    "Disabled user attempted login: '" + user.getEmail() + "'");
            throw new DisabledException("User account is disabled");
        }

        loginRateLimiter.recordSuccess(httpRequest, normalizedEmail);

        String familyId = UUID.randomUUID().toString();
        String rawRefreshToken = createAndStoreRefreshToken(user, familyId);
        addRefreshCookie(httpResponse, rawRefreshToken);

        String accessToken = jwtTokenProvider.generateAccessToken(user);
        auditLogService.log(user, AuditAction.USER_LOGIN, "USER", user.getId(),
                "User logged in: '" + user.getEmail() + "'");

        return toAuthResponse(accessToken, user);
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, DisabledException.class})
    public AuthResponse refresh(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String rawToken = extractRefreshCookie(httpRequest);
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadCredentialsException("Refresh token cookie is missing");
        }

        String tokenHash = sha256Hex(rawToken);
        RefreshToken existing = refreshTokenRepository.findWithUserByTokenHash(tokenHash).orElse(null);
        if (existing == null) {
            clearRefreshCookie(httpResponse);
            throw new BadCredentialsException("Invalid refresh token");
        }

        LocalDateTime now = LocalDateTime.now();
        if (existing.isRevoked()) {
            refreshTokenRepository.revokeAllActiveByFamilyId(existing.getFamilyId(), now);
            clearRefreshCookie(httpResponse);
            throw new BadCredentialsException("Refresh token has been revoked");
        }

        if (existing.getExpiresAt().isBefore(now)) {
            existing.setRevoked(true);
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            clearRefreshCookie(httpResponse);
            throw new BadCredentialsException("Refresh token has expired");
        }

        User user = existing.getUser();
        if (!user.isActive()) {
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);
            clearRefreshCookie(httpResponse);
            throw new DisabledException("User account is disabled");
        }

        String newRawRefreshToken = generateRawToken();
        String newHash = sha256Hex(newRawRefreshToken);

        existing.setRevoked(true);
        existing.setRevokedAt(now);
        existing.setReplacedByHash(newHash);
        refreshTokenRepository.save(existing);

        persistRefreshToken(user, existing.getFamilyId(), newHash, now);
        addRefreshCookie(httpResponse, newRawRefreshToken);

        String accessToken = jwtTokenProvider.generateAccessToken(user);
        return toAuthResponse(accessToken, user);
    }

    @Transactional
    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String rawToken = extractRefreshCookie(httpRequest);
        if (rawToken != null && !rawToken.isBlank()) {
            String tokenHash = sha256Hex(rawToken);
            refreshTokenRepository.findWithUserByTokenHash(tokenHash).ifPresent(token -> {
                LocalDateTime now = LocalDateTime.now();
                refreshTokenRepository.revokeAllActiveByFamilyId(token.getFamilyId(), now);
                auditLogService.log(token.getUser(), AuditAction.USER_LOGOUT, "USER", token.getUser().getId(),
                        "User logged out: '" + token.getUser().getEmail() + "'");
            });
        }
        clearRefreshCookie(httpResponse);
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser() {
        return toUserResponse(currentUserService.requireCurrentUser());
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request, HttpServletResponse httpResponse) {
        User user = currentUserService.requireCurrentUser();
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("New password must be different from the current password");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.incrementTokenVersion();
        userRepository.save(user);

        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), LocalDateTime.now());
        clearRefreshCookie(httpResponse);

        auditLogService.log(user, AuditAction.PASSWORD_CHANGED, "USER", user.getId(),
                "Password changed for '" + user.getEmail() + "'");
    }

    private String createAndStoreRefreshToken(User user, String familyId) {
        String rawToken = generateRawToken();
        String tokenHash = sha256Hex(rawToken);
        persistRefreshToken(user, familyId, tokenHash, LocalDateTime.now());
        return rawToken;
    }

    private void persistRefreshToken(User user, String familyId, String tokenHash, LocalDateTime now) {
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setFamilyId(familyId);
        refreshToken.setTokenHash(tokenHash);
        refreshToken.setExpiresAt(now.plus(Duration.ofMillis(refreshExpirationMs)));
        refreshToken.setRevoked(false);
        refreshTokenRepository.save(refreshToken);
    }

    private String generateRawToken() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (REFRESH_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void addRefreshCookie(HttpServletResponse response, String rawToken) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, rawToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ofMillis(refreshExpirationMs))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private AuthResponse toAuthResponse(String accessToken, User user) {
        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                toUserResponse(user)
        );
    }

    public static UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt()
        );
    }
}
