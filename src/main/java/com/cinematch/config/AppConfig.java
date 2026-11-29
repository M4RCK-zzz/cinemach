package com.cinematch.config;

import java.nio.file.Path;

/**
 * Configuración leída de variables de entorno (estilo 12-factor), con valores por defecto
 * pensados para ejecutar en local desde NetBeans sin configurar nada.
 */
public final class AppConfig {

    private final int port;
    private final Path dataDir;
    private final String tmdbApiKey;
    private final String tmdbReadToken;
    private final boolean forceSecureCookies;
    private final int sessionHours;
    private final boolean prefetchPosters;

    private AppConfig() {
        this.port = intEnv("PORT", 8080);
        this.dataDir = Path.of(env("DATA_DIR", "data")).toAbsolutePath();
        this.tmdbApiKey = env("TMDB_API_KEY", "");
        this.tmdbReadToken = env("TMDB_READ_TOKEN", "");
        this.forceSecureCookies = Boolean.parseBoolean(env("COOKIE_SECURE", "false"));
        this.sessionHours = intEnv("SESSION_HOURS", 8);
        this.prefetchPosters = Boolean.parseBoolean(env("POSTER_PREFETCH", "true"));
    }

    public static AppConfig fromEnvironment() {
        return new AppConfig();
    }

    /** Contraseña inicial de un usuario semilla; se puede sobrescribir con una variable de entorno. */
    public static String seedPassword(String envName, String fallback) {
        return env(envName, fallback);
    }

    public int port() { return port; }
    public Path dataDir() { return dataDir; }
    public String tmdbApiKey() { return tmdbApiKey; }
    public String tmdbReadToken() { return tmdbReadToken; }
    public boolean tmdbEnabled() { return !tmdbApiKey.isBlank() || !tmdbReadToken.isBlank(); }
    public boolean forceSecureCookies() { return forceSecureCookies; }
    public int sessionHours() { return sessionHours; }
    public boolean prefetchPosters() { return prefetchPosters; }

    static String env(String name, String fallback) {
        String v = System.getenv(name);
        if (v == null || v.isBlank()) v = System.getProperty(name);
        return v == null || v.isBlank() ? fallback : v.trim();
    }

    static int intEnv(String name, int fallback) {
        try {
            return Integer.parseInt(env(name, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
