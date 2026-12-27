package com.workmap.model;

public record TeamMember(
        String id,
        String teamId,
        String userId,
        String role,
        String joinedAt,
        String leftAt,
        String username,
        String displayName,
        String avatar,
        String accountStatus
) {
    public boolean isManager() {
        return "MANAGER".equals(role);
    }

    public boolean isActive() {
        return leftAt == null;
    }
}