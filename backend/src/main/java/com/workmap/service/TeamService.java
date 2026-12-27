package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.common.Validation;
import com.workmap.dto.Requests;
import com.workmap.mapper.AccountDao;
import com.workmap.mapper.StatusDao;
import com.workmap.mapper.TeamDao;
import com.workmap.model.TaskStatus;
import com.workmap.model.Team;
import com.workmap.model.TeamMember;
import com.workmap.model.User;
import com.workmap.security.SessionUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TeamService {

    private final TeamDao teamDao;
    private final StatusDao statusDao;
    private final AccountDao accountDao;
    private final SettingsService settingsService;
    private final AuditService auditService;

    public TeamService(TeamDao teamDao, StatusDao statusDao, AccountDao accountDao,
                       SettingsService settingsService, AuditService auditService) {
        this.teamDao = teamDao;
        this.statusDao = statusDao;
        this.accountDao = accountDao;
        this.settingsService = settingsService;
        this.auditService = auditService;
    }

    @Transactional
    public Team createTeam(SessionUser actor, Requests.CreateTeam req) {
        if (!actor.isSupervisor()) {
            throw ApiException.forbidden("SUPERVISOR_REQUIRED", "普通员工不能自主创建团队，请联系管理员升级为主管");
        }
        if (!settingsService.allowCreateTeamBySupervisor()) {
            throw ApiException.forbidden("TEAM_CREATION_DISABLED", "系统已关闭主管自主建队");
        }
        String name = Validation.required(req.name(), "团队名称", 40);
        String description = Validation.optional(req.description(), 500);
        String now = Hashes.now();
        Team team = new Team(Ids.newId("team"), name, description, "ACTIVE", actor.id(), now, now);
        teamDao.insertTeam(team);
        teamDao.insertMember(Ids.newId("tm"), team.id(), actor.id(), "MANAGER", now);
        createDefaultStatuses(team.id(), now);
        auditService.log("TEAM_CREATE", "TEAM", team.id(), name,
                Map.of("managerUserId", actor.id(), "managerName", actor.displayName()));
        return team;
    }

    /** 管理员建队并指定主管；管理员不成为团队成员，也不进入业务画布。 */
    @Transactional
    public Team createTeamForAdmin(SessionUser admin, String name, String description, String managerUserId) {
        String safeName = Validation.required(name, "团队名称", 40);
        String safeDescription = Validation.optional(description, 500);
        User manager = accountDao.findUserById(managerUserId)
                .orElseThrow(() -> ApiException.badRequest("指定主管不存在"));
        if (!manager.isEmployee() || !manager.isActive()) {
            throw ApiException.badRequest("指定主管必须是在职员工");
        }
        if (!manager.isSupervisor()) {
            throw ApiException.badRequest("指定用户当前不是主管，请先在成员管理中升级为主管");
        }
        String now = Hashes.now();
        Team team = new Team(Ids.newId("team"), safeName, safeDescription, "ACTIVE", admin.id(), now, now);
        teamDao.insertTeam(team);
        teamDao.insertMember(Ids.newId("tm"), team.id(), manager.id(), "MANAGER", now);
        createDefaultStatuses(team.id(), now);
        auditService.log("TEAM_CREATE", "TEAM", team.id(), safeName,
                Map.of("createdByAdmin", admin.id(), "managerUserId", manager.id(),
                        "managerName", manager.displayName()));
        return team;
    }

    private void createDefaultStatuses(String teamId, String now) {
        List<StatusSeed> seeds = List.of(
                new StatusSeed("待开始", "#9CA3AF", "TODO", 1, true),
                new StatusSeed("开发中", "#2563EB", "IN_PROGRESS", 2, false),
                new StatusSeed("挂起", "#F59E0B", "ON_HOLD", 3, false),
                new StatusSeed("阻塞", "#DC2626", "BLOCKED", 4, false),
                new StatusSeed("已完成", "#16A34A", "DONE", 5, false),
                new StatusSeed("已取消", "#9CA3AF", "CANCELLED", 6, false)
        );
        for (StatusSeed seed : seeds) {
            statusDao.insert(new TaskStatus(Ids.newId("st"), teamId, seed.name(), seed.color(),
                    seed.category(), seed.sort(), seed.initial(), false, 0, now));
        }
    }

    public Team requireTeam(String teamId) {
        return teamDao.findTeam(teamId).orElseThrow(() -> ApiException.notFound("团队不存在"));
    }

    public Team requireActiveTeam(String teamId) {
        Team team = requireTeam(teamId);
        if (!team.isActive()) {
            throw ApiException.forbidden("TEAM_ARCHIVED", "团队已归档，仅可查看历史数据");
        }
        return team;
    }

    public TeamMember requireMember(String teamId, String userId) {
        return teamDao.findActiveMember(teamId, userId)
                .orElseThrow(() -> ApiException.forbidden("ACCESS_DENIED", "你不是该团队的成员"));
    }

    public TeamMember requireManager(String teamId, String userId) {
        TeamMember member = requireMember(teamId, userId);
        if (!member.isManager()) {
            throw ApiException.forbidden("MANAGER_REQUIRED", "该操作需要团队管理者权限");
        }
        return member;
    }

    public TeamMember requireManagerOfActiveTeam(String teamId, String userId) {
        requireActiveTeam(teamId);
        return requireManager(teamId, userId);
    }

    public void updateTeam(SessionUser actor, String teamId, Requests.PatchTeam req) {
        requireManagerOfActiveTeam(teamId, actor.id());
        Team team = requireTeam(teamId);
        String name = req.name() == null ? team.name() : Validation.required(req.name(), "团队名称", 40);
        String description = req.description() == null ? team.description()
                : Validation.optional(req.description(), 500);
        teamDao.updateTeam(teamId, name, description, Hashes.now());
        auditService.log("TEAM_UPDATE", "TEAM", teamId, name, null);
    }

    public List<Map<String, Object>> listMembers(SessionUser actor, String teamId) {
        requireMember(teamId, actor.id());
        List<Map<String, Object>> list = new ArrayList<>();
        for (TeamMember m : teamDao.listActiveMembers(teamId)) {
            list.add(memberView(m));
        }
        return list;
    }

    public Map<String, Object> memberView(TeamMember m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", m.userId());
        map.put("username", m.username());
        map.put("displayName", m.displayName());
        map.put("avatar", m.avatar());
        map.put("role", m.role());
        map.put("joinedAt", m.joinedAt());
        map.put("accountStatus", m.accountStatus());
        return map;
    }

    @Transactional
    public Map<String, Object> addMember(SessionUser actor, String teamId, Requests.AddMember req) {
        requireManagerOfActiveTeam(teamId, actor.id());
        String role = Validation.teamRole(req.role() == null ? "DEVELOPER" : req.role());
        User user = accountDao.findUserById(req.userId())
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        if (!user.isEmployee() || !user.isActive()) {
            throw ApiException.badRequest("只能拉入处于在职状态的员工");
        }
        if (teamDao.findActiveMember(teamId, user.id()).isPresent()) {
            throw ApiException.conflict("ALREADY_MEMBER", "该员工已在本团队中");
        }
        teamDao.insertMember(Ids.newId("tm"), teamId, user.id(), role, Hashes.now());
        auditService.log("TEAM_MEMBER_ADD", "TEAM", teamId, requireTeam(teamId).name(),
                Map.of("userId", user.id(), "username", user.username(), "role", role));
        return memberView(teamDao.findActiveMember(teamId, user.id()).orElseThrow());
    }

    public void updateMemberRole(SessionUser actor, String teamId, String userId, Requests.PatchMember req) {
        requireManagerOfActiveTeam(teamId, actor.id());
        String role = Validation.teamRole(req.role());
        TeamMember target = teamDao.findActiveMember(teamId, userId)
                .orElseThrow(() -> ApiException.notFound("该成员不在团队中"));
        if (target.isManager() && "DEVELOPER".equals(role) && teamDao.countActiveManagers(teamId) <= 1) {
            throw ApiException.conflict("LAST_MANAGER", "团队至少需要保留一名管理者");
        }
        teamDao.updateMemberRole(teamId, userId, role);
        auditService.log("TEAM_MEMBER_ROLE", "TEAM", teamId, requireTeam(teamId).name(),
                Map.of("userId", userId, "role", role));
    }

    public void removeMember(SessionUser actor, String teamId, String userId) {
        requireManagerOfActiveTeam(teamId, actor.id());
        TeamMember target = teamDao.findActiveMember(teamId, userId)
                .orElseThrow(() -> ApiException.notFound("该成员不在团队中"));
        if (target.isManager() && teamDao.countActiveManagers(teamId) <= 1) {
            throw ApiException.conflict("LAST_MANAGER", "团队至少需要保留一名管理者，请先移交管理者");
        }
        teamDao.leaveTeam(teamId, userId, Hashes.now());
        auditService.log("TEAM_MEMBER_REMOVE", "TEAM", teamId, requireTeam(teamId).name(),
                Map.of("userId", userId, "displayName", target.displayName()));
    }

    public List<Map<String, Object>> selectableEmployees(SessionUser actor, String teamId) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (User u : accountDao.listEmployees()) {
            if (u.isActive()) {
                boolean inTeam = teamId != null && teamDao.findActiveMember(teamId, u.id()).isPresent();
                if (!inTeam) {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("id", u.id());
                    map.put("username", u.username());
                    map.put("displayName", u.displayName());
                    map.put("avatar", u.avatar());
                    result.add(map);
                }
            }
        }
        return result;
    }

    public List<Team> myActiveTeams(String userId) {
        return teamDao.listActiveTeamsForUser(userId);
    }

    private record StatusSeed(String name, String color, String category, int sort, boolean initial) {
    }
}