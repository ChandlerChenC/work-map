package com.workmap.model;

/** 任务成员明细的展示投影。 */
public record TaskAssigneeView(
        String id,
        String taskId,
        String userId,
        String userName,
        String avatar,
        int progress,
        int initialProgress,
        String statusId,
        String statusName,
        String statusColor,
        String statusCategory,
        int lockVersion,
        String assignedAt,
        String leftAt
) {
    public boolean isActive() {
        return leftAt == null;
    }

    public boolean isDone() {
        return "DONE".equals(statusCategory);
    }

    public boolean isCancelled() {
        return "CANCELLED".equals(statusCategory);
    }
}