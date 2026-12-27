package com.workmap.controller;

import com.workmap.common.ApiException;
import com.workmap.config.AppProperties;
import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionCookies;
import com.workmap.security.SessionUser;
import com.workmap.service.AdminService;
import com.workmap.service.BackupService;
import com.workmap.service.SettingsService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminSystemController {

    private final AdminService adminService;
    private final BackupService backupService;
    private final SettingsService settingsService;
    private final AppProperties props;

    public AdminSystemController(AdminService adminService, BackupService backupService,
                                 SettingsService settingsService, AppProperties props) {
        this.adminService = adminService;
        this.backupService = backupService;
        this.settingsService = settingsService;
        this.props = props;
    }

    @GetMapping("/backups")
    public Map<String, Object> backups() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", backupService.listBackups());
        out.put("lastBackupAt", backupService.latestBackupAt());
        SettingsService.BackupSettings settings = settingsService.backupSettings();
        out.put("backupEnabled", settings.enabled());
        out.put("backupCron", settings.cron());
        out.put("databaseSizeBytes", backupService.databaseSize());
        return out;
    }

    @PostMapping("/backups")
    public Map<String, Object> createBackup(@CurrentUser SessionUser admin) {
        return backupService.createManual();
    }

    @PostMapping("/backups/download")
    public ResponseEntity<Resource> download(@RequestParam String fileName) throws IOException {
        Path path = backupService.resolve(fileName);
        InputStreamResource resource = new InputStreamResource(Files.newInputStream(path));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + path.getFileName() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(Files.size(path))
                .body(resource);
    }

    @PostMapping("/backups/restore/preview")
    public Map<String, Object> preview(@RequestParam(required = false) String fileName,
                                       @RequestParam(required = false) MultipartFile file) throws IOException {
        if (file != null && !file.isEmpty()) {
            Path saved = backupService.saveUpload(file.getInputStream(), file.getOriginalFilename(), file.getSize());
            return backupService.preview(saved);
        }
        if (fileName == null || fileName.isBlank()) {
            throw ApiException.badRequest("请选择已有备份或上传 .db 文件");
        }
        return backupService.preview(backupService.resolve(fileName));
    }

    @PostMapping("/backups/restore/confirm")
    public Map<String, Object> confirmRestore(@CurrentUser SessionUser admin,
                                              @RequestBody Requests.ConfirmRestore req,
                                              HttpServletResponse response) {
        if (!"RESTORE".equals(req.confirmation())) {
            throw ApiException.badRequest("请输入确认词 RESTORE");
        }
        Map<String, Object> out = backupService.restore(req.fileName(), admin);
        response.addHeader(HttpHeaders.SET_COOKIE,
                SessionCookies.clear(props.sessionCookieName(), props.cookieSecure()));
        return out;
    }

    @GetMapping("/settings")
    public Map<String, String> settings() {
        return adminService.getSettings();
    }

    @PatchMapping("/settings")
    public Map<String, String> updateSettings(@CurrentUser SessionUser admin,
                                              @RequestBody Requests.SettingsPatch req) {
        return adminService.updateSettings(admin, req);
    }
}