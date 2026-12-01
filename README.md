# StakFlow — Smart Inventory & Stock Management Platform

StakFlow is a full-stack inventory and stock management platform built with **Spring Boot 3.5.3 (Java 21)**, **PostgreSQL 16**, **Flyway**, and a **Vite + React + TypeScript** frontend.

---

## Core Features

- **Catalog Management:** Categories, products (SKU uniqueness, cost/selling prices, reorder thresholds, soft deactivation), and suppliers with purchase history.
- **Transactional Stock Operations:**
  - Supplier purchases (`PURCHASE_IN`) and customer sales (`SALE_OUT`) with pessimistic row locking (`SELECT ... FOR UPDATE` ordered by product ID) to prevent deadlocks and overselling.
  - Idempotency key support (`Idempotency-Key` header) with SHA-256 `request_hash` verification to prevent duplicate stock mutations on retries.
  - Historical `SaleItem.unitCostSnapshot` captured at sale time for accurate gross profit reporting.
  - `ADMIN`-only manual stock adjustments (`ADJUSTMENT_IN`, `ADJUSTMENT_OUT`) with mandatory audit reasons.
- **Security & RBAC:**
  - Stateless 15-minute HS256 JWT access tokens stored in browser memory (`never` in `localStorage`).
  - `HttpOnly` refresh token rotation (`stakflow_refresh_token`) stored as SHA-256 hashes in PostgreSQL with token-family replay revocation.
  - Double-submit CSRF protection (`XSRF-TOKEN` / `X-XSRF-TOKEN`) on `/api/v1/auth/refresh` and `/api/v1/auth/logout`.
  - IP + email sliding-window login rate limiting (`429 Too Many Requests`).
  - `ADMIN` vs `STAFF` authorization enforced at URL, method, and payload levels (cost/profit fields redacted for `STAFF`).
  - Environment-variable initial administrator bootstrap (`AdminBootstrapInitializer`) with zero hardcoded credentials.
- **Dashboard Analytics, Reports & Alerts:**
  - DB-aggregated KPIs, daily sales vs purchase trends, revenue & gross profit trends, category distributions, top-selling products, and recent activity.
  - Paginated Sales, Purchases, Inventory, Gross Profit (`ADMIN`-only), and Stock Movement reports with formula-safe CSV exports (`CsvExportSupport`).
  - Live derived stock alerts (`OUT_OF_STOCK`, `LOW_STOCK`) integrated into the topbar indicator and Overview page.

---

## Technology Stack

- **Backend:** Java 21, Spring Boot `3.5.3` (Web, Data JPA, Validation, Security, Actuator), Hibernate `6.6.18.Final` (`ddl-auto: validate`), Flyway, JJWT `0.12.6`, SpringDoc OpenAPI `2.8.8` (disabled in `prod`)
- **Database:** PostgreSQL `16` (Docker `postgres:16-alpine` locally on port `5433`; Neon PostgreSQL with SSL in production)
- **Frontend:** Vite `8.4.0`, React `19.3.1`, TypeScript `~7.0.2`, Axios, React Router, Lucide React, Recharts
- **Deployment:** Render (Docker web service via `render.yaml` & `backend/Dockerfile`) + Vercel (Vite static build + `/api/v1/*` proxy rewrite via `frontend/vercel.json`) + Neon PostgreSQL

---

## Architecture Diagram

```mermaid
flowchart LR
  User["Browser Client"] -->|"HTTPS (Same-Origin)"| Vercel["Vercel Frontend (Vite SPA)"]
  Vercel -->|"/api/v1/* Rewrite Proxy"| Render["Render Web Service (Spring Boot Docker)"]
  Render -->|"HikariCP + SSL (sslmode=require)"| Neon["Neon PostgreSQL 16 (Flyway V1-V4)"]
```

---

## Database Relationships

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

**Flyway Migrations (`backend/src/main/resources/db/migration/`):**
- `V1__init_schema.sql`: Core tables (`users`, `categories`, `products`, `suppliers`, `purchases`, `purchase_items`, `sales`, `sale_items`, `stock_movements`, `audit_logs`) and indexes.
- `V2__phase2_idempotency_and_adjustment_reason.sql`: `idempotency_key` columns, `stock_movements.reason`, case-insensitive unique indexes on category name & product SKU, and query indexes.
- `V3__idempotency_request_hash.sql`: `request_hash` (`VARCHAR(64)`) for idempotency payload verification.
- `V4__phase3_auth_and_refresh_tokens.sql`: `users.token_version`, `users.updated_at`, `uq_users_email_lower`, and `refresh_tokens` table + indexes.

---

## Authentication & Role Permissions

| Capability / Endpoint | Public | `STAFF` | `ADMIN` |
| --- | --- | --- | --- |
| `GET /api/v1/health`, `/actuator/health` | Yes | Yes | Yes |
| `GET /api/v1/auth/csrf`, `POST /login`, `/refresh`, `/logout` | Yes | Yes | Yes |
| `GET /api/v1/auth/me`, `POST /api/v1/auth/change-password` | No | Yes | Yes |
| Read Categories, Products, Suppliers, Inventory, Stock Movements, Alerts | No | Yes | Yes |
| View Operational Dashboard & Sales/Purchase/Inventory/Movement Reports | No | Yes | Yes |
| Create & View Purchases and Sales | No | Yes | Yes |
| View Cost Prices, `unitCostSnapshot`, Cost Valuation & Gross Profit | No | **Redacted / 403** | Yes |
| Create/Edit/Deactivate Products, Categories, Suppliers | No | 403 | Yes |
| Manual Stock Adjustments (`POST /api/v1/inventory/adjustments`) | No | 403 | Yes |
| Staff User Management (`/api/v1/users/**`) & Audit Logs (`/api/v1/audit-logs`) | No | 403 | Yes |

---

## Local Installation & Docker Setup

### Prerequisites
- Java 21, Node.js 20+, Docker Desktop

### 1. Start PostgreSQL (`localhost:5433`)
```powershell
docker compose up -d
```

### 2. Configure `.env`
Copy `.env.example` to `.env` and set local values (`JWT_SECRET` must be at least 32 bytes).

### 3. Run the Backend
> **Note:** On Windows hosts where port `8080` is used by another listener (e.g., `TNSLSNR`), pass `--server.port=8081`.

```powershell
$env:BOOTSTRAP_ADMIN_NAME="StakFlow Admin"
$env:BOOTSTRAP_ADMIN_EMAIL="admin@stakflow.local"
$env:BOOTSTRAP_ADMIN_PASSWORD="<your-strong-admin-password>"
.\backend\mvnw.cmd -f backend\pom.xml spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"
```

### 4. Run the Frontend (`http://localhost:5173`)
```powershell
npm.cmd --prefix frontend install
npm.cmd --prefix frontend run dev
```

### 5. Build Backend Production Docker Image Locally
```powershell
docker build -t stakflow-backend:prod ./backend
```

---

## Environment Variables

See [`.env.example`](.env.example), [`render.yaml`](render.yaml), and [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for full details:

| Variable | Profile | Purpose |
| --- | --- | --- |
| `DB_URL` | `prod` | Full JDBC URL (e.g. `jdbc:postgresql://<neon-host>/<db>?sslmode=require`) |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | `dev` / fallback | Host, port (`5433` local / `5432` prod), database name |
| `DB_USER`, `DB_PASSWORD` | All | PostgreSQL credentials (required with no fallback in `prod`) |
| `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE` | `prod` | HikariCP pool bounds (`5` / `1` default for Neon) |
| `SPRING_PROFILES_ACTIVE` | All | `dev` locally, `prod` on Render |
| `PORT` / `SERVER_PORT` | All | HTTP port (`PORT` injected automatically by Render) |
| `JWT_SECRET` | All | HS256 signing key (>= 32 bytes UTF-8, required) |
| `JWT_EXPIRATION_MS` | All | Access token TTL in ms (max `900000` / 15 minutes) |
| `JWT_REFRESH_EXPIRATION_MS` | All | Refresh token TTL in ms (default `604800000` / 7 days) |
| `CORS_ALLOWED_ORIGINS` | All | Explicit allowed origins (required in `prod`, e.g. Vercel URL) |
| `COOKIE_SECURE`, `COOKIE_SAME_SITE` | All | `true` / `Strict` in `prod`; `false` / `Lax` in `dev` |
| `BOOTSTRAP_ADMIN_NAME`, `_EMAIL`, `_PASSWORD` | Startup | One-time initial `ADMIN` bootstrap if no admin exists |
| `VITE_API_BASE_URL` | Frontend | `/api/v1` (same-origin via Vite dev proxy or Vercel rewrite) |

---

## API Documentation

- Full endpoint, query parameter, header, and error payload reference: [`docs/API_REFERENCE.md`](docs/API_REFERENCE.md)
- Detailed architecture, concurrency, and security flows: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Frontend module notes: [`frontend/README.md`](frontend/README.md)
- OpenAPI / Swagger UI (`/swagger-ui.html`, `/v3/api-docs`) is available in `dev` and disabled in `prod`.

---

## Production Deployment Instructions (Neon + Render + Vercel)

1. **Neon PostgreSQL:** Create a Neon database and obtain its pooled/direct host, database name, user, password, and JDBC URL with `?sslmode=require`.
2. **Render (`render.yaml`):**
   - Create a Blueprint or Docker Web Service pointing to this repository (`stakflow-backend`, `dockerfilePath: ./backend/Dockerfile`, `dockerContext: ./backend`, `healthCheckPath: /api/v1/health`).
   - Set all `sync: false` environment variables in Render (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `BOOTSTRAP_ADMIN_NAME`, `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`).
3. **Vercel (`frontend/vercel.json`):**
   - Update `REPLACE_WITH_RENDER_BACKEND_URL.onrender.com` in [`frontend/vercel.json`](frontend/vercel.json) with your deployed Render service domain so `/api/v1/:path*` rewrites proxy before the SPA fallback.
   - Configure `VITE_API_BASE_URL=/api/v1` in Vercel project settings (do not add backend secrets to Vercel).
   - Update `CORS_ALLOWED_ORIGINS` on Render to your `https://<project>.vercel.app` origin.

---

## Actual Test Results

- **Backend Test Suite (`.\backend\mvnw.cmd -f backend\pom.xml package` against isolated `stakflow_test_db` on `localhost:5433`):**
  - **17 tests run, 0 failures, 0 errors, 0 skipped** (`AdminBootstrapInitializerTest` 3/3, `JwtTokenProviderTest` 3/3, `CsvExportSupportTest` 1/1, `Phase3SecurityAndInventoryIntegrationTest` 4/4, `Phase5AnalyticsReportsAlertsTest` 1/1, `Phase6HardeningAndConcurrencyTest` 4/4, `StakflowBackendApplicationTests` 1/1).
- **Frontend Build, Lint & Security Audit:**
  - `npm.cmd --prefix frontend run build` (`tsc -b && vite build`): passed (code-split chunks; main bundle `352.04 kB`).
  - `npm.cmd --prefix frontend run lint` (`oxlint`): `0` errors.
  - `npm.cmd --prefix frontend audit`: `0` vulnerabilities.
- **Live Vite-Proxy HTTP Verification (`http://localhost:5173` → `http://localhost:8081`):**
  - 10/10 core auth/CRUD/stock/RBAC workflows and all 12 Phase 5 JSON endpoints + 5 CSV export endpoints passed (`200 OK`).

---

## Known Limitations

- **Valuation & Profit Scope:** Inventory valuation uses `stockQuantity × recorded costPrice` (not FIFO or weighted-average costing). Profit metrics measure historical `SaleItem.unitCostSnapshot` gross profit only and exclude operating expenses and taxes (not net profit).
- **In-Memory Login Rate Limiter:** `LoginRateLimiter` tracks sliding windows in JVM memory (single-instance deployment; multi-instance horizontal scaling would require a shared store such as Redis).
- **Interactive Chrome Browser Check:** Chrome remote debugging (`DevToolsActivePort`) was unavailable on the local Windows environment during automated verification, so interactive Chrome DOM/console verification should be run manually when opening `http://localhost:5173`.
