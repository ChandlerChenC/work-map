import { useEffect, useRef, useState } from 'react';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import { Modal } from '../../features/mindmap/Modal';
import { backupTypeLabel } from './AdminOverview';
import { downloadBlob, errorMessage, formatBytes, formatDateTime } from '../../utils/format';
import { useBrand } from '../../brand/BrandContext';

interface BackupFile {
  fileName: string;
  sizeBytes: number;
  modifiedAt: string;
  type: string;
}

interface BackupsResponse {
  items: BackupFile[];
  lastBackupAt: string | null;
  backupEnabled: boolean;
  backupCron: string;
  databaseSizeBytes: number;
}

interface Preview {
  fileName: string;
  sizeBytes?: number;
  valid?: boolean;
  integrity?: string;
  errors?: string[];
  warnings?: string[];
  employeeCount?: number;
  teamCount?: number;
  adminCount?: number;
  schemaVersions?: string[];
}

export default function AdminSystem() {
  const { push } = useToast();
  const { refreshBrand } = useBrand();
  const [backups, setBackups] = useState<BackupsResponse | null>(null);
  const [settings, setSettings] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [preview, setPreview] = useState<Preview | null>(null);
  const [restoreFileName, setRestoreFileName] = useState<string | null>(null);
  const [confirmation, setConfirmation] = useState('');
  const fileInput = useRef<HTMLInputElement>(null);

  const [form, setForm] = useState({
    systemTitle: 'WorkMap',
    allowCreateTeam: true,
    sessionTtlHours: '168',
    backupEnabled: true,
    backupCron: '0 0 3 * * *',
    autoRetain: '14',
    manualRetain: '5',
  });

  async function load() {
    setLoading(true);
    try {
      const [b, s] = await Promise.all([
        api.get<BackupsResponse>('/api/admin/backups'),
        api.get<Record<string, string>>('/api/admin/settings'),
      ]);
      setBackups(b);
      setSettings(s);
      setForm({
        systemTitle: s.system_title ?? 'WorkMap',
        allowCreateTeam: s.allow_create_team_by_manager !== 'false',
        sessionTtlHours: s.session_ttl_hours ?? '168',
        backupEnabled: s.backup_enabled !== 'false',
        backupCron: s.backup_cron ?? '0 0 3 * * *',
        autoRetain: s.auto_backup_retain ?? '14',
        manualRetain: s.manual_backup_retain ?? '5',
      });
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

  async function createBackup() {
    setBusy(true);
    try {
      await api.post('/api/admin/backups');
      push('备份快照已生成', 'success');
      await load();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function download(fileName: string) {
    try {
      const blob = await api.download(
        `/api/admin/backups/download?fileName=${encodeURIComponent(fileName)}`,
        'POST',
      );
      downloadBlob(blob, fileName);
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function previewExisting(fileName: string) {
    setBusy(true);
    setError(null);
    try {
      const formData = new FormData();
      formData.append('fileName', fileName);
      const res = await api.upload<Preview>('/api/admin/backups/restore/preview', formData);
      setPreview(res);
      setRestoreFileName(res.fileName);
      setConfirmation('');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function previewUpload(file: File) {
    setBusy(true);
    setError(null);
    try {
      const formData = new FormData();
      formData.append('file', file);
      const res = await api.upload<Preview>('/api/admin/backups/restore/preview', formData);
      setPreview(res);
      setRestoreFileName(res.fileName);
      setConfirmation('');
      await load();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function confirmRestore() {
    if (!preview || !restoreFileName) return;
    setBusy(true);
    setError(null);
    try {
      await api.post<{ message: string }>('/api/admin/backups/restore/confirm', {
        fileName: restoreFileName,
        confirmation,
      });
      setPreview(null);
      push('数据已恢复，正在跳转登录页…', 'success');
      window.setTimeout(() => {
        window.location.href = '/login';
      }, 1600);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function saveSettings() {
    setBusy(true);
    setError(null);
    try {
      const res = await api.patch<Record<string, string>>('/api/admin/settings', {
        settings: {
          system_title: form.systemTitle,
          allow_create_team_by_manager: String(form.allowCreateTeam),
          session_ttl_hours: form.sessionTtlHours,
          backup_enabled: String(form.backupEnabled),
          backup_cron: form.backupCron,
          auto_backup_retain: form.autoRetain,
          manual_backup_retain: form.manualRetain,
        },
      });
      setSettings(res);
      await refreshBrand();
      push('系统配置已保存，定时备份计划已重新排程', 'success');
      await load();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="admin-page">
      <header className="page-head">
        <div>
          <h1>数据与设置</h1>
          <p>备份快照、一致性校验与无重启热恢复；不提供原始 SQL 执行入口。</p>
        </div>
        <div className="page-head-actions">
          <button type="button" className="btn btn-secondary btn-sm" disabled={busy || loading} onClick={createBackup}>
            {busy ? '处理中…' : '立即备份'}
          </button>
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => fileInput.current?.click()}>
            上传外部 .db 校验
          </button>
          <input
            ref={fileInput}
            type="file"
            accept=".db"
            hidden
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) previewUpload(f);
              e.target.value = '';
            }}
          />
        </div>
      </header>

      {error && <div className="global-error">{error}</div>}

      {backups && (
        <>
          <div className="admin-stat-grid compact">
            <div className="admin-stat"><span>数据库体积</span><strong>{formatBytes(backups.databaseSizeBytes)}</strong><small>含 WAL / SHM</small></div>
            <div className="admin-stat"><span>最近备份</span><strong>{backups.lastBackupAt ? formatDateTime(backups.lastBackupAt) : '无'}</strong></div>
            <div className="admin-stat"><span>定时备份</span><strong>{backups.backupEnabled ? '已启用' : '已关闭'}</strong><small>Cron {backups.backupCron}</small></div>
            <div className="admin-stat"><span>快照数量</span><strong>{backups.items.length}</strong><small>自动 / 手动分别滚动清理</small></div>
          </div>

          <div className="card">
            <div className="card-head">
              <h3>备份快照</h3>
              <span className="muted">SQLite VACUUM INTO 生成一致性单文件，热恢复前自动生成兜底快照</span>
            </div>
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr><th>文件名</th><th>类型</th><th>大小</th><th>生成时间</th><th className="align-right">操作</th></tr>
                </thead>
                <tbody>
                  {backups.items.length === 0 && <tr><td colSpan={5} className="muted">暂无备份文件</td></tr>}
                  {backups.items.map((b) => (
                    <tr key={b.fileName}>
                      <td><code>{b.fileName}</code></td>
                      <td>{backupTypeLabel(b.type)}</td>
                      <td>{formatBytes(b.sizeBytes)}</td>
                      <td className="muted">{formatDateTime(b.modifiedAt)}</td>
                      <td className="align-right">
                        <div className="row-actions">
                          <button type="button" className="btn btn-ghost btn-sm" onClick={() => download(b.fileName)}>下载</button>
                          <button type="button" className="btn btn-ghost btn-sm" onClick={() => previewExisting(b.fileName)}>校验 / 恢复</button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      <div className="card">
        <div className="card-head">
          <h3>系统配置</h3>
          <span className="muted">修改后立即生效，自动备份 Cron 会重新排程</span>
        </div>
        <div className="settings-form">
          <div className="settings-group">
            <h4>品牌与团队策略</h4>
            <label className="field">
              <span>系统标题（登录页、Logo、浏览器标签与后台顶栏）</span>
              <input value={form.systemTitle} onChange={(e) => setForm({ ...form, systemTitle: e.target.value })} maxLength={40} placeholder="例如：XX公司工作地图" />
            </label>
            <label className="checkbox-field">
              <input
                type="checkbox"
                checked={form.allowCreateTeam}
                onChange={(e) => setForm({ ...form, allowCreateTeam: e.target.checked })}
              />
              <span>允许主管自主创建团队（普通员工始终不可自主建队；管理员仍可在团队治理中建队）</span>
            </label>
            <label className="field narrow">
              <span>登录会话有效期（小时）</span>
              <input type="number" min={1} max={8760} value={form.sessionTtlHours} onChange={(e) => setForm({ ...form, sessionTtlHours: e.target.value })} />
            </label>
          </div>

          <div className="settings-group">
            <h4>自动备份</h4>
            <label className="checkbox-field">
              <input
                type="checkbox"
                checked={form.backupEnabled}
                onChange={(e) => setForm({ ...form, backupEnabled: e.target.checked })}
              />
              <span>启用每日自动备份与滚动清理</span>
            </label>
            <label className="field narrow">
              <span>Cron 表达式（6 段，默认每日 03:00）</span>
              <input value={form.backupCron} onChange={(e) => setForm({ ...form, backupCron: e.target.value })} />
            </label>
            <div className="form-row">
              <label className="field narrow">
                <span>自动快照保留份数</span>
                <input type="number" min={1} max={365} value={form.autoRetain} onChange={(e) => setForm({ ...form, autoRetain: e.target.value })} />
              </label>
              <label className="field narrow">
                <span>人工 / 兜底快照保留份数</span>
                <input type="number" min={1} max={365} value={form.manualRetain} onChange={(e) => setForm({ ...form, manualRetain: e.target.value })} />
              </label>
            </div>
          </div>

          <button type="button" className="btn btn-primary btn-sm" disabled={busy} onClick={saveSettings}>
            {busy ? '保存中…' : '保存系统配置'}
          </button>
        </div>
      </div>

      {preview && (
        <Modal
          title="备份校验与恢复预检"
          subtitle="校验通过后才允许执行热恢复"
          onClose={() => setPreview(null)}
          size="lg"
          footer={
            <>
              <button type="button" className="btn btn-ghost" onClick={() => setPreview(null)}>取消</button>
              <button
                type="button"
                className="btn btn-danger"
                disabled={busy || !preview.valid || confirmation !== 'RESTORE'}
                onClick={confirmRestore}
              >
                {busy ? '恢复中…' : '执行热恢复'}
              </button>
            </>
          }
        >
          <div className="preview-grid">
            <div><span>文件</span><code>{preview.fileName}</code></div>
            <div><span>大小</span><strong>{preview.sizeBytes ? formatBytes(preview.sizeBytes) : '—'}</strong></div>
            <div><span>完整性校验</span><strong className={preview.integrity === 'ok' ? 'positive' : 'negative'}>{preview.integrity ?? '—'}</strong></div>
            <div><span>员工数</span><strong>{preview.employeeCount ?? '—'}</strong></div>
            <div><span>团队数</span><strong>{preview.teamCount ?? '—'}</strong></div>
            <div><span>管理员数</span><strong>{preview.adminCount ?? '—'}</strong></div>
          </div>
          {(preview.errors ?? []).length > 0 && (
            <div className="form-error">
              {(preview.errors ?? []).map((e) => <div key={e}>{e}</div>)}
            </div>
          )}
          {(preview.warnings ?? []).length > 0 && (
            <div className="inline-warning">
              <ul>{(preview.warnings ?? []).map((w) => <li key={w}>{w}</li>)}</ul>
            </div>
          )}
          <div className="restore-warning">
            <strong>恢复影响</strong>
            <p>恢复将关闭当前数据库连接池并原子替换主库，所有在线登录会话立即失效；当前线上库会先自动备份为恢复前兜底快照。</p>
          </div>
          <label className="field">
            <span>请输入确认词 <strong>RESTORE</strong> 以启用恢复按钮</span>
            <input value={confirmation} onChange={(e) => setConfirmation(e.target.value)} placeholder="RESTORE" />
          </label>
        </Modal>
      )}
    </section>
  );
}