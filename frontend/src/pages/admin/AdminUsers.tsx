import { useEffect, useMemo, useState } from 'react';
import { api, copyText } from '../../api/client';
import { useToast } from '../../components/Toast';
import { Modal } from '../../features/mindmap/Modal';
import { errorMessage, formatDateTime } from '../../utils/format';

interface AdminUser {
  id: string;
  username: string;
  displayName: string;
  accountLevel: 'SUPERVISOR' | 'EMPLOYEE';
  status: 'ACTIVE' | 'DISABLED';
  mustChangePassword: boolean;
  createdAt: string;
  teams: { id: string; name: string; status: string; role: 'MANAGER' | 'DEVELOPER' }[];
  managerTeamCount: number;
}

interface AdminTeam {
  id: string;
  name: string;
  status: string;
}

interface TokenRow {
  tokenHash: string;
  type: string;
  bindTeamId?: string;
  bindTeamName?: string;
  bindRole?: string;
  targetName?: string;
  maxUses: number;
  usedCount: number;
  expiresAt: string;
  createdAt: string;
  usable: boolean;
}

export default function AdminUsers() {
  const { push } = useToast();
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [teams, setTeams] = useState<AdminTeam[]>([]);
  const [tokens, setTokens] = useState<TokenRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [createOpen, setCreateOpen] = useState(false);
  const [inviteOpen, setInviteOpen] = useState(false);

  const [secretInfo, setSecretInfo] = useState<{
    title: string;
    description: string;
    secret: string;
    link?: string;
    extra?: string;
  } | null>(null);

  const [disableState, setDisableState] = useState<{
    user: AdminUser;
    soleManagerTeams: { id: string; name: string; memberCount: number }[];
    activeAssignedTasks: number;
    decisions: Record<string, { mode: 'transfer' | 'archive'; userId: string }>;
  } | null>(null);
  const [disableBusy, setDisableBusy] = useState(false);
  const [disableError, setDisableError] = useState<string | null>(null);

  async function load() {
    setLoading(true);
    try {
      const [u, t] = await Promise.all([
        api.get<AdminUser[]>('/api/admin/users'),
        api.get<AdminTeam[]>('/api/admin/teams'),
      ]);
      setUsers(u);
      setTeams(t);
      setTokens(await api.get<TokenRow[]>('/api/admin/tokens'));
      setError(null);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
  }, []);

  const activeEmployees = useMemo(() => users.filter((u) => u.status === 'ACTIVE'), [users]);
  const inviteTokens = tokens.filter((t) => t.type === 'INVITE');
  const resetTokens = tokens.filter((t) => t.type === 'RESET_PWD');

  async function openDisable(user: AdminUser) {
    setDisableError(null);
    try {
      const check = await api.get<{
        soleManagerTeams: { id: string; name: string; memberCount: number }[];
        activeAssignedTasks: number;
      }>(`/api/admin/users/${user.id}/offboard-check`);
      const decisions: Record<string, { mode: 'transfer' | 'archive'; userId: string }> = {};
      for (const team of check.soleManagerTeams) {
        decisions[team.id] = { mode: 'transfer', userId: '' };
      }
      setDisableState({
        user,
        soleManagerTeams: check.soleManagerTeams,
        activeAssignedTasks: check.activeAssignedTasks,
        decisions,
      });
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function confirmDisable() {
    if (!disableState) return;
    setDisableBusy(true);
    setDisableError(null);
    try {
      const managerReplacements: Record<string, string> = {};
      const archiveTeamIds: string[] = [];
      for (const team of disableState.soleManagerTeams) {
        const decision = disableState.decisions[team.id];
        if (decision.mode === 'archive') {
          archiveTeamIds.push(team.id);
        } else {
          if (!decision.userId) {
            setDisableError(`请为团队「${team.name}」选择接任管理者`);
            setDisableBusy(false);
            return;
          }
          managerReplacements[team.id] = decision.userId;
        }
      }
      await api.post(`/api/admin/users/${disableState.user.id}/disable`, {
        managerReplacements,
        archiveTeamIds,
      });
      setDisableState(null);
      await load();
      push('员工已停用，相关团队已完成交接或归档', 'success');
    } catch (err) {
      setDisableError(errorMessage(err));
    } finally {
      setDisableBusy(false);
    }
  }

  async function changeAccountLevel(user: AdminUser, level: 'SUPERVISOR' | 'EMPLOYEE') {
    try {
      await api.patch(`/api/admin/users/${user.id}/account-level`, { accountLevel: level });
      push(level === 'SUPERVISOR' ? '已升级为主管账号' : '已调整为普通员工账号', 'success');
      await load();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function resetPassword(user: AdminUser) {
    try {
      const res = await api.post<{ resetPath: string; expiresAt: string; displayName: string }>(
        `/api/admin/users/${user.id}/reset-password`,
      );
      setSecretInfo({
        title: `重置「${user.displayName}」的密码`,
        description: '该员工所有设备上的登录会话已立即失效。以下链接 15 分钟内有效且仅可使用一次，请通过内部渠道转交本人。',
        secret: `${window.location.origin}${res.resetPath}`,
        link: `${window.location.origin}${res.resetPath}`,
        extra: `有效期至 ${formatDateTime(res.expiresAt)}`,
      });
      await load();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function enableUser(user: AdminUser) {
    try {
      const res = await api.post<{ tempPassword: string }>(`/api/admin/users/${user.id}/enable`);
      setSecretInfo({
        title: `已重新启用「${user.displayName}」`,
        description: '账号已重置为一次性临时密码，首次登录将强制修改密码；原有团队权限未自动恢复，需重新分配。',
        secret: res.tempPassword,
      });
      await load();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function revokeToken(token: TokenRow) {
    try {
      await api.delete(`/api/admin/tokens/${token.tokenHash}`);
      push('令牌已吊销', 'success');
      await load();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <section className="admin-page">
      <header className="page-head">
        <div>
          <h1>成员与邀请</h1>
          <p>员工账号生命周期闭环：直建、邀请、重置、离职交接与安全重启用。</p>
        </div>
        <div className="page-head-actions">
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setInviteOpen(true)}>生成邀请链接</button>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setCreateOpen(true)}>+ 直建员工</button>
        </div>
      </header>

      {error && <div className="global-error">{error}</div>}

      <div className="card">
        <div className="card-head">
          <h3>员工列表</h3>
          <span className="muted">共 {users.length} 人 · 系统管理员不在此列表中</span>
        </div>
        <div className="table-wrap">
          <table className="data-table users-table">
            <thead>
              <tr><th>成员</th><th>账号等级</th><th>状态</th><th>所属团队</th><th>创建时间</th><th className="align-right">操作</th></tr>
            </thead>
            <tbody>
              {loading && <tr><td colSpan={6} className="muted">加载中…</td></tr>}
              {!loading && users.length === 0 && <tr><td colSpan={6} className="muted">暂无员工，请创建账号或生成邀请链接。</td></tr>}
              {users.map((user) => (
                <tr key={user.id} className={user.status === 'DISABLED' ? 'row-disabled' : ''}>
                  <td>
                    <div className="user-cell">
                      <span className={`avatar small${user.status === 'DISABLED' ? ' muted-avatar' : ''}`}>{user.displayName.slice(0, 1)}</span>
                      <div>
                        <strong>{user.displayName}</strong>
                        <span className="muted">@{user.username}</span>
                      </div>
                    </div>
                  </td>
                  <td>
                    <span className={`badge ${user.accountLevel === 'SUPERVISOR' ? 'badge-default' : 'badge-soft'}`}>
                      {user.accountLevel === 'SUPERVISOR' ? '主管' : '普通员工'}
                    </span>
                  </td>
                  <td>
                    <span className={`badge ${user.status === 'ACTIVE' ? 'badge-active' : 'badge-archive'}`}>
                      {user.status === 'ACTIVE' ? '在职' : '已停用'}
                    </span>
                    {user.mustChangePassword && <span className="badge badge-warn">待改密</span>}
                  </td>
                  <td>
                    {user.teams.length === 0 ? <span className="muted">未加入团队</span> : (
                      <div className="team-chips">
                        {user.teams.map((t) => (
                          <span key={t.id} className={`team-chip${t.role === 'MANAGER' ? ' manager' : ''}${t.status === 'ARCHIVED' ? ' archived' : ''}`}>
                            {t.name}{t.role === 'MANAGER' ? ' · 团队主管' : ''}
                          </span>
                        ))}
                      </div>
                    )}
                  </td>
                  <td className="muted">{formatDateTime(user.createdAt)}</td>
                  <td className="align-right">
                    <div className="row-actions">
                      {user.status === 'ACTIVE' ? (
                        <>
                          <button type="button" className="btn btn-ghost btn-sm" onClick={() => changeAccountLevel(user, user.accountLevel === 'SUPERVISOR' ? 'EMPLOYEE' : 'SUPERVISOR')}>
                            {user.accountLevel === 'SUPERVISOR' ? '设为普通员工' : '设为主管'}
                          </button>
                          <button type="button" className="btn btn-ghost btn-sm" onClick={() => resetPassword(user)}>重置密码</button>
                          <button type="button" className="btn btn-ghost btn-sm danger-text" onClick={() => openDisable(user)}>停用</button>
                        </>
                      ) : (
                        <button type="button" className="btn btn-ghost btn-sm" onClick={() => enableUser(user)}>启用</button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <div className="card-head">
          <h3>邀请链接与重置链接</h3>
          <span className="muted">原始令牌仅生成时展示一次，库中仅存 SHA-256 哈希</span>
        </div>
        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr><th>类型</th><th>绑定团队 / 目标</th><th>使用情况</th><th>过期时间</th><th>状态</th><th></th></tr>
            </thead>
            <tbody>
              {tokens.length === 0 && <tr><td colSpan={6} className="muted">暂无令牌记录</td></tr>}
              {tokens.slice(0, 30).map((token) => (
                <tr key={token.tokenHash}>
                  <td>
                    <span className={`badge ${token.type === 'INVITE' ? 'badge-soft' : 'badge-warn'}`}>
                      {token.type === 'INVITE' ? '邀请' : '重置密码'}
                    </span>
                  </td>
                  <td>
                    {token.type === 'INVITE'
                      ? (token.bindTeamName ?? '不绑定团队') + (token.bindRole ? ` · ${token.bindRole === 'MANAGER' ? '管理者' : '开发者'}` : '')
                      : (token.targetName ?? '—')}
                  </td>
                  <td>{token.usedCount} / {token.maxUses}</td>
                  <td className="muted">{formatDateTime(token.expiresAt)}</td>
                  <td>
                    <span className={`badge ${token.usable ? 'badge-active' : 'badge-archive'}`}>
                      {token.usable ? '有效' : '已失效'}
                    </span>
                  </td>
                  <td className="align-right">
                    <button type="button" className="btn btn-ghost btn-sm danger-text" onClick={() => revokeToken(token)}>
                      吊销
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className="hint">{inviteTokens.length} 个邀请令牌 · {resetTokens.length} 个重置令牌</p>
      </div>

      {createOpen && (
        <CreateUserModal
          onClose={() => setCreateOpen(false)}
          onCreated={(result) => {
            setCreateOpen(false);
            setSecretInfo({
              title: `已创建员工「${result.displayName}」`,
              description: '临时密码仅明文展示这一次，请通过内部渠道转交本人；首次登录将强制修改密码。',
              secret: result.tempPassword,
            });
            load();
          }}
        />
      )}

      {inviteOpen && (
        <InviteModal
          teams={teams.filter((t) => t.status === 'ACTIVE')}
          onClose={() => setInviteOpen(false)}
          onCreated={async (path) => {
            setInviteOpen(false);
            setSecretInfo({
              title: '邀请链接已生成',
              description: '请复制链接发送至内部群。员工打开后可自设账号密码并自动入组。',
              secret: `${window.location.origin}${path}`,
              link: `${window.location.origin}${path}`,
            });
            await load();
          }}
        />
      )}

      {secretInfo && (
        <Modal
          title={secretInfo.title}
          onClose={() => setSecretInfo(null)}
          size="md"
          footer={<button type="button" className="btn btn-primary" onClick={() => setSecretInfo(null)}>我已妥善记录</button>}
        >
          <p className="secret-description">{secretInfo.description}</p>
          <div className="secret-box">
            <code>{secretInfo.secret}</code>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={async () => {
                await copyText(secretInfo.secret);
                push('已复制到剪贴板', 'success');
              }}
            >
              复制
            </button>
          </div>
          {secretInfo.link && (
            <a className="secret-link" href={secretInfo.link} target="_blank" rel="noreferrer">
              在新窗口打开链接
            </a>
          )}
          {secretInfo.extra && <p className="hint">{secretInfo.extra}</p>}
        </Modal>
      )}

      {disableState && (
        <Modal
          title={`停用员工「${disableState.user.displayName}」`}
          subtitle="停用前必须处理其唯一管理者身份，避免产生无主团队"
          onClose={() => setDisableState(null)}
          size="lg"
          footer={
            <>
              <button type="button" className="btn btn-ghost" onClick={() => setDisableState(null)}>取消</button>
              <button type="button" className="btn btn-danger" disabled={disableBusy} onClick={confirmDisable}>
                {disableBusy ? '处理中…' : '确认停用'}
              </button>
            </>
          }
        >
          <div className="disable-summary">
            <span>账号：<strong>{disableState.user.displayName}</strong>（@{disableState.user.username}）</span>
            <span>当前负责活跃任务：<strong>{disableState.activeAssignedTasks}</strong> 项（任务保留，负责人不会自动改派）</span>
            <span>该员工是 <strong>{disableState.soleManagerTeams.length}</strong> 个团队的唯一管理者</span>
          </div>
          {disableState.soleManagerTeams.length === 0 ? (
            <p className="muted">没有无主团队风险，可以直接停用。停用后将清空会话、软退组所有团队。</p>
          ) : (
            <div className="orphan-resolution">
              {disableState.soleManagerTeams.map((team) => {
                const decision = disableState.decisions[team.id];
                const candidates = activeEmployees.filter((u) => u.id !== disableState.user.id);
                return (
                  <div key={team.id} className="orphan-resolution-row">
                    <div>
                      <strong>{team.name}</strong>
                      <span className="muted">{team.memberCount} 名成员</span>
                    </div>
                    <select
                      value={decision.mode}
                      onChange={(e) => setDisableState({
                        ...disableState,
                        decisions: {
                          ...disableState.decisions,
                          [team.id]: { mode: e.target.value as 'transfer' | 'archive', userId: decision.userId },
                        },
                      })}
                    >
                      <option value="transfer">移交管理者</option>
                      <option value="archive">同步归档团队</option>
                    </select>
                    {decision.mode === 'transfer' && (
                      <select
                        value={decision.userId}
                        onChange={(e) => setDisableState({
                          ...disableState,
                          decisions: {
                            ...disableState.decisions,
                            [team.id]: { mode: 'transfer', userId: e.target.value },
                          },
                        })}
                      >
                        <option value="">选择接任管理者…</option>
                        {candidates.map((u) => (
                          <option key={u.id} value={u.id}>{u.displayName}（@{u.username}）</option>
                        ))}
                      </select>
                    )}
                  </div>
                );
              })}
            </div>
          )}
          {disableError && <div className="form-error">{disableError}</div>}
        </Modal>
      )}
    </section>
  );
}

function CreateUserModal({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: (result: { displayName: string; tempPassword: string }) => void;
}) {
  const [username, setUsername] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [accountLevel, setAccountLevel] = useState<'SUPERVISOR' | 'EMPLOYEE'>('EMPLOYEE');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await api.post<{ tempPassword: string; user: { displayName: string } }>('/api/admin/users', {
        username,
        displayName,
        accountLevel,
      });
      onCreated({ displayName: res.user.displayName, tempPassword: res.tempPassword });
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="直建员工账号"
      subtitle="系统将生成一次性临时密码，首次登录强制改密"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-ghost" onClick={onClose}>取消</button>
          <button type="submit" form="create-user-form" className="btn btn-primary" disabled={busy}>
            {busy ? '创建中…' : '创建账号'}
          </button>
        </>
      }
    >
      <form id="create-user-form" className="form-stack" onSubmit={submit}>
        <label className="field">
          <span>用户名</span>
          <input value={username} onChange={(e) => setUsername(e.target.value)} required autoFocus placeholder="3-32 位字母、数字、下划线、点或短横线" />
        </label>
        <label className="field">
          <span>显示名称</span>
          <input value={displayName} onChange={(e) => setDisplayName(e.target.value)} required maxLength={32} />
        </label>
        <label className="field">
          <span>账号等级</span>
          <select value={accountLevel} onChange={(e) => setAccountLevel(e.target.value as 'SUPERVISOR' | 'EMPLOYEE')}>
            <option value="EMPLOYEE">普通员工（不能自主建队）</option>
            <option value="SUPERVISOR">主管（可自主建队）</option>
          </select>
        </label>
        {error && <div className="form-error">{error}</div>}
      </form>
    </Modal>
  );
}

function InviteModal({
  teams,
  onClose,
  onCreated,
}: {
  teams: AdminTeam[];
  onClose: () => void;
  onCreated: (path: string) => void;
}) {
  const [expiresInHours, setExpiresInHours] = useState(24);
  const [maxUses, setMaxUses] = useState(1);
  const [bindTeamId, setBindTeamId] = useState('');
  const [bindRole, setBindRole] = useState<'DEVELOPER' | 'MANAGER'>('DEVELOPER');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await api.post<{ path: string }>('/api/admin/tokens/invite', {
        expiresInHours,
        maxUses,
        bindTeamId: bindTeamId || null,
        bindRole: bindTeamId ? bindRole : null,
      });
      onCreated(res.path);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="生成邀请链接"
      subtitle="无需 SMTP：链接可发至内部群，员工自设账号密码并自动入组"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-ghost" onClick={onClose}>取消</button>
          <button type="submit" form="invite-form" className="btn btn-primary" disabled={busy}>
            {busy ? '生成中…' : '生成链接'}
          </button>
        </>
      }
    >
      <form id="invite-form" className="form-stack" onSubmit={submit}>
        <div className="form-row">
          <label className="field">
            <span>有效期（小时）</span>
            <input type="number" min={1} max={720} value={expiresInHours} onChange={(e) => setExpiresInHours(Number(e.target.value))} />
          </label>
          <label className="field">
            <span>最大使用次数</span>
            <input type="number" min={1} max={100} value={maxUses} onChange={(e) => setMaxUses(Number(e.target.value))} />
          </label>
        </div>
        <div className="form-row">
          <label className="field">
            <span>预绑定团队（可选）</span>
            <select value={bindTeamId} onChange={(e) => setBindTeamId(e.target.value)}>
              <option value="">不绑定团队</option>
              {teams.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
            </select>
          </label>
          <label className="field">
            <span>入组角色</span>
            <select value={bindRole} disabled={!bindTeamId} onChange={(e) => setBindRole(e.target.value as 'DEVELOPER' | 'MANAGER')}>
              <option value="DEVELOPER">开发者</option>
              <option value="MANAGER">管理者</option>
            </select>
          </label>
        </div>
        {error && <div className="form-error">{error}</div>}
      </form>
    </Modal>
  );
}