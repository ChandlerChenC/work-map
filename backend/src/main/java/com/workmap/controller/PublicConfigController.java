package com.workmap.controller;

import com.workmap.service.SettingsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class PublicConfigController {

    private final SettingsService settingsService;

    public PublicConfigController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    /** 登录前也可读取的白名单品牌配置。 */
    @GetMapping("/api/public/config")
    public Map<String, Object> config() {
        return Map.of("systemTitle", settingsService.systemTitle());
    }
}