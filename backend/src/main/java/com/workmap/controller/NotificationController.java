package com.workmap.controller;

import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/notifications")
    public Map<String, Object> list(@CurrentUser SessionUser user,
                                    @RequestParam(defaultValue = "false") boolean unreadOnly,
                                    @RequestParam(defaultValue = "50") int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", notificationService.list(user, unreadOnly, limit));
        out.put("unreadCount", notificationService.unreadCount(user.id()));
        return out;
    }

    @PostMapping("/notifications/read")
    public Map<String, Object> read(@CurrentUser SessionUser user,
                                    @RequestBody Requests.ReadNotifications req) {
        int marked = notificationService.markRead(user, req);
        return Map.of("ok", true, "marked", marked,
                "unreadCount", notificationService.unreadCount(user.id()));
    }
}