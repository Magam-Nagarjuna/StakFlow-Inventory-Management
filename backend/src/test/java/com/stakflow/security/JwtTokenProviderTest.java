package com.stakflow.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stakflow.entity.User;
import com.stakflow.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import java.util.Date;
import org.junit.jupiter.api.Test;

class JwtTokenProviderTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void rejectsBlankOrShortSecrets() {
        assertThatThrownBy(() -> new JwtTokenProvider("", 900_000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        assertThatThrownBy(() -> new JwtTokenProvider("too-short-secret", 900_000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void rejectsExpirationAboveFifteenMinutes() {
        assertThatThrownBy(() -> new JwtTokenProvider(VALID_SECRET, 900_001L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("15 minutes");

        assertThatThrownBy(() -> new JwtTokenProvider(VALID_SECRET, 0L))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void generatesFifteenMinuteTokenAndRejectsExpiredToken() throws InterruptedException {
        JwtTokenProvider provider = new JwtTokenProvider(VALID_SECRET, 900_000L);
        User user = new User();
        user.setId(42L);
        user.setEmail("admin@stakflow.local");
        user.setRole(UserRole.ADMIN);
        user.setTokenVersion(3L);

        String token = provider.generateAccessToken(user);
        Claims claims = provider.parseClaims(token);

        assertThat(claims.getSubject()).isEqualTo("admin@stakflow.local");
        assertThat(claims.get("uid", Long.class)).isEqualTo(42L);
        assertThat(claims.get("role", String.class)).isEqualTo("ADMIN");
        assertThat(claims.get("ver", Long.class)).isEqualTo(3L);
        Date issuedAt = claims.getIssuedAt();
        Date expiration = claims.getExpiration();
        assertThat(expiration.getTime() - issuedAt.getTime()).isEqualTo(900_000L);

        JwtTokenProvider shortLived = new JwtTokenProvider(VALID_SECRET, 5L);
        String expiringToken = shortLived.generateAccessToken(user);
        Thread.sleep(25L);
        assertThatThrownBy(() -> shortLived.parseClaims(expiringToken))
                .isInstanceOf(ExpiredJwtException.class);
    }
}
