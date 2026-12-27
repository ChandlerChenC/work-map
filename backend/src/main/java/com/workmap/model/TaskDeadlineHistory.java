package com.workmap.model;

public record TaskDeadlineHistory(
        String id,
        String taskId,
        String eventType,
        String oldAcceptanceAt,
        String newAcceptanceAt,
        String operatorId,
        String operatorName,
        String reason,
        Integer extensionNo,
        String createdAt
) {
}