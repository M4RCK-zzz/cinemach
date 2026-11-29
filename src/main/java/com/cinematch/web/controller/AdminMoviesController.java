package com.cinematch.web.controller;

import com.cinematch.AppContext;
import com.cinematch.model.AgeRating;
import com.cinematch.model.Movie;
import com.cinematch.model.Role;
import com.cinematch.service.CatalogService;
import com.cinematch.web.Html;
import com.cinematch.web.Request;
import com.cinematch.web.Response;
import com.cinematch.web.Router;

import java.time.Year;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.cinematch.web.Html.esc;

/** CRUD del catálogo de películas (solo Administrador). */
public final class AdminMoviesController {

    private static final Set<Role> ADMIN = EnumSet.of(Role.ADMIN);
    private static final int PAGE_SIZE = 25;

    private final AppContext ctx;

    public AdminMoviesController(AppContext ctx) {
        this.ctx = ctx;
    }

    public void register(Router r) {
        r.get("/admin", ADMIN, req -> Response.redirect("/admin/peliculas"));
        r.get("/admin/peliculas", ADMIN, this::list);
        r.get("/admin/peliculas/nueva", ADMIN, req -> form(req, null, null));
        r.get("/admin/peliculas/(\\d+)/editar", ADMIN, this::edit);
        r.post("/admin/peliculas/guardar", ADMIN, this::save);
        r.post("/admin/peliculas/(\\d+)/eliminar", ADMIN, this::delete);
    }

    private Response list(Request req) {
        String q = req.query("q") == null ? "" : req.query("q").trim();
        String nq = CatalogService.normalize(q);
        List<Movie> all = ctx.db().movies().stream()
                .filter(m -> nq.isEmpty() || CatalogService.normalize(m.title() + " " + m.originalTitle() + " " + m.director()).contains(nq)).toList();
        int pages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page;
        try {
            page = Math.min(pages, Math.max(1, Integer.parseInt(Optional.ofNullable(req.query("p")).orElse("1"))));
        } catch (NumberFormatException e) {
            page = 1;
        }
        List<Movie> slice = all.subList((page - 1) * PAGE_SIZE, Math.min(all.size(), page * PAGE_SIZE));

        StringBuilder sb = new StringBuilder("<section class=\"panel\"><div class=\"panel-head\"><h1>Catálogo</h1><span class=\"muted\">")
                .append(ctx.db().movieCount()).append(" películas</span><div class=\"actions\">")
                .append("<form method=\"get\" action=\"/admin/peliculas\" class=\"inline\"><input type=\"search\" name=\"q\" placeholder=\"Buscar\" value=\"")
                .append(esc(q)).append("\"><button class=\"btn btn-ghost small\" type=\"submit\">Buscar</button></form>")
                .append("<a class=\"btn btn-primary\" href=\"/admin/peliculas/nueva\">＋ Nueva película</a></div></div>")
                .append("<div class=\"table-wrap\"><table class=\"table\"><thead><tr><th></th><th>Título</th><th>Año</th><th>Géneros</th><th>Clasif.</th><th>Póster</th><th></th></tr></thead><tbody>");
        for (Movie m : slice) {
            sb.append("<tr><td><img class=\"thumb\" src=\"/poster/").append(m.id()).append("\" alt=\"\" loading=\"lazy\"></td><td><a href=\"/pelicula/")
                    .append(m.id()).append("\"><strong>").append(esc(m.title())).append("</strong></a><br><span class=\"muted small\">")
                    .append(esc(m.director())).append("</span></td><td>").append(m.year()).append(m.isPremiere() ? " <span class=\"badge premiere\">Estreno</span>" : "")
                    .append("</td><td class=\"small\">").append(esc(String.join(", ", m.genres()))).append("</td><td><span class=\"age\">")
                    .append(esc(m.ageRating().label())).append("</span></td><td class=\"small\">")
                    .append(m.posterUrl().isBlank() ? (ctx.posters().tmdbEnabled() ? "TMDB" : "Generado") : "Personalizado")
                    .append("</td><td><a class=\"btn btn-ghost small\" href=\"/admin/peliculas/").append(m.id()).append("/editar\">Editar</a></td></tr>");
        }
        sb.append("</tbody></table></div><nav class=\"pager\">");
        for (int i = 1; i <= pages; i++)
            sb.append("<a class=\"chip").append(i == page ? " on" : "").append("\" href=\"/admin/peliculas?p=").append(i)
                    .append(q.isEmpty() ? "" : "&q=" + java.net.URLEncoder.encode(q, java.nio.charset.StandardCharsets.UTF_8)).append("\">").append(i).append("</a>");
        sb.append("</nav></section>");
        return Response.html(Html.page(req, "Catálogo", "catalogo", sb.toString()));
    }

    private Response edit(Request req) {
        Optional<Movie> m = ctx.db().movie(req.pathInt(1));
        return m.isEmpty() ? Response.redirect("/admin/peliculas") : form(req, m.get(), null);
    }

    private Response form(Request req, Movie m, String error) {
        boolean isNew = m == null || m.id() <= 0;
        StringBuilder sb = new StringBuilder("<section class=\"panel narrow\"><p><a href=\"/admin/peliculas\">← Catálogo</a></p><h1>")
                .append(isNew ? "Nueva película" : "Editar película").append("</h1>");
        if (error != null) sb.append("<div class=\"alert\">").append(esc(error)).append("</div>");
        sb.append("<div class=\"edit-layout\">");
        if (!isNew) sb.append("<img class=\"edit-poster\" src=\"/poster/").append(m.id()).append("\" alt=\"Póster actual\">");
        sb.append("<form method=\"post\" action=\"/admin/peliculas/guardar\" class=\"form grid-form\">").append(Html.csrf(req))
                .append("<input type=\"hidden\" name=\"id\" value=\"").append(isNew ? 0 : m.id()).append("\">")
                .append(field("Título (español)", "titulo", m == null ? "" : m.title(), "required maxlength=\"120\""))
                .append(field("Título original", "original", m == null ? "" : m.originalTitle(), "maxlength=\"120\""))
                .append(field("Año", "anio", m == null ? "" : String.valueOf(m.year()), "type=\"number\" min=\"1888\" max=\"" + (Year.now().getValue() + 2) + "\" required"))
                .append(field("Duración (min)", "minutos", m == null ? "" : String.valueOf(m.minutes()), "type=\"number\" min=\"1\" max=\"600\" required"))
                .append(field("Dirección", "director", m == null ? "" : m.director(), "required maxlength=\"120\""))
                .append("<label>Clasificación<select name=\"clasificacion\">");
        for (AgeRating a : AgeRating.values())
            sb.append("<option value=\"").append(a.label()).append("\"").append(m != null && m.ageRating() == a ? " selected" : "").append(">").append(a.label()).append("</option>");
        sb.append("</select></label>")
                .append(field("URL del póster (opcional)", "poster", m == null ? "" : m.posterUrl(), "type=\"url\" placeholder=\"https://…\""))
                .append("<label class=\"full\">Sinopsis<textarea name=\"sinopsis\" rows=\"3\" maxlength=\"500\">").append(m == null ? "" : esc(m.description())).append("</textarea></label>")
                .append("<div class=\"full\"><p class=\"label\">Géneros</p>")
                .append(Html.genreChecks(ctx.db().allGenres(), m == null ? Set.of() : Set.copyOf(m.genres()))).append("</div>")
                .append("<div class=\"form-end\"><button class=\"btn btn-primary\" type=\"submit\">Guardar</button></div></form></div>");
        if (!isNew)
            sb.append("<details class=\"danger-zone\"><summary>Eliminar película</summary><form method=\"post\" action=\"/admin/peliculas/").append(m.id())
                    .append("/eliminar\">").append(Html.csrf(req)).append("<p>Se eliminarán también sus calificaciones, vistas y apariciones en listas.</p>")
                    .append("<button class=\"btn btn-danger\" type=\"submit\">Eliminar definitivamente</button></form></details>");
        sb.append("</section>");
        return Response.html(Html.page(req, isNew ? "Nueva película" : m.title(), "catalogo", sb.toString()));
    }

    private static String field(String label, String name, String value, String attrs) {
        return "<label>" + esc(label) + "<input name=\"" + name + "\" value=\"" + esc(value) + "\" " + attrs + "></label>";
    }

    private Response save(Request req) {
        int id = req.formInt("id", 0);
        String title = req.form("titulo", "").trim();
        int year = req.formInt("anio", 0), minutes = req.formInt("minutos", 0);
        String director = req.form("director", "").trim();
        String poster = req.form("poster", "").trim();
        Set<String> valid = ctx.db().allGenres();
        List<String> genres = req.formAll("generos").stream().filter(valid::contains).distinct().toList();
        Movie draft = new Movie(id, title, req.form("original", "").trim(), year, genres.isEmpty() ? List.of("Drama") : genres, director,
                AgeRating.fromLabel(req.form("clasificacion")), minutes, req.form("sinopsis", "").trim(), poster);

        String error = null;
        if (title.isEmpty() || director.isEmpty()) error = "Título y dirección son obligatorios.";
        else if (year < 1888 || year > Year.now().getValue() + 2) error = "Año inválido.";
        else if (minutes < 1 || minutes > 600) error = "Duración inválida.";
        else if (genres.isEmpty()) error = "Elige al menos un género.";
        else if (!poster.isEmpty() && !poster.startsWith("https://")) error = "La URL del póster debe empezar con https://";
        else if (id > 0 && ctx.db().movie(id).isEmpty()) error = "La película ya no existe.";
        if (error != null) return form(req, draft, error);

        Movie saved = ctx.db().saveMovie(draft);
        ctx.posters().forget(saved.id());
        ctx.db().log(req.user().username(), id > 0 ? "PELICULA_EDITADA" : "PELICULA_CREADA", saved.title());
        req.session().flash("«" + saved.title() + "» guardada.");
        return Response.redirect("/admin/peliculas/" + saved.id() + "/editar");
    }

    private Response delete(Request req) {
        Optional<Movie> m = ctx.db().movie(req.pathInt(1));
        if (m.isPresent()) {
            ctx.db().deleteMovie(m.get().id());
            ctx.posters().forget(m.get().id());
            ctx.db().log(req.user().username(), "PELICULA_ELIMINADA", m.get().title());
            req.session().flash("«" + m.get().title() + "» eliminada del catálogo.");
        }
        return Response.redirect("/admin/peliculas");
    }
}
