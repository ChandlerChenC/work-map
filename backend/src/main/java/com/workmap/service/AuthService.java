package com.workmap.service;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.common.Validation;
import com.workmap.dto.Requests;
import com.workmap.mapper.AccountDao;
import com.workmap.mapper.TeamDao;
import com.workmap.model.ActionToken;
import com.workmap.model.Team;
import com.workmap.model.User;
import com.workmap.security.LoginRateLimiter;
import com.workmap.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AuthService {

    private final AccountDao accountDao;
    private final TeamDao teamDao;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final LoginRateLimiter rateLimiter;
    private final SettingsService settingsService;
    private final AuditService auditService;
    private final EventHub eventHub;

    public AuthService(AccountDao accountDao, TeamDao teamDao, PasswordEncoder passwordEncoder,
                       SessionService sessionService, LoginRateLimiter rateLimiter,
                       SettingsService settingsService, AuditService auditService, EventHub eventHub) {
        this.accountDao = accountDao;
        this.teamDao = teamDao;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.rateLimiter = rateLimiter;
        this.settingsService = settingsService;
        this.auditService = auditService;
        this.eventHub = eventHub;
    }

    public boolean initialized() {
        return accountDao.countUsers() > 0;
    }

    @Transactional
    public LoginOutcome setup(Requests.Setup req, String userAgent) {
        if (initialized()) {
            throw ApiException.conflict("SETUP_ALREADY_DONE", "系统已完成初始化，冷启动入口已锁定");
        }
        String username = Validation.username(req.username());
        String displayName = Validation.required(req.displayName(), "显示名称", 32);
        String password = Validation.password(req.password());
        String now = Hashes.now();
        User admin = new User(Ids.newId("u"), username, displayName, null,
                passwordEncoder.encode(password), "SYSTEM_ADMIN", "EMPLOYEE", "ACTIVE", false, now, now);
        accountDao.insertUser(admin);
        String raw = sessionService.createSession(admin.id(), userAgent);
        auditService.logAnonymous("SYSTEM", "SYSTEM_SETUP", "USER", admin.id(), username, null);
        return new LoginOutcome(toSessionUser(admin), raw, "/admin");
    }

    public LoginOutcome login(Requests.Login req, String ip, String userAgent) {
        String username = req.username() == null ? "" : req.username().trim();
        String password = req.password() == null ? "" : req.password();
        if (username.isEmpty() || password.isEmpty()) {
            throw ApiException.badRequest("请输入用户名与密码");
        }
        String key = username.toLowerCase() + "|" + (ip == null ? "" : ip);
        if (rateLimiter.isLocked(key)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_RATE_LIMITED",
                    "登录失败次数过多，请稍后再试",
                    Map.of("remainingSeconds", rateLimiter.remainingSeconds(key)));
        }
        User user = accountDao.findUserByUsername(username).orElse(null);
        if (user == null || !passwordEncoder.matches(password, user.passwordHash())) {
            rateLimiter.recordFailure(key);
            throw ApiException.unauthorized("UNAUTHORIZED", "用户名或密码错误");
        }
        if (!user.isActive()) {
            throw ApiException.unauthorized("ACCOUNT_DISABLED", "账号已被停用，请联系系统管理员");
        }
        rateLimiter.clear(key);
        String raw = sessionService.createSession(user.id(),
                userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 200)));
        return new LoginOutcome(toSessionUser(user), raw,
                user.isEmployee() ? "/" : "/admin");
    }

    public SessionUser me(SessionUser current) {
        return current;
    }

    @Transactional
    public void changePassword(SessionUser current, Requests.ChangePassword req, String currentTokenHash) {
        User user = accountDao.findUserById(current.id())
                .orElseThrow(() -> ApiException.unauthorized("UNAUTHORIZED", "用户不存在"));
        if (!passwordEncoder.matches(req.currentPassword() == null ? "" : req.currentPassword(), user.passwordHash())) {
            throw ApiException.badRequest("当前密码不正确");
        }
        String newPassword = Validation.password(req.newPassword());
        accountDao.updatePassword(user.id(), passwordEncoder.encode(newPassword), false, Hashes.now());
        sessionService.deleteOtherSessions(user.id(), currentTokenHash);
        auditService.log("PASSWORD_CHANGE", "USER", user.id(), user.username(), null);
    }

    public Map<String, Object> invitePreview(String rawToken) {
        ActionToken token = requireToken(rawToken, "INVITE");
        String teamName = null;
        if (token.bindTeamId() != null) {
            Team team = teamDao.findTeam(token.bindTeamId()).orElse(null);
            if (team == null || !team.isActive()) {
                throw ApiException.conflict("TOKEN_INVALID", "邀请绑定的团队已不可用");
            }
            teamName = team.name();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", true);
        out.put("type", token.type());
        out.put("teamName", teamName);
        out.put("role", token.bindRole());
        out.put("expiresAt", token.expiresAt());
        out.put("remainingUses", Math.max(0, token.maxUses() - token.usedCount()));
        return out;
    }

    @Transactional
    public LoginOutcome registerByInvite(String rawToken, Requests.InviteRegister req, String userAgent) {
        ActionToken token = requireToken(rawToken, "INVITE");
        String teamName = null;
        Team team = null;
        if (token.bindTeamId() != null) {
            team = teamDao.findTeam(token.bindTeamId()).orElse(null);
            if (team == null || !team.isActive()) {
                throw ApiException.conflict("TOKEN_INVALID", "邀请绑定的团队已不可用");
            }
            teamName = team.name();
        }
        String username = Validation.username(req.username());
        if (accountDao.findUserByUsername(username).isPresent()) {
            throw ApiException.conflict("USERNAME_TAKEN", "该用户名已被占用");
        }
        String displayName = Validation.required(req.displayName(), "显示名称", 32);
        String password = Validation.password(req.password());
        if (accountDao.incrementTokenUse(token.tokenHash(), Hashes.now()) == 0) {
            throw ApiException.conflict("TOKEN_EXHAUSTED", "邀请链接已失效或使用次数已达上限");
        }
        String now = Hashes.now();
        String role = token.bindRole() == null ? "DEVELOPER" : token.bindRole();
        String accountLevel = "MANAGER".equals(role) ? "SUPERVISOR" : "EMPLOYEE";
        User user = new User(Ids.newId("u"), username, displayName, null,
                passwordEncoder.encode(password), "EMPLOYEE", accountLevel, "ACTIVE", false, now, now);
        accountDao.insertUser(user);
        if (team != null) {
            teamDao.insertMember(Ids.newId("tm"), team.id(), user.id(), role, now);
        }
        auditService.logAnonymous("SYSTEM", "INVITE_REGISTER", "USER", user.id(), username,
                Map.of("teamName", teamName == null ? "" : teamName));
        String raw = sessionService.createSession(user.id(), userAgent);
        return new LoginOutcome(toSessionUser(user), raw, "/");
    }

    @Transactional
    public void resetPassword(String rawToken, Requests.ResetPassword req) {
        ActionToken token = requireToken(rawToken, "RESET_PWD");
        if (token.targetUserId() == null) {
            throw ApiException.conflict("TOKEN_INVALID", "重置链接缺少目标账号");
        }
        User user = accountDao.findUserById(token.targetUserId())
                .orElseThrow(() -> ApiException.conflict("TOKEN_INVALID", "目标账号不存在"));
        String newPassword = Validation.password(req.newPassword());
        if (accountDao.incrementTokenUse(token.tokenHash(), Hashes.now()) == 0) {
            throw ApiException.conflict("TOKEN_EXHAUSTED", "重置链接已失效或已使用");
        }
        accountDao.updatePassword(user.id(), passwordEncoder.encode(newPassword), false, Hashes.now());
        sessionService.deleteAllForUser(user.id());
        eventHub.disconnect(user.id());
        auditService.logAnonymous("SYSTEM", "PASSWORD_RESET", "USER", user.id(), user.username(), null);
    }

    public void logout(String rawToken) {
        sessionService.deleteByRawToken(rawToken);
    }

    public SessionUser toSessionUser(User u) {
        return new SessionUser(u.id(), u.username(), u.displayName(), u.avatar(),
                u.accountType(), u.accountLevel(), u.mustChangePassword());
    }

    public Map<String, Object> userView(SessionUser user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", user.id());
        map.put("username", user.username());
        map.put("displayName", user.displayName());
        map.put("avatar", user.avatar());
        map.put("accountType", user.accountType());
        map.put("accountLevel", user.accountLevel());
        map.put("mustChangePassword", user.mustChangePassword());
        map.put("redirect", user.isAdmin() ? "/admin" : "/");
        return map;
    }

    private ActionToken requireToken(String rawToken, String type) {
        if (rawToken == null || rawToken.isBlank()) {
            throw ApiException.conflict("TOKEN_INVALID", "链接无效");
        }
        ActionToken token = accountDao.findToken(Hashes.sha256(rawToken)).orElse(null);
        if (token == null || !type.equals(token.type())) {
            throw ApiException.conflict("TOKEN_INVALID", "链接无效或已过期");
        }
        if (Instant.parse(token.expiresAt()).isBefore(Instant.now())) {
            throw ApiException.conflict("TOKEN_EXPIRED", "链接已过期，请联系系统管理员重新生成");
        }
        if (!token.isUsable()) {
            throw ApiException.conflict("TOKEN_EXHAUSTED", "链接使用次数已达上限");
        }
        return token;
    }

    public long sessionTtlSeconds() {
        return sessionService.ttlSeconds();
    }

    public SettingsService settings() {
        return settingsService;
    }

    public record LoginOutcome(SessionUser user, String rawToken, String redirect) {
    }
}