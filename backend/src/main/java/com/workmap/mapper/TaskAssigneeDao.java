package com.workmap.mapper;

import com.workmap.model.TaskAssignee;
import com.workmap.model.TaskAssigneeView;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class TaskAssigneeDao {

    private final JdbcClient jdbc;

    public TaskAssigneeDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static TaskAssigneeView mapView(ResultSet rs, int rowNum) throws SQLException {
        return new TaskAssigneeView(
                rs.getString("id"),
                rs.getString("task_id"),
                rs.getString("user_id"),
                rs.getString("user_name"),
                rs.getString("avatar"),
                rs.getInt("progress"),
                rs.getInt("initial_progress"),
                rs.getString("status_id"),
                rs.getString("status_name"),
                rs.getString("status_color"),
                rs.getString("status_category"),
                rs.getInt("lock_version"),
                rs.getString("assigned_at"),
                rs.getString("left_at")
        );
    }

    private static TaskAssignee mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new TaskAssignee(
                rs.getString("id"),
                rs.getString("task_id"),
                rs.getString("user_id"),
                rs.getInt("progress"),
                rs.getInt("initial_progress"),
                rs.getString("status_id"),
                rs.getInt("lock_version"),
                rs.getString("assigned_at"),
                rs.getString("left_at"),
                rs.getString("created_at"),
                rs.getString("updated_at")
        );
    }

    private static final String VIEW_SELECT = """
            SELECT ta.*, u.display_name AS user_name, u.avatar AS avatar,
                   s.name AS status_name, s.color_hex AS status_color, s.category AS status_category
            FROM task_assignees ta
            JOIN users u ON u.id = ta.user_id
            JOIN team_task_statuses s ON s.id = ta.status_id
            """;

    public void insert(TaskAssignee a) {
        jdbc.sql("""
                INSERT INTO task_assignees(id, task_id, user_id, progress, initial_progress, status_id,
                                           lock_version, assigned_at, left_at, created_at, updated_at)
                VALUES(:id, :taskId, :userId, :progress, :initialProgress, :statusId,
                       0, :assignedAt, NULL, :createdAt, :updatedAt)
                """)
                .param("id", a.id()).param("taskId", a.taskId()).param("userId", a.userId())
                .param("progress", a.progress()).param("initialProgress", a.initialProgress())
                .param("statusId", a.statusId()).param("assignedAt", a.assignedAt())
                .param("createdAt", a.createdAt()).param("updatedAt", a.updatedAt())
                .update();
    }

    public void insertBatch(List<TaskAssignee> rows) {
        for (TaskAssignee row : rows) {
            insert(row);
        }
    }

    public Optional<TaskAssigneeView> findActive(String taskId, String userId) {
        return jdbc.sql(VIEW_SELECT + """
                WHERE ta.task_id = :taskId AND ta.user_id = :userId AND ta.left_at IS NULL
                """).param("taskId", taskId).param("userId", userId)
                .query(TaskAssigneeDao::mapView).optional();
    }

    public Optional<TaskAssigneeView> findView(String id) {
        return jdbc.sql(VIEW_SELECT + " WHERE ta.id = :id AND ta.left_at IS NULL")
                .param("id", id).query(TaskAssigneeDao::mapView).optional();
    }

    public List<TaskAssigneeView> listActiveByTask(String taskId) {
        return jdbc.sql(VIEW_SELECT + """
                WHERE ta.task_id = :taskId AND ta.left_at IS NULL
                ORDER BY ta.assigned_at ASC, u.display_name ASC
                """).param("taskId", taskId).query(TaskAssigneeDao::mapView).list();
    }

    public List<TaskAssignee> listRawActiveByTask(String taskId) {
        return jdbc.sql("""
                SELECT * FROM task_assignees WHERE task_id = :taskId AND left_at IS NULL
                ORDER BY assigned_at ASC
                """).param("taskId", taskId).query(TaskAssigneeDao::mapRow).list();
    }

    public Map<String, List<TaskAssigneeView>> listActiveByTaskIds(Collection<String> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Map.of();
        }
        StringBuilder in = new StringBuilder();
        Map<String, Object> params = new LinkedHashMap<>();
        int index = 0;
        for (String taskId : taskIds) {
            if (index > 0) {
                in.append(",");
            }
            String name = "id" + index;
            in.append(":").append(name);
            params.put(name, taskId);
            index++;
        }
        JdbcClient.StatementSpec spec = jdbc.sql(VIEW_SELECT
                + " WHERE ta.task_id IN (" + in + ") AND ta.left_at IS NULL"
                + " ORDER BY ta.assigned_at ASC, u.display_name ASC");
        for (Map.Entry<String, Object> e : params.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        List<TaskAssigneeView> rows = spec.query(TaskAssigneeDao::mapView).list();
        Map<String, List<TaskAssigneeView>> grouped = new LinkedHashMap<>();
        for (TaskAssigneeView row : rows) {
            grouped.computeIfAbsent(row.taskId(), k -> new ArrayList<>()).add(row);
        }
        return grouped;
    }

    public int updateProgress(String assignmentId, int progress, String statusId,
                              int expectedLock, String now) {
        return jdbc.sql("""
                UPDATE task_assignees
                SET progress = :progress, status_id = :statusId, lock_version = lock_version + 1,
                    updated_at = :now
                WHERE id = :id AND lock_version = :lock AND left_at IS NULL
                """)
                .param("progress", progress).param("statusId", statusId).param("now", now)
                .param("id", assignmentId).param("lock", expectedLock).update();
    }

    public int setLeft(String taskId, String userId, String now) {
        return jdbc.sql("""
                UPDATE task_assignees SET left_at = :now, lock_version = lock_version + 1, updated_at = :now
                WHERE task_id = :taskId AND user_id = :userId AND left_at IS NULL
                """).param("now", now).param("taskId", taskId).param("userId", userId).update();
    }

    public int setLeftById(String id, String now) {
        return jdbc.sql("""
                UPDATE task_assignees SET left_at = :now, lock_version = lock_version + 1, updated_at = :now
                WHERE id = :id AND left_at IS NULL
                """).param("now", now).param("id", id).update();
    }

    public int migrateStatus(String teamId, String fromStatusId, String toStatusId, String now) {
        return jdbc.sql("""
                UPDATE task_assignees
                SET status_id = :toStatus, lock_version = lock_version + 1, updated_at = :now
                WHERE status_id = :fromStatus AND left_at IS NULL
                  AND task_id IN (
                      SELECT t.id FROM tasks t JOIN versions v ON v.id = t.version_id
                      WHERE v.team_id = :teamId AND v.status = 'ACTIVE'
                  )
                """)
                .param("toStatus", toStatusId).param("now", now).param("fromStatus", fromStatusId)
                .param("teamId", teamId).update();
    }

    public List<String> listActiveTaskIdsUsingStatus(String teamId, String statusId) {
        return jdbc.sql("""
                SELECT DISTINCT ta.task_id FROM task_assignees ta
                JOIN tasks t ON t.id = ta.task_id
                JOIN versions v ON v.id = t.version_id
                WHERE ta.status_id = :statusId AND ta.left_at IS NULL
                  AND v.team_id = :teamId AND v.status = 'ACTIVE'
                """).param("statusId", statusId).param("teamId", teamId)
                .query(String.class).list();
    }

    public long countDistinctActiveTasksForUser(String userId) {
        return jdbc.sql("""
                SELECT COUNT(DISTINCT ta.task_id)
                FROM task_assignees ta
                JOIN tasks t ON t.id = ta.task_id
                JOIN versions v ON v.id = t.version_id
                JOIN teams tm ON tm.id = v.team_id
                WHERE ta.user_id = :uid AND ta.left_at IS NULL
                  AND tm.status = 'ACTIVE' AND t.carryover_status <> 'CARRIED_OVER'
                """).param("uid", userId).query(Long.class).single();
    }

    public int countActiveByTask(String taskId) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM task_assignees WHERE task_id = :taskId AND left_at IS NULL
                """).param("taskId", taskId).query(Integer.class).single();
    }
}