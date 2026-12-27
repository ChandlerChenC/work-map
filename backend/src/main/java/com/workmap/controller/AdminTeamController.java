package com.workmap.controller;

import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.AdminService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminTeamController {

    private final AdminService adminService;

    public AdminTeamController(AdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/teams")
    public Map<String, Object> create(@CurrentUser SessionUser admin,
                                      @RequestBody Requests.CreateTeamForAdmin req) {
        var team = adminService.createTeam(admin, req);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", team.id());
        out.put("name", team.name());
        out.put("description", team.description());
        out.put("status", team.status());
        out.put("createdAt", team.createdAt());
        return out;
    }

    @GetMapping("/teams")
    public List<Map<String, Object>> teams(@CurrentUser SessionUser admin) {
        return adminService.listTeams();
    }

    @PostMapping("/teams/{id}/transfer-manager")
    public Map<String, Object> transfer(@CurrentUser SessionUser admin, @PathVariable String id,
                                        @RequestBody Requests.TransferManager req) {
        adminService.transferManager(admin, id, req);
        return Map.of("ok", true);
    }

    @PatchMapping("/teams/{id}/archive")
    public Map<String, Object> archive(@CurrentUser SessionUser admin, @PathVariable String id,
                                       @RequestBody Requests.TeamArchive req) {
        adminService.archiveTeam(admin, id, req);
        return Map.of("ok", true);
    }
}