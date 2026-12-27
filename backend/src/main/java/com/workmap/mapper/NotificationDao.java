package com.workmap.mapper;

import com.workmap.model.Notification;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Repository
public class NotificationDao {

    private final JdbcClient jdbc;

    public NotificationDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Notification map(ResultSet rs, int rowNum) throws SQLException {
        return new Notification(
                rs.getString("id"),
                rs.getString("recipient_id"),
                rs.getString("team_id"),
                rs.getString("version_id"),
                rs.getString("task_id"),
                rs.getString("team_name"),
                rs.getString("version_name"),
                rs.getString("event_type"),
                rs.getString("title"),
                rs.getString("payload_json"),
                rs.getInt("is_read") != 0,
                rs.getString("created_at")
        );
    }

    public void insert(Notification n) {
        jdbc.sql("""
                INSERT INTO notifications(id, recipient_id, team_id, version_id, task_id, event_type,
                                          title, payload_json, is_read, created_at)
                VALUES(:id, :recipientId, :teamId, :versionId, :taskId, :eventType,
                       :title, :payload, 0, :createdAt)
                """)
                .param("id", n.id()).param("recipientId", n.recipientId()).param("teamId", n.teamId())
                .param("versionId", n.versionId()).param("taskId", n.taskId()).param("eventType", n.eventType())
                .param("title", n.title()).param("payload", n.payloadJson())
                .param("createdAt", n.createdAt()).update();
    }

    public List<Notification> list(String recipientId, boolean unreadOnly, int limit) {
        String sql = """
                SELECT n.*, tm.name AS team_name, v.name AS version_name
                FROM notifications n
                LEFT JOIN teams tm ON tm.id = n.team_id
                LEFT JOIN versions v ON v.id = n.version_id
                WHERE n.recipient_id = :uid
                """ + (unreadOnly ? " AND n.is_read = 0" : "") + """
                ORDER BY n.created_at DESC LIMIT :limit
                """;
        return jdbc.sql(sql).param("uid", recipientId).param("limit", limit)
                .query(NotificationDao::map).list();
    }

    public long unreadCount(String recipientId) {
        return jdbc.sql("SELECT COUNT(*) FROM notifications WHERE recipient_id = :uid AND is_read = 0")
                .param("uid", recipientId).query(Long.class).single();
    }

    public Map<String, Long> unreadCountsByTeam(String recipientId) {
        return jdbc.sql("""
                SELECT team_id, COUNT(*) AS c FROM notifications
                WHERE recipient_id = :uid AND is_read = 0 AND team_id IS NOT NULL
                GROUP BY team_id
                """).param("uid", recipientId)
                .query((rs, i) -> Map.entry(rs.getString("team_id"), rs.getLong("c")))
                .list().stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** 未读的“新派/改派转入”通知，用于导图节点高亮标签。 */
    public List<Map.Entry<String, String>> unreadTaskHighlights(String recipientId) {
        return jdbc.sql("""
                SELECT task_id, event_type FROM notifications
                WHERE recipient_id = :uid AND is_read = 0 AND task_id IS NOT NULL
                  AND event_type IN ('TASK_ASSIGNED', 'TASK_REASSIGNED_IN')
                ORDER BY created_at DESC
                """).param("uid", recipientId)
                .query((rs, i) -> Map.entry(rs.getString("task_id"), rs.getString("event_type")))
                .list();
    }

    public int markRead(String recipientId, List<String> ids) {
        int sum = 0;
        for (String id : ids) {
            sum += jdbc.sql("UPDATE notifications SET is_read = 1 WHERE id = :id AND recipient_id = :uid")
                    .param("id", id).param("uid", recipientId).update();
        }
        return sum;
    }

    public int markReadByTask(String recipientId, String taskId) {
        return jdbc.sql("""
                UPDATE notifications SET is_read = 1 WHERE recipient_id = :uid AND task_id = :taskId
                """).param("uid", recipientId).param("taskId", taskId).update();
    }

    public int markAllRead(String recipientId) {
        return jdbc.sql("UPDATE notifications SET is_read = 1 WHERE recipient_id = :uid AND is_read = 0")
                .param("uid", recipientId).update();
    }
}