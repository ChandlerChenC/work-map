import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import AuthLayout from '../components/AuthLayout';
import { errorMessage } from '../utils/format';

export default function ChangePasswordPage() {
  const { user, refresh, logout } = useAuth();
  const navigate = useNavigate();
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (newPassword !== confirm) {
      setError('两次输入的新密码不一致');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api.post('/api/auth/change-password', { currentPassword, newPassword });
      const me = await refresh();
      navigate(me?.accountType === 'SYSTEM_ADMIN' ? '/admin' : '/', { replace: true });
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout
      title={user?.mustChangePassword ? '首次登录，请修改密码' : '修改登录密码'}
      subtitle={user?.mustChangePassword ? '出于安全考虑，临时密码仅可使用一次' : '修改后其他设备上的登录会话将被强制下线'}
      footer={
        <span>
          <button
            type="button"
            className="link-button"
            onClick={async () => {
              await logout();
              navigate('/login', { replace: true });
            }}
          >
            退出登录
          </button>
          {!user?.mustChangePassword && <> · <Link to={user?.accountType === 'SYSTEM_ADMIN' ? '/admin' : '/'}>返回</Link></>}
        </span>
      }
    >
      <form className="form-stack" onSubmit={submit}>
        <label className="field">
          <span>当前密码</span>
          <input type="password" value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} required autoFocus />
        </label>
        <label className="field">
          <span>新密码（至少 6 位）</span>
          <input type="password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} minLength={6} required />
        </label>
        <label className="field">
          <span>确认新密码</span>
          <input type="password" value={confirm} onChange={(e) => setConfirm(e.target.value)} minLength={6} required />
        </label>
        {error && <div className="form-error">{error}</div>}
        <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
          {busy ? '正在提交…' : '确认修改'}
        </button>
      </form>
    </AuthLayout>
  );
}