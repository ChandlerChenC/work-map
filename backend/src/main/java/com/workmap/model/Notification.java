package com.workmap.model;

public record Notification(
        String id,
        String recipientId,
        String teamId,
        String versionId,
        String taskId,
        String teamName,
        String versionName,
        String eventType,
        String title,
        String payloadJson,
        boolean read,
        String createdAt
) {
}