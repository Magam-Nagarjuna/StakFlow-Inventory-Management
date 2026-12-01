# StakFlow Frontend

React + TypeScript + Vite web application for **StakFlow — Smart Inventory & Stock Management**.

## Architecture & Modules

- **`src/api/client.ts`** — Dual Axios instances (`apiClient` with Bearer interceptor + 401 retry, `rawClient` for auth endpoints).
  - Stores the JWT access token strictly in module memory (`inMemoryAccessToken`), never in `localStorage`.
  - Uses a single-flight promise (`singleFlightRefresh`) to serialize concurrent `POST /api/v1/auth/refresh` calls and avoid refresh token rotation collisions.
  - Reads the `XSRF-TOKEN` cookie (or initializes it via `GET /api/v1/auth/csrf`) and sends `X-XSRF-TOKEN` on `POST /api/v1/auth/refresh` and `POST /api/v1/auth/logout`.
- **`src/api/services.ts`** — Typed API modules (`authApi`, `healthApi`, `categoryApi`, `productApi`, `supplierApi`, `purchaseApi`, `saleApi`, `inventoryApi`, `stockMovementApi`, `userApi`, `auditLogApi`, `dashboardApi`, `alertApi`, `reportApi`).
- **`src/context/`**
  - `AuthContext.tsx`: Restores sessions on reload via refresh cookie + `GET /api/v1/auth/me`, exposes `user`, `isAuthenticated`, `isAdmin`, `login`, `logout`, and `refreshProfile`.
  - `ThemeContext.tsx`: Light/dark theme state persisted under `stakflow-theme` (`[data-theme="light" | "dark"]`).
  - `ToastContext.tsx`: Auto-dismissing success, error, and info toast notifications.
- **`src/components/`**
  - `AppLayout.tsx`: Collapsible responsive sidebar (`ADMIN`-only links hidden for `STAFF`), topbar with live `/api/v1/alerts` indicator, theme switcher, and user menu.
  - `ProtectedRoute.tsx`: Guards authenticated routes and `ADMIN`-only routes (`/users`, `/audit-logs`).
  - `ui.tsx`: Shared `Modal`, `ConfirmDialog`, `Pagination`, `TableSkeleton`, `EmptyState`, `ErrorBanner`, `StatCard`, and status/role/movement badges.
- **`src/pages/`**
  - `LoginPage`, `OverviewPage`, `ProductsPage`, `CategoriesPage`, `SuppliersPage`, `PurchasesPage`, `SalesPage`, `InventoryPage`, `StockMovementsPage`, `ReportsPage`, `UsersPage`, `AuditLogsPage`, `SettingsPage`.

## Environment & Proxy

`vite.config.ts` loads environment variables from the repository root (`envDir: '..'`):
- `VITE_API_BASE_URL=/api/v1`
- `VITE_BACKEND_URL=http://localhost:8081`
- Dev server runs on port `5173` and proxies `/api` to `VITE_BACKEND_URL`.

## Commands (Windows PowerShell)

```powershell
npm.cmd install
npm.cmd run dev     # http://localhost:5173
npm.cmd run build   # tsc -b && vite build
npm.cmd run lint    # oxlint
```
