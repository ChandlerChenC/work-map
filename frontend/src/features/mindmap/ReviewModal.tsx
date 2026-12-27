import { useEffect, useState } from 'react';
import { toPng } from 'html-to-image';
import { api } from '../../api/client';
import { useToast } from '../../components/Toast';
import type { ReviewData, TeamView } from '../../types';
import { downloadBlob, errorMessage, formatDateTime } from '../../utils/format';
import { Modal } from './Modal';

export default function ReviewModal({
  team,
  versionId,
  versionName,
  onClose,
}: {
  team: TeamView;
  versionId: string;
  versionName: string;
  onClose: () => void;
}) {
  const { push } = useToast();
  const [data, setData] = useState<ReviewData | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    api.get<ReviewData>(`/api/versions/${versionId}/review`)
      .then((res) => {
        if (alive) setData(res);
      })
      .catch((err) => {
        if (alive) setError(errorMessage(err));
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [versionId]);

  async function exportFile(format: 'md' | 'csv') {
    setExporting(true);
    try {
      const blob = await api.download(`/api/versions/${versionId}/export?format=${format}`, 'GET');
      downloadBlob(blob, `${team.name}-${versionName}-复盘.${format}`);
      push('导出文件已开始下载', 'success');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setExporting(false);
    }
  }

  async function exportPng() {
    const element = document.querySelector('.react-flow') as HTMLElement | null;
    if (!element) {
      push('请先关闭弹窗后在画布中导出快照', 'error');
      return;
    }
    setExporting(true);
    try {
      const dataUrl = await toPng(element, { backgroundColor: '#f8fafc', pixelRatio: 2 });
      const blob = await (await fetch(dataUrl)).blob();
      downloadBlob(blob, `${team.name}-${versionName}-思维导图.png`);
      push('画布快照已开始下载', 'success');
    } catch (err) {
      setError('画布快照生成失败：' + errorMessage(err));
    } finally {
      setExporting(false);
    }
  }

  return (
    <Modal
      title={`${versionName} · 版本复盘`}
      subtitle={`${team.name} · 生成于 ${data ? formatDateTime(data.generatedAt) : '…'}`}
      onClose={onClose}
      size="xl"
      footer={<button type="button" className="btn btn-ghost" onClick={onClose}>关闭</button>}
    >
      {loading && <div className="muted">正在汇总版本数据…</div>}
      {error && <div className="form-error">{error}</div>}
      {data && (
        <div className="review">
          <div className="review-actions">
            <button type="button" className="btn btn-secondary btn-sm" disabled={exporting} onClick={() => exportFile('md')}>
              导出 Markdown 周报
            </button>
            <button type="button" className="btn btn-secondary btn-sm" disabled={exporting} onClick={() => exportFile('csv')}>
              导出 CSV 明细
            </button>
            <button type="button" className="btn btn-secondary btn-sm" disabled={exporting} onClick={exportPng}>
              导出画布 PNG
            </button>
          </div>

          <div className="stat-grid">
            <Stat label="有效任务" value={data.summary.effectiveTasks} />
            <Stat label="已完成" value={data.summary.completedTasks} />
            <Stat label="完成率" value={`${data.summary.completionRate}%`} accent />
            <Stat label="平均进度" value={`${data.summary.avgProgress}%`} />
            <Stat label="阻塞任务" value={data.summary.blockedTasks} danger={data.summary.blockedTasks > 0} />
            <Stat label="延期预警" value={data.summary.carryoverWarningCount} warn={data.summary.carryoverWarningCount > 0} />
          </div>

          <section className="review-section">
            <h4>状态分布</h4>
            <div className="status-distribution">
              {data.byStatus.map((s) => (
                <div key={s.statusId} className="distribution-row">
                  <span className="status-dot" style={{ background: s.color }} />
                  <span className="distribution-name">{s.name}</span>
                  <div className="distribution-bar">
                    <i style={{
                      width: `${data.byStatus.reduce((max, x) => Math.max(max, x.count), 0) === 0 ? 0
                        : (s.count / data.byStatus.reduce((max, x) => Math.max(max, x.count), 0)) * 100}%`,
                      background: s.color,
                    }} />
                  </div>
                  <strong>{s.count}</strong>
                </div>
              ))}
            </div>
          </section>

          <section className="review-section">
            <h4>成员进展 <span className="muted">净增进度 = Σ(当前进度 − 初始进度)，单位：百分点（pt）</span></h4>
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr><th>成员</th><th>有效任务</th><th>已完成</th><th>平均进度</th><th>净增进度 (pt)</th><th>阻塞</th></tr>
                </thead>
                <tbody>
                  {data.members.map((m) => (
                    <tr key={m.userId}>
                      <td>{m.name}</td>
                      <td>{m.taskCount}</td>
                      <td>{m.doneCount}</td>
                      <td>{m.avgProgress}%</td>
                      <td className={m.netProgress >= 0 ? 'positive' : 'negative'}>
                        {m.netProgress > 0 ? '+' : ''}{m.netProgress} pt
                      </td>
                      <td>{m.blockedCount}</td>
                    </tr>
                  ))}
                  {data.members.length === 0 && (
                    <tr><td colSpan={6} className="muted">暂无任务数据</td></tr>
                  )}
                </tbody>
              </table>
            </div>
          </section>

          <div className="review-two-col">
            <section className="review-section">
              <h4>阻塞任务</h4>
              {data.blockedTaskList.length === 0 ? <p className="muted">暂无阻塞任务，风险可控。</p> : (
                <ul className="risk-list">
                  {data.blockedTaskList.map((t) => (
                    <li key={t.taskId}>
                      <strong>{t.title}</strong>
                      <span>{t.assigneeNames ?? t.assigneeName} · {t.progress}% · {t.statusName}</span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
            <section className="review-section">
              <h4>跨版本延续排行</h4>
              {data.carryoverRanking.length === 0 ? <p className="muted">暂无跨版本延续任务。</p> : (
                <ul className="risk-list">
                  {data.carryoverRanking.slice(0, 8).map((t) => (
                    <li key={t.taskId}>
                      <strong>{t.title}</strong>
                      <span>{t.assigneeNames ?? t.assigneeName} · 第 {t.carryoverCount} 次 · {t.progress}%</span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </div>

          <p className="hint">成员任务数按“个人分配行”统计，同一多人任务会计入多位成员，因此成员任务数之和可能大于团队有效任务数。CSV 为 UTF-8 BOM 编码，可直接用 Excel 打开；PNG 快照导出当前画布视口。</p>
        </div>
      )}
    </Modal>
  );
}

function Stat({ label, value, accent, danger, warn }: {
  label: string;
  value: string | number;
  accent?: boolean;
  danger?: boolean;
  warn?: boolean;
}) {
  return (
    <div className={`stat-tile${accent ? ' accent' : ''}${danger ? ' danger' : ''}${warn ? ' warn' : ''}`}>
      <strong>{value}</strong>
      <span>{label}</span>
    </div>
  );
}
