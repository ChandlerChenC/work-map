package com.workmap.model;

public record Version(
        String id,
        String teamId,
        String name,
        boolean isDefault,
        String status,
        int lockVersion,
        String createdBy,
        String createdAt
) {
    public boolean isArchived() {
        return "ARCHIVED".equals(status);
    }
}