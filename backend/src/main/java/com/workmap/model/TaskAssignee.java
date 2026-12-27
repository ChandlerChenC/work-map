package com.workmap.model;

/** task_assignees 物理行。 */
public record TaskAssignee(
        String id,
        String taskId,
        String userId,
        int progress,
        int initialProgress,
        String statusId,
        int lockVersion,
        String assignedAt,
        String leftAt,
        String createdAt,
        String updatedAt
) {
}