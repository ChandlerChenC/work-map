import { useState } from 'react';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import { errorMessage } from '../../utils/format';
import { Modal } from './Modal';

export default function CreateTeamModal({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: (teamId: string) => void;
}) {
  const { push } = useToast();
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const team = await api.post<{ id: string }>('/api/teams', { name, description });
      push('团队已创建，系统已自动预置默认任务状态', 'success');
      onCreated(team.id);
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="创建团队"
      subtitle="创建后你将自动成为团队管理者，并预置一套标准任务状态"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-ghost" onClick={onClose}>取消</button>
          <button type="submit" form="create-team-form" className="btn btn-primary" disabled={busy}>
            {busy ? '创建中…' : '创建团队'}
          </button>
        </>
      }
    >
      <form id="create-team-form" className="form-stack" onSubmit={submit}>
        <label className="field">
          <span>团队名称</span>
          <input value={name} onChange={(e) => setName(e.target.value)} maxLength={40} required autoFocus placeholder="例如：前端研发团队" />
        </label>
        <label className="field">
          <span>团队描述</span>
          <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={3} maxLength={500} placeholder="团队职责与协作范围（可选）" />
        </label>
        {error && <div className="form-error">{error}</div>}
      </form>
    </Modal>
  );
}