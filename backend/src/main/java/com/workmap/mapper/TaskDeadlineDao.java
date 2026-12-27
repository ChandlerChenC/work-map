package com.workmap.mapper;

import com.workmap.model.TaskDeadlineHistory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

@Repository
public class TaskDeadlineDao {

    private final JdbcClient jdbc;

    public TaskDeadlineDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static TaskDeadlineHistory map(ResultSet rs, int rowNum) throws SQLException {
        int extensionNo = rs.getInt("extension_no");
        Integer extensionNoValue = rs.wasNull() ? null : extensionNo;
        return new TaskDeadlineHistory(
                rs.getString("id"),
                rs.getString("task_id"),
                rs.getString("event_type"),
                rs.getString("old_acceptance_at"),
                rs.getString("new_acceptance_at"),
                rs.getString("operator_id"),
                rs.getString("operator_name"),
                rs.getString("reason"),
                extensionNoValue,
                rs.getString("created_at")
        );
    }

    public void insert(TaskDeadlineHistory h) {
        jdbc.sql("""
                INSERT INTO task_deadline_history(id, task_id, event_type, old_acceptance_at,
                                                  new_acceptance_at, operator_id, reason, extension_no, created_at)
                VALUES(:id, :taskId, :eventType, :oldAt, :newAt, :operatorId, :reason, :extensionNo, :createdAt)
                """)
                .param("id", h.id()).param("taskId", h.taskId()).param("eventType", h.eventType())
                .param("oldAt", h.oldAcceptanceAt()).param("newAt", h.newAcceptanceAt())
                .param("operatorId", h.operatorId()).param("reason", h.reason())
                .param("extensionNo", h.extensionNo()).param("createdAt", h.createdAt())
                .update();
    }

    public List<TaskDeadlineHistory> listByTask(String taskId) {
        return jdbc.sql("""
                SELECT h.*, u.display_name AS operator_name
                FROM task_deadline_history h
                JOIN users u ON u.id = h.operator_id
                WHERE h.task_id = :taskId
                ORDER BY h.created_at ASC
                """).param("taskId", taskId).query(TaskDeadlineDao::map).list();
    }
}