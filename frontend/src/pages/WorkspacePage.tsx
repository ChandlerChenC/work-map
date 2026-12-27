import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { useBrand } from '../brand/BrandContext';
import Logo from '../components/Logo';
import { useToast } from '../components/Toast';
import { useSse } from '../hooks/useSse';
import { useIsMobile } from '../hooks/useIsMobile';
import type {
  MemberInfo,
  TaskNode,
  TeamView,
  TodoResponse,
  TreeData,
  WorkspaceData,
} from '../types';
import { errorMessage, formatTime } from '../utils/format';
import CreateTaskModal from '../features/mindmap/CreateTaskModal';
import CreateTeamModal from '../features/mindmap/CreateTeamModal';
import MindMapCanvas, { type TaskFilter } from '../features/mindmap/MindMapCanvas';
import MobileMindMapList from '../features/mindmap/MobileMindMapList';
import NotificationCenter from '../features/mindmap/NotificationCenter';
import ReviewModal from '../features/mindmap/ReviewModal';
import TaskDrawer from '../features/mindmap/TaskDrawer';
import TeamSettingsModal from '../features/mindmap/TeamSettingsModal';
import TodosPanel from '../features/mindmap/TodosPanel';
import VersionManagerModal from '../features/mindmap/VersionManagerModal';

const filters: Array<{ key: TaskFilter; label: string }> = [
  { key: 'all', label: '全部任务' },
  { key: 'incomplete', label: '仅看未完成' },
  { key: 'blocked', label: '仅看阻塞' },
  { key: 'highlight', label: '新派 / 改派' },
  { key: 'carryover', label: '跨版本延期' },
  { key: 'deadline', label: '验收预警' },
];

function findTask(tree: TreeData | undefined | null, taskId: string): TaskNode | null {
  if (!tree) return null;
  for (const member of tree.members) {
    const found = member.tasks.find((t) => t.id === taskId);
    if (found) return found;
  }
  return null;
}

function countTasks(tree: TreeData | undefined | null): number {
  if (!tree) return 0;
  return tree.taskCount ?? new Set(tree.members.flatMap((m) => m.tasks.map((t) => t.id))).size;
}

export default function WorkspacePage() {
  const { user, logout } = useAuth();
  const { systemTitle } = useBrand();
  const { push } = useToast();
  const navigate = useNavigate();
  const isMobile = useIsMobile();

  const [workspace, setWorkspace] = useState<WorkspaceData | null>(null);
  const [teamView, setTeamView] = useState<TeamView | null>(null);
  const [selectedTeamId, setSelectedTeamId] = useState<string | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(null);
  const [members, setMembers] = useState<MemberInfo[]>([]);
  const [initialLoading, setInitialLoading] = useState(true);
  const [viewLoading, setViewLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<TaskFilter>('all');
  const [search, setSearch] = useState('');
  const [activeTask, setActiveTask] = useState<TaskNode | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);
  const [todoStats, setTodoStats] = useState({ count: 0, blocked: 0 });

  const [showTodos, setShowTodos] = useState(false);
  const [showNotifications, setShowNotifications] = useState(false);
  const [showSettings, setShowSettings] = useState(false);
  const [showVersions, setShowVersions] = useState(false);
  const [showCreateTask, setShowCreateTask] = useState(false);
  const [showCreateTeam, setShowCreateTeam] = useState(false);
  const [review, setReview] = useState<{ id: string; name: string } | null>(null);
  const [userMenu, setUserMenu] = useState(false);
  const [banner, setBanner] = useState<string | null>(null);

  const activeTaskRef = useRef<TaskNode | null>(null);
  activeTaskRef.current = activeTask;
  const refreshTimer = useRef<number | null>(null);

  const loadVersion = useCallback(async (teamId: string, versionId: string) => {
    setViewLoading(true);
    try {
      const view = await api.get<TeamView>(`/api/mindmap/teams/${teamId}/versions/${versionId}`);
      setSelectedTeamId(teamId);
      setSelectedVersionId(versionId);
      setTeamView(view);
      setError(null);
      return view;
    } catch (err) {
      setError(errorMessage(err));
      return null;
    } finally {
      setViewLoading(false);
    }
  }, []);

  const refreshAll = useCallback(async () => {
    try {
      const ws = await api.get<WorkspaceData>('/api/mindmap/workspace');
      setWorkspace(ws);
      const currentTeam = ws.teams.find((t) => t.id === selectedTeamId)
        ?? ws.teams.find((t) => t.id === ws.workspace.defaultFocusedTeamId)
        ?? ws.teams[0];
      if (!currentTeam) {
        setTeamView(null);
        setSelectedTeamId(null);
        setSelectedVersionId(null);
        return;
      }
      setSelectedTeamId(currentTeam.id);
      const wanted = selectedVersionId && currentTeam.versions.some((v) => v.id === selectedVersionId)
        ? selectedVersionId
        : (currentTeam.activeVersionId ?? currentTeam.tree?.versionId ?? null);
      if (wanted) {
        const view = await api.get<TeamView>(
          `/api/mindmap/teams/${currentTeam.id}/versions/${wanted}`,
        );
        setTeamView(view);
        setSelectedVersionId(wanted);
      } else {
        setTeamView(currentTeam);
        setSelectedVersionId(null);
      }
      setError(null);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setRefreshKey((k) => k + 1);
    }
  }, [selectedTeamId, selectedVersionId]);

  const scheduleRefresh = useCallback(() => {
    if (refreshTimer.current) {
      window.clearTimeout(refreshTimer.current);
    }
    refreshTimer.current = window.setTimeout(() => {
      refreshAll();
    }, 450);
  }, [refreshAll]);

  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const ws = await api.get<WorkspaceData>('/api/mindmap/workspace');
        if (!alive) return;
        setWorkspace(ws);
        const preferred = ws.teams.find((t) => t.id === ws.workspace.defaultFocusedTeamId) ?? ws.teams[0];
        if (preferred) {
          setSelectedTeamId(preferred.id);
          if (preferred.tree) {
            setTeamView(preferred);
            setSelectedVersionId(preferred.tree.versionId);
          } else if (preferred.activeVersionId) {
            const view = await api.get<TeamView>(
              `/api/mindmap/teams/${preferred.id}/versions/${preferred.activeVersionId}`,
            );
            if (!alive) return;
            setTeamView(view);
            setSelectedVersionId(preferred.activeVersionId);
          } else {
            setTeamView(preferred);
            setSelectedVersionId(null);
          }
        }
      } catch (err) {
        if (alive) setError(errorMessage(err));
      } finally {
        if (alive) setInitialLoading(false);
      }
    })();
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedTeamId) {
      setMembers([]);
      return;
    }
    let alive = true;
    api.get<MemberInfo[]>(`/api/teams/${selectedTeamId}/members`)
      .then((data) => {
        if (alive) setMembers(data);
      })
      .catch(() => undefined);
    return () => {
      alive = false;
    };
  }, [selectedTeamId, refreshKey]);

  useEffect(() => {
    let alive = true;
    api.get<TodoResponse>('/api/todos/me')
      .then((res) => {
        if (alive) {
          setTodoStats({
            count: res.items.length,
            blocked: res.items.filter((t) => t.statusCategory === 'BLOCKED').length,
          });
        }
      })
      .catch(() => undefined);
    return () => {
      alive = false;
    };
  }, [refreshKey]);

  useEffect(() => {
    const current = activeTaskRef.current;
    if (!current || !teamView?.tree) return;
    const found = findTask(teamView.tree, current.id);
    setActiveTask(found);
  }, [teamView]);

  useEffect(() => {
    return () => {
      if (refreshTimer.current) window.clearTimeout(refreshTimer.current);
    };
  }, []);

  useSse((event) => {
    if (event.event === 'task_reassigned_out') {
      const data = event.data as { taskTitle?: string; toName?: string; message?: string } | null;
      if (data?.message) {
        setBanner(data.message);
      } else if (data?.taskTitle) {
        setBanner(`你的任务《${data.taskTitle}》已被管理者改派给 ${data.toName ?? '其他成员'}，无需继续跟进。`);
      }
    }
    scheduleRefresh();
  }, !!user && !initialLoading);

  const selectedTeam = useMemo(
    () => workspace?.teams.find((t) => t.id === selectedTeamId) ?? null,
    [workspace, selectedTeamId],
  );

  async function chooseTeam(teamId: string) {
    if (teamId === selectedTeamId && teamView?.tree) return;
    setActiveTask(null);
    setSelectedTeamId(teamId);
    const base = workspace?.teams.find((t) => t.id === teamId);
    if (!base) return;
    if (base.tree) {
      setTeamView(base);
      setSelectedVersionId(base.tree.versionId);
      return;
    }
    if (base.activeVersionId) {
      await loadVersion(teamId, base.activeVersionId);
    } else {
      setTeamView(base);
      setSelectedVersionId(null);
    }
  }

  async function chooseVersion(versionId: string) {
    if (!selectedTeamId) return;
    setActiveTask(null);
    await loadVersion(selectedTeamId, versionId);
  }

  async function locateTask(teamId: string, versionId: string, taskId: string) {
    setShowTodos(false);
    setShowNotifications(false);
    try {
      const view = await api.get<TeamView>(`/api/mindmap/teams/${teamId}/versions/${versionId}`);
      setSelectedTeamId(teamId);
      setSelectedVersionId(versionId);
      setTeamView(view);
      const task = findTask(view.tree, taskId);
      if (task) {
        setActiveTask(task);
      } else {
        push('该任务已不在当前可见分支中', 'error');
      }
    } catch (err) {
      push(errorMessage(err), 'error');
    }
  }

  async function onTeamCreated(teamId: string) {
    try {
      const ws = await api.get<WorkspaceData>('/api/mindmap/workspace');
      setWorkspace(ws);
      const team = ws.teams.find((t) => t.id === teamId);
      if (team) {
        setSelectedTeamId(teamId);
        setSelectedVersionId(null);
        setTeamView(team);
      }
      setRefreshKey((k) => k + 1);
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  function handleSearchEnter() {
    if (!teamView?.tree || !search.trim()) return;
    const needle = search.trim().toLowerCase();
    for (const member of teamView.tree.members) {
      const found = member.tasks.find((t) => t.title.toLowerCase().includes(needle));
      if (found) {
        setActiveTask(found);
        return;
      }
    }
    push('没有找到匹配的任务标题', 'error');
  }

  async function doLogout() {
    await logout();
    navigate('/login', { replace: true });
  }

  const manager = teamView?.myRole === 'MANAGER';
  const totalTasks = countTasks(teamView?.tree);
  const unreadTotal = workspace?.workspace.unreadNotificationCount ?? 0;

  if (initialLoading) {
    return (
      <div className="splash">
        <div className="splash-logo"><span>W</span></div>
        <div className="splash-text">正在加载工作空间…</div>
      </div>
    );
  }

  return (
    <div className="workspace">
      <header className="app-header">
        <div className="app-header-left">
          <Logo compact />
          <nav className="team-tabs">
            {workspace?.teams.map((team) => (
              <button
                key={team.id}
                type="button"
                className={`team-tab${team.id === selectedTeamId ? ' active' : ''}`}
                onClick={() => chooseTeam(team.id)}
              >
                <span className="team-tab-name">{team.name}</span>
                <span className={`team-tab-role ${team.myRole === 'MANAGER' ? 'manager' : ''}`}>
                  {team.myRole === 'MANAGER' ? '团队主管' : '开发'}
                </span>
                {team.unreadCount > 0 && <span className="unread-dot small" />}
              </button>
            ))}
            {workspace?.workspace.canCreateTeam && (
              <button type="button" className="team-tab-add" title="创建团队" onClick={() => setShowCreateTeam(true)}>
                +
              </button>
            )}
          </nav>
        </div>
        <div className="app-header-right">
          <button
            type="button"
            className="header-action"
            onClick={() => {
              setShowTodos(true);
              setShowNotifications(false);
            }}
          >
            我的待办
            {todoStats.count > 0 && (
              <span className={`header-badge${todoStats.blocked > 0 ? ' danger' : ''}`}>{todoStats.count}</span>
            )}
          </button>
          <button
            type="button"
            className="header-action bell"
            onClick={() => {
              setShowNotifications((v) => !v);
              setShowTodos(false);
            }}
            aria-label="通知中心"
          >
            <span className="bell-icon">◔</span>
            {unreadTotal > 0 && <span className="header-badge danger">{unreadTotal}</span>}
          </button>
          <div className="user-chip-wrap">
            <button type="button" className="user-chip" onClick={() => setUserMenu((v) => !v)}>
              <span className="avatar tiny">{user?.displayName?.slice(0, 1)}</span>
              <span>{user?.displayName}</span>
              <span className="chevron">▾</span>
            </button>
            {userMenu && (
              <>
                <div className="menu-scrim" onClick={() => setUserMenu(false)} />
                <div className="user-menu">
                  <div className="user-menu-head">
                    <strong>{user?.displayName}</strong>
                    <span>@{user?.username}</span>
                  </div>
                  <Link to="/change-password" onClick={() => setUserMenu(false)}>修改密码</Link>
                  <button type="button" onClick={doLogout}>退出登录</button>
                </div>
              </>
            )}
          </div>
        </div>
      </header>

      {error && (
        <div className="global-error">
          {error}
          <button type="button" className="btn btn-sm" onClick={refreshAll}>重试</button>
        </div>
      )}

      <main className="workspace-main">
        {workspace && workspace.teams.length === 0 ? (
          <div className="empty-hero">
            <div className="empty-hero-art">
              <span>W</span>
            </div>
            <h1>创建你的第一个团队</h1>
            <p>团队是 {systemTitle} 的协作单元。创建后可邀请成员、划分版本，并以思维导图的方式分配与追踪任务。</p>
            {workspace?.workspace.canCreateTeam ? (
              <button type="button" className="btn btn-primary" onClick={() => setShowCreateTeam(true)}>
                创建团队
              </button>
            ) : (
              <span className="muted">当前账号为普通员工，不能自主建队；请联系管理员或团队主管将你拉入团队</span>
            )}
            <span className="muted">也可以等待团队主管将你拉入团队</span>
          </div>
        ) : (
          <>
            <section className="workspace-toolbar">
              <div className="toolbar-left">
                <div className="team-heading">
                  <h2>{teamView?.name ?? selectedTeam?.name ?? '工作空间'}</h2>
                  {teamView && (
                    <span className={`role-chip ${manager ? 'manager' : ''}`}>
                      {manager ? '团队管理者' : '开发者'}
                    </span>
                  )}
                  {teamView?.status === 'ARCHIVED' && <span className="badge badge-archive">团队已归档</span>}
                </div>
                {teamView && (
                  <div className="summary-chips">
                    <span className="summary-chip">平均进度 <strong>{teamView.summary.avgProgress}%</strong></span>
                    <span className="summary-chip">有效任务 <strong>{teamView.summary.effectiveTasks}</strong></span>
                    {teamView.summary.blockedTasks > 0 && (
                      <span className="summary-chip danger">阻塞 <strong>{teamView.summary.blockedTasks}</strong></span>
                    )}
                    {teamView.summary.carryoverWarningCount > 0 && (
                      <span className="summary-chip warn">延期预警 <strong>{teamView.summary.carryoverWarningCount}</strong></span>
                    )}
                  </div>
                )}
              </div>

              <div className="toolbar-middle">
                {teamView && teamView.versions.length > 0 && (
                  <label className="version-select">
                    <span>版本</span>
                    <select
                      value={selectedVersionId ?? teamView.activeVersionId ?? ''}
                      onChange={(e) => chooseVersion(e.target.value)}
                    >
                      {teamView.versions.map((v) => (
                        <option key={v.id} value={v.id}>
                          {v.name}{v.isDefault ? ' · 默认' : ''}{v.status === 'ARCHIVED' ? ' · 已归档' : ''}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                <div className="filter-chips">
                  {filters.map((f) => (
                    <button
                      key={f.key}
                      type="button"
                      className={filter === f.key ? 'active' : ''}
                      onClick={() => setFilter(f.key)}
                    >
                      {f.label}
                    </button>
                  ))}
                </div>
                <input
                  className="search-input"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') handleSearchEnter();
                  }}
                  placeholder="搜索任务标题，回车定位"
                />
              </div>

              <div className="toolbar-right">
                {teamView?.tree && (
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    onClick={() => setReview({ id: teamView.tree!.versionId, name: teamView.tree!.versionName })}
                  >
                    版本复盘
                  </button>
                )}
                {manager && teamView && (
                  <>
                    <button type="button" className="btn btn-ghost btn-sm" onClick={() => setShowVersions(true)}>
                      版本管理
                    </button>
                    <button type="button" className="btn btn-ghost btn-sm" onClick={() => setShowSettings(true)}>
                      团队设置
                    </button>
                    {teamView.tree && (
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={!teamView.permissions.canAssignTask}
                        onClick={() => setShowCreateTask(true)}
                      >
                        + 新建任务
                      </button>
                    )}
                  </>
                )}
              </div>
            </section>

            <section className="canvas-shell">
              {banner && (
                <div className="reassign-banner">
                  <span className="reassign-banner-icon">!</span>
                  <p>{banner}</p>
                  <button
                    type="button"
                    className="btn btn-sm"
                    onClick={() => {
                      setShowNotifications(true);
                      setBanner(null);
                    }}
                  >
                    查看通知
                  </button>
                  <button type="button" className="icon-button" onClick={() => setBanner(null)} aria-label="关闭">
                    ×
                  </button>
                </div>
              )}

              {viewLoading && <div className="canvas-loading"><span className="spinner" />加载版本数据…</div>}

              {teamView && teamView.tree ? (
                <>
                  {isMobile ? (
                    <MobileMindMapList
                      team={teamView}
                      tree={teamView.tree}
                      filter={filter}
                      search={search}
                      onTaskClick={(task) => setActiveTask(task)}
                    />
                  ) : (
                    <MindMapCanvas
                      team={teamView}
                      tree={teamView.tree}
                      filter={filter}
                      search={search}
                      selectedTaskId={activeTask?.id}
                      onTaskClick={(task) => setActiveTask(task)}
                    />
                  )}
                  {totalTasks === 0 && (
                    <div className="canvas-empty-hint">
                      <strong>当前版本还没有任务</strong>
                      <p>{manager ? '点击右上角「新建任务」分配第一项工作。' : '等待团队管理者为你分配任务。'}</p>
                      {manager && (
                        <button type="button" className="btn btn-primary btn-sm" onClick={() => setShowCreateTask(true)}>
                          新建任务
                        </button>
                      )}
                    </div>
                  )}
                  {teamView.tree.members.every((m) => m.tasks.length === 0) && !manager && (
                    <div className="canvas-empty-hint">
                      <strong>你在这个版本下还没有任务</strong>
                      <p>新任务分配后，节点会在导图中自动亮起并提醒你。</p>
                    </div>
                  )}
                </>
              ) : (
                <div className="canvas-empty">
                  <div className="state-icon">◔</div>
                  <strong>团队尚未建立版本</strong>
                  <p>版本承载一个迭代周期内的任务。创建首个默认版本后即可开始分配任务。</p>
                  {manager ? (
                    <button type="button" className="btn btn-primary" onClick={() => setShowVersions(true)}>
                      创建首个版本
                    </button>
                  ) : (
                    <span className="muted">等待团队管理者创建首个版本</span>
                  )}
                </div>
              )}
            </section>
          </>
        )}
      </main>

      {showTodos && (
        <TodosPanel
          onClose={() => setShowTodos(false)}
          refreshKey={refreshKey}
          onLocate={(task) => locateTask(task.teamId, task.versionId, task.id)}
        />
      )}

      {showNotifications && (
        <NotificationCenter
          onClose={() => setShowNotifications(false)}
          refreshKey={refreshKey}
          unreadCount={unreadTotal}
          onChanged={refreshAll}
          onLocate={(info) => locateTask(info.teamId, info.versionId, info.taskId)}
        />
      )}

      {showCreateTeam && (
        <CreateTeamModal onClose={() => setShowCreateTeam(false)} onCreated={onTeamCreated} />
      )}

      {showSettings && teamView && (
        <TeamSettingsModal
          team={teamView}
          onClose={() => setShowSettings(false)}
          onChanged={refreshAll}
        />
      )}

      {showVersions && teamView && (
        <VersionManagerModal
          team={teamView}
          members={members}
          onClose={() => setShowVersions(false)}
          onChanged={refreshAll}
          onOpenReview={(id, name) => {
            setShowVersions(false);
            setReview({ id, name });
          }}
          onVersionCreated={(id) => {
            setShowVersions(false);
            if (teamView) loadVersion(teamView.id, id);
          }}
        />
      )}

      {showCreateTask && teamView && teamView.tree && (
        <CreateTaskModal
          team={teamView}
          versionId={teamView.tree.versionId}
          members={members}
          onClose={() => setShowCreateTask(false)}
          onCreated={refreshAll}
        />
      )}

      {review && teamView && (
        <ReviewModal
          team={teamView}
          versionId={review.id}
          versionName={review.name}
          onClose={() => setReview(null)}
        />
      )}

      {activeTask && teamView && (
        <TaskDrawer
          task={activeTask}
          team={teamView}
          members={members}
          onClose={() => setActiveTask(null)}
          onChanged={refreshAll}
          onRead={refreshAll}
          onNavigateVersion={(versionId, taskId) => locateTask(teamView.id, versionId, taskId)}
        />
      )}
    </div>
  );
}