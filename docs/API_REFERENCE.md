# StakFlow REST API Reference

Base URL: `/api/v1`  
Error payloads follow `ErrorResponse`:
```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "Human-readable message",
  "path": "/api/v1/...",
  "timestamp": "2026-12-01T19:00:00",
  "validationErrors": { "field": "error message" }
}
```

---

## Health & Authentication

| Method & Path | Auth | Description |
| --- | --- | --- |
| `GET /api/v1/health` | Public | Returns `HealthResponse` (`status`, `service`, `database`, `timestamp`); `503` if DB unreachable. |
| `GET /actuator/health` | Public | Spring Boot Actuator health (`{"status":"UP"}`). |
| `GET /api/v1/auth/csrf` | Public | Sets `XSRF-TOKEN` cookie and returns `{ headerName, parameterName }`. |
| `POST /api/v1/auth/login` | Public | Body: `{ email, password }`. Sets `stakflow_refresh_token` (`HttpOnly`) & `XSRF-TOKEN` cookies; returns `AuthResponse` (`accessToken`, `tokenType`, `expiresInSeconds`, `user`). Rate-limited (`429`). |
| `POST /api/v1/auth/refresh` | Public + `X-XSRF-TOKEN` | Uses `stakflow_refresh_token` cookie; rotates refresh token and returns fresh `AuthResponse`. |
| `POST /api/v1/auth/logout` | Public + `X-XSRF-TOKEN` | Revokes refresh token family and clears `stakflow_refresh_token` cookie (`204`). |
| `GET /api/v1/auth/me` | Authenticated | Returns `UserResponse` for current principal. |
| `POST /api/v1/auth/change-password` | Authenticated | Body: `{ currentPassword, newPassword }`. Increments `token_version`, revokes all refresh tokens, clears cookie (`204`). |

---

## User Management (`ADMIN` only)

| Method & Path | Auth | Description |
| --- | --- | --- |
| `POST /api/v1/users` | `ADMIN` | Body: `{ name, email, password, role? }`. Creates `STAFF` user (`201`). Passing non-`STAFF` role returns `403`. |
| `GET /api/v1/users` | `ADMIN` | Paginated `PagedResponse<UserResponse>`. |
| `GET /api/v1/users/{id}` | `ADMIN` | Single `UserResponse`. |
| `PATCH /api/v1/users/{id}/activate` | `ADMIN` | Enables a `STAFF` user (`200`). |
| `PATCH /api/v1/users/{id}/deactivate` | `ADMIN` | Disables a `STAFF` user, increments `token_version`, and revokes active refresh tokens (`200`). |

---

## Catalog (Categories, Products, Suppliers)

| Method & Path | Auth | Description |
| --- | --- | --- |
| `GET /api/v1/categories`, `/{id}` | `ADMIN`, `STAFF` | List all sorted categories or fetch by ID. |
| `POST /api/v1/categories`, `PUT /{id}`, `DELETE /{id}` | `ADMIN` | Create (`201`), update (`200`), delete (`204`; `409` if assigned to products). |
| `GET /api/v1/products` | `ADMIN`, `STAFF` | Query params: `search`, `categoryId`, `stockStatus` (`IN_STOCK` \| `LOW_STOCK` \| `OUT_OF_STOCK`), `active`, `page`, `size`, `sort`. |
| `GET /api/v1/products/{id}` | `ADMIN`, `STAFF` | Single `ProductResponse`. |
| `POST /api/v1/products` | `ADMIN` | Body: `ProductCreateRequest` (allows optional initial `stockQuantity`). |
| `PUT /api/v1/products/{id}` | `ADMIN` | Body: `ProductUpdateRequest` (does not accept `stockQuantity`). |
| `PATCH /api/v1/products/{id}/deactivate` | `ADMIN` | Soft-deactivates product (`200`). |
| `GET /api/v1/suppliers` | `ADMIN`, `STAFF` | Query params: `search`, `page`, `size`, `sort`. |
| `GET /api/v1/suppliers/{id}`, `/{id}/purchases` | `ADMIN`, `STAFF` | Supplier details and paginated purchase history. |
| `POST /api/v1/suppliers`, `PUT /{id}`, `DELETE /{id}` | `ADMIN` | Create (`201`), update (`200`), delete (`204`; `409` if purchases exist). |

---

## Purchases, Sales, Inventory & Movements

| Method & Path | Auth | Description |
| --- | --- | --- |
| `POST /api/v1/purchases` | `ADMIN`, `STAFF` | Header `Idempotency-Key` (optional). Body: `{ supplierId, purchaseDate?, idempotencyKey?, items: [{ productId, quantity, unitCost }] }`. Increments stock and logs `PURCHASE_IN` (`201`). |
| `GET /api/v1/purchases`, `/{id}` | `ADMIN`, `STAFF` | Filter by `supplierId`, `startDate`, `endDate` (ISO date-time). |
| `POST /api/v1/sales` | `ADMIN`, `STAFF` | Header `Idempotency-Key` (optional). Body: `{ customerName?, saleDate?, idempotencyKey?, items: [{ productId, quantity }] }`. Uses backend `sellingPrice`, snapshots `costPrice`, deducts stock (`422` on insufficient stock), logs `SALE_OUT` (`201`). |
| `GET /api/v1/sales`, `/{id}` | `ADMIN`, `STAFF` | Filter by `search`, `startDate`, `endDate` (ISO date-time). |
| `GET /api/v1/inventory` | `ADMIN`, `STAFF` | Active inventory (`search`, `categoryId`, `stockStatus`, pageable). |
| `GET /api/v1/inventory/low-stock`, `/out-of-stock` | `ADMIN`, `STAFF` | Paginated low-stock or out-of-stock active products. |
| `POST /api/v1/inventory/adjustments` | `ADMIN` | Header `Idempotency-Key` (optional). Body: `{ productId, adjustmentType: INCREASE \| DECREASE, quantity, reason, idempotencyKey? }`. Returns `StockMovementResponse` (`201`). |
| `GET /api/v1/stock-movements` | `ADMIN`, `STAFF` | Filter by `productId`, `movementType`, `direction` (`IN` \| `OUT`), `startDate`, `endDate`, pageable. |

---

## Dashboard Analytics, Reports & Stock Alerts (Phase 5)

| Method & Path | Auth | Description |
| --- | --- | --- |
| `GET /api/v1/dashboard/summary` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate` (`YYYY-MM-DD`, UTC). `inventoryValuation` & `grossProfit` are `null` for `STAFF`. |
| `GET /api/v1/dashboard/sales-trend` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate`. Daily `{ date, revenue, grossProfit, orderCount }` (`grossProfit` `null` for `STAFF`). |
| `GET /api/v1/dashboard/purchase-trend` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate`. Daily `{ date, expenditure, orderCount }`. |
| `GET /api/v1/dashboard/category-distribution` | `ADMIN`, `STAFF` | Per-category `{ categoryId, categoryName, productCount, totalStockQuantity, inventoryValuation }`. |
| `GET /api/v1/dashboard/top-products` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate`, `limit` (1–25, default 5). |
| `GET /api/v1/dashboard/recent-activity` | `ADMIN`, `STAFF` | Query: `limit` (1–30, default 10). |
| `GET /api/v1/reports/sales`, `/sales/export` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate`, `search`, pageable. Export returns `text/csv`. |
| `GET /api/v1/reports/purchases`, `/purchases/export` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate`, `supplierId`, pageable. Export returns `text/csv`. |
| `GET /api/v1/reports/inventory`, `/inventory/export` | `ADMIN`, `STAFF` | Query: `categoryId`, `stockStatus`, pageable. Cost fields restricted to `ADMIN`. |
| `GET /api/v1/reports/profit`, `/profit/export` | `ADMIN` | Query: `startDate`, `endDate`, pageable. Historical `SaleItem.unitCostSnapshot` gross profit. `403` for `STAFF`. |
| `GET /api/v1/reports/stock-movements`, `/stock-movements/export` | `ADMIN`, `STAFF` | Query: `startDate`, `endDate`, `productId`, `movementType`, `direction`, pageable. |
| `GET /api/v1/alerts` | `ADMIN`, `STAFF` | Query: `severity` (`OUT_OF_STOCK` \| `LOW_STOCK`), pageable. Returns `{ outOfStockCount, lowStockCount, totalAlerts, alerts }`. |
| `GET /api/v1/audit-logs` | `ADMIN` | Query: `entityType`, `action`, `entityId`, pageable. |
