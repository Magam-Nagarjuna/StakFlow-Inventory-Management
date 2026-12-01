# StakFlow Architecture & Design

This document summarizes the implemented backend, database, security, and frontend architecture across Phases 1–5.

---

## 1. High-Level System Architecture

```text
Browser (Vite + React + TS on :5173)
  │  Authorization: Bearer <15m JWT in memory>
  │  Cookie: stakflow_refresh_token (HttpOnly, Path=/api/v1/auth)
  │  Cookie/Header: XSRF-TOKEN / X-XSRF-TOKEN (on /refresh & /logout)
  ▼  (/api proxy -> VITE_BACKEND_URL)
Spring Boot 3.5.3 REST API (:8081 local / :8080 default)
  ├── Security Filter Chain (Stateless, JwtAuthenticationFilter, CsrfFilter, LoginRateLimiter)
  ├── 14 REST Controllers (/api/v1/**)
  ├── Services (Domain, IdempotencySupport, Auth/User, Dashboard, Report, Alert, CsvExportSupport)
  └── Spring Data JPA / Hibernate 6.6.18.Final (ddl-auto: validate)
        │
        ▼
PostgreSQL 16 (stakflow-postgres on localhost:5433/stakflow_db, Flyway V1–V4)
```

---

## 2. Database Schema & Migrations

Managed by Flyway (`backend/src/main/resources/db/migration/`):

1. **`V1__init_schema.sql`**
   - `users`: `id`, `name`, `email` (unique), `password_hash`, `role`, `active`, `created_at`
   - `categories`: `id`, `name` (unique), `description`
   - `products`: `id`, `sku` (unique), `name`, `description`, `category_id` FK, `cost_price`, `selling_price`, `stock_quantity`, `reorder_level`, `unit`, `active`, `version` (`@Version` optimistic lock), `created_at`, `updated_at`
   - `suppliers`: `id`, `name`, `contact_person`, `email`, `phone`, `address`
   - `purchases` & `purchase_items`: header (`reference_number`, `supplier_id`, `total_amount`, `purchase_date`, `created_by`) and line items (`quantity`, `unit_cost`, `subtotal`)
   - `sales` & `sale_items`: header (`reference_number`, `customer_name`, `total_amount`, `sale_date`, `created_by`) and line items (`quantity`, `unit_price`, `unit_cost_snapshot`, `subtotal`)
   - `stock_movements`: immutable ledger (`product_id`, `movement_type`, `quantity`, `previous_stock`, `current_stock`, `reference_number`, `created_by`, `created_at`)
   - `audit_logs`: (`user_id`, `action`, `entity_type`, `entity_id`, `details`, `created_at`)
2. **`V2__phase2_idempotency_and_adjustment_reason.sql`**
   - Adds `idempotency_key` (unique) to `purchases`, `sales`, `stock_movements`; adds `reason` to `stock_movements`.
   - Adds case-insensitive unique indexes `uq_categories_name_lower` and `uq_products_sku_lower`, plus date/type/entity indexes.
3. **`V3__idempotency_request_hash.sql`**
   - Adds `request_hash` (`VARCHAR(64)`) to `purchases`, `sales`, and `stock_movements`.
4. **`V4__phase3_auth_and_refresh_tokens.sql`**
   - Adds `token_version` (`BIGINT DEFAULT 0`) and `updated_at` to `users` and `uq_users_email_lower`.
   - Adds `refresh_tokens` (`user_id` cascade FK, `token_hash` unique SHA-256 hex, `family_id`, `expires_at`, `revoked`, `revoked_at`, `replaced_by_hash`, `created_at`) with indexes on `user_id`, `family_id`, `expires_at`.

---

## 3. Concurrency, Locking & Idempotency

- **Deadlock-Free Pessimistic Locking:** `PurchaseService` and `SaleService` sort distinct product IDs ascending and lock rows via `ProductRepository.findAllByIdInForUpdate` (`SELECT ... FOR UPDATE ORDER BY p.id ASC`). `StockService.adjustStock` locks via `findByIdForUpdate`.
- **Optimistic Locking:** `Product` carries `@Version` to guard direct catalog updates.
- **Idempotency (`IdempotencySupport`):**
  - Accepts `Idempotency-Key` header or request body `idempotencyKey`.
  - Computes a canonical SHA-256 `request_hash`.
  - Replaying the same key with the same payload returns the stored response without duplicating stock mutations; reusing the same key with a different payload throws `BusinessConflictException` (`409 Conflict`).
  - Handles concurrent identical submissions via `DataIntegrityViolationException` fallback lookup.

---

## 4. Security & Authentication Flow

1. **Login (`POST /api/v1/auth/login`):**
   - `LoginRateLimiter` enforces sliding-window limits (default 5 failed attempts per `(IP, email)` and 30 attempts per IP per 60s -> `429 Too Many Requests` with `Retry-After`).
   - Verifies BCrypt hash (`BCryptPasswordEncoder(12)`) and ensures `user.isActive()`.
   - Issues a 15-minute HS256 JWT (`uid`, `sub`, `role`, `ver`, `jti`) and sets `HttpOnly` cookie `stakflow_refresh_token` (`Path=/api/v1/auth`) + `XSRF-TOKEN` cookie.
2. **JWT Validation (`JwtAuthenticationFilter`):**
   - Parses signature & expiration via `JwtTokenProvider` (which validates at startup that `JWT_SECRET` is configured, non-blank, >= 32 bytes UTF-8, and access TTL <= `900000` ms).
   - Queries `UserRepository` to verify `user.isActive()` and `user.getTokenVersion() == claims.ver`, immediately rejecting disabled users or users whose password was changed (`401`).
3. **Refresh Rotation & CSRF (`POST /api/v1/auth/refresh`, `/logout`):**
   - `SecurityConfig` applies `CookieCsrfTokenRepository.withHttpOnlyFalse()` strictly to `/api/v1/auth/refresh` and `/api/v1/auth/logout` (`X-XSRF-TOKEN` header required; `403` if missing/invalid).
   - `AuthService.refresh` hashes the cookie token with SHA-256, verifies active user & expiry, revokes the old token (`replaced_by_hash`), and persists a new token in the same `family_id`.
   - Replaying an already-revoked token revokes the entire `family_id`.
4. **Admin Bootstrap & Principal Auditing:**
   - `AdminBootstrapInitializer` creates the initial `ADMIN` only when zero admins exist and `BOOTSTRAP_ADMIN_EMAIL` + `BOOTSTRAP_ADMIN_PASSWORD` (>= 8 chars) are provided via environment variables.
   - `CurrentUserService` populates `createdBy` on purchases, sales, and stock movements and `user` on `audit_logs` from the authenticated `SecurityContext`.

---

## 5. Analytics, Valuation & Reporting Design (Phase 5)

- **Database-Side Aggregation:** All KPI totals, daily trends, category distributions, top-selling products, and product profit breakdowns are computed in PostgreSQL using JPQL aggregate queries (`SUM`, `COUNT`, `GROUP BY`) without loading transaction tables into memory.
- **Inventory Cost Valuation Method:** `SUM(p.costPrice * p.stockQuantity)` across active products (`STOCK_QUANTITY_X_RECORDED_COST_PRICE`). FIFO and weighted-average costing are not implemented or claimed.
- **Gross Profit vs Net Profit:** `SUM((si.unitPrice - si.unitCostSnapshot) * si.quantity)` using the historical cost snapshot recorded on each `SaleItem` at sale time. Operating expenses, taxes, and discounts are not tracked, so net profit is not claimed.
- **Role Filtering:** Backend enforces `STAFF` restrictions by returning `403` on `/api/v1/reports/profit*` and nulling/omitting cost and profit fields in `/api/v1/dashboard/*` and `/api/v1/reports/inventory*`.
- **CSV Formula Injection Protection:** `CsvExportSupport` prefixes any cell beginning with `=`, `+`, `-`, `@`, `\t`, or `\r` with `'` before RFC-4180 quoting.
- **Derived Alerts:** `AlertService` derives `OUT_OF_STOCK` (`stockQuantity = 0`) and `LOW_STOCK` (`0 < stockQuantity <= reorderLevel`) directly from active products so alerts update automatically with every purchase, sale, or adjustment.
