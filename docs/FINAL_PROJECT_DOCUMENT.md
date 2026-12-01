# StakFlow — Complete Engineering & Deployment Document (Phases 1–7)

**Project:** StakFlow — Smart Inventory & Stock Management Platform  
**Stack:** Spring Boot 3.5.3 (Java 21) · PostgreSQL 16 (Flyway + Hibernate 6.6.18.Final) · React 19 + TypeScript + Vite 8  

---

## 1. Phase-by-Phase Delivery Summary

| Phase | Scope | Key Deliverables |
| --- | --- | --- |
| **Phase 1 & 2** | Core Domain, Concurrency & Idempotency | JPA entities, record DTOs, repositories, pessimistic write locking (`SELECT ... FOR UPDATE`), `IdempotencySupport` (`Idempotency-Key` + SHA-256 `request_hash`), `StockMovement` ledger, `AuditLog`, and Flyway `V1`–`V3`. |
| **REST Controllers** | Core API Layer | `HealthController`, `CategoryController`, `ProductController`, `SupplierController`, `PurchaseController`, `SaleController`, `InventoryController`, `StockMovementController`, `AuditLogController`. |
| **Phase 3** | JWT Authentication & RBAC | Removed `DevSecurityConfig`. Stateless Spring Security, BCrypt (`12`), 15-min HS256 JWTs, `HttpOnly` refresh token rotation (`V4` `refresh_tokens`), replay family revocation, CSRF double-submit cookies on `/refresh` & `/logout`, login rate limiter (`429`), env-driven CORS & admin bootstrap, and principal-derived `createdBy` / `audit_logs`. |
| **Phase 4** | Frontend UI & Backend Integration | Vite + React + TypeScript app in `frontend/`, clean white/slate/indigo light & dark design system, collapsible sidebar, in-memory JWT + single-flight refresh Axios client, and 13 pages wired to `/api/v1/**`. |
| **Phase 5** | Dashboard Analytics, Reports & Alerts | DB-aggregated KPIs, sales/purchase trends, category distribution, top products, recent activity, historical `SaleItem.unitCostSnapshot` gross profit, paginated Sales/Purchases/Inventory/Profit/Movement reports with formula-safe CSV exports, derived `/api/v1/alerts`, and `ADMIN`-only cost/profit guards. |
| **Phase 6** | Testing, Hardening & Performance | Isolated `stakflow_test_db` suite (17/17 passing incl. concurrent overselling prevention, concurrent idempotency, rollback), `STAFF` cost redaction on `ProductService` & `SaleService`, `application-prod.yml`, `React.lazy` code splitting (`905 kB` → `352 kB` main chunk), 300ms search debouncing, and `AbortController` cancellation. |
| **Phase 7** | Production Deployment & Documentation | Multi-stage non-root `backend/Dockerfile`, `.dockerignore`, `render.yaml` (Docker + external Neon PostgreSQL), `frontend/vercel.json` (`/api/v1/*` proxy rewrite + SPA fallback), HikariCP + SSL `application-prod.yml`, secret scan, and updated `README.md` / `docs/`. |

---

## 2. System & Deployment Architecture

```mermaid
flowchart LR
  User["Browser Client"] -->|"HTTPS (Same-Origin)"| Vercel["Vercel Frontend (Vite SPA)"]
  Vercel -->|"/api/v1/* Rewrite Proxy"| Render["Render Web Service (Spring Boot Docker)"]
  Render -->|"HikariCP (max 5) + SSL"| Neon["Neon PostgreSQL 16 (Flyway V1-V4)"]
```

- **Same-Origin Auth Compatibility:** `frontend/vercel.json` rewrites `/api/v1/:path*` to the Render backend URL before the SPA fallback `/(.*) -> /index.html`, keeping `stakflow_refresh_token` (`HttpOnly; Secure; SameSite=Strict`) and `XSRF-TOKEN` first-party same-origin cookies.
- **Reverse Proxy Awareness:** `server.forward-headers-strategy: framework` in `application.yml` ensures forwarded `https` and client IP headers are honored behind Render/Vercel proxies.

---

## 3. Database Schema & Flyway Migrations (`V1`–`V4`)

```mermaid
erDiagram
  users ||--o{ refresh_tokens : owns
  users ||--o{ purchases : creates
  users ||--o{ sales : creates
  users ||--o{ stock_movements : records
  users ||--o{ audit_logs : performs
  categories ||--o{ products : classifies
  suppliers ||--o{ purchases : fulfills
  purchases ||--|{ purchase_items : contains
  products ||--o{ purchase_items : purchased_in
  sales ||--|{ sale_items : contains
  products ||--o{ sale_items : sold_in
  products ||--o{ stock_movements : tracks
```

1. `V1__init_schema.sql`: Core inventory, transaction, ledger, user, and audit tables + indexes.
2. `V2__phase2_idempotency_and_adjustment_reason.sql`: `idempotency_key` columns, `stock_movements.reason`, `uq_categories_name_lower`, `uq_products_sku_lower`, date/type/entity indexes.
3. `V3__idempotency_request_hash.sql`: `request_hash` (`VARCHAR(64)`) for payload conflict detection.
4. `V4__phase3_auth_and_refresh_tokens.sql`: `users.token_version`, `users.updated_at`, `uq_users_email_lower`, `refresh_tokens` table & indexes.

---

## 4. Security & Authorization Matrix

- **JWT & Refresh:** Access tokens expire in `<= 900000` ms (15 min), validated against `JWT_SECRET` (>= 32 bytes UTF-8) at startup. `JwtAuthenticationFilter` checks `user.isActive()` and `tokenVersion` on every request so disabled users or password-changed sessions are rejected immediately (`401`).
- **Role Permissions:**
  - **Public:** `/api/v1/health`, `/actuator/health`, `/api/v1/auth/csrf`, `/login`, `/refresh` (CSRF), `/logout` (CSRF).
  - **`STAFF`:** Read catalog, inventory, stock movements, operational dashboard, alerts, and non-profit reports; create/view purchases and sales. Cost fields (`costPrice`, `unitCostSnapshot`, `inventoryValuation`, `grossProfit`, `costValuation`) are redacted (`null` / omitted) on the backend, and `/api/v1/reports/profit*`, `/api/v1/users/**`, `/api/v1/audit-logs/**`, `/api/v1/inventory/adjustments`, and catalog writes return `403`.
  - **`ADMIN`:** Full operational, financial, user-management, adjustment, and audit-log access.

---

## 5. Production Files & Environment Variables

### Created Deployment Artifacts
- `backend/Dockerfile` & `backend/.dockerignore` (plus root `.dockerignore`)
- `backend/src/main/resources/application-prod.yml`
- `render.yaml`
- `frontend/vercel.json`

### Required Render Variables (`stakflow-backend`)
- **Secrets (`sync: false`):** `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `BOOTSTRAP_ADMIN_NAME`, `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`
- **Production Defaults in `render.yaml`:** `SPRING_PROFILES_ACTIVE=prod`, `JWT_EXPIRATION_MS=900000`, `JWT_REFRESH_EXPIRATION_MS=604800000`, `COOKIE_SECURE=true`, `COOKIE_SAME_SITE=Strict`, `DB_POOL_MAX_SIZE=5`, `DB_POOL_MIN_IDLE=1`

### Required Vercel Variables (`frontend/`)
- `VITE_API_BASE_URL=/api/v1` (update `frontend/vercel.json` destination URL with your deployed Render domain; no backend secrets in `VITE_*`).

---

## 6. Verification & Build Ledger

- **Backend Suite (`.\backend\mvnw.cmd -f backend\pom.xml package` on `stakflow_test_db`):** `17` tests run, `0` failures, `0` errors, `0` skipped; repackaged `backend/target/stakflow-backend-0.0.1-SNAPSHOT.jar`.
- **Frontend Build, Lint & Audit:** `npm.cmd --prefix frontend run build` (`tsc -b && vite build`) passed (`1.08s`, `352.04 kB` main bundle); `oxlint` `0` errors; `npm audit` `0` vulnerabilities.
- **Live Vite-Proxy Smoke Suite (`http://localhost:5173` → `http://localhost:8081`):** 10/10 core workflows + 12 Phase 5 JSON endpoints + 5 CSV exports returned `200 OK`.
- **Related Docs:** [`README.md`](../README.md), [`docs/ARCHITECTURE.md`](ARCHITECTURE.md), [`docs/API_REFERENCE.md`](API_REFERENCE.md), [`frontend/README.md`](../frontend/README.md).
