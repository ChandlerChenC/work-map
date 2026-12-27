package com.workmap.service;

import com.workmap.mapper.TaskDao;
import com.workmap.model.TaskView;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TodoService {

    private final TaskDao taskDao;
    private final NotificationService notificationService;

    public TodoService(TaskDao taskDao, NotificationService notificationService) {
        this.taskDao = taskDao;
        this.notificationService = notificationService;
    }

    public Map<String, Object> myTodos(SessionUser actor) {
        List<TaskView> todos = taskDao.listTodos(actor.id());
        Map<String, String> highlights = notificationService.highlightTags(actor.id());
        List<Map<String, Object>> items = new ArrayList<>();
        for (TaskView t : todos) {
            Map<String, Object> item = new LinkedHashMap<>(Views.task(t));
            item.put("highlightTag", highlights.get(t.id()));
            item.put("hasUnread", highlights.containsKey(t.id()));
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("unreadNotificationCount", notificationService.unreadCount(actor.id()));
        return result;
    }
}