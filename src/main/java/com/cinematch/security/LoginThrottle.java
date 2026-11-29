package com.cinematch.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bloquea temporalmente una cuenta tras varios intentos fallidos (protección contra fuerza bruta). */
public final class LoginThrottle {

    private final int maxAttempts;
    private final Duration lockTime;
    private final Map<String, Entry> attempts = new ConcurrentHashMap<>();

    public LoginThrottle(int maxAttempts, Duration lockTime) {
        this.maxAttempts = maxAttempts;
        this.lockTime = lockTime;
    }

    public boolean isLocked(String key) {
        Entry e = attempts.get(normalize(key));
        return e != null && e.lockedUntil != null && e.lockedUntil.isAfter(Instant.now());
    }

    public void recordFailure(String key) {
        attempts.compute(normalize(key), (k, e) -> {
            if (e == null || (e.lockedUntil != null && e.lockedUntil.isBefore(Instant.now()))) e = new Entry();
            e.failures++;
            if (e.failures >= maxAttempts) e.lockedUntil = Instant.now().plus(lockTime);
            return e;
        });
    }

    public void recordSuccess(String key) {
        attempts.remove(normalize(key));
    }

    public long lockMinutes() {
        return lockTime.toMinutes();
    }

    private static String normalize(String key) {
        return key == null ? "" : key.trim().toLowerCase();
    }

    private static final class Entry {
        int failures;
        Instant lockedUntil;
    }
}
