package com.workmap.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.dto.Requests;
import com.workmap.mapper.NotificationDao;
import com.workmap.model.Notification;
import com.workmap.model.Task;
import com.workmap.model.Team;
import com.workmap.model.Version;
import com.workmap.security.SessionUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationDao notificationDao;
    private final EventHub eventHub;
    private final ObjectMapper objectMapper;

    public NotificationService(NotificationDao notificationDao, EventHub eventHub, ObjectMapper objectMapper) {
        this.notificationDao = notificationDao;
        this.eventHub = eventHub;
        this.objectMapper = objectMapper;
    }

    public void taskAssigned(String recipientId, Team team, Version version, Task task, String managerName) {
        create(recipientId, team, version, task, "TASK_ASSIGNED",
                "你收到新任务《" + task.title() + "》",
                Map.of("managerName", managerName, "taskTitle", task.title()));
    }

    public void reassignedIn(String recipientId, Team team, Version version, Task task,
                             String managerName, String fromName) {
        create(recipientId, team, version, task, "TASK_REASSIGNED_IN",
                "管理者将任务《" + task.title() + "》改派给你",
                Map.of("managerName", managerName, "fromName", fromName, "taskTitle", task.title()));
    }

    public void reassignedOut(String recipientId, Team team, Version version, Task task,
                              String managerName, String toName) {
        create(recipientId, team, version, task, "TASK_REASSIGNED_OUT",
                "你的任务《" + task.title() + "》已被管理者改派给" + toName + "，无需继续跟进",
                Map.of("managerName", managerName, "toName", toName, "taskTitle", task.title()));
    }

    public void memberAdded(String recipientId, Team team, Version version, Task task,
                            String managerName) {
        create(recipientId, team, version, task, "TASK_REASSIGNED_IN",
                "你被加入协同任务《" + task.title() + "》",
                Map.of("managerName", managerName, "taskTitle", task.title(), "action", "ADDED"));
    }

    public void memberRemoved(String recipientId, Team team, Version version, Task task,
                              String removedName) {
        create(recipientId, team, version, task, "TASK_REASSIGNED_OUT",
                "你已被移出任务《" + task.title() + "》，无需继续跟进",
                Map.of("removedName", removedName, "taskTitle", task.title(), "action", "REMOVED"));
    }

    public void noteAdded(String recipientId, Team team, Version version, Task task,
                          String authorName, String summary) {
        String text = summary == null ? "" : (summary.length() > 60 ? summary.substring(0, 60) + "…" : summary);
        create(recipientId, team, version, task, "TASK_NOTE_ADDED",
                authorName + " 在任务《" + task.title() + "》中追加了备注：" + text,
                Map.of("authorName", authorName, "summary", text, "taskTitle", task.title()));
    }

    public void carriedOver(String recipientId, Team team, Version newVersion, Task task,
                            String fromVersionName, int count) {
        create(recipientId, team, newVersion, task, "VERSION_CARRIED_OVER",
                "团队已切换至新版本 " + newVersion.name() + "，你的任务《" + task.title() + "》已延续",
                Map.of("fromVersionName", fromVersionName, "count", count, "taskTitle", task.title()));
    }

    public void carriedOverBatch(String recipientId, Team team, Version newVersion, List<Task> tasks,
                                 String fromVersionName) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        Task first = tasks.get(0);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("fromVersionName", fromVersionName);
        payload.put("count", tasks.size());
        payload.put("taskIds", tasks.stream().map(Task::id).toList());
        payload.put("taskTitles", tasks.stream().map(Task::title).limit(10).toList());
        create(recipientId, team, newVersion, first, "VERSION_CARRIED_OVER",
                "团队已切换至新版本 " + newVersion.name() + "，你有 " + tasks.size() + " 项任务已延续",
                payload);
    }

    private void create(String recipientId, Team team, Version version, Task task, String eventType,
                        String title, Map<String, Object> payload) {
        try {
            Map<String, Object> fullPayload = new LinkedHashMap<>(payload);
            fullPayload.put("teamId", team.id());
            fullPayload.put("teamName", team.name());
            fullPayload.put("versionId", version.id());
            fullPayload.put("versionName", version.name());
            fullPayload.put("taskId", task.id());
            Notification n = new Notification(Ids.newId("n"), recipientId, team.id(), version.id(), task.id(),
                    team.name(), version.name(), eventType, title,
                    objectMapper.writeValueAsString(fullPayload), false, Hashes.now());
            notificationDao.insert(n);
            eventHub.sendToUser(recipientId, "notification", view(n));
        } catch (Exception e) {
            log.warn("创建站内通知失败: {}", e.getMessage());
        }
    }

    public List<Map<String, Object>> list(SessionUser user, boolean unreadOnly, int limit) {
        int safeLimit = Math.max(1, Math.min(200, limit));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Notification n : notificationDao.list(user.id(), unreadOnly, safeLimit)) {
            result.add(view(n));
        }
        return result;
    }

    public Map<String, Object> view(Notification n) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", n.id());
        map.put("teamId", n.teamId());
        map.put("teamName", n.teamName());
        map.put("versionId", n.versionId());
        map.put("versionName", n.versionName());
        map.put("taskId", n.taskId());
        map.put("eventType", n.eventType());
        map.put("title", n.title());
        map.put("isRead", n.read());
        map.put("createdAt", n.createdAt());
        if (n.payloadJson() != null) {
            try {
                map.put("payload", objectMapper.readValue(n.payloadJson(), new TypeReference<Map<String, Object>>() {
                }));
            } catch (Exception e) {
                map.put("payload", null);
            }
        }
        return map;
    }

    public long unreadCount(String userId) {
        return notificationDao.unreadCount(userId);
    }

    public Map<String, Long> unreadByTeam(String userId) {
        return notificationDao.unreadCountsByTeam(userId);
    }

    public Map<String, String> highlightTags(String userId) {
        Map<String, String> tags = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : notificationDao.unreadTaskHighlights(userId)) {
            if (!tags.containsKey(e.getKey())) {
                tags.put(e.getKey(),
                        "TASK_ASSIGNED".equals(e.getValue()) ? "NEW" : "REASSIGNED_IN");
            }
        }
        return tags;
    }

    public int markRead(SessionUser user, Requests.ReadNotifications req) {
        if (Boolean.TRUE.equals(req.all())) {
            return notificationDao.markAllRead(user.id());
        }
        if (req.taskId() != null && !req.taskId().isBlank()) {
            return notificationDao.markReadByTask(user.id(), req.taskId());
        }
        if (req.ids() != null && !req.ids().isEmpty()) {
            return notificationDao.markRead(user.id(), req.ids());
        }
        return notificationDao.markAllRead(user.id());
    }
}