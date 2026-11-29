package com.cinematch.model;

/**
 * Tipos de usuario de la plataforma.
 * <ul>
 *   <li>ADMIN: gestiona usuarios, catálogo y ve todos los reportes.</li>
 *   <li>SUPERVISOR: ve métricas y actividad, puede activar/desactivar suscriptores.</li>
 *   <li>PREMIUM: catálogo completo, incluidos estrenos, lista ilimitada.</li>
 *   <li>ESTANDAR: catálogo sin estrenos, lista de hasta 20 títulos.</li>
 *   <li>INFANTIL: solo contenido ATP y +7.</li>
 * </ul>
 */
public enum Role {
    ADMIN("Administrador"),
    SUPERVISOR("Supervisor"),
    PREMIUM("Premium"),
    ESTANDAR("Estándar"),
    INFANTIL("Infantil");

    public static final int STANDARD_LIST_LIMIT = 20;

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isStaff() {
        return this == ADMIN || this == SUPERVISOR;
    }

    public boolean isSubscriber() {
        return !isStaff();
    }

    /** Puede reproducir estrenos (títulos marcados como premium). */
    public boolean canPlayPremium() {
        return this != ESTANDAR;
    }

    public int maxAge() {
        return this == INFANTIL ? 7 : 18;
    }

    public int listLimit() {
        return this == ESTANDAR ? STANDARD_LIST_LIMIT : Integer.MAX_VALUE;
    }

    public static Role parse(String value, Role fallback) {
        if (value == null) return fallback;
        try {
            return Role.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
