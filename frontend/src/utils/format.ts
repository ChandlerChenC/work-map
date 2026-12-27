import { ApiError } from '../api/client';

export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return error.message;
  }
  if (error instanceof Error) {
    return error.message;
  }
  return '操作失败，请稍后重试';
}

export function initials(name: string): string {
  const trimmed = (name || '').trim();
  if (!trimmed) return '?';
  return trimmed.slice(0, 1).toUpperCase();
}

export function formatTime(iso?: string | null): string {
  if (!iso) return '—';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  const diff = Date.now() - date.getTime();
  if (diff < 0) return formatDateTime(iso);
  const minutes = Math.floor(diff / 60000);
  if (minutes < 1) return '刚刚';
  if (minutes < 60) return `${minutes} 分钟前`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} 小时前`;
  const days = Math.floor(hours / 24);
  if (days === 1) return '昨天';
  if (days < 7) return `${days} 天前`;
  return date.toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' });
}

export function formatDateTime(iso?: string | null): string {
  if (!iso) return '—';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function formatBytes(bytes: number): string {
  if (!bytes || bytes < 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB'];
  let value = bytes;
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index++;
  }
  return `${value.toFixed(index === 0 ? 0 : 1)} ${units[index]}`;
}

export const categoryLabel: Record<string, string> = {
  TODO: '待开始',
  IN_PROGRESS: '进行中',
  ON_HOLD: '挂起',
  BLOCKED: '阻塞',
  DONE: '已完成',
  CANCELLED: '已取消',
};

export const eventTypeLabel: Record<string, string> = {
  TASK_ASSIGNED: '新任务',
  TASK_REASSIGNED_IN: '改派转入',
  TASK_REASSIGNED_OUT: '改派转出',
  TASK_NOTE_ADDED: '新批注',
  VERSION_CARRIED_OVER: '版本结转',
};

export const actionLabel: Record<string, string> = {
  SYSTEM_SETUP: '系统初始化',
  USER_CREATE: '创建员工',
  USER_RESET_PASSWORD: '重置密码',
  USER_DISABLE: '停用员工',
  USER_ENABLE: '启用员工',
  TEAM_CREATE: '创建团队',
  TEAM_UPDATE: '更新团队',
  TEAM_MEMBER_ADD: '拉入成员',
  TEAM_MEMBER_ROLE: '调整角色',
  TEAM_MEMBER_REMOVE: '移出成员',
  TEAM_TRANSFER_MANAGER: '移交管理者',
  TEAM_ARCHIVE: '团队归档',
  STATUS_CREATE: '新增状态',
  STATUS_UPDATE: '修改状态',
  STATUS_DELETE: '删除状态',
  VERSION_CREATE: '创建版本',
  VERSION_SET_DEFAULT: '切换默认版本',
  VERSION_STATUS: '版本状态',
  TASK_CREATE: '分配任务',
  TASK_REASSIGN: '改派任务',
  BACKUP_CREATE: '手动备份',
  BACKUP_AUTO: '自动备份',
  BACKUP_RESTORE: '数据热恢复',
  INVITE_CREATE: '生成邀请',
  INVITE_REGISTER: '邀请注册',
  TOKEN_REVOKE: '吊销令牌',
  PASSWORD_CHANGE: '修改密码',
  PASSWORD_RESET: '密码重置',
  SETTINGS_UPDATE: '修改系统配置',
};

export function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 4000);
}