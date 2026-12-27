import { useState } from 'react';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import type { MemberInfo, TeamView } from '../../types';
import { errorMessage } from '../../utils/format';
import { Modal } from './Modal';

export default function CreateTaskModal({
  team,
  versionId,
  members,
  onClose,
  onCreated,
}: {
  team: TeamView;
  versionId: string;
  members: MemberInfo[];
  onClose: () => void;
  onCreated: () => void;
}) {
  const { push } = useToast();
  const initialStatus = team.statuses.find((s) => s.isDefaultInitial && !s.isDeleted)
    ?? team.statuses.find((s) => !s.isDeleted);
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [selected, setSelected] = useState<Set<string>>(new Set(members[0] ? [members[0].userId] : []));
  const [statusId, setStatusId] = useState(initialStatus?.id ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (selected.size === 0) {
      setError('请至少选择一名负责人');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api.post(`/api/versions/${versionId}/tasks`, {
        title,
        description,
        assigneeIds: Array.from(selected),
        statusId,
      });
      push('任务已分配，负责成员会各自收到提醒', 'success');
      onCreated();
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="分配新任务"
      subtitle={`${team.name} · 当前版本 · 可指派多名负责人`}
      onClose={onClose}
      size="md"
      footer={
        <>
          <button type="button" className="btn btn-ghost" onClick={onClose}>取消</button>
          <button type="submit" form="create-task-form" className="btn btn-primary" disabled={busy || selected.size === 0}>
            {busy ? '分配中…' : '创建任务'}
          </button>
        </>
      }
    >
      <form id="create-task-form" className="form-stack" onSubmit={submit}>
        <label className="field">
          <span>任务标题</span>
          <input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} required autoFocus placeholder="例如：支付网关前端重构" />
        </label>
        <label className="field">
          <span>任务描述</span>
          <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={3} maxLength={5000} placeholder="背景、验收标准或补充说明（可选）" />
        </label>
        <div className="field">
          <span>负责人（可多选，已选 {selected.size} 人）</span>
          <div className="assignee-picker">
            {members.map((m) => (
              <label key={m.userId} className="checkbox-field assignee-option">
                <input
                  type="checkbox"
                  checked={selected.has(m.userId)}
                  onChange={(e) => {
                    const next = new Set(selected);
                    if (e.target.checked) next.add(m.userId); else next.delete(m.userId);
                    setSelected(next);
                  }}
                />
                <span>{m.displayName}</span>
              </label>
            ))}
          </div>
        </div>
        <label className="field">
          <span>初始状态</span>
          <select value={statusId} onChange={(e) => setStatusId(e.target.value)}>
            {team.statuses.filter((s) => !s.isDeleted).map((s) => (
              <option key={s.id} value={s.id}>{s.name}</option>
            ))}
          </select>
        </label>
        {error && <div className="form-error">{error}</div>}
      </form>
    </Modal>
  );
}