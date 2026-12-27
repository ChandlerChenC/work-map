import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import AuthLayout from '../components/AuthLayout';
import type { Me } from '../types';
import { errorMessage } from '../utils/format';

export default function SetupPage() {
  const { setUser } = useAuth();
  const navigate = useNavigate();
  const [checking, setChecking] = useState(true);
  const [initialized, setInitialized] = useState(false);
  const [username, setUsername] = useState('admin');
  const [displayName, setDisplayName] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api.get<{ initialized: boolean }>('/api/auth/setup/status')
      .then((res) => setInitialized(res.initialized))
      .catch(() => setInitialized(true))
      .finally(() => setChecking(false));
  }, []);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (password !== confirm) {
      setError('两次输入的密码不一致');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const res = await api.post<{ user: Me; redirect: string }>('/api/auth/setup', {
        username,
        displayName,
        password,
      });
      setUser(res.user);
      navigate('/admin', { replace: true });
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  if (checking) {
    return <div className="splash"><div className="splash-text">正在检查系统状态…</div></div>;
  }

  if (initialized) {
    return (
      <AuthLayout title="系统已完成初始化" subtitle="冷启动入口已永久锁定">
        <div className="state-block">
          <div className="state-icon state-icon-success">✓</div>
          <p>唯一的系统管理员账号已经创建，请直接登录使用。</p>
          <Link className="btn btn-primary btn-block" to="/login">前往登录</Link>
        </div>
      </AuthLayout>
    );
  }

  return (
    <AuthLayout
      title="初始化系统"
      subtitle="创建唯一的系统管理员账号，提交后此入口将永久关闭"
      footer={<span>已有账号？<Link to="/login">返回登录</Link></span>}
    >
      <form className="form-stack" onSubmit={submit}>
        <div className="form-row">
          <label className="field">
            <span>管理员用户名</span>
            <input value={username} onChange={(e) => setUsername(e.target.value)} required autoFocus />
          </label>
          <label className="field">
            <span>显示名称</span>
            <input value={displayName} onChange={(e) => setDisplayName(e.target.value)} placeholder="例如：系统管理员" required />
          </label>
        </div>
        <label className="field">
          <span>登录密码</span>
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={6} required />
        </label>
        <label className="field">
          <span>确认密码</span>
          <input type="password" value={confirm} onChange={(e) => setConfirm(e.target.value)} minLength={6} required />
        </label>
        {error && <div className="form-error">{error}</div>}
        <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
          {busy ? '正在初始化…' : '创建管理员并进入后台'}
        </button>
      </form>
      <div className="auth-tip">
        <span>系统管理员独立于员工体系，不参与任何团队业务，仅负责账号、备份与审计。</span>
      </div>
    </AuthLayout>
  );
}