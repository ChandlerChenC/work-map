package com.workmap.service;

import com.workmap.common.Hashes;
import com.workmap.mapper.StatusDao;
import com.workmap.mapper.TaskAssigneeDao;
import com.workmap.mapper.TaskDao;
import com.workmap.mapper.VersionDao;
import com.workmap.model.Task;
import com.workmap.model.TaskAssigneeView;
import com.workmap.model.TaskStatus;
import com.workmap.model.Version;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 任务级汇总字段由 task_assignees 明细推导，避免多处手写汇总口径。
 * 完成判定：未取消成员全部 DONE 才算任务 DONE；任一未取消成员 BLOCKED 则整体 BLOCKED。
 */
@Service
public class TaskAggregationService {

    private final TaskDao taskDao;
    private final TaskAssigneeDao assigneeDao;
    private final VersionDao versionDao;
    private final StatusDao statusDao;

    public TaskAggregationService(TaskDao taskDao, TaskAssigneeDao assigneeDao,
                                  VersionDao versionDao, StatusDao statusDao) {
        this.taskDao = taskDao;
        this.assigneeDao = assigneeDao;
        this.versionDao = versionDao;
        this.statusDao = statusDao;
    }

    public void recalc(String taskId) {
        Task task = taskDao.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        List<TaskAssigneeView> active = assigneeDao.listActiveByTask(taskId);
        if (active.isEmpty()) {
            return;
        }
        List<TaskAssigneeView> effective = active.stream()
                .filter(a -> !a.isCancelled())
                .toList();
        String category = rollupCategory(active, effective);
        int progress = averageProgress(effective);
        int initial = averageInitial(effective);
        Version version = versionDao.findById(task.versionId()).orElse(null);
        TaskStatus status = version == null ? null
                : statusDao.findFirstByCategory(version.teamId(), category).orElse(null);
        String statusId = status == null ? task.statusId() : status.id();
        String carryoverStatus = "DONE".equals(category) ? "DONE" : "ACTIVE";
        taskDao.updateAggregate(taskId, progress, initial, statusId, carryoverStatus, Hashes.now());
        boolean primaryActive = active.stream().anyMatch(a -> a.userId().equals(task.assigneeId()));
        if (!primaryActive) {
            taskDao.updatePrimaryAssignee(taskId, effective.isEmpty() ? active.get(0).userId()
                    : effective.get(0).userId(), Hashes.now());
        }
    }

    public void recalcAll(Collection<String> taskIds) {
        if (taskIds == null) {
            return;
        }
        for (String id : new LinkedHashSet<>(taskIds)) {
            recalc(id);
        }
    }

    public void recalcTasksUsingStatus(String teamId, String statusId) {
        recalcAll(assigneeDao.listActiveTaskIdsUsingStatus(teamId, statusId));
    }

    private static int averageProgress(List<TaskAssigneeView> effective) {
        if (effective.isEmpty()) {
            return 0;
        }
        int sum = effective.stream().mapToInt(TaskAssigneeView::progress).sum();
        return Math.round((float) sum / effective.size());
    }

    private static int averageInitial(List<TaskAssigneeView> effective) {
        if (effective.isEmpty()) {
            return 0;
        }
        int sum = effective.stream().mapToInt(TaskAssigneeView::initialProgress).sum();
        return Math.round((float) sum / effective.size());
    }

    private static String rollupCategory(List<TaskAssigneeView> active, List<TaskAssigneeView> effective) {
        if (active.isEmpty()) {
            return "TODO";
        }
        if (effective.isEmpty()) {
            return "CANCELLED";
        }
        boolean allDone = effective.stream().allMatch(TaskAssigneeView::isDone);
        if (allDone) {
            return "DONE";
        }
        if (effective.stream().anyMatch(a -> "BLOCKED".equals(a.statusCategory()))) {
            return "BLOCKED";
        }
        if (effective.stream().anyMatch(a -> "IN_PROGRESS".equals(a.statusCategory()))) {
            return "IN_PROGRESS";
        }
        if (effective.stream().anyMatch(a -> "ON_HOLD".equals(a.statusCategory()))) {
            return "ON_HOLD";
        }
        return "TODO";
    }
}