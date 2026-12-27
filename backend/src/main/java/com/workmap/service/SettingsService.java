package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.config.AppProperties;
import com.workmap.mapper.SettingsDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;

@Service
public class SettingsService {

    public static final String ALLOW_CREATE_TEAM_BY_MANAGER = "allow_create_team_by_manager";
    /** 仅用于读取旧配置兼容，不参与新写入。 */
    public static final String LEGACY_ALLOW_CREATE_TEAM_BY_EMPLOYEE = "allow_create_team_by_employee";
    public static final String SYSTEM_TITLE = "system_title";
    public static final String SESSION_TTL_HOURS = "session_ttl_hours";
    public static final String BACKUP_ENABLED = "backup_enabled";
    public static final String BACKUP_CRON = "backup_cron";
    public static final String AUTO_BACKUP_RETAIN = "auto_backup_retain";
    public static final String MANUAL_BACKUP_RETAIN = "manual_backup_retain";
    public static final String LAST_BACKUP_AT = "last_backup_at";

    private static final Set<String> EDITABLE = Set.of(
            ALLOW_CREATE_TEAM_BY_MANAGER, SYSTEM_TITLE, SESSION_TTL_HOURS, BACKUP_ENABLED,
            BACKUP_CRON, AUTO_BACKUP_RETAIN, MANUAL_BACKUP_RETAIN
    );

    private final SettingsDao settingsDao;
    private final AppProperties props;

    public SettingsService(SettingsDao settingsDao, AppProperties props) {
        this.settingsDao = settingsDao;
        this.props = props;
    }

    public Map<String, String> all() {
        return settingsDao.all();
    }

    public String get(String key, String fallback) {
        return settingsDao.get(key).orElse(fallback);
    }

    public boolean getBool(String key, boolean fallback) {
        String v = settingsDao.get(key).orElse(null);
        return v == null ? fallback : Boolean.parseBoolean(v);
    }

    public int getInt(String key, int fallback) {
        String v = settingsDao.get(key).orElse(null);
        if (v == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean allowCreateTeamBySupervisor() {
        String value = settingsDao.get(ALLOW_CREATE_TEAM_BY_MANAGER)
                .or(() -> settingsDao.get(LEGACY_ALLOW_CREATE_TEAM_BY_EMPLOYEE))
                .orElse("true");
        return Boolean.parseBoolean(value);
    }

    public String systemTitle() {
        String value = settingsDao.get(SYSTEM_TITLE).orElse("WorkMap");
        return value == null || value.isBlank() ? "WorkMap" : value;
    }

    public int sessionTtlHours() {
        int hours = getInt(SESSION_TTL_HOURS, props.defaultSessionHours());
        return Math.max(1, Math.min(8760, hours));
    }

    public BackupSettings backupSettings() {
        return new BackupSettings(
                getBool(BACKUP_ENABLED, props.backup().enabled()),
                get(BACKUP_CRON, props.backup().cron()),
                Math.max(1, getInt(AUTO_BACKUP_RETAIN, props.backup().autoRetain())),
                Math.max(1, getInt(MANUAL_BACKUP_RETAIN, props.backup().manualRetain()))
        );
    }

    public void put(String key, String value) {
        settingsDao.put(key, value, Hashes.now());
    }

    public void setLastBackupAt(String value) {
        settingsDao.put(LAST_BACKUP_AT, value, Hashes.now());
    }

    @Transactional
    public void update(Map<String, String> patch) {
        if (patch == null || patch.isEmpty()) {
            throw ApiException.badRequest("没有需要更新的配置项");
        }
        for (Map.Entry<String, String> e : patch.entrySet()) {
            String key = e.getKey();
            if (!EDITABLE.contains(key)) {
                throw ApiException.badRequest("不允许修改的配置项: " + key);
            }
            String value = e.getValue() == null ? "" : e.getValue().trim();
            switch (key) {
                case ALLOW_CREATE_TEAM_BY_MANAGER, BACKUP_ENABLED -> {
                    if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                        throw ApiException.badRequest("布尔配置项取值应为 true/false");
                    }
                    settingsDao.put(key, value.toLowerCase(), Hashes.now());
                }
                case SESSION_TTL_HOURS -> {
                    int hours = parseInt(value, 1, 8760, "会话有效期需在 1-8760 小时之间");
                    settingsDao.put(key, String.valueOf(hours), Hashes.now());
                }
                case AUTO_BACKUP_RETAIN, MANUAL_BACKUP_RETAIN -> {
                    int retain = parseInt(value, 1, 365, "备份保留份数需在 1-365 之间");
                    settingsDao.put(key, String.valueOf(retain), Hashes.now());
                }
                case BACKUP_CRON -> {
                    validateCron(value);
                    settingsDao.put(key, value, Hashes.now());
                }
                case SYSTEM_TITLE -> {
                    if (value.isEmpty() || value.length() > 40) {
                        throw ApiException.badRequest("系统标题需为 1-40 个字符");
                    }
                    settingsDao.put(key, value, Hashes.now());
                }
                default -> {
                }
            }
        }
    }

    public static void validateCron(String cron) {
        try {
            org.springframework.scheduling.support.CronExpression.parse(cron);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Cron 表达式不合法（需 6 段，如 0 0 3 * * *）");
        }
    }

    private static int parseInt(String value, int min, int max, String message) {
        try {
            int v = Integer.parseInt(value);
            if (v < min || v > max) {
                throw ApiException.badRequest(message);
            }
            return v;
        } catch (NumberFormatException e) {
            throw ApiException.badRequest(message);
        }
    }

    public record BackupSettings(boolean enabled, String cron, int autoRetain, int manualRetain) {
    }
}