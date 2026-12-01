import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { UserCheck, UserPlus, UserX } from 'lucide-react';
import { extractApiError } from '../api/client';
import { userApi } from '../api/services';
import {
  ActiveBadge,
  ConfirmDialog,
  EmptyState,
  ErrorBanner,
  Modal,
  Pagination,
  RoleBadge,
  TableSkeleton,
} from '../components/ui';
import { useToast } from '../context/ToastContext';
import type { PagedResponse, UserResponse } from '../types/api';
import { formatDateTime } from '../utils/format';

export function UsersPage() {
  const toast = useToast();

  const [data, setData] = useState<PagedResponse<UserResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [page, setPage] = useState(0);

  const [createOpen, setCreateOpen] = useState(false);
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [creating, setCreating] = useState(false);

  const [deactivateTarget, setDeactivateTarget] = useState<UserResponse | null>(null);
  const [updatingStatus, setUpdatingStatus] = useState(false);

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await userApi.list({ page, size: 15, sort: 'id,asc' }));
    } catch (err) {
      setError(extractApiError(err, 'Failed to load users').message);
    } finally {
      setLoading(false);
    }
  }, [page]);

  useEffect(() => {
    loadUsers();
  }, [loadUsers]);

  const openCreate = () => {
    setName('');
    setEmail('');
    setPassword('');
    setFormError(null);
    setFieldErrors({});
    setCreateOpen(true);
  };

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    setFormError(null);
    setFieldErrors({});
    setCreating(true);
    try {
      const created = await userApi.createStaff({
        name: name.trim(),
        email: email.trim(),
        password,
        role: 'STAFF',
      });
      toast.success('Staff account created', `${created.email} added as STAFF.`);
      setCreateOpen(false);
      await loadUsers();
    } catch (err) {
      const parsed = extractApiError(err, 'Failed to create staff user');
      setFormError(parsed.message);
      setFieldErrors(parsed.validationErrors);
    } finally {
      setCreating(false);
    }
  };

  const handleActivate = async (user: UserResponse) => {
    setUpdatingStatus(true);
    try {
      await userApi.activate(user.id);
      toast.success('User activated', `${user.email} can now sign in.`);
      await loadUsers();
    } catch (err) {
      toast.error('Failed to activate user', extractApiError(err).message);
    } finally {
      setUpdatingStatus(false);
    }
  };

  const handleDeactivate = async () => {
    if (!deactivateTarget) return;
    setUpdatingStatus(true);
    try {
      await userApi.deactivate(deactivateTarget.id);
      toast.success('User deactivated', `${deactivateTarget.email} tokens revoked and login blocked.`);
      setDeactivateTarget(null);
      await loadUsers();
    } catch (err) {
      toast.error('Failed to deactivate user', extractApiError(err).message);
      setDeactivateTarget(null);
    } finally {
      setUpdatingStatus(false);
    }
  };

  return (
    <>
      <div className="page-toolbar">
        <div style={{ color: 'var(--text-muted)', fontSize: 13 }}>
          Administrator-only staff provisioning and account lifecycle management.
        </div>
        <button type="button" className="btn btn-primary" onClick={openCreate}>
          <UserPlus size={16} />
          <span>Create Staff User</span>
        </button>
      </div>

      {error && <ErrorBanner message={error} onRetry={loadUsers} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={5} cols={6} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No users found" />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Name</th>
                    <th>Email</th>
                    <th>Role</th>
                    <th>Status</th>
                    <th>Created</th>
                    <th className="text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((u) => (
                    <tr key={u.id}>
                      <td className="mono">{u.id}</td>
                      <td style={{ fontWeight: 600 }}>{u.name}</td>
                      <td>{u.email}</td>
                      <td><RoleBadge role={u.role} /></td>
                      <td><ActiveBadge active={u.active} /></td>
                      <td>{formatDateTime(u.createdAt)}</td>
                      <td className="text-right">
                        {u.role !== 'ADMIN' ? (
                          u.active ? (
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              disabled={updatingStatus}
                              onClick={() => setDeactivateTarget(u)}
                              style={{ color: 'var(--danger-text)' }}
                            >
                              <UserX size={14} />
                              <span>Deactivate</span>
                            </button>
                          ) : (
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              disabled={updatingStatus}
                              onClick={() => handleActivate(u)}
                              style={{ color: 'var(--success-text)' }}
                            >
                              <UserCheck size={14} />
                              <span>Activate</span>
                            </button>
                          )
                        ) : (
                          <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>Protected</span>
                        )}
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
        title="Create Staff User"
        onClose={() => setCreateOpen(false)}
        footer={
          <>
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)}>Cancel</button>
            <button type="submit" form="staff-form" className="btn btn-primary" disabled={creating}>
              {creating ? 'Creating...' : 'Create Staff Account'}
            </button>
          </>
        }
      >
        <form id="staff-form" onSubmit={handleCreate} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          {formError && <ErrorBanner message={formError} />}
          <div className="field">
            <label className="field-label" htmlFor="staff-name">Full Name *</label>
            <input
              id="staff-name"
              className={`input ${fieldErrors.name ? 'input-error' : ''}`}
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
          </div>
          <div className="field">
            <label className="field-label" htmlFor="staff-email">Email *</label>
            <input
              id="staff-email"
              type="email"
              className={`input ${fieldErrors.email ? 'input-error' : ''}`}
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
            {fieldErrors.email && <span className="field-error">{fieldErrors.email}</span>}
          </div>
          <div className="field">
            <label className="field-label" htmlFor="staff-password">Temporary Password (min 8 chars) *</label>
            <input
              id="staff-password"
              type="password"
              minLength={8}
              className={`input ${fieldErrors.password ? 'input-error' : ''}`}
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
            {fieldErrors.password && <span className="field-error">{fieldErrors.password}</span>}
          </div>
          <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
            Role is strictly assigned as <strong>STAFF</strong>.
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={deactivateTarget !== null}
        title="Deactivate Staff Account"
        message={
          deactivateTarget
            ? `Deactivate ${deactivateTarget.name} (${deactivateTarget.email})? All active sessions and refresh tokens will be revoked immediately.`
            : ''
        }
        confirmLabel="Deactivate"
        busy={updatingStatus}
        onConfirm={handleDeactivate}
        onCancel={() => setDeactivateTarget(null)}
      />
    </>
  );
}
