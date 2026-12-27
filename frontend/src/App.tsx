import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import type { ReactNode } from 'react';
import { useAuth } from './auth/AuthContext';
import { useBrand } from './brand/BrandContext';
import LoginPage from './pages/LoginPage';
import SetupPage from './pages/SetupPage';
import InvitePage from './pages/InvitePage';
import ResetPasswordPage from './pages/ResetPasswordPage';
import ChangePasswordPage from './pages/ChangePasswordPage';
import WorkspacePage from './pages/WorkspacePage';
import AdminLayout from './pages/admin/AdminLayout';
import AdminOverview from './pages/admin/AdminOverview';
import AdminUsers from './pages/admin/AdminUsers';
import AdminTeams from './pages/admin/AdminTeams';
import AdminSystem from './pages/admin/AdminSystem';
import AdminAudit from './pages/admin/AdminAudit';

function Splash({ text = '正在加载工作空间…' }: { text?: string }) {
  const { systemTitle } = useBrand();
  return (
    <div className="splash">
      <div className="splash-logo">
        <span>{systemTitle.trim().charAt(0) || 'W'}</span>
      </div>
      <div className="splash-text">{text}</div>
    </div>
  );
}

function PublicOnly({ children }: { children: ReactNode }) {
  const { user, loading } = useAuth();
  if (loading) return <Splash />;
  if (user) return <Navigate to={user.mustChangePassword ? '/change-password' : user.redirect} replace />;
  return <>{children}</>;
}

function RequireAuth({ children, allowPasswordChange = false }: { children: ReactNode; allowPasswordChange?: boolean }) {
  const { user, loading } = useAuth();
  const location = useLocation();
  if (loading) return <Splash />;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  if (user.mustChangePassword && !allowPasswordChange) {
    return <Navigate to="/change-password" replace />;
  }
  return <>{children}</>;
}

function RequireEmployee({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  if (!user) return <Navigate to="/login" replace />;
  if (user.accountType !== 'EMPLOYEE') return <Navigate to="/admin" replace />;
  return <>{children}</>;
}

function RequireAdmin({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  if (!user) return <Navigate to="/login" replace />;
  if (user.accountType !== 'SYSTEM_ADMIN') return <Navigate to="/" replace />;
  return <>{children}</>;
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<PublicOnly><LoginPage /></PublicOnly>} />
      <Route path="/setup" element={<SetupPage />} />
      <Route path="/invite/:token" element={<InvitePage />} />
      <Route path="/reset-password/:token" element={<ResetPasswordPage />} />
      <Route
        path="/change-password"
        element={<RequireAuth allowPasswordChange><ChangePasswordPage /></RequireAuth>}
      />
      <Route
        path="/"
        element={<RequireAuth><RequireEmployee><WorkspacePage /></RequireEmployee></RequireAuth>}
      />
      <Route path="/admin" element={<RequireAuth><RequireAdmin><AdminLayout /></RequireAdmin></RequireAuth>}>
        <Route index element={<AdminOverview />} />
        <Route path="users" element={<AdminUsers />} />
        <Route path="teams" element={<AdminTeams />} />
        <Route path="system" element={<AdminSystem />} />
        <Route path="audit" element={<AdminAudit />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}