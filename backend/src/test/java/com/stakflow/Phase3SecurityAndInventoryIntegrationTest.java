package com.stakflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stakflow.entity.User;
import com.stakflow.enums.UserRole;
import com.stakflow.repository.AuditLogRepository;
import com.stakflow.repository.CategoryRepository;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.PurchaseRepository;
import com.stakflow.repository.RefreshTokenRepository;
import com.stakflow.repository.SaleRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.repository.SupplierRepository;
import com.stakflow.repository.UserRepository;
import com.stakflow.service.AuthService;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "app.security.login-rate-limit.max-failed-attempts=3",
        "app.security.login-rate-limit.max-ip-attempts=100",
        "app.security.login-rate-limit.window-seconds=60"
})
@AutoConfigureMockMvc
class Phase3SecurityAndInventoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private SupplierRepository supplierRepository;

    @Autowired
    private PurchaseRepository purchaseRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    private String runTag;
    private User adminUser;
    private final List<Long> createdSaleIds = new ArrayList<>();
    private final List<Long> createdPurchaseIds = new ArrayList<>();
    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> createdSupplierIds = new ArrayList<>();
    private final List<Long> createdCategoryIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        runTag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        adminUser = new User();
        adminUser.setName("Test Admin " + runTag);
        adminUser.setEmail("admin-" + runTag + "@stakflow.test");
        adminUser.setPasswordHash(passwordEncoder.encode("AdminPass123!"));
        adminUser.setRole(UserRole.ADMIN);
        adminUser.setActive(true);
        adminUser = userRepository.save(adminUser);
        createdUserIds.add(adminUser.getId());
    }

    @AfterEach
    void tearDown() {
        for (Long saleId : createdSaleIds) {
            saleRepository.deleteById(saleId);
        }
        for (Long purchaseId : createdPurchaseIds) {
            purchaseRepository.deleteById(purchaseId);
        }
        for (Long productId : createdProductIds) {
            stockMovementRepository.findAll().stream()
                    .filter(m -> m.getProduct().getId().equals(productId))
                    .forEach(stockMovementRepository::delete);
            productRepository.deleteById(productId);
        }
        for (Long supplierId : createdSupplierIds) {
            supplierRepository.deleteById(supplierId);
        }
        for (Long categoryId : createdCategoryIds) {
            categoryRepository.deleteById(categoryId);
        }
        if (!createdUserIds.isEmpty()) {
            auditLogRepository.findAll().stream()
                    .filter(a -> a.getUser() != null && createdUserIds.contains(a.getUser().getId()))
                    .forEach(auditLogRepository::delete);
            for (Long userId : createdUserIds) {
                userRepository.deleteById(userId);
            }
        }
    }

    @Test
    void publicHealthWorksAndUnauthenticatedBusinessEndpointsReturnConsistent401() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/v1/products"));

        mockMvc.perform(get("/api/v1/products")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void loginRefreshRotationLogoutCsrfAndRateLimitingWork() throws Exception {
        // Invalid login attempts trigger 401 then 429 rate limit
        String badLoginJson = """
                {"email":"%s","password":"WrongPassword!"}
                """.formatted(adminUser.getEmail());

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(badLoginJson))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401));
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badLoginJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));

        // Login with another valid user succeeds and emits HttpOnly refresh cookie + XSRF-TOKEN cookie
        User staffUser = createStaffDirectly("staff-rot-" + runTag + "@stakflow.test", "StaffPass123!");
        MvcResult loginResult = login(staffUser.getEmail(), "StaffPass123!");

        String loginBody = loginResult.getResponse().getContentAsString();
        assertThat(loginBody).doesNotContain("passwordHash");
        assertThat(loginBody).doesNotContain("refreshToken");

        JsonNode loginJson = objectMapper.readTree(loginBody);
        String accessToken1 = loginJson.get("accessToken").asText();
        assertThat(loginJson.get("expiresInSeconds").asLong()).isEqualTo(900L);

        Cookie refreshCookie1 = loginResult.getResponse().getCookie(AuthService.REFRESH_COOKIE_NAME);
        Cookie xsrfCookie = loginResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(refreshCookie1).isNotNull();
        assertThat(refreshCookie1.isHttpOnly()).isTrue();
        assertThat(xsrfCookie).isNotNull();

        // /auth/me works with access token
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(staffUser.getEmail()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        // CSRF protection rejects /refresh without X-XSRF-TOKEN header
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie1, xsrfCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // /refresh with cookie + X-XSRF-TOKEN rotates refresh token
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie1, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        Cookie refreshCookie2 = refreshResult.getResponse().getCookie(AuthService.REFRESH_COOKIE_NAME);
        assertThat(refreshCookie2).isNotNull();
        assertThat(refreshCookie2.getValue()).isNotEqualTo(refreshCookie1.getValue());

        // Replaying already-rotated refreshCookie1 fails and revokes the family
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie1, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Consequently refreshCookie2 in the compromised family is also revoked
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie2, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isUnauthorized());

        // Fresh login then logout revokes token and clears cookie
        MvcResult login2 = login(staffUser.getEmail(), "StaffPass123!");
        Cookie refreshAfterLogin2 = login2.getResponse().getCookie(AuthService.REFRESH_COOKIE_NAME);
        Cookie xsrf2 = login2.getResponse().getCookie("XSRF-TOKEN");

        MvcResult logoutResult = mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(refreshAfterLogin2, xsrf2)
                        .header("X-XSRF-TOKEN", xsrf2.getValue()))
                .andExpect(status().isNoContent())
                .andReturn();

        Cookie cleared = logoutResult.getResponse().getCookie(AuthService.REFRESH_COOKIE_NAME);
        assertThat(cleared).isNotNull();
        assertThat(cleared.getMaxAge()).isZero();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshAfterLogin2, xsrf2)
                        .header("X-XSRF-TOKEN", xsrf2.getValue()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordInvalidatesExistingJwtAndAllowsNewPassword() throws Exception {
        User staffUser = createStaffDirectly("staff-pw-" + runTag + "@stakflow.test", "OldPass123!");
        MvcResult loginRes = login(staffUser.getEmail(), "OldPass123!");
        String oldJwt = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("accessToken").asText();

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + oldJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"OldPass123!","newPassword":"NewPass123!"}
                                """))
                .andExpect(status().isNoContent());

        // Old JWT is immediately rejected due to tokenVersion increment
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + oldJwt))
                .andExpect(status().isUnauthorized());

        // Old password fails, new password succeeds
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"OldPass123!"}
                                """.formatted(staffUser.getEmail())))
                .andExpect(status().isUnauthorized());

        login(staffUser.getEmail(), "NewPass123!");
    }

    @Test
    void adminStaffRbacDisabledRejectionRoleEscalationAndInventoryFlowWork() throws Exception {
        String adminJwt = extractToken(login(adminUser.getEmail(), "AdminPass123!"));

        // Admin cannot escalate to ADMIN via staff creation endpoint
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Escalated","email":"esc-%s@stakflow.test","password":"Password123!","role":"ADMIN"}
                                """.formatted(runTag)))
                .andExpect(status().isForbidden());

        // No public registration allowed
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Public Admin","email":"pub-%s@stakflow.test","password":"Password123!","role":"ADMIN"}
                                """.formatted(runTag)))
                .andExpect(status().isUnauthorized());

        // Admin creates STAFF user
        MvcResult staffCreateRes = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Staff User","email":"staff-%s@stakflow.test","password":"StaffPass123!"}
                                """.formatted(runTag)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        Long staffId = objectMapper.readTree(staffCreateRes.getResponse().getContentAsString()).get("id").asLong();
        createdUserIds.add(staffId);

        String staffEmail = "staff-" + runTag + "@stakflow.test";
        String staffJwt = extractToken(login(staffEmail, "StaffPass123!"));

        // ADMIN creates category, supplier, product
        MvcResult catRes = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Cat-%s","description":"Electronics"}
                                """.formatted(runTag)))
                .andExpect(status().isCreated())
                .andReturn();
        Long categoryId = objectMapper.readTree(catRes.getResponse().getContentAsString()).get("id").asLong();
        createdCategoryIds.add(categoryId);

        MvcResult supRes = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sup-%s","email":"sup-%s@stakflow.test"}
                                """.formatted(runTag, runTag)))
                .andExpect(status().isCreated())
                .andReturn();
        Long supplierId = objectMapper.readTree(supRes.getResponse().getContentAsString()).get("id").asLong();
        createdSupplierIds.add(supplierId);

        MvcResult prodRes = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "SKU-%s",
                                  "name": "Widget %s",
                                  "categoryId": %d,
                                  "costPrice": 10.00,
                                  "sellingPrice": 18.00,
                                  "stockQuantity": 5,
                                  "reorderLevel": 3,
                                  "unit": "pcs"
                                }
                                """.formatted(runTag, runTag, categoryId)))
                .andExpect(status().isCreated())
                .andReturn();
        Long productId = objectMapper.readTree(prodRes.getResponse().getContentAsString()).get("id").asLong();
        createdProductIds.add(productId);

        // STAFF can read products, categories, suppliers, inventory, stock-movements
        mockMvc.perform(get("/api/v1/products").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/categories").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/suppliers").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/inventory").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/stock-movements").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk());

        // STAFF is forbidden (403) from user management, audit logs, stock adjustments, and catalog writes
        mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"adjustmentType":"INCREASE","quantity":2,"reason":"Count"}
                                """.formatted(productId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"BlockedCat-%s"}
                                """.formatted(runTag)))
                .andExpect(status().isForbidden());

        // STAFF can create & view purchases and sales, and createdById comes from authenticated principal
        MvcResult purchaseRes = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "items": [{"productId": %d, "quantity": 10, "unitCost": 10.00}]
                                }
                                """.formatted(supplierId, productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdById").value(staffId))
                .andReturn();
        createdPurchaseIds.add(objectMapper.readTree(purchaseRes.getResponse().getContentAsString()).get("id").asLong());

        MvcResult saleRes = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Walk-in",
                                  "items": [{"productId": %d, "quantity": 4}]
                                }
                                """.formatted(productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdById").value(staffId))
                .andReturn();
        createdSaleIds.add(objectMapper.readTree(saleRes.getResponse().getContentAsString()).get("id").asLong());

        // ADMIN performs stock adjustment and reads audit logs (with principal userId populated)
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"adjustmentType":"DECREASE","quantity":1,"reason":"Damaged unit"}
                                """.formatted(productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdById").value(adminUser.getId()))
                .andExpect(jsonPath("$.currentStock").value(10));

        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("entityType", "PRODUCT")
                        .param("entityId", String.valueOf(productId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].userId").value(adminUser.getId()))
                .andExpect(jsonPath("$.content[0].userEmail").value(adminUser.getEmail()));

        // ADMIN deactivates STAFF -> existing JWT and future login are rejected
        mockMvc.perform(patch("/api/v1/users/" + staffId + "/deactivate")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/v1/products")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StaffPass123!"}
                                """.formatted(staffEmail)))
                .andExpect(status().isUnauthorized());

        // ADMIN reactivates STAFF -> login works again
        mockMvc.perform(patch("/api/v1/users/" + staffId + "/activate")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        login(staffEmail, "StaffPass123!");
    }

    private User createStaffDirectly(String email, String rawPassword) {
        User staff = new User();
        staff.setName("Staff " + runTag);
        staff.setEmail(email);
        staff.setPasswordHash(passwordEncoder.encode(rawPassword));
        staff.setRole(UserRole.STAFF);
        staff.setActive(true);
        User saved = userRepository.save(staff);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private MvcResult login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
    }

    private String extractToken(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
