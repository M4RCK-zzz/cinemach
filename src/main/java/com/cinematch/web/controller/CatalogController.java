package com.cinematch.web.controller;

import com.cinematch.AppContext;
import com.cinematch.model.Movie;
import com.cinematch.model.Rating;
import com.cinematch.model.Recommendation;
import com.cinematch.model.Role;
import com.cinematch.model.User;
import com.cinematch.service.CatalogService;
import com.cinematch.service.UserService;
import com.cinematch.web.Html;
import com.cinematch.web.Request;
import com.cinematch.web.Response;
import com.cinematch.web.Router;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.cinematch.web.Html.esc;

/** Experiencia del espectador: inicio con recomendaciones, catálogo, detalle, lista, reproducción y perfil. */
public final class CatalogController {

    private static final List<String> DEFAULT_GENRE_ROWS =
            List.of("Acción", "Ciencia ficción", "Drama", "Comedia", "Animación", "Terror", "Romance", "Suspenso");

    private final AppContext ctx;

    public CatalogController(AppContext ctx) {
        this.ctx = ctx;
    }

    public void register(Router r) {
        r.get("/", this::home);
        r.get("/bienvenida", this::onboarding);
        r.post("/bienvenida", this::saveOnboarding);
        r.get("/explorar", this::browse);
        r.get("/pelicula/(\\d+)", this::detail);
        r.post("/pelicula/(\\d+)/calificar", this::rate);
        r.post("/pelicula/(\\d+)/lista", this::toggleList);
        r.post("/pelicula/(\\d+)/ver", this::play);
        r.get("/ver/(\\d+)", this::player);
        r.get("/mi-lista", this::myList);
        r.get("/historial", this::history);
        r.get("/perfil", this::profile);
        r.post("/perfil", this::saveProfile);
        r.post("/perfil/password", this::changePassword);
    }

    // ================================================================ inicio

    private Response home(Request req) {
        User u = req.user();
        List<Recommendation> recs = ctx.recommender().recommendFor(u, 25);
        StringBuilder sb = new StringBuilder();

        Movie heroMovie = recs.isEmpty() ? ctx.recommender().trending(u, 1).stream().findFirst().orElse(null) : recs.get(0).movie();
        if (heroMovie != null) sb.append(hero(req, heroMovie, recs.isEmpty() ? "Tendencia en CineMatch" : recs.get(0).reason(),
                recs.isEmpty() ? null : recs.get(0).matchPercent()));

        if (u.role() == Role.ESTANDAR)
            sb.append("<div class=\"notice\">Tu plan <strong>Estándar</strong> no incluye estrenos (").append(Movie.PREMIERE_FROM_YEAR)
                    .append(" en adelante) y permite hasta ").append(Role.STANDARD_LIST_LIMIT).append(" títulos en Mi lista. Pide a un administrador pasar a <strong>Premium</strong>.</div>");
        if (u.role() == Role.INFANTIL)
            sb.append("<div class=\"notice kids\">Perfil <strong>Infantil</strong>: solo ves películas ATP y +7.</div>");

        if (recs.size() > 1) sb.append(Html.rowOfRecs("Recomendadas para ti", "Árbol de decisión J48 (Weka) sobre tus calificaciones y la comunidad", recs.subList(1, recs.size())));

        ctx.recommender().anchorFor(u).ifPresent(anchor -> sb.append(Html.rowOfRecs(
                "Porque te gustó «" + anchor.title() + "»", null, ctx.recommender().becauseYouWatched(u, anchor, 18))));

        sb.append(Html.rowOfMovies("Top 10 en CineMatch", "Lo más visto y valorado", ctx.recommender().trending(u, 10), true));

        List<Movie> mine = myListMovies(u);
        if (!mine.isEmpty()) sb.append(Html.rowOfMovies("Mi lista", null, mine, false));

        List<Movie> premieres = ctx.catalog().visibleTo(u).stream().filter(Movie::isPremiere)
                .sorted(Comparator.comparingInt(Movie::year).reversed()).toList();
        if (!premieres.isEmpty()) sb.append(Html.rowOfMovies("Estrenos", u.role().canPlayPremium() ? null : "Disponibles en Premium", premieres, false));

        sb.append(Html.rowOfMovies("Aclamadas", "Mejor promedio de la comunidad", ctx.recommender().topRated(u, 20), false));

        Set<String> genres = new LinkedHashSet<>(u.favoriteGenres());
        genres.addAll(DEFAULT_GENRE_ROWS);
        if (u.role() == Role.INFANTIL) genres = new LinkedHashSet<>(List.of("Animación", "Familia", "Fantasía", "Aventura", "Comedia", "Musical"));
        Map<Integer, CatalogService.MovieStats> stats = ctx.catalog().stats();
        int shown = 0;
        for (String g : genres) {
            List<Movie> list = ctx.catalog().visibleTo(u).stream().filter(m -> m.hasGenre(g))
                    .sorted(Comparator.comparingDouble((Movie m) -> stats.get(m.id()).bayesian()).reversed()).limit(20).toList();
            if (list.size() < 4) continue;
            sb.append(Html.rowOfMovies(g, u.favoriteGenres().contains(g) ? "Uno de tus géneros favoritos" : null, list, false));
            if (++shown >= 7) break;
        }
        return Response.html(Html.page(req, "Inicio", "inicio", sb.toString()));
    }

    private String hero(Request req, Movie m, String reason, Integer match) {
        StringBuilder sb = new StringBuilder("<section class=\"hero\"><img class=\"hero-bg\" src=\"/poster/").append(m.id()).append("\" alt=\"\">")
                .append("<div class=\"hero-body\">");
        if (match != null) sb.append("<span class=\"match big\">").append(match).append("% para ti</span>");
        sb.append("<h1>").append(esc(m.title())).append("</h1><p class=\"meta\">").append(m.year()).append(" · <span class=\"age\">")
                .append(esc(m.ageRating().label())).append("</span> · ").append(esc(m.durationLabel())).append(" · ")
                .append(esc(String.join(", ", m.genres()))).append("</p><p class=\"hero-desc\">").append(esc(m.description()))
                .append("</p><p class=\"reason\">").append(esc(reason)).append("</p><div class=\"actions\">");
        if (ctx.catalog().canPlay(req.user(), m)) {
            sb.append("<form method=\"post\" action=\"/pelicula/").append(m.id()).append("/ver\">").append(Html.csrf(req))
                    .append("<button class=\"btn btn-play\" type=\"submit\">▶ Reproducir</button></form>");
        }
        sb.append("<a class=\"btn btn-ghost\" href=\"/pelicula/").append(m.id()).append("\">ⓘ Más información</a></div></div>")
                .append("<img class=\"hero-poster\" src=\"/poster/").append(m.id()).append("\" alt=\"Póster de ").append(esc(m.title())).append("\"></section>");
        return sb.toString();
    }

    // ================================================================ bienvenida (onboarding)

    private Response onboarding(Request req) {
        User u = req.user();
        Set<String> all = ctx.db().allGenres();
        if (u.role() == Role.INFANTIL) all.retainAll(Set.of("Animación", "Familia", "Fantasía", "Aventura", "Comedia", "Musical", "Ciencia ficción"));
        String body = "<section class=\"panel narrow\"><h1>¿Qué te gusta ver?</h1>"
                + "<p class=\"muted\">Elige al menos 3 géneros. Con eso armamos tus primeras recomendaciones; después aprenderemos de lo que veas y califiques.</p>"
                + "<form method=\"post\" action=\"/bienvenida\" class=\"form\">" + Html.csrf(req)
                + Html.genreChecks(all, u.favoriteGenres())
                + "<button class=\"btn btn-primary\" type=\"submit\">Continuar</button></form></section>";
        return Response.html(Html.page(req, "Bienvenida", "", body));
    }

    private Response saveOnboarding(Request req) {
        User u = req.user();
        Set<String> valid = ctx.db().allGenres();
        Set<String> chosen = new LinkedHashSet<>();
        for (String g : req.formAll("generos")) if (valid.contains(g)) chosen.add(g);
        if (chosen.size() < 3) {
            req.session().flash("Elige al menos 3 géneros.", "error");
            return Response.redirect("/bienvenida");
        }
        u.setFavoriteGenres(chosen);
        ctx.db().saveUser(u);
        ctx.db().log(u.username(), "GUSTOS", String.join(", ", chosen));
        req.session().flash("¡Listo! Estas son tus primeras recomendaciones.");
        return Response.redirect("/");
    }

    // ================================================================ explorar

    private Response browse(Request req) {
        User u = req.user();
        String q = Optional.ofNullable(req.query("q")).orElse("").trim();
        String genre = Optional.ofNullable(req.query("genero")).orElse("");
        String sort = Optional.ofNullable(req.query("orden")).orElse("popular");
        List<Movie> result = ctx.catalog().search(u, q, genre, sort);
        if (!q.isEmpty()) ctx.db().log(u.username(), "BUSQUEDA", q);

        StringBuilder sb = new StringBuilder("<section class=\"panel\"><div class=\"panel-head\"><h1>Explorar catálogo</h1><span class=\"muted\">")
                .append(result.size()).append(result.size() == 1 ? " título" : " títulos").append("</span></div>")
                .append("<form class=\"filters\" method=\"get\" action=\"/explorar\">")
                .append("<input type=\"search\" name=\"q\" placeholder=\"Buscar por título, director o año\" value=\"").append(esc(q)).append("\">")
                .append("<select name=\"genero\" aria-label=\"Género\"><option value=\"\">Todos los géneros</option>");
        for (String g : ctx.db().allGenres())
            sb.append("<option").append(g.equals(genre) ? " selected" : "").append(">").append(esc(g)).append("</option>");
        sb.append("</select><select name=\"orden\" aria-label=\"Orden\">");
        String[][] sorts = {{"popular", "Mejor valoradas"}, {"anio", "Más recientes"}, {"titulo", "Título A–Z"}, {"duracion", "Más cortas"}};
        for (String[] s : sorts)
            sb.append("<option value=\"").append(s[0]).append("\"").append(s[0].equals(sort) ? " selected" : "").append(">").append(s[1]).append("</option>");
        sb.append("</select><button class=\"btn btn-primary\" type=\"submit\">Filtrar</button></form><div class=\"chips links\">");
        for (String g : ctx.db().allGenres())
            sb.append("<a class=\"chip").append(g.equals(genre) ? " on" : "").append("\" href=\"/explorar?genero=").append(java.net.URLEncoder.encode(g, java.nio.charset.StandardCharsets.UTF_8))
                    .append("\">").append(esc(g)).append("</a>");
        sb.append("</div>");
        sb.append(result.isEmpty() ? "<p class=\"empty\">No hay resultados. Prueba con otro término o género.</p>" : Html.grid(result));
        sb.append("</section>");
        return Response.html(Html.page(req, "Explorar", "explorar", sb.toString()));
    }

    // ================================================================ detalle

    private Response detail(Request req) {
        User u = req.user();
        Optional<Movie> om = ctx.db().movie(req.pathInt(1));
        if (om.isEmpty()) return notFound(req);
        Movie m = om.get();
        if (!ctx.catalog().canView(u, m))
            return Response.html(403, Html.errorPage(req, 403, "No disponible para tu perfil", "Este título tiene clasificación " + m.ageRating().label() + "."));

        CatalogService.MovieStats st = ctx.catalog().stats().getOrDefault(m.id(), CatalogService.MovieStats.EMPTY);
        int mine = ctx.db().ratingOf(u.id(), m.id()).orElse(0);
        boolean inList = ctx.db().inMyList(u.id(), m.id());
        boolean watched = ctx.db().watchedOf(u.id()).containsKey(m.id());

        StringBuilder sb = new StringBuilder("<section class=\"detail\"><img class=\"detail-bg\" src=\"/poster/").append(m.id()).append("\" alt=\"\">")
                .append("<div class=\"detail-inner\"><img class=\"detail-poster\" src=\"/poster/").append(m.id()).append("\" alt=\"Póster de ").append(esc(m.title())).append("\">")
                .append("<div class=\"detail-body\">");
        if (m.isPremiere()) sb.append("<span class=\"badge premiere\">ESTRENO</span> ");
        if (watched) sb.append("<span class=\"badge seen\">✓ Vista</span>");
        sb.append("<h1>").append(esc(m.title())).append("</h1>");
        if (!m.originalTitle().equals(m.title())) sb.append("<p class=\"original\">").append(esc(m.originalTitle())).append("</p>");
        sb.append("<p class=\"meta\">").append(m.year()).append(" · <span class=\"age\">").append(esc(m.ageRating().label())).append("</span> · ")
                .append(esc(m.durationLabel())).append("</p><p class=\"genres\">");
        for (String g : m.genres())
            sb.append("<a class=\"chip\" href=\"/explorar?genero=").append(java.net.URLEncoder.encode(g, java.nio.charset.StandardCharsets.UTF_8)).append("\">").append(esc(g)).append("</a>");
        sb.append("</p><p class=\"desc\">").append(esc(m.description())).append("</p>")
                .append("<p><span class=\"muted\">Dirección:</span> <a href=\"/explorar?q=").append(java.net.URLEncoder.encode(m.director(), java.nio.charset.StandardCharsets.UTF_8))
                .append("\">").append(esc(m.director())).append("</a></p>")
                .append("<p class=\"community\">").append(Html.stars(st.average())).append(" <strong>").append(String.format("%.1f", st.average()))
                .append("</strong> <span class=\"muted\">· ").append(st.count()).append(st.count() == 1 ? " calificación · " : " calificaciones · ").append(st.views()).append(st.views() == 1 ? " vista" : " vistas").append("</span></p>");

        sb.append("<div class=\"actions\">");
        if (ctx.catalog().canPlay(u, m)) {
            sb.append("<form method=\"post\" action=\"/pelicula/").append(m.id()).append("/ver\">").append(Html.csrf(req))
                    .append("<button class=\"btn btn-play\" type=\"submit\">▶ ").append(watched ? "Volver a ver" : "Reproducir").append("</button></form>");
        } else {
            sb.append("<span class=\"btn btn-disabled\" aria-disabled=\"true\">🔒 Disponible en Premium</span>");
        }
        sb.append("<form method=\"post\" action=\"/pelicula/").append(m.id()).append("/lista\">").append(Html.csrf(req))
                .append("<button class=\"btn btn-ghost\" type=\"submit\">").append(inList ? "✓ En mi lista" : "＋ Mi lista").append("</button></form></div>");

        sb.append("<form class=\"rate\" method=\"post\" action=\"/pelicula/").append(m.id()).append("/calificar\">").append(Html.csrf(req))
                .append("<span class=\"muted\">").append(mine == 0 ? "¿Qué te pareció?" : "Tu calificación:").append("</span><div class=\"rate-stars\">");
        for (int i = 5; i >= 1; i--) // orden inverso + CSS row-reverse = efecto hover de estrellas sin JavaScript
            sb.append("<button type=\"submit\" name=\"estrellas\" value=\"").append(i).append("\" class=\"star").append(i <= mine ? " on" : "")
                    .append("\" aria-label=\"").append(i).append(i == 1 ? " estrella" : " estrellas").append("\">★</button>");
        sb.append("</div>");
        if (mine > 0) sb.append("<button type=\"submit\" name=\"estrellas\" value=\"0\" class=\"linklike small\">Quitar</button>");
        sb.append("</form></div></div></section>");

        sb.append(j48Insight(u, m, watched));

        sb.append(Html.rowOfRecs("Más títulos similares", "Por géneros, dirección y gustos de la comunidad", ctx.recommender().similarTo(m, u, 18)));
        return Response.html(Html.page(req, m.title(), "", sb.toString()));
    }

    /**
     * Panel didáctico en la ficha: predicción J48 personalizada (probabilidad, veredicto y las
     * señales exactas que leyó el árbol). Solo se muestra si el modelo está entrenado; nunca
     * revela contenido fuera de los permisos del usuario (la ficha ya exige canView).
     */
    private String j48Insight(User u, Movie m, boolean watched) {
        StringBuilder sb = new StringBuilder();
        sb.append("<section class=\"panel j48-panel\"><div class=\"panel-head\"><h2>¿Qué opina J48 sobre «")
                .append(esc(m.title())).append("» para ti?</h2><span class=\"badge badge-j48\">Weka · árbol de decisión</span></div>");
        var insightOpt = ctx.recommender().weka().insightFor(u, m);
        if (insightOpt.isEmpty()) {
            sb.append("<p class=\"muted\">J48 aún no está disponible: hacen falta más calificaciones para entrenar el árbol. ")
                    .append("CineMatch recomienda con el híbrido clásico (contenido + colaborativo + popularidad).</p></section>");
            return sb.toString();
        }
        var in = insightOpt.get();
        int pct = (int) Math.round(in.probability() * 100.0);
        String cls = pct >= 60 ? "ok" : pct >= 40 ? "mid" : "low";
        String verdict = in.recommend() ? "Te la recomienda" : "No es de tus favoritas, según el árbol";
        sb.append("<div class=\"j48-verdict\"><div class=\"j48-score\"><strong>").append(pct).append("%</strong>")
                .append("<span>probabilidad «recomienda»</span></div>")
                .append("<div class=\"j48-main\">")
                .append("<p class=\"j48-line\"><strong>").append(esc(verdict)).append(".</strong> ").append(esc(in.explanation())).append("</p>")
                .append("<progress class=\"prob ").append(cls).append("\" max=\"100\" value=\"").append(pct)
                .append("\" aria-label=\"Probabilidad J48: ").append(pct).append("%\"></progress>");
        if (watched) sb.append("<p class=\"muted small\">Ya la viste: no volverá a sugerírtela ninguna fila (lo visto se excluye siempre).</p>");
        sb.append("<p class=\"muted small\">Así leyó el árbol tus datos · <a href=\"/modelo\">¿Cómo funciona el algoritmo J48? →</a></p>")
                .append("</div></div>")
                .append("<div class=\"feature-list\">");
        for (var f : in.features())
            sb.append("<div class=\"feature\"><span class=\"k\">").append(esc(f.attribute())).append("</span><span class=\"v\">").append(esc(f.value())).append("</span></div>");
        sb.append("</div></section>");
        return sb.toString();
    }

    private Response rate(Request req) {
        User u = req.user();
        Optional<Movie> om = ctx.db().movie(req.pathInt(1));
        if (om.isEmpty() || !ctx.catalog().canView(u, om.get())) return notFound(req);
        int stars = req.formInt("estrellas", -1);
        Movie m = om.get();
        if (stars == 0) {
            ctx.db().removeRating(u.id(), m.id());
            req.session().flash("Quitaste tu calificación de «" + m.title() + "».");
        } else if (stars >= 1 && stars <= 5) {
            ctx.db().rate(u.id(), m.id(), stars);
            ctx.db().log(u.username(), "CALIFICACION", m.title() + " → " + stars + "★");
            req.session().flash("Calificaste «" + m.title() + "» con " + stars + (stars == 1 ? " estrella" : " estrellas") + ". Tus recomendaciones se actualizaron.");
        } else {
            req.session().flash("Calificación inválida.", "error");
        }
        return Response.redirect("/pelicula/" + m.id());
    }

    private Response toggleList(Request req) {
        User u = req.user();
        Optional<Movie> om = ctx.db().movie(req.pathInt(1));
        if (om.isEmpty() || !ctx.catalog().canView(u, om.get())) return notFound(req);
        Movie m = om.get();
        if (ctx.db().inMyList(u.id(), m.id())) {
            ctx.db().removeFromList(u.id(), m.id());
            req.session().flash("Quitaste «" + m.title() + "» de tu lista.");
        } else if (ctx.db().myListOf(u.id()).size() >= u.role().listLimit()) {
            req.session().flash("Tu plan " + u.role().label() + " permite hasta " + u.role().listLimit() + " títulos en Mi lista.", "error");
        } else {
            ctx.db().addToList(u.id(), m.id());
            ctx.db().log(u.username(), "MI_LISTA", m.title());
            req.session().flash("Agregaste «" + m.title() + "» a tu lista.");
        }
        return Response.redirect("/pelicula/" + m.id());
    }

    private Response play(Request req) {
        User u = req.user();
        Optional<Movie> om = ctx.db().movie(req.pathInt(1));
        if (om.isEmpty() || !ctx.catalog().canView(u, om.get())) return notFound(req);
        Movie m = om.get();
        if (!ctx.catalog().canPlay(u, m)) {
            req.session().flash("Los estrenos están disponibles solo en el plan Premium.", "error");
            return Response.redirect("/pelicula/" + m.id());
        }
        ctx.db().markWatched(u.id(), m.id());
        ctx.db().log(u.username(), "REPRODUCCION", m.title());
        return Response.redirect("/ver/" + m.id());
    }

    private Response player(Request req) {
        User u = req.user();
        Optional<Movie> om = ctx.db().movie(req.pathInt(1));
        if (om.isEmpty() || !ctx.catalog().canPlay(u, om.get())) return notFound(req);
        Movie m = om.get();
        String body = "<section class=\"player\"><img class=\"player-bg\" src=\"/poster/" + m.id() + "\" alt=\"\">"
                + "<div class=\"player-ui\"><a class=\"back\" href=\"/pelicula/" + m.id() + "\">← Volver</a>"
                + "<div class=\"player-center\"><div class=\"spinner\" aria-hidden=\"true\"></div><h1>" + esc(m.title()) + "</h1>"
                + "<p class=\"muted\">Reproducción simulada · " + esc(m.durationLabel()) + "</p></div>"
                + "<div class=\"player-bar\"><progress class=\"progress-anim\" max=\"100\" value=\"35\"></progress>"
                + "<div class=\"player-controls\"><span>▶ ❚❚ ⟲10 ⟳10 🔊</span><span>" + esc(m.title()) + "</span><span>HD · ES</span></div></div></div></section>"
                + "<section class=\"panel narrow center\"><p>¿Te gustó? Califícala para mejorar tus recomendaciones.</p>"
                + "<a class=\"btn btn-primary\" href=\"/pelicula/" + m.id() + "\">Calificar «" + esc(m.title()) + "»</a></section>";
        return Response.html(Html.page(req, "Viendo " + m.title(), "", body));
    }

    // ================================================================ lista e historial

    private List<Movie> myListMovies(User u) {
        List<Movie> list = new ArrayList<>();
        for (Integer id : ctx.db().myListOf(u.id()))
            ctx.db().movie(id).filter(m -> ctx.catalog().canView(u, m)).ifPresent(list::add);
        return list;
    }

    private Response myList(Request req) {
        User u = req.user();
        List<Movie> list = myListMovies(u);
        String limit = u.role().listLimit() == Integer.MAX_VALUE ? "Sin límite" : list.size() + " de " + u.role().listLimit();
        String body = "<section class=\"panel\"><div class=\"panel-head\"><h1>Mi lista</h1><span class=\"muted\">" + esc(limit) + "</span></div>"
                + (list.isEmpty() ? "<p class=\"empty\">Tu lista está vacía. Usa «＋ Mi lista» en cualquier película.</p>" : Html.grid(list)) + "</section>";
        return Response.html(Html.page(req, "Mi lista", "lista", body));
    }

    private Response history(Request req) {
        User u = req.user();
        Map<Integer, Instant> watched = ctx.db().watchedOf(u.id());
        Map<Integer, Rating> ratings = ctx.db().ratingsOf(u.id());
        Set<Integer> ids = new LinkedHashSet<>(watched.keySet());
        ids.addAll(ratings.keySet());
        List<Integer> sorted = new ArrayList<>(ids);
        sorted.sort(Comparator.comparing((Integer id) -> {
            Instant a = watched.get(id), b = ratings.containsKey(id) ? ratings.get(id).at() : null;
            return a == null ? b : b == null ? a : (a.isAfter(b) ? a : b);
        }, Comparator.nullsLast(Comparator.reverseOrder())));
        StringBuilder sb = new StringBuilder("<section class=\"panel\"><div class=\"panel-head\"><h1>Historial</h1><span class=\"muted\">")
                .append(watched.size()).append(" vistas · ").append(ratings.size()).append(" calificaciones</span></div>");
        if (sorted.isEmpty()) {
            sb.append("<p class=\"empty\">Aún no has visto ni calificado películas.</p>");
        } else {
            sb.append("<div class=\"table-wrap\"><table class=\"table\"><thead><tr><th>Película</th><th>Vista</th><th>Tu calificación</th></tr></thead><tbody>");
            for (Integer id : sorted) {
                ctx.db().movie(id).ifPresent(m -> sb.append("<tr><td><a href=\"/pelicula/").append(m.id()).append("\">").append(esc(m.title()))
                        .append("</a> <span class=\"muted\">(").append(m.year()).append(")</span></td><td>").append(Html.date(watched.get(id)))
                        .append("</td><td>").append(ratings.containsKey(id) ? Html.stars(ratings.get(id).stars()) : "<span class=\"muted\">—</span>").append("</td></tr>"));
            }
            sb.append("</tbody></table></div>");
        }
        sb.append("</section>");
        return Response.html(Html.page(req, "Historial", "", sb.toString()));
    }

    // ================================================================ perfil

    private Response profile(Request req) {
        User u = req.user();
        StringBuilder sb = new StringBuilder("<section class=\"panel narrow\"><div class=\"profile-head\"><span class=\"avatar xl role-")
                .append(u.role().name().toLowerCase()).append("\">").append(esc(u.initials())).append("</span><div><h1>").append(esc(u.displayName()))
                .append("</h1><p><span class=\"badge role-").append(u.role().name().toLowerCase()).append("\">").append(esc(u.role().label()))
                .append("</span> <span class=\"muted\">@").append(esc(u.username())).append(" · miembro desde ").append(Html.date(u.createdAt()))
                .append("</span></p></div></div><ul class=\"plan\">").append(planFeatures(u.role())).append("</ul>")
                .append("<h2>Datos y gustos</h2><form method=\"post\" action=\"/perfil\" class=\"form\">").append(Html.csrf(req))
                .append("<label>Nombre<input name=\"nombre\" required maxlength=\"60\" value=\"").append(esc(u.displayName())).append("\"></label>")
                .append("<label>Correo electrónico<input type=\"email\" name=\"email\" required value=\"").append(esc(u.email())).append("\"></label>")
                .append("<p class=\"label\">Géneros favoritos</p>").append(Html.genreChecks(ctx.db().allGenres(), u.favoriteGenres()))
                .append("<button class=\"btn btn-primary\" type=\"submit\">Guardar cambios</button></form>")
                .append("<h2>Cambiar contraseña</h2><form method=\"post\" action=\"/perfil/password\" class=\"form\">").append(Html.csrf(req))
                .append("<label>Contraseña actual<input type=\"password\" name=\"actual\" required autocomplete=\"current-password\"></label>")
                .append("<label>Nueva contraseña<input type=\"password\" name=\"nueva\" required minlength=\"8\" autocomplete=\"new-password\"></label>")
                .append("<label>Confirmar nueva contraseña<input type=\"password\" name=\"confirmar\" required minlength=\"8\" autocomplete=\"new-password\"></label>")
                .append("<button class=\"btn btn-ghost\" type=\"submit\">Actualizar contraseña</button></form></section>");
        return Response.html(Html.page(req, "Mi perfil", "", sb.toString()));
    }

    private static String planFeatures(Role r) {
        return switch (r) {
            case ADMIN -> "<li>Acceso total: usuarios, catálogo, reportes y auditoría.</li><li>Catálogo completo con estrenos.</li>";
            case SUPERVISOR -> "<li>Panel de métricas, auditoría y reportes CSV.</li><li>Gestión de suscriptores (activar, desactivar, cambiar plan).</li>";
            case PREMIUM -> "<li>Catálogo completo, incluidos estrenos.</li><li>Mi lista sin límite.</li>";
            case ESTANDAR -> "<li>Catálogo sin estrenos.</li><li>Mi lista hasta " + Role.STANDARD_LIST_LIMIT + " títulos.</li>";
            case INFANTIL -> "<li>Solo contenido ATP y +7.</li><li>Incluye estrenos aptos para niños.</li>";
        };
    }

    private Response saveProfile(Request req) {
        Set<String> valid = ctx.db().allGenres();
        Set<String> genres = new LinkedHashSet<>();
        for (String g : req.formAll("generos")) if (valid.contains(g)) genres.add(g);
        UserService.Result r = ctx.users().updateProfile(req.user(), req.form("nombre"), req.form("email"), genres);
        req.session().flash(r.ok() ? "Perfil actualizado. Tus recomendaciones ya reflejan tus gustos." : r.error(), r.ok() ? "ok" : "error");
        return Response.redirect("/perfil");
    }

    private Response changePassword(Request req) {
        UserService.Result r = ctx.users().changePassword(req.user(), req.form("actual", ""), req.form("nueva", ""), req.form("confirmar", ""));
        req.session().flash(r.ok() ? "Contraseña actualizada." : r.error(), r.ok() ? "ok" : "error");
        return Response.redirect("/perfil");
    }

    private Response notFound(Request req) {
        return Response.html(404, Html.errorPage(req, 404, "Película no encontrada", "El título no existe o no está disponible."));
    }
}
