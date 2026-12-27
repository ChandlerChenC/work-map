import { useCallback, useEffect, useState } from 'react';
import { api, ApiError } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { useToast } from '../../components/Toast';
import type { DeadlineState, MemberInfo, StatusDef, TaskAssignee, TaskDeadlineHistory, TaskNode, TaskNote, TeamView } from '../../types';
import { categoryLabel, errorMessage, formatDateTime } from '../../utils/format';
import { deadlineClass, defaultDeadlineLocal, defaultExtensionLocal, fromDateTimeLocal, deadlineEventLabel, taskDeadlineLabel, toDateTimeLocal } from '../../utils/deadline';
import { Drawer } from './Modal';

export default function TaskDrawer({
  task,
  team,
  members,
  onClose,
  onChanged,
  onRead,
  onNavigateVersion,
}: {
  task: TaskNode;
  team: TeamView;
  members: MemberInfo[];
  onClose: () => void;
  onChanged: () => Promise<void> | void;
  onRead: () => void;
  onNavigateVersion: (versionId: string, taskId: string) => void;
}) {
  const { push } = useToast();
  const { user } = useAuth();
  const manager = team.myRole === 'MANAGER';
  const editable = !!task.permissions?.canEditProgress;
  const canManageAssignees = manager && !!task.permissions?.canReassign;
  const statuses = team.statuses.filter((s) => !s.isDeleted);
  const readOnlyReason = task.carryoverStatus === 'CARRIED_OVER'
    ? '该任务已结转锁定为历史快照'
    : task.versionStatus === 'ARCHIVED'
      ? '当前为历史归档版本，只读'
      : team.status === 'ARCHIVED'
        ? '团队已归档，只读'
        : null;


  const assignees: TaskAssignee[] = task.assignees && task.assignees.length > 0
    ? task.assignees
    : [{
        id: '',
        taskId: task.id,
        userId: task.assigneeId,
        userName: task.assigneeName,
        avatar: null,
        progress: task.progress,
        initialProgress: task.initialProgress,
        statusId: task.statusId,
        statusName: task.statusName,
        statusColor: task.statusColor,
        statusCategory: task.statusCategory,
        lockVersion: task.lockVersion,
        assignedAt: task.assignedAt,
        leftAt: null,
      }];

  const [notes, setNotes] = useState<TaskNote[]>([]);
  const [notesLoading, setNotesLoading] = useState(false);
  const [deadlineHistory, setDeadlineHistory] = useState<TaskDeadlineHistory[]>([]);
  const [deadlineHistoryLoading, setDeadlineHistoryLoading] = useState(false);
  const [acceptanceInput, setAcceptanceInput] = useState(defaultDeadlineLocal());
  const [extensionInput, setExtensionInput] = useState(defaultExtensionLocal());
  const [extensionReason, setExtensionReason] = useState('');
  const [savingAcceptance, setSavingAcceptance] = useState(false);
  const [savingExtension, setSavingExtension] = useState(false);
  const [quickNote, setQuickNote] = useState('');
  const [title, setTitle] = useState(task.title);
  const [description, setDescription] = useState(task.description ?? '');
  const [selectedAssignees, setSelectedAssignees] = useState<Set<string>>(new Set(assignees.map((a) => a.userId)));
  const [savingInfo, setSavingInfo] = useState(false);
  const [savingAssignee, setSavingAssignee] = useState(false);
  const [savingNote, setSavingNote] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);

  const isAssignee = assignees.some((a) => a.userId === user?.id) || task.assigneeId === user?.id;
  const canSetInitial = !task.acceptanceAt && (manager || isAssignee) && readOnlyReason === null;
  const canChangeAcceptance = manager && !!task.acceptanceAt && readOnlyReason === null;
  const canExtend = (manager || isAssignee) && !!task.acceptanceAt && readOnlyReason === null;

  useEffect(() => {
    setTitle(task.title);
    setDescription(task.description ?? '');
    setSelectedAssignees(new Set(assignees.map((a) => a.userId)));
    setQuickNote('');
    setAcceptanceInput(toDateTimeLocal(task.acceptanceAt) || defaultDeadlineLocal());
    setExtensionInput(defaultExtensionLocal(task.acceptanceAt));
    setExtensionReason('');
    setError(null);
    setConflict(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [task.id, task.overallLockVersion, task.lockVersion, task.acceptanceAt]);

  const loadNotes = useCallback(async () => {
    setNotesLoading(true);
    try {
      setNotes(await api.get<TaskNote[]>(`/api/tasks/${task.id}/notes`));
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setNotesLoading(false);
    }
  }, [task.id]);

  const loadDeadlineHistory = useCallback(async () => {
    setDeadlineHistoryLoading(true);
    try {
      setDeadlineHistory(await api.get<TaskDeadlineHistory[]>(`/api/tasks/${task.id}/deadline-history`));
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setDeadlineHistoryLoading(false);
    }
  }, [task.id]);

  useEffect(() => {
    loadNotes();
    loadDeadlineHistory();
    api.post('/api/notifications/read', { taskId: task.id }).then(onRead).catch(() => undefined);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [task.id]);

  function handleError(err: unknown) {
    if (err instanceof ApiError && err.code === 'CONCURRENT_MODIFICATION') {
      setConflict(true);
    }
    setError(errorMessage(err));
  }

  async function saveAcceptance() {
    if ((!canSetInitial && !canChangeAcceptance) || savingAcceptance) return;
    const acceptanceAt = fromDateTimeLocal(acceptanceInput);
    if (!acceptanceAt) {
      setError('请选择验收时间');
      return;
    }
    setSavingAcceptance(true);
    setError(null);
    setConflict(false);
    try {
      await api.patch(`/api/tasks/${task.id}/acceptance`, {
        acceptanceAt,
        lockVersion: task.overallLockVersion ?? task.lockVersion,
      });
      await Promise.all([Promise.resolve(onChanged()), loadNotes(), loadDeadlineHistory()]);
      push(task.acceptanceAt ? '验收时间已更新' : '验收时间已设定', 'success');
    } catch (err) {
      handleError(err);
    } finally {
      setSavingAcceptance(false);
    }
  }

  async function extendAcceptance() {
    if (!canExtend || savingExtension) return;
    const acceptanceAt = fromDateTimeLocal(extensionInput);
    if (!acceptanceAt) {
      setError('请选择延期后的验收时间');
      return;
    }
    if (!extensionReason.trim()) {
      setError('延期必须填写原因');
      return;
    }
    setSavingExtension(true);
    setError(null);
    setConflict(false);
    try {
      await api.post(`/api/tasks/${task.id}/extensions`, {
        acceptanceAt,
        reason: extensionReason.trim(),
        lockVersion: task.overallLockVersion ?? task.lockVersion,
      });
      setExtensionReason('');
      await Promise.all([Promise.resolve(onChanged()), loadNotes(), loadDeadlineHistory()]);
      push('延期已提交，任务已标记为延期状态', 'success');
    } catch (err) {
      handleError(err);
    } finally {
      setSavingExtension(false);
    }
  }

  async function saveInfo() {
    if (!manager || savingInfo) return;
    setSavingInfo(true);
    setError(null);
    setConflict(false);
    try {
      await api.patch(`/api/tasks/${task.id}`, {
        title,
        description,
        lockVersion: task.overallLockVersion ?? task.lockVersion,
      });
      await onChanged();
      push('任务信息已更新', 'success');
    } catch (err) {
      handleError(err);
    } finally {
      setSavingInfo(false);
    }
  }

  async function saveAssignees() {
    if (!canManageAssignees || savingAssignee) return;
    setSavingAssignee(true);
    setError(null);
    setConflict(false);
    try {
      await api.patch(`/api/tasks/${task.id}/assignees`, {
        assigneeIds: Array.from(selectedAssignees),
        lockVersion: task.overallLockVersion ?? task.lockVersion,
      });
      await onChanged();
      push('任务负责人已更新', 'success');
    } catch (err) {
      handleError(err);
    } finally {
      setSavingAssignee(false);
    }
  }

  async function addNote() {
    if (!editable || savingNote || !quickNote.trim()) return;
    setSavingNote(true);
    setError(null);
    setConflict(false);
    try {
      await api.post(`/api/tasks/${task.id}/notes`, { content: quickNote.trim() });
      setQuickNote('');
      await loadNotes();
      await onChanged();
      push('备注已追加', 'success');
    } catch (err) {
      handleError(err);
    } finally {
      setSavingNote(false);
    }
  }

  return (
    <Drawer
      title={task.title}
      subtitle={`${team.name} · ${task.versionName}`}
      onClose={onClose}
      footer={<button type="button" className="btn btn-ghost btn-block" onClick={onClose}>关闭</button>}
    >
      {readOnlyReason && <div className="inline-notice">{readOnlyReason}</div>}
      {conflict && (
        <div className="inline-warning">
          <span>数据已被其他成员更新，请拉取最新状态后重新提交。</span>
          <button type="button" className="btn btn-sm" onClick={() => { setConflict(false); onChanged(); }}>
            拉取最新数据
          </button>
        </div>
      )}

      <div className="task-drawer-summary">
        <span className="status-pill" style={{
          color: task.overallStatusColor ?? task.statusColor,
          background: `${task.overallStatusColor ?? task.statusColor}18`,
        }}>
          <i style={{ background: task.overallStatusColor ?? task.statusColor }} />
          {task.overallStatusName ?? task.statusName}
        </span>
        {assignees.length > 1 && (
          <span className="badge badge-collab">
            协同 {task.completedAssigneeCount ?? assignees.filter((a) => a.statusCategory === 'DONE').length}/{task.assigneeCount ?? assignees.length}
          </span>
        )}
        <span className="muted">整体进度 {task.overallProgress ?? task.progress}%</span>
        {task.carryoverCount > 0 && <span className="badge badge-warn">跨版本 {task.carryoverCount} 次</span>}
        {task.hasUnread && <span className="badge badge-new">{task.highlightTag === 'REASSIGNED_IN' ? '改派转入' : '新派'}</span>}
      </div>

      {(task.carryover?.from || task.carryover?.to) && (
        <div className="carryover-links">
          {task.carryover?.from && (
            <button type="button" className="carryover-link"
              onClick={() => onNavigateVersion(task.carryover!.from!.versionId, task.carryover!.from!.taskId)}>
              <span>延续自</span><strong>{task.carryover.from.versionName}</strong><em>查看来源 →</em>
            </button>
          )}
          {task.carryover?.to && (
            <button type="button" className="carryover-link"
              onClick={() => onNavigateVersion(task.carryover!.to!.versionId, task.carryover!.to!.taskId)}>
              <span>已延续至</span><strong>{task.carryover.to.versionName}</strong><em>查看后续 →</em>
            </button>
          )}
        </div>
      )}

      <section className="drawer-section">
        <h4>验收时间 <span className="muted">首次验收时间设置后开发不可直接修改；延期请填写原因</span></h4>
        <div className={`deadline-summary ${deadlineClass(task.deadlineState)}`}>
          <span className={`badge deadline-badge ${deadlineClass(task.deadlineState)}`}>
            {taskDeadlineLabel(task)}
          </span>
          <div className="deadline-meta">
            <span>当前验收：{task.acceptanceAt ? formatDateTime(task.acceptanceAt) : '未设置'}</span>
            {task.originalAcceptanceAt && (
              <span>首次验收：{formatDateTime(task.originalAcceptanceAt)}</span>
            )}
            {(task.extensionCount ?? 0) > 0 && (
              <span>已延期：{task.extensionCount} 次{task.everExtended ? '（永久标红）' : ''}</span>
            )}
          </div>
        </div>

        {!task.acceptanceAt && (
          canSetInitial ? (
            <div className="deadline-form">
              <label className="field">
                <span>设定首次验收时间</span>
                <input type="datetime-local" value={acceptanceInput} onChange={(e) => setAcceptanceInput(e.target.value)} />
              </label>
              <button type="button" className="btn btn-primary btn-sm" disabled={savingAcceptance} onClick={saveAcceptance}>
                {savingAcceptance ? '保存中…' : '设定验收时间'}
              </button>
            </div>
          ) : (
            <div className="muted deadline-locked">尚未设置验收时间，等待任务负责人或主管设置。</div>
          )
        )}

        {canChangeAcceptance && (
          <div className="deadline-form">
            <label className="field">
              <span>主管修改当前验收时间（不计入延期次数）</span>
              <input type="datetime-local" value={acceptanceInput} onChange={(e) => setAcceptanceInput(e.target.value)} />
            </label>
            <button type="button" className="btn btn-secondary btn-sm" disabled={savingAcceptance} onClick={saveAcceptance}>
              {savingAcceptance ? '保存中…' : '修改验收时间'}
            </button>
          </div>
        )}

        {!manager && task.acceptanceAt && !canExtend && readOnlyReason === null && (
          <div className="muted deadline-locked">验收时间已锁定，开发人员不能直接修改。</div>
        )}

        {canExtend && (
          <div className="deadline-form deadline-extension-form">
            <div className="deadline-form-title">申请延期</div>
            <label className="field">
              <span>新的验收时间（必须晚于当前验收时间）</span>
              <input type="datetime-local" value={extensionInput} onChange={(e) => setExtensionInput(e.target.value)} />
            </label>
            <label className="field">
              <span>延期原因（必填）</span>
              <input value={extensionReason} onChange={(e) => setExtensionReason(e.target.value)} maxLength={500} placeholder="说明延期原因" />
            </label>
            <button type="button" className="btn btn-danger btn-sm" disabled={savingExtension} onClick={extendAcceptance}>
              {savingExtension ? '提交中…' : '提交延期'}
            </button>
          </div>
        )}

        <div className="deadline-history">
          <div className="deadline-history-title">验收与延期历史</div>
          {deadlineHistoryLoading && <div className="muted">加载历史中…</div>}
          {!deadlineHistoryLoading && deadlineHistory.length === 0 && <div className="muted">暂无验收时间记录</div>}
          {deadlineHistory.map((item) => (
            <div key={item.id} className={`deadline-history-row event-${item.eventType.toLowerCase()}`}>
              <span className="deadline-history-type">{deadlineEventLabel[item.eventType] ?? item.eventType}</span>
              <div>
                <span>
                  {item.oldAcceptanceAt ? `${formatDateTime(item.oldAcceptanceAt)} → ` : ''}
                  {formatDateTime(item.newAcceptanceAt)}
                </span>
                <small>{item.operatorName} · {formatDateTime(item.createdAt)}{item.extensionNo ? ` · 第 ${item.extensionNo} 次延期` : ''}</small>
                {item.reason && <small>原因：{item.reason}</small>}
              </div>
            </div>
          ))}
        </div>
      </section>

      <section className="drawer-section">
        <h4>成员进度 <span className="muted">每位成员独立更新自己的进度、状态与备注</span></h4>
        <div className="assignee-progress-list">
          {assignees.map((assignment) => (
            <AssigneeProgressRow
              key={assignment.userId}
              taskId={task.id}
              assignment={assignment}
              statuses={statuses}
              editable={editable && (manager || assignment.userId === user?.id)}
              isSelf={assignment.userId === user?.id}
              onSaved={async () => { await loadNotes(); await onChanged(); }}
              onError={handleError}
            />
          ))}
        </div>
      </section>

      {manager && (
        <section className="drawer-section">
          <h4>任务信息</h4>
          <label className="field"><span>标题</span><input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} /></label>
          <label className="field"><span>描述</span><textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={3} maxLength={5000} /></label>
          <button type="button" className="btn btn-secondary btn-sm" disabled={savingInfo} onClick={saveInfo}>
            {savingInfo ? '保存中…' : '保存任务信息'}
          </button>
        </section>
      )}

      {manager && (
        <section className="drawer-section">
          <h4>负责人 <span className="muted">可增删协同成员，任务全员完成后才视为完成</span></h4>
          <div className="assignee-picker">
            {members.map((m) => (
              <label key={m.userId} className="checkbox-field assignee-option">
                <input
                  type="checkbox"
                  checked={selectedAssignees.has(m.userId)}
                  disabled={!canManageAssignees || (readOnlyReason !== null)}
                  onChange={(e) => {
                    const next = new Set(selectedAssignees);
                    if (e.target.checked) next.add(m.userId); else next.delete(m.userId);
                    setSelectedAssignees(next);
                  }}
                />
                <span>{m.displayName}</span>
              </label>
            ))}
          </div>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            disabled={!canManageAssignees || savingAssignee || readOnlyReason !== null || selectedAssignees.size === 0}
            onClick={saveAssignees}
          >
            {savingAssignee ? '保存中…' : '保存负责人'}
          </button>
        </section>
      )}

      <section className="drawer-section">
        <h4>备注时间轴 <span className="muted">（跨版本聚合）</span></h4>
        <div className="note-timeline">
          {notesLoading && <div className="muted">加载备注中…</div>}
          {!notesLoading && notes.length === 0 && <div className="muted">暂无备注</div>}
          {notes.map((n) => (
            <article key={n.id} className={`note-item${n.noteType === 'SYSTEM' ? ' system' : ''}`}>
              <div className="note-avatar">{n.authorName.slice(0, 1)}</div>
              <div className="note-card">
                <div className="note-head">
                  <strong>{n.authorName}</strong>
                  <span className="muted">{n.versionName}</span>
                  <time>{formatDateTime(n.createdAt)}</time>
                </div>
                <p>{n.content}</p>
                {(n.progressSnapshot != null || n.statusNameSnapshot) && (
                  <div className="note-meta">
                    {n.statusNameSnapshot && <span className="chip">{n.statusNameSnapshot}</span>}
                    {n.progressSnapshot != null && <span className="chip">{n.progressSnapshot}%</span>}
                  </div>
                )}
              </div>
            </article>
          ))}
        </div>
        {editable && (
          <div className="quick-note">
            <textarea value={quickNote} onChange={(e) => setQuickNote(e.target.value)} rows={2}
              placeholder="以我的身份追加一条备注…" maxLength={4000} />
            <button type="button" className="btn btn-secondary btn-sm" disabled={savingNote || !quickNote.trim()} onClick={addNote}>
              {savingNote ? '提交中…' : '追加备注'}
            </button>
          </div>
        )}
      </section>

      {error && <div className="form-error">{error}</div>}
    </Drawer>
  );
}

function AssigneeProgressRow({
  taskId,
  assignment,
  statuses,
  editable,
  isSelf,
  onSaved,
  onError,
}: {
  taskId: string;
  assignment: TaskAssignee;
  statuses: StatusDef[];
  editable: boolean;
  isSelf: boolean;
  onSaved: () => Promise<void>;
  onError: (err: unknown) => void;
}) {
  const [progress, setProgress] = useState(assignment.progress);
  const [statusId, setStatusId] = useState(assignment.statusId);
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    setProgress(assignment.progress);
    setStatusId(assignment.statusId);
    setNote('');
  }, [assignment.id, assignment.lockVersion, assignment.progress, assignment.statusId]);

  async function save() {
    if (!editable || saving) return;
    setSaving(true);
    try {
      await api.patch(`/api/tasks/${taskId}/progress`, {
        assigneeId: assignment.userId,
        progress,
        statusId,
        note: note.trim() ? note.trim() : null,
        lockVersion: assignment.lockVersion,
      });
      setNote('');
      await onSaved();
    } catch (err) {
      onError(err);
    } finally {
      setSaving(false);
    }
  }

  const status = statuses.find((s) => s.id === statusId);

  return (
    <div className="assignee-progress-row">
      <div className="assignee-progress-head">
        <span className="avatar small">{assignment.userName.slice(0, 1)}</span>
        <div>
          <strong>{assignment.userName}</strong>
          {isSelf && <span className="chip chip-self">我</span>}
        </div>
        <span className="status-pill" style={{ color: assignment.statusColor, background: `${assignment.statusColor}18` }}>
          <i style={{ background: assignment.statusColor }} />
          {assignment.statusName}
        </span>
      </div>
      <div className="progress-editor">
        <input type="range" min={0} max={100} step={5} value={progress} disabled={!editable}
          onChange={(e) => setProgress(Number(e.target.value))} />
        <span>{progress}%</span>
      </div>
      <div className="assignee-progress-controls">
        <select value={statusId} disabled={!editable}
          onChange={(e) => {
            setStatusId(e.target.value);
            const next = statuses.find((s) => s.id === e.target.value);
            if (next?.category === 'DONE') setProgress(100);
          }}>
          {statuses.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
        </select>
        <input value={note} disabled={!editable} onChange={(e) => setNote(e.target.value)}
          placeholder="本次进度说明（可选）" maxLength={4000} />
        <button type="button" className="btn btn-primary btn-sm" disabled={!editable || saving} onClick={save}>
          {saving ? '保存中…' : (isSelf ? '保存我的进度' : '保存进度')}
        </button>
      </div>
      {status && (
        <div className="status-hint">
          <i style={{ background: status.color }} />
          {status.category === 'DONE' ? '标记完成会将该成员进度置为 100%' :
            status.category === 'BLOCKED' ? '该成员阻塞会使任务整体标记为阻塞' :
              `个人状态：${categoryLabel[status.category]}`}
        </div>
      )}
    </div>
  );
}