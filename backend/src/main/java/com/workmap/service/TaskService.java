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
import com.workmap.model.TaskView;
import com.workmap.model.Team;
import com.workmap.model.TeamMember;
import com.workmap.model.Version;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TaskService {

    private final TaskDao taskDao;
    private final TaskAssigneeDao assigneeDao;
    private final TaskDeadlineDao deadlineDao;
    private final VersionDao versionDao;
    private final TeamDao teamDao;
    private final StatusDao statusDao;
    private final TeamService teamService;
    private final NotificationService notificationService;
    private final EventHub eventHub;
    private final AuditService auditService;
    private final TaskAggregationService aggregationService;

    public TaskService(TaskDao taskDao, TaskAssigneeDao assigneeDao, TaskDeadlineDao deadlineDao,
                       VersionDao versionDao, TeamDao teamDao, StatusDao statusDao,
                       TeamService teamService, NotificationService notificationService,
                       EventHub eventHub, AuditService auditService,
                       TaskAggregationService aggregationService) {
        this.taskDao = taskDao;
        this.assigneeDao = assigneeDao;
        this.deadlineDao = deadlineDao;
        this.versionDao = versionDao;
        this.teamDao = teamDao;
        this.statusDao = statusDao;
        this.teamService = teamService;
        this.notificationService = notificationService;
        this.eventHub = eventHub;
        this.auditService = auditService;
        this.aggregationService = aggregationService;
    }

    @Transactional
    public Map<String, Object> create(SessionUser actor, String versionId, Requests.CreateTask req) {
        Version version = versionDao.findById(versionId)
                .orElseThrow(() -> ApiException.notFound("版本不存在"));
        Team team = teamService.requireActiveTeam(version.teamId());
        teamService.requireManager(team.id(), actor.id());
        if (version.isArchived()) {
            throw ApiException.forbidden("VERSION_ARCHIVED", "历史归档版本为只读快照，不能分配新任务");
        }
        String title = Validation.required(req.title(), "任务标题", 200);
        String description = Validation.optional(req.description(), 5000);
        List<String> assigneeIds = normalizeAssigneeIds(req);
        if (assigneeIds.isEmpty()) {
            throw ApiException.badRequest("请至少选择一名负责人");
        }
        List<TeamMember> assignees = new ArrayList<>();
        for (String userId : assigneeIds) {
            assignees.add(teamService.requireMember(team.id(), userId));
        }
        TaskStatus status;
        if (req.statusId() == null || req.statusId().isBlank()) {
            status = statusDao.findInitial(team.id())
                    .orElseThrow(() -> ApiException.conflict("NO_INITIAL_STATUS", "团队缺少默认初始状态"));
        } else {
            status = statusDao.findActiveById(req.statusId())
                    .filter(s -> s.teamId().equals(team.id()))
                    .orElseThrow(() -> ApiException.badRequest("任务状态不属于当前团队"));
        }
        String now = Hashes.now();
        String taskId = Ids.newId("task");
        Task task = new Task(taskId, version.id(), assignees.get(0).userId(), title, description,
                0, 0, status.id(), taskId, null, 0, "ACTIVE", 0, now, actor.id(), now, now,
                null, null, null, null, 0, false, null);
        taskDao.insert(task);
        for (TeamMember member : assignees) {
            assigneeDao.insert(new TaskAssignee(Ids.newId("ta"), taskId, member.userId(),
                    0, 0, status.id(), 0, now, null, now, now));
        }
        String names = assignees.stream().map(TeamMember::displayName).reduce((a, b) -> a + "、" + b).orElse("");
        taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(),
                "任务由 " + actor.displayName() + " 创建并分配给 " + names,
                0, status.name(), "SYSTEM", now, null, null));
        for (TeamMember member : assignees) {
            notificationService.taskAssigned(member.userId(), team, version, task, actor.displayName());
        }
        auditService.log("TASK_CREATE", "TASK", taskId, title,
                Map.of("teamId", team.id(), "versionId", version.id(), "assignees", assigneeIds));
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", team.id(), "versionId", version.id(), "taskId", taskId,
                        "reason", "TASK_CREATED"));
        return Views.task(taskDao.findView(taskId).orElseThrow());
    }

    @Transactional
    public Map<String, Object> patch(SessionUser actor, String taskId, Requests.PatchTask req) {
        TaskView view = requireView(taskId);
        requireWritableContext(view, true);
        teamService.requireManager(view.teamId(), actor.id());
        if (req.title() == null && req.description() == null) {
            throw ApiException.badRequest("没有需要更新的字段");
        }
        if (view.isCarriedOver()) {
            throw ApiException.forbidden("TASK_LOCKED_CARRIED_OVER", "该任务已结转锁定，不能修改");
        }
        String title = req.title() == null ? view.title() : Validation.required(req.title(), "任务标题", 200);
        String description = req.description() == null ? view.description()
                : Validation.optional(req.description(), 5000);
        int expectedLock = req.lockVersion() == null ? view.lockVersion() : req.lockVersion();
        if (taskDao.updateMetadata(taskId, title, description, expectedLock, Hashes.now()) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "任务已被其他成员更新，请刷新后重试");
        }
        Team team = teamService.requireTeam(view.teamId());
        Version version = versionDao.findById(view.versionId()).orElseThrow();
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", team.id(), "versionId", version.id(), "taskId", taskId,
                        "reason", "TASK_UPDATED"));
        return Views.task(taskDao.findView(taskId).orElseThrow());
    }

    /** 管理者调整任务成员集合（新增/移除协作者）。 */
    @Transactional
    public Map<String, Object> updateAssignees(SessionUser actor, String taskId, Requests.UpdateAssignees req) {
        TaskView view = requireView(taskId);
        Version version = requireWritableContext(view, true);
        teamService.requireManager(view.teamId(), actor.id());
        if (view.isCarriedOver()) {
            throw ApiException.forbidden("TASK_LOCKED_CARRIED_OVER", "该任务已结转锁定，不能修改负责人");
        }
        Set<String> desired = new LinkedHashSet<>();
        if (req.assigneeIds() != null) {
            for (String id : req.assigneeIds()) {
                if (id != null && !id.isBlank()) {
                    desired.add(id);
                }
            }
        }
        if (desired.isEmpty()) {
            throw ApiException.badRequest("任务至少需要保留一名负责人");
        }
        for (String userId : desired) {
            teamService.requireMember(view.teamId(), userId);
        }
        Set<String> current = new LinkedHashSet<>();
        for (TaskAssigneeView a : view.assignees()) {
            current.add(a.userId());
        }
        List<String> removed = current.stream().filter(id -> !desired.contains(id)).toList();
        List<String> added = desired.stream().filter(id -> !current.contains(id)).toList();
        if (removed.isEmpty() && added.isEmpty()) {
            return Views.task(view);
        }
        int expectedLock = req.lockVersion() == null ? view.lockVersion() : req.lockVersion();
        String now = Hashes.now();
        if (taskDao.bumpLock(taskId, expectedLock, now) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "任务已被其他成员更新，请刷新后重试");
        }
        Team team = teamService.requireTeam(view.teamId());
        Task taskEntity = taskDao.findById(taskId).orElseThrow();
        TaskStatus initial = statusDao.findInitial(team.id()).orElseThrow(
                () -> ApiException.conflict("NO_INITIAL_STATUS", "团队缺少默认初始状态"));
        List<String> removedNames = new ArrayList<>();
        List<String> addedNames = new ArrayList<>();
        for (String userId : removed) {
            TeamMember member = teamDao.findActiveMember(team.id(), userId).orElse(null);
            String name = member == null ? userId : member.displayName();
            removedNames.add(name);
            assigneeDao.setLeft(taskId, userId, now);
            notificationService.memberRemoved(userId, team, version, taskEntity, name);
            eventHub.sendToUser(userId, "task_reassigned_out",
                    Map.of("teamId", team.id(), "versionId", version.id(), "taskId", taskId,
                            "taskTitle", view.title(),
                            "message", "你已被管理者从任务《" + view.title() + "》中移除，无需继续跟进。"));
        }
        for (String userId : added) {
            TeamMember member = teamService.requireMember(team.id(), userId);
            addedNames.add(member.displayName());
            assigneeDao.insert(new TaskAssignee(Ids.newId("ta"), taskId, userId, 0, 0,
                    initial.id(), 0, now, null, now, now));
            notificationService.memberAdded(userId, team, version, taskEntity, actor.displayName());
        }
        if (!view.assignees().isEmpty() && !desired.contains(view.assigneeId())) {
            String primary = desired.iterator().next();
            taskDao.updatePrimaryAssignee(taskId, primary, now);
        }
        String note = "负责人调整为 " + desiredNames(view, added, removed, team)
                + (addedNames.isEmpty() ? "" : "；新增 " + String.join("、", addedNames))
                + (removedNames.isEmpty() ? "" : "；移除 " + String.join("、", removedNames));
        taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(),
                note, view.progress(), view.statusName(), "SYSTEM", now, null, null));
        aggregationService.recalc(taskId);
        auditService.log("TASK_ASSIGNEES_UPDATE", "TASK", taskId, view.title(),
                Map.of("teamId", team.id(), "added", added, "removed", removed));
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", team.id(), "versionId", version.id(), "taskId", taskId,
                        "reason", "TASK_ASSIGNEES"));
        return Views.task(taskDao.findView(taskId).orElseThrow());
    }

    @Transactional
    public Map<String, Object> updateProgress(SessionUser actor, String taskId, Requests.UpdateProgress req) {
        TaskView view = requireView(taskId);
        Version version = requireWritableContext(view, true);
        TeamMember member = teamService.requireMember(view.teamId(), actor.id());
        if (view.isCarriedOver()) {
            throw ApiException.forbidden("TASK_LOCKED_CARRIED_OVER", "该任务已结转锁定，不能修改进度");
        }
        String targetUserId = req.assigneeId() == null || req.assigneeId().isBlank()
                ? actor.id() : req.assigneeId();
        if (!member.isManager() && !targetUserId.equals(actor.id())) {
            throw ApiException.forbidden("ASSIGNEE_ONLY", "开发者只能更新自己的任务进度");
        }
        TaskAssigneeView assignment = view.assignmentOf(targetUserId);
        if (assignment == null) {
            throw ApiException.forbidden("ASSIGNEE_ONLY", "该成员不在任务负责人列表中");
        }
        TaskStatus newStatus;
        if (req.statusId() == null || req.statusId().isBlank()) {
            newStatus = statusDao.findActiveById(assignment.statusId())
                    .filter(s -> s.teamId().equals(view.teamId())).orElse(null);
            if (newStatus == null) {
                newStatus = statusDao.findInitial(view.teamId())
                        .orElseThrow(() -> ApiException.conflict("NO_INITIAL_STATUS", "团队缺少默认初始状态"));
            }
        } else {
            newStatus = statusDao.findActiveById(req.statusId())
                    .filter(s -> s.teamId().equals(view.teamId()))
                    .orElseThrow(() -> ApiException.badRequest("任务状态不属于当前团队"));
        }
        int progress = req.progress() == null ? assignment.progress() : req.progress();
        if (progress < 0 || progress > 100) {
            throw ApiException.badRequest("进度需在 0-100 之间");
        }
        if ("DONE".equals(newStatus.category())) {
            progress = 100;
        }
        int expectedLock = req.lockVersion() == null ? assignment.lockVersion() : req.lockVersion();
        String now = Hashes.now();
        if (assigneeDao.updateProgress(assignment.id(), progress, newStatus.id(), expectedLock, now) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "该成员进度已被更新，请刷新后重试");
        }
        boolean statusChanged = !newStatus.id().equals(assignment.statusId());
        if (statusChanged) {
            taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(),
                    assignment.userName() + " 的任务状态由「" + assignment.statusName() + "」变更为「"
                            + newStatus.name() + "」，进度 " + progress + "%",
                    progress, newStatus.name(), "SYSTEM", now, null, null));
        }
        String note = Validation.optional(req.note(), 4000);
        Team team = teamService.requireTeam(view.teamId());
        Task entity = taskDao.findById(taskId).orElseThrow();
        if (note != null) {
            taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(), note,
                    progress, newStatus.name(), "USER", now, null, null));
            for (TaskAssigneeView a : view.assignees()) {
                if (!a.userId().equals(actor.id())) {
                    notificationService.noteAdded(a.userId(), team, version, entity,
                            actor.displayName(), note);
                }
            }
        }
        aggregationService.recalc(taskId);
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", view.teamId(), "versionId", version.id(), "taskId", taskId,
                        "reason", "TASK_PROGRESS"));
        return Views.task(taskDao.findView(taskId).orElseThrow());
    }

    @Transactional
    public Map<String, Object> addNote(SessionUser actor, String taskId, Requests.CreateNote req) {
        TaskView view = requireView(taskId);
        Version version = requireWritableContext(view, true);
        TeamMember member = teamService.requireMember(view.teamId(), actor.id());
        if (view.isCarriedOver()) {
            throw ApiException.forbidden("TASK_LOCKED_CARRIED_OVER", "该任务已结转锁定，不能追加备注");
        }
        if (!member.isManager() && !view.hasAssignee(actor.id())) {
            throw ApiException.forbidden("ASSIGNEE_ONLY", "只有任务负责人或团队管理者可以追加备注");
        }
        String content = Validation.required(req.content(), "备注内容", 4000);
        TaskAssigneeView own = view.assignmentOf(actor.id());
        int snapshotProgress = own == null ? view.progress() : own.progress();
        String snapshotStatus = own == null ? view.statusName() : own.statusName();
        String now = Hashes.now();
        taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(), content,
                snapshotProgress, snapshotStatus, "USER", now, null, null));
        Team team = teamService.requireTeam(view.teamId());
        Task entity = taskDao.findById(taskId).orElseThrow();
        for (TaskAssigneeView a : view.assignees()) {
            if (!a.userId().equals(actor.id())) {
                notificationService.noteAdded(a.userId(), team, version, entity,
                        actor.displayName(), content);
            }
        }
        eventHub.broadcast(teamDao.listActiveMemberUserIds(team.id()), "workspace_changed",
                Map.of("teamId", team.id(), "versionId", version.id(), "taskId", taskId,
                        "reason", "TASK_NOTE"));
        return Map.of("ok", true);
    }

    public List<Map<String, Object>> notes(SessionUser actor, String taskId) {
        TaskView view = requireView(taskId);
        teamService.requireMember(view.teamId(), actor.id());
        List<Map<String, Object>> result = new ArrayList<>();
        for (TaskNote n : taskDao.listNotesByRoot(taskId)) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", n.id());
            map.put("taskId", n.taskId());
            map.put("authorId", n.authorId());
            map.put("authorName", n.authorName());
            map.put("content", n.content());
            map.put("progressSnapshot", n.progressSnapshot());
            map.put("statusNameSnapshot", n.statusNameSnapshot());
            map.put("noteType", n.noteType());
            map.put("createdAt", n.createdAt());
            map.put("versionId", n.versionId());
            map.put("versionName", n.versionName());
            result.add(map);
        }
        return result;
    }

    /**
     * 首次设定验收时间，或由主管调整当前验收时间。
     * 开发人员首次设定后不可再直接改；主管调整不增加延期次数。
     */
    @Transactional
    public Map<String, Object> setAcceptance(SessionUser actor, String taskId, Requests.SetAcceptance req) {
        TaskView view = requireView(taskId);
        requireWritableContext(view, true);
        Task task = taskDao.findById(taskId).orElseThrow(() -> ApiException.notFound("任务不存在"));
        TeamMember member = teamService.requireMember(view.teamId(), actor.id());
        boolean manager = member.isManager();
        boolean assignee = view.hasAssignee(actor.id());
        if (!manager && !assignee) {
            throw ApiException.forbidden("ASSIGNEE_ONLY", "只有任务负责人或团队主管可以设置验收时间");
        }
        if (view.isCarriedOver()) {
            throw ApiException.forbidden("TASK_LOCKED_CARRIED_OVER", "该任务已结转锁定，不能修改验收时间");
        }
        Instant newAt = parseAcceptance(req.acceptanceAt());
        int lock = req.lockVersion() == null ? view.lockVersion() : req.lockVersion();
        String now = Hashes.now();
        String oldAt = view.acceptanceAt();
        if (oldAt == null || oldAt.isBlank()) {
            if (!newAt.isAfter(Instant.now())) {
                throw ApiException.badRequest("验收时间必须晚于当前时间");
            }
            if (taskDao.updateAcceptance(taskId, newAt.toString(), newAt.toString(),
                    actor.id(), now, 0, false, null, lock, now) == 0) {
                throw ApiException.conflict("CONCURRENT_MODIFICATION", "任务已被更新，请刷新后重试");
            }
            deadlineDao.insert(new TaskDeadlineHistory(Ids.newId("tdh"), taskId, "INITIAL_SET",
                    null, newAt.toString(), actor.id(), actor.displayName(), null, null, now));
            taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(),
                    "任务验收时间首次设定为 " + displayTime(newAt), view.progress(), view.statusName(),
                    "SYSTEM", now, null, null));
            auditService.log("TASK_ACCEPTANCE_SET", "TASK", taskId, view.title(),
                    Map.of("acceptanceAt", newAt.toString()));
        } else {
            if (!manager) {
                throw ApiException.forbidden("ACCEPTANCE_LOCKED",
                        "验收时间已锁定，开发人员请通过延期申请新的验收时间");
            }
            if (taskDao.updateAcceptance(taskId, newAt.toString(), task.originalAcceptanceAt(),
                    actor.id(), now, task.extensionCount(), task.everExtended(),
                    task.lastExtensionAt(), lock, now) == 0) {
                throw ApiException.conflict("CONCURRENT_MODIFICATION", "任务已被更新，请刷新后重试");
            }
            deadlineDao.insert(new TaskDeadlineHistory(Ids.newId("tdh"), taskId, "MANAGER_CHANGE",
                    oldAt, newAt.toString(), actor.id(), actor.displayName(), null, null, now));
            taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(),
                    "主管将验收时间由 " + displayTime(oldAt) + " 调整为 " + displayTime(newAt),
                    view.progress(), view.statusName(), "SYSTEM", now, null, null));
            auditService.log("TASK_ACCEPTANCE_CHANGE", "TASK", taskId, view.title(),
                    Map.of("old", oldAt, "new", newAt.toString()));
        }
        eventHub.broadcast(teamDao.listActiveMemberUserIds(view.teamId()), "workspace_changed",
                Map.of("teamId", view.teamId(), "versionId", view.versionId(), "taskId", taskId,
                        "reason", "TASK_ACCEPTANCE"));
        return Views.task(taskDao.findView(taskId).orElseThrow());
    }

    /** 开发人员/主管延期：只改当前验收时间，不覆盖首次验收时间；累计延期次数并永久标红。 */
    @Transactional
    public Map<String, Object> extendAcceptance(SessionUser actor, String taskId, Requests.ExtendAcceptance req) {
        TaskView view = requireView(taskId);
        requireWritableContext(view, true);
        Task task = taskDao.findById(taskId).orElseThrow(() -> ApiException.notFound("任务不存在"));
        TeamMember member = teamService.requireMember(view.teamId(), actor.id());
        if (!member.isManager() && !view.hasAssignee(actor.id())) {
            throw ApiException.forbidden("ASSIGNEE_ONLY", "只有任务负责人或团队主管可以延期");
        }
        if (view.isCarriedOver()) {
            throw ApiException.forbidden("TASK_LOCKED_CARRIED_OVER", "该任务已结转锁定，不能延期");
        }
        if (view.acceptanceAt() == null || view.acceptanceAt().isBlank()) {
            throw ApiException.conflict("ACCEPTANCE_NOT_SET", "请先设定首次验收时间后再延期");
        }
        String reason = Validation.required(req.reason(), "延期原因", 500);
        Instant current = parseAcceptance(view.acceptanceAt());
        Instant newAt = parseAcceptance(req.acceptanceAt());
        if (!newAt.isAfter(current)) {
            throw ApiException.badRequest("延期后的验收时间必须晚于当前验收时间");
        }
        if (!newAt.isAfter(Instant.now())) {
            throw ApiException.badRequest("延期后的验收时间必须晚于当前时间");
        }
        int lock = req.lockVersion() == null ? task.lockVersion() : req.lockVersion();
        String now = Hashes.now();
        int newCount = task.extensionCount() + 1;
        if (taskDao.updateAcceptance(taskId, newAt.toString(), task.originalAcceptanceAt(),
                actor.id(), now, newCount, true, now, lock, now) == 0) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "任务已被更新，请刷新后重试");
        }
        deadlineDao.insert(new TaskDeadlineHistory(Ids.newId("tdh"), taskId, "EXTENDED",
                view.acceptanceAt(), newAt.toString(), actor.id(), actor.displayName(),
                reason, newCount, now));
        taskDao.insertNote(new TaskNote(Ids.newId("note"), taskId, actor.id(), actor.displayName(),
                "任务验收时间由 " + displayTime(current) + " 延期至 " + displayTime(newAt)
                        + "（第 " + newCount + " 次延期，原因：" + reason + "）",
                view.progress(), view.statusName(), "SYSTEM", now, null, null));
        auditService.log("TASK_EXTEND", "TASK", taskId, view.title(),
                Map.of("extensionNo", newCount, "old", view.acceptanceAt(), "new", newAt.toString()));
        eventHub.broadcast(teamDao.listActiveMemberUserIds(view.teamId()), "workspace_changed",
                Map.of("teamId", view.teamId(), "versionId", view.versionId(), "taskId", taskId,
                        "reason", "TASK_DEADLINE_EXTENDED"));
        return Views.task(taskDao.findView(taskId).orElseThrow());
    }

    public List<Map<String, Object>> deadlineHistory(SessionUser actor, String taskId) {
        requireViewForMember(taskId, actor.id());
        List<Map<String, Object>> result = new ArrayList<>();
        for (TaskDeadlineHistory h : deadlineDao.listByTask(taskId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", h.id());
            row.put("taskId", h.taskId());
            row.put("eventType", h.eventType());
            row.put("oldAcceptanceAt", h.oldAcceptanceAt());
            row.put("newAcceptanceAt", h.newAcceptanceAt());
            row.put("operatorId", h.operatorId());
            row.put("operatorName", h.operatorName());
            row.put("reason", h.reason());
            row.put("extensionNo", h.extensionNo());
            row.put("createdAt", h.createdAt());
            result.add(row);
        }
        return result;
    }

    private static Instant parseAcceptance(String value) {
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest("请填写验收时间");
        }
        try {
            return Instant.parse(value);
        } catch (Exception e) {
            throw ApiException.badRequest("验收时间格式不正确，应为 ISO-8601 时间");
        }
    }

    private static String displayTime(Instant instant) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                .withZone(ZoneId.systemDefault()).format(instant);
    }

    private static String displayTime(String iso) {
        try {
            return displayTime(Instant.parse(iso));
        } catch (Exception e) {
            return iso;
        }
    }

    public TaskView requireViewForMember(String taskId, String userId) {
        TaskView view = requireView(taskId);
        teamService.requireMember(view.teamId(), userId);
        return view;
    }

    private TaskView requireView(String taskId) {
        return taskDao.findView(taskId).orElseThrow(() -> ApiException.notFound("任务不存在"));
    }

    private List<String> normalizeAssigneeIds(Requests.CreateTask req) {
        Set<String> ids = new LinkedHashSet<>();
        if (req.assigneeIds() != null) {
            for (String id : req.assigneeIds()) {
                if (id != null && !id.isBlank()) {
                    ids.add(id);
                }
            }
        }
        if (ids.isEmpty() && req.assigneeId() != null && !req.assigneeId().isBlank()) {
            ids.add(req.assigneeId());
        }
        return new ArrayList<>(ids);
    }

    private String desiredNames(TaskView view, List<String> added, List<String> removed, Team team) {
        Set<String> names = new LinkedHashSet<>();
        for (TaskAssigneeView a : view.assignees()) {
            if (!removed.contains(a.userId())) {
                names.add(a.userName());
            }
        }
        for (String id : added) {
            teamDao.findActiveMember(team.id(), id).ifPresent(m -> names.add(m.displayName()));
        }
        return String.join("、", names);
    }

    private Version requireWritableContext(TaskView view, boolean requireActiveVersion) {
        if ("ARCHIVED".equals(view.teamStatus())) {
            throw ApiException.forbidden("TEAM_ARCHIVED", "团队已归档，仅可查看历史数据");
        }
        Version version = versionDao.findById(view.versionId())
                .orElseThrow(() -> ApiException.notFound("版本不存在"));
        if (requireActiveVersion && version.isArchived()) {
            throw ApiException.forbidden("VERSION_ARCHIVED", "历史归档版本为只读快照");
        }
        return version;
    }
}