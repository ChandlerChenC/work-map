package com.workmap.model;

public record ActionToken(
        String tokenHash,
        String type,
        String targetUserId,
        String bindTeamId,
        String bindRole,
        int maxUses,
        int usedCount,
        String expiresAt,
        String createdBy,
        String createdAt
) {
    public boolean isUsable() {
        return usedCount < maxUses;
    }
}