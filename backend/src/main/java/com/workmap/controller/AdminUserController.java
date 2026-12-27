package com.workmap.controller;

import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.AdminService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    private final AdminService adminService;

    public AdminUserController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/users")
    public List<Map<String, Object>> users(@CurrentUser SessionUser admin) {
        return adminService.listUsers();
    }

    @PostMapping("/users")
    public Map<String, Object> createUser(@CurrentUser SessionUser admin, @RequestBody Requests.CreateUser req) {
        return adminService.createUser(admin, req);
    }

    @PatchMapping("/users/{id}/account-level")
    public Map<String, Object> updateAccountLevel(@CurrentUser SessionUser admin, @PathVariable String id,
                                                  @RequestBody Requests.UpdateAccountLevel req) {
        return adminService.updateAccountLevel(admin, id, req.accountLevel());
    }

    @PostMapping("/users/{id}/reset-password")
    public Map<String, Object> resetPassword(@CurrentUser SessionUser admin, @PathVariable String id) {
        return adminService.resetPassword(admin, id);
    }

    @GetMapping("/users/{id}/offboard-check")
    public Map<String, Object> offboardCheck(@CurrentUser SessionUser admin, @PathVariable String id) {
        return adminService.offboardCheck(id);
    }

    @PostMapping("/users/{id}/disable")
    public Map<String, Object> disable(@CurrentUser SessionUser admin, @PathVariable String id,
                                       @RequestBody(required = false) Requests.DisableUser req) {
        return adminService.disableUser(admin, id,
                req == null ? new Requests.DisableUser(Map.of(), List.of()) : req);
    }

    @PostMapping("/users/{id}/enable")
    public Map<String, Object> enable(@CurrentUser SessionUser admin, @PathVariable String id) {
        return adminService.enableUser(admin, id);
    }

    @GetMapping("/tokens")
    public List<Map<String, Object>> tokens(@CurrentUser SessionUser admin) {
        return adminService.listTokens();
    }

    @PostMapping("/tokens/invite")
    public Map<String, Object> createInvite(@CurrentUser SessionUser admin,
                                            @RequestBody(required = false) Requests.CreateInvite req) {
        return adminService.createInvite(admin,
                req == null ? new Requests.CreateInvite(null, null, null, null) : req);
    }

    @DeleteMapping("/tokens/{hash}")
    public Map<String, Object> revoke(@CurrentUser SessionUser admin, @PathVariable String hash) {
        adminService.revokeToken(admin, hash);
        return Map.of("ok", true);
    }
}