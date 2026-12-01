package com.stakflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.stakflow.repository.SaleRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.repository.SupplierRepository;
import com.stakflow.repository.UserRepository;
import java.time.LocalDate;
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

@SpringBootTest
@AutoConfigureMockMvc
class Phase5AnalyticsReportsAlertsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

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
    private User staffUser;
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
        adminUser.setName("P5 Admin " + runTag);
        adminUser.setEmail("p5admin-" + runTag + "@stakflow.test");
        adminUser.setPasswordHash(passwordEncoder.encode("AdminPass123!"));
        adminUser.setRole(UserRole.ADMIN);
        adminUser.setActive(true);
        adminUser = userRepository.save(adminUser);
        createdUserIds.add(adminUser.getId());

        staffUser = new User();
        staffUser.setName("P5 Staff " + runTag);
        staffUser.setEmail("p5staff-" + runTag + "@stakflow.test");
        staffUser.setPasswordHash(passwordEncoder.encode("StaffPass123!"));
        staffUser.setRole(UserRole.STAFF);
        staffUser.setActive(true);
        staffUser = userRepository.save(staffUser);
        createdUserIds.add(staffUser.getId());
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
    void analyticsGrossProfitSnapshotsAlertsCsvAndRbacWorkEndToEnd() throws Exception {
        String adminJwt = loginToken(adminUser.getEmail(), "AdminPass123!");
        String staffJwt = loginToken(staffUser.getEmail(), "StaffPass123!");

        // Create category & supplier
        Long categoryId = createCategory(adminJwt, "P5Cat-" + runTag);
        Long supplierId = createSupplier(adminJwt, "P5Sup-" + runTag);

        // Product 1: initial stock=0 (OUT_OF_STOCK), cost=10, sell=25, reorder=3
        Long prod1Id = createProduct(adminJwt, "P5SKU1-" + runTag, "=MaliciousName-" + runTag,
                categoryId, "10.00", "25.00", 0, 3);
        // Product 2: initial stock=2 (LOW_STOCK), cost=5, sell=12, reorder=5
        Long prod2Id = createProduct(adminJwt, "P5SKU2-" + runTag, "NormalProd-" + runTag,
                categoryId, "5.00", "12.00", 2, 5);

        // Alerts check: prod1 is OUT_OF_STOCK, prod2 is LOW_STOCK
        mockMvc.perform(get("/api/v1/alerts")
                        .header("Authorization", "Bearer " + staffJwt)
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outOfStockCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.lowStockCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // Purchase 5 units of prod1 @ 10.00 -> stock becomes 5 (no longer an alert!)
        Long purId = createPurchase(adminJwt, supplierId, prod1Id, 5, "10.00");

        // Sale 1: 2 units of prod1 @ 25.00 (cost snapshot = 10.00 -> profit = 30.00)
        Long sale1Id = createSale(adminJwt, "=FormulaCustomer", prod1Id, 2);

        // Update prod1 costPrice to 18.00 and sell 1 more unit @ 25.00 (cost snapshot = 18.00 -> profit = 7.00)
        mockMvc.perform(put("/api/v1/products/" + prod1Id)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "P5SKU1-%s",
                                  "name": "=MaliciousName-%s",
                                  "categoryId": %d,
                                  "costPrice": 18.00,
                                  "sellingPrice": 25.00,
                                  "reorderLevel": 3,
                                  "unit": "pcs",
                                  "active": true
                                }
                                """.formatted(runTag, runTag, categoryId)))
                .andExpect(status().isOk());

        Long sale2Id = createSale(adminJwt, "NormalCustomer", prod1Id, 1);

        // Now prod1 stock is 2 (<= reorder 3 -> LOW_STOCK!). Verify alerts update automatically!
        MvcResult alertsRes = mockMvc.perform(get("/api/v1/alerts")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("severity", "LOW_STOCK")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(alertsRes.getResponse().getContentAsString()).contains("P5SKU1-" + runTag);

        // Verify Profit report (ADMIN) reflects historical snapshots:
        // Sale 1: rev 50, cogs 20, profit 30; Sale 2: rev 25, cogs 18, profit 7 -> total profit = 37.00
        String today = LocalDate.now().toString();
        MvcResult profitRes = mockMvc.perform(get("/api/v1/reports/profit")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode profitJson = objectMapper.readTree(profitRes.getResponse().getContentAsString());
        JsonNode prod1ProfitRow = findProductRow(profitJson.get("items").get("content"), prod1Id);
        assertThat(prod1ProfitRow).isNotNull();
        assertThat(prod1ProfitRow.get("unitsSold").asLong()).isEqualTo(3L);
        assertThat(prod1ProfitRow.get("salesRevenue").decimalValue()).isEqualByComparingTo("75.00");
        assertThat(prod1ProfitRow.get("costOfGoodsSold").decimalValue()).isEqualByComparingTo("38.00");
        assertThat(prod1ProfitRow.get("grossProfit").decimalValue()).isEqualByComparingTo("37.00");

        // Verify ADMIN dashboard endpoints
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.costAndProfitRestricted").value(false))
                .andExpect(jsonPath("$.inventoryValuation").isNumber())
                .andExpect(jsonPath("$.grossProfit").isNumber());

        mockMvc.perform(get("/api/v1/dashboard/sales-trend")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].grossProfit").isNumber());

        mockMvc.perform(get("/api/v1/dashboard/purchase-trend")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].expenditure").isNumber());

        mockMvc.perform(get("/api/v1/dashboard/category-distribution")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/dashboard/top-products")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").isNotEmpty());

        mockMvc.perform(get("/api/v1/dashboard/recent-activity")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].activityType").isNotEmpty());

        // Verify STAFF access & sensitive cost/profit restriction
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.costAndProfitRestricted").value(true))
                .andExpect(jsonPath("$.inventoryValuation").isEmpty())
                .andExpect(jsonPath("$.grossProfit").isEmpty());

        mockMvc.perform(get("/api/v1/reports/inventory")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.costRestricted").value(true))
                .andExpect(jsonPath("$.totalCostValuation").isEmpty());

        mockMvc.perform(get("/api/v1/reports/profit")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/reports/profit/export")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isForbidden());

        // Verify CSV exports & formula injection neutralization
        MvcResult salesCsv = mockMvc.perform(get("/api/v1/reports/sales/export")
                        .header("Authorization", "Bearer " + staffJwt)
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/csv")))
                .andReturn();
        assertThat(salesCsv.getResponse().getContentAsString()).contains("\"'=FormulaCustomer\"");

        MvcResult invCsv = mockMvc.perform(get("/api/v1/reports/inventory/export")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(invCsv.getResponse().getContentAsString()).doesNotContain("Cost Price");
        assertThat(invCsv.getResponse().getContentAsString()).contains("\"'=MaliciousName-" + runTag + "\"");

        // Verify empty date-range handling & invalid date-range 400
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", "2000-01-01")
                        .param("endDate", "2000-01-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSalesRevenue").value(0))
                .andExpect(jsonPath("$.totalPurchaseExpenditure").value(0))
                .andExpect(jsonPath("$.grossProfit").value(0));

        mockMvc.perform(get("/api/v1/reports/sales")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("startDate", "2026-12-10")
                        .param("endDate", "2026-12-01"))
                .andExpect(status().isBadRequest());

        assertThat(purId).isPositive();
        assertThat(sale1Id).isPositive();
        assertThat(sale2Id).isPositive();
        assertThat(prod2Id).isPositive();
    }

    private JsonNode findProductRow(JsonNode arrayNode, Long productId) {
        for (JsonNode node : arrayNode) {
            if (node.get("productId").asLong() == productId) {
                return node;
            }
        }
        return null;
    }

    private String loginToken(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private Long createCategory(String jwt, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
        createdCategoryIds.add(id);
        return id;
    }

    private Long createSupplier(String jwt, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
        createdSupplierIds.add(id);
        return id;
    }

    private Long createProduct(
            String jwt,
            String sku,
            String name,
            Long categoryId,
            String costPrice,
            String sellingPrice,
            int stockQuantity,
            int reorderLevel
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "%s",
                                  "name": "%s",
                                  "categoryId": %d,
                                  "costPrice": %s,
                                  "sellingPrice": %s,
                                  "stockQuantity": %d,
                                  "reorderLevel": %d,
                                  "unit": "pcs"
                                }
                                """.formatted(sku, name, categoryId, costPrice, sellingPrice, stockQuantity, reorderLevel)))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
        createdProductIds.add(id);
        return id;
    }

    private Long createPurchase(String jwt, Long supplierId, Long productId, int qty, String unitCost) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "supplierId": %d,
                                  "items": [{"productId": %d, "quantity": %d, "unitCost": %s}]
                                }
                                """.formatted(supplierId, productId, qty, unitCost)))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
        createdPurchaseIds.add(id);
        return id;
    }

    private Long createSale(String jwt, String customerName, Long productId, int qty) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "%s",
                                  "items": [{"productId": %d, "quantity": %d}]
                                }
                                """.formatted(customerName, productId, qty)))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
        createdSaleIds.add(id);
        return id;
    }
}
