import { useCallback, useEffect, useState } from 'react';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import type { MemberInfo, StatusDef, TeamView } from '../../types';
import { categoryLabel, errorMessage } from '../../utils/format';
import { ConfirmInline, Modal } from './Modal';

type Tab = 'members' | 'statuses' | 'basic';

const categories: StatusDef['category'][] = ['TODO', 'IN_PROGRESS', 'ON_HOLD', 'BLOCKED', 'DONE', 'CANCELLED'];

export default function TeamSettingsModal({
  team,
  onClose,
  onChanged,
}: {
  team: TeamView;
  onClose: () => void;
  onChanged: () => Promise<void> | void;
}) {
  const { push } = useToast();
  const [tab, setTab] = useState<Tab>('members');
  const [members, setMembers] = useState<MemberInfo[]>([]);
  const [employees, setEmployees] = useState<{ id: string; username: string; displayName: string }[]>([]);
  const [statuses, setStatuses] = useState<StatusDef[]>(team.statuses);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [newMemberId, setNewMemberId] = useState('');
  const [newMemberRole, setNewMemberRole] = useState<'MANAGER' | 'DEVELOPER'>('DEVELOPER');
  const [removingId, setRemovingId] = useState<string | null>(null);

  const [statusForm, setStatusForm] = useState<{ id?: string; name: string; color: string; category: StatusDef['category']; sortOrder: number; lockVersion: number }>({
    name: '', color: '#2563EB', category: 'IN_PROGRESS', sortOrder: 0, lockVersion: 0,
  });
  const [deleteState, setDeleteState] = useState<{ status: StatusDef; usage: number; fallback: string } | null>(null);

  const [teamName, setTeamName] = useState(team.name);
  const [teamDesc, setTeamDesc] = useState(team.description ?? '');

  const loadMembers = useCallback(async () => {
    try {
      const data = await api.get<MemberInfo[]>(`/api/teams/${team.id}/members`);
      setMembers(data);
      setEmployees((prev) => prev);
    } catch (err) {
      setError(errorMessage(err));
    }
  }, [team.id]);

  const loadEmployees = useCallback(async () => {
    try {
      const data = await api.get<{ id: string; username: string; displayName: string }[]>(
        `/api/employees/selectable?teamId=${encodeURIComponent(team.id)}`,
      );
      setEmployees(data);
    } catch (err) {
      setError(errorMessage(err));
    }
  }, [team.id]);

  const loadStatuses = useCallback(async () => {
    try {
      const data = await api.get<StatusDef[]>(`/api/teams/${team.id}/statuses`);
      setStatuses(data);
      setStatusForm((prev) => prev.id ? prev : {
        ...prev,
        sortOrder: data.filter((x) => !x.isDeleted).reduce((max, x) => Math.max(max, x.sortOrder), 0) + 1,
      });
    } catch (err) {
      setError(errorMessage(err));
    }
  }, [team.id]);

  useEffect(() => {
    loadMembers();
    loadStatuses();
    loadEmployees();
  }, [loadMembers, loadStatuses, loadEmployees]);

  async function addMember() {
    if (!newMemberId) return;
    setBusy(true);
    setError(null);
    try {
      await api.post(`/api/teams/${team.id}/members`, { userId: newMemberId, role: newMemberRole });
      setNewMemberId('');
      await Promise.all([loadMembers(), loadEmployees()]);
      await onChanged();
      push('成员已加入团队', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function changeRole(userId: string, role: 'MANAGER' | 'DEVELOPER') {
    setBusy(true);
    setError(null);
    try {
      await api.patch(`/api/teams/${team.id}/members/${userId}`, { role });
      await loadMembers();
      await onChanged();
      push('成员角色已调整', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function removeMember(userId: string) {
    setBusy(true);
    setError(null);
    try {
      await api.delete(`/api/teams/${team.id}/members/${userId}`);
      setRemovingId(null);
      await Promise.all([loadMembers(), loadEmployees()]);
      await onChanged();
      push('成员已移出团队（历史任务与备注保留）', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function saveStatus() {
    setBusy(true);
    setError(null);
    try {
      if (statusForm.id) {
        await api.patch(`/api/teams/${team.id}/statuses/${statusForm.id}`, {
          name: statusForm.name,
          color: statusForm.color,
          category: statusForm.category,
          sortOrder: statusForm.sortOrder,
          lockVersion: statusForm.lockVersion,
        });
        push('状态已更新', 'success');
      } else {
        await api.post(`/api/teams/${team.id}/statuses`, {
          name: statusForm.name,
          color: statusForm.color,
          category: statusForm.category,
          sortOrder: statusForm.sortOrder,
        });
        push('状态已新增', 'success');
      }
      setStatusForm({ name: '', color: '#2563EB', category: 'IN_PROGRESS', sortOrder: 0, lockVersion: 0 });
      await loadStatuses();
      await onChanged();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function prepareDelete(status: StatusDef) {
    setError(null);
    try {
      const usage = await api.get<{ activeTaskCount: number }>(
        `/api/teams/${team.id}/statuses/${status.id}/usage`,
      );
      setDeleteState({ status, usage: usage.activeTaskCount, fallback: '' });
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function confirmDelete() {
    if (!deleteState) return;
    if (deleteState.usage > 0 && !deleteState.fallback) {
      setError('请先选择一个替代状态');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const query = deleteState.usage > 0 ? `?fallbackStatusId=${encodeURIComponent(deleteState.fallback)}` : '';
      const res = await api.delete<{ migrated: number }>(`/api/teams/${team.id}/statuses/${deleteState.status.id}${query}`);
      setDeleteState(null);
      await loadStatuses();
      await onChanged();
      push(res.migrated > 0 ? `状态已删除，${res.migrated} 个活跃任务已迁移` : '状态已软删除，历史版本展示不受影响', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function saveBasic() {
    setBusy(true);
    setError(null);
    try {
      await api.patch(`/api/teams/${team.id}`, { name: teamName, description: teamDesc });
      await onChanged();
      push('团队信息已更新', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="团队设置"
      subtitle={team.name}
      onClose={onClose}
      size="xl"
      footer={<button type="button" className="btn btn-ghost" onClick={onClose}>完成</button>}
    >
      <div className="modal-tabs">
        <button type="button" className={tab === 'members' ? 'active' : ''} onClick={() => setTab('members')}>成员管理</button>
        <button type="button" className={tab === 'statuses' ? 'active' : ''} onClick={() => setTab('statuses')}>任务状态</button>
        <button type="button" className={tab === 'basic' ? 'active' : ''} onClick={() => setTab('basic')}>团队信息</button>
      </div>
      {error && <div className="form-error">{error}</div>}

      {tab === 'members' && (
        <div className="settings-panel">
          <div className="member-list">
            {members.map((m) => (
              <div key={m.userId} className="member-row">
                <div className="avatar small">{m.displayName.slice(0, 1)}</div>
                <div className="member-row-main">
                  <strong>{m.displayName}</strong>
                  <span className="muted">@{m.username}</span>
                </div>
                <select
                  value={m.role}
                  disabled={busy}
                  onChange={(e) => changeRole(m.userId, e.target.value as 'MANAGER' | 'DEVELOPER')}
                >
                  <option value="MANAGER">团队主管</option>
                  <option value="DEVELOPER">开发者</option>
                </select>
                <button type="button" className="btn btn-ghost btn-sm danger-text" onClick={() => setRemovingId(m.userId)}>
                  移出
                </button>
              </div>
            ))}
            {members.length === 0 && <div className="muted">暂无成员</div>}
          </div>
          {removingId && (
            <ConfirmInline
              title="确认移出该成员？"
              description="成员退组采用软状态，其历史任务与备注将完整保留在版本中。"
              confirmText="确认移出"
              danger
              busy={busy}
              onCancel={() => setRemovingId(null)}
              onConfirm={() => removeMember(removingId)}
            />
          )}
          <div className="add-member-row">
            <select value={newMemberId} onChange={(e) => setNewMemberId(e.target.value)}>
              <option value="">选择在职员工…</option>
              {employees.map((e) => (
                <option key={e.id} value={e.id}>{e.displayName}（@{e.username}）</option>
              ))}
            </select>
            <select value={newMemberRole} onChange={(e) => setNewMemberRole(e.target.value as 'MANAGER' | 'DEVELOPER')}>
              <option value="DEVELOPER">开发者</option>
              <option value="MANAGER">团队主管</option>
            </select>
            <button type="button" className="btn btn-primary btn-sm" disabled={busy || !newMemberId} onClick={addMember}>
              拉入团队
            </button>
          </div>
          <p className="hint">提示：员工可通过管理员生成的邀请链接自助加入，也可在此直接拉入。</p>
        </div>
      )}

      {tab === 'statuses' && (
        <div className="settings-panel">
          <div className="status-list">
            {statuses.map((s) => (
              <div key={s.id} className={`status-row${s.isDeleted ? ' deleted' : ''}`}>
                <span className="status-dot" style={{ background: s.color }} />
                <strong>{s.name}</strong>
                {categoryLabel[s.category] !== s.name && <span className="chip">{categoryLabel[s.category]}</span>}
                {s.isDefaultInitial && <span className="badge badge-default">初始</span>}
                {s.isDeleted && <span className="badge badge-archive">已删除</span>}
                <span className="muted">排序 {s.sortOrder}</span>
                {!s.isDeleted && (
                  <div className="status-actions">
                    <button type="button" className="btn btn-ghost btn-sm" onClick={() => setStatusForm({
                      id: s.id, name: s.name, color: s.color, category: s.category,
                      sortOrder: s.sortOrder, lockVersion: s.lockVersion,
                    })}>编辑</button>
                    <button type="button" className="btn btn-ghost btn-sm danger-text" onClick={() => prepareDelete(s)}>删除</button>
                  </div>
                )}
              </div>
            ))}
          </div>

          {deleteState && (
            <div className="status-delete-box">
              <ConfirmInline
                title={`删除状态「${deleteState.status.name}」`}
                description={
                  deleteState.usage > 0
                    ? `当前活跃版本中有 ${deleteState.usage} 个任务正在使用该状态，请选择一个替代状态，系统将在单事务内迁移。`
                    : '当前活跃版本没有任务使用该状态，将直接软删除，历史版本展示不受影响。'
                }
                confirmText="确认删除"
                danger
                busy={busy}
                onCancel={() => setDeleteState(null)}
                onConfirm={confirmDelete}
              />
              {deleteState.usage > 0 && (
                <label className="field">
                  <span>替代状态</span>
                  <select
                    value={deleteState.fallback}
                    onChange={(e) => setDeleteState({ ...deleteState, fallback: e.target.value })}
                  >
                    <option value="">请选择替代状态…</option>
                    {statuses.filter((s) => !s.isDeleted && s.id !== deleteState.status.id).map((s) => (
                      <option key={s.id} value={s.id}>{s.name}（{categoryLabel[s.category]}）</option>
                    ))}
                  </select>
                </label>
              )}
            </div>
          )}

          <div className="status-form">
            <h4>{statusForm.id ? '编辑状态' : '新增状态'}</h4>
            <div className="form-row">
              <label className="field">
                <span>状态名称</span>
                <input value={statusForm.name} onChange={(e) => setStatusForm({ ...statusForm, name: e.target.value })} maxLength={20} placeholder="例如：待联调" />
              </label>
              <label className="field">
                <span>系统语义</span>
                <select
                  value={statusForm.category}
                  disabled={!!statusForm.id && statuses.find((s) => s.id === statusForm.id)?.isDefaultInitial}
                  onChange={(e) => setStatusForm({ ...statusForm, category: e.target.value as StatusDef['category'] })}
                >
                  {categories.map((c) => <option key={c} value={c}>{categoryLabel[c]}</option>)}
                </select>
              </label>
            </div>
            <div className="form-row">
              <label className="field">
                <span>标签颜色</span>
                <div className="color-row">
                  <input type="color" value={statusForm.color} onChange={(e) => setStatusForm({ ...statusForm, color: e.target.value })} />
                  <input value={statusForm.color} onChange={(e) => setStatusForm({ ...statusForm, color: e.target.value })} maxLength={7} />
                </div>
              </label>
              <label className="field">
                <span>排序</span>
                <input type="number" value={statusForm.sortOrder} onChange={(e) => setStatusForm({ ...statusForm, sortOrder: Number(e.target.value) })} />
              </label>
            </div>
            <div className="form-actions">
              {statusForm.id && (
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => setStatusForm({
                  name: '', color: '#2563EB', category: 'IN_PROGRESS', sortOrder: 0, lockVersion: 0,
                })}>取消编辑</button>
              )}
              <button type="button" className="btn btn-primary btn-sm" disabled={busy || !statusForm.name.trim()} onClick={saveStatus}>
                {statusForm.id ? '保存状态' : '新增状态'}
              </button>
            </div>
            <p className="hint">语义分类决定进度统计与导图折叠行为；每个团队至少保留 1 个工作中状态与 1 个已完成状态。</p>
          </div>
        </div>
      )}

      {tab === 'basic' && (
        <div className="settings-panel">
          <label className="field">
            <span>团队名称</span>
            <input value={teamName} onChange={(e) => setTeamName(e.target.value)} maxLength={40} />
          </label>
          <label className="field">
            <span>团队描述</span>
            <textarea value={teamDesc} onChange={(e) => setTeamDesc(e.target.value)} rows={4} maxLength={500} />
          </label>
          <button type="button" className="btn btn-primary btn-sm" disabled={busy} onClick={saveBasic}>
            {busy ? '保存中…' : '保存团队信息'}
          </button>
        </div>
      )}
    </Modal>
  );
}