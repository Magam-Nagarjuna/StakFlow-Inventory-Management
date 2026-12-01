import { useCallback, useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { Eye, Pencil, Plus, Search, Trash2 } from 'lucide-react';
import { extractApiError } from '../api/client';
import { supplierApi } from '../api/services';
import { ConfirmDialog, EmptyState, ErrorBanner, Modal, Pagination, TableSkeleton } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import type { PagedResponse, PurchaseResponse, SupplierResponse } from '../types/api';
import { formatCurrency, formatDateTime } from '../utils/format';
import { useDebouncedValue } from '../utils/hooks';

interface SupplierFormState {
  name: string;
  contactPerson: string;
  email: string;
  phone: string;
  address: string;
}

const EMPTY_SUPPLIER: SupplierFormState = {
  name: '',
  contactPerson: '',
  email: '',
  phone: '',
  address: '',
};

export function SuppliersPage() {
  const { isAdmin } = useAuth();
  const toast = useToast();

  const [data, setData] = useState<PagedResponse<SupplierResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const debouncedSearch = useDebouncedValue(search, 300);
  const [page, setPage] = useState(0);

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<SupplierResponse | null>(null);
  const [form, setForm] = useState<SupplierFormState>(EMPTY_SUPPLIER);
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);

  const [deleteTarget, setDeleteTarget] = useState<SupplierResponse | null>(null);
  const [deleting, setDeleting] = useState(false);

  const [detailSupplier, setDetailSupplier] = useState<SupplierResponse | null>(null);
  const [history, setHistory] = useState<PagedResponse<PurchaseResponse> | null>(null);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [historyPage, setHistoryPage] = useState(0);

  const loadSuppliers = useCallback(async (signal?: AbortSignal) => {
    setLoading(true);
    setError(null);
    try {
      setData(
        await supplierApi.search(
          { page, size: 10, search: debouncedSearch.trim() || undefined },
          { signal },
        ),
      );
    } catch (err) {
      if (axios.isCancel(err)) return;
      setError(extractApiError(err, 'Failed to load suppliers').message);
    } finally {
      if (!signal?.aborted) {
        setLoading(false);
      }
    }
  }, [page, debouncedSearch]);

  useEffect(() => {
    const controller = new AbortController();
    loadSuppliers(controller.signal);
    return () => controller.abort();
  }, [loadSuppliers]);

  useEffect(() => {
    if (!detailSupplier) return;
    let active = true;
    (async () => {
      setHistoryLoading(true);
      try {
        const res = await supplierApi.getPurchaseHistory(detailSupplier.id, { page: historyPage, size: 5 });
        if (active) setHistory(res);
      } catch {
        if (active) setHistory(null);
      } finally {
        if (active) setHistoryLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [detailSupplier, historyPage]);

  const openCreate = () => {
    setEditing(null);
    setForm(EMPTY_SUPPLIER);
    setFormError(null);
    setFieldErrors({});
    setFormOpen(true);
  };

  const openEdit = (supplier: SupplierResponse) => {
    setEditing(supplier);
    setForm({
      name: supplier.name,
      contactPerson: supplier.contactPerson ?? '',
      email: supplier.email ?? '',
      phone: supplier.phone ?? '',
      address: supplier.address ?? '',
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
      const payload = {
        name: form.name.trim(),
        contactPerson: form.contactPerson.trim() || undefined,
        email: form.email.trim() || undefined,
        phone: form.phone.trim() || undefined,
        address: form.address.trim() || undefined,
      };
      if (editing) {
        await supplierApi.update(editing.id, payload);
        toast.success('Supplier updated', `${payload.name} saved.`);
      } else {
        await supplierApi.create(payload);
        toast.success('Supplier created', `${payload.name} added.`);
      }
      setFormOpen(false);
      await loadSuppliers();
    } catch (err) {
      const parsed = extractApiError(err, 'Failed to save supplier');
      setFormError(parsed.message);
      setFieldErrors(parsed.validationErrors);
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await supplierApi.delete(deleteTarget.id);
      toast.success('Supplier deleted', `${deleteTarget.name} removed.`);
      setDeleteTarget(null);
      await loadSuppliers();
    } catch (err) {
      toast.error('Cannot delete supplier', extractApiError(err).message);
      setDeleteTarget(null);
    } finally {
      setDeleting(false);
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
            placeholder="Search suppliers..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(0);
            }}
          />
        </div>

        {isAdmin && (
          <button type="button" className="btn btn-primary" onClick={openCreate}>
            <Plus size={16} />
            <span>Add Supplier</span>
          </button>
        )}
      </div>

      {error && <ErrorBanner message={error} onRetry={() => loadSuppliers()} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={5} cols={5} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No suppliers found" description="Add a supplier to start recording purchases." />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Supplier</th>
                    <th>Contact Person</th>
                    <th>Email</th>
                    <th>Phone</th>
                    <th className="text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((s) => (
                    <tr key={s.id}>
                      <td style={{ fontWeight: 600 }}>{s.name}</td>
                      <td>{s.contactPerson || '—'}</td>
                      <td>{s.email || '—'}</td>
                      <td>{s.phone || '—'}</td>
                      <td className="text-right">
                        <div style={{ display: 'inline-flex', gap: 4 }}>
                          <button
                            type="button"
                            className="icon-btn"
                            title="View supplier & purchase history"
                            onClick={() => {
                              setHistoryPage(0);
                              setDetailSupplier(s);
                            }}
                          >
                            <Eye size={15} />
                          </button>
                          {isAdmin && (
                            <>
                              <button
                                type="button"
                                className="icon-btn"
                                title="Edit supplier"
                                onClick={() => openEdit(s)}
                              >
                                <Pencil size={15} />
                              </button>
                              <button
                                type="button"
                                className="icon-btn"
                                title="Delete supplier"
                                onClick={() => setDeleteTarget(s)}
                                style={{ color: 'var(--danger-text)' }}
                              >
                                <Trash2 size={15} />
                              </button>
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
        title={editing ? 'Edit Supplier' : 'Add Supplier'}
        onClose={() => setFormOpen(false)}
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setFormOpen(false)}>Cancel</button>
            <button type="submit" form="supplier-form" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving...' : editing ? 'Save Changes' : 'Create Supplier'}
            </button>
          </>
        }
      >
        <form id="supplier-form" onSubmit={handleSave} className="form-grid">
          {formError && (
            <div className="form-grid-full">
              <ErrorBanner message={formError} />
            </div>
          )}
          <div className="field form-grid-full">
            <label className="field-label" htmlFor="sup-name">Supplier Name *</label>
            <input
              id="sup-name"
              className={`input ${fieldErrors.name ? 'input-error' : ''}`}
              required
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
            {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
          </div>
          <div className="field">
            <label className="field-label" htmlFor="sup-contact">Contact Person</label>
            <input
              id="sup-contact"
              className="input"
              value={form.contactPerson}
              onChange={(e) => setForm({ ...form, contactPerson: e.target.value })}
            />
          </div>
          <div className="field">
            <label className="field-label" htmlFor="sup-email">Email</label>
            <input
              id="sup-email"
              type="email"
              className={`input ${fieldErrors.email ? 'input-error' : ''}`}
              value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })}
            />
            {fieldErrors.email && <span className="field-error">{fieldErrors.email}</span>}
          </div>
          <div className="field">
            <label className="field-label" htmlFor="sup-phone">Phone</label>
            <input
              id="sup-phone"
              className="input"
              value={form.phone}
              onChange={(e) => setForm({ ...form, phone: e.target.value })}
            />
          </div>
          <div className="field form-grid-full">
            <label className="field-label" htmlFor="sup-address">Address</label>
            <textarea
              id="sup-address"
              rows={2}
              className="textarea"
              value={form.address}
              onChange={(e) => setForm({ ...form, address: e.target.value })}
            />
          </div>
        </form>
      </Modal>

      <Modal
        open={detailSupplier !== null}
        title={detailSupplier ? `Supplier — ${detailSupplier.name}` : 'Supplier Details'}
        onClose={() => setDetailSupplier(null)}
        large
      >
        {detailSupplier && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 20 }}>
            <div className="detail-grid">
              <div>
                <div className="detail-label">Contact Person</div>
                <div className="detail-value">{detailSupplier.contactPerson || '—'}</div>
              </div>
              <div>
                <div className="detail-label">Email</div>
                <div className="detail-value">{detailSupplier.email || '—'}</div>
              </div>
              <div>
                <div className="detail-label">Phone</div>
                <div className="detail-value">{detailSupplier.phone || '—'}</div>
              </div>
              <div>
                <div className="detail-label">Address</div>
                <div className="detail-value">{detailSupplier.address || '—'}</div>
              </div>
            </div>

            <div>
              <h4 style={{ margin: '0 0 10px', fontSize: 14 }}>Purchase History</h4>
              {historyLoading ? (
                <TableSkeleton rows={3} cols={3} />
              ) : !history || history.content.length === 0 ? (
                <EmptyState title="No purchases from this supplier" />
              ) : (
                <div className="card">
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th>Reference</th>
                          <th>Purchase Date</th>
                          <th className="text-right">Total Amount</th>
                        </tr>
                      </thead>
                      <tbody>
                        {history.content.map((p) => (
                          <tr key={p.id}>
                            <td className="mono">{p.referenceNumber}</td>
                            <td>{formatDateTime(p.purchaseDate)}</td>
                            <td className="text-right" style={{ fontWeight: 600 }}>
                              {formatCurrency(p.totalAmount)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  <Pagination
                    page={history.page}
                    totalPages={history.totalPages}
                    totalElements={history.totalElements}
                    onPageChange={setHistoryPage}
                  />
                </div>
              )}
            </div>
          </div>
        )}
      </Modal>

      <ConfirmDialog
        open={deleteTarget !== null}
        title="Delete Supplier"
        message={
          deleteTarget
            ? `Delete supplier "${deleteTarget.name}"? Suppliers with existing purchase records cannot be deleted.`
            : ''
        }
        confirmLabel="Delete"
        busy={deleting}
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </>
  );
}
