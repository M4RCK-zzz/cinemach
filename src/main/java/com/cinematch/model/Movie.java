package com.cinematch.model;

import java.util.List;

/**
 * Película del catálogo (inmutable: las ediciones crean una nueva instancia).
 *
 * @param id            identificador numérico
 * @param title         título en español latino
 * @param originalTitle título original (se usa para buscar el póster en TMDB)
 * @param year          año de estreno
 * @param genres        géneros
 * @param director      dirección
 * @param ageRating     clasificación por edad
 * @param minutes       duración
 * @param description   sinopsis breve
 * @param posterUrl     URL de póster personalizada (opcional, vacía si no hay)
 */
public record Movie(int id, String title, String originalTitle, int year, List<String> genres,
                    String director, AgeRating ageRating, int minutes, String description,
                    String posterUrl) {

    /** Año a partir del cual un título se considera "estreno" (solo Premium/Infantil/Staff). */
    public static final int PREMIERE_FROM_YEAR = 2022;

    public Movie {
        genres = List.copyOf(genres);
        posterUrl = posterUrl == null ? "" : posterUrl.trim();
        description = description == null ? "" : description;
        originalTitle = originalTitle == null || originalTitle.isBlank() ? title : originalTitle;
    }

    public boolean isPremiere() {
        return year >= PREMIERE_FROM_YEAR;
    }

    public boolean hasGenre(String genre) {
        return genres.stream().anyMatch(g -> g.equalsIgnoreCase(genre));
    }

    public String durationLabel() {
        return (minutes / 60) + " h " + (minutes % 60) + " min";
    }

    public Movie withPosterUrl(String url) {
        return new Movie(id, title, originalTitle, year, genres, director, ageRating, minutes, description, url);
    }
}
