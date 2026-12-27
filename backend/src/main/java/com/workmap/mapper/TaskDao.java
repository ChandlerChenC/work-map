package com.workmap.mapper;

import com.workmap.model.Task;
import com.workmap.model.TaskNote;
import com.workmap.model.TaskView;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class TaskDao {

    private static final String VIEW_SELECT = """
            SELECT t.*, au.display_name AS assignee_name,
                   s.name AS status_name, s.color_hex AS status_color, s.category AS status_category,
                   v.name AS version_name, v.status AS version_status, v.team_id AS team_id,
                   tm.name AS team_name, tm.status AS team_status,
                   (SELECT COUNT(*) FROM task_notes n WHERE n.task_id = t.id) AS notes_count,
                   (SELECT n.content FROM task_notes n WHERE n.task_id = t.id AND n.note_type = 'USER'
                    ORDER BY n.created_at DESC LIMIT 1) AS latest_note,
                   (SELECT nu.display_name FROM task_notes n JOIN users nu ON nu.id = n.author_id
                    WHERE n.task_id = t.id AND n.note_type = 'USER' ORDER BY n.created_at DESC LIMIT 1) AS latest_note_author,
                   (SELECT n.created_at FROM task_notes n WHERE n.task_id = t.id AND n.note_type = 'USER'
                    ORDER BY n.created_at DESC LIMIT 1) AS latest_note_at,
                   (SELECT n.note_type FROM task_notes n WHERE n.task_id = t.id AND n.note_type = 'USER'
                    ORDER BY n.created_at DESC LIMIT 1) AS latest_note_type
            FROM tasks t
            JOIN users au ON au.id = t.assignee_id
            JOIN team_task_statuses s ON s.id = t.status_id
            JOIN versions v ON v.id = t.version_id
            JOIN teams tm ON tm.id = v.team_id
            """;

    private static final String TODO_SELECT = """
            SELECT t.id, t.version_id, ta.user_id AS assignee_id, u.display_name AS assignee_name,
                   t.title, t.description, ta.progress AS progress, ta.initial_progress AS initial_progress,
                   ta.status_id AS status_id, s.name AS status_name, s.color_hex AS status_color,
                   s.category AS status_category, t.root_task_id, t.prev_task_id, t.carryover_count,
                   t.carryover_status, t.lock_version, ta.assigned_at AS assigned_at,
                   t.acceptance_at, t.original_acceptance_at, t.acceptance_set_by,
                   t.acceptance_set_at, t.extension_count, t.ever_extended, t.last_extension_at,
                   t.created_by, t.created_at, t.updated_at,
                   v.name AS version_name, v.status AS version_status, v.team_id AS team_id,
                   tm.name AS team_name, tm.status AS team_status,
                   (SELECT COUNT(*) FROM task_notes n WHERE n.task_id = t.id) AS notes_count,
                   (SELECT n.content FROM task_notes n WHERE n.task_id = t.id AND n.note_type = 'USER'
                    ORDER BY n.created_at DESC LIMIT 1) AS latest_note,
                   (SELECT nu.display_name FROM task_notes n JOIN users nu ON nu.id = n.author_id
                    WHERE n.task_id = t.id AND n.note_type = 'USER' ORDER BY n.created_at DESC LIMIT 1) AS latest_note_author,
                   (SELECT n.created_at FROM task_notes n WHERE n.task_id = t.id AND n.note_type = 'USER'
                    ORDER BY n.created_at DESC LIMIT 1) AS latest_note_at,
                   (SELECT n.note_type FROM task_notes n WHERE n.task_id = t.id AND n.note_type = 'USER'
                    ORDER BY n.created_at DESC LIMIT 1) AS latest_note_type
            FROM task_assignees ta
            JOIN tasks t ON t.id = ta.task_id
            JOIN users u ON u.id = ta.user_id
            JOIN team_task_statuses s ON s.id = ta.status_id
            JOIN versions v ON v.id = t.version_id
            JOIN teams tm ON tm.id = v.team_id
            """;

    private final JdbcClient jdbc;
    private final TaskAssigneeDao assigneeDao;

    public TaskDao(JdbcClient jdbc, TaskAssigneeDao assigneeDao) {
        this.jdbc = jdbc;
        this.assigneeDao = assigneeDao;
    }

    private static Task mapTask(ResultSet rs, int rowNum) throws SQLException {
        return new Task(
                rs.getString("id"),
                rs.getString("version_id"),
                rs.getString("assignee_id"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getInt("progress"),
                rs.getInt("initial_progress"),
                rs.getString("status_id"),
                rs.getString("root_task_id"),
                rs.getString("prev_task_id"),
                rs.getInt("carryover_count"),
                rs.getString("carryover_status"),
                rs.getInt("lock_version"),
                rs.getString("assigned_at"),
                rs.getString("created_by"),
                rs.getString("created_at"),
                rs.getString("updated_at"),
                rs.getString("acceptance_at"),
                rs.getString("original_acceptance_at"),
                rs.getString("acceptance_set_by"),
                rs.getString("acceptance_set_at"),
                rs.getInt("extension_count"),
                rs.getInt("ever_extended") != 0,
                rs.getString("last_extension_at")
        );
    }

    private static TaskView mapView(ResultSet rs, int rowNum) throws SQLException {
        return new TaskView(
                rs.getString("id"),
                rs.getString("version_id"),
                rs.getString("assignee_id"),
                rs.getString("assignee_name"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getInt("progress"),
                rs.getInt("initial_progress"),
                rs.getString("status_id"),
                rs.getString("status_name"),
                rs.getString("status_color"),
                rs.getString("status_category"),
                rs.getString("root_task_id"),
                rs.getString("prev_task_id"),
                rs.getInt("carryover_count"),
                rs.getString("carryover_status"),
                rs.getInt("lock_version"),
                rs.getString("assigned_at"),
                rs.getString("created_by"),
                rs.getString("created_at"),
                rs.getString("updated_at"),
                rs.getString("version_name"),
                rs.getString("version_status"),
                rs.getString("team_id"),
                rs.getString("team_name"),
                rs.getString("team_status"),
                rs.getInt("notes_count"),
                rs.getString("latest_note"),
                rs.getString("latest_note_author"),
                rs.getString("latest_note_at"),
                rs.getString("latest_note_type"),
                List.of(),
                0,
                0,
                rs.getString("acceptance_at"),
                rs.getString("original_acceptance_at"),
                rs.getString("acceptance_set_by"),
                rs.getString("acceptance_set_at"),
                rs.getInt("extension_count"),
                rs.getInt("ever_extended") != 0,
                rs.getString("last_extension_at")
        );
    }

    private TaskView enrich(TaskView view) {
        return view.withAssignees(assigneeDao.listActiveByTask(view.id()));
    }

    private List<TaskView> enrich(List<TaskView> views) {
        if (views.isEmpty()) {
            return views;
        }
        Map<String, List<com.workmap.model.TaskAssigneeView>> assignees =
                assigneeDao.listActiveByTaskIds(views.stream().map(TaskView::id).toList());
        return views.stream()
                .map(v -> v.withAssignees(assignees.getOrDefault(v.id(), List.of())))
                .toList();
    }

    public void insert(Task t) {
        jdbc.sql("""
                INSERT INTO tasks(id, version_id, assignee_id, title, description, progress, initial_progress,
                                  status_id, root_task_id, prev_task_id, carryover_count, carryover_status,
                                  lock_version, assigned_at, created_by, created_at, updated_at,
                                  acceptance_at, original_acceptance_at, acceptance_set_by, acceptance_set_at,
                                  extension_count, ever_extended, last_extension_at)
                VALUES(:id, :versionId, :assigneeId, :title, :description, :progress, :initialProgress,
                       :statusId, :rootTaskId, :prevTaskId, :carryoverCount, :carryoverStatus,
                       0, :assignedAt, :createdBy, :createdAt, :updatedAt,
                       :acceptanceAt, :originalAcceptanceAt, :acceptanceSetBy, :acceptanceSetAt,
                       :extensionCount, :everExtended, :lastExtensionAt)
                """)
                .param("id", t.id())
                .param("versionId", t.versionId())
                .param("assigneeId", t.assigneeId())
                .param("title", t.title())
                .param("description", t.description())
                .param("progress", t.progress())
                .param("initialProgress", t.initialProgress())
                .param("statusId", t.statusId())
                .param("rootTaskId", t.rootTaskId())
                .param("prevTaskId", t.prevTaskId())
                .param("carryoverCount", t.carryoverCount())
                .param("carryoverStatus", t.carryoverStatus())
                .param("assignedAt", t.assignedAt())
                .param("createdBy", t.createdBy())
                .param("createdAt", t.createdAt())
                .param("updatedAt", t.updatedAt())
                .param("acceptanceAt", t.acceptanceAt())
                .param("originalAcceptanceAt", t.originalAcceptanceAt())
                .param("acceptanceSetBy", t.acceptanceSetBy())
                .param("acceptanceSetAt", t.acceptanceSetAt())
                .param("extensionCount", t.extensionCount())
                .param("everExtended", t.everExtended() ? 1 : 0)
                .param("lastExtensionAt", t.lastExtensionAt())
                .update();
    }

    public Optional<Task> findById(String id) {
        return jdbc.sql("SELECT * FROM tasks WHERE id = :id").param("id", id)
                .query(TaskDao::mapTask).optional();
    }

    public Optional<TaskView> findView(String id) {
        return jdbc.sql(VIEW_SELECT + " WHERE t.id = :id").param("id", id)
                .query(TaskDao::mapView).optional().map(this::enrich);
    }

    public List<TaskView> listViewsByVersion(String versionId) {
        List<TaskView> views = jdbc.sql(VIEW_SELECT + """
                WHERE t.version_id = :versionId
                ORDER BY t.created_at ASC
                """).param("versionId", versionId).query(TaskDao::mapView).list();
        return enrich(views);
    }

    public List<TaskView> listViewsByVersionForAssignee(String versionId, String userId) {
        List<TaskView> views = jdbc.sql(VIEW_SELECT + """
                WHERE t.version_id = :versionId
                  AND EXISTS (SELECT 1 FROM task_assignees ta
                              WHERE ta.task_id = t.id AND ta.user_id = :userId AND ta.left_at IS NULL)
                ORDER BY t.created_at ASC
                """).param("versionId", versionId).param("userId", userId)
                .query(TaskDao::mapView).list();
        return enrich(views);
    }

    /** 返回当前用户自己的分配行口径（进度/状态为个人口径），用于跨团队待办。 */
    public List<TaskView> listTodos(String userId) {
        List<TaskView> views = jdbc.sql(TODO_SELECT + """
                WHERE ta.user_id = :userId AND ta.left_at IS NULL
                  AND tm.status = 'ACTIVE' AND v.is_default = 1 AND v.status = 'ACTIVE'
                  AND s.category NOT IN ('DONE', 'CANCELLED')
                ORDER BY CASE s.category
                             WHEN 'BLOCKED' THEN 0 WHEN 'ON_HOLD' THEN 1
                             WHEN 'IN_PROGRESS' THEN 2 ELSE 3 END,
                         t.carryover_count DESC, t.created_at DESC
                """).param("userId", userId).query(TaskDao::mapView).list();
        return enrich(views);
    }

    public int updateMetadata(String id, String title, String description, int expectedLock, String now) {
        return jdbc.sql("""
                UPDATE tasks SET title = :title, description = :description,
                    lock_version = lock_version + 1, updated_at = :now
                WHERE id = :id AND lock_version = :lock AND carryover_status <> 'CARRIED_OVER'
                """)
                .param("title", title).param("description", description)
                .param("now", now).param("id", id).param("lock", expectedLock).update();
    }

    /** 由 TaskAggregationService 在成员明细变化后写回任务级汇总。 */
    public int updateAggregate(String id, int progress, int initialProgress, String statusId,
                               String carryoverStatus, String now) {
        return jdbc.sql("""
                UPDATE tasks SET progress = :progress, initial_progress = :initialProgress,
                    status_id = :statusId, carryover_status = :carryoverStatus,
                    lock_version = lock_version + 1, updated_at = :now
                WHERE id = :id AND carryover_status <> 'CARRIED_OVER'
                """)
                .param("progress", progress).param("initialProgress", initialProgress)
                .param("statusId", statusId).param("carryoverStatus", carryoverStatus)
                .param("now", now).param("id", id).update();
    }

    public int bumpLock(String id, int expectedLock, String now) {
        return jdbc.sql("""
                UPDATE tasks SET lock_version = lock_version + 1, updated_at = :now
                WHERE id = :id AND lock_version = :lock AND carryover_status <> 'CARRIED_OVER'
                """).param("now", now).param("id", id).param("lock", expectedLock).update();
    }

    public int updatePrimaryAssignee(String taskId, String userId, String now) {
        return jdbc.sql("""
                UPDATE tasks SET assignee_id = :userId, assigned_at = :now, updated_at = :now
                WHERE id = :id
                """).param("userId", userId).param("now", now).param("id", taskId).update();
    }

    public int setCarryoverStatus(String id, String status, String now) {
        return jdbc.sql("""
                UPDATE tasks SET carryover_status = :status, updated_at = :now WHERE id = :id
                """).param("status", status).param("now", now).param("id", id).update();
    }

    public int lockCarriedOver(String id, String now) {
        return jdbc.sql("""
                UPDATE tasks SET carryover_status = 'CARRIED_OVER', lock_version = lock_version + 1, updated_at = :now
                WHERE id = :id AND carryover_status <> 'CARRIED_OVER'
                """).param("now", now).param("id", id).update();
    }

    public List<Task> listCarryoverCandidates(String versionId) {
        return jdbc.sql("""
                SELECT t.* FROM tasks t
                WHERE t.version_id = :versionId AND t.carryover_status = 'ACTIVE'
                  AND EXISTS (
                      SELECT 1 FROM task_assignees ta
                      JOIN team_task_statuses s ON s.id = ta.status_id
                      WHERE ta.task_id = t.id AND ta.left_at IS NULL
                        AND s.category NOT IN ('DONE', 'CANCELLED')
                  )
                ORDER BY t.created_at ASC
                """).param("versionId", versionId).query(TaskDao::mapTask).list();
    }

    public Optional<TaskView> findViewByPrevTaskId(String prevTaskId) {
        return jdbc.sql(VIEW_SELECT + " WHERE t.prev_task_id = :prevId LIMIT 1")
                .param("prevId", prevTaskId).query(TaskDao::mapView).optional().map(this::enrich);
    }

    public long countByVersion(String versionId) {
        return jdbc.sql("SELECT COUNT(*) FROM tasks WHERE version_id = :versionId")
                .param("versionId", versionId).query(Long.class).single();
    }

    public int updateAcceptance(String id, String acceptanceAt, String originalAcceptanceAt,
                                String setBy, String setAt, int extensionCount, boolean everExtended,
                                String lastExtensionAt, int expectedLock, String now) {
        return jdbc.sql("""
                UPDATE tasks SET acceptance_at = :acceptanceAt,
                    original_acceptance_at = :originalAcceptanceAt,
                    acceptance_set_by = :setBy, acceptance_set_at = :setAt,
                    extension_count = :extensionCount, ever_extended = :everExtended,
                    last_extension_at = :lastExtensionAt,
                    lock_version = lock_version + 1, updated_at = :now
                WHERE id = :id AND lock_version = :lock AND carryover_status <> 'CARRIED_OVER'
                """)
                .param("acceptanceAt", acceptanceAt)
                .param("originalAcceptanceAt", originalAcceptanceAt)
                .param("setBy", setBy).param("setAt", setAt)
                .param("extensionCount", extensionCount)
                .param("everExtended", everExtended ? 1 : 0)
                .param("lastExtensionAt", lastExtensionAt)
                .param("now", now).param("id", id).param("lock", expectedLock).update();
    }

    // ---------------- notes ----------------

    private static TaskNote mapNote(ResultSet rs, int rowNum) throws SQLException {
        int progress = rs.getInt("progress_snapshot");
        Integer progressValue = rs.wasNull() ? null : progress;
        return new TaskNote(
                rs.getString("id"),
                rs.getString("task_id"),
                rs.getString("author_id"),
                rs.getString("author_name"),
                rs.getString("content"),
                progressValue,
                rs.getString("status_name_snapshot"),
                rs.getString("note_type"),
                rs.getString("created_at"),
                rs.getString("version_id"),
                rs.getString("version_name")
        );
    }

    public void insertNote(TaskNote n) {
        jdbc.sql("""
                INSERT INTO task_notes(id, task_id, author_id, content, progress_snapshot,
                                       status_name_snapshot, note_type, created_at)
                VALUES(:id, :taskId, :authorId, :content, :progress, :statusName, :noteType, :createdAt)
                """)
                .param("id", n.id()).param("taskId", n.taskId()).param("authorId", n.authorId())
                .param("content", n.content()).param("progress", n.progressSnapshot())
                .param("statusName", n.statusNameSnapshot()).param("noteType", n.noteType())
                .param("createdAt", n.createdAt()).update();
    }

    /** 按 root_task_id 跨版本聚合完整备注时间轴。 */
    public List<TaskNote> listNotesByRoot(String taskId) {
        return jdbc.sql("""
                SELECT n.*, u.display_name AS author_name, v.id AS version_id, v.name AS version_name
                FROM task_notes n
                JOIN tasks t ON t.id = n.task_id
                JOIN users u ON u.id = n.author_id
                JOIN versions v ON v.id = t.version_id
                WHERE t.root_task_id = (SELECT COALESCE(root_task_id, id) FROM tasks WHERE id = :taskId)
                ORDER BY n.created_at ASC
                """).param("taskId", taskId).query(TaskDao::mapNote).list();
    }

    public Optional<String> latestNoteContent(String taskId) {
        return jdbc.sql("""
                SELECT content FROM task_notes WHERE task_id = :taskId
                ORDER BY created_at DESC LIMIT 1
                """).param("taskId", taskId).query(String.class).optional();
    }
}