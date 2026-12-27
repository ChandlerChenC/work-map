package com.workmap.model;

import java.util.List;

/** 任务及其关联展示字段的投影。 */
public record TaskView(
        String id,
        String versionId,
        String assigneeId,
        String assigneeName,
        String title,
        String description,
        int progress,
        int initialProgress,
        String statusId,
        String statusName,
        String statusColor,
        String statusCategory,
        String rootTaskId,
        String prevTaskId,
        int carryoverCount,
        String carryoverStatus,
        int lockVersion,
        String assignedAt,
        String createdBy,
        String createdAt,
        String updatedAt,
        String versionName,
        String versionStatus,
        String teamId,
        String teamName,
        String teamStatus,
        int notesCount,
        String latestNote,
        String latestNoteAuthor,
        String latestNoteAt,
        String latestNoteType,
        List<TaskAssigneeView> assignees,
        int assigneeCount,
        int completedAssigneeCount,
        String acceptanceAt,
        String originalAcceptanceAt,
        String acceptanceSetBy,
        String acceptanceSetAt,
        int extensionCount,
        boolean everExtended,
        String lastExtensionAt
) {
    public boolean isEffective() {
        return !"CANCELLED".equals(statusCategory);
    }

    public boolean isDone() {
        return "DONE".equals(statusCategory);
    }

    public boolean isCarriedOver() {
        return "CARRIED_OVER".equals(carryoverStatus);
    }

    public boolean hasAssignee(String userId) {
        return assignees != null && assignees.stream()
                .anyMatch(a -> a.isActive() && a.userId().equals(userId));
    }

    public TaskAssigneeView assignmentOf(String userId) {
        return assignees == null ? null : assignees.stream()
                .filter(a -> a.isActive() && a.userId().equals(userId))
                .findFirst().orElse(null);
    }

    public TaskView withAssignees(List<TaskAssigneeView> items) {
        List<TaskAssigneeView> active = items == null ? List.of() : items.stream()
                .filter(TaskAssigneeView::isActive).toList();
        int effectiveCount = (int) active.stream().filter(a -> !a.isCancelled()).count();
        int completed = (int) active.stream().filter(a -> !a.isCancelled() && a.isDone()).count();
        return new TaskView(id, versionId, assigneeId, assigneeName, title, description, progress,
                initialProgress, statusId, statusName, statusColor, statusCategory, rootTaskId,
                prevTaskId, carryoverCount, carryoverStatus, lockVersion, assignedAt, createdBy,
                createdAt, updatedAt, versionName, versionStatus, teamId, teamName, teamStatus,
                notesCount, latestNote, latestNoteAuthor, latestNoteAt, latestNoteType,
                active, effectiveCount, completed, acceptanceAt, originalAcceptanceAt,
                acceptanceSetBy, acceptanceSetAt, extensionCount, everExtended, lastExtensionAt);
    }
}