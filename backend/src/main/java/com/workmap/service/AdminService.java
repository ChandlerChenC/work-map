package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.common.Validation;
import com.workmap.dto.Requests;
import com.workmap.mapper.AccountDao;
import com.workmap.mapper.TaskAssigneeDao;
import com.workmap.mapper.TeamDao;
import com.workmap.model.ActionToken;
import com.workmap.model.Team;
import com.workmap.model.TeamMember;
import com.workmap.model.User;
import com.workmap.security.SessionUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AdminService {

    private final AccountDao accountDao;
    private final TeamDao teamDao;
    private final TaskAssigneeDao assigneeDao;
    private final TeamService teamService;
    private final JdbcClient jdbc;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final SettingsService settingsService;
    private final BackupService backupService;
    private final BackupScheduler backupScheduler;
    private final AuditService auditService;
    private final EventHub eventHub;

    public AdminService(AccountDao accountDao, TeamDao teamDao, TaskAssigneeDao assigneeDao,
                        TeamService teamService, JdbcClient jdbc,
                        PasswordEncoder passwordEncoder, SessionService sessionService,
                        SettingsService settingsService, BackupService backupService,
                        BackupScheduler backupScheduler, AuditService auditService, EventHub eventHub) {
        this.accountDao = accountDao;
        this.teamDao = teamDao;
        this.assigneeDao = assigneeDao;
        this.teamService = teamService;
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.settingsService = settingsService;
        this.backupService = backupService;
        this.backupScheduler = backupScheduler;
        this.auditService = auditService;
        this.eventHub = eventHub;
    }

    public Map<String, Object> overview() {
        List<User> employees = accountDao.listEmployees();
        long activeEmployees = employees.stream().filter(User::isActive).count();
        long activeTeams = teamDao.countTeams("ACTIVE");
        long archivedTeams = teamDao.countTeams("ARCHIVED");
        List<ActionToken> tokens = accountDao.listTokens();
        long activeInvites = tokens.stream()
                .filter(t -> "INVITE".equals(t.type()) && isUsable(t))
                .count();

        List<Map<String, Object>> orphanTeams = new ArrayList<>();
        for (Team team : teamDao.listAllTeams()) {
            if (team.isActive() && teamDao.countActiveManagers(team.id()) == 0) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", team.id());
                row.put("name", team.name());
                row.put("memberCount", teamDao.countActiveMembers(team.id()));
                orphanTeams.add(row);
            }
        }

        String lastBackupAt = backupService.latestBackupAt();
        List<Map<String, Object>> warnings = new ArrayList<>();
        boolean backupStale = true;
        if (lastBackupAt != null) {
            try {
                backupStale = Instant.parse(lastBackupAt)
                        .isBefore(Instant.now().minus(Duration.ofHours(48)));
            } catch (Exception ignored) {
                backupStale = true;
            }
        }
        if (lastBackupAt == null || backupStale) {
            warnings.add(Map.of("code", "BACKUP_STALE",
                    "message", "最近 48 小时内没有成功备份，建议立即手动备份或检查定时任务"));
        }
        if (!orphanTeams.isEmpty()) {
            warnings.add(Map.of("code", "ORPHAN_TEAM",
                    "message", "存在 " + orphanTeams.size() + " 个无活跃管理者的团队，请尽快指派管理者"));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("employeeCount", employees.size());
        out.put("activeEmployeeCount", activeEmployees);
        out.put("supervisorCount", accountDao.countSupervisors());
        out.put("adminCount", accountDao.countByAccountType("SYSTEM_ADMIN"));
        out.put("teamCount", activeTeams);
        out.put("archivedTeamCount", archivedTeams);
        out.put("activeInviteCount", activeInvites);
        out.put("databaseSizeBytes", backupService.databaseSize());
        out.put("lastBackupAt", lastBackupAt);
        out.put("onlineUsers", eventHub.onlineUsers());
        out.put("recentBackups", backupService.listBackups().stream().limit(5).toList());
        out.put("orphanTeams", orphanTeams);
        out.put("warnings", warnings);
        out.put("backupEnabled", settingsService.backupSettings().enabled());
        out.put("backupCron", settingsService.backupSettings().cron());
        return out;
    }

    public List<Map<String, Object>> listUsers() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (User u : accountDao.listEmployees()) {
            List<Map<String, Object>> teams = jdbc.sql("""
                    SELECT t.id, t.name, t.status, m.role
                    FROM team_members m JOIN teams t ON t.id = m.team_id
                    WHERE m.user_id = :uid AND m.left_at IS NULL
                    ORDER BY t.name ASC
                    """).param("uid", u.id())
                    .query((rs, i) -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("id", rs.getString("id"));
                        row.put("name", rs.getString("name"));
                        row.put("status", rs.getString("status"));
                        row.put("role", rs.getString("role"));
                        return row;
                    }).list();
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", u.id());
            map.put("username", u.username());
            map.put("displayName", u.displayName());
            map.put("accountLevel", u.accountLevel());
            map.put("status", u.status());
            map.put("mustChangePassword", u.mustChangePassword());
            map.put("createdAt", u.createdAt());
            map.put("teams", teams);
            map.put("managerTeamCount", teams.stream()
                    .filter(t -> "MANAGER".equals(t.get("role"))).count());
            result.add(map);
        }
        return result;
    }

    @Transactional
    public Map<String, Object> createUser(SessionUser actor, Requests.CreateUser req) {
        String username = Validation.username(req.username());
        String displayName = Validation.required(req.displayName(), "显示名称", 32);
        if (accountDao.findUserByUsername(username).isPresent()) {
            throw ApiException.conflict("USERNAME_TAKEN", "该用户名已被占用");
        }
        String tempPassword = Ids.tempPassword();
        String now = Hashes.now();
        String accountLevel = normalizeAccountLevel(req.accountLevel());
        User user = new User(Ids.newId("u"), username, displayName, null,
                passwordEncoder.encode(tempPassword), "EMPLOYEE", accountLevel, "ACTIVE", true, now, now);
        accountDao.insertUser(user);
        auditService.log("USER_CREATE", "USER", user.id(), username, null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("user", userView(user));
        out.put("tempPassword", tempPassword);
        return out;
    }

    @Transactional
    public Map<String, Object> resetPassword(SessionUser actor, String userId) {
        User user = accountDao.findUserById(userId)
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        if (!user.isEmployee()) {
            throw ApiException.badRequest("系统管理员请通过修改密码接口重置自身密码");
        }
        String raw = Ids.token();
        String now = Hashes.now();
        String expiresAt = Instant.now().plus(Duration.ofMinutes(15)).toString();
        accountDao.insertToken(new ActionToken(Hashes.sha256(raw), "RESET_PWD", user.id(),
                null, null, 1, 0, expiresAt, actor.id(), now));
        sessionService.deleteAllForUser(user.id());
        eventHub.disconnect(user.id());
        auditService.log("USER_RESET_PASSWORD", "USER", user.id(), user.username(), null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("resetPath", "/reset-password/" + raw);
        out.put("expiresAt", expiresAt);
        out.put("displayName", user.displayName());
        return out;
    }

    public Map<String, Object> offboardCheck(String userId) {
        User user = accountDao.findUserById(userId)
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        List<Map<String, Object>> teams = new ArrayList<>();
        for (Team team : teamDao.listTeamsWhereSoleManager(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", team.id());
            row.put("name", team.name());
            row.put("memberCount", teamDao.countActiveMembers(team.id()));
            teams.add(row);
        }
        long activeTasks = assigneeDao.countDistinctActiveTasksForUser(userId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("userId", user.id());
        out.put("displayName", user.displayName());
        out.put("soleManagerTeams", teams);
        out.put("activeAssignedTasks", activeTasks);
        return out;
    }

    @Transactional
    public Map<String, Object> disableUser(SessionUser actor, String userId, Requests.DisableUser req) {
        User user = accountDao.findUserById(userId)
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        if (!user.isEmployee()) {
            throw ApiException.badRequest("不能停用系统管理员账号");
        }
        if (!user.isActive()) {
            return Map.of("ok", true, "message", "账号已处于停用状态");
        }
        Map<String, String> replacements = req.managerReplacements() == null
                ? Map.of() : req.managerReplacements();
        Set<String> archiveIds = new HashSet<>(req.archiveTeamIds() == null
                ? List.of() : req.archiveTeamIds());

        List<Map<String, Object>> unresolved = new ArrayList<>();
        for (Team team : teamDao.listTeamsWhereSoleManager(userId)) {
            if (!archiveIds.contains(team.id()) && !replacements.containsKey(team.id())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", team.id());
                row.put("name", team.name());
                unresolved.add(row);
            }
        }
        if (!unresolved.isEmpty()) {
            throw ApiException.conflict("ORPHAN_TEAM_RISK",
                    "该员工是部分团队唯一管理者，请先指派接任者或归档团队",
                    Map.of("teams", unresolved));
        }

        Map<String, String> validatedReplacements = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : replacements.entrySet()) {
            String teamId = e.getKey();
            String replacementId = e.getValue();
            if (replacementId == null || replacementId.equals(userId)) {
                throw ApiException.badRequest("接任管理者不能为被停用员工本人");
            }
            Team team = teamDao.findTeam(teamId)
                    .orElseThrow(() -> ApiException.badRequest("接任团队不存在: " + teamId));
            if (!team.isActive()) {
                throw ApiException.badRequest("团队已归档，无需指派接任者: " + team.name());
            }
            User replacement = accountDao.findUserById(replacementId)
                    .orElseThrow(() -> ApiException.badRequest("接任员工不存在"));
            if (!replacement.isEmployee() || !replacement.isActive()) {
                throw ApiException.badRequest("接任员工必须是在职员工");
            }
            validatedReplacements.put(teamId, replacementId);
        }

        String now = Hashes.now();
        List<String> archived = new ArrayList<>();
        List<String> transferred = new ArrayList<>();
        for (Team team : teamDao.listTeamsWhereSoleManager(userId)) {
            if (archiveIds.contains(team.id())) {
                teamDao.setTeamStatus(team.id(), "ARCHIVED", now);
                archived.add(team.name());
                continue;
            }
            String replacementId = validatedReplacements.get(team.id());
            if (replacementId == null) {
                continue;
            }
            if (teamDao.findActiveMember(team.id(), replacementId).isEmpty()) {
                teamDao.insertMember(Ids.newId("tm"), team.id(), replacementId, "MANAGER", now);
            } else {
                teamDao.updateMemberRole(team.id(), replacementId, "MANAGER");
            }
            transferred.add(team.name());
        }

        accountDao.updateStatus(userId, "DISABLED", true, now);
        sessionService.deleteAllForUser(userId);
        eventHub.disconnect(userId);
        teamDao.leaveAllTeams(userId, now);
        auditService.log("USER_DISABLE", "USER", userId, user.username(),
                Map.of("archivedTeams", archived, "transferredTeams", transferred));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("archivedTeams", archived);
        out.put("transferredTeams", transferred);
        return out;
    }

    @Transactional
    public Map<String, Object> enableUser(SessionUser actor, String userId) {
        User user = accountDao.findUserById(userId)
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        if (!user.isEmployee()) {
            throw ApiException.badRequest("系统管理员账号无需此操作");
        }
        String tempPassword = Ids.tempPassword();
        String now = Hashes.now();
        accountDao.updateStatus(userId, "ACTIVE", true, now);
        accountDao.updatePassword(userId, passwordEncoder.encode(tempPassword), true, now);
        sessionService.deleteAllForUser(userId);
        eventHub.disconnect(userId);
        auditService.log("USER_ENABLE", "USER", userId, user.username(), null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("tempPassword", tempPassword);
        out.put("message", "账号已重新启用，原团队权限未自动恢复，请重新分配");
        return out;
    }

    public List<Map<String, Object>> listTokens() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ActionToken t : accountDao.listTokens()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tokenHash", t.tokenHash());
            row.put("type", t.type());
            row.put("bindTeamId", t.bindTeamId());
            row.put("bindTeamName", t.bindTeamId() == null ? null
                    : teamDao.findTeam(t.bindTeamId()).map(Team::name).orElse(null));
            row.put("bindRole", t.bindRole());
            row.put("targetUserId", t.targetUserId());
            row.put("targetName", t.targetUserId() == null ? null
                    : accountDao.findUserById(t.targetUserId()).map(User::displayName).orElse(null));
            row.put("maxUses", t.maxUses());
            row.put("usedCount", t.usedCount());
            row.put("expiresAt", t.expiresAt());
            row.put("createdAt", t.createdAt());
            row.put("usable", isUsable(t));
            result.add(row);
        }
        return result;
    }

    private boolean isUsable(ActionToken t) {
        if (t.usedCount() >= t.maxUses()) {
            return false;
        }
        try {
            return Instant.parse(t.expiresAt()).isAfter(Instant.now());
        } catch (Exception e) {
            return false;
        }
    }

    @Transactional
    public Map<String, Object> createInvite(SessionUser actor, Requests.CreateInvite req) {
        int expiresHours = req.expiresInHours() == null ? 24 : req.expiresInHours();
        if (expiresHours < 1 || expiresHours > 720) {
            throw ApiException.badRequest("邀请有效期需在 1-720 小时之间");
        }
        int maxUses = req.maxUses() == null ? 1 : req.maxUses();
        if (maxUses < 1 || maxUses > 100) {
            throw ApiException.badRequest("邀请最大使用次数需在 1-100 之间");
        }
        String bindTeamId = req.bindTeamId();
        String bindRole = null;
        if (bindTeamId != null && !bindTeamId.isBlank()) {
            Team team = teamDao.findTeam(bindTeamId)
                    .orElseThrow(() -> ApiException.badRequest("绑定的团队不存在"));
            if (!team.isActive()) {
                throw ApiException.badRequest("不能绑定已归档团队");
            }
            bindRole = req.bindRole() == null ? "DEVELOPER" : Validation.teamRole(req.bindRole());
        }
        String raw = Ids.token();
        String now = Hashes.now();
        String expiresAt = Instant.now().plus(Duration.ofHours(expiresHours)).toString();
        accountDao.insertToken(new ActionToken(Hashes.sha256(raw), "INVITE", null,
                bindTeamId, bindRole, maxUses, 0, expiresAt, actor.id(), now));
        auditService.log("INVITE_CREATE", "TOKEN", null, bindTeamId,
                Map.of("maxUses", maxUses, "expiresInHours", expiresHours));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", raw);
        out.put("path", "/invite/" + raw);
        out.put("expiresAt", expiresAt);
        out.put("maxUses", maxUses);
        return out;
    }

    public void revokeToken(SessionUser actor, String tokenHash) {
        accountDao.findToken(tokenHash)
                .orElseThrow(() -> ApiException.notFound("令牌不存在"));
        accountDao.deleteToken(tokenHash);
        auditService.log("TOKEN_REVOKE", "TOKEN", tokenHash, null, null);
    }

    public List<Map<String, Object>> listTeams() {
        return jdbc.sql("""
                SELECT t.id, t.name, t.description, t.status, t.created_at,
                       (SELECT COUNT(*) FROM team_members m
                        WHERE m.team_id = t.id AND m.left_at IS NULL) AS member_count,
                       (SELECT GROUP_CONCAT(u.display_name, '、') FROM team_members m
                        JOIN users u ON u.id = m.user_id
                        WHERE m.team_id = t.id AND m.role = 'MANAGER' AND m.left_at IS NULL) AS managers,
                       (SELECT v.name FROM versions v
                        WHERE v.team_id = t.id AND v.is_default = 1) AS default_version_name,
                       (SELECT COUNT(*) FROM versions v WHERE v.team_id = t.id) AS version_count
                FROM teams t ORDER BY t.created_at DESC
                """).query((rs, i) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getString("id"));
            row.put("name", rs.getString("name"));
            row.put("description", rs.getString("description"));
            row.put("status", rs.getString("status"));
            row.put("createdAt", rs.getString("created_at"));
            row.put("memberCount", rs.getLong("member_count"));
            row.put("managers", rs.getString("managers"));
            row.put("defaultVersionName", rs.getString("default_version_name"));
            row.put("versionCount", rs.getLong("version_count"));
            return row;
        }).list();
    }

    @Transactional
    public void transferManager(SessionUser actor, String teamId, Requests.TransferManager req) {
        Team team = teamDao.findTeam(teamId)
                .orElseThrow(() -> ApiException.notFound("团队不存在"));
        User newManager = accountDao.findUserById(req.userId())
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        if (!newManager.isEmployee() || !newManager.isActive()) {
            throw ApiException.badRequest("接任团队主管必须是在职员工");
        }
        if (!newManager.isSupervisor()) {
            throw ApiException.badRequest("接任团队主管必须是主管账号，请先在成员管理中升级为主管");
        }
        String now = Hashes.now();
        if (teamDao.findActiveMember(teamId, newManager.id()).isEmpty()) {
            teamDao.insertMember(Ids.newId("tm"), teamId, newManager.id(), "MANAGER", now);
        } else {
            teamDao.updateMemberRole(teamId, newManager.id(), "MANAGER");
        }
        for (TeamMember m : teamDao.listActiveManagers(teamId)) {
            if (!m.userId().equals(newManager.id())) {
                teamDao.updateMemberRole(teamId, m.userId(), "DEVELOPER");
            }
        }
        auditService.log("TEAM_TRANSFER_MANAGER", "TEAM", teamId, team.name(),
                Map.of("newManagerId", newManager.id(), "newManagerName", newManager.displayName()));
    }

    public void archiveTeam(SessionUser actor, String teamId, Requests.TeamArchive req) {
        Team team = teamDao.findTeam(teamId)
                .orElseThrow(() -> ApiException.notFound("团队不存在"));
        String status = req.status();
        if (!"ACTIVE".equals(status) && !"ARCHIVED".equals(status)) {
            throw ApiException.badRequest("团队状态仅支持 ACTIVE / ARCHIVED");
        }
        teamDao.setTeamStatus(teamId, status, Hashes.now());
        auditService.log("TEAM_ARCHIVE", "TEAM", teamId, team.name(), Map.of("status", status));
    }

    @Transactional
    public Map<String, Object> updateAccountLevel(SessionUser actor, String userId, String level) {
        User user = accountDao.findUserById(userId)
                .orElseThrow(() -> ApiException.notFound("员工不存在"));
        if (!user.isEmployee()) {
            throw ApiException.badRequest("系统管理员账号不能调整账号等级");
        }
        String normalized = normalizeAccountLevel(level);
        accountDao.updateAccountLevel(userId, normalized, Hashes.now());
        auditService.log("USER_ACCOUNT_LEVEL", "USER", userId, user.username(),
                Map.of("accountLevel", normalized));
        User refreshed = accountDao.findUserById(userId).orElseThrow();
        return userView(refreshed);
    }

    @Transactional
    public Team createTeam(SessionUser actor, Requests.CreateTeamForAdmin req) {
        return teamService.createTeamForAdmin(actor, req.name(), req.description(), req.managerUserId());
    }

    private static String normalizeAccountLevel(String level) {
        if (level == null || level.isBlank()) {
            return "EMPLOYEE";
        }
        String value = level.trim().toUpperCase();
        if (!"SUPERVISOR".equals(value) && !"EMPLOYEE".equals(value)) {
            throw ApiException.badRequest("账号等级仅支持 SUPERVISOR / EMPLOYEE");
        }
        return value;
    }

    public Map<String, String> getSettings() {
        return settingsService.all();
    }

    public Map<String, String> updateSettings(SessionUser actor, Requests.SettingsPatch req) {
        settingsService.update(req.settings());
        backupScheduler.reschedule();
        auditService.log("SETTINGS_UPDATE", "SETTINGS", null, null, req.settings());
        return settingsService.all();
    }

    public Map<String, Object> userView(User u) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", u.id());
        map.put("username", u.username());
        map.put("displayName", u.displayName());
        map.put("accountLevel", u.accountLevel());
        map.put("status", u.status());
        map.put("mustChangePassword", u.mustChangePassword());
        map.put("createdAt", u.createdAt());
        return map;
    }
}