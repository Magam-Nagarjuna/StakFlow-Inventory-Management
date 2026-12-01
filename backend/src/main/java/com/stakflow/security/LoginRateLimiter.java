package com.stakflow.security;

import com.stakflow.exception.TooManyRequestsException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LoginRateLimiter {

    private final int maxFailedAttempts;
    private final int maxIpAttempts;
    private final long windowSeconds;
    private final ConcurrentMap<String, Deque<Long>> failedByIpAndEmail = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Deque<Long>> attemptsByIp = new ConcurrentHashMap<>();

    public LoginRateLimiter(
            @Value("${app.security.login-rate-limit.max-failed-attempts:5}") int maxFailedAttempts,
            @Value("${app.security.login-rate-limit.max-ip-attempts:30}") int maxIpAttempts,
            @Value("${app.security.login-rate-limit.window-seconds:60}") long windowSeconds
    ) {
        this.maxFailedAttempts = Math.max(1, maxFailedAttempts);
        this.maxIpAttempts = Math.max(1, maxIpAttempts);
        this.windowSeconds = Math.max(1L, windowSeconds);
    }

    public void checkAllowed(HttpServletRequest request, String email) {
        long now = Instant.now().getEpochSecond();
        String clientIp = extractClientIp(request);

        checkAndRecord(attemptsByIp, clientIp, maxIpAttempts, now,
                "Too many login requests from this IP address. Please try again later.");

        String key = buildIpEmailKey(clientIp, email);
        Deque<Long> failures = failedByIpAndEmail.get(key);
        if (failures != null) {
            synchronized (failures) {
                pruneExpired(failures, now);
                if (failures.size() >= maxFailedAttempts) {
                    long oldest = failures.peekFirst() != null ? failures.peekFirst() : now;
                    long retryAfter = Math.max(1L, windowSeconds - (now - oldest));
                    throw new TooManyRequestsException(
                            "Too many failed login attempts. Please wait before trying again.", retryAfter);
                }
            }
        }
    }

    public void recordFailure(HttpServletRequest request, String email) {
        long now = Instant.now().getEpochSecond();
        String key = buildIpEmailKey(extractClientIp(request), email);
        Deque<Long> failures = failedByIpAndEmail.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (failures) {
            pruneExpired(failures, now);
            failures.addLast(now);
        }
    }

    public void recordSuccess(HttpServletRequest request, String email) {
        String key = buildIpEmailKey(extractClientIp(request), email);
        failedByIpAndEmail.remove(key);
    }

    private void checkAndRecord(
            ConcurrentMap<String, Deque<Long>> map,
            String key,
            int limit,
            long now,
            String message
    ) {
        Deque<Long> timestamps = map.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            pruneExpired(timestamps, now);
            if (timestamps.size() >= limit) {
                long oldest = timestamps.peekFirst() != null ? timestamps.peekFirst() : now;
                long retryAfter = Math.max(1L, windowSeconds - (now - oldest));
                throw new TooManyRequestsException(message, retryAfter);
            }
            timestamps.addLast(now);
        }
    }

    private void pruneExpired(Deque<Long> timestamps, long now) {
        long cutoff = now - windowSeconds;
        while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
            timestamps.pollFirst();
        }
    }

    private String buildIpEmailKey(String clientIp, String email) {
        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        return clientIp + "|" + normalizedEmail;
    }

    public String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr != null ? remoteAddr : "unknown";
    }
}
