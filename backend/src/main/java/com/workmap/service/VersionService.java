package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.common.Validation;
import com.workmap.dto.Requests;
import com.workmap.mapper.StatusDao;
import com.workmap.mapper.TaskAssigneeDao;
import com.workmap.mapper.TaskDao;
import com.workmap.mapper.TaskDeadlineDao;
import com.workmap.mapper.TeamDao;
import com.workmap.mapper.VersionDao;
import com.workmap.model.Task;
import com.workmap.model.TaskAssignee;
import com.workmap.model.TaskAssigneeView;
import com.workmap.model.TaskDeadlineHistory;
import com.workmap.model.TaskNote;
import com.workmap.model.TaskStatus;
import com.workmap.model.Team;
import com.workmap.model.Version;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class VersionService {

    private final VersionDao versionDao;
    private final TeamDao teamDao;
    private final StatusDao statusDao;
    private final TaskDao taskDao;
    private final TaskAssigneeDao assigneeDao;
    private final TaskDeadlineDao deadlineDao;
    private final TeamService teamService;
    private final NotificationService notificationService;
    private final EventHub eventHub;
    private final AuditService auditService;
    private final TaskAggregationService aggregationService;

    public VersionService(VersionDao versionDao, TeamDao teamDao, StatusDao statusDao, TaskDao taskDao,
                          TaskAssigneeDao assigneeDao, TaskDeadlineDao deadlineDao,
                          TeamService teamService, NotificationService notificationService,
                          EventHub eventHub, AuditService auditService,
                          TaskAggregationService aggregationService) {
        this.versionDao = versionDao;
        this.teamDao = teamDao;
        this.statusDao = statusDao;
        this.taskDao = taskDao;
        this.assigneeDao = assigneeDao;
        this.deadlineDao = deadlineDao;
        this.teamService = teamService;
        this.notificationService = notificationService;
        this.eventHub = eventHub;
        this.auditService = auditService;
        this.aggregationService = aggregationService;
    }

    public List<Map<String, Object>> list(SessionUser actor, String teamId) {
        teamService.requireMember(teamId, actor.id());
        return versionDao.listByTeam(teamId).stream().map(Views::version).toList();
    }

    @Transactional
    public Map<String, Object> create(SessionUser actor, String teamId, Requests.CreateVersion req) {
        teamService.requireManagerOfActiveTeam(teamId, actor.id());
        Team team = teamService.requireTeam(teamId);
        String name = Validation.required(req.name(), "版本名称", 40);
        boolean setDefault = Boolean.TRUE.equals(req.setDefault());
        List<String> carryoverTaskIds = req.carryoverTaskIds() == null ? List.of() : req.carryoverTaskIds();
        if (!carryoverTaskIds.isEmpty() && !setDefault) {
            throw ApiException.badRequest("跨版本结转需同时将新版本设为默认版本");
        }

        Version oldDefault = versionDao.findDefault(teamId).orElse(null);
        if (setDefault) {
            versionDao.clearDefault(teamId);
        }
        String now = Hashes.now();
        Version version = new Version(Ids.newId("ver"), teamId, name, setDefault, "ACTIVE",
                0, actor.id(), now);
        versionDao.insert(version);

        int carried = 0;
        List<String> carriedTaskIds = new ArrayList<>();
        if (!carryoverTaskIds.isEmpty()) {
            if (oldDefault == null) {
                throw ApiException.conflict("NO_DEFAULT_VERSION", "当前团队没有可结转的原默认版本");
            }
            carried = carryover(actor, team, oldDefault, version, carryoverTaskIds,
                    req.reassignments() == null ? Map.of() : req.reassignments(),
                    req.assigneeReassignments() == null ? Map.of() : req.assigneeReassignments(),
                    Boolean.TRUE.equals(req.resetProgress()), now, carriedTaskIds);
        }

        auditService.log("VERSION_CREATE", "TEAM", teamId, team.name(),
                Map.of("versionName", name, "setDefault", setDefault, "carried", carried));
        eventHub.broadcast(teamDao.listActiveMemberUserIds(teamId), "workspace_changed",
                Map.of("teamId", teamId, "versionId", version.id(), "reason", "VERSION_CREATED"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", Views.version(versionDao.findById(version.id()).orElse(version)));
        out.put("carriedOverCount", carried);
        out.put("carriedTaskIds", carriedTaskIds);
        return out;
    }

    private int carryover(SessionUser actor, Team team, Version oldVersion, Version newVersion,
                          List<String> taskIds, Map<String, String> legacyReassignments,
                          Map<String, Map<String, String>> assigneeReassignments,
                          boolean resetProgress, String now, List<String> carriedTaskIds) {
        Set<String> requested = new LinkedHashSet<>(taskIds);
        String oldVersionName = oldVersion.name();
        TaskStatus initial = statusDao.findInitial(team.id())
                .orElseThrow(() -> ApiException.conflict("NO_INITIAL_STATUS", "团队缺少默认初始状态"));
        Map<String, List<Task>> carriedByUser = new LinkedHashMap<>();
        int count = 0;
        for (String taskId : requested) {
            Task task = taskDao.findById(taskId)
                    .orElseThrow(() -> ApiException.badRequest("要结转的任务不存在: " + taskId));
            if (!task.versionId().equals(oldVersion.id())) {
                throw ApiException.badRequest("任务《" + task.title() + "》不属于原默认版本，无法结转");
            }
            if (task.isCarriedOver()) {
                throw ApiException.conflict("TASK_LOCKED_CARRIED_OVER", "任务《" + task.title() + "》已结转锁定");
            }
            List<TaskAssigneeView> oldAssignments = assigneeDao.listActiveByTask(taskId);
            List<TaskAssigneeView> carryable = oldAssignments.stream()
                    .filter(a -> !"DONE".equals(a.statusCategory()) && !"CANCELLED".equals(a.statusCategory()))
                    .toList();
            if (carryable.isEmpty()) {
                continue;
            }
            Map<String, String> perAssignee = assigneeReassignments.getOrDefault(taskId, Map.of());
            String legacyTarget = legacyReassignments.get(taskId);
            Set<String> targetUsers = new LinkedHashSet<>();
            List<TaskAssignee> newAssignments = new ArrayList<>();
            for (TaskAssigneeView old : carryable) {
                String newUserId = perAssignee.getOrDefault(old.userId(), old.userId());
                if (legacyTarget != null && carryable.size() == 1) {
                    newUserId = legacyTarget;
                }
                teamService.requireMember(team.id(), newUserId);
                if (!targetUsers.add(newUserId)) {
                    throw ApiException.badRequest("任务《" + task.title() + "》结转后存在重复负责人");
                }
                String statusId = statusDao.findActiveById(old.statusId())
                        .filter(s -> s.teamId().equals(team.id()))
                        .map(TaskStatus::id).orElse(initial.id());
                int progress = resetProgress ? 0 : old.progress();
                int initialProgress = resetProgress ? 0 : old.progress();
                newAssignments.add(new TaskAssignee(Ids.newId("ta"), null, newUserId,
                        progress, initialProgress, statusId, 0, now, null, now, now));
            }
            String primary = newAssignments.get(0).userId();
            String newTaskId = Ids.newId("task");
            Task clone = new Task(newTaskId, newVersion.id(), primary, task.title(), task.description(),
                    0, 0, initial.id(), task.rootTaskId() == null ? task.id() : task.rootTaskId(),
                    task.id(), task.carryoverCount() + 1, "ACTIVE", 0, now, actor.id(), now, now,
                    task.acceptanceAt(), task.originalAcceptanceAt(), task.acceptanceSetBy(),
                    task.acceptanceSetAt(), task.extensionCount(), task.everExtended(),
                    task.lastExtensionAt());
            taskDao.insert(clone);
            for (TaskAssignee row : newAssignments) {
                assigneeDao.insert(new TaskAssignee(Ids.newId("ta"), newTaskId, row.userId(),
                        row.progress(), row.initialProgress(), row.statusId(), 0, now, null, now, now));
            }
            for (TaskDeadlineHistory h : deadlineDao.listByTask(task.id())) {
                deadlineDao.insert(new TaskDeadlineHistory(Ids.newId("tdh"), newTaskId,
                        h.eventType(), h.oldAcceptanceAt(), h.newAcceptanceAt(), h.operatorId(),
                        h.operatorName(), h.reason(), h.extensionNo(), h.createdAt()));
            }
            aggregationService.recalc(newTaskId);
            taskDao.lockCarriedOver(task.id(), now);

            String names = newAssignments.stream()
                    .map(a -> teamDao.findActiveMember(team.id(), a.userId())
                            .map(m -> m.displayName()).orElse(a.userId()))
                    .reduce((a, b) -> a + "、" + b).orElse("");
            taskDao.insertNote(systemNote(task.id(), actor,
                    "任务已结转至新版本《" + newVersion.name() + "》，原负责人 " + names + " 的快照已锁定",
                    task.progress(), initial.name(), now));
            taskDao.insertNote(systemNote(newTaskId, actor,
                    "延续自版本《" + oldVersionName + "》，第 " + clone.carryoverCount() + " 次结转，负责人 "
                            + names, task.progress(), initial.name(), now));
            for (TaskAssignee row : newAssignments) {
                carriedByUser.computeIfAbsent(row.userId(), k -> new ArrayList<>()).add(clone);
            }
            carriedTaskIds.add(newTaskId);
            count++;
        }
        carriedByUser.forEach((recipientId, tasks) ->
                notificationService.carriedOverBatch(recipientId, team, newVersion, tasks, oldVersionName));
        return count;
    }

    private TaskNote systemNote(String taskId, SessionUser author, String content, Integer progress,
                                String statusName, String now) {
        return new TaskNote(Ids.newId("note"), taskId, author.id(), author.displayName(), content,
                progress, statusName, "SYSTEM", now, null, null);
    }

    @Transactional
    public Map<String, Object> setDefault(SessionUser actor, String versionId, Integer expectedLock) {
        Version version = versionDao.findById(versionId)
                .orElseThrow(() -> ApiException.notFound("版本不存在"));
        Team team = teamService.requireActiveTeam(version.teamId());
        teamService.requireManager(version.teamId(), actor.id());
        if (version.isArchived()) {
            throw ApiException.forbidden("VERSION_ARCHIVED", "已归档版本不能设为默认版本");
        }
        if (version.isDefault()) {
            return Views.version(version);
        }
        if (expectedLock != null && version.lockVersion() != expectedLock) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "版本已被其他成员更新，请刷新后重试");
        }
        versionDao.clearDefault(version.teamId());
        if (versionDao.markDefault(versionId, expectedLock) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "版本已被其他成员更新，请刷新后重试");
        }
        auditService.log("VERSION_SET_DEFAULT", "TEAM", team.id(), team.name(),
                Map.of("versionName", version.name()));
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", team.id(), "versionId", versionId, "reason", "VERSION_DEFAULT_CHANGED"));
        return Views.version(versionDao.findById(versionId).orElseThrow());
    }

    public Map<String, Object> updateStatus(SessionUser actor, String versionId, Requests.VersionStatus req) {
        Version version = versionDao.findById(versionId)
                .orElseThrow(() -> ApiException.notFound("版本不存在"));
        Team team = teamService.requireActiveTeam(version.teamId());
        teamService.requireManager(version.teamId(), actor.id());
        String status = req.status();
        if (!"ACTIVE".equals(status) && !"ARCHIVED".equals(status)) {
            throw ApiException.badRequest("版本状态仅支持 ACTIVE / ARCHIVED");
        }
        if (status.equals(version.status())) {
            return Views.version(version);
        }
        if ("ARCHIVED".equals(status) && version.isDefault()) {
            throw ApiException.conflict("VERSION_DEFAULT_ARCHIVED", "不能归档当前默认版本，请先切换默认版本");
        }
        int expectedLock = req.lockVersion() == null ? version.lockVersion() : req.lockVersion();
        if (versionDao.updateStatus(versionId, status, expectedLock) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "版本已被其他成员更新，请刷新后重试");
        }
        auditService.log("VERSION_STATUS", "TEAM", team.id(), team.name(),
                Map.of("versionName", version.name(), "status", status));
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", team.id(), "versionId", versionId, "reason", "VERSION_STATUS_CHANGED"));
        return Views.version(versionDao.findById(versionId).orElseThrow());
    }

    public Version requireVersionForMember(String versionId, String userId) {
        Version version = versionDao.findById(versionId)
                .orElseThrow(() -> ApiException.notFound("版本不存在"));
        teamService.requireMember(version.teamId(), userId);
        return version;
    }
}