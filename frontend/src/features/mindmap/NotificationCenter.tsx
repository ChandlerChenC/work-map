import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { api } from '../../api/client';
import type { NotificationItem } from '../../types';
import { errorMessage, eventTypeLabel, formatTime } from '../../utils/format';

export default function NotificationCenter({
  onClose,
  refreshKey,
  unreadCount,
  onChanged,
  onLocate,
}: {
  onClose: () => void;
  refreshKey: number;
  unreadCount: number;
  onChanged: () => void;
  onLocate: (info: { teamId: string; versionId: string; taskId: string }) => void;
}) {
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function load() {
    setLoading(true);
    try {
      const res = await api.get<{ items: NotificationItem[]; unreadCount: number }>('/api/notifications?limit=60');
      setItems(res.items);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [refreshKey]);

  async function markAll() {
    setBusy(true);
    try {
      await api.post('/api/notifications/read', { all: true });
      await load();
      onChanged();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function openItem(item: NotificationItem) {
    try {
      if (!item.isRead) {
        await api.post('/api/notifications/read', { ids: [item.id] });
        onChanged();
      }
      if (item.teamId && item.versionId && item.taskId && item.eventType !== 'TASK_REASSIGNED_OUT') {
        onLocate({ teamId: item.teamId, versionId: item.versionId, taskId: item.taskId });
        onClose();
      } else {
        onClose();
      }
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return createPortal(
    <div className="popover-scrim" onMouseDown={onClose}>
      <div className="notification-panel" onMouseDown={(e) => e.stopPropagation()}>
        <header className="notification-head">
          <div>
            <strong>通知中心</strong>
            <span className="muted">{unreadCount} 条未读</span>
          </div>
          <button type="button" className="btn btn-ghost btn-sm" disabled={busy || unreadCount === 0} onClick={markAll}>
            全部已读
          </button>
        </header>
        <div className="notification-list">
          {loading && <div className="notification-empty muted">加载通知中…</div>}
          {!loading && items.length === 0 && <div className="notification-empty muted">暂无通知</div>}
          {items.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`notification-item${item.isRead ? '' : ' unread'}`}
              onClick={() => openItem(item)}
            >
              <div className="notification-item-head">
                <span className={`notification-type type-${item.eventType}`}>
                  {eventTypeLabel[item.eventType] ?? item.eventType}
                </span>
                <time>{formatTime(item.createdAt)}</time>
                {!item.isRead && <span className="unread-dot small" />}
              </div>
              <p>{item.title}</p>
              {(item.teamName || item.versionName) && (
                <span className="notification-meta">
                  {item.teamName}{item.versionName ? ` · ${item.versionName}` : ''}
                </span>
              )}
            </button>
          ))}
        </div>
        {error && <div className="form-error notification-error">{error}</div>}
      </div>
    </div>,
    document.body,
  );
}