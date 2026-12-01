export type UserRole = 'ADMIN' | 'MANAGER' | 'STAFF';
export type StockStatus = 'IN_STOCK' | 'LOW_STOCK' | 'OUT_OF_STOCK';
export type MovementType = 'PURCHASE_IN' | 'SALE_OUT' | 'ADJUSTMENT_IN' | 'ADJUSTMENT_OUT';
export type AdjustmentType = 'INCREASE' | 'DECREASE';
export type AuditAction =
  | 'CATEGORY_CREATED'
  | 'CATEGORY_UPDATED'
  | 'CATEGORY_DELETED'
  | 'PRODUCT_CREATED'
  | 'PRODUCT_UPDATED'
  | 'PRODUCT_DEACTIVATED'
  | 'SUPPLIER_CREATED'
  | 'SUPPLIER_UPDATED'
  | 'SUPPLIER_DELETED'
  | 'PURCHASE_CREATED'
  | 'SALE_CREATED'
  | 'STOCK_ADJUSTED'
  | 'ADMIN_BOOTSTRAPPED'
  | 'USER_LOGIN'
  | 'USER_LOGIN_FAILED'
  | 'USER_LOGOUT'
  | 'PASSWORD_CHANGED'
  | 'USER_CREATED'
  | 'USER_ACTIVATED'
  | 'USER_DEACTIVATED';

export interface PagedResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface ErrorResponse {
  status: number;
  error: string;
  message: string;
  path: string;
  timestamp: string;
  validationErrors?: Record<string, string> | null;
}

export interface HealthResponse {
  status: string;
  service: string;
  database: string;
  timestamp: string;
}

export interface UserResponse {
  id: number;
  name: string;
  email: string;
  role: UserRole;
  active: boolean;
  createdAt: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserResponse;
}

export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}

export interface StaffCreateRequest {
  name: string;
  email: string;
  password: string;
  role?: UserRole;
}

export interface CategoryRequest {
  name: string;
  description?: string;
}

export interface CategoryResponse {
  id: number;
  name: string;
  description: string | null;
}

export interface ProductCreateRequest {
  sku: string;
  name: string;
  description?: string;
  categoryId: number;
  costPrice: number;
  sellingPrice: number;
  stockQuantity?: number;
  reorderLevel: number;
  unit: string;
}

export interface ProductUpdateRequest {
  sku: string;
  name: string;
  description?: string;
  categoryId: number;
  costPrice: number;
  sellingPrice: number;
  reorderLevel: number;
  unit: string;
  active?: boolean;
}

export interface ProductResponse {
  id: number;
  sku: string;
  name: string;
  description: string | null;
  categoryId: number;
  categoryName: string;
  costPrice: number;
  sellingPrice: number;
  stockQuantity: number;
  reorderLevel: number;
  unit: string;
  active: boolean;
  stockStatus: StockStatus;
  createdAt: string;
  updatedAt: string;
}

export interface SupplierRequest {
  name: string;
  contactPerson?: string;
  email?: string;
  phone?: string;
  address?: string;
}

export interface SupplierResponse {
  id: number;
  name: string;
  contactPerson: string | null;
  email: string | null;
  phone: string | null;
  address: string | null;
}

export interface PurchaseItemRequest {
  productId: number;
  quantity: number;
  unitCost: number;
}

export interface PurchaseCreateRequest {
  supplierId: number;
  purchaseDate?: string;
  idempotencyKey?: string;
  items: PurchaseItemRequest[];
}

export interface PurchaseItemResponse {
  id: number;
  productId: number;
  productSku: string;
  productName: string;
  quantity: number;
  unitCost: number;
  subtotal: number;
}

export interface PurchaseResponse {
  id: number;
  referenceNumber: string;
  supplierId: number;
  supplierName: string;
  totalAmount: number;
  purchaseDate: string;
  createdById: number | null;
  idempotencyKey: string | null;
  items: PurchaseItemResponse[];
}

export interface SaleItemRequest {
  productId: number;
  quantity: number;
}

export interface SaleCreateRequest {
  customerName?: string;
  saleDate?: string;
  idempotencyKey?: string;
  items: SaleItemRequest[];
}

export interface SaleItemResponse {
  id: number;
  productId: number;
  productSku: string;
  productName: string;
  quantity: number;
  unitPrice: number;
  unitCostSnapshot: number;
  subtotal: number;
}

export interface SaleResponse {
  id: number;
  referenceNumber: string;
  customerName: string | null;
  totalAmount: number;
  saleDate: string;
  createdById: number | null;
  idempotencyKey: string | null;
  items: SaleItemResponse[];
}

export interface StockAdjustmentRequest {
  productId: number;
  adjustmentType: AdjustmentType;
  quantity: number;
  reason: string;
  idempotencyKey?: string;
}

export interface StockMovementResponse {
  id: number;
  productId: number;
  productSku: string;
  productName: string;
  movementType: MovementType;
  quantity: number;
  previousStock: number;
  currentStock: number;
  referenceNumber: string | null;
  reason: string | null;
  createdById: number | null;
  createdAt: string;
}

export interface AuditLogResponse {
  id: number;
  userId: number | null;
  userEmail: string | null;
  action: AuditAction;
  entityType: string;
  entityId: number | null;
  details: string | null;
  createdAt: string;
}

export interface DashboardSummaryResponse {
  totalActiveProducts: number;
  totalStockQuantity: number;
  inventoryValuation: number | null;
  inventoryValuationMethod: string;
  totalSalesRevenue: number;
  totalPurchaseExpenditure: number;
  grossProfit: number | null;
  profitDefinition: string;
  lowStockCount: number;
  outOfStockCount: number;
  totalSuppliers: number;
  costAndProfitRestricted: boolean;
  recentMovements: StockMovementResponse[];
}

export interface SalesTrendPointResponse {
  date: string;
  revenue: number;
  grossProfit: number | null;
  orderCount: number;
}

export interface PurchaseTrendPointResponse {
  date: string;
  expenditure: number;
  orderCount: number;
}

export interface CategoryDistributionResponse {
  categoryId: number;
  categoryName: string;
  productCount: number;
  totalStockQuantity: number;
  inventoryValuation: number | null;
}

export interface TopProductResponse {
  productId: number;
  sku: string;
  name: string;
  unitsSold: number;
  salesRevenue: number;
  grossProfit: number | null;
}

export interface RecentActivityResponse {
  activityType: 'PURCHASE' | 'SALE' | 'STOCK_MOVEMENT';
  referenceNumber: string | null;
  title: string;
  detail: string;
  amount: number | null;
  timestamp: string;
}

export interface StockAlertResponse {
  productId: number;
  sku: string;
  name: string;
  categoryId: number;
  categoryName: string;
  stockQuantity: number;
  reorderLevel: number;
  unit: string;
  severity: StockStatus;
}

export interface StockAlertsSummaryResponse {
  outOfStockCount: number;
  lowStockCount: number;
  totalAlerts: number;
  alerts: PagedResponse<StockAlertResponse>;
}

export interface SalesReportSummaryResponse {
  totalOrders: number;
  totalRevenue: number;
  sales: PagedResponse<SaleResponse>;
}

export interface PurchaseReportSummaryResponse {
  totalOrders: number;
  totalExpenditure: number;
  purchases: PagedResponse<PurchaseResponse>;
}

export interface InventoryReportItemResponse {
  productId: number;
  sku: string;
  name: string;
  categoryName: string;
  stockQuantity: number;
  reorderLevel: number;
  unit: string;
  sellingPrice: number;
  costPrice: number | null;
  costValuation: number | null;
  stockStatus: StockStatus;
}

export interface InventoryReportSummaryResponse {
  totalActiveProducts: number;
  totalStockQuantity: number;
  totalCostValuation: number | null;
  inventoryValuationMethod: string;
  lowStockCount: number;
  outOfStockCount: number;
  costRestricted: boolean;
  items: PagedResponse<InventoryReportItemResponse>;
}

export interface ProfitReportItemResponse {
  productId: number;
  sku: string;
  name: string;
  unitsSold: number;
  salesRevenue: number;
  costOfGoodsSold: number;
  grossProfit: number;
  grossMarginPercent: number;
}

export interface ProfitReportResponse {
  totalRevenue: number;
  totalCostOfGoodsSold: number;
  totalGrossProfit: number;
  grossMarginPercent: number;
  profitDefinition: string;
  items: PagedResponse<ProfitReportItemResponse>;
}
