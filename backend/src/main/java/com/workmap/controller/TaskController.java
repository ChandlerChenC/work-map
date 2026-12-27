package com.workmap.controller;

import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.TaskService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping("/versions/{versionId}/tasks")
    public Map<String, Object> create(@CurrentUser SessionUser user, @PathVariable String versionId,
                                      @RequestBody Requests.CreateTask req) {
        return taskService.create(user, versionId, req);
    }

    @PatchMapping("/tasks/{taskId}")
    public Map<String, Object> patch(@CurrentUser SessionUser user, @PathVariable String taskId,
                                     @RequestBody Requests.PatchTask req) {
        return taskService.patch(user, taskId, req);
    }

    @PatchMapping("/tasks/{taskId}/assignees")
    public Map<String, Object> updateAssignees(@CurrentUser SessionUser user, @PathVariable String taskId,
                                               @RequestBody Requests.UpdateAssignees req) {
        return taskService.updateAssignees(user, taskId, req);
    }

    @PatchMapping("/tasks/{taskId}/acceptance")
    public Map<String, Object> setAcceptance(@CurrentUser SessionUser user, @PathVariable String taskId,
                                             @RequestBody Requests.SetAcceptance req) {
        return taskService.setAcceptance(user, taskId, req);
    }

    @PostMapping("/tasks/{taskId}/extensions")
    public Map<String, Object> extendAcceptance(@CurrentUser SessionUser user, @PathVariable String taskId,
                                                @RequestBody Requests.ExtendAcceptance req) {
        return taskService.extendAcceptance(user, taskId, req);
    }

    @GetMapping("/tasks/{taskId}/deadline-history")
    public List<Map<String, Object>> deadlineHistory(@CurrentUser SessionUser user, @PathVariable String taskId) {
        return taskService.deadlineHistory(user, taskId);
    }

    @PatchMapping("/tasks/{taskId}/progress")
    public Map<String, Object> progress(@CurrentUser SessionUser user, @PathVariable String taskId,
                                        @RequestBody Requests.UpdateProgress req) {
        return taskService.updateProgress(user, taskId, req);
    }

    @GetMapping("/tasks/{taskId}/notes")
    public List<Map<String, Object>> notes(@CurrentUser SessionUser user, @PathVariable String taskId) {
        return taskService.notes(user, taskId);
    }

    @PostMapping("/tasks/{taskId}/notes")
    public Map<String, Object> addNote(@CurrentUser SessionUser user, @PathVariable String taskId,
                                       @RequestBody Requests.CreateNote req) {
        return taskService.addNote(user, taskId, req);
    }
}