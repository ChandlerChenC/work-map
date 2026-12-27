package com.workmap.controller;

import com.workmap.dto.Requests;
import com.workmap.model.Team;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.TeamService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TeamController {

    private final TeamService teamService;

    public TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @PostMapping("/teams")
    public Map<String, Object> create(@CurrentUser SessionUser user, @RequestBody Requests.CreateTeam req) {
        Team team = teamService.createTeam(user, req);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", team.id());
        out.put("name", team.name());
        out.put("description", team.description());
        out.put("status", team.status());
        out.put("createdAt", team.createdAt());
        out.put("myRole", "MANAGER");
        return out;
    }

    @PatchMapping("/teams/{teamId}")
    public Map<String, Object> update(@CurrentUser SessionUser user, @PathVariable String teamId,
                                      @RequestBody Requests.PatchTeam req) {
        teamService.updateTeam(user, teamId, req);
        return Map.of("ok", true);
    }

    @GetMapping("/teams/{teamId}/members")
    public List<Map<String, Object>> members(@CurrentUser SessionUser user, @PathVariable String teamId) {
        return teamService.listMembers(user, teamId);
    }

    @PostMapping("/teams/{teamId}/members")
    public Map<String, Object> addMember(@CurrentUser SessionUser user, @PathVariable String teamId,
                                         @RequestBody Requests.AddMember req) {
        return teamService.addMember(user, teamId, req);
    }

    @PatchMapping("/teams/{teamId}/members/{userId}")
    public Map<String, Object> patchMember(@CurrentUser SessionUser user, @PathVariable String teamId,
                                           @PathVariable String userId,
                                           @RequestBody Requests.PatchMember req) {
        teamService.updateMemberRole(user, teamId, userId, req);
        return Map.of("ok", true);
    }

    @DeleteMapping("/teams/{teamId}/members/{userId}")
    public Map<String, Object> removeMember(@CurrentUser SessionUser user, @PathVariable String teamId,
                                            @PathVariable String userId) {
        teamService.removeMember(user, teamId, userId);
        return Map.of("ok", true);
    }

    @GetMapping("/employees/selectable")
    public List<Map<String, Object>> selectable(@CurrentUser SessionUser user,
                                                @RequestParam(required = false) String teamId) {
        return teamService.selectableEmployees(user, teamId);
    }
}