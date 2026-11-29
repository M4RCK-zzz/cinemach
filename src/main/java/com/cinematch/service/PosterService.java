package com.cinematch.service;

import com.cinematch.config.AppConfig;
import com.cinematch.data.Database;
import com.cinematch.model.Movie;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pósters de películas, en este orden de prioridad:
 * <ol>
 *   <li>URL personalizada cargada por el administrador.</li>
 *   <li>Póster oficial desde TMDB (si se configura {@code TMDB_API_KEY} o {@code TMDB_READ_TOKEN}).</li>
 *   <li>Póster generado en Java como SVG (siempre disponible, sin internet).</li>
 * </ol>
 */
public final class PosterService {

    private static final Logger LOG = Logger.getLogger(PosterService.class.getName());
    private static final String NONE = "-";
    private static final String IMAGE_BASE = "https://image.tmdb.org/t/p/w500";
    private static final Pattern POSTER_PATH = Pattern.compile("\"poster_path\"\\s*:\\s*\"(/[^\"]+)\"");

    private final AppConfig config;
    private final Database db;
    private final Path cacheFile;
    private final Map<Integer, String> cache = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public PosterService(AppConfig config, Database db) {
        this.config = config;
        this.db = db;
        this.cacheFile = config.dataDir().resolve("poster-cache.tsv");
        loadCache();
    }

    public boolean tmdbEnabled() {
        return config.tmdbEnabled();
    }

    /** URL externa del póster, si existe. Vacío → usar el SVG generado. */
    public Optional<String> externalUrl(Movie m) {
        if (!m.posterUrl().isBlank()) return Optional.of(m.posterUrl());
        if (!config.tmdbEnabled()) return Optional.empty();
        String cached = cache.get(m.id());
        if (cached == null) cached = lookup(m);
        return NONE.equals(cached) ? Optional.empty() : Optional.of(cached);
    }

    /** Precarga en segundo plano todos los pósters de TMDB (respetando el límite de peticiones). */
    public void prefetchAsync() {
        if (!config.tmdbEnabled() || !config.prefetchPosters()) return;
        Thread t = new Thread(() -> {
            int found = 0;
            for (Movie m : db.movies()) {
                if (!m.posterUrl().isBlank() || cache.containsKey(m.id())) continue;
                if (!NONE.equals(lookup(m))) found++;
                try {
                    Thread.sleep(120);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            int f = found;
            LOG.info(() -> "Precarga de pósters TMDB terminada: " + f + " nuevos");
        }, "poster-prefetch");
        t.setDaemon(true);
        t.start();
    }

    public void forget(int movieId) {
        cache.remove(movieId);
    }

    private record Lookup(String url, boolean reachedServer) {}

    private String lookup(Movie m) {
        Lookup first = query(m, true);
        Lookup result = first.url() != null || !first.reachedServer() ? first : query(m, false);
        String value = result.url() == null ? NONE : result.url();
        // Los errores de red no se cachean como "sin póster", para reintentar más tarde.
        if (result.url() != null || result.reachedServer()) {
            cache.put(m.id(), value);
            appendCache(m.id(), value);
        }
        return value;
    }

    private Lookup query(Movie m, boolean withYear) {
        try {
            StringBuilder u = new StringBuilder("https://api.themoviedb.org/3/search/movie?include_adult=false&language=es-MX&query=")
                    .append(URLEncoder.encode(m.originalTitle(), StandardCharsets.UTF_8));
            if (withYear) u.append("&year=").append(m.year());
            if (!config.tmdbApiKey().isBlank()) u.append("&api_key=").append(URLEncoder.encode(config.tmdbApiKey(), StandardCharsets.UTF_8));
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(u.toString()))
                    .timeout(Duration.ofSeconds(6)).header("Accept", "application/json");
            if (!config.tmdbReadToken().isBlank()) req.header("Authorization", "Bearer " + config.tmdbReadToken());
            HttpResponse<String> res = http.send(req.GET().build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                LOG.warning("TMDB respondió " + res.statusCode() + " para '" + m.originalTitle() + "'");
                return new Lookup(null, false);
            }
            Matcher mt = POSTER_PATH.matcher(res.body());
            return new Lookup(mt.find() ? IMAGE_BASE + mt.group(1) : null, true);
        } catch (IOException e) {
            LOG.fine("Sin conexión a TMDB: " + e.getMessage());
            return new Lookup(null, false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Lookup(null, false);
        }
    }

    private void loadCache() {
        try {
            if (!Files.exists(cacheFile)) return;
            for (String line : Files.readAllLines(cacheFile, StandardCharsets.UTF_8)) {
                String[] p = line.split("\t");
                if (p.length == 2) cache.put(Integer.parseInt(p[0]), p[1]);
            }
        } catch (IOException | NumberFormatException e) {
            LOG.warning("No se pudo leer la caché de pósters: " + e.getMessage());
        }
    }

    private synchronized void appendCache(int id, String value) {
        try {
            Files.createDirectories(cacheFile.getParent());
            Files.writeString(cacheFile, id + "\t" + value + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.warning("No se pudo guardar la caché de pósters: " + e.getMessage());
        }
    }

    // ================================================================ póster SVG generado

    private static final Map<String, String[]> PALETTE = Map.ofEntries(
            Map.entry("Acción", new String[]{"#e50914", "#1a0505"}),
            Map.entry("Aventura", new String[]{"#f59e0b", "#2a1402"}),
            Map.entry("Animación", new String[]{"#22d3ee", "#1e1b4b"}),
            Map.entry("Comedia", new String[]{"#facc15", "#6b210c"}),
            Map.entry("Crimen", new String[]{"#94a3b8", "#0b1120"}),
            Map.entry("Drama", new String[]{"#a855f7", "#160a26"}),
            Map.entry("Fantasía", new String[]{"#8b5cf6", "#082f49"}),
            Map.entry("Ciencia ficción", new String[]{"#06b6d4", "#020617"}),
            Map.entry("Terror", new String[]{"#b91c1c", "#000000"}),
            Map.entry("Suspenso", new String[]{"#0ea5e9", "#0b0f19"}),
            Map.entry("Romance", new String[]{"#f43f5e", "#3b0413"}),
            Map.entry("Musical", new String[]{"#ec4899", "#25235e"}),
            Map.entry("Guerra", new String[]{"#a8a29e", "#1c1917"}),
            Map.entry("Familia", new String[]{"#34d399", "#053b2e"}),
            Map.entry("Misterio", new String[]{"#6366f1", "#080c1f"}),
            Map.entry("Historia", new String[]{"#d97706", "#211c19"}),
            Map.entry("Western", new String[]{"#ea580c", "#321005"}));

    public String svg(Movie m) {
        String[] c = PALETTE.getOrDefault(m.genres().isEmpty() ? "" : m.genres().get(0), new String[]{"#e50914", "#111111"});
        int seed = Math.abs(m.title().hashCode());
        int cx = 40 + seed % 220, cy = 60 + (seed / 7) % 200;
        List<String> lines = wrap(m.title().toUpperCase(), 13, 5);
        int fontSize = lines.size() <= 2 ? 34 : lines.size() == 3 ? 29 : 24;
        int lineH = (int) (fontSize * 1.12);
        int startY = 300 - (lines.size() - 1) * lineH;

        StringBuilder sb = new StringBuilder(2048);
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 300 450\" width=\"300\" height=\"450\" role=\"img\" aria-label=\"")
                .append(xml(m.title())).append("\">")
                .append("<defs><linearGradient id=\"g\" x1=\"0\" y1=\"0\" x2=\"0.4\" y2=\"1\">")
                .append("<stop offset=\"0\" stop-color=\"").append(c[0]).append("\" stop-opacity=\"0.85\"/>")
                .append("<stop offset=\"0.55\" stop-color=\"").append(c[1]).append("\"/>")
                .append("<stop offset=\"1\" stop-color=\"#000\"/></linearGradient>")
                .append("<radialGradient id=\"r\" cx=\"").append(cx / 3).append("%\" cy=\"").append(cy / 4.5).append("%\" r=\"60%\">")
                .append("<stop offset=\"0\" stop-color=\"#fff\" stop-opacity=\"0.28\"/><stop offset=\"1\" stop-color=\"#fff\" stop-opacity=\"0\"/></radialGradient></defs>")
                .append("<rect width=\"300\" height=\"450\" fill=\"url(#g)\"/>")
                .append("<rect width=\"300\" height=\"450\" fill=\"url(#r)\"/>");
        // patrón geométrico sutil determinista
        for (int i = 0; i < 6; i++) {
            int r = 30 + ((seed >> i) % 90);
            int x = (seed / (i + 3)) % 300, y = (seed / (i + 11)) % 260;
            sb.append("<circle cx=\"").append(x).append("\" cy=\"").append(y).append("\" r=\"").append(r)
                    .append("\" fill=\"none\" stroke=\"#fff\" stroke-opacity=\"0.07\" stroke-width=\"").append(1 + i % 3).append("\"/>");
        }
        sb.append("<text x=\"150\" y=\"205\" text-anchor=\"middle\" font-family=\"Arial Black,Arial,Helvetica,sans-serif\" font-size=\"120\" font-weight=\"900\" fill=\"#fff\" fill-opacity=\"0.06\">")
                .append(m.year()).append("</text>")
                .append("<text x=\"20\" y=\"34\" font-family=\"Arial,Helvetica,sans-serif\" font-size=\"13\" font-weight=\"700\" letter-spacing=\"3\" fill=\"#e50914\">CINEMATCH</text>")
                .append("<rect x=\"").append(300 - 20 - 10 * m.ageRating().label().length()).append("\" y=\"20\" width=\"")
                .append(10 * m.ageRating().label().length()).append("\" height=\"20\" rx=\"3\" fill=\"none\" stroke=\"#fff\" stroke-opacity=\"0.6\"/>")
                .append("<text x=\"").append(300 - 20 - 5 * m.ageRating().label().length()).append("\" y=\"34\" text-anchor=\"middle\" font-family=\"Arial,Helvetica,sans-serif\" font-size=\"11\" fill=\"#fff\">")
                .append(xml(m.ageRating().label())).append("</text>");
        for (int i = 0; i < lines.size(); i++) {
            sb.append("<text x=\"20\" y=\"").append(startY + i * lineH)
                    .append("\" font-family=\"Arial Black,Arial,Helvetica,sans-serif\" font-weight=\"900\" font-size=\"").append(fontSize)
                    .append("\" fill=\"#fff\">").append(xml(lines.get(i))).append("</text>");
        }
        sb.append("<rect x=\"20\" y=\"").append(startY + (lines.size() - 1) * lineH + 16).append("\" width=\"46\" height=\"4\" fill=\"").append(c[0]).append("\"/>")
                .append("<text x=\"20\" y=\"392\" font-family=\"Arial,Helvetica,sans-serif\" font-size=\"13\" fill=\"#fff\" fill-opacity=\"0.85\">")
                .append(xml(truncate(m.director(), 36))).append("</text>")
                .append("<text x=\"20\" y=\"414\" font-family=\"Arial,Helvetica,sans-serif\" font-size=\"11\" letter-spacing=\"1\" fill=\"#fff\" fill-opacity=\"0.6\">")
                .append(xml(truncate(String.join(" · ", m.genres()).toUpperCase(), 34))).append("</text>")
                .append("</svg>");
        return sb.toString();
    }

    static List<String> wrap(String text, int width, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (cur.length() > 0 && cur.length() + 1 + w.length() > width) {
                lines.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        if (cur.length() > 0) lines.add(cur.toString());
        if (lines.size() > maxLines) {
            List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
            cut.set(maxLines - 1, truncate(cut.get(maxLines - 1) + "…", width + 1));
            return cut;
        }
        return lines;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
