package com.workmap.model;

public record TaskStatus(
        String id,
        String teamId,
        String name,
        String colorHex,
        String category,
        int sortOrder,
        boolean defaultInitial,
        boolean deleted,
        int lockVersion,
        String createdAt
) {
    public boolean isTerminal() {
        return "DONE".equals(category) || "CANCELLED".equals(category);
    }
}