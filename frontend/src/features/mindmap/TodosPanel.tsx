import { useEffect, useMemo, useState } from 'react';
import { api } from '../../api/client';
import type { TaskNode, TodoResponse } from '../../types';
import { categoryLabel, errorMessage } from '../../utils/format';
import { deadlineClass, taskDeadlineLabel } from '../../utils/deadline';
import { Drawer } from './Modal';

export default function TodosPanel({
  onClose,
  refreshKey,
  onLocate,
}: {
  onClose: () => void;
  refreshKey: number;
  onLocate: (task: TaskNode) => void;
}) {
  const [items, setItems] = useState<TaskNode[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [groupBy, setGroupBy] = useState<'team' | 'status'>('team');

  useEffect(() => {
    let alive = true;
    setLoading(true);
    api.get<TodoResponse>('/api/todos/me')
      .then((res) => {
        if (alive) setItems(res.items);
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
  }, [refreshKey]);

  const groups = useMemo(() => {
    const map = new Map<string, TaskNode[]>();
    for (const item of items) {
      const key = groupBy === 'team' ? (item.teamName || '未知团队') : (item.statusName || '未分类');
      const list = map.get(key) ?? [];
      list.push(item);
      map.set(key, list);
    }
    return Array.from(map.entries());
  }, [items, groupBy]);

  return (
    <Drawer
      title="我的待办"
      subtitle="跨团队聚合当前默认版本下分配给你的未完成任务"
      onClose={onClose}
      footer={<button type="button" className="btn btn-ghost btn-block" onClick={onClose}>关闭</button>}
    >
      <div className="todos-toolbar">
        <div className="segmented">
          <button type="button" className={groupBy === 'team' ? 'active' : ''} onClick={() => setGroupBy('team')}>按团队</button>
          <button type="button" className={groupBy === 'status' ? 'active' : ''} onClick={() => setGroupBy('status')}>按状态</button>
        </div>
        <span className="muted">共 {items.length} 项</span>
      </div>
      {error && <div className="form-error">{error}</div>}
      {loading && <div className="muted">加载待办中…</div>}
      {!loading && items.length === 0 && (
        <div className="empty-block">
          <div className="state-icon">✓</div>
          <strong>当前没有待办任务</strong>
          <p>你所有活跃团队的默认版本中，暂无分配给你的未完成任务。</p>
        </div>
      )}
      {!loading && groups.map(([groupName, tasks]) => (
        <section key={groupName} className="todo-group">
          <h4>{groupName} <span className="muted">{tasks.length}</span></h4>
          {tasks.map((task) => (
            <button key={task.id} type="button" className={`todo-card ${deadlineClass(task.deadlineState)}`} onClick={() => onLocate(task)}>
              <div className="todo-card-head">
                <span className="status-pill" style={{ color: task.statusColor, background: `${task.statusColor}18` }}>
                  <i style={{ background: task.statusColor }} />
                  {task.statusName}
                </span>
                <div className="todo-badges">
                  {task.acceptanceAt && (
                    <span className={`badge deadline-badge ${deadlineClass(task.deadlineState)}`}>
                      {taskDeadlineLabel(task)}
                    </span>
                  )}
                  {task.hasUnread && <span className="badge badge-new">{task.highlightTag === 'REASSIGNED_IN' ? '改派转入' : '新派'}</span>}
                  {task.isBlocked && <span className="badge badge-blocked">阻塞</span>}
                  {task.carryoverCount > 0 && <span className="badge badge-warn">跨版本 {task.carryoverCount}</span>}
                </div>
              </div>
              <strong className="todo-title">{task.title}</strong>
              <div className="todo-sub">
                <span>{task.teamName}</span>
                <span>·</span>
                <span>{task.versionName}</span>
                <span>·</span>
                <span>{categoryLabel[task.statusCategory]}</span>
              </div>
              <div className="todo-progress">
                <div className="progress-track"><i style={{ width: `${task.progress}%`, background: task.statusColor }} /></div>
                <span>{task.progress}%</span>
              </div>
              <span className="todo-locate">在导图中定位 →</span>
            </button>
          ))}
        </section>
      ))}
    </Drawer>
  );
}