package com.cinematch.service;

import com.cinematch.data.Database;
import com.cinematch.ml.J48Recommender;
import com.cinematch.model.Movie;
import com.cinematch.model.Rating;
import com.cinematch.model.Recommendation;
import com.cinematch.model.User;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Motor de recomendación híbrido:
 * <ol>
 *   <li><b>Árbol de decisión J48 (Weka)</b>: clasificador supervisado entrenado con todas las
 *       calificaciones (usuarios + comunidad) que predice si al usuario le gustará cada candidato
 *       ("recomienda": estrellas ≥ 4). Es la señal principal cuando hay suficientes datos.</li>
 *   <li><b>Basado en contenido</b>: perfil de gustos por género y director construido con las
 *       calificaciones, lo visto y los géneros favoritos declarados.</li>
 *   <li><b>Filtrado colaborativo usuario-usuario</b>: similitud de Pearson con penalización por poca
 *       superposición (segundo plano frente a J48).</li>
 *   <li><b>Popularidad</b>: promedio bayesiano + vistas, para el "arranque en frío".</li>
 * </ol>
 * Los pesos se adaptan: J48 domina cuando está entrenado; sin datos suficientes se usa el híbrido clásico.
 * Cada recomendación incluye una explicación legible ("J48 · porque te gusta Ciencia ficción · confianza 82%").
 */
public final class RecommendationEngine {

    private static final int NEIGHBORS = 25;
    private static final double SHRINK = 5.0;

    private final Database db;
    private final CatalogService catalog;
    private final J48Recommender j48;

    public RecommendationEngine(Database db, CatalogService catalog) {
        this.db = db;
        this.catalog = catalog;
        this.j48 = new J48Recommender(db);
    }

    /** Acceso al motor Weka (métricas de evaluación, resumen del modelo) para el panel o pruebas. */
    public J48Recommender weka() {
        return j48;
    }

    /** Métricas de la última validación cruzada del modelo J48, si fue posible entrenarlo. */
    public Optional<J48Recommender.EvaluationSummary> modelEvaluation() {
        return j48.lastEvaluation();
    }

    // ================================================================ recomendaciones personales

    public List<Recommendation> recommendFor(User user, int limit) {
        Map<Integer, Rating> mine = db.ratingsOf(user.id());
        Set<Integer> seen = new HashSet<>(db.watchedOf(user.id()).keySet());
        seen.addAll(mine.keySet());

        List<Movie> candidates = catalog.visibleTo(user).stream().filter(m -> !seen.contains(m.id())).toList();
        if (candidates.isEmpty()) return List.of();

        TasteProfile profile = TasteProfile.build(user, mine, db.watchedOf(user.id()).keySet(), db);
        Map<Integer, Double> cf = collaborativePredictions(user.id());
        Map<Integer, CatalogService.MovieStats> stats = catalog.stats();

        double[] contentRaw = new double[candidates.size()];
        double[] cfRaw = new double[candidates.size()];
        double[] popRaw = new double[candidates.size()];
        double[] j48Raw = new double[candidates.size()];
        boolean j48Ready = j48.isReady();
        for (int i = 0; i < candidates.size(); i++) {
            Movie m = candidates.get(i);
            contentRaw[i] = profile.score(m);
            CatalogService.MovieStats s = stats.getOrDefault(m.id(), CatalogService.MovieStats.EMPTY);
            popRaw[i] = s.bayesian() + Math.log1p(s.views()) * 0.15;
            cfRaw[i] = cf.getOrDefault(m.id(), Double.NaN);
            j48Raw[i] = j48Ready ? j48.probabilityRecommend(user, m) : -1.0;
        }
        double[] content = minMax(contentRaw);
        double[] pop = minMax(popRaw);
        double[] cfNorm = minMaxIgnoringNaN(cfRaw);

        int n = mine.size();
        double wCf = n >= 3 && !cf.isEmpty() ? Math.min(0.45, 0.15 + n * 0.02) : 0.0;
        double wContent = profile.isEmpty() ? 0.15 : 0.45;
        double wJ48 = 0.0;
        if (j48Ready) {
            wJ48 = 0.55;                              // el árbol es la señal principal
            wContent = profile.isEmpty() ? 0.05 : 0.25;
            wCf = Math.min(0.10, wCf);                // el CF queda como señal secundaria
        }
        double wPop = Math.max(0.0, 1.0 - wJ48 - wContent - wCf);

        List<Recommendation> out = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            Movie m = candidates.get(i);
            double c = Double.isNaN(cfNorm[i]) ? pop[i] * 0.8 : cfNorm[i]; // sin vecinos: aproximación por popularidad
            double pJ48 = j48Raw[i] < 0 ? 0.5 : j48Raw[i];                  // sin predicción: neutro
            double partCf = wCf * c, partContent = wContent * content[i], partPop = wPop * pop[i], partJ48 = wJ48 * pJ48;
            double score = partCf + partContent + partPop + partJ48;
            String reason;
            if (j48Ready && j48Raw[i] >= 0.62 && partJ48 >= partContent && partJ48 >= Math.max(partCf, partPop)) {
                reason = j48.explain(user, m, j48Raw[i]);
            } else if (partCf >= partContent && partCf >= partPop && !Double.isNaN(cfNorm[i]) && wCf > 0) {
                reason = "Espectadores con gustos como los tuyos la calificaron alto";
            } else if (!profile.isEmpty() && (partContent >= partPop || content[i] >= 0.5)) {
                reason = profile.explain(m);
            } else if (j48Ready && j48Raw[i] >= 0.55) {
                reason = j48.explain(user, m, j48Raw[i]);
            } else {
                reason = "Popular en CineMatch";
            }
            out.add(new Recommendation(m, 0.55 + 0.44 * score, reason));
        }
        out.sort(Comparator.comparingDouble(Recommendation::score).reversed());
        return diversify(out, limit);
    }

    /** Evita que la fila quede dominada por una sola saga/director (máx. 3 por director). */
    private static List<Recommendation> diversify(List<Recommendation> ranked, int limit) {
        Map<String, Integer> perDirector = new HashMap<>();
        List<Recommendation> picked = new ArrayList<>();
        List<Recommendation> overflow = new ArrayList<>();
        for (Recommendation r : ranked) {
            int c = perDirector.merge(r.movie().director(), 1, Integer::sum);
            if (c <= 3) picked.add(r); else overflow.add(r);
            if (picked.size() >= limit) return picked;
        }
        for (Recommendation r : overflow) {
            if (picked.size() >= limit) break;
            picked.add(r);
        }
        return picked;
    }

    // ================================================================ "Porque viste..."

    /** Película ancla: la mejor calificada (≥4) más reciente del usuario. */
    public Optional<Movie> anchorFor(User user) {
        return db.ratingsOf(user.id()).values().stream()
                .filter(r -> r.stars() >= 4)
                .max(Comparator.comparingInt(Rating::stars).thenComparing(Rating::at))
                .flatMap(r -> db.movie(r.movieId()))
                .filter(m -> catalog.canView(user, m));
    }

    public List<Recommendation> becauseYouWatched(User user, Movie anchor, int limit) {
        Set<Integer> seen = new HashSet<>(db.watchedOf(user.id()).keySet());
        seen.addAll(db.ratingsOf(user.id()).keySet());
        return similarTo(anchor, user, limit + seen.size()).stream()
                .filter(r -> !seen.contains(r.movie().id()))
                .limit(limit).toList();
    }

    // ================================================================ similitud ítem-ítem

    public List<Recommendation> similarTo(Movie base, User user, int limit) {
        Map<String, Map<Integer, Integer>> matrix = db.ratingMatrix();
        List<Recommendation> out = new ArrayList<>();
        for (Movie m : catalog.visibleTo(user)) {
            if (m.id() == base.id()) continue;
            double genre = jaccard(base.genres(), m.genres());
            boolean sameDirector = base.director().equalsIgnoreCase(m.director());
            double co = coRatingCosine(matrix, base.id(), m.id());
            double era = 1.0 - Math.min(1.0, Math.abs(base.year() - m.year()) / 40.0);
            double score = 0.55 * genre + (sameDirector ? 0.2 : 0) + 0.2 * co + 0.05 * era;
            if (score <= 0.1) continue;
            String reason = sameDirector ? "Del mismo director: " + m.director()
                    : "En común: " + String.join(", ", intersection(base.genres(), m.genres()));
            out.add(new Recommendation(m, Math.min(0.99, 0.5 + score * 0.6), reason));
        }
        out.sort(Comparator.comparingDouble(Recommendation::score).reversed());
        return out.subList(0, Math.min(limit, out.size()));
    }

    // ================================================================ listas generales

    public List<Movie> trending(User user, int limit) {
        Map<Integer, CatalogService.MovieStats> stats = catalog.stats();
        ToDoubleFunction<Movie> heat = m -> {
            CatalogService.MovieStats s = stats.getOrDefault(m.id(), CatalogService.MovieStats.EMPTY);
            return s.views() * 3.0 + s.count() * 0.5 + s.bayesian() + (m.year() >= 2019 ? 2.0 : 0);
        };
        return catalog.visibleTo(user).stream()
                .sorted(Comparator.comparingDouble(heat).reversed()).limit(limit).toList();
    }

    public List<Movie> topRated(User user, int limit) {
        Map<Integer, CatalogService.MovieStats> stats = catalog.stats();
        return catalog.visibleTo(user).stream()
                .sorted(Comparator.comparingDouble((Movie m) -> stats.getOrDefault(m.id(), CatalogService.MovieStats.EMPTY).bayesian()).reversed())
                .limit(limit).toList();
    }

    // ================================================================ filtrado colaborativo

    /** Predicción de nota (escala 1..5) para películas no calificadas, basada en vecinos similares. */
    Map<Integer, Double> collaborativePredictions(String userId) {
        Map<String, Map<Integer, Integer>> matrix = db.ratingMatrix();
        Map<Integer, Integer> mine = matrix.get(userId);
        if (mine == null || mine.size() < 2) return Map.of();
        double myMean = mean(mine);

        record Neighbor(Map<Integer, Integer> ratings, double mean, double sim) {}
        List<Neighbor> neighbors = new ArrayList<>();
        for (Map.Entry<String, Map<Integer, Integer>> e : matrix.entrySet()) {
            if (e.getKey().equals(userId)) continue;
            Map<Integer, Integer> other = e.getValue();
            double otherMean = mean(other);
            double num = 0, da = 0, db2 = 0;
            int overlap = 0;
            for (Map.Entry<Integer, Integer> r : mine.entrySet()) {
                Integer o = other.get(r.getKey());
                if (o == null) continue;
                double a = r.getValue() - myMean, b = o - otherMean;
                num += a * b;
                da += a * a;
                db2 += b * b;
                overlap++;
            }
            if (overlap < 2 || da == 0 || db2 == 0) continue;
            double sim = num / Math.sqrt(da * db2) * (overlap / (overlap + SHRINK));
            if (sim > 0.05) neighbors.add(new Neighbor(other, otherMean, sim));
        }
        neighbors.sort(Comparator.comparingDouble(Neighbor::sim).reversed());
        List<Neighbor> top = neighbors.subList(0, Math.min(NEIGHBORS, neighbors.size()));

        Map<Integer, double[]> acc = new HashMap<>(); // [suma ponderada, suma |sim|]
        for (Neighbor nb : top) {
            for (Map.Entry<Integer, Integer> r : nb.ratings().entrySet()) {
                if (mine.containsKey(r.getKey())) continue;
                double[] a = acc.computeIfAbsent(r.getKey(), k -> new double[2]);
                a[0] += nb.sim() * (r.getValue() - nb.mean());
                a[1] += Math.abs(nb.sim());
            }
        }
        Map<Integer, Double> pred = new HashMap<>();
        acc.forEach((mid, a) -> {
            if (a[1] > 0) pred.put(mid, Math.max(1, Math.min(5, myMean + a[0] / a[1])));
        });
        return pred;
    }

    private static double coRatingCosine(Map<String, Map<Integer, Integer>> matrix, int a, int b) {
        double dot = 0, na = 0, nb = 0;
        for (Map<Integer, Integer> row : matrix.values()) {
            Integer ra = row.get(a), rb = row.get(b);
            if (ra != null) na += (ra - 3.0) * (ra - 3.0);
            if (rb != null) nb += (rb - 3.0) * (rb - 3.0);
            if (ra != null && rb != null) dot += (ra - 3.0) * (rb - 3.0);
        }
        if (na == 0 || nb == 0) return 0;
        return Math.max(0, dot / Math.sqrt(na * nb));
    }

    // ================================================================ utilidades

    private static double mean(Map<Integer, Integer> r) {
        return r.values().stream().mapToInt(Integer::intValue).average().orElse(3.0);
    }

    static double jaccard(List<String> a, List<String> b) {
        Set<String> u = new HashSet<>(a);
        u.addAll(b);
        if (u.isEmpty()) return 0;
        return (double) intersection(a, b).size() / u.size();
    }

    private static List<String> intersection(List<String> a, List<String> b) {
        return a.stream().filter(b::contains).toList();
    }

    private static double[] minMax(double[] v) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (double x : v) {
            min = Math.min(min, x);
            max = Math.max(max, x);
        }
        double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++) out[i] = max - min < 1e-9 ? 0.5 : (v[i] - min) / (max - min);
        return out;
    }

    private static double[] minMaxIgnoringNaN(double[] v) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (double x : v) {
            if (Double.isNaN(x)) continue;
            min = Math.min(min, x);
            max = Math.max(max, x);
        }
        double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++) {
            if (Double.isNaN(v[i])) out[i] = Double.NaN;
            else out[i] = max - min < 1e-9 ? 0.5 : (v[i] - min) / (max - min);
        }
        return out;
    }

    // ================================================================ perfil de gustos

    /** Perfil de contenido: pesos por género y director. */
    static final class TasteProfile {
        private final Map<String, Double> genres = new HashMap<>();
        private final Map<String, Double> directors = new HashMap<>();
        private final Map<String, String> directorExample = new HashMap<>();

        static TasteProfile build(User user, Map<Integer, Rating> ratings, Set<Integer> watched, Database db) {
            TasteProfile p = new TasteProfile();
            for (String g : user.favoriteGenres()) p.genres.merge(g, 1.5, Double::sum);
            for (Rating r : ratings.values()) {
                db.movie(r.movieId()).ifPresent(m -> {
                    double w = r.stars() - 3.0;
                    if (w == 0) w = 0.25;
                    for (String g : m.genres()) p.genres.merge(g, w / m.genres().size() * 1.5, Double::sum);
                    p.directors.merge(m.director(), w, Double::sum);
                    if (r.stars() >= 4) p.directorExample.putIfAbsent(m.director(), m.title());
                });
            }
            for (Integer id : watched) {
                if (ratings.containsKey(id)) continue;
                db.movie(id).ifPresent(m -> m.genres().forEach(g -> p.genres.merge(g, 0.5 / m.genres().size(), Double::sum)));
            }
            return p;
        }

        boolean isEmpty() {
            return genres.isEmpty() && directors.isEmpty();
        }

        double score(Movie m) {
            double s = 0;
            for (String g : m.genres()) s += genres.getOrDefault(g, 0.0);
            s /= Math.sqrt(m.genres().size());
            s += 0.6 * directors.getOrDefault(m.director(), 0.0);
            return s;
        }

        String explain(Movie m) {
            double d = directors.getOrDefault(m.director(), 0.0);
            if (d >= 1.0 && directorExample.containsKey(m.director()))
                return "Porque disfrutaste " + directorExample.get(m.director());
            return m.genres().stream()
                    .filter(g -> genres.getOrDefault(g, 0.0) > 0)
                    .max(Comparator.comparingDouble(g -> genres.getOrDefault(g, 0.0)))
                    .map(g -> "Porque te gusta " + g)
                    .orElse("Para descubrir algo distinto");
        }
    }
}
