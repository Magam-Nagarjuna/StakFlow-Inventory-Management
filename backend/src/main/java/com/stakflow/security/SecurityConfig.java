package com.stakflow.security;

import com.stakflow.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] COOKIE_PROTECTED_ENDPOINTS = {
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout"
    };

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookiePath("/");

        CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();
        csrfRequestHandler.setCsrfRequestAttributeName(null);

        RequestMatcher cookieCsrfMatcher = request -> isCookieAuthEndpoint(request);

        return http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(csrfRequestHandler)
                        .requireCsrfProtectionMatcher(cookieCsrfMatcher)
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout")
                                .permitAll()
                        .requestMatchers("/api/v1/auth/me", "/api/v1/auth/change-password").authenticated()

                        // User management & audit logs: ADMIN only
                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/audit-logs/**").hasRole("ADMIN")

                        // Stock adjustments: ADMIN only
                        .requestMatchers(HttpMethod.POST, "/api/v1/inventory/adjustments").hasRole("ADMIN")

                        // Products, Categories, Suppliers: read for ADMIN/STAFF, write for ADMIN only
                        .requestMatchers(HttpMethod.GET, "/api/v1/products/**", "/api/v1/categories/**", "/api/v1/suppliers/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        .requestMatchers("/api/v1/products/**", "/api/v1/categories/**", "/api/v1/suppliers/**")
                                .hasRole("ADMIN")

                        // Inventory & stock movements (reports): read for ADMIN/STAFF
                        .requestMatchers(HttpMethod.GET, "/api/v1/inventory/**", "/api/v1/stock-movements/**")
                                .hasAnyRole("ADMIN", "STAFF")

                        // Purchases & Sales: create and view for ADMIN/STAFF
                        .requestMatchers(HttpMethod.GET, "/api/v1/purchases/**", "/api/v1/sales/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/v1/purchases", "/api/v1/sales")
                                .hasAnyRole("ADMIN", "STAFF")

                        // Dashboard, Reports & Stock Alerts
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/profit/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/dashboard/**", "/api/v1/reports/**", "/api/v1/alerts/**")
                                .hasAnyRole("ADMIN", "STAFF")

                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public UserDetailsService userDetailsService(UserRepository userRepository) {
        return username -> userRepository.findByEmailIgnoreCase(username)
                .map(user -> new AuthenticatedUser(
                        user.getId(),
                        user.getEmail(),
                        user.getRole(),
                        user.getTokenVersion() != null ? user.getTokenVersion() : 0L,
                        user.isActive()
                ))
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private boolean isCookieAuthEndpoint(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        for (String endpoint : COOKIE_PROTECTED_ENDPOINTS) {
            if (endpoint.equals(uri)) {
                return true;
            }
        }
        return false;
    }
}
