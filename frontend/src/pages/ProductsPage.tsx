import { useCallback, useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { Eye, Pencil, Plus, PowerOff, Search } from 'lucide-react';
import { extractApiError } from '../api/client';
import { categoryApi, productApi } from '../api/services';
import {
  ActiveBadge,
  ConfirmDialog,
  EmptyState,
  ErrorBanner,
  Modal,
  Pagination,
  StockStatusBadge,
  TableSkeleton,
} from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import type { CategoryResponse, PagedResponse, ProductResponse, StockStatus } from '../types/api';
import { formatCurrency, formatDateTime } from '../utils/format';
import { useDebouncedValue } from '../utils/hooks';

interface ProductFormState {
  sku: string;
  name: string;
  description: string;
  categoryId: string;
  costPrice: string;
  sellingPrice: string;
  stockQuantity: string;
  reorderLevel: string;
  unit: string;
  active: boolean;
}

const EMPTY_FORM: ProductFormState = {
  sku: '',
  name: '',
  description: '',
  categoryId: '',
  costPrice: '',
  sellingPrice: '',
  stockQuantity: '0',
  reorderLevel: '5',
  unit: 'pcs',
  active: true,
};

export function ProductsPage() {
  const { isAdmin } = useAuth();
  const toast = useToast();

  const [data, setData] = useState<PagedResponse<ProductResponse> | null>(null);
  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const debouncedSearch = useDebouncedValue(search, 300);
  const [categoryId, setCategoryId] = useState<string>('');
  const [stockStatus, setStockStatus] = useState<string>('');
  const [activeFilter, setActiveFilter] = useState<string>('true');
  const [page, setPage] = useState(0);

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<ProductResponse | null>(null);
  const [form, setForm] = useState<ProductFormState>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);

  const [detailProduct, setDetailProduct] = useState<ProductResponse | null>(null);
  const [deactivateTarget, setDeactivateTarget] = useState<ProductResponse | null>(null);
  const [deactivating, setDeactivating] = useState(false);

  const loadCategories = useCallback(async () => {
    try {
      const list = await categoryApi.getAll();
      setCategories(list);
    } catch {
      // Handled when opening form if needed
    }
  }, []);

  const loadProducts = useCallback(async (signal?: AbortSignal) => {
    setLoading(true);
    setError(null);
    try {
      const res = await productApi.search(
        {
          page,
          size: 10,
          search: debouncedSearch.trim() || undefined,
          categoryId: categoryId ? Number(categoryId) : undefined,
          stockStatus: (stockStatus as StockStatus) || undefined,
          active: activeFilter === '' ? undefined : activeFilter === 'true',
        },
        { signal },
      );
      setData(res);
    } catch (err) {
      if (axios.isCancel(err)) return;
      setError(extractApiError(err, 'Failed to load products').message);
    } finally {
      if (!signal?.aborted) {
        setLoading(false);
      }
    }
  }, [page, debouncedSearch, categoryId, stockStatus, activeFilter]);

  useEffect(() => {
    loadCategories();
  }, [loadCategories]);

  useEffect(() => {
    const controller = new AbortController();
    loadProducts(controller.signal);
    return () => controller.abort();
  }, [loadProducts]);

  const openCreate = () => {
    setEditing(null);
    setForm({
      ...EMPTY_FORM,
      categoryId: categories[0] ? String(categories[0].id) : '',
    });
    setFormError(null);
    setFieldErrors({});
    setFormOpen(true);
  };

  const openEdit = (product: ProductResponse) => {
    setEditing(product);
    setForm({
      sku: product.sku,
      name: product.name,
      description: product.description ?? '',
      categoryId: String(product.categoryId),
      costPrice: String(product.costPrice),
      sellingPrice: String(product.sellingPrice),
      stockQuantity: String(product.stockQuantity),
      reorderLevel: String(product.reorderLevel),
      unit: product.unit,
      active: product.active,
    });
    setFormError(null);
    setFieldErrors({});
    setFormOpen(true);
  };

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    setFormError(null);
    setFieldErrors({});
    setSaving(true);
    try {
      if (editing) {
        await productApi.update(editing.id, {
          sku: form.sku.trim(),
          name: form.name.trim(),
          description: form.description.trim() || undefined,
          categoryId: Number(form.categoryId),
          costPrice: Number(form.costPrice),
          sellingPrice: Number(form.sellingPrice),
          reorderLevel: Number(form.reorderLevel),
          unit: form.unit.trim(),
          active: form.active,
        });
        toast.success('Product updated', `${form.name.trim()} saved.`);
      } else {
        await productApi.create({
          sku: form.sku.trim(),
          name: form.name.trim(),
          description: form.description.trim() || undefined,
          categoryId: Number(form.categoryId),
          costPrice: Number(form.costPrice),
          sellingPrice: Number(form.sellingPrice),
          stockQuantity: form.stockQuantity === '' ? 0 : Number(form.stockQuantity),
          reorderLevel: Number(form.reorderLevel),
          unit: form.unit.trim(),
        });
        toast.success('Product created', `${form.name.trim()} added to catalog.`);
      }
      setFormOpen(false);
      await loadProducts();
      window.dispatchEvent(new Event('stakflow:inventory-updated'));
    } catch (err) {
      const parsed = extractApiError(err, 'Failed to save product');
      setFormError(parsed.message);
      setFieldErrors(parsed.validationErrors);
    } finally {
      setSaving(false);
    }
  };

  const handleDeactivate = async () => {
    if (!deactivateTarget) return;
    setDeactivating(true);
    try {
      await productApi.deactivate(deactivateTarget.id);
      toast.success('Product deactivated', `${deactivateTarget.name} is now inactive.`);
      setDeactivateTarget(null);
      await loadProducts();
      window.dispatchEvent(new Event('stakflow:inventory-updated'));
    } catch (err) {
      toast.error('Failed to deactivate product', extractApiError(err).message);
    } finally {
      setDeactivating(false);
    }
  };

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <div className="search-box">
            <Search size={15} />
            <input
              type="search"
              className="input"
              placeholder="Search name or SKU..."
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

          <select
            className="select"
            aria-label="Filter by stock status"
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

          <select
            className="select"
            aria-label="Filter by active status"
            value={activeFilter}
            onChange={(e) => {
              setActiveFilter(e.target.value);
              setPage(0);
            }}
          >
            <option value="true">Active Only</option>
            <option value="false">Inactive Only</option>
            <option value="">All Status</option>
          </select>
        </div>

        {isAdmin && (
          <button type="button" className="btn btn-primary" onClick={openCreate}>
            <Plus size={16} />
            <span>Add Product</span>
          </button>
        )}
      </div>

      {error && <ErrorBanner message={error} onRetry={() => loadProducts()} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={6} cols={7} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState
            title="No products found"
            description="Adjust your filters or add a new product to the catalog."
          />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>SKU</th>
                    <th>Product</th>
                    <th>Category</th>
                    {isAdmin && <th className="text-right">Cost</th>}
                    <th className="text-right">Selling</th>
                    <th className="text-right">Stock</th>
                    <th>Status</th>
                    <th>State</th>
                    <th className="text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((p) => (
                    <tr key={p.id}>
                      <td className="mono">{p.sku}</td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{p.name}</div>
                        <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                          Reorder &le; {p.reorderLevel} {p.unit}
                        </div>
                      </td>
                      <td>{p.categoryName}</td>
                      {isAdmin && <td className="text-right">{p.costPrice !== null ? formatCurrency(p.costPrice) : '—'}</td>}
                      <td className="text-right" style={{ fontWeight: 600 }}>{formatCurrency(p.sellingPrice)}</td>
                      <td className="text-right">{p.stockQuantity} {p.unit}</td>
                      <td><StockStatusBadge status={p.stockStatus} /></td>
                      <td><ActiveBadge active={p.active} /></td>
                      <td className="text-right">
                        <div style={{ display: 'inline-flex', gap: 4 }}>
                          <button
                            type="button"
                            className="icon-btn"
                            title="View details"
                            aria-label={`View ${p.name}`}
                            onClick={() => setDetailProduct(p)}
                          >
                            <Eye size={15} />
                          </button>
                          {isAdmin && (
                            <>
                              <button
                                type="button"
                                className="icon-btn"
                                title="Edit product"
                                aria-label={`Edit ${p.name}`}
                                onClick={() => openEdit(p)}
                              >
                                <Pencil size={15} />
                              </button>
                              {p.active && (
                                <button
                                  type="button"
                                  className="icon-btn"
                                  title="Deactivate product"
                                  aria-label={`Deactivate ${p.name}`}
                                  onClick={() => setDeactivateTarget(p)}
                                  style={{ color: 'var(--danger-text)' }}
                                >
                                  <PowerOff size={15} />
                                </button>
                              )}
                            </>
                          )}
                        </div>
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
        open={formOpen}
        title={editing ? `Edit Product — ${editing.sku}` : 'Add Product'}
        onClose={() => setFormOpen(false)}
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setFormOpen(false)}>
              Cancel
            </button>
            <button type="submit" form="product-form" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving...' : editing ? 'Save Changes' : 'Create Product'}
            </button>
          </>
        }
      >
        <form id="product-form" onSubmit={handleSave} className="form-grid">
          {formError && (
            <div className="form-grid-full">
              <ErrorBanner message={formError} />
            </div>
          )}

          <div className="field">
            <label className="field-label" htmlFor="prod-sku">SKU *</label>
            <input
              id="prod-sku"
              className={`input ${fieldErrors.sku ? 'input-error' : ''}`}
              required
              value={form.sku}
              onChange={(e) => setForm({ ...form, sku: e.target.value })}
            />
            {fieldErrors.sku && <span className="field-error">{fieldErrors.sku}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="prod-name">Product Name *</label>
            <input
              id="prod-name"
              className={`input ${fieldErrors.name ? 'input-error' : ''}`}
              required
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
            {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="prod-cat">Category *</label>
            <select
              id="prod-cat"
              className={`input ${fieldErrors.categoryId ? 'input-error' : ''}`}
              required
              value={form.categoryId}
              onChange={(e) => setForm({ ...form, categoryId: e.target.value })}
            >
              <option value="" disabled>Select category</option>
              {categories.map((c) => (
                <option key={c.id} value={c.id}>{c.name}</option>
              ))}
            </select>
            {fieldErrors.categoryId && <span className="field-error">{fieldErrors.categoryId}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="prod-unit">Unit *</label>
            <input
              id="prod-unit"
              className={`input ${fieldErrors.unit ? 'input-error' : ''}`}
              required
              placeholder="pcs, box, kg"
              value={form.unit}
              onChange={(e) => setForm({ ...form, unit: e.target.value })}
            />
            {fieldErrors.unit && <span className="field-error">{fieldErrors.unit}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="prod-cost">Cost Price *</label>
            <input
              id="prod-cost"
              type="number"
              step="0.01"
              min="0"
              className={`input ${fieldErrors.costPrice ? 'input-error' : ''}`}
              required
              value={form.costPrice}
              onChange={(e) => setForm({ ...form, costPrice: e.target.value })}
            />
            {fieldErrors.costPrice && <span className="field-error">{fieldErrors.costPrice}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="prod-sell">Selling Price *</label>
            <input
              id="prod-sell"
              type="number"
              step="0.01"
              min="0"
              className={`input ${fieldErrors.sellingPrice ? 'input-error' : ''}`}
              required
              value={form.sellingPrice}
              onChange={(e) => setForm({ ...form, sellingPrice: e.target.value })}
            />
            {fieldErrors.sellingPrice && <span className="field-error">{fieldErrors.sellingPrice}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="prod-reorder">Reorder Level *</label>
            <input
              id="prod-reorder"
              type="number"
              min="0"
              className={`input ${fieldErrors.reorderLevel ? 'input-error' : ''}`}
              required
              value={form.reorderLevel}
              onChange={(e) => setForm({ ...form, reorderLevel: e.target.value })}
            />
            {fieldErrors.reorderLevel && <span className="field-error">{fieldErrors.reorderLevel}</span>}
          </div>

          {!editing ? (
            <div className="field">
              <label className="field-label" htmlFor="prod-stock">Initial Stock</label>
              <input
                id="prod-stock"
                type="number"
                min="0"
                className={`input ${fieldErrors.stockQuantity ? 'input-error' : ''}`}
                value={form.stockQuantity}
                onChange={(e) => setForm({ ...form, stockQuantity: e.target.value })}
              />
              {fieldErrors.stockQuantity && <span className="field-error">{fieldErrors.stockQuantity}</span>}
            </div>
          ) : (
            <div className="field">
              <label className="field-label" htmlFor="prod-active">Catalog Status</label>
              <select
                id="prod-active"
                className="input"
                value={form.active ? 'true' : 'false'}
                onChange={(e) => setForm({ ...form, active: e.target.value === 'true' })}
              >
                <option value="true">Active</option>
                <option value="false">Inactive</option>
              </select>
            </div>
          )}

          <div className="field form-grid-full">
            <label className="field-label" htmlFor="prod-desc">Description</label>
            <textarea
              id="prod-desc"
              rows={3}
              className={`textarea ${fieldErrors.description ? 'input-error' : ''}`}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
            />
            {fieldErrors.description && <span className="field-error">{fieldErrors.description}</span>}
          </div>
        </form>
      </Modal>

      <Modal
        open={detailProduct !== null}
        title={detailProduct ? `Product Details — ${detailProduct.name}` : 'Product Details'}
        onClose={() => setDetailProduct(null)}
      >
        {detailProduct && (
          <div className="detail-grid">
            <div>
              <div className="detail-label">SKU</div>
              <div className="detail-value mono">{detailProduct.sku}</div>
            </div>
            <div>
              <div className="detail-label">Category</div>
              <div className="detail-value">{detailProduct.categoryName}</div>
            </div>
            {isAdmin && (
              <div>
                <div className="detail-label">Cost Price</div>
                <div className="detail-value">
                  {detailProduct.costPrice !== null ? formatCurrency(detailProduct.costPrice) : '—'}
                </div>
              </div>
            )}
            <div>
              <div className="detail-label">Selling Price</div>
              <div className="detail-value">{formatCurrency(detailProduct.sellingPrice)}</div>
            </div>
            <div>
              <div className="detail-label">Stock Quantity</div>
              <div className="detail-value">{detailProduct.stockQuantity} {detailProduct.unit}</div>
            </div>
            <div>
              <div className="detail-label">Reorder Level</div>
              <div className="detail-value">{detailProduct.reorderLevel} {detailProduct.unit}</div>
            </div>
            <div>
              <div className="detail-label">Stock Status</div>
              <div className="detail-value"><StockStatusBadge status={detailProduct.stockStatus} /></div>
            </div>
            <div>
              <div className="detail-label">State</div>
              <div className="detail-value"><ActiveBadge active={detailProduct.active} /></div>
            </div>
            <div>
              <div className="detail-label">Created At</div>
              <div className="detail-value">{formatDateTime(detailProduct.createdAt)}</div>
            </div>
            <div>
              <div className="detail-label">Updated At</div>
              <div className="detail-value">{formatDateTime(detailProduct.updatedAt)}</div>
            </div>
            <div style={{ gridColumn: '1 / -1' }}>
              <div className="detail-label">Description</div>
              <div className="detail-value">{detailProduct.description || '—'}</div>
            </div>
          </div>
        )}
      </Modal>

      <ConfirmDialog
        open={deactivateTarget !== null}
        title="Deactivate Product"
        message={
          deactivateTarget
            ? `Are you sure you want to deactivate "${deactivateTarget.name}" (${deactivateTarget.sku})? Inactive products cannot be purchased or sold.`
            : ''
        }
        confirmLabel="Deactivate"
        busy={deactivating}
        onConfirm={handleDeactivate}
        onCancel={() => setDeactivateTarget(null)}
      />
    </>
  );
}
