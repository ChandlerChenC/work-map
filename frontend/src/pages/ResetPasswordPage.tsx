import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/client';
import AuthLayout from '../components/AuthLayout';
import { useBrand } from '../brand/BrandContext';
import { errorMessage } from '../utils/format';

export default function ResetPasswordPage() {
  const { token = '' } = useParams();
  const { systemTitle } = useBrand();
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (password !== confirm) {
      setError('两次输入的密码不一致');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api.post(`/api/auth/reset-password/${token}`, { newPassword: password });
      setDone(true);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  if (done) {
    return (
      <AuthLayout title="密码已重置" subtitle="所有设备上的登录会话已失效">
        <div className="state-block">
          <div className="state-icon state-icon-success">✓</div>
          <p>请使用新密码重新登录 {systemTitle}。</p>
          <Link className="btn btn-primary btn-block" to="/login">前往登录</Link>
        </div>
      </AuthLayout>
    );
  }

  return (
    <AuthLayout
      title="重置密码"
      subtitle="重置链接 15 分钟内有效，且仅可使用一次"
      footer={<span><Link to="/login">返回登录</Link></span>}
    >
      <form className="form-stack" onSubmit={submit}>
        <label className="field">
          <span>新密码（至少 6 位）</span>
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={6} required autoFocus />
        </label>
        <label className="field">
          <span>确认新密码</span>
          <input type="password" value={confirm} onChange={(e) => setConfirm(e.target.value)} minLength={6} required />
        </label>
        {error && <div className="form-error">{error}</div>}
        <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
          {busy ? '正在重置…' : '确认重置密码'}
        </button>
      </form>
    </AuthLayout>
  );
}