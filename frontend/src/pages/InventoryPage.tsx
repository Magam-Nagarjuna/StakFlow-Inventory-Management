import { useCallback, useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { useSearchParams } from 'react-router-dom';
import { Search, SlidersHorizontal } from 'lucide-react';
import { extractApiError } from '../api/client';
import { categoryApi, inventoryApi } from '../api/services';
import { EmptyState, ErrorBanner, Modal, Pagination, StockStatusBadge, TableSkeleton } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import type { AdjustmentType, CategoryResponse, PagedResponse, ProductResponse } from '../types/api';
import { formatCurrency, generateIdempotencyKey } from '../utils/format';
import { useDebouncedValue } from '../utils/hooks';

type InventoryViewFilter = 'all' | 'low-stock' | 'out-of-stock';

export function InventoryPage() {
  const { isAdmin } = useAuth();
  const toast = useToast();
  const [searchParams, setSearchParams] = useSearchParams();

  const initialFilter = (searchParams.get('filter') as InventoryViewFilter) || 'all';
  const [viewFilter, setViewFilter] = useState<InventoryViewFilter>(
    initialFilter === 'low-stock' || initialFilter === 'out-of-stock' ? initialFilter : 'all',
  );
  const [search, setSearch] = useState('');
  const debouncedSearch = useDebouncedValue(search, 300);
  const [categoryId, setCategoryId] = useState('');
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PagedResponse<ProductResponse> | null>(null);
  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [adjustOpen, setAdjustOpen] = useState(false);
  const [adjustProduct, setAdjustProduct] = useState<ProductResponse | null>(null);
  const [adjustmentType, setAdjustmentType] = useState<AdjustmentType>('INCREASE');
  const [quantity, setQuantity] = useState('1');
  const [reason, setReason] = useState('');
  const [idempotencyKey, setIdempotencyKey] = useState(() => generateIdempotencyKey('adj'));
  const [adjustError, setAdjustError] = useState<string | null>(null);
  const [adjusting, setAdjusting] = useState(false);

  useEffect(() => {
    categoryApi.getAll().then(setCategories).catch(() => {});
  }, []);

  const loadInventory = useCallback(async (signal?: AbortSignal) => {
    setLoading(true);
    setError(null);
    try {
      if (viewFilter === 'low-stock') {
        setData(await inventoryApi.getLowStock({ page, size: 12 }));
      } else if (viewFilter === 'out-of-stock') {
        setData(await inventoryApi.getOutOfStock({ page, size: 12 }));
      } else {
        setData(
          await inventoryApi.getCurrent(
            {
              page,
              size: 12,
              search: debouncedSearch.trim() || undefined,
              categoryId: categoryId ? Number(categoryId) : undefined,
            },
            { signal },
          ),
        );
      }
    } catch (err) {
      if (axios.isCancel(err)) return;
      setError(extractApiError(err, 'Failed to load inventory').message);
    } finally {
      if (!signal?.aborted) {
        setLoading(false);
      }
    }
  }, [viewFilter, page, debouncedSearch, categoryId]);

  useEffect(() => {
    const controller = new AbortController();
    loadInventory(controller.signal);
    return () => controller.abort();
  }, [loadInventory]);

  const selectFilter = (next: InventoryViewFilter) => {
    setViewFilter(next);
    setPage(0);
    if (next === 'all') {
      setSearchParams({});
    } else {
      setSearchParams({ filter: next });
    }
  };

  const openAdjustModal = (product: ProductResponse) => {
    setAdjustProduct(product);
    setAdjustmentType('INCREASE');
    setQuantity('1');
    setReason('');
    setIdempotencyKey(generateIdempotencyKey('adj'));
    setAdjustError(null);
    setAdjustOpen(true);
  };

  const handleAdjust = async (e: FormEvent) => {
    e.preventDefault();
    if (!adjustProduct) return;
    setAdjustError(null);
    setAdjusting(true);
    try {
      const movement = await inventoryApi.adjust(
        {
          productId: adjustProduct.id,
          adjustmentType,
          quantity: Number(quantity),
          reason: reason.trim(),
          idempotencyKey,
        },
        idempotencyKey,
      );
      toast.success(
        'Stock adjusted',
        `${adjustProduct.sku}: ${movement.previousStock} -> ${movement.currentStock}`,
      );
      setAdjustOpen(false);
      await loadInventory();
      window.dispatchEvent(new Event('stakflow:inventory-updated'));
    } catch (err) {
      setAdjustError(extractApiError(err, 'Stock adjustment failed').message);
    } finally {
      setAdjusting(false);
    }
  };

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <div style={{ display: 'inline-flex', gap: 6 }}>
            <button
              type="button"
              className={`btn btn-sm ${viewFilter === 'all' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => selectFilter('all')}
            >
              All Active
            </button>
            <button
              type="button"
              className={`btn btn-sm ${viewFilter === 'low-stock' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => selectFilter('low-stock')}
            >
              Low Stock
            </button>
            <button
              type="button"
              className={`btn btn-sm ${viewFilter === 'out-of-stock' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => selectFilter('out-of-stock')}
            >
              Out of Stock
            </button>
          </div>

          {viewFilter === 'all' && (
            <>
              <div className="search-box">
                <Search size={15} />
                <input
                  type="search"
                  className="input"
                  placeholder="Search SKU or name..."
                  value={search}
                  onChange={(e) => {
                    setSearch(e.target.value);
                    setPage(0);
                  }}
                />
              </div>

              <select
                className="select"
                aria-label="Filter by category"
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
            </>
          )}
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={() => loadInventory()} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={6} cols={6} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No inventory records match this view" />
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
                    <th className="text-right">Reorder Level</th>
                    {isAdmin && <th className="text-right">Valuation (Cost)</th>}
                    <th>Status</th>
                    {isAdmin && <th className="text-right">Adjust</th>}
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((p) => (
                    <tr key={p.id}>
                      <td className="mono">{p.sku}</td>
                      <td style={{ fontWeight: 600 }}>{p.name}</td>
                      <td>{p.categoryName}</td>
                      <td className="text-right" style={{ fontWeight: 600 }}>
                        {p.stockQuantity} {p.unit}
                      </td>
                      <td className="text-right">{p.reorderLevel} {p.unit}</td>
                      {isAdmin && (
                        <td className="text-right">
                          {p.costPrice !== null ? formatCurrency(p.costPrice * p.stockQuantity) : '—'}
                        </td>
                      )}
                      <td><StockStatusBadge status={p.stockStatus} /></td>
                      {isAdmin && (
                        <td className="text-right">
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => openAdjustModal(p)}
                          >
                            <SlidersHorizontal size={14} />
                            <span>Adjust</span>
                          </button>
                        </td>
                      )}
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

      <Modal
        open={adjustOpen && adjustProduct !== null}
        title={adjustProduct ? `Manual Stock Adjustment — ${adjustProduct.name}` : 'Stock Adjustment'}
        onClose={() => setAdjustOpen(false)}
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setAdjustOpen(false)}>Cancel</button>
            <button type="submit" form="adjust-form" className="btn btn-primary" disabled={adjusting}>
              {adjusting ? 'Applying...' : 'Apply Adjustment'}
            </button>
          </>
        }
      >
        {adjustProduct && (
          <form id="adjust-form" onSubmit={handleAdjust} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            {adjustError && <ErrorBanner message={adjustError} />}

            <div className="card" style={{ padding: 12, background: 'var(--bg-muted)' }}>
              <div style={{ fontSize: 12.5, color: 'var(--text-secondary)' }}>
                Current Stock for <strong className="mono">{adjustProduct.sku}</strong>:{' '}
                <strong>{adjustProduct.stockQuantity} {adjustProduct.unit}</strong>
              </div>
            </div>

            <div className="form-grid">
              <div className="field">
                <label className="field-label" htmlFor="adj-type">Adjustment Type *</label>
                <select
                  id="adj-type"
                  className="input"
                  value={adjustmentType}
                  onChange={(e) => {
                    setIdempotencyKey(generateIdempotencyKey('adj'));
                    setAdjustmentType(e.target.value as AdjustmentType);
                  }}
                >
                  <option value="INCREASE">INCREASE (+ Stock In)</option>
                  <option value="DECREASE">DECREASE (- Stock Out)</option>
                </select>
              </div>

              <div className="field">
                <label className="field-label" htmlFor="adj-qty">Quantity *</label>
                <input
                  id="adj-qty"
                  type="number"
                  min="1"
                  required
                  className="input"
                  value={quantity}
                  onChange={(e) => {
                    setIdempotencyKey(generateIdempotencyKey('adj'));
                    setQuantity(e.target.value);
                  }}
                />
              </div>
            </div>

            <div className="field">
              <label className="field-label" htmlFor="adj-reason">Mandatory Reason *</label>
              <textarea
                id="adj-reason"
                rows={3}
                required
                placeholder="e.g., Physical cycle count reconciliation, damaged stock write-off"
                className="textarea"
                value={reason}
                onChange={(e) => {
                  setIdempotencyKey(generateIdempotencyKey('adj'));
                  setReason(e.target.value);
                }}
              />
            </div>
          </form>
        )}
      </Modal>
    </>
  );
}
