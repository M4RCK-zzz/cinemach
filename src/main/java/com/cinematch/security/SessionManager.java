package com.cinematch.security;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Sesiones en memoria con token aleatorio, expiración deslizante y token CSRF por sesión. */
public final class SessionManager {

    public static final String COOKIE_NAME = "CM_SESSION";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Duration ttl;

    public SessionManager(Duration ttl) {
        this.ttl = ttl;
    }

    public Session create(String userId) {
        purgeExpired();
        Session s = new Session(randomToken(), userId, randomToken(), Instant.now().plus(ttl));
        sessions.put(s.token(), s);
        return s;
    }

    public Optional<Session> find(String token) {
        if (token == null) return Optional.empty();
        Session s = sessions.get(token);
        if (s == null) return Optional.empty();
        if (s.expiresAt().isBefore(Instant.now())) {
            sessions.remove(token);
            return Optional.empty();
        }
        s.touch(Instant.now().plus(ttl));
        return Optional.of(s);
    }

    public void invalidate(String token) {
        if (token != null) sessions.remove(token);
    }

    /** Cierra todas las sesiones de un usuario (p. ej. al desactivarlo o cambiar su contraseña). */
    public void invalidateUser(String userId) {
        sessions.values().removeIf(s -> s.userId().equals(userId));
    }

    public long activeCount() {
        purgeExpired();
        return sessions.size();
    }

    public int ttlSeconds() {
        return (int) ttl.toSeconds();
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        sessions.values().removeIf(s -> s.expiresAt().isBefore(now));
    }

    static String randomToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Sesión activa. El mensaje "flash" se muestra una sola vez tras una redirección. */
    public static final class Session {
        private final String token;
        private final String userId;
        private final String csrf;
        private volatile Instant expiresAt;
        private volatile String flash;
        private volatile String flashKind = "ok";

        Session(String token, String userId, String csrf, Instant expiresAt) {
            this.token = token;
            this.userId = userId;
            this.csrf = csrf;
            this.expiresAt = expiresAt;
        }

        public String token() { return token; }
        public String userId() { return userId; }
        public String csrf() { return csrf; }
        public Instant expiresAt() { return expiresAt; }

        void touch(Instant newExpiry) { this.expiresAt = newExpiry; }

        public void flash(String message) { flash(message, "ok"); }

        public void flash(String message, String kind) {
            this.flash = message;
            this.flashKind = kind;
        }

        /** Devuelve [mensaje, tipo] y lo borra, o null si no hay mensaje. */
        public synchronized String[] consumeFlash() {
            if (flash == null) return null;
            String[] r = {flash, flashKind};
            flash = null;
            return r;
        }
    }
}
