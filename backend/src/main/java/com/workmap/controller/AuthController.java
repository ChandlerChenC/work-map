package com.workmap.controller;

import com.workmap.common.Validation;
import com.workmap.config.AppProperties;
import com.workmap.dto.Requests;
import com.workmap.security.CurrentUser;
import com.workmap.security.CurrentUserArgumentResolver;
import com.workmap.security.SessionCookies;
import com.workmap.security.SessionUser;
import com.workmap.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AppProperties props;

    public AuthController(AuthService authService, AppProperties props) {
        this.authService = authService;
        this.props = props;
    }

    @GetMapping("/setup/status")
    public Map<String, Object> setupStatus() {
        return Map.of("initialized", authService.initialized());
    }

    @PostMapping("/setup")
    public ResponseEntity<Map<String, Object>> setup(@RequestBody Requests.Setup req,
                                                     HttpServletRequest request,
                                                     HttpServletResponse response) {
        AuthService.LoginOutcome outcome = authService.setup(req, request.getHeader("User-Agent"));
        writeSessionCookie(response, outcome.rawToken());
        return ResponseEntity.ok(loginResponse(outcome));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Requests.Login req, HttpServletRequest request,
                                     HttpServletResponse response) {
        String ip = (String) request.getAttribute(CurrentUserArgumentResolver.ATTR_IP);
        AuthService.LoginOutcome outcome = authService.login(req, ip, request.getHeader("User-Agent"));
        writeSessionCookie(response, outcome.rawToken());
        return loginResponse(outcome);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(HttpServletRequest request, HttpServletResponse response) {
        String raw = SessionCookies.read(request, props.sessionCookieName()).orElse(null);
        authService.logout(raw);
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookies.clear(props.sessionCookieName(), props.cookieSecure()));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping("/me")
    public Map<String, Object> me(@CurrentUser SessionUser user) {
        return authService.userView(user);
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(@CurrentUser SessionUser user,
                                              @RequestBody Requests.ChangePassword req,
                                              HttpServletRequest request) {
        String tokenHash = (String) request.getAttribute(CurrentUserArgumentResolver.ATTR_TOKEN_HASH);
        authService.changePassword(user, req, tokenHash);
        return Map.of("ok", true, "message", "密码已更新，其他设备已被强制下线");
    }

    @GetMapping("/invite/{token}")
    public Map<String, Object> invitePreview(@PathVariable String token) {
        return authService.invitePreview(token);
    }

    @PostMapping("/invite/{token}/register")
    public ResponseEntity<Map<String, Object>> inviteRegister(@PathVariable String token,
                                                              @RequestBody Requests.InviteRegister req,
                                                              HttpServletRequest request,
                                                              HttpServletResponse response) {
        Validation.username(req.username());
        AuthService.LoginOutcome outcome = authService.registerByInvite(
                token, req, request.getHeader("User-Agent"));
        writeSessionCookie(response, outcome.rawToken());
        return ResponseEntity.ok(loginResponse(outcome));
    }

    @PostMapping("/reset-password/{token}")
    public Map<String, Object> resetPassword(@PathVariable String token, @RequestBody Requests.ResetPassword req) {
        authService.resetPassword(token, req);
        return Map.of("ok", true, "message", "密码已重置，请使用新密码登录");
    }

    private void writeSessionCookie(HttpServletResponse response, String rawToken) {
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookies.create(
                props.sessionCookieName(), rawToken, authService.sessionTtlSeconds(), props.cookieSecure()));
    }

    private Map<String, Object> loginResponse(AuthService.LoginOutcome outcome) {
        return Map.of(
                "user", authService.userView(outcome.user()),
                "redirect", outcome.redirect()
        );
    }
}