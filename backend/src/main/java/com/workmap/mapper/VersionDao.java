package com.workmap.mapper;

import com.workmap.model.Version;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@Repository
public class VersionDao {

    private final JdbcClient jdbc;

    public VersionDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Version map(ResultSet rs, int rowNum) throws SQLException {
        return new Version(
                rs.getString("id"),
                rs.getString("team_id"),
                rs.getString("name"),
                rs.getInt("is_default") != 0,
                rs.getString("status"),
                rs.getInt("lock_version"),
                rs.getString("created_by"),
                rs.getString("created_at")
        );
    }

    public void insert(Version v) {
        jdbc.sql("""
                INSERT INTO versions(id, team_id, name, is_default, status, lock_version, created_by, created_at)
                VALUES(:id, :teamId, :name, :isDefault, :status, 0, :createdBy, :createdAt)
                """)
                .param("id", v.id()).param("teamId", v.teamId()).param("name", v.name())
                .param("isDefault", v.isDefault() ? 1 : 0).param("status", v.status())
                .param("createdBy", v.createdBy()).param("createdAt", v.createdAt()).update();
    }

    public Optional<Version> findById(String id) {
        return jdbc.sql("SELECT * FROM versions WHERE id = :id").param("id", id).query(VersionDao::map).optional();
    }

    public List<Version> listByTeam(String teamId) {
        return jdbc.sql("SELECT * FROM versions WHERE team_id = :teamId ORDER BY created_at DESC")
                .param("teamId", teamId).query(VersionDao::map).list();
    }

    public List<Version> listActive(String teamId) {
        return jdbc.sql("""
                SELECT * FROM versions WHERE team_id = :teamId AND status = 'ACTIVE'
                ORDER BY created_at DESC
                """).param("teamId", teamId).query(VersionDao::map).list();
    }

    public Optional<Version> findDefault(String teamId) {
        return jdbc.sql("SELECT * FROM versions WHERE team_id = :teamId AND is_default = 1")
                .param("teamId", teamId).query(VersionDao::map).optional();
    }

    public int clearDefault(String teamId) {
        return jdbc.sql("""
                UPDATE versions SET is_default = 0, lock_version = lock_version + 1
                WHERE team_id = :teamId AND is_default = 1
                """).param("teamId", teamId).update();
    }

    public int markDefault(String versionId, Integer expectedLock) {
        if (expectedLock == null) {
            return jdbc.sql("""
                    UPDATE versions SET is_default = 1, lock_version = lock_version + 1 WHERE id = :id
                    """).param("id", versionId).update();
        }
        return jdbc.sql("""
                UPDATE versions SET is_default = 1, lock_version = lock_version + 1
                WHERE id = :id AND lock_version = :lock
                """).param("id", versionId).param("lock", expectedLock).update();
    }

    public int updateStatus(String versionId, String status, int expectedLock) {
        return jdbc.sql("""
                UPDATE versions SET status = :status, lock_version = lock_version + 1
                WHERE id = :id AND lock_version = :lock
                """).param("status", status).param("id", versionId).param("lock", expectedLock).update();
    }

    public int bumpLock(String versionId) {
        return jdbc.sql("UPDATE versions SET lock_version = lock_version + 1 WHERE id = :id")
                .param("id", versionId).update();
    }

    public long countByTeam(String teamId) {
        return jdbc.sql("SELECT COUNT(*) FROM versions WHERE team_id = :teamId")
                .param("teamId", teamId).query(Long.class).single();
    }
}