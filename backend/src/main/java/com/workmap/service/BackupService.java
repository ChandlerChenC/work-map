package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.config.AppProperties;
import com.workmap.config.MigrationRunner;
import com.workmap.config.ReloadableDataSource;
import com.workmap.security.SessionUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter DAILY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final AppProperties props;
    private final ReloadableDataSource dataSource;
    private final SettingsService settingsService;
    private final AuditService auditService;
    private final EventHub eventHub;

    public BackupService(AppProperties props, ReloadableDataSource dataSource,
                         SettingsService settingsService, AuditService auditService, EventHub eventHub) {
        this.props = props;
        this.dataSource = dataSource;
        this.settingsService = settingsService;
        this.auditService = auditService;
        this.eventHub = eventHub;
    }

    public Path backupDir() {
        return props.backupPath();
    }

    public synchronized Map<String, Object> createManual() {
        try {
            Files.createDirectories(backupDir());
            Path target = backupDir().resolve("manual-" + LocalDateTime.now().format(STAMP) + ".db");
            vacuumInto(target);
            settingsService.setLastBackupAt(Hashes.now());
            prune();
            auditService.log("BACKUP_CREATE", "BACKUP", target.getFileName().toString(),
                    target.getFileName().toString(), Map.of("type", "MANUAL"));
            return backupView(target);
        } catch (Exception e) {
            throw new RuntimeException("手动备份失败: " + e.getMessage(), e);
        }
    }

    public synchronized void runAutoBackup() {
        if (!settingsService.backupSettings().enabled()) {
            log.info("自动定时备份已关闭，跳过本次执行");
            return;
        }
        try {
            Files.createDirectories(backupDir());
            Path target = backupDir().resolve("auto-daily-" + LocalDate.now().format(DAILY) + ".db");
            Files.deleteIfExists(target);
            vacuumInto(target);
            settingsService.setLastBackupAt(Hashes.now());
            prune();
            auditService.logAnonymous("SYSTEM", "BACKUP_AUTO", "BACKUP",
                    target.getFileName().toString(), target.getFileName().toString(),
                    Map.of("type", "AUTO"));
            log.info("自动定时备份完成: {}", target);
        } catch (Exception e) {
            log.error("自动定时备份失败", e);
            throw new IllegalStateException("自动定时备份失败", e);
        }
    }

    private void vacuumInto(Path target) throws SQLException, IOException {
        Files.deleteIfExists(target);
        String path = target.toAbsolutePath().toString().replace('\\', '/').replace("'", "''");
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dataSource.dbFile())) {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA busy_timeout=10000");
                st.execute("VACUUM INTO '" + path + "'");
            }
        }
    }

    public List<Map<String, Object>> listBackups() {
        try {
            Files.createDirectories(backupDir());
            try (Stream<Path> stream = Files.list(backupDir())) {
                return stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".db"))
                        .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                        .map(this::backupView)
                        .toList();
            }
        } catch (IOException e) {
            throw new RuntimeException("读取备份目录失败: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> backupView(Path p) {
        Map<String, Object> map = new LinkedHashMap<>();
        String name = p.getFileName().toString();
        map.put("fileName", name);
        map.put("sizeBytes", p.toFile().length());
        map.put("modifiedAt", Instant.ofEpochMilli(p.toFile().lastModified()).truncatedTo(ChronoUnit.SECONDS).toString());
        map.put("type", typeOf(name));
        return map;
    }

    private static String typeOf(String name) {
        if (name.startsWith("auto-daily-")) {
            return "AUTO";
        }
        if (name.startsWith("auto-pre-restore-")) {
            return "PRE_RESTORE";
        }
        if (name.startsWith("manual-")) {
            return "MANUAL";
        }
        if (name.startsWith("upload-")) {
            return "UPLOAD";
        }
        return "OTHER";
    }

    public Path resolve(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw ApiException.badRequest("缺少备份文件名");
        }
        Path base = backupDir().toAbsolutePath().normalize();
        Path candidate = base.resolve(fileName).normalize();
        if (!candidate.startsWith(base) || !candidate.getFileName().toString().endsWith(".db")) {
            throw ApiException.badRequest("非法的备份文件名");
        }
        if (!Files.isRegularFile(candidate)) {
            throw ApiException.notFound("备份文件不存在");
        }
        return candidate;
    }

    public Map<String, Object> preview(Path candidate) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fileName", candidate.getFileName().toString());
        out.put("sizeBytes", candidate.toFile().length());
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        out.put("errors", errors);
        out.put("warnings", warnings);

        try {
            byte[] header = new byte[16];
            try (InputStream in = Files.newInputStream(candidate)) {
                if (in.read(header) != 16 || !"SQLite format 3\u0000".equals(new String(header, java.nio.charset.StandardCharsets.ISO_8859_1))) {
                    errors.add("文件不是有效的 SQLite 数据库");
                    out.put("valid", false);
                    return out;
                }
            }
            try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + candidate.toAbsolutePath()
                    .toString().replace('\\', '/'));
                 Statement st = conn.createStatement()) {
                st.execute("PRAGMA query_only=ON");
                String integrity = "unknown";
                try (ResultSet rs = st.executeQuery("PRAGMA integrity_check")) {
                    if (rs.next()) {
                        integrity = rs.getString(1);
                    }
                }
                out.put("integrity", integrity);
                if (!"ok".equalsIgnoreCase(integrity)) {
                    errors.add("integrity_check 未通过");
                }
                try {
                    out.put("employeeCount", queryLong(st, "SELECT COUNT(*) FROM users WHERE account_type='EMPLOYEE'"));
                    out.put("teamCount", queryLong(st, "SELECT COUNT(*) FROM teams"));
                    out.put("adminCount", queryLong(st, "SELECT COUNT(*) FROM users WHERE account_type='SYSTEM_ADMIN'"));
                } catch (SQLException e) {
                    errors.add("备份缺少必要的业务表结构");
                    out.put("valid", false);
                    return out;
                }
                if (((Number) out.get("adminCount")).longValue() == 0) {
                    warnings.add("备份中没有任何系统管理员账号");
                }
                Set<String> backupVersions = schemaVersions(st);
                Set<String> currentVersions = currentSchemaVersions();
                out.put("schemaVersions", backupVersions);
                if (!currentVersions.containsAll(backupVersions)) {
                    errors.add("备份来自更高版本的 WorkMap（备份 " + backupVersions
                            + "，当前 " + currentVersions + "），无法直接恢复");
                } else if (!backupVersions.containsAll(currentVersions)) {
                    warnings.add("备份来自旧版本，恢复后将自动执行迁移补齐缺失表结构");
                }
                out.put("valid", errors.isEmpty());
            }
        } catch (Exception e) {
            errors.add("读取备份失败: " + e.getMessage());
            out.put("valid", false);
        }
        return out;
    }

    private Set<String> schemaVersions(Statement st) throws SQLException {
        Set<String> versions = new LinkedHashSet<>();
        try (ResultSet rs = st.executeQuery("SELECT version FROM schema_history ORDER BY version")) {
            while (rs.next()) {
                versions.add(rs.getString(1));
            }
        }
        return versions;
    }

    private Set<String> currentSchemaVersions() throws SQLException {
        Set<String> versions = new LinkedHashSet<>();
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT version FROM schema_history ORDER BY version")) {
            while (rs.next()) {
                versions.add(rs.getString(1));
            }
        }
        return versions;
    }

    private static long queryLong(Statement st, String sql) throws SQLException {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    public Path saveUpload(InputStream in, String originalFilename, long size) {
        if (size > 512L * 1024 * 1024) {
            throw ApiException.badRequest("备份文件不能超过 512MB");
        }
        try {
            Files.createDirectories(backupDir());
            String safe = originalFilename == null ? "upload.db"
                    : originalFilename.replaceAll("[^A-Za-z0-9._-]", "_");
            if (!safe.endsWith(".db")) {
                safe = safe + ".db";
            }
            Path target = backupDir().resolve("upload-" + LocalDateTime.now().format(STAMP)
                    + "-" + safe);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException e) {
            throw new RuntimeException("保存上传备份失败: " + e.getMessage(), e);
        }
    }

    public synchronized Map<String, Object> restore(String fileName, SessionUser actor) {
        Path candidate = resolve(fileName);
        Map<String, Object> preview = preview(candidate);
        if (!Boolean.TRUE.equals(preview.get("valid"))) {
            throw ApiException.conflict("BACKUP_INVALID", "备份校验未通过，禁止恢复", preview);
        }
        try {
            Path safety = backupDir().resolve("auto-pre-restore-" + LocalDateTime.now().format(STAMP) + ".db");
            vacuumInto(safety);
            dataSource.swapTo(candidate);
            // 旧版本备份在换库后立刻补齐缺失迁移，避免恢复后表结构与程序不匹配。
            new MigrationRunner(dataSource);
            eventHub.disconnectAll();
            try (Connection conn = dataSource.getConnection();
                 Statement st = conn.createStatement()) {
                st.execute("DELETE FROM sessions");
            }
            settingsService.setLastBackupAt(Hashes.now());
            prune();
            auditService.logAnonymous(actor.displayName(), "BACKUP_RESTORE", "BACKUP",
                    fileName, fileName, Map.of("preRestoreSnapshot", safety.getFileName().toString()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("message", "数据已恢复，所有登录会话已失效，请重新登录");
            out.put("restoredFrom", fileName);
            out.put("preRestoreSnapshot", safety.getFileName().toString());
            return out;
        } catch (SQLException e) {
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "RESTORE_FAILED", "热恢复失败: " + e.getMessage());
        } catch (Exception e) {
            throw new RuntimeException("热恢复失败: " + e.getMessage(), e);
        }
    }

    public void prune() {
        SettingsService.BackupSettings settings = settingsService.backupSettings();
        prunePrefix("auto-daily-", settings.autoRetain());
        pruneManual(settings.manualRetain());
        prunePrefix("upload-", 5);
    }

    private void prunePrefix(String prefix, int retain) {
        try (Stream<Path> stream = Files.list(backupDir())) {
            List<Path> files = stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith(prefix)
                            && p.getFileName().toString().endsWith(".db"))
                    .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                    .toList();
            for (int i = retain; i < files.size(); i++) {
                Files.deleteIfExists(files.get(i));
                log.info("已清理过期备份: {}", files.get(i));
            }
        } catch (IOException e) {
            log.warn("清理备份文件失败: {}", e.getMessage());
        }
    }

    private void pruneManual(int retain) {
        try (Stream<Path> stream = Files.list(backupDir())) {
            List<Path> files = stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return (n.startsWith("manual-") || n.startsWith("auto-pre-restore-"))
                                && n.endsWith(".db");
                    })
                    .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                    .toList();
            for (int i = retain; i < files.size(); i++) {
                Files.deleteIfExists(files.get(i));
                log.info("已清理过期人工/兜底备份: {}", files.get(i));
            }
        } catch (IOException e) {
            log.warn("清理备份文件失败: {}", e.getMessage());
        }
    }

    public long databaseSize() {
        long total = 0L;
        for (String suffix : new String[]{"", "-wal", "-shm"}) {
            Path p = Path.of(dataSource.dbFile() + suffix);
            try {
                if (Files.exists(p)) {
                    total += Files.size(p);
                }
            } catch (IOException ignored) {
            }
        }
        return total;
    }

    public String latestBackupAt() {
        String configured = settingsService.get(SettingsService.LAST_BACKUP_AT, null);
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        try (Stream<Path> stream = Files.list(backupDir())) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".db"))
                    .max(Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .map(p -> Instant.ofEpochMilli(p.toFile().lastModified()).toString())
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }
}