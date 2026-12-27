package com.workmap.model;

public record Team(
        String id,
        String name,
        String description,
        String status,
        String createdBy,
        String createdAt,
        String updatedAt
) {
    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}