import { useEffect, useMemo, useState } from 'react';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import { Modal } from '../../features/mindmap/Modal';
import { errorMessage, formatDateTime } from '../../utils/format';

interface AdminTeam {
  id: string;
  name: string;
  description?: string;
  status: 'ACTIVE' | 'ARCHIVED';
  createdAt: string;
  memberCount: number;
  managers?: string | null;
  defaultVersionName?: string | null;
  versionCount: number;
}

interface Employee {
  id: string;
  username: string;
  displayName: string;
  accountLevel: 'SUPERVISOR' | 'EMPLOYEE';
  status: string;
}

export default function AdminTeams() {
  const { push } = useToast();
  const [teams, setTeams] = useState<AdminTeam[]>([]);
  const [employees, setEmployees] = useState<Employee[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [transferTeam, setTransferTeam] = useState<AdminTeam | null>(null);
  const [transferUser, setTransferUser] = useState('');
  const [busy, setBusy] = useState(false);
  const [modalError, setModalError] = useState<string | null>(null);
  const [archiveTarget, setArchiveTarget] = useState<AdminTeam | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [createName, setCreateName] = useState('');
  const [createDesc, setCreateDesc] = useState('');
  const [createManager, setCreateManager] = useState('');
  const [createBusy, setCreateBusy] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);

  const activeEmployees = useMemo(
    () => employees.filter((e) => e.status === 'ACTIVE' && e.accountLevel === 'SUPERVISOR'),
    [employees],
  );

  async function load() {
    setLoading(true);
    try {
      const [t, u] = await Promise.all([
        api.get<AdminTeam[]>('/api/admin/teams'),
        api.get<Employee[]>('/api/admin/users'),
      ]);
      setTeams(t);
      setEmployees(u);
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

  async function doCreateTeam(e: React.FormEvent) {
    e.preventDefault();
    setCreateBusy(true);
    setCreateError(null);
    try {
      await api.post('/api/admin/teams', {
        name: createName,
        description: createDesc,
        managerUserId: createManager,
      });
      push('团队已创建，并已指定主管', 'success');
      setCreateOpen(false);
      setCreateName('');
      setCreateDesc('');
      setCreateManager('');
      await load();
    } catch (err) {
      setCreateError(errorMessage(err));
    } finally {
      setCreateBusy(false);
    }
  }

  async function doTransfer() {
    if (!transferTeam || !transferUser) return;
    setBusy(true);
    setModalError(null);
    try {
      await api.post(`/api/admin/teams/${transferTeam.id}/transfer-manager`, { userId: transferUser });
      push(`已将「${transferTeam.name}」的管理者移交给新成员`, 'success');
      setTransferTeam(null);
      setTransferUser('');
      await load();
    } catch (err) {
      setModalError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function doArchive() {
    if (!archiveTarget) return;
    setBusy(true);
    setModalError(null);
    try {
      const next = archiveTarget.status === 'ARCHIVED' ? 'ACTIVE' : 'ARCHIVED';
      await api.patch(`/api/admin/teams/${archiveTarget.id}/archive`, { status: next });
      push(next === 'ARCHIVED' ? '团队已归档，将从员工画布隐藏' : '团队已恢复为活跃状态', 'success');
      setArchiveTarget(null);
      await load();
    } catch (err) {
      setModalError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="admin-page">
      <header className="page-head">
        <div>
          <h1>团队治理</h1>
          <p>仅提供管理者移交与团队归档兜底权，管理员不打开任何任务详情。</p>
        </div>
        <div className="page-head-actions">
          <button type="button" className="btn btn-secondary btn-sm" onClick={load} disabled={loading}>刷新</button>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => { setCreateOpen(true); setCreateError(null); }}>
            + 新建团队
          </button>
        </div>
      </header>

      {error && <div className="global-error">{error}</div>}

      <div className="card">
        <div className="card-head">
          <h3>全站团队</h3>
          <span className="muted">共 {teams.length} 个团队</span>
        </div>
        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>团队</th><th>管理者</th><th>成员</th><th>默认版本</th><th>版本数</th><th>状态</th><th className="align-right">操作</th>
              </tr>
            </thead>
            <tbody>
              {loading && <tr><td colSpan={7} className="muted">加载中…</td></tr>}
              {!loading && teams.length === 0 && <tr><td colSpan={7} className="muted">暂无团队</td></tr>}
              {teams.map((team) => (
                <tr key={team.id} className={team.status === 'ARCHIVED' ? 'row-disabled' : ''}>
                  <td>
                    <div>
                      <strong>{team.name}</strong>
                      {team.description && <span className="muted table-desc">{team.description}</span>}
                    </div>
                  </td>
                  <td>
                    {team.managers ? team.managers : <span className="badge badge-blocked">无管理者</span>}
                  </td>
                  <td>{team.memberCount}</td>
                  <td>{team.defaultVersionName ?? <span className="muted">未设置</span>}</td>
                  <td>{team.versionCount}</td>
                  <td>
                    <span className={`badge ${team.status === 'ACTIVE' ? 'badge-active' : 'badge-archive'}`}>
                      {team.status === 'ACTIVE' ? '活跃' : '已归档'}
                    </span>
                  </td>
                  <td className="align-right">
                    <div className="row-actions">
                      <button type="button" className="btn btn-ghost btn-sm" onClick={() => {
                        setTransferTeam(team);
                        setTransferUser('');
                        setModalError(null);
                      }}>移交管理者</button>
                      <button type="button" className="btn btn-ghost btn-sm" onClick={() => {
                        setArchiveTarget(team);
                        setModalError(null);
                      }}>
                        {team.status === 'ARCHIVED' ? '恢复' : '归档'}
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className="hint">归档团队将从员工的默认画布隐藏，历史版本与备注仍完整保留，可随时恢复。</p>
      </div>

      {createOpen && (
        <Modal
          title="新建团队"
          subtitle="管理员建队并指定一名主管；管理员不会成为团队成员，也不会进入任务画布"
          onClose={() => setCreateOpen(false)}
          footer={
            <>
              <button type="button" className="btn btn-ghost" onClick={() => setCreateOpen(false)}>取消</button>
              <button type="submit" form="admin-create-team-form" className="btn btn-primary" disabled={createBusy || !createManager}>
                {createBusy ? '创建中…' : '创建团队'}
              </button>
            </>
          }
        >
          <form id="admin-create-team-form" className="form-stack" onSubmit={doCreateTeam}>
            <label className="field">
              <span>团队名称</span>
              <input value={createName} onChange={(e) => setCreateName(e.target.value)} required maxLength={40} autoFocus />
            </label>
            <label className="field">
              <span>团队描述</span>
              <textarea value={createDesc} onChange={(e) => setCreateDesc(e.target.value)} rows={3} maxLength={500} />
            </label>
            <label className="field">
              <span>指定主管</span>
              <select value={createManager} onChange={(e) => setCreateManager(e.target.value)} required>
                <option value="">选择主管账号…</option>
                {activeEmployees.map((e) => (
                  <option key={e.id} value={e.id}>{e.displayName}（@{e.username}）</option>
                ))}
              </select>
            </label>
            <p className="hint">候选仅包含“主管”账号。若没有合适人选，请先到“成员与邀请”中升级账号等级。</p>
            {createError && <div className="form-error">{createError}</div>}
          </form>
        </Modal>
      )}

      {transferTeam && (
        <Modal
          title={`移交「${transferTeam.name}」管理者`}
          subtitle="接任者将自动加入团队并成为管理者，原管理者降为开发者"
          onClose={() => setTransferTeam(null)}
          footer={
            <>
              <button type="button" className="btn btn-ghost" onClick={() => setTransferTeam(null)}>取消</button>
              <button type="button" className="btn btn-primary" disabled={busy || !transferUser} onClick={doTransfer}>
                {busy ? '移交中…' : '确认移交'}
              </button>
            </>
          }
        >
          <label className="field">
            <span>接任管理者</span>
            <select value={transferUser} onChange={(e) => setTransferUser(e.target.value)}>
              <option value="">选择在职员工…</option>
              {activeEmployees.map((e) => (
                <option key={e.id} value={e.id}>{e.displayName}（@{e.username}）</option>
              ))}
            </select>
          </label>
          {modalError && <div className="form-error">{modalError}</div>}
        </Modal>
      )}

      {archiveTarget && (
        <Modal
          title={archiveTarget.status === 'ARCHIVED' ? `恢复团队「${archiveTarget.name}」` : `归档团队「${archiveTarget.name}」`}
          subtitle={archiveTarget.status === 'ARCHIVED' ? '恢复后团队重新出现在成员的活跃画布中' : '归档为只读历史入口，不会删除任何任务与备注'}
          onClose={() => setArchiveTarget(null)}
          footer={
            <>
              <button type="button" className="btn btn-ghost" onClick={() => setArchiveTarget(null)}>取消</button>
              <button type="button" className={`btn ${archiveTarget.status === 'ARCHIVED' ? 'btn-primary' : 'btn-danger'}`} disabled={busy} onClick={doArchive}>
                {busy ? '处理中…' : archiveTarget.status === 'ARCHIVED' ? '确认恢复' : '确认归档'}
              </button>
            </>
          }
        >
          <p className="muted">创建于 {formatDateTime(archiveTarget.createdAt)} · 当前 {archiveTarget.memberCount} 名成员 · {archiveTarget.versionCount} 个版本</p>
          {modalError && <div className="form-error">{modalError}</div>}
        </Modal>
      )}
    </section>
  );
}