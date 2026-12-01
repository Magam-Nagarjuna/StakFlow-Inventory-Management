import { useCallback, useEffect, useState } from 'react';
import { extractApiError } from '../api/client';
import { productApi, stockMovementApi } from '../api/services';
import { EmptyState, ErrorBanner, MovementTypeBadge, Pagination, TableSkeleton } from '../components/ui';
import type { MovementType, PagedResponse, ProductResponse, StockMovementResponse } from '../types/api';
import { formatDateTime } from '../utils/format';

export function StockMovementsPage() {
  const [data, setData] = useState<PagedResponse<StockMovementResponse> | null>(null);
  const [products, setProducts] = useState<ProductResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [productId, setProductId] = useState('');
  const [movementType, setMovementType] = useState('');
  const [direction, setDirection] = useState('');
  const [page, setPage] = useState(0);

  useEffect(() => {
    productApi.search({ page: 0, size: 100 }).then((res) => setProducts(res.content)).catch(() => {});
  }, []);

  const loadMovements = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(
        await stockMovementApi.search({
          page,
          size: 15,
          sort: 'createdAt,desc',
          productId: productId ? Number(productId) : undefined,
          movementType: (movementType as MovementType) || undefined,
          direction: (direction as 'IN' | 'OUT') || undefined,
        }),
      );
    } catch (err) {
      setError(extractApiError(err, 'Failed to load stock movements').message);
    } finally {
      setLoading(false);
    }
  }, [page, productId, movementType, direction]);

  useEffect(() => {
    loadMovements();
  }, [loadMovements]);

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <select
            className="select"
            aria-label="Filter by product"
            value={productId}
            onChange={(e) => {
              setProductId(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All Products</option>
            {products.map((p) => (
              <option key={p.id} value={p.id}>{p.sku} — {p.name}</option>
            ))}
          </select>

          <select
            className="select"
            aria-label="Filter by direction"
            value={direction}
            onChange={(e) => {
              setDirection(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All Directions</option>
            <option value="IN">Stock In (IN)</option>
            <option value="OUT">Stock Out (OUT)</option>
          </select>

          <select
            className="select"
            aria-label="Filter by movement type"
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
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={loadMovements} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={6} cols={6} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No stock movements found" />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Timestamp</th>
                    <th>Product</th>
                    <th>Movement</th>
                    <th className="text-right">Qty</th>
                    <th className="text-right">Stock Level</th>
                    <th>Reference</th>
                    <th>Reason</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((m) => (
                    <tr key={m.id}>
                      <td>{formatDateTime(m.createdAt)}</td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{m.productName}</div>
                        <div className="mono" style={{ color: 'var(--text-muted)' }}>{m.productSku}</div>
                      </td>
                      <td><MovementTypeBadge type={m.movementType} /></td>
                      <td className="text-right" style={{ fontWeight: 700 }}>{m.quantity}</td>
                      <td className="text-right mono">{m.previousStock} &rarr; {m.currentStock}</td>
                      <td className="mono">{m.referenceNumber || '—'}</td>
                      <td style={{ color: 'var(--text-secondary)' }}>{m.reason || '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination
              page={data.page}
              totalPages={data.totalPages}
              totalElements={data.totalElements}
              onPageChange={setPage}
            />
          </>
        )}
      </div>
    </>
  );
}
