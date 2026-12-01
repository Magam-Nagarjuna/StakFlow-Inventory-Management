import { useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  ArrowLeftRight,
  BarChart3,
  Bell,
  Boxes,
  ChevronDown,
  FileText,
  FolderTree,
  LayoutDashboard,
  LogOut,
  Menu,
  Moon,
  Package,
  PanelLeftClose,
  PanelLeftOpen,
  Settings,
  ShoppingBag,
  ShoppingCart,
  Sun,
  Truck,
  Users,
} from 'lucide-react';
import { alertApi } from '../api/services';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { RoleBadge } from './ui';

interface NavItem {
  to: string;
  label: string;
  icon: typeof LayoutDashboard;
  adminOnly?: boolean;
  section?: 'core' | 'operations' | 'admin';
}

const NAV_ITEMS: NavItem[] = [
  { to: '/', label: 'Overview', icon: LayoutDashboard, section: 'core' },
  { to: '/products', label: 'Products', icon: Package, section: 'core' },
  { to: '/categories', label: 'Categories', icon: FolderTree, section: 'core' },
  { to: '/suppliers', label: 'Suppliers', icon: Truck, section: 'core' },
  { to: '/purchases', label: 'Purchases', icon: ShoppingCart, section: 'operations' },
  { to: '/sales', label: 'Sales', icon: ShoppingBag, section: 'operations' },
  { to: '/inventory', label: 'Inventory', icon: Boxes, section: 'operations' },
  { to: '/stock-movements', label: 'Stock Movements', icon: ArrowLeftRight, section: 'operations' },
  { to: '/reports', label: 'Reports', icon: BarChart3, section: 'operations' },
  { to: '/users', label: 'User Management', icon: Users, adminOnly: true, section: 'admin' },
  { to: '/audit-logs', label: 'Audit Logs', icon: FileText, adminOnly: true, section: 'admin' },
  { to: '/settings', label: 'Settings', icon: Settings, section: 'admin' },
];

const ROUTE_TITLES: Record<string, string> = {
  '/': 'Overview',
  '/products': 'Products',
  '/categories': 'Categories',
  '/suppliers': 'Suppliers',
  '/purchases': 'Purchases',
  '/sales': 'Sales',
  '/inventory': 'Inventory',
  '/stock-movements': 'Stock Movements',
  '/reports': 'Reports',
  '/users': 'User Management',
  '/audit-logs': 'Audit Logs',
  '/settings': 'Settings',
};

export function AppLayout() {
  const { user, isAdmin, logout } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const location = useLocation();
  const navigate = useNavigate();

  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [lowStockCount, setLowStockCount] = useState<number>(0);
  const [outOfStockCount, setOutOfStockCount] = useState<number>(0);

  useEffect(() => {
    setMobileOpen(false);
    setMenuOpen(false);
  }, [location.pathname]);

  useEffect(() => {
    let active = true;
    const loadAlerts = async () => {
      try {
        const res = await alertApi.getAlerts({ page: 0, size: 1 });
        if (active) {
          setLowStockCount(res.lowStockCount);
          setOutOfStockCount(res.outOfStockCount);
        }
      } catch {
        // Non-blocking topbar alert indicator
      }
    };
    loadAlerts();
    const handler = () => loadAlerts();
    window.addEventListener('stakflow:inventory-updated', handler);
    return () => {
      active = false;
      window.removeEventListener('stakflow:inventory-updated', handler);
    };
  }, [location.pathname]);

  const pageTitle = ROUTE_TITLES[location.pathname] ?? 'StakFlow';
  const alertTotal = lowStockCount + outOfStockCount;

  const visibleItems = NAV_ITEMS.filter((item) => !item.adminOnly || isAdmin);
  const coreItems = visibleItems.filter((i) => i.section === 'core');
  const opItems = visibleItems.filter((i) => i.section === 'operations');
  const adminItems = visibleItems.filter((i) => i.section === 'admin');

  const handleLogout = async () => {
    await logout();
    navigate('/login', { replace: true });
  };

  const renderGroup = (label: string, items: NavItem[]) => (
    <>
      <div className="nav-section-label">{label}</div>
      {items.map((item) => {
        const Icon = item.icon;
        return (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to === '/'}
            className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
            title={collapsed ? item.label : undefined}
          >
            <Icon size={18} />
            <span className="nav-label">{item.label}</span>
          </NavLink>
        );
      })}
    </>
  );

  return (
    <div className="app-shell">
      <div
        className={`sidebar-backdrop ${mobileOpen ? 'open' : ''}`}
        onClick={() => setMobileOpen(false)}
      />

      <aside className={`sidebar ${collapsed ? 'collapsed' : ''} ${mobileOpen ? 'mobile-open' : ''}`}>
        <div className="sidebar-brand">
          <Link to="/" className="brand-mark">
            <span className="brand-icon">
              <Boxes size={18} />
            </span>
            <span className="brand-text">
              <span className="brand-name">StakFlow</span>
              <span className="brand-tagline">Smart Inventory &amp; Stock Management</span>
            </span>
          </Link>
          <button
            type="button"
            className="icon-btn desktop-collapse-btn"
            aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
            onClick={() => setCollapsed((c) => !c)}
          >
            {collapsed ? <PanelLeftOpen size={17} /> : <PanelLeftClose size={17} />}
          </button>
        </div>

        <nav className="sidebar-nav" aria-label="Primary Navigation">
          {renderGroup('Catalog', coreItems)}
          {renderGroup('Operations', opItems)}
          {renderGroup('Administration', adminItems)}
        </nav>
      </aside>

      <div className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="icon-btn mobile-menu-btn"
              aria-label="Open navigation menu"
              onClick={() => setMobileOpen(true)}
            >
              <Menu size={20} />
            </button>
            <h1 className="topbar-title">{pageTitle}</h1>
          </div>

          <div className="topbar-actions">
            <Link
              to="/inventory?filter=low-stock"
              className={`notif-pill ${alertTotal > 0 ? 'has-alerts' : ''}`}
              title={`${lowStockCount} low-stock, ${outOfStockCount} out-of-stock`}
            >
              <Bell size={15} />
              <span>{alertTotal} Alerts</span>
            </Link>

            <button
              type="button"
              className="icon-btn"
              aria-label={`Switch to ${theme === 'light' ? 'dark' : 'light'} mode`}
              onClick={toggleTheme}
              title={`Theme: ${theme}`}
            >
              {theme === 'light' ? <Moon size={18} /> : <Sun size={18} />}
            </button>

            <div className="dropdown">
              <button
                type="button"
                className="dropdown-trigger"
                onClick={() => setMenuOpen((o) => !o)}
                aria-expanded={menuOpen}
              >
                <span style={{ fontWeight: 600, fontSize: 13 }}>{user?.name}</span>
                {user && <RoleBadge role={user.role} />}
                <ChevronDown size={14} />
              </button>

              {menuOpen && (
                <div className="dropdown-menu">
                  <div style={{ padding: '6px 10px', borderBottom: '1px solid var(--border)', marginBottom: 4 }}>
                    <div style={{ fontWeight: 600, fontSize: 13 }}>{user?.name}</div>
                    <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{user?.email}</div>
                  </div>
                  <button
                    type="button"
                    className="dropdown-item"
                    onClick={() => navigate('/settings')}
                  >
                    <Settings size={15} />
                    <span>Profile &amp; Password</span>
                  </button>
                  <button
                    type="button"
                    className="dropdown-item"
                    onClick={handleLogout}
                    style={{ color: 'var(--danger-text)' }}
                  >
                    <LogOut size={15} />
                    <span>Sign out</span>
                  </button>
                </div>
              )}
            </div>
          </div>
        </header>

        <main className="page-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
