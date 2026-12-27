package com.workmap.mapper;

import com.workmap.model.TaskStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@Repository
public class StatusDao {

    private final JdbcClient jdbc;

    public StatusDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static TaskStatus map(ResultSet rs, int rowNum) throws SQLException {
        return new TaskStatus(
                rs.getString("id"),
                rs.getString("team_id"),
                rs.getString("name"),
                rs.getString("color_hex"),
                rs.getString("category"),
                rs.getInt("sort_order"),
                rs.getInt("is_default_initial") != 0,
                rs.getInt("is_deleted") != 0,
                rs.getInt("lock_version"),
                rs.getString("created_at")
        );
    }

    public void insert(TaskStatus s) {
        jdbc.sql("""
                INSERT INTO team_task_statuses(id, team_id, name, color_hex, category, sort_order,
                                               is_default_initial, is_deleted, lock_version, created_at)
                VALUES(:id, :teamId, :name, :color, :category, :sort, :initial, 0, 0, :createdAt)
                """)
                .param("id", s.id()).param("teamId", s.teamId()).param("name", s.name())
                .param("color", s.colorHex()).param("category", s.category()).param("sort", s.sortOrder())
                .param("initial", s.defaultInitial() ? 1 : 0).param("createdAt", s.createdAt())
                .update();
    }

    public Optional<TaskStatus> findById(String id) {
        return jdbc.sql("SELECT * FROM team_task_statuses WHERE id = :id").param("id", id)
                .query(StatusDao::map).optional();
    }

    public Optional<TaskStatus> findActiveById(String id) {
        return jdbc.sql("SELECT * FROM team_task_statuses WHERE id = :id AND is_deleted = 0").param("id", id)
                .query(StatusDao::map).optional();
    }

    public List<TaskStatus> listByTeam(String teamId) {
        return jdbc.sql("""
                SELECT * FROM team_task_statuses WHERE team_id = :teamId
                ORDER BY sort_order ASC, created_at ASC
                """).param("teamId", teamId).query(StatusDao::map).list();
    }

    public List<TaskStatus> listActive(String teamId) {
        return jdbc.sql("""
                SELECT * FROM team_task_statuses WHERE team_id = :teamId AND is_deleted = 0
                ORDER BY sort_order ASC, created_at ASC
                """).param("teamId", teamId).query(StatusDao::map).list();
    }

    public Optional<TaskStatus> findFirstByCategory(String teamId, String category) {
        return jdbc.sql("""
                SELECT * FROM team_task_statuses
                WHERE team_id = :teamId AND category = :category AND is_deleted = 0
                ORDER BY sort_order ASC LIMIT 1
                """).param("teamId", teamId).param("category", category)
                .query(StatusDao::map).optional();
    }

    public Optional<TaskStatus> findInitial(String teamId) {
        return jdbc.sql("""
                SELECT * FROM team_task_statuses
                WHERE team_id = :teamId AND is_deleted = 0 AND is_default_initial = 1
                ORDER BY sort_order ASC LIMIT 1
                """).param("teamId", teamId).query(StatusDao::map).optional();
    }

    public int update(TaskStatus s, int expectedLock) {
        return jdbc.sql("""
                UPDATE team_task_statuses
                SET name = :name, color_hex = :color, category = :category, sort_order = :sort,
                    lock_version = lock_version + 1
                WHERE id = :id AND team_id = :teamId AND lock_version = :lock AND is_deleted = 0
                """)
                .param("name", s.name()).param("color", s.colorHex()).param("category", s.category())
                .param("sort", s.sortOrder()).param("id", s.id()).param("teamId", s.teamId())
                .param("lock", expectedLock).update();
    }

    public int softDelete(String id) {
        return jdbc.sql("UPDATE team_task_statuses SET is_deleted = 1, lock_version = lock_version + 1 WHERE id = :id")
                .param("id", id).update();
    }

    public long countActiveByName(String teamId, String name, String excludeId) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM team_task_statuses
                WHERE team_id = :teamId AND name = :name AND is_deleted = 0 AND id <> :excludeId
                """).param("teamId", teamId).param("name", name).param("excludeId", excludeId == null ? "" : excludeId)
                .query(Long.class).single();
    }

    public long countActiveUsage(String teamId, String statusId) {
        return jdbc.sql("""
                SELECT COUNT(DISTINCT t.id) FROM tasks t
                JOIN versions v ON v.id = t.version_id
                JOIN task_assignees ta ON ta.task_id = t.id AND ta.left_at IS NULL
                WHERE v.team_id = :teamId AND v.status = 'ACTIVE' AND ta.status_id = :statusId
                """).param("teamId", teamId).param("statusId", statusId).query(Long.class).single();
    }

    public void setInitial(String teamId, String statusId) {
        jdbc.sql("""
                UPDATE team_task_statuses SET is_default_initial = 0
                WHERE team_id = :teamId AND is_default_initial = 1
                """).param("teamId", teamId).update();
        jdbc.sql("""
                UPDATE team_task_statuses SET is_default_initial = 1, lock_version = lock_version + 1
                WHERE id = :id AND team_id = :teamId AND is_deleted = 0
                """).param("id", statusId).param("teamId", teamId).update();
    }

    public long countActiveByCategory(String teamId, String category) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM team_task_statuses
                WHERE team_id = :teamId AND is_deleted = 0 AND category = :category
                """).param("teamId", teamId).param("category", category).query(Long.class).single();
    }
}