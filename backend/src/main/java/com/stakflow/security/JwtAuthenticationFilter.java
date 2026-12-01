package com.stakflow.security;

import com.stakflow.entity.User;
import com.stakflow.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_ATTR = "stakflow.auth.error";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider, UserRepository userRepository) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            request.setAttribute(AUTH_ERROR_ATTR, "Missing bearer token");
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Claims claims = jwtTokenProvider.parseClaims(token);
            Number uidClaim = claims.get("uid", Number.class);
            Number verClaim = claims.get("ver", Number.class);
            if (uidClaim == null) {
                throw new JwtException("Token missing user identifier");
            }

            Long userId = uidClaim.longValue();
            long tokenVersion = verClaim != null ? verClaim.longValue() : -1L;

            User user = userRepository.findById(userId).orElse(null);
            if (user == null) {
                request.setAttribute(AUTH_ERROR_ATTR, "User account no longer exists");
                SecurityContextHolder.clearContext();
            } else if (!user.isActive()) {
                request.setAttribute(AUTH_ERROR_ATTR, "User account is disabled");
                SecurityContextHolder.clearContext();
            } else if (!Objects.equals(user.getTokenVersion(), tokenVersion)) {
                request.setAttribute(AUTH_ERROR_ATTR, "Token has been invalidated");
                SecurityContextHolder.clearContext();
            } else {
                AuthenticatedUser principal = new AuthenticatedUser(
                        user.getId(),
                        user.getEmail(),
                        user.getRole(),
                        tokenVersion,
                        user.isActive()
                );
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        } catch (JwtException | IllegalArgumentException ex) {
            request.setAttribute(AUTH_ERROR_ATTR, "Invalid or expired authentication token");
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
