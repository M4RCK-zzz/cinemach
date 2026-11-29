package com.cinematch.web.controller;

import com.cinematch.AppContext;
import com.cinematch.model.Movie;
import com.cinematch.model.Recommendation;
import com.cinematch.web.Request;
import com.cinematch.web.Response;
import com.cinematch.web.Router;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Pósters, health check para Render y una API JSON de recomendaciones. */
public final class ApiController {

    private final AppContext ctx;

    public ApiController(AppContext ctx) {
        this.ctx = ctx;
    }

    public void register(Router r) {
        r.publicGet("/poster/(\\d+)(?:\\.svg)?", this::poster);
        r.publicGet("/health", this::health);
        r.get("/api/recomendaciones", this::recommendations);
        r.get("/api/peliculas", this::movies);
        r.get("/api/modelo", this::model);
        r.publicGet("/robots\\.txt", req -> Response.text(200, "User-agent: *\nDisallow: /\n"));
        r.publicGet("/favicon\\.ico", req -> Response.redirect("/static/favicon.svg"));
    }

    private Response poster(Request req) {
        Optional<Movie> m = ctx.db().movie(req.pathInt(1));
        if (m.isEmpty()) return Response.text(404, "No encontrado");
        if (!"1".equals(req.query("svg"))) {
            Optional<String> url = ctx.posters().externalUrl(m.get());
            if (url.isPresent()) return Response.found(url.get()).header("Cache-Control", "public, max-age=86400");
        }
        return Response.bytes("image/svg+xml; charset=utf-8", ctx.posters().svg(m.get()).getBytes(StandardCharsets.UTF_8))
                .header("Cache-Control", "public, max-age=3600");
    }

    private Response health(Request req) {
        long up = Duration.between(ctx.startedAt(), Instant.now()).toSeconds();
        return Response.json(200, "{\"status\":\"UP\",\"movies\":" + ctx.db().movieCount() + ",\"users\":" + ctx.db().users().size()
                + ",\"tmdb\":" + ctx.posters().tmdbEnabled() + ",\"uptimeSeconds\":" + up + "}")
                .header("Cache-Control", "no-store");
    }

    private Response recommendations(Request req) {
        int limit = 10;
        try {
            limit = Math.max(1, Math.min(50, Integer.parseInt(Optional.ofNullable(req.query("limit")).orElse("10"))));
        } catch (NumberFormatException ignored) {
            // se usa el valor por defecto
        }
        List<Recommendation> recs = ctx.recommender().recommendFor(req.user(), limit);
        StringBuilder sb = new StringBuilder("{\"user\":").append(json(req.user().username())).append(",\"role\":")
                .append(json(req.user().role().name())).append(",\"items\":[");
        for (int i = 0; i < recs.size(); i++) {
            Recommendation r = recs.get(i);
            if (i > 0) sb.append(',');
            sb.append(movieJson(r.movie(), "\"match\":" + r.matchPercent() + ",\"reason\":" + json(r.reason())));
        }
        return Response.json(200, sb.append("]}").toString());
    }

    /** Métricas reales del modelo J48 (mismos números que muestra el panel), en JSON. */
    private Response model(Request req) {
        var weka = ctx.recommender().weka();
        var cfg = weka.config();
        boolean ready = weka.isReady();
        Optional<com.cinematch.ml.J48Recommender.EvaluationSummary> eval = ctx.recommender().modelEvaluation();
        StringBuilder sb = new StringBuilder("{\"motor\":\"weka.classifiers.trees.J48\",\"algoritmo\":\"J48 (C4.5) - árbol de decisión\"")
                .append(",\"entrenado\":").append(ready)
                .append(",\"clase\":\"recomienda (SI = estrellas >= 4)\"")
                .append(",\"poda\":{\"podado\":").append(cfg.pruned())
                .append(",\"confidenceFactor\":").append(num(cfg.confidenceFactor(), "%.2f"))
                .append(",\"minNumObj\":").append(cfg.minNumObj())
                .append(",\"foldsPodaInterna\":").append(cfg.folds()).append('}');
        if (eval.isPresent()) {
            var e = eval.get();
            sb.append(",\"validacionCruzada\":{\"instancias\":").append(e.trainingInstances())
                    .append(",\"positivasSI\":").append(e.positiveClass())
                    .append(",\"negativasNO\":").append(e.negativeClass())
                    .append(",\"precisionPct\":").append(num(e.accuracyPct(), "%.2f"))
                    .append(",\"kappa\":").append(num(e.kappa(), "%.3f"))
                    .append(",\"mae\":").append(num(e.meanAbsoluteError(), "%.3f"))
                    .append(",\"precisionPonderada\":").append(num(e.weightedPrecision(), "%.2f"))
                    .append(",\"recallPonderado\":").append(num(e.weightedRecall(), "%.2f"))
                    .append('}');
        } else {
            sb.append(",\"validacionCruzada\":null");
        }
        return Response.json(200, sb.append('}').toString()).header("Cache-Control", "no-store");
    }

    /** Número JSON válido: null si el valor no es finito (evita emitir NaN/Infinity). */
    private static String num(double v, String fmt) {
        return Double.isNaN(v) || Double.isInfinite(v) ? "null" : String.format(Locale.ROOT, fmt, v);
    }

    private Response movies(Request req) {
        List<Movie> list = ctx.catalog().search(req.user(), req.query("q"), req.query("genero"), req.query("orden"));
        StringBuilder sb = new StringBuilder("{\"total\":").append(list.size()).append(",\"items\":[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(movieJson(list.get(i), null));
        }
        return Response.json(200, sb.append("]}").toString());
    }

    private static String movieJson(Movie m, String extra) {
        StringBuilder sb = new StringBuilder("{\"id\":").append(m.id()).append(",\"title\":").append(json(m.title()))
                .append(",\"originalTitle\":").append(json(m.originalTitle())).append(",\"year\":").append(m.year())
                .append(",\"genres\":[");
        for (int i = 0; i < m.genres().size(); i++) sb.append(i > 0 ? "," : "").append(json(m.genres().get(i)));
        sb.append("],\"director\":").append(json(m.director())).append(",\"ageRating\":").append(json(m.ageRating().label()))
                .append(",\"minutes\":").append(m.minutes()).append(",\"poster\":\"/poster/").append(m.id()).append('"');
        if (extra != null) sb.append(',').append(extra);
        return sb.append('}').toString();
    }

    static String json(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
