package com.workmap.security;

public record SessionUser(
        String id,
        String username,
        String displayName,
        String avatar,
        String accountType,
        String accountLevel,
        boolean mustChangePassword
) {
    public boolean isAdmin() {
        return "SYSTEM_ADMIN".equals(accountType);
    }

    /** 非管理员员工（主管或普通员工）。 */
    public boolean isEmployee() {
        return "EMPLOYEE".equals(accountType);
    }

    public boolean isSupervisor() {
        return isEmployee() && "SUPERVISOR".equals(accountLevel);
    }

    public boolean isStaff() {
        return isEmployee() && !"SUPERVISOR".equals(accountLevel);
    }
}