package com.cinematch.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Cuenta de usuario. Los métodos son sincronizados porque varias peticiones pueden tocarla a la vez. */
public final class User {

    private final String id;
    private final String username;
    private String displayName;
    private String email;
    private Role role;
    private String passwordHash;
    private boolean active;
    private final Set<String> favoriteGenres = new LinkedHashSet<>();
    private final Instant createdAt;
    private Instant lastLogin;

    public User(String id, String username, String displayName, String email, Role role,
                String passwordHash, boolean active, Set<String> favoriteGenres,
                Instant createdAt, Instant lastLogin) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.email = email;
        this.role = role;
        this.passwordHash = passwordHash;
        this.active = active;
        if (favoriteGenres != null) this.favoriteGenres.addAll(favoriteGenres);
        this.createdAt = createdAt == null ? Instant.now() : createdAt;
        this.lastLogin = lastLogin;
    }

    public String id() { return id; }
    public String username() { return username; }
    public synchronized String displayName() { return displayName; }
    public synchronized String email() { return email; }
    public synchronized Role role() { return role; }
    public synchronized String passwordHash() { return passwordHash; }
    public synchronized boolean active() { return active; }
    public Instant createdAt() { return createdAt; }
    public synchronized Instant lastLogin() { return lastLogin; }

    public synchronized Set<String> favoriteGenres() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(favoriteGenres));
    }

    public synchronized void setDisplayName(String v) { this.displayName = v; }
    public synchronized void setEmail(String v) { this.email = v; }
    public synchronized void setRole(Role v) { this.role = v; }
    public synchronized void setPasswordHash(String v) { this.passwordHash = v; }
    public synchronized void setActive(boolean v) { this.active = v; }
    public synchronized void setLastLogin(Instant v) { this.lastLogin = v; }

    public synchronized void setFavoriteGenres(Set<String> genres) {
        favoriteGenres.clear();
        if (genres != null) favoriteGenres.addAll(genres);
    }

    public String initials() {
        String n = displayName();
        if (n == null || n.isBlank()) n = username;
        String[] parts = n.trim().split("\\s+");
        String a = parts[0].substring(0, 1);
        String b = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (a + b).toUpperCase();
    }
}
