import type { TaskNode, TeamView, TreeData } from '../../types';
import { matchesTaskFilter, type TaskFilter } from './MindMapCanvas';
import { deadlineClass, taskDeadlineLabel } from '../../utils/deadline';

export default function MobileMindMapList({
  team,
  tree,
  filter,
  search,
  onTaskClick,
}: {
  team: TeamView;
  tree: TreeData;
  filter: TaskFilter;
  search: string;
  onTaskClick: (task: TaskNode) => void;
}) {
  const taskCount = tree.taskCount ?? new Set(tree.members.flatMap((m) => m.tasks.map((t) => t.id))).size;
  return (
    <div className="mobile-mindmap">
      <div className="mobile-version-card">
        <div className="mobile-version-title">
          <strong>{tree.versionName}</strong>
          {team.activeVersionId === tree.versionId && <span className="badge badge-default">默认版本</span>}
          {tree.status === 'ARCHIVED' && <span className="badge badge-archive">已归档</span>}
        </div>
        <span className="muted">{tree.members.length} 位成员 · {taskCount} 个任务 · {team.name}</span>
      </div>

      {tree.members.map((member) => {
        const visible = member.tasks.filter((task) => matchesTaskFilter(task, filter, search));
        return (
          <section key={`${member.userId}${member.isLeft ? '-left' : ''}`} className="mobile-member-section">
            <header className="mobile-member-head">
              <span className="avatar small">{member.name.slice(0, 1)}</span>
              <div>
                <strong>{member.name}</strong>
                <span className="muted">
                  {member.isSelf ? '我 · ' : ''}{member.role === 'MANAGER' ? '团队主管 · ' : ''}
                  {member.isLeft ? '已退组 · ' : ''}{member.taskCount} 项任务
                </span>
              </div>
              <span className="mobile-member-progress">{member.avgProgress}%</span>
            </header>
            {visible.length === 0 ? (
              <p className="muted mobile-empty">当前筛选下没有任务</p>
            ) : (
              <div className="mobile-task-list">
                {visible.map((task) => (
                  <button
                    key={`${member.userId}:${task.id}`}
                    type="button"
                    className={`mobile-task-card${task.isBlocked ? ' blocked' : ''}${task.statusCategory === 'CANCELLED' ? ' cancelled' : ''} ${deadlineClass(task.deadlineState)}`}
                    onClick={() => onTaskClick(task)}
                  >
                    <div className="mobile-task-head">
                      <span className="status-pill" style={{ color: task.statusColor, background: `${task.statusColor}18` }}>
                        <i style={{ background: task.statusColor }} />
                        {task.statusName}
                      </span>
                      <div className="mobile-task-badges">
                        {task.acceptanceAt && (
                          <span className={`badge deadline-badge ${deadlineClass(task.deadlineState)}`}>
                            {taskDeadlineLabel(task)}
                          </span>
                        )}
                        {(task.assigneeCount ?? 1) > 1 && (
                          <span className="badge badge-collab">
                            协同 {task.completedAssigneeCount ?? 0}/{task.assigneeCount}
                          </span>
                        )}
                        {task.hasUnread && <span className="badge badge-new">{task.highlightTag === 'REASSIGNED_IN' ? '改派转入' : '新派'}</span>}
                        {task.isBlocked && <span className="badge badge-blocked">阻塞</span>}
                        {task.carryoverCount >= 2 && task.statusCategory !== 'DONE' && task.statusCategory !== 'CANCELLED' && (
                          <span className="badge badge-warn">延期</span>
                        )}
                      </div>
                    </div>
                    <strong className="mobile-task-title">{task.title}</strong>
                    <div className="todo-progress">
                      <div className="progress-track"><i style={{ width: `${task.progress}%`, background: task.statusColor }} /></div>
                      <span>{task.progress}%</span>
                    </div>
                    {task.latestNote && (
                      <p className="mobile-task-note">
                        <span>{task.latestNoteType === 'SYSTEM' ? '系统' : task.latestNoteAuthor ?? '备注'}：</span>
                        {task.latestNote}
                      </p>
                    )}
                    <span className="mobile-task-locate">点击查看详情 →</span>
                  </button>
                ))}
              </div>
            )}
          </section>
        );
      })}
    </div>
  );
}