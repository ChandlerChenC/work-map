package com.workmap.mapper;

import com.workmap.model.ActionToken;
import com.workmap.model.User;
import com.workmap.security.SessionUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@Repository
public class AccountDao {

    private final JdbcClient jdbc;

    public AccountDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static User mapUser(ResultSet rs, int rowNum) throws SQLException {
        return new User(
                rs.getString("id"),
                rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("avatar"),
                rs.getString("password_hash"),
                rs.getString("account_type"),
                rs.getString("account_level"),
                rs.getString("status"),
                rs.getInt("must_change_password") != 0,
                rs.getString("created_at"),
                rs.getString("updated_at")
        );
    }

    public Optional<User> findUserById(String id) {
        return jdbc.sql("SELECT * FROM users WHERE id = :id").param("id", id)
                .query(AccountDao::mapUser).optional();
    }

    public Optional<User> findUserByUsername(String username) {
        return jdbc.sql("SELECT * FROM users WHERE username = :username").param("username", username)
                .query(AccountDao::mapUser).optional();
    }

    public long countUsers() {
        return jdbc.sql("SELECT COUNT(*) FROM users").query(Long.class).single();
    }

    public Optional<User> findFirstAdmin() {
        return jdbc.sql("""
                SELECT * FROM users WHERE account_type = 'SYSTEM_ADMIN'
                ORDER BY created_at ASC LIMIT 1
                """).query(AccountDao::mapUser).optional();
    }

    public long countByAccountType(String accountType) {
        return jdbc.sql("SELECT COUNT(*) FROM users WHERE account_type = :t").param("t", accountType)
                .query(Long.class).single();
    }

    public List<User> listEmployees() {
        return jdbc.sql("""
                SELECT * FROM users WHERE account_type = 'EMPLOYEE'
                ORDER BY CASE status WHEN 'ACTIVE' THEN 0 ELSE 1 END, created_at DESC
                """).query(AccountDao::mapUser).list();
    }

    public List<User> listSupervisors() {
        return jdbc.sql("""
                SELECT * FROM users
                WHERE account_type = 'EMPLOYEE' AND account_level = 'SUPERVISOR' AND status = 'ACTIVE'
                ORDER BY created_at DESC
                """).query(AccountDao::mapUser).list();
    }

    public long countSupervisors() {
        return jdbc.sql("""
                SELECT COUNT(*) FROM users
                WHERE account_type = 'EMPLOYEE' AND account_level = 'SUPERVISOR' AND status = 'ACTIVE'
                """).query(Long.class).single();
    }

    public int updateAccountLevel(String userId, String accountLevel, String now) {
        return jdbc.sql("""
                UPDATE users SET account_level = :level, updated_at = :now
                WHERE id = :id AND account_type = 'EMPLOYEE'
                """)
                .param("level", accountLevel).param("now", now).param("id", userId).update();
    }

    public void insertUser(User u) {
        jdbc.sql("""
                INSERT INTO users(id, username, display_name, avatar, password_hash, account_type,
                                  account_level, status, must_change_password, created_at, updated_at)
                VALUES(:id, :username, :displayName, :avatar, :passwordHash, :accountType,
                       :accountLevel, :status, :mustChange, :createdAt, :updatedAt)
                """)
                .param("id", u.id())
                .param("username", u.username())
                .param("displayName", u.displayName())
                .param("avatar", u.avatar())
                .param("passwordHash", u.passwordHash())
                .param("accountType", u.accountType())
                .param("accountLevel", u.accountLevel())
                .param("status", u.status())
                .param("mustChange", u.mustChangePassword() ? 1 : 0)
                .param("createdAt", u.createdAt())
                .param("updatedAt", u.updatedAt())
                .update();
    }

    public int updatePassword(String userId, String passwordHash, boolean mustChange, String now) {
        return jdbc.sql("""
                UPDATE users SET password_hash = :hash, must_change_password = :mustChange, updated_at = :now
                WHERE id = :id
                """)
                .param("hash", passwordHash)
                .param("mustChange", mustChange ? 1 : 0)
                .param("now", now)
                .param("id", userId)
                .update();
    }

    public int updateStatus(String userId, String status, boolean mustChange, String now) {
        return jdbc.sql("""
                UPDATE users SET status = :status, must_change_password = :mustChange, updated_at = :now
                WHERE id = :id
                """)
                .param("status", status)
                .param("mustChange", mustChange ? 1 : 0)
                .param("now", now)
                .param("id", userId)
                .update();
    }

    // ---------------- sessions ----------------

    public void insertSession(String tokenHash, String userId, String userAgent, String expiresAt, String now) {
        jdbc.sql("""
                INSERT INTO sessions(token_hash, user_id, user_agent, expires_at, created_at)
                VALUES(:hash, :userId, :ua, :expires, :now)
                """)
                .param("hash", tokenHash)
                .param("userId", userId)
                .param("ua", userAgent)
                .param("expires", expiresAt)
                .param("now", now)
                .update();
    }

    public Optional<SessionUser> findSessionUser(String tokenHash, String now) {
        return jdbc.sql("""
                SELECT u.id, u.username, u.display_name, u.avatar, u.account_type, u.account_level,
                       u.must_change_password
                FROM sessions s JOIN users u ON u.id = s.user_id
                WHERE s.token_hash = :hash AND s.expires_at > :now AND u.status = 'ACTIVE'
                """)
                .param("hash", tokenHash)
                .param("now", now)
                .query((rs, i) -> new SessionUser(
                        rs.getString("id"),
                        rs.getString("username"),
                        rs.getString("display_name"),
                        rs.getString("avatar"),
                        rs.getString("account_type"),
                        rs.getString("account_level"),
                        rs.getInt("must_change_password") != 0
                ))
                .optional();
    }

    public void deleteSession(String tokenHash) {
        jdbc.sql("DELETE FROM sessions WHERE token_hash = :hash").param("hash", tokenHash).update();
    }

    public void deleteSessionsForUser(String userId) {
        jdbc.sql("DELETE FROM sessions WHERE user_id = :userId").param("userId", userId).update();
    }

    public void deleteOtherSessions(String userId, String keepHash) {
        jdbc.sql("DELETE FROM sessions WHERE user_id = :userId AND token_hash <> :keep")
                .param("userId", userId).param("keep", keepHash).update();
    }

    public void deleteExpiredSessions(String now) {
        jdbc.sql("DELETE FROM sessions WHERE expires_at <= :now").param("now", now).update();
    }

    // ---------------- action tokens ----------------

    private static ActionToken mapToken(ResultSet rs, int rowNum) throws SQLException {
        return new ActionToken(
                rs.getString("token_hash"),
                rs.getString("type"),
                rs.getString("target_user_id"),
                rs.getString("bind_team_id"),
                rs.getString("bind_role"),
                rs.getInt("max_uses"),
                rs.getInt("used_count"),
                rs.getString("expires_at"),
                rs.getString("created_by"),
                rs.getString("created_at")
        );
    }

    public void insertToken(ActionToken t) {
        jdbc.sql("""
                INSERT INTO action_tokens(token_hash, type, target_user_id, bind_team_id, bind_role,
                                          max_uses, used_count, expires_at, created_by, created_at)
                VALUES(:hash, :type, :target, :team, :role, :maxUses, :used, :expires, :createdBy, :createdAt)
                """)
                .param("hash", t.tokenHash())
                .param("type", t.type())
                .param("target", t.targetUserId())
                .param("team", t.bindTeamId())
                .param("role", t.bindRole())
                .param("maxUses", t.maxUses())
                .param("used", t.usedCount())
                .param("expires", t.expiresAt())
                .param("createdBy", t.createdBy())
                .param("createdAt", t.createdAt())
                .update();
    }

    public Optional<ActionToken> findToken(String tokenHash) {
        return jdbc.sql("SELECT * FROM action_tokens WHERE token_hash = :hash")
                .param("hash", tokenHash).query(AccountDao::mapToken).optional();
    }

    public int incrementTokenUse(String tokenHash, String now) {
        return jdbc.sql("""
                UPDATE action_tokens SET used_count = used_count + 1
                WHERE token_hash = :hash AND used_count < max_uses AND expires_at > :now
                """)
                .param("hash", tokenHash).param("now", now).update();
    }

    public void deleteToken(String tokenHash) {
        jdbc.sql("DELETE FROM action_tokens WHERE token_hash = :hash").param("hash", tokenHash).update();
    }

    public List<ActionToken> listTokens() {
        return jdbc.sql("SELECT * FROM action_tokens ORDER BY created_at DESC LIMIT 500")
                .query(AccountDao::mapToken).list();
    }
}