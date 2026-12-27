package com.workmap.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.mapper.AuditDao;
import com.workmap.model.AuditLog;
import com.workmap.security.CurrentUserArgumentResolver;
import com.workmap.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditDao auditDao;
    private final ObjectMapper objectMapper;

    public AuditService(AuditDao auditDao, ObjectMapper objectMapper) {
        this.auditDao = auditDao;
        this.objectMapper = objectMapper;
    }

    public void log(String action, String targetType, String targetId, String targetLabel, Object detail) {
        try {
            HttpServletRequest request = currentRequest();
            SessionUser actor = request == null ? null
                    : (SessionUser) request.getAttribute(CurrentUserArgumentResolver.ATTR_USER);
            String ip = request == null ? null
                    : (String) request.getAttribute(CurrentUserArgumentResolver.ATTR_IP);
            String detailJson = detail == null ? null : objectMapper.writeValueAsString(detail);
            auditDao.insert(new AuditLog(
                    Ids.newId("log"),
                    actor == null ? null : actor.id(),
                    actor == null ? "SYSTEM" : actor.displayName(),
                    action, targetType, targetId, targetLabel, detailJson, ip, Hashes.now()
            ));
        } catch (Exception e) {
            log.warn("写入审计日志失败: {}", e.getMessage());
        }
    }

    public void logAnonymous(String actorName, String action, String targetType,
                             String targetId, String targetLabel, Object detail) {
        try {
            String detailJson = detail == null ? null : objectMapper.writeValueAsString(detail);
            auditDao.insert(new AuditLog(
                    Ids.newId("log"), null, actorName, action, targetType,
                    targetId, targetLabel, detailJson, null, Hashes.now()
            ));
        } catch (Exception e) {
            log.warn("写入审计日志失败: {}", e.getMessage());
        }
    }

    public List<AuditLog> list(String keyword, int page, int size) {
        int safeSize = Math.max(1, Math.min(200, size));
        int safePage = Math.max(1, page);
        return auditDao.list(keyword, safeSize, (safePage - 1) * safeSize);
    }

    public long count(String keyword) {
        return auditDao.count(keyword);
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }
}