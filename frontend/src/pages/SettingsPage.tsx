import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { KeyRound, Moon, Sun } from 'lucide-react';
import { extractApiError } from '../api/client';
import { authApi } from '../api/services';
import { ActiveBadge, ErrorBanner, RoleBadge } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { useToast } from '../context/ToastContext';
import { formatDateTime } from '../utils/format';

export function SettingsPage() {
  const { user, logout } = useAuth();
  const { theme, setTheme } = useTheme();
  const toast = useToast();
  const navigate = useNavigate();

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);

  const handleChangePassword = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setFieldErrors({});

    if (newPassword !== confirmPassword) {
      setError('New password and confirmation do not match.');
      return;
    }

    setSaving(true);
    try {
      await authApi.changePassword({ currentPassword, newPassword });
      toast.success('Password updated', 'Please sign in again with your new password.');
      await logout();
      navigate('/login', { replace: true });
    } catch (err) {
      const parsed = extractApiError(err, 'Failed to update password');
      setError(parsed.message);
      setFieldErrors(parsed.validationErrors);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="two-col-grid">
      <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Profile</h2>
          </div>
          <div className="card-body">
            {user && (
              <div className="detail-grid">
                <div>
                  <div className="detail-label">Name</div>
                  <div className="detail-value">{user.name}</div>
                </div>
                <div>
                  <div className="detail-label">Email</div>
                  <div className="detail-value">{user.email}</div>
                </div>
                <div>
                  <div className="detail-label">Role</div>
                  <div className="detail-value"><RoleBadge role={user.role} /></div>
                </div>
                <div>
                  <div className="detail-label">Account Status</div>
                  <div className="detail-value"><ActiveBadge active={user.active} /></div>
                </div>
                <div style={{ gridColumn: '1 / -1' }}>
                  <div className="detail-label">Member Since</div>
                  <div className="detail-value">{formatDateTime(user.createdAt)}</div>
                </div>
              </div>
            )}
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Appearance</h2>
          </div>
          <div className="card-body" style={{ display: 'flex', gap: 10 }}>
            <button
              type="button"
              className={`btn ${theme === 'light' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => setTheme('light')}
            >
              <Sun size={16} />
              <span>Light Mode</span>
            </button>
            <button
              type="button"
              className={`btn ${theme === 'dark' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => setTheme('dark')}
            >
              <Moon size={16} />
              <span>Dark Mode</span>
            </button>
          </div>
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div>
            <h2 className="card-title">Change Password</h2>
            <p className="card-subtitle">Updating your password revokes all active sessions.</p>
          </div>
          <KeyRound size={18} style={{ color: 'var(--text-muted)' }} />
        </div>
        <div className="card-body">
          <form onSubmit={handleChangePassword} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            {error && <ErrorBanner message={error} />}

            <div className="field">
              <label className="field-label" htmlFor="pw-current">Current Password *</label>
              <input
                id="pw-current"
                type="password"
                required
                className={`input ${fieldErrors.currentPassword ? 'input-error' : ''}`}
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
              />
              {fieldErrors.currentPassword && <span className="field-error">{fieldErrors.currentPassword}</span>}
            </div>

            <div className="field">
              <label className="field-label" htmlFor="pw-new">New Password (min 8 chars) *</label>
              <input
                id="pw-new"
                type="password"
                minLength={8}
                required
                className={`input ${fieldErrors.newPassword ? 'input-error' : ''}`}
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
              />
              {fieldErrors.newPassword && <span className="field-error">{fieldErrors.newPassword}</span>}
            </div>

            <div className="field">
              <label className="field-label" htmlFor="pw-confirm">Confirm New Password *</label>
              <input
                id="pw-confirm"
                type="password"
                minLength={8}
                required
                className="input"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
              />
            </div>

            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Updating...' : 'Update Password'}
            </button>
          </form>
        </div>
      </div>
    </div>
  );
}
