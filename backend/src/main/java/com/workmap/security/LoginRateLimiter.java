package com.workmap.security;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单机内存级登录防爆破限流：同一 IP + 账号连续失败 5 次锁定 10 分钟。
 */
@Component
public class LoginRateLimiter {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(10);

    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();

    public boolean isLocked(String key) {
        Attempt a = attempts.get(key);
        if (a == null) {
            return false;
        }
        if (a.lockedUntil == null) {
            return false;
        }
        if (Instant.now().isBefore(a.lockedUntil)) {
            return true;
        }
        attempts.remove(key);
        return false;
    }

    public long remainingSeconds(String key) {
        Attempt a = attempts.get(key);
        if (a == null || a.lockedUntil == null) {
            return 0;
        }
        long seconds = Duration.between(Instant.now(), a.lockedUntil).getSeconds();
        return Math.max(0, seconds);
    }

    public void recordFailure(String key) {
        attempts.compute(key, (k, old) -> {
            int failures = old == null ? 1 : old.failures + 1;
            Instant lockedUntil = failures >= MAX_FAILURES ? Instant.now().plus(LOCK_DURATION) : null;
            return new Attempt(failures, lockedUntil);
        });
    }

    public void clear(String key) {
        attempts.remove(key);
    }

    private record Attempt(int failures, Instant lockedUntil) {
    }
}