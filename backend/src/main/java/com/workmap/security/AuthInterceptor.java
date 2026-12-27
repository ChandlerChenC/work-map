package com.workmap.security;

import com.workmap.common.ApiException;
import com.workmap.common.Hashes;
import com.workmap.config.AppProperties;
import com.workmap.mapper.AccountDao;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AuthInterceptor.class);
    private static final String WRITE_HEADER = "X-Requested-With";
    private static final String WRITE_HEADER_VALUE = "WorkMap";

    private final AccountDao accountDao;
    private final AppProperties props;

    public AuthInterceptor(AccountDao accountDao, AppProperties props) {
        this.accountDao = accountDao;
        this.props = props;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        String clientIp = resolveClientIp(request);
        request.setAttribute(CurrentUserArgumentResolver.ATTR_IP, clientIp);

        // 1. 同源写请求 CSRF 防线
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)
                && !"OPTIONS".equalsIgnoreCase(method)) {
            String marker = request.getHeader(WRITE_HEADER);
            if (!WRITE_HEADER_VALUE.equals(marker)) {
                throw ApiException.forbidden("CSRF_REQUIRED", "缺少同源请求校验头");
            }
        }

        // 2. 公开接口直接放行
        if (isPublic(path)) {
            return true;
        }

        // 3. 会话校验
        String token = SessionCookies.read(request, props.sessionCookieName()).orElse(null);
        if (token == null) {
            throw ApiException.unauthorized("UNAUTHORIZED", "请先登录");
        }
        String tokenHash = Hashes.sha256(token);
        SessionUser user = accountDao.findSessionUser(tokenHash, Hashes.now())
                .orElseThrow(() -> ApiException.unauthorized("SESSION_EXPIRED", "登录状态已失效，请重新登录"));

        request.setAttribute(CurrentUserArgumentResolver.ATTR_USER, user);
        request.setAttribute(CurrentUserArgumentResolver.ATTR_TOKEN_HASH, tokenHash);

        // 4. 强制改密阻断
        if (user.mustChangePassword() && !isAllowedDuringPasswordChange(path, method)) {
            throw ApiException.forbidden("PASSWORD_CHANGE_REQUIRED", "首次登录需先修改密码");
        }

        // 5. 双轨账号物理隔离
        if (path.startsWith("/api/admin/")) {
            if (!user.isAdmin()) {
                throw ApiException.forbidden("ADMIN_ONLY", "该接口仅限系统管理员访问");
            }
        } else if (!path.startsWith("/api/auth/")) {
            if (!user.isEmployee()) {
                throw ApiException.forbidden("EMPLOYEE_ONLY", "系统管理员不可访问团队业务接口");
            }
        }
        return true;
    }

    private boolean isAllowedDuringPasswordChange(String path, String method) {
        return ("/api/auth/me".equals(path) && "GET".equalsIgnoreCase(method))
                || ("/api/auth/change-password".equals(path) && "POST".equalsIgnoreCase(method))
                || ("/api/auth/logout".equals(path) && "POST".equalsIgnoreCase(method));
    }

    private boolean isPublic(String path) {
        if ("/api/health".equals(path) || "/api/public/config".equals(path)) {
            return true;
        }
        if ("/api/auth/login".equals(path) || "/api/auth/logout".equals(path)) {
            return true;
        }
        if ("/api/auth/setup".equals(path) || "/api/auth/setup/status".equals(path)) {
            return true;
        }
        return path.startsWith("/api/auth/invite/") || path.startsWith("/api/auth/reset-password/");
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (props.trustForwardedHeaders()) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                return xff.split(",")[0].trim();
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) {
                return realIp.trim();
            }
            String proto = request.getHeader("X-Forwarded-Proto");
            if (proto != null) {
                log.debug("forwarded proto: {}", proto);
            }
        }
        return request.getRemoteAddr();
    }
}