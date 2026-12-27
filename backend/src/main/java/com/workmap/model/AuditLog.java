package com.workmap.model;

public record AuditLog(
        String id,
        String actorId,
        String actorName,
        String action,
        String targetType,
        String targetId,
        String targetLabel,
        String detailJson,
        String ipAddress,
        String createdAt
) {
}