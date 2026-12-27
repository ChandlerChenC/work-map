import { useState } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import Logo from '../../components/Logo';
import { useAuth } from '../../auth/AuthContext';
import { useBrand } from '../../brand/BrandContext';

const navItems = [
  { to: '/admin', label: '系统概览', icon: '◫', end: true },
  { to: '/admin/users', label: '成员与邀请', icon: '◉' },
  { to: '/admin/teams', label: '团队治理', icon: '⌘' },
  { to: '/admin/system', label: '数据与设置', icon: '▤' },
  { to: '/admin/audit', label: '审计日志', icon: '≡' },
];

export default function AdminLayout() {
  const { user, logout } = useAuth();
  const { systemTitle } = useBrand();
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [userMenu, setUserMenu] = useState(false);

  async function doLogout() {
    await logout();
    navigate('/login', { replace: true });
  }

  return (
    <div className="admin-shell">
      {mobileOpen && (
        <div className="admin-sidebar-scrim" onClick={() => setMobileOpen(false)} />
      )}
      <aside className={`admin-sidebar${mobileOpen ? ' open' : ''}`}>
        <div className="admin-brand">
          <Logo />
          <span className="admin-scope">管理后台</span>
        </div>
        <nav className="admin-nav">
          {navItems.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              onClick={() => setMobileOpen(false)}
              className={({ isActive }) => `admin-nav-item${isActive ? ' active' : ''}`}
            >
              <span className="admin-nav-icon">{item.icon}</span>
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="admin-sidebar-foot">
          <div className="admin-user">
            <span className="avatar tiny">{user?.displayName?.slice(0, 1)}</span>
            <div>
              <strong>{user?.displayName}</strong>
              <span>系统管理员</span>
            </div>
          </div>
        </div>
      </aside>

      <main className="admin-main">
        <header className="admin-topbar">
          <div className="admin-topbar-left">
            <button type="button" className="admin-hamburger" onClick={() => setMobileOpen(true)} aria-label="打开菜单">
              ☰
            </button>
            <div>
              <span className="admin-topbar-label">{systemTitle} 运维控制台</span>
              <span className="admin-topbar-sub">系统运维与团队业务物理隔离 · 仅处理账号、备份与治理</span>
            </div>
          </div>
          <div className="admin-topbar-right">
            <span className="admin-topbar-badge">SYSTEM ADMIN</span>
            <div className="user-chip-wrap">
              <button type="button" className="user-chip" onClick={() => setUserMenu((v) => !v)}>
                <span className="avatar tiny">{user?.displayName?.slice(0, 1)}</span>
                <span className="admin-user-name">{user?.displayName}</span>
                <span className="chevron">▾</span>
              </button>
              {userMenu && (
                <>
                  <div className="menu-scrim" onClick={() => setUserMenu(false)} />
                  <div className="user-menu">
                    <div className="user-menu-head">
                      <strong>{user?.displayName}</strong>
                      <span>系统管理员</span>
                    </div>
                    <Link to="/change-password" onClick={() => setUserMenu(false)}>修改密码</Link>
                    <button type="button" onClick={doLogout}>退出登录</button>
                  </div>
                </>
              )}
            </div>
          </div>
        </header>
        <div className="admin-content">
          <Outlet />
        </div>
      </main>
    </div>
  );
}