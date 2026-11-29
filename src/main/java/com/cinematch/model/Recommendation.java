package com.cinematch.model;

/** Resultado del motor: película, puntaje normalizado (0..1) y explicación legible. */
public record Recommendation(Movie movie, double score, String reason) {
    public int matchPercent() {
        return (int) Math.round(Math.max(0, Math.min(1, score)) * 100);
    }
}
