package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.mapper.StatusDao;
import com.workmap.mapper.TaskDao;
import com.workmap.mapper.TeamDao;
import com.workmap.mapper.VersionDao;
import com.workmap.model.TaskAssigneeView;
import com.workmap.model.TaskView;
import com.workmap.model.Team;
import com.workmap.model.TeamMember;
import com.workmap.model.Version;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class MindmapService {

    private final TeamDao teamDao;
    private final VersionDao versionDao;
    private final StatusDao statusDao;
    private final TaskDao taskDao;
    private final TeamService teamService;
    private final NotificationService notificationService;
    private final SettingsService settingsService;

    public MindmapService(TeamDao teamDao, VersionDao versionDao, StatusDao statusDao, TaskDao taskDao,
                          TeamService teamService, NotificationService notificationService,
                          SettingsService settingsService) {
        this.teamDao = teamDao;
        this.versionDao = versionDao;
        this.statusDao = statusDao;
        this.taskDao = taskDao;
        this.teamService = teamService;
        this.notificationService = notificationService;
        this.settingsService = settingsService;
    }

    public Map<String, Object> workspace(SessionUser actor) {
        List<Team> teams = teamDao.listActiveTeamsForUser(actor.id());
        Map<String, Long> unreadByTeam = notificationService.unreadByTeam(actor.id());
        List<Map<String, Object>> teamViews = new ArrayList<>();
        String focusedTeamId = null;

        for (Team team : teams) {
            TeamMember membership = teamDao.findActiveMember(team.id(), actor.id()).orElse(null);
            if (membership == null) {
                continue;
            }
            if (focusedTeamId == null && membership.isManager()) {
                focusedTeamId = team.id();
            }
            Map<String, Object> view = teamSummary(team, membership,
                    unreadByTeam.getOrDefault(team.id(), 0L));
            teamViews.add(view);
        }
        if (focusedTeamId == null && !teamViews.isEmpty()) {
            focusedTeamId = (String) teamViews.get(0).get("id");
        }
        if (focusedTeamId != null) {
            Team focused = teamDao.findTeam(focusedTeamId).orElse(null);
            TeamMember membership = focused == null ? null
                    : teamDao.findActiveMember(focused.id(), actor.id()).orElse(null);
            Version defaultVersion = focused == null ? null : versionDao.findDefault(focused.id()).orElse(null);
            if (focused != null && membership != null && defaultVersion != null) {
                for (Map<String, Object> view : teamViews) {
                    if (focused.id().equals(view.get("id"))) {
                        view.put("tree", buildTree(focused, defaultVersion, membership, actor));
                        break;
                    }
                }
            }
        }

        Map<String, Object> workspace = new LinkedHashMap<>();
        workspace.put("userId", actor.id());
        workspace.put("userName", actor.displayName());
        workspace.put("accountLevel", actor.accountLevel());
        workspace.put("defaultFocusedTeamId", focusedTeamId);
        workspace.put("unreadNotificationCount", notificationService.unreadCount(actor.id()));
        workspace.put("canCreateTeam", actor.isSupervisor() && settingsService.allowCreateTeamBySupervisor());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("workspace", workspace);
        result.put("teams", teamViews);
        return result;
    }

    public Map<String, Object> versionTree(SessionUser actor, String teamId, String versionId) {
        Team team = teamService.requireTeam(teamId);
        TeamMember membership = teamService.requireMember(teamId, actor.id());
        Version version = versionDao.findById(versionId)
                .filter(v -> v.teamId().equals(teamId))
                .orElseThrow(() -> ApiException.notFound("版本不存在"));
        long unread = notificationService.unreadByTeam(actor.id()).getOrDefault(teamId, 0L);
        Map<String, Object> view = teamSummary(team, membership, unread);
        view.put("tree", buildTree(team, version, membership, actor));
        return view;
    }

    public Map<String, Object> teamSummary(Team team, TeamMember membership, long unreadCount) {
        boolean manager = membership.isManager();
        boolean teamActive = team.isActive();
        Version defaultVersion = versionDao.findDefault(team.id()).orElse(null);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("avgProgress", 0);
        summary.put("effectiveTasks", 0);
        summary.put("blockedTasks", 0);
        summary.put("carryoverWarningCount", 0);
        if (defaultVersion != null) {
            summary = computeSummary(taskDao.listViewsByVersion(defaultVersion.id()));
        }

        Map<String, Object> permissions = new LinkedHashMap<>();
        permissions.put("canManageMembers", manager && teamActive);
        permissions.put("canManageStatuses", manager && teamActive);
        permissions.put("canCreateVersion", manager && teamActive);
        permissions.put("canAssignTask", manager && teamActive);
        permissions.put("canExportReview", true);

        List<Map<String, Object>> statuses = statusDao.listByTeam(team.id()).stream()
                .map(Views::status).toList();
        List<Map<String, Object>> versions = versionDao.listByTeam(team.id()).stream()
                .map(Views::version).toList();

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", team.id());
        view.put("name", team.name());
        view.put("description", team.description());
        view.put("status", team.status());
        view.put("myRole", membership.role());
        view.put("unreadCount", unreadCount);
        view.put("permissions", permissions);
        view.put("statuses", statuses);
        view.put("summary", summary);
        view.put("activeVersionId", defaultVersion == null ? null : defaultVersion.id());
        view.put("versions", versions);
        return view;
    }

    private Map<String, Object> computeSummary(List<TaskView> tasks) {
        int progressSum = 0;
        int effective = 0;
        int blocked = 0;
        int warnings = 0;
        for (TaskView t : tasks) {
            if ("CANCELLED".equals(t.statusCategory())) {
                continue;
            }
            effective++;
            progressSum += t.progress();
            if ("BLOCKED".equals(t.statusCategory())) {
                blocked++;
            }
            if (t.carryoverCount() >= 2 && !"DONE".equals(t.statusCategory())) {
                warnings++;
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("avgProgress", effective == 0 ? 0 : Math.round((float) progressSum / effective));
        summary.put("effectiveTasks", effective);
        summary.put("blockedTasks", blocked);
        summary.put("carryoverWarningCount", warnings);
        return summary;
    }

    public Map<String, Object> buildTree(Team team, Version version, TeamMember membership, SessionUser actor) {
        boolean manager = membership.isManager();
        boolean writableVersion = team.isActive() && !version.isArchived();
        List<TaskView> tasks = manager
                ? taskDao.listViewsByVersion(version.id())
                : taskDao.listViewsByVersionForAssignee(version.id(), actor.id());
        Map<String, String> highlights = notificationService.highlightTags(actor.id());

        Map<String, MemberInfo> memberInfos = new LinkedHashMap<>();
        Set<String> activeMemberIds = new LinkedHashSet<>();
        for (TeamMember member : teamDao.listActiveMembers(team.id())) {
            activeMemberIds.add(member.userId());
            memberInfos.put(member.userId(), new MemberInfo(member.userId(), member.displayName(),
                    member.avatar(), member.role(), false));
        }

        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        Set<String> distinctTaskIds = new LinkedHashSet<>();
        for (TaskView task : tasks) {
            distinctTaskIds.add(task.id());
            for (TaskAssigneeView assignment : task.assignees()) {
                if (!assignment.isActive()) {
                    continue;
                }
                if (!manager && !assignment.userId().equals(actor.id())) {
                    continue;
                }
                if (!memberInfos.containsKey(assignment.userId())) {
                    memberInfos.put(assignment.userId(), new MemberInfo(assignment.userId(),
                            assignment.userName(), assignment.avatar(), null, true));
                }
                grouped.computeIfAbsent(assignment.userId(), k -> new ArrayList<>())
                        .add(taskNode(task, assignment, version, team, membership, highlights, writableVersion));
            }
        }

        List<Map<String, Object>> members = new ArrayList<>();
        if (manager) {
            for (MemberInfo info : memberInfos.values()) {
                List<Map<String, Object>> branchTasks = grouped.getOrDefault(info.userId(), List.of());
                members.add(memberNode(info, membership.userId(), branchTasks));
            }
        } else {
            MemberInfo self = memberInfos.get(membership.userId());
            members.add(memberNode(self == null
                    ? new MemberInfo(membership.userId(), membership.displayName(), membership.avatar(),
                    membership.role(), false) : self,
                    membership.userId(), grouped.getOrDefault(membership.userId(), List.of())));
        }

        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("versionId", version.id());
        tree.put("versionName", version.name());
        tree.put("status", version.status());
        tree.put("layoutMode", manager ? "BY_MEMBER" : "FLAT_SELF");
        tree.put("taskCount", distinctTaskIds.size());
        tree.put("members", members);
        return tree;
    }

    private Map<String, Object> memberNode(MemberInfo info, String selfId,
                                           List<Map<String, Object>> tasks) {
        int effective = 0;
        int sum = 0;
        for (Map<String, Object> t : tasks) {
            if (!"CANCELLED".equals(t.get("statusCategory"))) {
                effective++;
                sum += (Integer) t.get("progress");
            }
        }
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("userId", info.userId());
        node.put("name", info.displayName());
        node.put("avatar", info.avatar());
        node.put("role", info.role());
        node.put("isLeft", info.isLeft());
        node.put("isSelf", info.userId().equals(selfId));
        node.put("avgProgress", effective == 0 ? 0 : Math.round((float) sum / effective));
        node.put("taskCount", tasks.size());
        node.put("tasks", tasks);
        return node;
    }

    private Map<String, Object> taskNode(TaskView t, TaskAssigneeView assignment, Version version,
                                         Team team, TeamMember membership,
                                         Map<String, String> highlights, boolean writableVersion) {
        Map<String, Object> node = Views.task(t);
        boolean manager = membership.isManager();
        boolean locked = t.isCarriedOver();
        node.put("progress", assignment.progress());
        node.put("initialProgress", assignment.initialProgress());
        node.put("statusId", assignment.statusId());
        node.put("statusName", assignment.statusName());
        node.put("statusColor", assignment.statusColor());
        node.put("statusCategory", assignment.statusCategory());
        node.put("assigneeId", assignment.userId());
        node.put("assigneeName", assignment.userName());
        node.put("assignedAt", assignment.assignedAt());
        node.put("lockVersion", assignment.lockVersion());
        node.put("currentAssigneeId", assignment.userId());
        node.put("overallProgress", t.progress());
        node.put("overallLockVersion", t.lockVersion());
        node.put("overallInitialProgress", t.initialProgress());
        node.put("overallStatusId", t.statusId());
        node.put("overallStatusName", t.statusName());
        node.put("overallStatusColor", t.statusColor());
        node.put("overallStatusCategory", t.statusCategory());
        node.put("allDone", t.isDone());
        node.put("hasUnread", highlights.containsKey(t.id()));
        node.put("highlightTag", highlights.get(t.id()));
        node.put("isBlocked", "BLOCKED".equals(assignment.statusCategory()));

        Map<String, Object> permissions = new LinkedHashMap<>();
        boolean canEdit = writableVersion && !locked
                && (manager || assignment.userId().equals(membership.userId()));
        permissions.put("canEditProgress", canEdit);
        permissions.put("canAddNote", canEdit);
        permissions.put("canReassign", writableVersion && !locked && manager);
        node.put("permissions", permissions);

        Map<String, Object> from = null;
        if (t.prevTaskId() != null) {
            TaskView prev = taskDao.findView(t.prevTaskId()).orElse(null);
            if (prev != null) {
                from = new LinkedHashMap<>();
                from.put("versionId", prev.versionId());
                from.put("versionName", prev.versionName());
                from.put("taskId", prev.id());
                from.put("title", prev.title());
            }
        }
        Map<String, Object> to = null;
        if (locked) {
            TaskView next = taskDao.findViewByPrevTaskId(t.id()).orElse(null);
            if (next != null) {
                to = new LinkedHashMap<>();
                to.put("versionId", next.versionId());
                to.put("versionName", next.versionName());
                to.put("taskId", next.id());
                to.put("title", next.title());
            }
        }
        Map<String, Object> carryover = new LinkedHashMap<>();
        carryover.put("rootTaskId", t.rootTaskId());
        carryover.put("status", t.carryoverStatus());
        carryover.put("count", t.carryoverCount());
        carryover.put("from", from);
        carryover.put("to", to);
        node.put("carryover", carryover);
        return node;
    }

    private record MemberInfo(String userId, String displayName, String avatar,
                              String role, boolean isLeft) {
    }
}