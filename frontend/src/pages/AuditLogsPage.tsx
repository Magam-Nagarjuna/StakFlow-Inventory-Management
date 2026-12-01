import { useCallback, useEffect, useState } from 'react';
import { extractApiError } from '../api/client';
import { auditLogApi } from '../api/services';
import { EmptyState, ErrorBanner, Pagination, TableSkeleton } from '../components/ui';
import type { AuditAction, AuditLogResponse, PagedResponse } from '../types/api';
import { formatDateTime } from '../utils/format';

const AUDIT_ACTIONS: AuditAction[] = [
  'CATEGORY_CREATED',
  'CATEGORY_UPDATED',
  'CATEGORY_DELETED',
  'PRODUCT_CREATED',
  'PRODUCT_UPDATED',
  'PRODUCT_DEACTIVATED',
  'SUPPLIER_CREATED',
  'SUPPLIER_UPDATED',
  'SUPPLIER_DELETED',
  'PURCHASE_CREATED',
  'SALE_CREATED',
  'STOCK_ADJUSTED',
  'ADMIN_BOOTSTRAPPED',
  'USER_LOGIN',
  'USER_LOGIN_FAILED',
  'USER_LOGOUT',
  'PASSWORD_CHANGED',
  'USER_CREATED',
  'USER_ACTIVATED',
  'USER_DEACTIVATED',
];

export function AuditLogsPage() {
  const [data, setData] = useState<PagedResponse<AuditLogResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [entityType, setEntityType] = useState('');
  const [action, setAction] = useState('');
  const [entityId, setEntityId] = useState('');
  const [page, setPage] = useState(0);

  const loadLogs = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const parsedId = entityId.trim() ? Number(entityId.trim()) : undefined;
      setData(
        await auditLogApi.search({
          page,
          size: 20,
          sort: 'createdAt,desc',
          entityType: entityType.trim() || undefined,
          action: (action as AuditAction) || undefined,
          entityId: parsedId && !Number.isNaN(parsedId) ? parsedId : undefined,
        }),
      );
    } catch (err) {
      setError(extractApiError(err, 'Failed to load audit logs').message);
    } finally {
      setLoading(false);
    }
  }, [page, entityType, action, entityId]);

  useEffect(() => {
    loadLogs();
  }, [loadLogs]);

  return (
    <>
      <div className="page-toolbar">
        <div className="filter-row">
          <select
            className="select"
            aria-label="Filter by entity type"
            value={entityType}
            onChange={(e) => {
              setEntityType(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All Entity Types</option>
            <option value="USER">USER</option>
            <option value="CATEGORY">CATEGORY</option>
            <option value="PRODUCT">PRODUCT</option>
            <option value="SUPPLIER">SUPPLIER</option>
            <option value="PURCHASE">PURCHASE</option>
            <option value="SALE">SALE</option>
          </select>

          <select
            className="select"
            aria-label="Filter by audit action"
            value={action}
            onChange={(e) => {
              setAction(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All Actions</option>
            {AUDIT_ACTIONS.map((a) => (
              <option key={a} value={a}>{a}</option>
            ))}
          </select>

          <input
            type="number"
            min="1"
            className="input input-inline"
            style={{ width: 140 }}
            placeholder="Entity ID..."
            value={entityId}
            onChange={(e) => {
              setEntityId(e.target.value);
              setPage(0);
            }}
          />
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={loadLogs} />}

      <div className="card">
        {loading ? (
          <TableSkeleton rows={6} cols={5} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState title="No audit logs found" />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Timestamp</th>
                    <th>Actor</th>
                    <th>Action</th>
                    <th>Entity</th>
                    <th>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((log) => (
                    <tr key={log.id}>
                      <td>{formatDateTime(log.createdAt)}</td>
                      <td>{log.userEmail || 'System'}</td>
                      <td><span className="badge badge-indigo">{log.action}</span></td>
                      <td className="mono">
                        {log.entityType}
                        {log.entityId !== null ? ` #${log.entityId}` : ''}
                      </td>
                      <td style={{ color: 'var(--text-secondary)' }}>{log.details || '—'}</td>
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
