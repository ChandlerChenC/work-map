import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client';
import { formatBytes, formatDateTime, formatTime, errorMessage } from '../../utils/format';

interface Overview {
  employeeCount: number;
  activeEmployeeCount: number;
  supervisorCount: number;
  adminCount: number;
  teamCount: number;
  archivedTeamCount: number;
  activeInviteCount: number;
  databaseSizeBytes: number;
  lastBackupAt: string | null;
  onlineUsers: number;
  recentBackups: { fileName: string; sizeBytes: number; modifiedAt: string; type: string }[];
  orphanTeams: { id: string; name: string; memberCount: number }[];
  warnings: { code: string; message: string }[];
  backupEnabled: boolean;
  backupCron: string;
}

export default function AdminOverview() {
  const [data, setData] = useState<Overview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  async function load() {
    setLoading(true);
    try {
      setData(await api.get<Overview>('/api/admin/overview'));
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

  return (
    <section className="admin-page">
      <header className="page-head">
        <div>
          <h1>系统概览</h1>
          <p>运维健康指标与异常置顶告警，不涉足任何团队任务内容。</p>
        </div>
        <button type="button" className="btn btn-secondary btn-sm" onClick={load} disabled={loading}>
          {loading ? '刷新中…' : '刷新指标'}
        </button>
      </header>

      {error && <div className="global-error">{error}</div>}

      {data && data.warnings.length > 0 && (
        <div className="alert-banner">
          <strong>需要关注</strong>
          <ul>
            {data.warnings.map((w) => <li key={w.code}>{w.message}</li>)}
          </ul>
          <div className="alert-actions">
            {data.orphanTeams.length > 0 && <Link to="/admin/teams" className="btn btn-sm">前往团队治理</Link>}
            <Link to="/admin/system" className="btn btn-sm">前往数据与设置</Link>
          </div>
        </div>
      )}

      {data && (
        <>
          <div className="admin-stat-grid">
            <StatCard label="员工账号" value={data.employeeCount} hint={`${data.activeEmployeeCount} 个在职 · ${data.supervisorCount} 位主管`} />
            <StatCard label="活跃团队" value={data.teamCount} hint={`${data.archivedTeamCount} 个已归档`} />
            <StatCard label="在线用户" value={data.onlineUsers} hint="SSE 实时连接数" />
            <StatCard label="有效邀请" value={data.activeInviteCount} hint="未过期且未用尽" />
            <StatCard label="数据库体积" value={formatBytes(data.databaseSizeBytes)} hint="含 WAL 日志文件" />
            <StatCard label="最近备份" value={data.lastBackupAt ? formatTime(data.lastBackupAt) : '无备份'} hint={data.lastBackupAt ? formatDateTime(data.lastBackupAt) : '存在数据丢失风险'} danger={!data.lastBackupAt} />
          </div>

          <div className="admin-two-col">
            <div className="card">
              <div className="card-head">
                <h3>无主团队</h3>
                <span className="muted">活跃团队但无在任管理者</span>
              </div>
              {data.orphanTeams.length === 0 ? (
                <p className="muted card-empty">暂无无主团队，治理状态健康。</p>
              ) : (
                <ul className="simple-list">
                  {data.orphanTeams.map((t) => (
                    <li key={t.id}>
                      <div>
                        <strong>{t.name}</strong>
                        <span className="muted">{t.memberCount} 名活跃成员</span>
                      </div>
                      <Link to="/admin/teams" className="btn btn-ghost btn-sm">处理</Link>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="card">
              <div className="card-head">
                <h3>自动备份</h3>
                <span className={`badge ${data.backupEnabled ? 'badge-active' : 'badge-archive'}`}>
                  {data.backupEnabled ? '已启用' : '已关闭'}
                </span>
              </div>
              <dl className="meta-list">
                <div><dt>备份策略</dt><dd>Cron {data.backupCron}</dd></div>
                <div><dt>最近成功时间</dt><dd>{formatDateTime(data.lastBackupAt)}</dd></div>
                <div><dt>保留策略</dt><dd>自动快照滚动清理，人工/兜底快照单独计数</dd></div>
              </dl>
              <Link to="/admin/system" className="btn btn-secondary btn-sm">查看备份清单</Link>
            </div>
          </div>

          <div className="card">
            <div className="card-head">
              <h3>最近备份快照</h3>
              <span className="muted">每日自动使用 SQLite VACUUM INTO 生成一致性单文件</span>
            </div>
            {data.recentBackups.length === 0 ? (
              <p className="muted card-empty">还没有备份快照，建议立即前往「数据与设置」手动备份。</p>
            ) : (
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr><th>文件名</th><th>类型</th><th>大小</th><th>生成时间</th></tr>
                  </thead>
                  <tbody>
                    {data.recentBackups.map((b) => (
                      <tr key={b.fileName}>
                        <td><code>{b.fileName}</code></td>
                        <td>{backupTypeLabel(b.type)}</td>
                        <td>{formatBytes(b.sizeBytes)}</td>
                        <td>{formatDateTime(b.modifiedAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </section>
  );
}

function StatCard({ label, value, hint, danger }: { label: string; value: string | number; hint?: string; danger?: boolean }) {
  return (
    <div className={`admin-stat${danger ? ' danger' : ''}`}>
      <span>{label}</span>
      <strong>{value}</strong>
      {hint && <small>{hint}</small>}
    </div>
  );
}

export function backupTypeLabel(type: string) {
  switch (type) {
    case 'AUTO': return '自动每日';
    case 'MANUAL': return '手动';
    case 'PRE_RESTORE': return '恢复前兜底';
    case 'UPLOAD': return '外部上传';
    default: return '其他';
  }
}