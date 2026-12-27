package com.workmap.mapper;

import com.workmap.model.Team;
import com.workmap.model.TeamMember;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@Repository
public class TeamDao {

    private final JdbcClient jdbc;

    public TeamDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Team mapTeam(ResultSet rs, int rowNum) throws SQLException {
        return new Team(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getString("created_by"),
                rs.getString("created_at"),
                rs.getString("updated_at")
        );
    }

    private static TeamMember mapMember(ResultSet rs, int rowNum) throws SQLException {
        return new TeamMember(
                rs.getString("id"),
                rs.getString("team_id"),
                rs.getString("user_id"),
                rs.getString("role"),
                rs.getString("joined_at"),
                rs.getString("left_at"),
                rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("avatar"),
                rs.getString("account_status")
        );
    }

    public void insertTeam(Team t) {
        jdbc.sql("""
                INSERT INTO teams(id, name, description, status, created_by, created_at, updated_at)
                VALUES(:id, :name, :description, :status, :createdBy, :createdAt, :updatedAt)
                """)
                .param("id", t.id())
                .param("name", t.name())
                .param("description", t.description())
                .param("status", t.status())
                .param("createdBy", t.createdBy())
                .param("createdAt", t.createdAt())
                .param("updatedAt", t.updatedAt())
                .update();
    }

    public Optional<Team> findTeam(String id) {
        return jdbc.sql("SELECT * FROM teams WHERE id = :id").param("id", id)
                .query(TeamDao::mapTeam).optional();
    }

    public void updateTeam(String id, String name, String description, String now) {
        jdbc.sql("""
                UPDATE teams SET name = :name, description = :description, updated_at = :now WHERE id = :id
                """)
                .param("name", name).param("description", description).param("now", now).param("id", id).update();
    }

    public void setTeamStatus(String id, String status, String now) {
        jdbc.sql("UPDATE teams SET status = :status, updated_at = :now WHERE id = :id")
                .param("status", status).param("now", now).param("id", id).update();
    }

    public List<Team> listAllTeams() {
        return jdbc.sql("SELECT * FROM teams ORDER BY created_at DESC").query(TeamDao::mapTeam).list();
    }

    public List<Team> listActiveTeamsForUser(String userId) {
        return jdbc.sql("""
                SELECT t.* FROM teams t
                JOIN team_members m ON m.team_id = t.id AND m.user_id = :uid AND m.left_at IS NULL
                WHERE t.status = 'ACTIVE'
                ORDER BY t.created_at ASC
                """).param("uid", userId).query(TeamDao::mapTeam).list();
    }

    public long countTeams(String status) {
        return jdbc.sql("SELECT COUNT(*) FROM teams WHERE status = :status")
                .param("status", status).query(Long.class).single();
    }

    public void insertMember(String id, String teamId, String userId, String role, String joinedAt) {
        jdbc.sql("""
                INSERT INTO team_members(id, team_id, user_id, role, joined_at, left_at)
                VALUES(:id, :teamId, :userId, :role, :joinedAt, NULL)
                """)
                .param("id", id).param("teamId", teamId).param("userId", userId)
                .param("role", role).param("joinedAt", joinedAt).update();
    }

    public Optional<TeamMember> findActiveMember(String teamId, String userId) {
        return jdbc.sql("""
                SELECT m.*, u.username, u.display_name, u.avatar, u.status AS account_status
                FROM team_members m JOIN users u ON u.id = m.user_id
                WHERE m.team_id = :teamId AND m.user_id = :userId AND m.left_at IS NULL
                """)
                .param("teamId", teamId).param("userId", userId)
                .query(TeamDao::mapMember).optional();
    }

    public List<TeamMember> listActiveMembers(String teamId) {
        return jdbc.sql("""
                SELECT m.*, u.username, u.display_name, u.avatar, u.status AS account_status
                FROM team_members m JOIN users u ON u.id = m.user_id
                WHERE m.team_id = :teamId AND m.left_at IS NULL
                ORDER BY CASE m.role WHEN 'MANAGER' THEN 0 ELSE 1 END, m.joined_at ASC
                """).param("teamId", teamId).query(TeamDao::mapMember).list();
    }

    public List<String> listActiveMemberUserIds(String teamId) {
        return jdbc.sql("""
                SELECT user_id FROM team_members WHERE team_id = :teamId AND left_at IS NULL
                """).param("teamId", teamId).query(String.class).list();
    }

    public int updateMemberRole(String teamId, String userId, String role) {
        return jdbc.sql("""
                UPDATE team_members SET role = :role
                WHERE team_id = :teamId AND user_id = :userId AND left_at IS NULL
                """)
                .param("role", role).param("teamId", teamId).param("userId", userId).update();
    }

    public int leaveTeam(String teamId, String userId, String now) {
        return jdbc.sql("""
                UPDATE team_members SET left_at = :now
                WHERE team_id = :teamId AND user_id = :userId AND left_at IS NULL
                """).param("now", now).param("teamId", teamId).param("userId", userId).update();
    }

    public int leaveAllTeams(String userId, String now) {
        return jdbc.sql("""
                UPDATE team_members SET left_at = :now WHERE user_id = :userId AND left_at IS NULL
                """).param("now", now).param("userId", userId).update();
    }

    public int countActiveManagers(String teamId) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM team_members WHERE team_id = :teamId AND role = 'MANAGER' AND left_at IS NULL
                """).param("teamId", teamId).query(Integer.class).single();
    }

    public List<TeamMember> listActiveManagers(String teamId) {
        return jdbc.sql("""
                SELECT m.*, u.username, u.display_name, u.avatar, u.status AS account_status
                FROM team_members m JOIN users u ON u.id = m.user_id
                WHERE m.team_id = :teamId AND m.role = 'MANAGER' AND m.left_at IS NULL
                ORDER BY m.joined_at ASC
                """).param("teamId", teamId).query(TeamDao::mapMember).list();
    }

    public List<Team> listTeamsWhereSoleManager(String userId) {
        return jdbc.sql("""
                SELECT t.* FROM teams t
                JOIN team_members m ON m.team_id = t.id AND m.user_id = :uid AND m.role = 'MANAGER'
                     AND m.left_at IS NULL
                WHERE t.status = 'ACTIVE'
                  AND (SELECT COUNT(*) FROM team_members m2
                       WHERE m2.team_id = t.id AND m2.role = 'MANAGER' AND m2.left_at IS NULL) = 1
                """).param("uid", userId).query(TeamDao::mapTeam).list();
    }

    public long countActiveMembers(String teamId) {
        return jdbc.sql("SELECT COUNT(*) FROM team_members WHERE team_id = :teamId AND left_at IS NULL")
                .param("teamId", teamId).query(Long.class).single();
    }

    public List<String> listTeamIdsForUser(String userId) {
        return jdbc.sql("""
                SELECT team_id FROM team_members WHERE user_id = :uid AND left_at IS NULL
                """).param("uid", userId).query(String.class).list();
    }
}