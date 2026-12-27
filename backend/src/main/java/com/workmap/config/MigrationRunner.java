package com.workmap.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量级版本化数据库迁移器（Flyway 社区版不支持 SQLite，故实现等价能力）。
 * 约定脚本位于 classpath:db/migration/V{version}__{description}.sql。
 */
public class MigrationRunner {

    private static final Logger log = LoggerFactory.getLogger(MigrationRunner.class);
    private static final Pattern SCRIPT = Pattern.compile("^V(\\d+(?:\\.\\d+)*)__(.+)\\.sql$");

    private final DataSource dataSource;

    public MigrationRunner(DataSource dataSource) {
        this.dataSource = dataSource;
        migrate();
    }

    private void migrate() {
        try (Connection conn = dataSource.getConnection()) {
            ensureHistoryTable(conn);
            Map<String, String> applied = loadApplied(conn);
            List<ScriptEntry> scripts = discoverScripts();
            int count = 0;
            for (ScriptEntry entry : scripts) {
                String previous = applied.get(entry.version());
                if (previous != null) {
                    if (!previous.equals(entry.checksum())) {
                        throw new IllegalStateException("数据库迁移脚本校验和不一致: V" + entry.version()
                                + "，请勿修改已应用的历史脚本");
                    }
                    continue;
                }
                apply(conn, entry);
                count++;
            }
            log.info("数据库迁移完成，已应用 {} 个新脚本，当前版本 {}",
                    count, scripts.isEmpty() ? "-" : scripts.getLast().version());
        } catch (Exception e) {
            throw new IllegalStateException("数据库初始化/迁移失败: " + e.getMessage(), e);
        }
    }

    private void ensureHistoryTable(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS schema_history (
                        version     TEXT PRIMARY KEY,
                        description TEXT NOT NULL,
                        script      TEXT NOT NULL,
                        checksum    TEXT NOT NULL,
                        applied_at  TEXT NOT NULL
                    )
                    """);
        }
    }

    private Map<String, String> loadApplied(Connection conn) throws SQLException {
        Map<String, String> map = new HashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT version, checksum FROM schema_history")) {
            while (rs.next()) {
                map.put(rs.getString(1), rs.getString(2));
            }
        }
        return map;
    }

    private List<ScriptEntry> discoverScripts() throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath*:db/migration/V*__*.sql");
        List<ScriptEntry> entries = new ArrayList<>();
        for (Resource r : resources) {
            String filename = r.getFilename();
            if (filename == null) {
                continue;
            }
            Matcher m = SCRIPT.matcher(filename);
            if (!m.matches()) {
                continue;
            }
            String version = m.group(1);
            String description = m.group(2).replace('_', ' ');
            String sql = new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            entries.add(new ScriptEntry(version, description, filename, sql, checksum(sql)));
        }
        entries.sort(Comparator.comparing(ScriptEntry::version, MigrationRunner::compareVersions));
        return entries;
    }

    private static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int va = i < pa.length ? Integer.parseInt(pa[i]) : 0;
            int vb = i < pb.length ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }

    private void apply(Connection conn, ScriptEntry entry) throws SQLException {
        conn.setAutoCommit(false);
        try {
            List<String> statements = splitStatements(entry.sql());
            try (Statement st = conn.createStatement()) {
                for (String sql : statements) {
                    st.execute(sql);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO schema_history(version, description, script, checksum, applied_at) VALUES(?,?,?,?,?)")) {
                ps.setString(1, entry.version());
                ps.setString(2, entry.description());
                ps.setString(3, entry.filename());
                ps.setString(4, entry.checksum());
                ps.setString(5, Instant.now().toString());
                ps.executeUpdate();
            }
            conn.commit();
            log.info("已应用数据库迁移 V{} - {}", entry.version(), entry.description());
        } catch (SQLException e) {
            conn.rollback();
            throw new SQLException("应用迁移 V" + entry.version() + " 失败: " + e.getMessage(), e);
        } finally {
            conn.setAutoCommit(true);
        }
    }

    private static List<String> splitStatements(String sql) {
        List<String> result = new ArrayList<>();
        for (String part : sql.split(";")) {
            String trimmed = part.strip();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private static String checksum(String sql) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(sql.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private record ScriptEntry(String version, String description, String filename, String sql, String checksum) {
    }
}