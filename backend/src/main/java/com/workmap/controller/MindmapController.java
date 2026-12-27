package com.workmap.controller;

import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.MindmapService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/mindmap")
public class MindmapController {

    private final MindmapService mindmapService;

    public MindmapController(MindmapService mindmapService) {
        this.mindmapService = mindmapService;
    }

    @GetMapping("/workspace")
    public Map<String, Object> workspace(@CurrentUser SessionUser user) {
        return mindmapService.workspace(user);
    }

    @GetMapping("/teams/{teamId}/versions/{versionId}")
    public Map<String, Object> versionTree(@CurrentUser SessionUser user, @PathVariable String teamId,
                                           @PathVariable String versionId) {
        return mindmapService.versionTree(user, teamId, versionId);
    }
}