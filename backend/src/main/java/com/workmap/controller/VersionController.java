package com.workmap.controller;

import com.workmap.common.ApiException;
import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.ReviewService;
import com.workmap.service.VersionService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class VersionController {

    private final VersionService versionService;
    private final ReviewService reviewService;

    public VersionController(VersionService versionService, ReviewService reviewService) {
        this.versionService = versionService;
        this.reviewService = reviewService;
    }

    @GetMapping("/teams/{teamId}/versions")
    public List<Map<String, Object>> list(@CurrentUser SessionUser user, @PathVariable String teamId) {
        return versionService.list(user, teamId);
    }

    @PostMapping("/teams/{teamId}/versions")
    public Map<String, Object> create(@CurrentUser SessionUser user, @PathVariable String teamId,
                                      @RequestBody Requests.CreateVersion req) {
        return versionService.create(user, teamId, req);
    }

    @PostMapping("/versions/{versionId}/set-default")
    public Map<String, Object> setDefault(@CurrentUser SessionUser user, @PathVariable String versionId,
                                          @RequestBody(required = false) Requests.SetDefault req) {
        return versionService.setDefault(user, versionId, req == null ? null : req.lockVersion());
    }

    @PatchMapping("/versions/{versionId}/status")
    public Map<String, Object> updateStatus(@CurrentUser SessionUser user, @PathVariable String versionId,
                                            @RequestBody Requests.VersionStatus req) {
        return versionService.updateStatus(user, versionId, req);
    }

    @GetMapping("/versions/{versionId}/review")
    public Map<String, Object> review(@CurrentUser SessionUser user, @PathVariable String versionId) {
        return reviewService.review(user, versionId);
    }

    @GetMapping("/versions/{versionId}/export")
    public ResponseEntity<byte[]> export(@CurrentUser SessionUser user, @PathVariable String versionId,
                                         @RequestParam(defaultValue = "md") String format) {
        String body;
        MediaType mediaType;
        String extension;
        if ("csv".equalsIgnoreCase(format)) {
            body = reviewService.csv(user, versionId);
            mediaType = new MediaType("text", "csv", StandardCharsets.UTF_8);
            extension = "csv";
        } else if ("md".equalsIgnoreCase(format)) {
            body = reviewService.markdown(user, versionId);
            mediaType = new MediaType("text", "markdown", StandardCharsets.UTF_8);
            extension = "md";
        } else {
            throw ApiException.badRequest("仅支持 md 或 csv 导出格式");
        }
        Map<String, Object> review = reviewService.review(user, versionId);
        Map<?, ?> version = (Map<?, ?>) review.get("version");
        String name = String.valueOf(version.get("name"));
        String filename = "workmap-review-" + name + "." + extension;
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"workmap-review." + extension + "\"; filename*=UTF-8''" + encoded)
                .body(body.getBytes(StandardCharsets.UTF_8));
    }
}