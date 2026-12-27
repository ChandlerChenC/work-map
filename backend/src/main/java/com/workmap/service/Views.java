package com.workmap.service;

import com.workmap.model.TaskStatus;
import com.workmap.model.TaskView;
import com.workmap.model.Version;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Views {

    private Views() {
    }

    public static Map<String, Object> task(TaskView t) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", t.id());
        map.put("versionId", t.versionId());
        map.put("assigneeId", t.assigneeId());
        map.put("assigneeName", t.assigneeName());
        map.put("title", t.title());
        map.put("description", t.description());
        map.put("progress", t.progress());
        map.put("initialProgress", t.initialProgress());
        map.put("statusId", t.statusId());
        map.put("statusName", t.statusName());
        map.put("statusColor", t.statusColor());
        map.put("statusCategory", t.statusCategory());
        map.put("rootTaskId", t.rootTaskId());
        map.put("prevTaskId", t.prevTaskId());
        map.put("carryoverCount", t.carryoverCount());
        map.put("carryoverStatus", t.carryoverStatus());
        map.put("lockVersion", t.lockVersion());
        map.put("assignedAt", t.assignedAt());
        map.put("createdAt", t.createdAt());
        map.put("updatedAt", t.updatedAt());
        map.put("versionName", t.versionName());
        map.put("versionStatus", t.versionStatus());
        map.put("teamId", t.teamId());
        map.put("teamName", t.teamName());
        map.put("teamStatus", t.teamStatus());
        map.put("notesCount", t.notesCount());
        map.put("latestNote", t.latestNote());
        map.put("latestNoteAuthor", t.latestNoteAuthor());
        map.put("latestNoteAt", t.latestNoteAt());
        map.put("latestNoteType", t.latestNoteType());
        map.put("assigneeCount", t.assigneeCount());
        map.put("completedAssigneeCount", t.completedAssigneeCount());
        List<Map<String, Object>> assignees = new java.util.ArrayList<>();
        if (t.assignees() != null) {
            for (com.workmap.model.TaskAssigneeView a : t.assignees()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", a.id());
                item.put("taskId", a.taskId());
                item.put("userId", a.userId());
                item.put("userName", a.userName());
                item.put("avatar", a.avatar());
                item.put("progress", a.progress());
                item.put("initialProgress", a.initialProgress());
                item.put("statusId", a.statusId());
                item.put("statusName", a.statusName());
                item.put("statusColor", a.statusColor());
                item.put("statusCategory", a.statusCategory());
                item.put("lockVersion", a.lockVersion());
                item.put("assignedAt", a.assignedAt());
                item.put("leftAt", a.leftAt());
                assignees.add(item);
            }
        }
        map.put("assignees", assignees);
        map.put("acceptanceAt", t.acceptanceAt());
        map.put("originalAcceptanceAt", t.originalAcceptanceAt());
        map.put("acceptanceSetBy", t.acceptanceSetBy());
        map.put("acceptanceSetAt", t.acceptanceSetAt());
        map.put("extensionCount", t.extensionCount());
        map.put("everExtended", t.everExtended());
        map.put("lastExtensionAt", t.lastExtensionAt());
        DeadlineMeta deadline = deadlineMeta(t.acceptanceAt(), t.everExtended(), t.extensionCount());
        map.put("deadlineState", deadline.state());
        map.put("deadlineLabel", deadline.label());
        map.put("deadlineColor", deadline.color());
        return map;
    }

    private static DeadlineMeta deadlineMeta(String acceptanceAt, boolean everExtended, int extensionCount) {
        if (acceptanceAt == null || acceptanceAt.isBlank()) {
            return new DeadlineMeta("NONE", "未设验收", "muted");
        }
        try {
            java.time.Instant deadline = java.time.Instant.parse(acceptanceAt);
            java.time.Instant now = java.time.Instant.now();
            if (now.isAfter(deadline)) {
                long overdueDays = Math.max(1, (long) Math.ceil(
                        java.time.Duration.between(deadline, now).toMinutes() / 1440.0));
                if (everExtended) {
                    return new DeadlineMeta("EXTENDED_OVERDUE", "延期超期 " + overdueDays + "天", "deep-red");
                }
                return new DeadlineMeta("OVERDUE", "已超期 " + overdueDays + "天", "deep-red");
            }
            long minutes = java.time.Duration.between(now, deadline).toMinutes();
            if (everExtended) {
                return new DeadlineMeta("EXTENDED", "已延期 " + extensionCount + " 次", "red");
            }
            if (minutes <= 24 * 60) {
                long hours = Math.max(1, (long) Math.ceil(minutes / 60.0));
                return new DeadlineMeta("URGENT", "剩余 " + hours + " 小时", "red");
            }
            if (minutes <= 72 * 60) {
                long days = (long) Math.ceil(minutes / 1440.0);
                return new DeadlineMeta("DUE_SOON", "剩余 " + days + " 天", "amber");
            }
            String label = java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")
                    .withZone(java.time.ZoneId.systemDefault()).format(deadline);
            return new DeadlineMeta("NORMAL", "验收 " + label, "normal");
        } catch (Exception e) {
            return new DeadlineMeta("NONE", "验收时间无效", "muted");
        }
    }

    private record DeadlineMeta(String state, String label, String color) {
    }

    public static Map<String, Object> status(TaskStatus s) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", s.id());
        map.put("name", s.name());
        map.put("color", s.colorHex());
        map.put("category", s.category());
        map.put("sortOrder", s.sortOrder());
        map.put("isDefaultInitial", s.defaultInitial());
        map.put("isDeleted", s.deleted());
        map.put("lockVersion", s.lockVersion());
        return map;
    }

    public static Map<String, Object> version(Version v) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", v.id());
        map.put("name", v.name());
        map.put("isDefault", v.isDefault());
        map.put("status", v.status());
        map.put("lockVersion", v.lockVersion());
        map.put("createdAt", v.createdAt());
        return map;
    }
}