import { useCallback, useEffect, useMemo, useState } from 'react';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import type { MemberInfo, TaskNode, TeamView, VersionInfo } from '../../types';
import { errorMessage, formatDateTime } from '../../utils/format';
import { Modal } from './Modal';

function dedupeTasks(tasks: TaskNode[]): TaskNode[] {
  return Array.from(new Map(tasks.map((t) => [t.id, t])).values());
}

export default function VersionManagerModal({
  team,
  members,
  onClose,
  onChanged,
  onOpenReview,
  onVersionCreated,
}: {
  team: TeamView;
  members: MemberInfo[];
  onClose: () => void;
  onChanged: () => Promise<void> | void;
  onOpenReview: (versionId: string, versionName: string) => void;
  onVersionCreated?: (versionId: string) => void;
}) {
  const { push } = useToast();
  const [versions, setVersions] = useState<VersionInfo[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [name, setName] = useState('');
  const [setDefault, setSetDefault] = useState(team.activeVersionId === null);
  const [candidates, setCandidates] = useState<TaskNode[]>([]);
  const [loadingCandidates, setLoadingCandidates] = useState(false);
  const [selected, setSelected] = useState<Record<string, boolean>>({});
  const [reassign, setReassign] = useState<Record<string, string>>({});
  const [resetProgress, setResetProgress] = useState(false);

  const loadVersions = useCallback(async () => {
    try {
      const data = await api.get<VersionInfo[]>(`/api/teams/${team.id}/versions`);
      setVersions(data);
    } catch (err) {
      setError(errorMessage(err));
    }
  }, [team.id]);

  useEffect(() => {
    loadVersions();
  }, [loadVersions]);

  useEffect(() => {
    let alive = true;
    async function loadCandidates() {
      if (!setDefault || !team.activeVersionId) {
        setCandidates([]);
        return;
      }
      if (team.tree && team.tree.versionId === team.activeVersionId) {
        const all = dedupeTasks(team.tree.members.flatMap((m) => m.tasks));
        setCandidates(all.filter((t) => t.carryoverStatus === 'ACTIVE'
          && t.statusCategory !== 'DONE' && t.statusCategory !== 'CANCELLED'));
        return;
      }
      setLoadingCandidates(true);
      try {
        const view = await api.get<TeamView>(
          `/api/mindmap/teams/${team.id}/versions/${team.activeVersionId}`,
        );
        if (!alive) return;
        const all = dedupeTasks(view.tree?.members.flatMap((m) => m.tasks) ?? []);
        setCandidates(all.filter((t) => t.carryoverStatus === 'ACTIVE'
          && t.statusCategory !== 'DONE' && t.statusCategory !== 'CANCELLED'));
      } catch (err) {
        if (alive) setError(errorMessage(err));
      } finally {
        if (alive) setLoadingCandidates(false);
      }
    }
    loadCandidates();
    return () => {
      alive = false;
    };
  }, [setDefault, team.id, team.activeVersionId, team.tree]);

  const defaultVersion = useMemo(
    () => versions.find((v) => v.isDefault) ?? null,
    [versions],
  );

  async function createVersion(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const carryoverTaskIds = candidates.filter((c) => selected[c.id]).map((c) => c.id);
      const reassignments: Record<string, string> = {};
      for (const taskId of carryoverTaskIds) {
        if (reassign[taskId]) reassignments[taskId] = reassign[taskId];
      }
      const res = await api.post<{ carriedOverCount: number; version: { id: string } }>(`/api/teams/${team.id}/versions`, {
        name: name.trim(),
        setDefault,
        carryoverTaskIds,
        reassignments,
        resetProgress,
      });
      push(res.carriedOverCount > 0
        ? `版本已创建，已结转 ${res.carriedOverCount} 项未完成任务`
        : '版本已创建', 'success');
      setName('');
      setSelected({});
      setReassign({});
      await loadVersions();
      await onChanged();
      onVersionCreated?.(res.version.id);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function makeDefault(version: VersionInfo) {
    setBusy(true);
    setError(null);
    try {
      await api.post(`/api/versions/${version.id}/set-default`, { lockVersion: version.lockVersion });
      await loadVersions();
      await onChanged();
      onVersionCreated?.(version.id);
      push(`已将「${version.name}」设为默认版本`, 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function toggleArchive(version: VersionInfo) {
    setBusy(true);
    setError(null);
    try {
      const next = version.status === 'ARCHIVED' ? 'ACTIVE' : 'ARCHIVED';
      await api.patch(`/api/versions/${version.id}/status`, { status: next, lockVersion: version.lockVersion });
      await loadVersions();
      await onChanged();
      push(next === 'ARCHIVED' ? '版本已归档为只读快照' : '版本已重新激活', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="版本管理"
      subtitle={`${team.name} · 默认版本 ${defaultVersion?.name ?? '尚未设置'}`}
      onClose={onClose}
      size="xl"
      footer={<button type="button" className="btn btn-ghost" onClick={onClose}>完成</button>}
    >
      {error && <div className="form-error">{error}</div>}
      <div className="version-list">
        {versions.map((v) => (
          <div key={v.id} className={`version-row${v.isDefault ? ' is-default' : ''}`}>
            <div className="version-row-main">
              <strong>{v.name}</strong>
              <div className="version-tags">
                {v.isDefault && <span className="badge badge-default">默认</span>}
                <span className={`badge ${v.status === 'ARCHIVED' ? 'badge-archive' : 'badge-active'}`}>
                  {v.status === 'ARCHIVED' ? '已归档' : '进行中'}
                </span>
                <span className="muted">创建于 {formatDateTime(v.createdAt)}</span>
              </div>
            </div>
            <div className="version-actions">
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => onOpenReview(v.id, v.name)}>
                复盘
              </button>
              {v.status === 'ACTIVE' && !v.isDefault && (
                <button type="button" className="btn btn-ghost btn-sm" disabled={busy} onClick={() => makeDefault(v)}>
                  设为默认
                </button>
              )}
              {!v.isDefault && (
                <button type="button" className="btn btn-ghost btn-sm" disabled={busy} onClick={() => toggleArchive(v)}>
                  {v.status === 'ARCHIVED' ? '重新激活' : '归档'}
                </button>
              )}
            </div>
          </div>
        ))}
        {versions.length === 0 && <div className="muted">还没有版本，请在下方创建首个版本。</div>}
      </div>

      <form className="version-create" onSubmit={createVersion}>
        <h4>新建版本</h4>
        <div className="form-row">
          <label className="field">
            <span>版本名称</span>
            <input value={name} onChange={(e) => setName(e.target.value)} maxLength={40} required placeholder="例如：v2.0 扁平看板" />
          </label>
          <label className="checkbox-field">
            <input type="checkbox" checked={setDefault} onChange={(e) => setSetDefault(e.target.checked)} />
            <span>创建后设为默认版本</span>
          </label>
        </div>

        {setDefault && defaultVersion && (
          <div className="carryover-panel">
            <div className="carryover-panel-head">
              <div>
                <strong>跨版本任务结转</strong>
                <p className="muted">从当前默认版本「{defaultVersion.name}」挑选举未完成任务延续到新版本。多人任务保留全部负责人及各自进度，结转后可在任务抽屉调整。</p>
              </div>
              <label className="checkbox-field">
                <input type="checkbox" checked={resetProgress} onChange={(e) => setResetProgress(e.target.checked)} />
                <span>结转后进度归零</span>
              </label>
            </div>
            {loadingCandidates ? (
              <div className="muted">加载待结转任务中…</div>
            ) : candidates.length === 0 ? (
              <div className="muted">当前默认版本没有可结转的未完成任务。</div>
            ) : (
              <div className="carryover-list">
                {candidates.map((task) => (
                  <div key={task.id} className="carryover-row">
                    <label className="checkbox-field">
                      <input
                        type="checkbox"
                        checked={!!selected[task.id]}
                        onChange={(e) => setSelected({ ...selected, [task.id]: e.target.checked })}
                      />
                      <span className="carryover-title">{task.title}</span>
                    </label>
                    <span className="muted">
                      {(task.assignees && task.assignees.length > 1
                        ? task.assignees.filter((a) => !a.leftAt).map((a) => `${a.userName}(${a.progress}%)`).join('、')
                        : `${task.assigneeName} · ${task.progress}%`)}
                      {' · '}{task.statusName}
                    </span>
                    {(task.assignees?.length ?? 1) === 1 && (
                      <select
                        value={reassign[task.id] ?? task.assigneeId}
                        disabled={!selected[task.id]}
                        onChange={(e) => setReassign({ ...reassign, [task.id]: e.target.value })}
                      >
                        {members.map((m) => (
                          <option key={m.userId} value={m.userId}>{m.displayName}</option>
                        ))}
                      </select>
                    )}
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        <button type="submit" className="btn btn-primary btn-sm" disabled={busy || !name.trim()}>
          {busy ? '创建中…' : '创建版本'}
        </button>
      </form>
    </Modal>
  );
}