package com.workmap.model;

public record User(
        String id,
        String username,
        String displayName,
        String avatar,
        String passwordHash,
        String accountType,
        String accountLevel,
        String status,
        boolean mustChangePassword,
        String createdAt,
        String updatedAt
) {
    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    /** 非管理员员工（主管或普通员工）。 */
    public boolean isEmployee() {
        return "EMPLOYEE".equals(accountType);
    }

    public boolean isSupervisor() {
        return "EMPLOYEE".equals(accountType) && "SUPERVISOR".equals(accountLevel);
    }

    public boolean isStaff() {
        return "EMPLOYEE".equals(accountType) && !"SUPERVISOR".equals(accountLevel);
    }
}