package com.workmap.mapper;

import com.workmap.model.AuditLog;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class AuditDao {

    private final JdbcClient jdbc;

    public AuditDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static AuditLog map(ResultSet rs, int rowNum) throws SQLException {
        return new AuditLog(
                rs.getString("id"),
                rs.getString("actor_id"),
                rs.getString("actor_name"),
                rs.getString("action"),
                rs.getString("target_type"),
                rs.getString("target_id"),
                rs.getString("target_label"),
                rs.getString("detail_json"),
                rs.getString("ip_address"),
                rs.getString("created_at")
        );
    }

    public void insert(AuditLog log) {
        jdbc.sql("""
                INSERT INTO audit_logs(id, actor_id, actor_name, action, target_type, target_id,
                                       target_label, detail_json, ip_address, created_at)
                VALUES(:id, :actorId, :actorName, :action, :targetType, :targetId,
                       :targetLabel, :detail, :ip, :createdAt)
                """)
                .param("id", log.id()).param("actorId", log.actorId()).param("actorName", log.actorName())
                .param("action", log.action()).param("targetType", log.targetType())
                .param("targetId", log.targetId()).param("targetLabel", log.targetLabel())
                .param("detail", log.detailJson()).param("ip", log.ipAddress())
                .param("createdAt", log.createdAt()).update();
    }

    public List<AuditLog> list(String keyword, int limit, int offset) {
        boolean hasKeyword = keyword != null && !keyword.isBlank();
        String sql = "SELECT * FROM audit_logs "
                + (hasKeyword ? "WHERE action LIKE :kw OR target_label LIKE :kw "
                        + "OR actor_name LIKE :kw OR target_id LIKE :kw " : "")
                + "ORDER BY created_at DESC LIMIT :limit OFFSET :offset";
        JdbcClient.StatementSpec spec = jdbc.sql(sql);
        if (hasKeyword) {
            spec = spec.param("kw", "%" + keyword.trim() + "%");
        }
        return spec.param("limit", limit).param("offset", offset).query(AuditDao::map).list();
    }

    public long count(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return jdbc.sql("SELECT COUNT(*) FROM audit_logs").query(Long.class).single();
        }
        return jdbc.sql("""
                SELECT COUNT(*) FROM audit_logs
                WHERE action LIKE :kw OR target_label LIKE :kw OR actor_name LIKE :kw OR target_id LIKE :kw
                """).param("kw", "%" + keyword.trim() + "%").query(Long.class).single();
    }

    public Optional<AuditLog> latest() {
        return jdbc.sql("SELECT * FROM audit_logs ORDER BY created_at DESC LIMIT 1")
                .query(AuditDao::map).optional();
    }
}