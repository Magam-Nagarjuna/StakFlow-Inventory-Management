import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle,
  Boxes,
  DollarSign,
  Package,
  PackageX,
  ShoppingBag,
  ShoppingCart,
  TrendingUp,
  Truck,
} from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { extractApiError } from '../api/client';
import { alertApi, dashboardApi } from '../api/services';
import { EmptyState, ErrorBanner, MovementTypeBadge, StatCard, StockStatusBadge, TableSkeleton } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import type {
  CategoryDistributionResponse,
  DashboardSummaryResponse,
  PurchaseTrendPointResponse,
  RecentActivityResponse,
  SalesTrendPointResponse,
  StockAlertResponse,
  TopProductResponse,
} from '../types/api';
import { formatCurrency, formatDateTime } from '../utils/format';

export function OverviewPage() {
  const { isAdmin } = useAuth();

  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [summary, setSummary] = useState<DashboardSummaryResponse | null>(null);
  const [salesTrend, setSalesTrend] = useState<SalesTrendPointResponse[]>([]);
  const [purchaseTrend, setPurchaseTrend] = useState<PurchaseTrendPointResponse[]>([]);
  const [categories, setCategories] = useState<CategoryDistributionResponse[]>([]);
  const [topProducts, setTopProducts] = useState<TopProductResponse[]>([]);
  const [activities, setActivities] = useState<RecentActivityResponse[]>([]);
  const [alerts, setAlerts] = useState<StockAlertResponse[]>([]);

  const loadDashboard = useCallback(async () => {
    setLoading(true);
    setError(null);
    const range = {
      startDate: startDate || undefined,
      endDate: endDate || undefined,
    };

    try {
      const [sum, sTrend, pTrend, catDist, topProd, recentAct, alertSummary] = await Promise.all([
        dashboardApi.getSummary(range),
        dashboardApi.getSalesTrend(range),
        dashboardApi.getPurchaseTrend(range),
        dashboardApi.getCategoryDistribution(),
        dashboardApi.getTopProducts({ ...range, limit: 5 }),
        dashboardApi.getRecentActivity(8),
        alertApi.getAlerts({ page: 0, size: 6 }),
      ]);

      setSummary(sum);
      setSalesTrend(sTrend);
      setPurchaseTrend(pTrend);
      setCategories(catDist);
      setTopProducts(topProd);
      setActivities(recentAct);
      setAlerts(alertSummary.alerts.content);
    } catch (err) {
      setError(extractApiError(err, 'Failed to load dashboard analytics').message);
    } finally {
      setLoading(false);
    }
  }, [startDate, endDate]);

  useEffect(() => {
    loadDashboard();
  }, [loadDashboard]);

  const salesVsPurchasesData = useMemo(() => {
    const byDate = new Map<string, { date: string; salesRevenue: number; purchaseExpenditure: number }>();
    for (const s of salesTrend) {
      byDate.set(s.date, {
        date: s.date,
        salesRevenue: Number(s.revenue),
        purchaseExpenditure: 0,
      });
    }
    for (const p of purchaseTrend) {
      const existing = byDate.get(p.date) ?? {
        date: p.date,
        salesRevenue: 0,
        purchaseExpenditure: 0,
      };
      existing.purchaseExpenditure = Number(p.expenditure);
      byDate.set(p.date, existing);
    }
    return Array.from(byDate.values()).sort((a, b) => a.date.localeCompare(b.date));
  }, [salesTrend, purchaseTrend]);

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <div className="field" style={{ gap: 2 }}>
            <label className="field-label" htmlFor="dash-start" style={{ fontSize: 11 }}>From Date (UTC)</label>
            <input
              id="dash-start"
              type="date"
              className="input input-inline"
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
            />
          </div>
          <div className="field" style={{ gap: 2 }}>
            <label className="field-label" htmlFor="dash-end" style={{ fontSize: 11 }}>To Date (UTC)</label>
            <input
              id="dash-end"
              type="date"
              className="input input-inline"
              value={endDate}
              onChange={(e) => setEndDate(e.target.value)}
            />
          </div>
          {(startDate || endDate) && (
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              style={{ alignSelf: 'flex-end' }}
              onClick={() => {
                setStartDate('');
                setEndDate('');
              }}
            >
              Clear Dates
            </button>
          )}
        </div>

        <Link to="/reports" className="btn btn-secondary btn-sm">
          Open Full Reports
        </Link>
      </div>

      {error && <ErrorBanner message={error} onRetry={loadDashboard} />}

      <div className="stats-grid">
        <StatCard
          label="Active Products"
          value={loading || !summary ? '—' : summary.totalActiveProducts}
          meta={summary ? `${summary.totalStockQuantity} total units in stock` : undefined}
          icon={<Package size={19} />}
        />
        <StatCard
          label="Sales Revenue"
          value={loading || !summary ? '—' : formatCurrency(summary.totalSalesRevenue)}
          meta={startDate || endDate ? 'Selected period' : 'All recorded sales'}
          icon={<ShoppingBag size={19} />}
        />
        <StatCard
          label="Purchase Expenditure"
          value={loading || !summary ? '—' : formatCurrency(summary.totalPurchaseExpenditure)}
          meta={startDate || endDate ? 'Selected period' : 'All recorded purchases'}
          icon={<ShoppingCart size={19} />}
        />
        {isAdmin ? (
          <StatCard
            label="Gross Profit (Snapshot)"
            value={loading || !summary ? '—' : formatCurrency(summary.grossProfit)}
            meta="Excludes operating expenses (not net profit)"
            icon={<TrendingUp size={19} />}
          />
        ) : (
          <StatCard
            label="Total Suppliers"
            value={loading || !summary ? '—' : summary.totalSuppliers}
            meta="Registered vendor accounts"
            icon={<Truck size={19} />}
          />
        )}
      </div>

      <div className="stats-grid">
        {isAdmin ? (
          <StatCard
            label="Inventory Valuation (Cost)"
            value={loading || !summary ? '—' : formatCurrency(summary.inventoryValuation)}
            meta="Stock qty × recorded product cost price"
            icon={<DollarSign size={19} />}
          />
        ) : (
          <StatCard
            label="Total Stock Quantity"
            value={loading || !summary ? '—' : summary.totalStockQuantity}
            meta="Active inventory units"
            icon={<Boxes size={19} />}
          />
        )}
        <StatCard
          label="Low-Stock Products"
          value={loading || !summary ? '—' : summary.lowStockCount}
          meta="Positive stock <= reorder level"
          icon={<AlertTriangle size={19} />}
        />
        <StatCard
          label="Out-of-Stock Products"
          value={loading || !summary ? '—' : summary.outOfStockCount}
          meta="Stock quantity equals zero"
          icon={<PackageX size={19} />}
        />
        <StatCard
          label="Total Suppliers"
          value={loading || !summary ? '—' : summary.totalSuppliers}
          meta="Active vendor directory"
          icon={<Truck size={19} />}
        />
      </div>

      <div className="two-col-grid">
        <div className="card">
          <div className="card-header">
            <div>
              <h2 className="card-title">Sales vs Purchases</h2>
              <p className="card-subtitle">Daily sales revenue vs purchase expenditure</p>
            </div>
          </div>
          <div className="card-body" style={{ height: 270 }}>
            {loading ? (
              <TableSkeleton rows={4} cols={2} />
            ) : salesVsPurchasesData.length === 0 ? (
              <EmptyState title="No transaction trend data" description="Record purchases or sales to view daily comparisons." />
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={salesVsPurchasesData} margin={{ top: 10, right: 16, left: 0, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" />
                  <XAxis dataKey="date" tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                  <YAxis tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                  <Tooltip
                    formatter={(val) => formatCurrency(Number(val))}
                    contentStyle={{ backgroundColor: 'var(--bg-surface)', borderColor: 'var(--border)', borderRadius: 8 }}
                  />
                  <Legend />
                  <Bar dataKey="salesRevenue" name="Sales Revenue" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="purchaseExpenditure" name="Purchases" fill="#94a3b8" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            )}
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <h2 className="card-title">
                {isAdmin && !summary?.costAndProfitRestricted ? 'Revenue & Gross Profit Trend' : 'Daily Revenue Trend'}
              </h2>
              <p className="card-subtitle">
                {isAdmin ? 'Gross profit uses historical SaleItem unitCostSnapshot' : 'Daily sales revenue trend'}
              </p>
            </div>
          </div>
          <div className="card-body" style={{ height: 270 }}>
            {loading ? (
              <TableSkeleton rows={4} cols={2} />
            ) : salesTrend.length === 0 ? (
              <EmptyState title="No sales trend data" description="Sales recorded in the selected range will appear here." />
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={salesTrend} margin={{ top: 10, right: 16, left: 0, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" />
                  <XAxis dataKey="date" tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                  <YAxis tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                  <Tooltip
                    formatter={(val) => formatCurrency(Number(val))}
                    contentStyle={{ backgroundColor: 'var(--bg-surface)', borderColor: 'var(--border)', borderRadius: 8 }}
                  />
                  <Legend />
                  <Line type="monotone" dataKey="revenue" name="Revenue" stroke="#4f46e5" strokeWidth={2} dot={{ r: 3 }} />
                  {isAdmin && !summary?.costAndProfitRestricted && (
                    <Line type="monotone" dataKey="grossProfit" name="Gross Profit" stroke="#10b981" strokeWidth={2} dot={{ r: 3 }} />
                  )}
                </LineChart>
              </ResponsiveContainer>
            )}
          </div>
        </div>
      </div>

      <div className="two-col-grid">
        <div className="card">
          <div className="card-header">
            <div>
              <h2 className="card-title">Inventory Category Distribution</h2>
              <p className="card-subtitle">Active stock units across product categories</p>
            </div>
          </div>
          <div className="card-body" style={{ height: 270 }}>
            {loading ? (
              <TableSkeleton rows={4} cols={2} />
            ) : categories.length === 0 ? (
              <EmptyState title="No categories yet" />
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={categories} margin={{ top: 10, right: 16, left: -10, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" />
                  <XAxis dataKey="categoryName" tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                  <YAxis allowDecimals={false} tick={{ fontSize: 12, fill: 'var(--text-secondary)' }} />
                  <Tooltip
                    contentStyle={{ backgroundColor: 'var(--bg-surface)', borderColor: 'var(--border)', borderRadius: 8 }}
                  />
                  <Legend />
                  <Bar dataKey="totalStockQuantity" name="Stock Units" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="productCount" name="Active SKUs" fill="#64748b" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            )}
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <h2 className="card-title">Stock Alerts</h2>
              <p className="card-subtitle">Derived from active stock quantity vs reorder level</p>
            </div>
            <Link to="/inventory?filter=low-stock" className="btn btn-secondary btn-sm">Manage Stock</Link>
          </div>
          {loading ? (
            <TableSkeleton rows={4} cols={3} />
          ) : alerts.length === 0 ? (
            <EmptyState title="No active stock alerts" description="All active products are above their reorder levels." />
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Product</th>
                    <th className="text-right">Stock</th>
                    <th>Severity</th>
                  </tr>
                </thead>
                <tbody>
                  {alerts.map((a) => (
                    <tr key={a.productId}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{a.name}</div>
                        <div className="mono" style={{ color: 'var(--text-muted)' }}>{a.sku}</div>
                      </td>
                      <td className="text-right">{a.stockQuantity} / {a.reorderLevel} {a.unit}</td>
                      <td><StockStatusBadge status={a.severity} /></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      <div className="two-col-grid">
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Top-Selling Products</h2>
          </div>
          {loading ? (
            <TableSkeleton rows={4} cols={4} />
          ) : topProducts.length === 0 ? (
            <EmptyState title="No sales items yet" />
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Product</th>
                    <th className="text-right">Units</th>
                    <th className="text-right">Revenue</th>
                    {isAdmin && <th className="text-right">Gross Profit</th>}
                  </tr>
                </thead>
                <tbody>
                  {topProducts.map((tp) => (
                    <tr key={tp.productId}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{tp.name}</div>
                        <div className="mono" style={{ color: 'var(--text-muted)' }}>{tp.sku}</div>
                      </td>
                      <td className="text-right">{tp.unitsSold}</td>
                      <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(tp.salesRevenue)}</td>
                      {isAdmin && (
                        <td className="text-right" style={{ color: 'var(--success-text)', fontWeight: 600 }}>
                          {tp.grossProfit !== null ? formatCurrency(tp.grossProfit) : '—'}
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Recent Activity</h2>
          </div>
          {loading ? (
            <TableSkeleton rows={4} cols={3} />
          ) : activities.length === 0 ? (
            <EmptyState title="No recent activity" />
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Event</th>
                    <th className="text-right">Amount</th>
                    <th>Timestamp</th>
                  </tr>
                </thead>
                <tbody>
                  {activities.map((act, idx) => (
                    <tr key={`${act.activityType}-${act.referenceNumber ?? idx}-${idx}`}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{act.title}</div>
                        <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{act.detail}</div>
                      </td>
                      <td className="text-right">{act.amount !== null ? formatCurrency(act.amount) : '—'}</td>
                      <td>{formatDateTime(act.timestamp)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div>
            <h2 className="card-title">Recent Stock Movements</h2>
            <p className="card-subtitle">
              Valuation method: stock quantity &times; recorded product cost price (not FIFO or weighted-average).
            </p>
          </div>
          <Link to="/stock-movements" className="btn btn-secondary btn-sm">View Ledger</Link>
        </div>
        {loading ? (
          <TableSkeleton rows={4} cols={5} />
        ) : !summary || summary.recentMovements.length === 0 ? (
          <EmptyState title="No stock movements recorded yet" />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Type</th>
                  <th className="text-right">Qty</th>
                  <th className="text-right">Stock Change</th>
                  <th>Reference</th>
                  <th>Timestamp</th>
                </tr>
              </thead>
              <tbody>
                {summary.recentMovements.map((m) => (
                  <tr key={m.id}>
                    <td>
                      <div style={{ fontWeight: 600 }}>{m.productName}</div>
                      <div className="mono" style={{ color: 'var(--text-muted)' }}>{m.productSku}</div>
                    </td>
                    <td><MovementTypeBadge type={m.movementType} /></td>
                    <td className="text-right" style={{ fontWeight: 600 }}>{m.quantity}</td>
                    <td className="text-right mono">{m.previousStock} &rarr; {m.currentStock}</td>
                    <td className="mono">{m.referenceNumber || '—'}</td>
                    <td>{formatDateTime(m.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </>
  );
}
