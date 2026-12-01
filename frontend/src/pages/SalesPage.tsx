import { useCallback, useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { Eye, Plus, Search, Trash2 } from 'lucide-react';
import { extractApiError } from '../api/client';
import { productApi, saleApi } from '../api/services';
import { EmptyState, ErrorBanner, Modal, Pagination, TableSkeleton } from '../components/ui';
import { useToast } from '../context/ToastContext';
import type { PagedResponse, ProductResponse, SaleResponse } from '../types/api';
import { formatCurrency, formatDateTime, generateIdempotencyKey } from '../utils/format';
import { useDebouncedValue } from '../utils/hooks';

interface SaleLineDraft {
  productId: string;
  quantity: string;
}

export function SalesPage() {
  const toast = useToast();

  const [data, setData] = useState<PagedResponse<SaleResponse> | null>(null);
  const [products, setProducts] = useState<ProductResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const debouncedSearch = useDebouncedValue(search, 300);
  const [page, setPage] = useState(0);

  const [createOpen, setCreateOpen] = useState(false);
  const [customerName, setCustomerName] = useState('');
  const [lines, setLines] = useState<SaleLineDraft[]>([]);
  const [idempotencyKey, setIdempotencyKey] = useState(() => generateIdempotencyKey('sal'));
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const [detailSale, setDetailSale] = useState<SaleResponse | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const loadProducts = useCallback(async () => {
    try {
      const res = await productApi.search({ page: 0, size: 100, active: true });
      setProducts(res.content);
    } catch {
      // Handled if form opens
    }
  }, []);

  const loadSales = useCallback(async (signal?: AbortSignal) => {
    setLoading(true);
    setError(null);
    try {
      setData(
        await saleApi.search(
          {
            page,
            size: 10,
            sort: 'saleDate,desc',
            search: debouncedSearch.trim() || undefined,
          },
          { signal },
        ),
      );
    } catch (err) {
      if (axios.isCancel(err)) return;
      setError(extractApiError(err, 'Failed to load sales').message);
    } finally {
      if (!signal?.aborted) {
        setLoading(false);
      }
    }
  }, [page, debouncedSearch]);

  useEffect(() => {
    loadProducts();
  }, [loadProducts]);

  useEffect(() => {
    const controller = new AbortController();
    loadSales(controller.signal);
    return () => controller.abort();
  }, [loadSales]);

  const openCreate = () => {
    const firstProd = products[0];
    setCustomerName('');
    setLines(firstProd ? [{ productId: String(firstProd.id), quantity: '1' }] : [{ productId: '', quantity: '1' }]);
    setIdempotencyKey(generateIdempotencyKey('sal'));
    setFormError(null);
    setCreateOpen(true);
  };

  const resetIdempotency = () => {
    setIdempotencyKey(generateIdempotencyKey('sal'));
  };

  const updateLine = (index: number, patch: Partial<SaleLineDraft>) => {
    resetIdempotency();
    setLines((prev) => prev.map((line, i) => (i === index ? { ...line, ...patch } : line)));
  };

  const addLine = () => {
    resetIdempotency();
    const firstProd = products[0];
    setLines((prev) => [...prev, firstProd ? { productId: String(firstProd.id), quantity: '1' } : { productId: '', quantity: '1' }]);
  };

  const removeLine = (index: number) => {
    resetIdempotency();
    setLines((prev) => prev.filter((_, i) => i !== index));
  };

  const totalPreview = lines.reduce((sum, line) => {
    const prod = products.find((p) => String(p.id) === line.productId);
    const price = prod ? Number(prod.sellingPrice) : 0;
    const qty = Number(line.quantity) || 0;
    return sum + price * qty;
  }, 0);

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    setFormError(null);
    if (lines.length === 0 || lines.some((l) => !l.productId || Number(l.quantity) <= 0)) {
      setFormError('Every sale line requires a product and quantity greater than zero.');
      return;
    }

    setSaving(true);
    try {
      const created = await saleApi.create(
        {
          customerName: customerName.trim() || undefined,
          idempotencyKey,
          items: lines.map((l) => ({
            productId: Number(l.productId),
            quantity: Number(l.quantity),
          })),
        },
        idempotencyKey,
      );
      toast.success('Sale recorded', `Reference ${created.referenceNumber} created and stock deducted.`);
      setCreateOpen(false);
      await Promise.all([loadSales(), loadProducts()]);
      window.dispatchEvent(new Event('stakflow:inventory-updated'));
    } catch (err) {
      // Keep the same idempotencyKey for safe retries; surface 422 InsufficientStockException clearly
      setFormError(extractApiError(err, 'Failed to record sale').message);
    } finally {
      setSaving(false);
    }
  };

  const openDetails = async (id: number) => {
    setDetailLoading(true);
    setDetailSale(null);
    try {
      setDetailSale(await saleApi.getById(id));
    } catch (err) {
      toast.error('Unable to load sale details', extractApiError(err).message);
    } finally {
      setDetailLoading(false);
    }
  };

  return (
    <>
      <div className="page-toolbar">
        <div className="search-box">
          <Search size={15} />
          <input
            type="search"
            className="input"
            placeholder="Search reference or customer..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(0);
            }}
          />
        </div>

        <button
          type="button"
          className="btn btn-primary"
          onClick={openCreate}
          disabled={products.length === 0}
          title={products.length === 0 ? 'Add active products first' : undefined}
        >
          <Plus size={16} />
          <span>New Sale</span>
        </button>
      </div>

      {error && <ErrorBanner message={error} onRetry={() => loadSales()} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={5} cols={5} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No sales recorded" description="Create a sale to deduct inventory and capture revenue." />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Reference Number</th>
                    <th>Customer</th>
                    <th>Sale Date</th>
                    <th className="text-right">Total Amount</th>
                    <th className="text-right">Details</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((s) => (
                    <tr key={s.id}>
                      <td className="mono" style={{ fontWeight: 600 }}>{s.referenceNumber}</td>
                      <td>{s.customerName || 'Walk-in'}</td>
                      <td>{formatDateTime(s.saleDate)}</td>
                      <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(s.totalAmount)}</td>
                      <td className="text-right">
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => openDetails(s.id)}
                        >
                          <Eye size={14} />
                          <span>View</span>
                        </button>
                      </td>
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
        open={createOpen}
        title="Create Sale"
        onClose={() => setCreateOpen(false)}
        large
        footer={
          <>
            <div style={{ marginRight: 'auto', fontSize: 12, color: 'var(--text-muted)' }}>
              Idempotency Key: <span className="mono">{idempotencyKey}</span>
            </div>
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)}>Cancel</button>
            <button type="submit" form="sale-form" className="btn btn-primary" disabled={saving}>
              {saving ? 'Submitting...' : 'Complete Sale'}
            </button>
          </>
        }
      >
        <form id="sale-form" onSubmit={handleCreate} style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          {formError && <ErrorBanner message={formError} />}

          <div className="field">
            <label className="field-label" htmlFor="sale-customer">Customer Name (optional)</label>
            <input
              id="sale-customer"
              className="input"
              placeholder="Walk-in Customer or Company Name"
              value={customerName}
              onChange={(e) => {
                resetIdempotency();
                setCustomerName(e.target.value);
              }}
            />
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <span className="field-label">Line Items (selling prices are controlled by backend)</span>
            <button type="button" className="btn btn-secondary btn-sm" onClick={addLine}>
              <Plus size={14} />
              <span>Add Item</span>
            </button>
          </div>

          <div className="table-wrap" style={{ border: '1px solid var(--border)', borderRadius: 8 }}>
            <table>
              <thead>
                <tr>
                  <th>Product</th>
                  <th className="text-right" style={{ width: 110 }}>Available</th>
                  <th style={{ width: 100 }}>Qty</th>
                  <th className="text-right" style={{ width: 110 }}>Unit Price</th>
                  <th className="text-right" style={{ width: 115 }}>Subtotal</th>
                  <th style={{ width: 44 }} />
                </tr>
              </thead>
              <tbody>
                {lines.map((line, idx) => {
                  const prod = products.find((p) => String(p.id) === line.productId);
                  const qty = Number(line.quantity) || 0;
                  const unitPrice = prod ? Number(prod.sellingPrice) : 0;
                  const sub = unitPrice * qty;
                  const exceedsStock = prod ? qty > prod.stockQuantity : false;

                  return (
                    <tr key={idx}>
                      <td>
                        <select
                          className="input"
                          required
                          value={line.productId}
                          onChange={(e) => updateLine(idx, { productId: e.target.value })}
                        >
                          <option value="" disabled>Select product</option>
                          {products.map((p) => (
                            <option key={p.id} value={p.id}>
                              {p.sku} — {p.name}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="text-right">
                        {prod ? (
                          <span className={`badge ${prod.stockQuantity > 0 ? 'badge-neutral' : 'badge-danger'}`}>
                            {prod.stockQuantity} {prod.unit}
                          </span>
                        ) : '—'}
                      </td>
                      <td>
                        <input
                          type="number"
                          min="1"
                          required
                          className={`input ${exceedsStock ? 'input-error' : ''}`}
                          value={line.quantity}
                          onChange={(e) => updateLine(idx, { quantity: e.target.value })}
                        />
                        {exceedsStock && (
                          <span className="field-error">Exceeds available ({prod?.stockQuantity})</span>
                        )}
                      </td>
                      <td className="text-right">{formatCurrency(unitPrice)}</td>
                      <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(sub)}</td>
                      <td className="text-right">
                        {lines.length > 1 && (
                          <button
                            type="button"
                            className="icon-btn"
                            aria-label="Remove item"
                            onClick={() => removeLine(idx)}
                            style={{ color: 'var(--danger-text)' }}
                          >
                            <Trash2 size={15} />
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', fontSize: 16, fontWeight: 700 }}>
            Total Preview: {formatCurrency(totalPreview)}
          </div>
        </form>
      </Modal>

      <Modal
        open={detailLoading || detailSale !== null}
        title={detailSale ? `Sale — ${detailSale.referenceNumber}` : 'Loading Sale...'}
        onClose={() => {
          setDetailSale(null);
          setDetailLoading(false);
        }}
        large
      >
        {detailLoading ? (
          <TableSkeleton rows={4} cols={4} />
        ) : detailSale ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
            <div className="detail-grid">
              <div>
                <div className="detail-label">Reference Number</div>
                <div className="detail-value mono">{detailSale.referenceNumber}</div>
              </div>
              <div>
                <div className="detail-label">Customer</div>
                <div className="detail-value">{detailSale.customerName || 'Walk-in'}</div>
              </div>
              <div>
                <div className="detail-label">Sale Date</div>
                <div className="detail-value">{formatDateTime(detailSale.saleDate)}</div>
              </div>
              <div>
                <div className="detail-label">Total Amount</div>
                <div className="detail-value" style={{ fontWeight: 700 }}>
                  {formatCurrency(detailSale.totalAmount)}
                </div>
              </div>
            </div>

            <div className="card">
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>SKU</th>
                      <th>Product</th>
                      <th className="text-right">Quantity</th>
                      <th className="text-right">Unit Price</th>
                      <th className="text-right">Subtotal</th>
                    </tr>
                  </thead>
                  <tbody>
                    {detailSale.items.map((item) => (
                      <tr key={item.id}>
                        <td className="mono">{item.productSku}</td>
                        <td>{item.productName}</td>
                        <td className="text-right">{item.quantity}</td>
                        <td className="text-right">{formatCurrency(item.unitPrice)}</td>
                        <td className="text-right" style={{ fontWeight: 600 }}>
                          {formatCurrency(item.subtotal)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        ) : null}
      </Modal>
    </>
  );
}
