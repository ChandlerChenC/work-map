package com.workmap.service;

import com.workmap.common.Hashes;
import com.workmap.common.Ids;
import com.workmap.mapper.AccountDao;
import com.workmap.security.SessionUser;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class SessionService {

    private final AccountDao accountDao;
    private final SettingsService settingsService;

    public SessionService(AccountDao accountDao, SettingsService settingsService) {
        this.accountDao = accountDao;
        this.settingsService = settingsService;
    }

    public long ttlSeconds() {
        return settingsService.sessionTtlHours() * 3600L;
    }

    public String createSession(String userId, String userAgent) {
        String raw = Ids.token();
        String hash = Hashes.sha256(raw);
        String now = Hashes.now();
        String expires = Hashes.plusHours(now, settingsService.sessionTtlHours());
        accountDao.insertSession(hash, userId, userAgent, expires, now);
        return raw;
    }

    public Optional<SessionUser> authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return accountDao.findSessionUser(Hashes.sha256(rawToken), Hashes.now());
    }

    public void deleteByRawToken(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            accountDao.deleteSession(Hashes.sha256(rawToken));
        }
    }

    public void deleteAllForUser(String userId) {
        accountDao.deleteSessionsForUser(userId);
    }

    public void deleteOtherSessions(String userId, String keepTokenHash) {
        accountDao.deleteOtherSessions(userId, keepTokenHash);
    }

    @Scheduled(cron = "0 17 4 * * *")
    public void purgeExpired() {
        accountDao.deleteExpiredSessions(Hashes.now());
    }
}