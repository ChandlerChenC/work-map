package com.workmap.model;

public record TaskNote(
        String id,
        String taskId,
        String authorId,
        String authorName,
        String content,
        Integer progressSnapshot,
        String statusNameSnapshot,
        String noteType,
        String createdAt,
        String versionId,
        String versionName
) {
    public boolean isSystem() {
        return "SYSTEM".equals(noteType);
    }
}