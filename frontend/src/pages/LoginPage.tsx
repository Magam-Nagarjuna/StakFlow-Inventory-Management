import { useState, type FormEvent } from 'react';
import { Navigate, useNavigate } from 'react-router-dom';
import { Boxes, Lock, Mail, Moon, Sun } from 'lucide-react';
import { extractApiError } from '../api/client';
import { ErrorBanner } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { useToast } from '../context/ToastContext';

export function LoginPage() {
  const { isAuthenticated, isLoading, login } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const toast = useToast();
  const navigate = useNavigate();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  if (!isLoading && isAuthenticated) {
    return <Navigate to="/" replace />;
  }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    setFieldErrors({});
    setSubmitting(true);
    try {
      const user = await login({ email: email.trim(), password });
      toast.success('Signed in', `Welcome back, ${user.name}`);
      navigate('/', { replace: true });
    } catch (err) {
      const parsed = extractApiError(err, 'Unable to sign in');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.validationErrors);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="card auth-card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 24 }}>
          <div className="brand-mark">
            <span className="brand-icon">
              <Boxes size={18} />
            </span>
            <div>
              <div className="brand-name" style={{ fontSize: 18 }}>StakFlow</div>
              <div className="brand-tagline">Smart Inventory &amp; Stock Management</div>
            </div>
          </div>
          <button
            type="button"
            className="icon-btn"
            aria-label="Toggle theme"
            onClick={toggleTheme}
          >
            {theme === 'light' ? <Moon size={18} /> : <Sun size={18} />}
          </button>
        </div>

        <h2 style={{ margin: '0 0 4px', fontSize: 20 }}>Sign in to your account</h2>
        <p style={{ margin: '0 0 20px', color: 'var(--text-muted)', fontSize: 13 }}>
          Enter your organization credentials to continue.
        </p>

        {errorMsg && (
          <div style={{ marginBottom: 16 }}>
            <ErrorBanner message={errorMsg} />
          </div>
        )}

        <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div className="field">
            <label className="field-label" htmlFor="login-email">Email</label>
            <div className="search-box">
              <Mail size={15} />
              <input
                id="login-email"
                type="email"
                autoComplete="email"
                required
                className={`input ${fieldErrors.email ? 'input-error' : ''}`}
                placeholder="name@company.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </div>
            {fieldErrors.email && <span className="field-error">{fieldErrors.email}</span>}
          </div>

          <div className="field">
            <label className="field-label" htmlFor="login-password">Password</label>
            <div className="search-box">
              <Lock size={15} />
              <input
                id="login-password"
                type="password"
                autoComplete="current-password"
                required
                className={`input ${fieldErrors.password ? 'input-error' : ''}`}
                placeholder="Enter password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </div>
            {fieldErrors.password && <span className="field-error">{fieldErrors.password}</span>}
          </div>

          <button type="submit" className="btn btn-primary" disabled={submitting} style={{ marginTop: 6 }}>
            {submitting ? 'Signing in...' : 'Sign in'}
          </button>
        </form>
      </div>
    </div>
  );
}
