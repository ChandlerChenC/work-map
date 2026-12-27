import { useCallback, useEffect, useMemo, useState } from 'react';
import type { MouseEvent } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  Handle,
  Position,
  ReactFlow,
  ReactFlowProvider,
  useReactFlow,
  type Edge,
  type Node,
  type NodeProps,
} from '@xyflow/react';
import type { MemberNode, TaskNode, TeamView, TreeData, VersionInfo } from '../../types';
import { deadlineClass, taskDeadlineLabel, taskDeadlineState } from '../../utils/deadline';

export type TaskFilter = 'all' | 'incomplete' | 'blocked' | 'highlight' | 'carryover' | 'deadline';

type VersionData = { kind: 'version'; team: TeamView; version: VersionInfo; tree: TreeData };
type MemberData = { kind: 'member'; member: MemberNode; team: TeamView };
type TaskData = { kind: 'task'; task: TaskNode; dimmed: boolean; selected: boolean };
type CapsuleData = { kind: 'capsule'; memberKey: string; cancelled: number; expanded: boolean; onToggle: () => void };
export type FlowNodeData = VersionData | MemberData | TaskData | CapsuleData;

const TASK_X = 600;
const MEMBER_X = 300;
const TASK_GAP = 158;
const MEMBER_GAP = 32;

export function matchesTaskFilter(task: TaskNode, filter: TaskFilter, search: string) {
  const lower = search.trim().toLowerCase();
  if (lower && !task.title.toLowerCase().includes(lower)) {
    return false;
  }
  switch (filter) {
    case 'incomplete':
      return task.statusCategory !== 'DONE' && task.statusCategory !== 'CANCELLED';
    case 'blocked':
      return task.isBlocked || task.statusCategory === 'BLOCKED';
    case 'highlight':
      return !!task.hasUnread;
    case 'carryover':
      return task.carryoverCount >= 2 && task.statusCategory !== 'DONE' && task.statusCategory !== 'CANCELLED';
    case 'deadline': {
      const state = taskDeadlineState(task);
      return !!task.acceptanceAt && state !== 'NORMAL' && state !== 'NONE';
    }
    default:
      return true;
  }
}

function layout(team: TeamView, tree: TreeData, filter: TaskFilter, search: string,
                selectedTaskId: string | null | undefined, expandedMembers: Set<string>,
                onToggleMember: (key: string) => void) {
  const nodes: Node<FlowNodeData>[] = [];
  const edges: Edge[] = [];

  nodes.push({
    id: 'version',
    type: 'version',
    position: { x: 0, y: 0 },
    data: {
      kind: 'version', team, tree, version: {
        id: tree.versionId,
        name: tree.versionName,
        isDefault: team.activeVersionId === tree.versionId,
        status: tree.status,
        lockVersion: 0,
        createdAt: '',
      },
    },
    className: 'flow-node flow-node-version',
    draggable: false,
    selectable: false,
  });

  const collapsing = filter === 'all' && !search.trim();
  let cursor = 0;
  const blocks: Array<{
    member: MemberNode;
    memberKey: string;
    memberY: number;
    tasks: Array<{ task: TaskNode; y: number }>;
    capsule: { cancelled: number; expanded: boolean; y: number; hiddenCount: number } | null;
  }> = [];

  for (const member of tree.members) {
    const memberKey = `${member.userId}${member.isLeft ? '-left' : ''}`;
    const cancelled = member.tasks.filter((t) => t.statusCategory === 'CANCELLED').length;
    const expanded = expandedMembers.has(memberKey);
    const collapsed = collapsing && cancelled > 0 && !expanded;
    const renderedTasks = collapsed
      ? member.tasks.filter((t) => t.statusCategory !== 'CANCELLED')
      : member.tasks;
    const hiddenCount = collapsed ? member.tasks.length - renderedTasks.length : 0;
    const taskCount = renderedTasks.length;
    const taskHeight = taskCount === 0 ? 0 : (taskCount - 1) * TASK_GAP + 138;
    const showCapsule = collapsing && cancelled > 0;
    const capsuleSpace = showCapsule ? 46 : 0;
    const height = taskCount === 0 && showCapsule ? 172 : Math.max(124, taskHeight + capsuleSpace);
    const memberY = taskCount === 0 && showCapsule ? cursor + 20 : cursor + height / 2 - 46;
    const capsuleY = cursor + (taskCount === 0 ? 112 : (taskCount - 1) * TASK_GAP + 148);
    blocks.push({
      member,
      memberKey,
      memberY,
      tasks: renderedTasks.map((task, index) => ({ task, y: cursor + index * TASK_GAP })),
      capsule: showCapsule ? { cancelled, expanded, y: capsuleY, hiddenCount } : null,
    });
    cursor += height + MEMBER_GAP;
  }

  const totalHeight = Math.max(cursor - MEMBER_GAP, 200);
  const centerY = totalHeight / 2;
  nodes[0].position = { x: 0, y: centerY - 66 };

  for (const block of blocks) {
    const { member, memberKey } = block;
    nodes.push({
      id: `member:${memberKey}`,
      type: 'member',
      position: { x: MEMBER_X, y: block.memberY },
      data: { kind: 'member', member, team },
      className: `flow-node flow-node-member${member.isLeft ? ' is-left' : ''}${member.isSelf ? ' is-self' : ''}`,
      draggable: false,
      selectable: false,
    });
    edges.push({
      id: `e-ver-${memberKey}`,
      source: 'version',
      target: `member:${memberKey}`,
      type: 'smoothstep',
      className: 'flow-edge flow-edge-main',
    });
    for (const { task, y } of block.tasks) {
      const dimmed = !matchesTaskFilter(task, filter, search);
      const id = `task:${memberKey}:${task.id}`;
      nodes.push({
        id,
        type: 'task',
        position: { x: TASK_X, y },
        data: { kind: 'task', task, dimmed, selected: task.id === selectedTaskId },
        className: `flow-node flow-node-task${dimmed ? ' is-dimmed' : ''}${task.isBlocked ? ' is-blocked' : ''}${task.id === selectedTaskId ? ' is-selected' : ''}`,
        draggable: false,
        selectable: false,
      });
      edges.push({
        id: `e-${memberKey}-${task.id}`,
        source: `member:${memberKey}`,
        target: id,
        type: 'smoothstep',
        className: `flow-edge ${dimmed ? 'flow-edge-dimmed' : ''}`,
      });
    }
    if (block.capsule) {
      const capsuleId = `capsule:${memberKey}`;
      nodes.push({
        id: capsuleId,
        type: 'capsule',
        position: { x: TASK_X + 16, y: block.capsule.y },
        data: {
          kind: 'capsule', memberKey, cancelled: block.capsule.cancelled,
          expanded: block.capsule.expanded,
          onToggle: () => onToggleMember(memberKey),
        },
        className: 'flow-node flow-node-capsule',
        draggable: false,
        selectable: false,
      });
      edges.push({
        id: `e-caps-${memberKey}`,
        source: `member:${memberKey}`,
        target: capsuleId,
        type: 'smoothstep',
        className: `flow-edge ${block.capsule.hiddenCount === 0 ? '' : 'flow-edge-main'}`,
      });
    }
  }

  return { nodes, edges };
}

function VersionNodeView({ data }: NodeProps) {
  const d = data as FlowNodeData;
  if (d.kind !== 'version') return null;
  const { version, tree, team } = d;
  const taskCount = tree.taskCount ?? new Set(tree.members.flatMap((m) => m.tasks.map((t) => t.id))).size;
  const hasUnread = tree.members.some((m) => m.tasks.some((t) => t.hasUnread));
  return (
    <div className={`node-version${version.status === 'ARCHIVED' ? ' archived' : ''}`}>
      <Handle type="target" position={Position.Left} className="flow-handle" />
      <Handle type="source" position={Position.Right} className="flow-handle" />
      <div className="node-version-badges">
        {version.isDefault && <span className="badge badge-default">默认版本</span>}
        {version.status === 'ARCHIVED' && <span className="badge badge-archive">已归档</span>}
        {tree.layoutMode === 'FLAT_SELF' && <span className="badge badge-soft">我的任务</span>}
        {hasUnread && <span className="unread-dot" style={{ marginLeft: 'auto' }} />}
      </div>
      <strong className="node-version-name">{version.name}</strong>
      <div className="node-version-meta">
        <span>{tree.members.length} 位成员</span>
        <span>{taskCount} 个任务</span>
      </div>
      <div className="node-version-foot">
        {team.activeVersionId === version.id ? '当前默认版本' : version.status === 'ARCHIVED' ? '历史只读快照' : '可切换版本'}
      </div>
    </div>
  );
}

function MemberNodeView({ data }: NodeProps) {
  const d = data as FlowNodeData;
  if (d.kind !== 'member') return null;
  const m = d.member;
  return (
    <div className="node-member">
      <Handle type="target" position={Position.Left} className="flow-handle" />
      <Handle type="source" position={Position.Right} className="flow-handle" />
      <div className="node-member-avatar" style={{ background: avatarColor(m.name) }}>{m.name.slice(0, 1)}</div>
      <div className="node-member-main">
        <div className="node-member-title">
          <strong>{m.name}</strong>
          {m.isSelf && <span className="chip chip-self">我</span>}
          {m.isLeft && <span className="chip chip-left">已退组</span>}
          {m.role === 'MANAGER' && <span className="chip chip-manager">团队主管</span>}
        </div>
        <div className="node-member-progress">
          <div className="mini-bar"><i style={{ width: `${m.avgProgress}%` }} /></div>
          <span>{m.avgProgress}%</span>
        </div>
        <div className="node-member-count">任务 {m.taskCount}</div>
      </div>
    </div>
  );
}

function TaskNodeView({ data }: NodeProps) {
  const d = data as FlowNodeData;
  if (d.kind !== 'task') return null;
  const { task, selected } = d;
  const dimmed = d.dimmed;
  const carryFrom = task.carryover?.from;
  const carryTo = task.carryover?.to;
  const collaboration = (task.assigneeCount ?? 1) > 1;
  const deadlineBorder = task.deadlineColor === 'deep-red' ? '#7f1d1d'
    : task.deadlineColor === 'red' ? '#dc2626'
      : task.deadlineColor === 'amber' ? '#d97706'
        : undefined;
  return (
    <div
      className={`node-task${selected ? ' selected' : ''}${dimmed ? ' dimmed' : ''} ${deadlineClass(task.deadlineState)}`}
      style={{ borderColor: deadlineBorder ?? (task.isBlocked ? '#ef4444' : undefined) }}
    >
      <Handle type="target" position={Position.Left} className="flow-handle" />
      <span className="node-task-statusbar" style={{ background: task.statusColor }} />
      <div className="node-task-head">
        <span className="status-pill" style={{ color: task.statusColor, background: `${task.statusColor}18` }}>
          <i style={{ background: task.statusColor }} />
          {task.statusName}
        </span>
        <div className="node-task-badges">
          {task.acceptanceAt && (
            <span className={`badge deadline-badge ${deadlineClass(task.deadlineState)}`} title={task.acceptanceAt}>
              {taskDeadlineLabel(task)}
            </span>
          )}
          {(task.extensionCount ?? 0) > 0 && (
            <span className="badge badge-warn">延期 {task.extensionCount} 次</span>
          )}
          {collaboration && (
            <span className="badge badge-collab">
              协同 {task.completedAssigneeCount ?? 0}/{task.assigneeCount}
            </span>
          )}
          {task.hasUnread && <span className="badge badge-new">{task.highlightTag === 'REASSIGNED_IN' ? '改派转入' : '新派'}</span>}
          {task.isBlocked && <span className="badge badge-blocked">阻塞</span>}
          {task.carryoverCount >= 2 && task.statusCategory !== 'DONE' && task.statusCategory !== 'CANCELLED' && (
            <span className="badge badge-warn">第 {task.carryoverCount} 次结转</span>
          )}
          {task.hasUnread && <span className="unread-dot" />}
        </div>
      </div>
      <strong className="node-task-title">{task.title}</strong>
      <div className="node-task-progress">
        <div className="progress-track">
          <i style={{ width: `${task.progress}%`, background: task.statusColor }} />
        </div>
        <span>{task.progress}%</span>
      </div>
      {task.latestNote && (
        <div className="node-task-note" title={task.latestNote}>
          <span>{task.latestNoteType === 'SYSTEM' ? '系统' : task.latestNoteAuthor ?? '备注'}：</span>
          {task.latestNote}
        </div>
      )}
      <div className="node-task-foot">
        <span>{task.assigneeName}</span>
        <span className="node-task-meta">
          {task.notesCount > 0 && <span>备注 {task.notesCount}</span>}
          {task.carryoverStatus === 'CARRIED_OVER' && <span className="carry-chip">已延续至 {carryTo?.versionName ?? '新版本'}</span>}
          {carryFrom && <span className="carry-chip">延续自 {carryFrom.versionName}</span>}
          {task.statusCategory === 'CANCELLED' && <span>已取消</span>}
        </span>
      </div>
    </div>
  );
}

function CapsuleNodeView({ data }: NodeProps) {
  const d = data as FlowNodeData;
  if (d.kind !== 'capsule') return null;
  return (
    <div className="node-capsule" title={d.expanded ? '点击收起已取消任务' : '点击展开已取消任务'}>
      <span>已取消 {d.cancelled}</span>
      <em>{d.expanded ? '收起' : '展开'}</em>
    </div>
  );
}

const nodeTypes = {
  version: VersionNodeView,
  member: MemberNodeView,
  task: TaskNodeView,
  capsule: CapsuleNodeView,
};

function avatarColor(name: string) {
  const palette = ['#6366f1', '#0ea5e9', '#10b981', '#f59e0b', '#ec4899', '#8b5cf6', '#14b8a6'];
  let hash = 0;
  for (let i = 0; i < name.length; i++) hash = (hash * 31 + name.charCodeAt(i)) >>> 0;
  return palette[hash % palette.length];
}

function CanvasInner({
  team,
  tree,
  filter,
  search,
  selectedTaskId,
  onTaskClick,
}: {
  team: TeamView;
  tree: TreeData;
  filter: TaskFilter;
  search: string;
  selectedTaskId?: string | null;
  onTaskClick: (task: TaskNode) => void;
}) {
  const { fitView } = useReactFlow();
  const [expandedMembers, setExpandedMembers] = useState<Set<string>>(new Set());
  const toggleMember = useCallback((key: string) => {
    setExpandedMembers((prev) => {
      const next = new Set(prev);
      if (next.has(key)) next.delete(key); else next.add(key);
      return next;
    });
  }, []);

  useEffect(() => {
    setExpandedMembers(new Set());
  }, [team.id, tree.versionId]);

  const { nodes, edges } = useMemo(
    () => layout(team, tree, filter, search, selectedTaskId, expandedMembers, toggleMember),
    [team, tree, filter, search, selectedTaskId, expandedMembers, toggleMember],
  );

  useEffect(() => {
    const timer = window.setTimeout(() => {
      fitView({ padding: 0.16, duration: 500 });
    }, 80);
    return () => window.clearTimeout(timer);
  }, [team.id, tree.versionId, tree.status, expandedMembers, fitView]);

  useEffect(() => {
    const onResize = () => {
      window.setTimeout(() => fitView({ padding: 0.16, duration: 300 }), 120);
    };
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, [fitView]);

  const onNodeClick = (_: MouseEvent, node: Node) => {
    const d = node.data as FlowNodeData;
    if (d.kind === 'task') {
      onTaskClick(d.task);
    } else if (d.kind === 'capsule') {
      d.onToggle();
    }
  };

  return (
    <ReactFlow
      nodes={nodes}
      edges={edges}
      nodeTypes={nodeTypes}
      onNodeClick={onNodeClick}
      nodesDraggable={false}
      nodesConnectable={false}
      elementsSelectable={false}
      minZoom={0.2}
      maxZoom={2.2}
      fitView
      fitViewOptions={{ padding: 0.16 }}
      className={team.status === 'ARCHIVED' ? 'canvas-archived' : ''}
    >
      <Background variant={BackgroundVariant.Dots} gap={22} size={1.3} color="#cbd5e1" />
      <Controls showInteractive={false} position="bottom-left" />
    </ReactFlow>
  );
}

export default function MindMapCanvas(props: {
  team: TeamView;
  tree: TreeData;
  filter: TaskFilter;
  search: string;
  selectedTaskId?: string | null;
  onTaskClick: (task: TaskNode) => void;
}) {
  return (
    <ReactFlowProvider>
      <CanvasInner {...props} />
    </ReactFlowProvider>
  );
}