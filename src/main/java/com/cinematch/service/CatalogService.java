package com.cinematch.service;

import com.cinematch.data.Database;
import com.cinematch.model.Movie;
import com.cinematch.model.User;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reglas de visibilidad por tipo de usuario, búsqueda y estadísticas de popularidad. */
public final class CatalogService {

    /** Promedio y cantidad de calificaciones, vistas y promedio bayesiano de una película. */
    public record MovieStats(double average, int count, long views, double bayesian) {
        public static final MovieStats EMPTY = new MovieStats(0, 0, 0, 0);
    }

    private static final double BAYES_WEIGHT = 5.0;

    private final Database db;

    public CatalogService(Database db) {
        this.db = db;
    }

    public boolean canView(User u, Movie m) {
        return m.ageRating().minAge() <= u.role().maxAge();
    }

    public boolean canPlay(User u, Movie m) {
        return canView(u, m) && (!m.isPremiere() || u.role().canPlayPremium());
    }

    public List<Movie> visibleTo(User u) {
        return db.movies().stream().filter(m -> canView(u, m)).toList();
    }

    public List<Movie> search(User u, String query, String genre, String sort) {
        String q = normalize(query);
        List<Movie> result = visibleTo(u).stream()
                .filter(m -> genre == null || genre.isBlank() || m.hasGenre(genre))
                .filter(m -> q.isEmpty() || normalize(m.title()).contains(q) || normalize(m.originalTitle()).contains(q)
                        || normalize(m.director()).contains(q) || String.valueOf(m.year()).equals(q))
                .toList();
        Map<Integer, MovieStats> stats = stats();
        Comparator<Movie> cmp = switch (sort == null ? "" : sort) {
            case "anio" -> Comparator.comparingInt(Movie::year).reversed();
            case "titulo" -> Comparator.comparing(m -> normalize(m.title()));
            case "duracion" -> Comparator.comparingInt(Movie::minutes);
            default -> Comparator.comparingDouble((Movie m) -> stats.getOrDefault(m.id(), MovieStats.EMPTY).bayesian()).reversed();
        };
        return result.stream().sorted(cmp).toList();
    }

    /** Estadísticas agregadas de todas las películas (comunidad + usuarios reales). */
    public Map<Integer, MovieStats> stats() {
        Map<Integer, double[]> acc = new HashMap<>(); // [suma, cantidad]
        double total = 0;
        long n = 0;
        for (Map<Integer, Integer> row : db.ratingMatrix().values()) {
            for (Map.Entry<Integer, Integer> e : row.entrySet()) {
                double[] a = acc.computeIfAbsent(e.getKey(), k -> new double[2]);
                a[0] += e.getValue();
                a[1]++;
                total += e.getValue();
                n++;
            }
        }
        double globalMean = n == 0 ? 3.5 : total / n;
        Map<Integer, Long> views = db.viewCounts();
        Map<Integer, MovieStats> out = new HashMap<>();
        for (Movie m : db.movies()) {
            double[] a = acc.getOrDefault(m.id(), new double[2]);
            double avg = a[1] == 0 ? 0 : a[0] / a[1];
            double bayes = (BAYES_WEIGHT * globalMean + a[0]) / (BAYES_WEIGHT + a[1]);
            out.put(m.id(), new MovieStats(avg, (int) a[1], views.getOrDefault(m.id(), 0L), bayes));
        }
        return out;
    }

    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }
}
