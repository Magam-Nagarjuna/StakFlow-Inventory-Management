import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { Pencil, Plus, Search, Trash2 } from 'lucide-react';
import { extractApiError } from '../api/client';
import { categoryApi } from '../api/services';
import { ConfirmDialog, EmptyState, ErrorBanner, Modal, TableSkeleton } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import type { CategoryResponse } from '../types/api';

export function CategoriesPage() {
  const { isAdmin } = useAuth();
  const toast = useToast();

  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<CategoryResponse | null>(null);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);

  const [deleteTarget, setDeleteTarget] = useState<CategoryResponse | null>(null);
  const [deleting, setDeleting] = useState(false);

  const loadCategories = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setCategories(await categoryApi.getAll());
    } catch (err) {
      setError(extractApiError(err, 'Failed to load categories').message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadCategories();
  }, [loadCategories]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return categories;
    return categories.filter(
      (c) =>
        c.name.toLowerCase().includes(q) ||
        (c.description && c.description.toLowerCase().includes(q)),
    );
  }, [categories, search]);

  const openCreate = () => {
    setEditing(null);
    setName('');
    setDescription('');
    setFormError(null);
    setFieldErrors({});
    setFormOpen(true);
  };

  const openEdit = (category: CategoryResponse) => {
    setEditing(category);
    setName(category.name);
    setDescription(category.description ?? '');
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
        name: name.trim(),
        description: description.trim() || undefined,
      };
      if (editing) {
        await categoryApi.update(editing.id, payload);
        toast.success('Category updated', `${payload.name} saved.`);
      } else {
        await categoryApi.create(payload);
        toast.success('Category created', `${payload.name} added.`);
      }
      setFormOpen(false);
      await loadCategories();
    } catch (err) {
      const parsed = extractApiError(err, 'Failed to save category');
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
      await categoryApi.delete(deleteTarget.id);
      toast.success('Category deleted', `${deleteTarget.name} removed.`);
      setDeleteTarget(null);
      await loadCategories();
    } catch (err) {
      toast.error('Cannot delete category', extractApiError(err).message);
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
            placeholder="Filter categories..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>

        {isAdmin && (
          <button type="button" className="btn btn-primary" onClick={openCreate}>
            <Plus size={16} />
            <span>Add Category</span>
          </button>
        )}
      </div>

      {error && <ErrorBanner message={error} onRetry={loadCategories} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={5} cols={3} />
        ) : filtered.length === 0 ? (
          <EmptyState title="No categories found" description="Create a product category to organize your inventory." />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Description</th>
                  {isAdmin && <th className="text-right">Actions</th>}
                </tr>
              </thead>
              <tbody>
                {filtered.map((c) => (
                  <tr key={c.id}>
                    <td style={{ fontWeight: 600 }}>{c.name}</td>
                    <td style={{ color: 'var(--text-secondary)' }}>{c.description || '—'}</td>
                    {isAdmin && (
                      <td className="text-right">
                        <div style={{ display: 'inline-flex', gap: 4 }}>
                          <button
                            type="button"
                            className="icon-btn"
                            title="Edit category"
                            onClick={() => openEdit(c)}
                          >
                            <Pencil size={15} />
                          </button>
                          <button
                            type="button"
                            className="icon-btn"
                            title="Delete category"
                            onClick={() => setDeleteTarget(c)}
                            style={{ color: 'var(--danger-text)' }}
                          >
                            <Trash2 size={15} />
                          </button>
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <Modal
        open={formOpen}
        title={editing ? 'Edit Category' : 'Add Category'}
        onClose={() => setFormOpen(false)}
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setFormOpen(false)}>Cancel</button>
            <button type="submit" form="category-form" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving...' : editing ? 'Save Changes' : 'Create Category'}
            </button>
          </>
        }
      >
        <form id="category-form" onSubmit={handleSave} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          {formError && <ErrorBanner message={formError} />}
          <div className="field">
            <label className="field-label" htmlFor="cat-name">Category Name *</label>
            <input
              id="cat-name"
              className={`input ${fieldErrors.name ? 'input-error' : ''}`}
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
          </div>
          <div className="field">
            <label className="field-label" htmlFor="cat-desc">Description</label>
            <textarea
              id="cat-desc"
              rows={3}
              className={`textarea ${fieldErrors.description ? 'input-error' : ''}`}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
            {fieldErrors.description && <span className="field-error">{fieldErrors.description}</span>}
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={deleteTarget !== null}
        title="Delete Category"
        message={
          deleteTarget
            ? `Delete category "${deleteTarget.name}"? Categories assigned to existing products cannot be deleted.`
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
