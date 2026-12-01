import { apiClient, ensureCsrfCookie, getCookie, rawClient, setAccessToken } from './client';
import type {
  AuditAction,
  AuditLogResponse,
  AuthResponse,
  CategoryDistributionResponse,
  CategoryRequest,
  CategoryResponse,
  ChangePasswordRequest,
  DashboardSummaryResponse,
  HealthResponse,
  InventoryReportSummaryResponse,
  LoginRequest,
  MovementType,
  PagedResponse,
  ProductCreateRequest,
  ProductResponse,
  ProductUpdateRequest,
  ProfitReportResponse,
  PurchaseCreateRequest,
  PurchaseReportSummaryResponse,
  PurchaseResponse,
  PurchaseTrendPointResponse,
  RecentActivityResponse,
  SaleCreateRequest,
  SaleResponse,
  SalesReportSummaryResponse,
  SalesTrendPointResponse,
  StaffCreateRequest,
  StockAdjustmentRequest,
  StockAlertsSummaryResponse,
  StockMovementResponse,
  StockStatus,
  SupplierRequest,
  SupplierResponse,
  TopProductResponse,
  UserResponse,
} from '../types/api';

export interface PageQuery {
  page?: number;
  size?: number;
  sort?: string;
}

export interface RequestOptions {
  signal?: AbortSignal;
}

export const authApi = {
  async login(payload: LoginRequest): Promise<AuthResponse> {
    await ensureCsrfCookie();
    const res = await rawClient.post<AuthResponse>('/auth/login', payload);
    setAccessToken(res.data.accessToken);
    return res.data;
  },

  async logout(): Promise<void> {
    try {
      const xsrf = await ensureCsrfCookie();
      await rawClient.post(
        '/auth/logout',
        undefined,
        xsrf ? { headers: { 'X-XSRF-TOKEN': xsrf } } : undefined,
      );
    } finally {
      setAccessToken(null);
    }
  },

  async me(): Promise<UserResponse> {
    const res = await apiClient.get<UserResponse>('/auth/me');
    return res.data;
  },

  async changePassword(payload: ChangePasswordRequest): Promise<void> {
    await apiClient.post('/auth/change-password', payload);
    setAccessToken(null);
  },

  getCsrfCookie(): string | null {
    return getCookie('XSRF-TOKEN');
  },
};

export const healthApi = {
  async check(): Promise<HealthResponse> {
    const res = await rawClient.get<HealthResponse>('/health');
    return res.data;
  },
};

export const categoryApi = {
  async getAll(): Promise<CategoryResponse[]> {
    const res = await apiClient.get<CategoryResponse[]>('/categories');
    return res.data;
  },

  async getById(id: number): Promise<CategoryResponse> {
    const res = await apiClient.get<CategoryResponse>(`/categories/${id}`);
    return res.data;
  },

  async create(payload: CategoryRequest): Promise<CategoryResponse> {
    const res = await apiClient.post<CategoryResponse>('/categories', payload);
    return res.data;
  },

  async update(id: number, payload: CategoryRequest): Promise<CategoryResponse> {
    const res = await apiClient.put<CategoryResponse>(`/categories/${id}`, payload);
    return res.data;
  },

  async delete(id: number): Promise<void> {
    await apiClient.delete(`/categories/${id}`);
  },
};

export const productApi = {
  async search(
    params: PageQuery & {
      search?: string;
      categoryId?: number;
      stockStatus?: StockStatus;
      active?: boolean;
    },
    options?: RequestOptions,
  ): Promise<PagedResponse<ProductResponse>> {
    const res = await apiClient.get<PagedResponse<ProductResponse>>('/products', {
      params,
      signal: options?.signal,
    });
    return res.data;
  },

  async getById(id: number): Promise<ProductResponse> {
    const res = await apiClient.get<ProductResponse>(`/products/${id}`);
    return res.data;
  },

  async create(payload: ProductCreateRequest): Promise<ProductResponse> {
    const res = await apiClient.post<ProductResponse>('/products', payload);
    return res.data;
  },

  async update(id: number, payload: ProductUpdateRequest): Promise<ProductResponse> {
    const res = await apiClient.put<ProductResponse>(`/products/${id}`, payload);
    return res.data;
  },

  async deactivate(id: number): Promise<ProductResponse> {
    const res = await apiClient.patch<ProductResponse>(`/products/${id}/deactivate`);
    return res.data;
  },
};

export const supplierApi = {
  async search(
    params: PageQuery & { search?: string },
    options?: RequestOptions,
  ): Promise<PagedResponse<SupplierResponse>> {
    const res = await apiClient.get<PagedResponse<SupplierResponse>>('/suppliers', {
      params,
      signal: options?.signal,
    });
    return res.data;
  },

  async getById(id: number): Promise<SupplierResponse> {
    const res = await apiClient.get<SupplierResponse>(`/suppliers/${id}`);
    return res.data;
  },

  async create(payload: SupplierRequest): Promise<SupplierResponse> {
    const res = await apiClient.post<SupplierResponse>('/suppliers', payload);
    return res.data;
  },

  async update(id: number, payload: SupplierRequest): Promise<SupplierResponse> {
    const res = await apiClient.put<SupplierResponse>(`/suppliers/${id}`, payload);
    return res.data;
  },

  async delete(id: number): Promise<void> {
    await apiClient.delete(`/suppliers/${id}`);
  },

  async getPurchaseHistory(id: number, params: PageQuery): Promise<PagedResponse<PurchaseResponse>> {
    const res = await apiClient.get<PagedResponse<PurchaseResponse>>(`/suppliers/${id}/purchases`, { params });
    return res.data;
  },
};

export const purchaseApi = {
  async search(params: PageQuery & {
    supplierId?: number;
    startDate?: string;
    endDate?: string;
  }): Promise<PagedResponse<PurchaseResponse>> {
    const res = await apiClient.get<PagedResponse<PurchaseResponse>>('/purchases', { params });
    return res.data;
  },

  async getById(id: number): Promise<PurchaseResponse> {
    const res = await apiClient.get<PurchaseResponse>(`/purchases/${id}`);
    return res.data;
  },

  async create(payload: PurchaseCreateRequest, idempotencyKey: string): Promise<PurchaseResponse> {
    const res = await apiClient.post<PurchaseResponse>('/purchases', payload, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
    return res.data;
  },
};

export const saleApi = {
  async search(
    params: PageQuery & {
      search?: string;
      startDate?: string;
      endDate?: string;
    },
    options?: RequestOptions,
  ): Promise<PagedResponse<SaleResponse>> {
    const res = await apiClient.get<PagedResponse<SaleResponse>>('/sales', {
      params,
      signal: options?.signal,
    });
    return res.data;
  },

  async getById(id: number): Promise<SaleResponse> {
    const res = await apiClient.get<SaleResponse>(`/sales/${id}`);
    return res.data;
  },

  async create(payload: SaleCreateRequest, idempotencyKey: string): Promise<SaleResponse> {
    const res = await apiClient.post<SaleResponse>('/sales', payload, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
    return res.data;
  },
};

export const inventoryApi = {
  async getCurrent(
    params: PageQuery & {
      search?: string;
      categoryId?: number;
      stockStatus?: StockStatus;
    },
    options?: RequestOptions,
  ): Promise<PagedResponse<ProductResponse>> {
    const res = await apiClient.get<PagedResponse<ProductResponse>>('/inventory', {
      params,
      signal: options?.signal,
    });
    return res.data;
  },

  async getLowStock(params: PageQuery): Promise<PagedResponse<ProductResponse>> {
    const res = await apiClient.get<PagedResponse<ProductResponse>>('/inventory/low-stock', { params });
    return res.data;
  },

  async getOutOfStock(params: PageQuery): Promise<PagedResponse<ProductResponse>> {
    const res = await apiClient.get<PagedResponse<ProductResponse>>('/inventory/out-of-stock', { params });
    return res.data;
  },

  async adjust(payload: StockAdjustmentRequest, idempotencyKey: string): Promise<StockMovementResponse> {
    const res = await apiClient.post<StockMovementResponse>('/inventory/adjustments', payload, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
    return res.data;
  },
};

export const stockMovementApi = {
  async search(params: PageQuery & {
    productId?: number;
    movementType?: MovementType;
    direction?: 'IN' | 'OUT';
    startDate?: string;
    endDate?: string;
  }): Promise<PagedResponse<StockMovementResponse>> {
    const res = await apiClient.get<PagedResponse<StockMovementResponse>>('/stock-movements', { params });
    return res.data;
  },
};

export const userApi = {
  async list(params: PageQuery): Promise<PagedResponse<UserResponse>> {
    const res = await apiClient.get<PagedResponse<UserResponse>>('/users', { params });
    return res.data;
  },

  async getById(id: number): Promise<UserResponse> {
    const res = await apiClient.get<UserResponse>(`/users/${id}`);
    return res.data;
  },

  async createStaff(payload: StaffCreateRequest): Promise<UserResponse> {
    const res = await apiClient.post<UserResponse>('/users', payload);
    return res.data;
  },

  async activate(id: number): Promise<UserResponse> {
    const res = await apiClient.patch<UserResponse>(`/users/${id}/activate`);
    return res.data;
  },

  async deactivate(id: number): Promise<UserResponse> {
    const res = await apiClient.patch<UserResponse>(`/users/${id}/deactivate`);
    return res.data;
  },
};

export const auditLogApi = {
  async search(params: PageQuery & {
    entityType?: string;
    action?: AuditAction;
    entityId?: number;
  }): Promise<PagedResponse<AuditLogResponse>> {
    const res = await apiClient.get<PagedResponse<AuditLogResponse>>('/audit-logs', { params });
    return res.data;
  },
};

export interface DateRangeQuery {
  startDate?: string;
  endDate?: string;
}

export const dashboardApi = {
  async getSummary(params: DateRangeQuery = {}): Promise<DashboardSummaryResponse> {
    const res = await apiClient.get<DashboardSummaryResponse>('/dashboard/summary', { params });
    return res.data;
  },

  async getSalesTrend(params: DateRangeQuery = {}): Promise<SalesTrendPointResponse[]> {
    const res = await apiClient.get<SalesTrendPointResponse[]>('/dashboard/sales-trend', { params });
    return res.data;
  },

  async getPurchaseTrend(params: DateRangeQuery = {}): Promise<PurchaseTrendPointResponse[]> {
    const res = await apiClient.get<PurchaseTrendPointResponse[]>('/dashboard/purchase-trend', { params });
    return res.data;
  },

  async getCategoryDistribution(): Promise<CategoryDistributionResponse[]> {
    const res = await apiClient.get<CategoryDistributionResponse[]>('/dashboard/category-distribution');
    return res.data;
  },

  async getTopProducts(params: DateRangeQuery & { limit?: number } = {}): Promise<TopProductResponse[]> {
    const res = await apiClient.get<TopProductResponse[]>('/dashboard/top-products', { params });
    return res.data;
  },

  async getRecentActivity(limit = 10): Promise<RecentActivityResponse[]> {
    const res = await apiClient.get<RecentActivityResponse[]>('/dashboard/recent-activity', {
      params: { limit },
    });
    return res.data;
  },
};

export const alertApi = {
  async getAlerts(params: PageQuery & { severity?: StockStatus } = {}): Promise<StockAlertsSummaryResponse> {
    const res = await apiClient.get<StockAlertsSummaryResponse>('/alerts', { params });
    return res.data;
  },
};

export const reportApi = {
  async getSales(params: PageQuery & DateRangeQuery & { search?: string }): Promise<SalesReportSummaryResponse> {
    const res = await apiClient.get<SalesReportSummaryResponse>('/reports/sales', { params });
    return res.data;
  },

  async getPurchases(
    params: PageQuery & DateRangeQuery & { supplierId?: number },
  ): Promise<PurchaseReportSummaryResponse> {
    const res = await apiClient.get<PurchaseReportSummaryResponse>('/reports/purchases', { params });
    return res.data;
  },

  async getInventory(params: PageQuery & {
    categoryId?: number;
    stockStatus?: StockStatus;
  }): Promise<InventoryReportSummaryResponse> {
    const res = await apiClient.get<InventoryReportSummaryResponse>('/reports/inventory', { params });
    return res.data;
  },

  async getProfit(params: PageQuery & DateRangeQuery): Promise<ProfitReportResponse> {
    const res = await apiClient.get<ProfitReportResponse>('/reports/profit', { params });
    return res.data;
  },

  async getStockMovements(params: PageQuery & DateRangeQuery & {
    productId?: number;
    movementType?: MovementType;
    direction?: 'IN' | 'OUT';
  }): Promise<PagedResponse<StockMovementResponse>> {
    const res = await apiClient.get<PagedResponse<StockMovementResponse>>('/reports/stock-movements', { params });
    return res.data;
  },

  async downloadCsv(endpoint: string, params: Record<string, string | number | undefined>, filename: string): Promise<void> {
    const res = await apiClient.get(endpoint, {
      params,
      responseType: 'blob',
    });
    const url = window.URL.createObjectURL(res.data);
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', filename);
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
  },
};
