package com.workmap.model;

public record Task(
        String id,
        String versionId,
        String assigneeId,
        String title,
        String description,
        int progress,
        int initialProgress,
        String statusId,
        String rootTaskId,
        String prevTaskId,
        int carryoverCount,
        String carryoverStatus,
        int lockVersion,
        String assignedAt,
        String createdBy,
        String createdAt,
        String updatedAt,
        String acceptanceAt,
        String originalAcceptanceAt,
        String acceptanceSetBy,
        String acceptanceSetAt,
        int extensionCount,
        boolean everExtended,
        String lastExtensionAt
) {
    public boolean isCarriedOver() {
        return "CARRIED_OVER".equals(carryoverStatus);
    }
}