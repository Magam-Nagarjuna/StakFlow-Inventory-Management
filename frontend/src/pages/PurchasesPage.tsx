import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Eye, Plus, Trash2 } from 'lucide-react';
import { extractApiError } from '../api/client';
import { productApi, purchaseApi, supplierApi } from '../api/services';
import { EmptyState, ErrorBanner, Modal, Pagination, TableSkeleton } from '../components/ui';
import { useToast } from '../context/ToastContext';
import type { PagedResponse, ProductResponse, PurchaseResponse, SupplierResponse } from '../types/api';
import { formatCurrency, formatDateTime, generateIdempotencyKey } from '../utils/format';

interface PurchaseLineDraft {
  productId: string;
  quantity: string;
  unitCost: string;
}

export function PurchasesPage() {
  const toast = useToast();

  const [data, setData] = useState<PagedResponse<PurchaseResponse> | null>(null);
  const [suppliers, setSuppliers] = useState<SupplierResponse[]>([]);
  const [products, setProducts] = useState<ProductResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [supplierFilter, setSupplierFilter] = useState<string>('');
  const [page, setPage] = useState(0);

  const [createOpen, setCreateOpen] = useState(false);
  const [supplierId, setSupplierId] = useState('');
  const [lines, setLines] = useState<PurchaseLineDraft[]>([]);
  const [idempotencyKey, setIdempotencyKey] = useState(() => generateIdempotencyKey('pur'));
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const [detailPurchase, setDetailPurchase] = useState<PurchaseResponse | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const loadLookups = useCallback(async () => {
    try {
      const [supPage, prodPage] = await Promise.all([
        supplierApi.search({ page: 0, size: 100 }),
        productApi.search({ page: 0, size: 100, active: true }),
      ]);
      setSuppliers(supPage.content);
      setProducts(prodPage.content);
    } catch {
      // Handled in UI if needed
    }
  }, []);

  const loadPurchases = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(
        await purchaseApi.search({
          page,
          size: 10,
          sort: 'purchaseDate,desc',
          supplierId: supplierFilter ? Number(supplierFilter) : undefined,
        }),
      );
    } catch (err) {
      setError(extractApiError(err, 'Failed to load purchases').message);
    } finally {
      setLoading(false);
    }
  }, [page, supplierFilter]);

  useEffect(() => {
    loadLookups();
  }, [loadLookups]);

  useEffect(() => {
    loadPurchases();
  }, [loadPurchases]);

  const openCreate = () => {
    const firstProd = products[0];
    setSupplierId(suppliers[0] ? String(suppliers[0].id) : '');
    setLines(
      firstProd
        ? [{ productId: String(firstProd.id), quantity: '1', unitCost: String(firstProd.costPrice) }]
        : [{ productId: '', quantity: '1', unitCost: '0.00' }],
    );
    setIdempotencyKey(generateIdempotencyKey('pur'));
    setFormError(null);
    setCreateOpen(true);
  };

  const resetIdempotency = () => {
    setIdempotencyKey(generateIdempotencyKey('pur'));
  };

  const updateLine = (index: number, patch: Partial<PurchaseLineDraft>) => {
    resetIdempotency();
    setLines((prev) =>
      prev.map((line, i) => {
        if (i !== index) return line;
        const next = { ...line, ...patch };
        if (patch.productId !== undefined) {
          const prod = products.find((p) => String(p.id) === patch.productId);
          if (prod && patch.unitCost === undefined) {
            next.unitCost = String(prod.costPrice);
          }
        }
        return next;
      }),
    );
  };

  const addLine = () => {
    resetIdempotency();
    const firstProd = products[0];
    setLines((prev) => [
      ...prev,
      firstProd
        ? { productId: String(firstProd.id), quantity: '1', unitCost: String(firstProd.costPrice) }
        : { productId: '', quantity: '1', unitCost: '0.00' },
    ]);
  };

  const removeLine = (index: number) => {
    resetIdempotency();
    setLines((prev) => prev.filter((_, i) => i !== index));
  };

  const totalPreview = lines.reduce((sum, line) => {
    const qty = Number(line.quantity) || 0;
    const cost = Number(line.unitCost) || 0;
    return sum + qty * cost;
  }, 0);

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    setFormError(null);
    if (!supplierId) {
      setFormError('Please select a supplier.');
      return;
    }
    if (lines.length === 0 || lines.some((l) => !l.productId || Number(l.quantity) <= 0 || Number(l.unitCost) < 0)) {
      setFormError('Every line item requires a product, quantity > 0, and non-negative unit cost.');
      return;
    }

    setSaving(true);
    try {
      const created = await purchaseApi.create(
        {
          supplierId: Number(supplierId),
          idempotencyKey,
          items: lines.map((l) => ({
            productId: Number(l.productId),
            quantity: Number(l.quantity),
            unitCost: Number(l.unitCost),
          })),
        },
        idempotencyKey,
      );
      toast.success('Purchase recorded', `Reference ${created.referenceNumber} created and stock updated.`);
      setCreateOpen(false);
      await Promise.all([loadPurchases(), loadLookups()]);
      window.dispatchEvent(new Event('stakflow:inventory-updated'));
    } catch (err) {
      // Keep the same idempotencyKey so an uncertain retry safely deduplicates
      setFormError(extractApiError(err, 'Failed to record purchase').message);
    } finally {
      setSaving(false);
    }
  };

  const openDetails = async (id: number) => {
    setDetailLoading(true);
    setDetailPurchase(null);
    try {
      setDetailPurchase(await purchaseApi.getById(id));
    } catch (err) {
      toast.error('Unable to load purchase details', extractApiError(err).message);
    } finally {
      setDetailLoading(false);
    }
  };

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <select
            className="select"
            aria-label="Filter by supplier"
            value={supplierFilter}
            onChange={(e) => {
              setSupplierFilter(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All Suppliers</option>
            {suppliers.map((s) => (
              <option key={s.id} value={s.id}>{s.name}</option>
            ))}
          </select>
        </div>

        <button
          type="button"
          className="btn btn-primary"
          onClick={openCreate}
          disabled={suppliers.length === 0 || products.length === 0}
          title={suppliers.length === 0 || products.length === 0 ? 'Add suppliers and active products first' : undefined}
        >
          <Plus size={16} />
          <span>New Purchase</span>
        </button>
      </div>

      {error && <ErrorBanner message={error} onRetry={loadPurchases} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={5} cols={5} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No purchases recorded" description="Record a supplier purchase to increment product stock." />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Reference Number</th>
                    <th>Supplier</th>
                    <th>Purchase Date</th>
                    <th className="text-right">Total Amount</th>
                    <th className="text-right">Details</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((p) => (
                    <tr key={p.id}>
                      <td className="mono" style={{ fontWeight: 600 }}>{p.referenceNumber}</td>
                      <td>{p.supplierName}</td>
                      <td>{formatDateTime(p.purchaseDate)}</td>
                      <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(p.totalAmount)}</td>
                      <td className="text-right">
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => openDetails(p.id)}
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
        title="Record Purchase"
        onClose={() => setCreateOpen(false)}
        large
        footer={
          <>
            <div style={{ marginRight: 'auto', fontSize: 12, color: 'var(--text-muted)' }}>
              Idempotency Key: <span className="mono">{idempotencyKey}</span>
            </div>
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)}>Cancel</button>
            <button type="submit" form="purchase-form" className="btn btn-primary" disabled={saving}>
              {saving ? 'Submitting...' : 'Submit Purchase'}
            </button>
          </>
        }
      >
        <form id="purchase-form" onSubmit={handleCreate} style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          {formError && <ErrorBanner message={formError} />}

          <div className="field">
            <label className="field-label" htmlFor="pur-supplier">Supplier *</label>
            <select
              id="pur-supplier"
              className="input"
              required
              value={supplierId}
              onChange={(e) => {
                resetIdempotency();
                setSupplierId(e.target.value);
              }}
            >
              <option value="" disabled>Select supplier</option>
              {suppliers.map((s) => (
                <option key={s.id} value={s.id}>{s.name}</option>
              ))}
            </select>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <span className="field-label">Line Items</span>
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
                  <th style={{ width: 110 }}>Qty</th>
                  <th style={{ width: 130 }}>Unit Cost</th>
                  <th className="text-right" style={{ width: 120 }}>Subtotal</th>
                  <th style={{ width: 48 }} />
                </tr>
              </thead>
              <tbody>
                {lines.map((line, idx) => {
                  const sub = (Number(line.quantity) || 0) * (Number(line.unitCost) || 0);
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
                              {p.sku} — {p.name} (Stock: {p.stockQuantity})
                            </option>
                          ))}
                        </select>
                      </td>
                      <td>
                        <input
                          type="number"
                          min="1"
                          required
                          className="input"
                          value={line.quantity}
                          onChange={(e) => updateLine(idx, { quantity: e.target.value })}
                        />
                      </td>
                      <td>
                        <input
                          type="number"
                          min="0"
                          step="0.01"
                          required
                          className="input"
                          value={line.unitCost}
                          onChange={(e) => updateLine(idx, { unitCost: e.target.value })}
                        />
                      </td>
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
        open={detailLoading || detailPurchase !== null}
        title={detailPurchase ? `Purchase — ${detailPurchase.referenceNumber}` : 'Loading Purchase...'}
        onClose={() => {
          setDetailPurchase(null);
          setDetailLoading(false);
        }}
        large
      >
        {detailLoading ? (
          <TableSkeleton rows={4} cols={4} />
        ) : detailPurchase ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
            <div className="detail-grid">
              <div>
                <div className="detail-label">Reference Number</div>
                <div className="detail-value mono">{detailPurchase.referenceNumber}</div>
              </div>
              <div>
                <div className="detail-label">Supplier</div>
                <div className="detail-value">{detailPurchase.supplierName}</div>
              </div>
              <div>
                <div className="detail-label">Purchase Date</div>
                <div className="detail-value">{formatDateTime(detailPurchase.purchaseDate)}</div>
              </div>
              <div>
                <div className="detail-label">Total Amount</div>
                <div className="detail-value" style={{ fontWeight: 700 }}>
                  {formatCurrency(detailPurchase.totalAmount)}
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
                      <th className="text-right">Unit Cost</th>
                      <th className="text-right">Subtotal</th>
                    </tr>
                  </thead>
                  <tbody>
                    {detailPurchase.items.map((item) => (
                      <tr key={item.id}>
                        <td className="mono">{item.productSku}</td>
                        <td>{item.productName}</td>
                        <td className="text-right">{item.quantity}</td>
                        <td className="text-right">{formatCurrency(item.unitCost)}</td>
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
