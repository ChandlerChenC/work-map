import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import AuthLayout from '../components/AuthLayout';
import { useBrand } from '../brand/BrandContext';
import type { Me } from '../types';
import { errorMessage } from '../utils/format';

interface InvitePreview {
  valid: boolean;
  teamName?: string | null;
  role?: string | null;
  expiresAt: string;
  remainingUses: number;
}

export default function InvitePage() {
  const { token = '' } = useParams();
  const navigate = useNavigate();
  const { setUser } = useAuth();
  const { systemTitle } = useBrand();
  const [preview, setPreview] = useState<InvitePreview | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [username, setUsername] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api.get<InvitePreview>(`/api/auth/invite/${token}`)
      .then(setPreview)
      .catch((err) => setLoadError(errorMessage(err)));
  }, [token]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (password !== confirm) {
      setError('两次输入的密码不一致');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const res = await api.post<{ user: Me; redirect: string }>(`/api/auth/invite/${token}/register`, {
        username,
        displayName,
        password,
      });
      setUser(res.user);
      navigate('/', { replace: true });
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  if (loadError) {
    return (
      <AuthLayout title="邀请链接不可用" subtitle="链接可能已过期、被吊销或使用次数已达上限">
        <div className="state-block">
          <div className="state-icon state-icon-error">!</div>
          <p>{loadError}</p>
          <Link className="btn btn-primary btn-block" to="/login">前往登录</Link>
        </div>
      </AuthLayout>
    );
  }

  if (!preview) {
    return <div className="splash"><div className="splash-text">正在校验邀请链接…</div></div>;
  }

  return (
    <AuthLayout
      title="接受团队邀请"
      subtitle={
        preview.teamName
          ? <>加入 <strong>{preview.teamName}</strong>，初始角色为 {preview.role === 'MANAGER' ? '团队管理者' : '开发者'}</>
          : `设置你的账号密码，即可加入 ${systemTitle}`
      }
      footer={<span>已有账号？<Link to="/login">直接登录</Link></span>}
    >
      <form className="form-stack" onSubmit={submit}>
        <div className="form-row">
          <label className="field">
            <span>用户名</span>
            <input value={username} onChange={(e) => setUsername(e.target.value)} required autoFocus />
          </label>
          <label className="field">
            <span>显示名称</span>
            <input value={displayName} onChange={(e) => setDisplayName(e.target.value)} required />
          </label>
        </div>
        <label className="field">
          <span>设置密码（至少 6 位）</span>
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={6} required />
        </label>
        <label className="field">
          <span>确认密码</span>
          <input type="password" value={confirm} onChange={(e) => setConfirm(e.target.value)} minLength={6} required />
        </label>
        {error && <div className="form-error">{error}</div>}
        <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
          {busy ? '正在创建账号…' : '创建账号并进入工作空间'}
        </button>
      </form>
    </AuthLayout>
  );
}