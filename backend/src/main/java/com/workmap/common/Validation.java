package com.workmap.common;

import java.util.regex.Pattern;

public final class Validation {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_.-]{3,32}$");
    private static final Pattern COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private Validation() {
    }

    public static String username(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!USERNAME.matcher(value).matches()) {
            throw ApiException.badRequest("用户名需为 3-32 位字母、数字、下划线、点或短横线");
        }
        return value;
    }

    public static String password(String raw) {
        if (raw == null || raw.length() < 6) {
            throw ApiException.badRequest("密码长度至少 6 位");
        }
        if (raw.length() > 72) {
            throw ApiException.badRequest("密码长度不能超过 72 位");
        }
        return raw;
    }

    public static String required(String raw, String field, int maxLength) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            throw ApiException.badRequest(field + "不能为空");
        }
        if (value.length() > maxLength) {
            throw ApiException.badRequest(field + "长度不能超过 " + maxLength);
        }
        return value;
    }

    public static String optional(String raw, int maxLength) {
        if (raw == null) {
            return null;
        }
        String value = raw.strip();
        if (value.length() > maxLength) {
            throw ApiException.badRequest("内容长度不能超过 " + maxLength);
        }
        return value.isEmpty() ? null : value;
    }

    public static String color(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!COLOR.matcher(value).matches()) {
            throw ApiException.badRequest("颜色需为 #RRGGBB 格式");
        }
        return value.toUpperCase();
    }

    public static String category(String raw) {
        if (raw == null || !java.util.Set.of("TODO", "IN_PROGRESS", "ON_HOLD", "BLOCKED", "DONE", "CANCELLED")
                .contains(raw)) {
            throw ApiException.badRequest("非法的状态语义分类");
        }
        return raw;
    }

    public static String teamRole(String raw) {
        if (!"MANAGER".equals(raw) && !"DEVELOPER".equals(raw)) {
            throw ApiException.badRequest("非法的团队角色");
        }
        return raw;
    }
}