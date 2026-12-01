import { useCallback, useEffect, useState } from 'react';
import { Download } from 'lucide-react';
import { extractApiError } from '../api/client';
import { categoryApi, reportApi, supplierApi } from '../api/services';
import {
  EmptyState,
  ErrorBanner,
  MovementTypeBadge,
  Pagination,
  StockStatusBadge,
  TableSkeleton,
} from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import type {
  CategoryResponse,
  InventoryReportSummaryResponse,
  MovementType,
  PagedResponse,
  ProfitReportResponse,
  PurchaseReportSummaryResponse,
  SalesReportSummaryResponse,
  StockMovementResponse,
  StockStatus,
  SupplierResponse,
} from '../types/api';
import { formatCurrency, formatDateTime } from '../utils/format';
import { useDebouncedValue } from '../utils/hooks';

type ReportTab = 'sales' | 'purchases' | 'inventory' | 'profit' | 'movements';

export function ReportsPage() {
  const { isAdmin } = useAuth();
  const toast = useToast();

  const [tab, setTab] = useState<ReportTab>('sales');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [page, setPage] = useState(0);

  const [search, setSearch] = useState('');
  const debouncedSearch = useDebouncedValue(search, 300);
  const [supplierId, setSupplierId] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [stockStatus, setStockStatus] = useState('');
  const [direction, setDirection] = useState('');
  const [movementType, setMovementType] = useState('');

  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [suppliers, setSuppliers] = useState<SupplierResponse[]>([]);

  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [salesReport, setSalesReport] = useState<SalesReportSummaryResponse | null>(null);
  const [purchaseReport, setPurchaseReport] = useState<PurchaseReportSummaryResponse | null>(null);
  const [inventoryReport, setInventoryReport] = useState<InventoryReportSummaryResponse | null>(null);
  const [profitReport, setProfitReport] = useState<ProfitReportResponse | null>(null);
  const [movementReport, setMovementReport] = useState<PagedResponse<StockMovementResponse> | null>(null);

  useEffect(() => {
    categoryApi.getAll().then(setCategories).catch(() => {});
    supplierApi.search({ page: 0, size: 100 }).then((r) => setSuppliers(r.content)).catch(() => {});
  }, []);

  const loadReport = useCallback(async () => {
    setLoading(true);
    setError(null);
    const range = {
      startDate: startDate || undefined,
      endDate: endDate || undefined,
    };
    try {
      if (tab === 'sales') {
        setSalesReport(
          await reportApi.getSales({
            ...range,
            page,
            size: 15,
            search: debouncedSearch.trim() || undefined,
          }),
        );
      } else if (tab === 'purchases') {
        setPurchaseReport(
          await reportApi.getPurchases({
            ...range,
            page,
            size: 15,
            supplierId: supplierId ? Number(supplierId) : undefined,
          }),
        );
      } else if (tab === 'inventory') {
        setInventoryReport(
          await reportApi.getInventory({
            page,
            size: 15,
            categoryId: categoryId ? Number(categoryId) : undefined,
            stockStatus: (stockStatus as StockStatus) || undefined,
          }),
        );
      } else if (tab === 'profit') {
        setProfitReport(await reportApi.getProfit({ ...range, page, size: 15 }));
      } else {
        setMovementReport(
          await reportApi.getStockMovements({
            ...range,
            page,
            size: 15,
            direction: (direction as 'IN' | 'OUT') || undefined,
            movementType: (movementType as MovementType) || undefined,
          }),
        );
      }
    } catch (err) {
      setError(extractApiError(err, 'Failed to load report').message);
    } finally {
      setLoading(false);
    }
  }, [tab, startDate, endDate, page, debouncedSearch, supplierId, categoryId, stockStatus, direction, movementType]);

  useEffect(() => {
    loadReport();
  }, [loadReport]);

  const switchTab = (next: ReportTab) => {
    setTab(next);
    setPage(0);
    setError(null);
  };

  const handleExport = async () => {
    setExporting(true);
    try {
      const range = {
        startDate: startDate || undefined,
        endDate: endDate || undefined,
      };
      if (tab === 'sales') {
        await reportApi.downloadCsv('/reports/sales/export', { ...range, search: search.trim() || undefined }, 'stakflow-sales-report.csv');
      } else if (tab === 'purchases') {
        await reportApi.downloadCsv('/reports/purchases/export', { ...range, supplierId: supplierId ? Number(supplierId) : undefined }, 'stakflow-purchases-report.csv');
      } else if (tab === 'inventory') {
        await reportApi.downloadCsv('/reports/inventory/export', { categoryId: categoryId ? Number(categoryId) : undefined, stockStatus: stockStatus || undefined }, 'stakflow-inventory-report.csv');
      } else if (tab === 'profit') {
        await reportApi.downloadCsv('/reports/profit/export', range, 'stakflow-gross-profit-report.csv');
      } else {
        await reportApi.downloadCsv('/reports/stock-movements/export', { ...range, direction: direction || undefined, movementType: movementType || undefined }, 'stakflow-stock-movements-report.csv');
      }
      toast.success('CSV exported', 'Report download started.');
    } catch (err) {
      toast.error('Export failed', extractApiError(err).message);
    } finally {
      setExporting(false);
    }
  };

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <button
            type="button"
            className={`btn btn-sm ${tab === 'sales' ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => switchTab('sales')}
          >
            Sales Report
          </button>
          <button
            type="button"
            className={`btn btn-sm ${tab === 'purchases' ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => switchTab('purchases')}
          >
            Purchase Report
          </button>
          <button
            type="button"
            className={`btn btn-sm ${tab === 'inventory' ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => switchTab('inventory')}
          >
            Inventory Report
          </button>
          {isAdmin && (
            <button
              type="button"
              className={`btn btn-sm ${tab === 'profit' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => switchTab('profit')}
            >
              Gross Profit Report
            </button>
          )}
          <button
            type="button"
            className={`btn btn-sm ${tab === 'movements' ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => switchTab('movements')}
          >
            Stock Movements
          </button>
        </div>

        <button type="button" className="btn btn-primary btn-sm" onClick={handleExport} disabled={exporting}>
          <Download size={15} />
          <span>{exporting ? 'Exporting...' : 'Export CSV'}</span>
        </button>
      </div>

      <div className="card">
        <div className="card-body filter-row">
          {tab !== 'inventory' && (
            <>
              <div className="field" style={{ gap: 2 }}>
                <label className="field-label" htmlFor="rep-start" style={{ fontSize: 11 }}>From Date (UTC)</label>
                <input
                  id="rep-start"
                  type="date"
                  className="input input-inline"
                  value={startDate}
                  onChange={(e) => {
                    setStartDate(e.target.value);
                    setPage(0);
                  }}
                />
              </div>
              <div className="field" style={{ gap: 2 }}>
                <label className="field-label" htmlFor="rep-end" style={{ fontSize: 11 }}>To Date (UTC)</label>
                <input
                  id="rep-end"
                  type="date"
                  className="input input-inline"
                  value={endDate}
                  onChange={(e) => {
                    setEndDate(e.target.value);
                    setPage(0);
                  }}
                />
              </div>
            </>
          )}

          {tab === 'sales' && (
            <input
              type="search"
              className="input input-inline"
              style={{ minWidth: 220 }}
              placeholder="Search reference or customer..."
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(0);
              }}
            />
          )}

          {tab === 'purchases' && (
            <select
              className="select"
              value={supplierId}
              onChange={(e) => {
                setSupplierId(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All Suppliers</option>
              {suppliers.map((s) => (
                <option key={s.id} value={s.id}>{s.name}</option>
              ))}
            </select>
          )}

          {tab === 'inventory' && (
            <>
              <select
                className="select"
                value={categoryId}
                onChange={(e) => {
                  setCategoryId(e.target.value);
                  setPage(0);
                }}
              >
                <option value="">All Categories</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>{c.name}</option>
                ))}
              </select>
              <select
                className="select"
                value={stockStatus}
                onChange={(e) => {
                  setStockStatus(e.target.value);
                  setPage(0);
                }}
              >
                <option value="">All Stock Status</option>
                <option value="IN_STOCK">In Stock</option>
                <option value="LOW_STOCK">Low Stock</option>
                <option value="OUT_OF_STOCK">Out of Stock</option>
              </select>
            </>
          )}

          {tab === 'movements' && (
            <>
              <select
                className="select"
                value={direction}
                onChange={(e) => {
                  setDirection(e.target.value);
                  setPage(0);
                }}
              >
                <option value="">All Directions</option>
                <option value="IN">IN</option>
                <option value="OUT">OUT</option>
              </select>
              <select
                className="select"
                value={movementType}
                onChange={(e) => {
                  setMovementType(e.target.value);
                  setPage(0);
                }}
              >
                <option value="">All Movement Types</option>
                <option value="PURCHASE_IN">PURCHASE_IN</option>
                <option value="SALE_OUT">SALE_OUT</option>
                <option value="ADJUSTMENT_IN">ADJUSTMENT_IN</option>
                <option value="ADJUSTMENT_OUT">ADJUSTMENT_OUT</option>
              </select>
            </>
          )}
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={loadReport} />}

      {tab === 'sales' && salesReport && !loading && (
        <div className="two-col-grid">
          <div className="card stat-card">
            <div>
              <div className="stat-label">Matching Sales Orders</div>
              <div className="stat-value">{salesReport.totalOrders}</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">Total Sales Revenue</div>
              <div className="stat-value">{formatCurrency(salesReport.totalRevenue)}</div>
            </div>
          </div>
        </div>
      )}

      {tab === 'purchases' && purchaseReport && !loading && (
        <div className="two-col-grid">
          <div className="card stat-card">
            <div>
              <div className="stat-label">Matching Purchase Orders</div>
              <div className="stat-value">{purchaseReport.totalOrders}</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">Total Purchase Expenditure</div>
              <div className="stat-value">{formatCurrency(purchaseReport.totalExpenditure)}</div>
            </div>
          </div>
        </div>
      )}

      {tab === 'inventory' && inventoryReport && !loading && (
        <div className="stats-grid">
          <div className="card stat-card">
            <div>
              <div className="stat-label">Active Products</div>
              <div className="stat-value">{inventoryReport.totalActiveProducts}</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">Total Stock Units</div>
              <div className="stat-value">{inventoryReport.totalStockQuantity}</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">Low / Out-of-Stock</div>
              <div className="stat-value">{inventoryReport.lowStockCount} / {inventoryReport.outOfStockCount}</div>
            </div>
          </div>
          {!inventoryReport.costRestricted && (
            <div className="card stat-card">
              <div>
                <div className="stat-label">Cost Valuation</div>
                <div className="stat-value">{formatCurrency(inventoryReport.totalCostValuation)}</div>
                <div className="stat-meta">Qty &times; recorded cost price</div>
              </div>
            </div>
          )}
        </div>
      )}

      {tab === 'profit' && profitReport && !loading && (
        <div className="stats-grid">
          <div className="card stat-card">
            <div>
              <div className="stat-label">Sales Revenue</div>
              <div className="stat-value">{formatCurrency(profitReport.totalRevenue)}</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">COGS (Historical Snapshot)</div>
              <div className="stat-value">{formatCurrency(profitReport.totalCostOfGoodsSold)}</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">Gross Profit</div>
              <div className="stat-value">{formatCurrency(profitReport.totalGrossProfit)}</div>
              <div className="stat-meta">Not net profit (excludes overhead/tax)</div>
            </div>
          </div>
          <div className="card stat-card">
            <div>
              <div className="stat-label">Gross Margin</div>
              <div className="stat-value">{profitReport.grossMarginPercent}%</div>
            </div>
          </div>
        </div>
      )}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={6} cols={5} />
        ) : tab === 'sales' ? (
          !salesReport || salesReport.sales.content.length === 0 ? (
            <EmptyState title="No sales found for this filter" />
          ) : (
            <>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Reference</th>
                      <th>Customer</th>
                      <th>Sale Date (UTC)</th>
                      <th className="text-right">Total Amount</th>
                    </tr>
                  </thead>
                  <tbody>
                    {salesReport.sales.content.map((s) => (
                      <tr key={s.id}>
                        <td className="mono">{s.referenceNumber}</td>
                        <td>{s.customerName || 'Walk-in'}</td>
                        <td>{formatDateTime(s.saleDate)}</td>
                        <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(s.totalAmount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination
                page={salesReport.sales.page}
                totalPages={salesReport.sales.totalPages}
                totalElements={salesReport.sales.totalElements}
                onPageChange={setPage}
              />
            </>
          )
        ) : tab === 'purchases' ? (
          !purchaseReport || purchaseReport.purchases.content.length === 0 ? (
            <EmptyState title="No purchases found for this filter" />
          ) : (
            <>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Reference</th>
                      <th>Supplier</th>
                      <th>Purchase Date (UTC)</th>
                      <th className="text-right">Total Amount</th>
                    </tr>
                  </thead>
                  <tbody>
                    {purchaseReport.purchases.content.map((p) => (
                      <tr key={p.id}>
                        <td className="mono">{p.referenceNumber}</td>
                        <td>{p.supplierName}</td>
                        <td>{formatDateTime(p.purchaseDate)}</td>
                        <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(p.totalAmount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination
                page={purchaseReport.purchases.page}
                totalPages={purchaseReport.purchases.totalPages}
                totalElements={purchaseReport.purchases.totalElements}
                onPageChange={setPage}
              />
            </>
          )
        ) : tab === 'inventory' ? (
          !inventoryReport || inventoryReport.items.content.length === 0 ? (
            <EmptyState title="No inventory items match this filter" />
          ) : (
            <>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>SKU</th>
                      <th>Product</th>
                      <th>Category</th>
                      <th className="text-right">Stock</th>
                      <th className="text-right">Selling Price</th>
                      {!inventoryReport.costRestricted && <th className="text-right">Cost Price</th>}
                      {!inventoryReport.costRestricted && <th className="text-right">Valuation</th>}
                      <th>Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {inventoryReport.items.content.map((item) => (
                      <tr key={item.productId}>
                        <td className="mono">{item.sku}</td>
                        <td style={{ fontWeight: 600 }}>{item.name}</td>
                        <td>{item.categoryName}</td>
                        <td className="text-right">{item.stockQuantity} {item.unit}</td>
                        <td className="text-right">{formatCurrency(item.sellingPrice)}</td>
                        {!inventoryReport.costRestricted && (
                          <td className="text-right">{formatCurrency(item.costPrice)}</td>
                        )}
                        {!inventoryReport.costRestricted && (
                          <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(item.costValuation)}</td>
                        )}
                        <td><StockStatusBadge status={item.stockStatus} /></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination
                page={inventoryReport.items.page}
                totalPages={inventoryReport.items.totalPages}
                totalElements={inventoryReport.items.totalElements}
                onPageChange={setPage}
              />
            </>
          )
        ) : tab === 'profit' ? (
          !profitReport || profitReport.items.content.length === 0 ? (
            <EmptyState title="No sold items in selected date range" />
          ) : (
            <>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>SKU</th>
                      <th>Product</th>
                      <th className="text-right">Units Sold</th>
                      <th className="text-right">Revenue</th>
                      <th className="text-right">COGS (Snapshot)</th>
                      <th className="text-right">Gross Profit</th>
                      <th className="text-right">Margin</th>
                    </tr>
                  </thead>
                  <tbody>
                    {profitReport.items.content.map((row) => (
                      <tr key={row.productId}>
                        <td className="mono">{row.sku}</td>
                        <td style={{ fontWeight: 600 }}>{row.name}</td>
                        <td className="text-right">{row.unitsSold}</td>
                        <td className="text-right">{formatCurrency(row.salesRevenue)}</td>
                        <td className="text-right">{formatCurrency(row.costOfGoodsSold)}</td>
                        <td className="text-right" style={{ fontWeight: 600, color: 'var(--success-text)' }}>
                          {formatCurrency(row.grossProfit)}
                        </td>
                        <td className="text-right">{row.grossMarginPercent}%</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination
                page={profitReport.items.page}
                totalPages={profitReport.items.totalPages}
                totalElements={profitReport.items.totalElements}
                onPageChange={setPage}
              />
            </>
          )
        ) : !movementReport || movementReport.content.length === 0 ? (
          <EmptyState title="No stock movements found for this filter" />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Timestamp (UTC)</th>
                    <th>Product</th>
                    <th>Type</th>
                    <th className="text-right">Qty</th>
                    <th className="text-right">Stock Change</th>
                    <th>Reference</th>
                    <th>Reason</th>
                  </tr>
                </thead>
                <tbody>
                  {movementReport.content.map((m) => (
                    <tr key={m.id}>
                      <td>{formatDateTime(m.createdAt)}</td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{m.productName}</div>
                        <div className="mono" style={{ color: 'var(--text-muted)' }}>{m.productSku}</div>
                      </td>
                      <td><MovementTypeBadge type={m.movementType} /></td>
                      <td className="text-right" style={{ fontWeight: 600 }}>{m.quantity}</td>
                      <td className="text-right mono">{m.previousStock} &rarr; {m.currentStock}</td>
                      <td className="mono">{m.referenceNumber || '—'}</td>
                      <td>{m.reason || '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination
              page={movementReport.page}
              totalPages={movementReport.totalPages}
              totalElements={movementReport.totalElements}
              onPageChange={setPage}
            />
          </>
        )}
      </div>
    </>
  );
}
