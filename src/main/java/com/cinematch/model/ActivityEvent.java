package com.cinematch.model;

import java.time.Instant;

/** Evento de auditoría (inicio de sesión, calificación, cambios administrativos...). */
public record ActivityEvent(Instant at, String username, String type, String detail) {
}
