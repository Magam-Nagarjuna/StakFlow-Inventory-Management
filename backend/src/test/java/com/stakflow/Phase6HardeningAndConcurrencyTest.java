package com.stakflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stakflow.dto.PurchaseCreateRequest;
import com.stakflow.dto.PurchaseItemRequest;
import com.stakflow.dto.PurchaseResponse;
import com.stakflow.dto.SaleCreateRequest;
import com.stakflow.dto.SaleItemRequest;
import com.stakflow.dto.SaleResponse;
import com.stakflow.entity.Category;
import com.stakflow.entity.Product;
import com.stakflow.entity.Supplier;
import com.stakflow.entity.User;
import com.stakflow.enums.UserRole;
import com.stakflow.exception.BusinessConflictException;
import com.stakflow.exception.InsufficientStockException;
import com.stakflow.repository.AuditLogRepository;
import com.stakflow.repository.CategoryRepository;
import com.stakflow.repository.ProductRepository;
import com.stakflow.repository.PurchaseRepository;
import com.stakflow.repository.SaleRepository;
import com.stakflow.repository.StockMovementRepository;
import com.stakflow.repository.SupplierRepository;
import com.stakflow.repository.UserRepository;
import com.stakflow.service.PurchaseService;
import com.stakflow.service.SaleService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
class Phase6HardeningAndConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SaleService saleService;

    @Autowired
    private PurchaseService purchaseService;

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

    private String tag;
    private User adminUser;
    private User staffUser;
    private final List<Long> saleIds = new ArrayList<>();
    private final List<Long> purchaseIds = new ArrayList<>();
    private final List<Long> productIds = new ArrayList<>();
    private final List<Long> supplierIds = new ArrayList<>();
    private final List<Long> categoryIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        adminUser = saveUser("P6 Admin " + tag, "p6admin-" + tag + "@stakflow.test", UserRole.ADMIN, "AdminPass123!");
        staffUser = saveUser("P6 Staff " + tag, "p6staff-" + tag + "@stakflow.test", UserRole.STAFF, "StaffPass123!");
    }

    @AfterEach
    void tearDown() {
        for (Long id : saleIds) {
            saleRepository.deleteById(id);
        }
        for (Long id : purchaseIds) {
            purchaseRepository.deleteById(id);
        }
        for (Long prodId : productIds) {
            stockMovementRepository.findAll().stream()
                    .filter(m -> m.getProduct().getId().equals(prodId))
                    .forEach(stockMovementRepository::delete);
            productRepository.deleteById(prodId);
        }
        for (Long id : supplierIds) {
            supplierRepository.deleteById(id);
        }
        for (Long id : categoryIds) {
            categoryRepository.deleteById(id);
        }
        auditLogRepository.findAll().stream()
                .filter(a -> a.getUser() != null && userIds.contains(a.getUser().getId()))
                .forEach(auditLogRepository::delete);
        for (Long id : userIds) {
            userRepository.deleteById(id);
        }
    }

    @Test
    void concurrentSalesPreventOverselling() throws Exception {
        Category cat = saveCategory("ConcCat-" + tag);
        Product prod = saveProduct("CONC-" + tag, cat, 5);

        int threadCount = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<SaleResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return saleService.create(
                        new SaleCreateRequest(
                                "ConcurrentBuyer-" + idx,
                                null,
                                null,
                                List.of(new SaleItemRequest(prod.getId(), 2))
                        ),
                        "conc-sale-" + tag + "-" + idx
                );
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int successes = 0;
        int insufficientRejections = 0;
        for (Future<SaleResponse> f : futures) {
            try {
                SaleResponse res = f.get(15, TimeUnit.SECONDS);
                saleIds.add(res.id());
                successes++;
            } catch (Exception ex) {
                assertThat(ex.getCause()).isInstanceOf(InsufficientStockException.class);
                insufficientRejections++;
            }
        }
        pool.shutdown();

        Product reloaded = productRepository.findById(prod.getId()).orElseThrow();
        assertThat(successes).isEqualTo(2);
        assertThat(insufficientRejections).isEqualTo(4);
        assertThat(reloaded.getStockQuantity()).isEqualTo(1);
    }

    @Test
    void concurrentIdempotentPurchaseExecutesOnceAndRejectsMismatchedPayload() throws Exception {
        Category cat = saveCategory("IdemCat-" + tag);
        Product prod = saveProduct("IDEM-" + tag, cat, 0);
        Supplier sup = saveSupplier("IdemSup-" + tag);
        String idemKey = "idem-pur-" + tag;

        int threadCount = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<PurchaseResponse>> tasks = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return purchaseService.create(
                        new PurchaseCreateRequest(
                                sup.getId(),
                                null,
                                null,
                                List.of(new PurchaseItemRequest(prod.getId(), 10, new BigDecimal("15.00")))
                        ),
                        idemKey
                );
            });
        }

        List<Future<PurchaseResponse>> futures = new ArrayList<>();
        for (Callable<PurchaseResponse> task : tasks) {
            futures.add(pool.submit(task));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        Set<Long> returnedIds = new HashSet<>();
        for (Future<PurchaseResponse> f : futures) {
            PurchaseResponse res = f.get(15, TimeUnit.SECONDS);
            returnedIds.add(res.id());
        }
        pool.shutdown();

        assertThat(returnedIds).hasSize(1);
        purchaseIds.addAll(returnedIds);

        Product reloaded = productRepository.findById(prod.getId()).orElseThrow();
        assertThat(reloaded.getStockQuantity()).isEqualTo(10);

        // Reusing same key with different quantity must throw BusinessConflictException
        assertThatThrownBy(() -> purchaseService.create(
                new PurchaseCreateRequest(
                        sup.getId(),
                        null,
                        null,
                        List.of(new PurchaseItemRequest(prod.getId(), 99, new BigDecimal("15.00")))
                ),
                idemKey
        )).isInstanceOf(BusinessConflictException.class);
    }

    @Test
    void multiItemSaleRollsBackEntireTransactionWhenSecondItemLacksStock() {
        Category cat = saveCategory("RbCat-" + tag);
        Product prodA = saveProduct("RBA-" + tag, cat, 10);
        Product prodB = saveProduct("RBB-" + tag, cat, 1);

        long initialSalesCount = saleRepository.count();

        assertThatThrownBy(() -> saleService.create(
                new SaleCreateRequest(
                        "RollbackBuyer",
                        null,
                        null,
                        List.of(
                                new SaleItemRequest(prodA.getId(), 4),
                                new SaleItemRequest(prodB.getId(), 5)
                        )
                ),
                "rb-sale-" + tag
        )).isInstanceOf(InsufficientStockException.class);

        assertThat(productRepository.findById(prodA.getId()).orElseThrow().getStockQuantity()).isEqualTo(10);
        assertThat(productRepository.findById(prodB.getId()).orElseThrow().getStockQuantity()).isEqualTo(1);
        assertThat(saleRepository.count()).isEqualTo(initialSalesCount);
    }

    @Test
    void staffCostRedactionAndCatalogCrudAndAuditAccuracyWork() throws Exception {
        String adminJwt = loginToken(adminUser.getEmail(), "AdminPass123!");
        String staffJwt = loginToken(staffUser.getEmail(), "StaffPass123!");

        // Category CRUD
        MvcResult catRes = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"CrudCat-%s","description":"Initial"}
                                """.formatted(tag)))
                .andExpect(status().isCreated())
                .andReturn();
        Long catId = objectMapper.readTree(catRes.getResponse().getContentAsString()).get("id").asLong();
        categoryIds.add(catId);

        mockMvc.perform(put("/api/v1/categories/" + catId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"CrudCat-%s-Updated","description":"Edited"}
                                """.formatted(tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("CrudCat-" + tag + "-Updated"));

        // Supplier CRUD
        MvcResult supRes = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"CrudSup-%s","email":"sup-%s@stakflow.test"}
                                """.formatted(tag, tag)))
                .andExpect(status().isCreated())
                .andReturn();
        Long supId = objectMapper.readTree(supRes.getResponse().getContentAsString()).get("id").asLong();
        supplierIds.add(supId);

        mockMvc.perform(put("/api/v1/suppliers/" + supId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"CrudSup-%s-Edited","phone":"555-0100"}
                                """.formatted(tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("555-0100"));

        // Product create & read as ADMIN vs STAFF (STAFF must NOT see costPrice)
        MvcResult prodRes = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku":"CRUDSKU-%s",
                                  "name":"CrudProd-%s",
                                  "categoryId":%d,
                                  "costPrice":12.50,
                                  "sellingPrice":29.99,
                                  "stockQuantity":5,
                                  "reorderLevel":2,
                                  "unit":"pcs"
                                }
                                """.formatted(tag, tag, catId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.costPrice").value(12.5))
                .andReturn();
        Long prodId = objectMapper.readTree(prodRes.getResponse().getContentAsString()).get("id").asLong();
        productIds.add(prodId);

        mockMvc.perform(get("/api/v1/products/" + prodId)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.costPrice").isEmpty())
                .andExpect(jsonPath("$.sellingPrice").value(29.99));

        // STAFF creates sale -> unitCostSnapshot MUST be redacted in response to STAFF, visible to ADMIN
        MvcResult saleRes = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerName":"Walk-in","items":[{"productId":%d,"quantity":2}]}
                                """.formatted(prodId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].unitCostSnapshot").isEmpty())
                .andReturn();
        Long saleId = objectMapper.readTree(saleRes.getResponse().getContentAsString()).get("id").asLong();
        saleIds.add(saleId);

        mockMvc.perform(get("/api/v1/sales/" + saleId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitCostSnapshot").value(12.5));

        // Category assigned to product cannot be deleted (409)
        mockMvc.perform(delete("/api/v1/categories/" + catId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isConflict());

        // Audit log records STAFF user as actor for SALE_CREATED
        MvcResult auditRes = mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("entityType", "SALE")
                        .param("entityId", String.valueOf(saleId)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode auditContent = objectMapper.readTree(auditRes.getResponse().getContentAsString()).get("content");
        assertThat(auditContent).hasSize(1);
        assertThat(auditContent.get(0).get("action").asText()).isEqualTo("SALE_CREATED");
        assertThat(auditContent.get(0).get("userEmail").asText()).isEqualTo(staffUser.getEmail());
    }

    private User saveUser(String name, String email, UserRole role, String rawPassword) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setRole(role);
        u.setActive(true);
        User saved = userRepository.save(u);
        userIds.add(saved.getId());
        return saved;
    }

    private Category saveCategory(String name) {
        Category c = new Category();
        c.setName(name);
        Category saved = categoryRepository.save(c);
        categoryIds.add(saved.getId());
        return saved;
    }

    private Supplier saveSupplier(String name) {
        Supplier s = new Supplier();
        s.setName(name);
        Supplier saved = supplierRepository.save(s);
        supplierIds.add(saved.getId());
        return saved;
    }

    private Product saveProduct(String sku, Category category, int stock) {
        Product p = new Product();
        p.setSku(sku);
        p.setName("Prod " + sku);
        p.setCategory(category);
        p.setCostPrice(new BigDecimal("10.00"));
        p.setSellingPrice(new BigDecimal("20.00"));
        p.setStockQuantity(stock);
        p.setReorderLevel(2);
        p.setUnit("pcs");
        p.setActive(true);
        Product saved = productRepository.save(p);
        productIds.add(saved.getId());
        return saved;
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
}
