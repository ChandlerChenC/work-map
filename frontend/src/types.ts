export interface Me {
  id: string;
  username: string;
  displayName: string;
  avatar?: string | null;
  accountType: 'SYSTEM_ADMIN' | 'EMPLOYEE';
  accountLevel: 'SUPERVISOR' | 'EMPLOYEE';
  mustChangePassword: boolean;
  redirect: string;
}

export interface StatusDef {
  id: string;
  name: string;
  color: string;
  category: 'TODO' | 'IN_PROGRESS' | 'ON_HOLD' | 'BLOCKED' | 'DONE' | 'CANCELLED';
  sortOrder: number;
  isDefaultInitial: boolean;
  isDeleted: boolean;
  lockVersion: number;
}

export interface VersionInfo {
  id: string;
  name: string;
  isDefault: boolean;
  status: 'ACTIVE' | 'ARCHIVED';
  lockVersion: number;
  createdAt: string;
}

export interface CarryoverRef {
  versionId: string;
  versionName: string;
  taskId: string;
  title: string;
}

export interface CarryoverInfo {
  rootTaskId: string;
  status: 'ACTIVE' | 'DONE' | 'CARRIED_OVER';
  count: number;
  from: CarryoverRef | null;
  to: CarryoverRef | null;
}

export interface Permissions {
  canManageMembers?: boolean;
  canManageStatuses?: boolean;
  canCreateVersion?: boolean;
  canAssignTask?: boolean;
  canExportReview?: boolean;
  canEditProgress?: boolean;
  canAddNote?: boolean;
  canReassign?: boolean;
}

export interface TaskAssignee {
  id: string;
  taskId: string;
  userId: string;
  userName: string;
  avatar?: string | null;
  progress: number;
  initialProgress: number;
  statusId: string;
  statusName: string;
  statusColor: string;
  statusCategory: StatusDef['category'];
  lockVersion: number;
  assignedAt: string;
  leftAt?: string | null;
}

export type DeadlineState = 'NONE' | 'NORMAL' | 'DUE_SOON' | 'URGENT' | 'OVERDUE' | 'EXTENDED' | 'EXTENDED_OVERDUE';

export interface TaskDeadlineHistory {
  id: string;
  taskId: string;
  eventType: 'INITIAL_SET' | 'MANAGER_CHANGE' | 'EXTENDED';
  oldAcceptanceAt?: string | null;
  newAcceptanceAt: string;
  operatorId: string;
  operatorName: string;
  reason?: string | null;
  extensionNo?: number | null;
  createdAt: string;
}

export interface TaskNode {
  id: string;
  versionId: string;
  assigneeId: string;
  assigneeName: string;
  title: string;
  description?: string | null;
  progress: number;
  initialProgress: number;
  statusId: string;
  statusName: string;
  statusColor: string;
  statusCategory: StatusDef['category'];
  rootTaskId: string;
  prevTaskId?: string | null;
  carryoverCount: number;
  carryoverStatus: CarryoverInfo['status'];
  lockVersion: number;
  assignedAt: string;
  createdAt: string;
  updatedAt: string;
  versionName: string;
  versionStatus: 'ACTIVE' | 'ARCHIVED';
  teamId: string;
  teamName: string;
  teamStatus: 'ACTIVE' | 'ARCHIVED';
  notesCount: number;
  latestNote?: string | null;
  latestNoteAuthor?: string | null;
  latestNoteAt?: string | null;
  latestNoteType?: 'USER' | 'SYSTEM' | null;
  assignees?: TaskAssignee[];
  assigneeCount?: number;
  completedAssigneeCount?: number;
  currentAssigneeId?: string;
  overallProgress?: number;
  overallLockVersion?: number;
  overallInitialProgress?: number;
  overallStatusId?: string;
  overallStatusName?: string;
  overallStatusColor?: string;
  overallStatusCategory?: StatusDef['category'];
  allDone?: boolean;
  acceptanceAt?: string | null;
  originalAcceptanceAt?: string | null;
  acceptanceSetBy?: string | null;
  acceptanceSetAt?: string | null;
  extensionCount?: number;
  everExtended?: boolean;
  lastExtensionAt?: string | null;
  deadlineState?: DeadlineState;
  deadlineLabel?: string;
  deadlineColor?: 'muted' | 'normal' | 'amber' | 'red' | 'deep-red';
  hasUnread?: boolean;
  highlightTag?: 'NEW' | 'REASSIGNED_IN' | null;
  isBlocked?: boolean;
  permissions?: Permissions;
  carryover?: CarryoverInfo;
}

export interface MemberNode {
  userId: string;
  name: string;
  avatar?: string | null;
  role?: 'MANAGER' | 'DEVELOPER' | null;
  isLeft: boolean;
  isSelf: boolean;
  avgProgress: number;
  taskCount: number;
  tasks: TaskNode[];
}

export interface TreeData {
  versionId: string;
  versionName: string;
  status: 'ACTIVE' | 'ARCHIVED';
  layoutMode: 'BY_MEMBER' | 'FLAT_SELF';
  taskCount?: number;
  members: MemberNode[];
}

export interface TeamSummary {
  avgProgress: number;
  effectiveTasks: number;
  blockedTasks: number;
  carryoverWarningCount: number;
}

export interface TeamView {
  id: string;
  name: string;
  description?: string | null;
  status: 'ACTIVE' | 'ARCHIVED';
  myRole: 'MANAGER' | 'DEVELOPER';
  unreadCount: number;
  permissions: Permissions;
  statuses: StatusDef[];
  summary: TeamSummary;
  activeVersionId: string | null;
  versions: VersionInfo[];
  tree?: TreeData | null;
}

export interface WorkspaceData {
  workspace: {
    userId: string;
    userName: string;
    accountLevel?: 'SUPERVISOR' | 'EMPLOYEE';
    defaultFocusedTeamId: string | null;
    unreadNotificationCount: number;
    canCreateTeam: boolean;
  };
  teams: TeamView[];
}

export interface NotificationItem {
  id: string;
  teamId?: string;
  teamName?: string;
  versionId?: string;
  versionName?: string;
  taskId?: string;
  eventType: string;
  title: string;
  isRead: boolean;
  createdAt: string;
  payload?: Record<string, unknown> | null;
}

export interface TodoResponse {
  items: TaskNode[];
  unreadNotificationCount: number;
}

export interface MemberInfo {
  userId: string;
  username: string;
  displayName: string;
  avatar?: string | null;
  role: 'MANAGER' | 'DEVELOPER';
  joinedAt: string;
  accountStatus: string;
}

export interface TaskNote {
  id: string;
  taskId: string;
  authorId: string;
  authorName: string;
  content: string;
  progressSnapshot?: number | null;
  statusNameSnapshot?: string | null;
  noteType: 'USER' | 'SYSTEM';
  createdAt: string;
  versionId: string;
  versionName: string;
}

export interface ReviewData {
  version: { id: string; name: string; status: string; isDefault: boolean };
  team: { id: string; name: string };
  summary: {
    totalTasks: number;
    effectiveTasks: number;
    completedTasks: number;
    cancelledTasks: number;
    completionRate: number;
    avgProgress: number;
    blockedTasks: number;
    carryoverWarningCount: number;
  };
  byStatus: { statusId: string; name: string; color: string; category: string; count: number }[];
  members: {
    userId: string;
    name: string;
    taskCount: number;
    doneCount: number;
    avgProgress: number;
    netProgress: number;
    blockedCount: number;
  }[];
  blockedTaskList: { taskId: string; title: string; assigneeName: string; assigneeNames?: string; progress: number; statusName: string; carryoverCount: number }[];
  carryoverRanking: { taskId: string; title: string; assigneeName: string; assigneeNames?: string; carryoverCount: number; progress: number; statusName: string }[];
  generatedAt: string;
}