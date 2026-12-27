import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import AuthLayout from '../components/AuthLayout';
import { useBrand } from '../brand/BrandContext';
import { errorMessage } from '../utils/format';

export default function LoginPage() {
  const { login } = useAuth();
  const { systemTitle } = useBrand();
  const navigate = useNavigate();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [initialized, setInitialized] = useState<boolean | null>(null);
  const [lockSeconds, setLockSeconds] = useState(0);

  useEffect(() => {
    api.get<{ initialized: boolean }>('/api/auth/setup/status')
      .then((res) => setInitialized(res.initialized))
      .catch(() => setInitialized(true));
  }, []);

  useEffect(() => {
    if (lockSeconds <= 0) return;
    const timer = window.setInterval(() => setLockSeconds((s) => Math.max(0, s - 1)), 1000);
    return () => window.clearInterval(timer);
  }, [lockSeconds > 0]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      const res = await login(username.trim(), password);
      if (res.user.mustChangePassword) {
        navigate('/change-password', { replace: true });
      } else {
        navigate(res.redirect || (res.user.accountType === 'SYSTEM_ADMIN' ? '/admin' : '/'), { replace: true });
      }
    } catch (err) {
      setError(errorMessage(err));
      if (err instanceof ApiError && err.code === 'LOGIN_RATE_LIMITED') {
        const details = err.details as { remainingSeconds?: number } | undefined;
        setLockSeconds(details?.remainingSeconds ?? 600);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout
      title={`登录 ${systemTitle}`}
      subtitle="使用你的团队账号进入工作空间"
      footer={
        <span>
          首次部署？<Link to="/setup">初始化系统管理员</Link>
        </span>
      }
    >
      {initialized === false && (
        <div className="inline-notice">
          系统尚未初始化，请先<Link to="/setup">创建系统管理员账号</Link>。
        </div>
      )}
      <form className="form-stack" onSubmit={submit}>
        <label className="field">
          <span>用户名</span>
          <input
            autoComplete="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            placeholder="请输入用户名"
            required
            autoFocus
          />
        </label>
        <label className="field">
          <span>密码</span>
          <input
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="请输入密码"
            required
          />
        </label>
        {error && (
          <div className="form-error">
            {error}
            {lockSeconds > 0 && `（约 ${Math.ceil(lockSeconds / 60)} 分钟后重试）`}
          </div>
        )}
        <button className="btn btn-primary btn-block" type="submit" disabled={busy || lockSeconds > 0}>
          {busy ? '登录中…' : lockSeconds > 0 ? '暂时锁定' : '登录'}
        </button>
      </form>
      <div className="auth-tip">
        <span>管理员与员工共用此入口，登录后自动进入对应工作域。</span>
      </div>
    </AuthLayout>
  );
}