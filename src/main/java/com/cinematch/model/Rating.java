package com.cinematch.model;

import java.time.Instant;

/** Calificación de 1 a 5 estrellas. */
public record Rating(String userId, int movieId, int stars, Instant at) {
    public Rating {
        if (stars < 1 || stars > 5) throw new IllegalArgumentException("La calificación debe estar entre 1 y 5");
    }
}
