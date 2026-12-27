import { useEffect, useState } from 'react';
import { api } from '../../api/client';
import { actionLabel, errorMessage, formatDateTime } from '../../utils/format';

interface AuditItem {
  id: string;
  actorName: string;
  action: string;
  targetType: string;
  targetLabel: string;
  targetId: string;
  detailJson: string;
  ipAddress: string;
  createdAt: string;
}

export default function AdminAudit() {
  const [items, setItems] = useState<AuditItem[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [size] = useState(50);
  const [keyword, setKeyword] = useState('');
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<string | null>(null);

  async function load(targetPage = page) {
    setLoading(true);
    try {
      const res = await api.get<{ items: AuditItem[]; total: number }>(
        `/api/admin/audit-logs?page=${targetPage}&size=${size}&keyword=${encodeURIComponent(search)}`,
      );
      setItems(res.items);
      setTotal(res.total);
      setPage(targetPage);
      setError(null);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load(1);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const pages = Math.max(1, Math.ceil(total / size));

  return (
    <section className="admin-page">
      <header className="page-head">
        <div>
          <h1>审计日志</h1>
          <p>只追加、不可篡改的运维审计账本，用于管理员多人交接时的责任溯源。</p>
        </div>
        <div className="page-head-actions">
          <input
            className="search-input"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                setSearch(keyword);
                load(1);
              }
            }}
            placeholder="搜索动作 / 对象 / 操作者"
          />
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => { setSearch(keyword); load(1); }}>
            检索
          </button>
        </div>
      </header>

      {error && <div className="global-error">{error}</div>}

      <div className="card">
        <div className="card-head">
          <h3>运维操作记录</h3>
          <span className="muted">共 {total} 条</span>
        </div>
        <div className="table-wrap">
          <table className="data-table audit-table">
            <thead>
              <tr>
                <th>时间</th><th>操作者</th><th>动作</th><th>对象</th><th>来源 IP</th><th></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <AuditRow
                  key={item.id}
                  item={item}
                  open={expanded === item.id}
                  onToggle={() => setExpanded(expanded === item.id ? null : item.id)}
                />
              ))}
              {!loading && items.length === 0 && (
                <tr><td colSpan={6} className="muted">没有找到审计记录</td></tr>
              )}
            </tbody>
          </table>
        </div>
        <div className="pagination">
          <button type="button" className="btn btn-ghost btn-sm" disabled={page <= 1} onClick={() => load(page - 1)}>上一页</button>
          <span>第 {page} / {pages} 页</span>
          <button type="button" className="btn btn-ghost btn-sm" disabled={page >= pages} onClick={() => load(page + 1)}>下一页</button>
        </div>
      </div>
    </section>
  );
}

function AuditRow({ item, open, onToggle }: { item: AuditItem; open: boolean; onToggle: () => void }) {
  return (
    <>
      <tr className={open ? 'expanded' : ''}>
        <td className="muted">{formatDateTime(item.createdAt)}</td>
        <td>{item.actorName}</td>
        <td><span className="audit-action">{actionLabel[item.action] ?? item.action}</span></td>
        <td>
          <span>{item.targetLabel ?? item.targetId ?? '—'}</span>
          {item.targetType && <span className="muted"> · {item.targetType}</span>}
        </td>
        <td><code>{item.ipAddress ?? '—'}</code></td>
        <td>
          <button type="button" className="btn btn-ghost btn-sm" onClick={onToggle}>
            {open ? '收起' : '详情'}
          </button>
        </td>
      </tr>
      {open && (
        <tr className="audit-detail-row">
          <td colSpan={6}>
            <div className="audit-detail">
              <div><span>记录 ID</span><code>{item.id}</code></div>
              <div><span>动作码</span><code>{item.action}</code></div>
              <div><span>目标 ID</span><code>{item.targetId ?? '—'}</code></div>
              <pre>{prettyJson(item.detailJson)}</pre>
            </div>
          </td>
        </tr>
      )}
    </>
  );
}

function prettyJson(value: string | null | undefined) {
  if (!value) return '无变更明细';
  try {
    return JSON.stringify(JSON.parse(value), null, 2);
  } catch {
    return value;
  }
}