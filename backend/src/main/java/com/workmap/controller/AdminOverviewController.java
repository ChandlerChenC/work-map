package com.workmap.controller;

import com.workmap.service.AdminService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminOverviewController {

    private final AdminService adminService;

    public AdminOverviewController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return adminService.overview();
    }
}