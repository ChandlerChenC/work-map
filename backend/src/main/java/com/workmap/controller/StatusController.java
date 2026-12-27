package com.workmap.controller;

import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.StatusService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/teams/{teamId}/statuses")
public class StatusController {

    private final StatusService statusService;

    public StatusController(StatusService statusService) {
        this.statusService = statusService;
    }

    @GetMapping
    public List<Map<String, Object>> list(@CurrentUser SessionUser user, @PathVariable String teamId) {
        return statusService.list(user, teamId);
    }

    @PostMapping
    public Map<String, Object> create(@CurrentUser SessionUser user, @PathVariable String teamId,
                                      @RequestBody Requests.CreateStatus req) {
        return statusService.create(user, teamId, req);
    }

    @PatchMapping("/{statusId}")
    public Map<String, Object> update(@CurrentUser SessionUser user, @PathVariable String teamId,
                                      @PathVariable String statusId,
                                      @RequestBody Requests.PatchStatus req) {
        return statusService.update(user, teamId, statusId, req);
    }

    @GetMapping("/{statusId}/usage")
    public Map<String, Object> usage(@CurrentUser SessionUser user, @PathVariable String teamId,
                                     @PathVariable String statusId) {
        return statusService.usage(user, teamId, statusId);
    }

    @DeleteMapping("/{statusId}")
    public Map<String, Object> delete(@CurrentUser SessionUser user, @PathVariable String teamId,
                                      @PathVariable String statusId,
                                      @RequestParam(required = false) String fallbackStatusId) {
        return statusService.delete(user, teamId, statusId, fallbackStatusId);
    }
}