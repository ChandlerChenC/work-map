import type { DeadlineState, TaskNode } from '../types';

export const deadlineEventLabel: Record<string, string> = {
  INITIAL_SET: '首次设定',
  MANAGER_CHANGE: '主管调整',
  EXTENDED: '延期',
};

export function deadlineColor(state?: DeadlineState | null): string {
  switch (state) {
    case 'DUE_SOON':
      return '#d97706';
    case 'URGENT':
    case 'EXTENDED':
      return '#dc2626';
    case 'OVERDUE':
    case 'EXTENDED_OVERDUE':
      return '#7f1d1d';
    case 'NORMAL':
      return '#64748b';
    default:
      return '#94a3b8';
  }
}

export function deadlineClass(state?: DeadlineState | null): string {
  return `deadline-${(state ?? 'NONE').toLowerCase().replace(/_/g, '-')}`;
}

export function taskDeadlineState(task: TaskNode): DeadlineState {
  if (task.deadlineState) {
    return task.deadlineState;
  }
  if (!task.acceptanceAt) {
    return 'NONE';
  }
  const deadline = new Date(task.acceptanceAt).getTime();
  if (Number.isNaN(deadline)) {
    return 'NONE';
  }
  const now = Date.now();
  const minutes = Math.round((deadline - now) / 60000);
  if (minutes < 0) {
    return task.everExtended ? 'EXTENDED_OVERDUE' : 'OVERDUE';
  }
  if (task.everExtended) {
    return 'EXTENDED';
  }
  if (minutes <= 24 * 60) {
    return 'URGENT';
  }
  if (minutes <= 72 * 60) {
    return 'DUE_SOON';
  }
  return 'NORMAL';
}

export function taskDeadlineLabel(task: TaskNode): string {
  if (task.deadlineLabel) {
    return task.deadlineLabel;
  }
  const state = taskDeadlineState(task);
  if (state === 'NONE') return '未设验收';
  if (state === 'EXTENDED') return `已延期 ${task.extensionCount ?? 0} 次`;
  if (!task.acceptanceAt) return '未设验收';
  const deadline = new Date(task.acceptanceAt).getTime();
  const days = Math.ceil((deadline - Date.now()) / 86400000);
  if (state === 'EXTENDED_OVERDUE' || state === 'OVERDUE') {
    return `超期 ${Math.max(1, Math.abs(days))} 天`;
  }
  if (state === 'URGENT') return '剩余不足 24 小时';
  if (state === 'DUE_SOON') return `剩余 ${Math.max(1, days)} 天`;
  return `验收 ${new Date(task.acceptanceAt).toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' })}`;
}

export function toDateTimeLocal(iso?: string | null): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function fromDateTimeLocal(value: string): string | null {
  if (!value) return null;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return null;
  return date.toISOString();
}

export function defaultDeadlineLocal(days = 3): string {
  const date = new Date(Date.now() + days * 86400000);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function defaultExtensionLocal(current?: string | null): string {
  const base = current ? new Date(current) : new Date();
  if (Number.isNaN(base.getTime())) return defaultDeadlineLocal(7);
  const date = new Date(base.getTime() + 7 * 86400000);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}