package com.cinematch.web.controller;

import com.cinematch.AppContext;
import com.cinematch.model.ActivityEvent;
import com.cinematch.model.Movie;
import com.cinematch.model.Role;
import com.cinematch.model.User;
import com.cinematch.service.CatalogService;
import com.cinematch.service.UserService;
import com.cinematch.web.Html;
import com.cinematch.web.Request;
import com.cinematch.web.Response;
import com.cinematch.web.Router;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static com.cinematch.web.Html.esc;

/** Panel de métricas, auditoría, reportes CSV y gestión de usuarios (Administrador y Supervisor). */
public final class StaffController {

    private static final Set<Role> STAFF = EnumSet.of(Role.ADMIN, Role.SUPERVISOR);

    private final AppContext ctx;

    public StaffController(AppContext ctx) {
        this.ctx = ctx;
    }

    public void register(Router r) {
        r.get("/panel", STAFF, this::dashboard);
        r.get("/panel/actividad\\.csv", STAFF, this::activityCsv);
        r.get("/panel/reporte-peliculas\\.csv", STAFF, this::moviesCsv);
        r.get("/usuarios", STAFF, this::users);
        r.post("/usuarios", STAFF, this::createUser);
        r.post("/usuarios/([\\w-]+)/estado", STAFF, this::toggleActive);
        r.post("/usuarios/([\\w-]+)/rol", STAFF, this::changeRole);
        r.post("/usuarios/([\\w-]+)/password", STAFF, this::resetPassword);
        r.post("/usuarios/([\\w-]+)/eliminar", EnumSet.of(Role.ADMIN), this::deleteUser);
    }

    // ================================================================ panel

    private Response dashboard(Request req) {
        List<User> users = ctx.db().users();
        long active = users.stream().filter(User::active).count();
        Map<Integer, CatalogService.MovieStats> stats = ctx.catalog().stats();
        Duration up = Duration.between(ctx.startedAt(), Instant.now());

        StringBuilder sb = new StringBuilder("<section class=\"panel\"><div class=\"panel-head\"><h1>Panel de control</h1>")
                .append("<div class=\"actions\"><a class=\"btn btn-ghost\" href=\"/panel/actividad.csv\">⬇ Auditoría CSV</a>")
                .append("<a class=\"btn btn-ghost\" href=\"/panel/reporte-peliculas.csv\">⬇ Reporte de películas CSV</a></div></div>")
                .append("<div class=\"kpis\">")
                .append(kpi("Usuarios", users.size(), active + " activos"))
                .append(kpi("Sesiones activas", ctx.sessions().activeCount(), "en este momento"))
                .append(kpi("Películas", ctx.db().movieCount(), ctx.db().allGenres().size() + " géneros"))
                .append(kpi("Reproducciones", ctx.db().totalViews(), "de usuarios reales"))
                .append(kpi("Calificaciones", ctx.db().totalRatings(false), "+" + (ctx.db().totalRatings(true) - ctx.db().totalRatings(false)) + " de la comunidad"))
                .append(kpi("Tiempo activo", up.toHours() + " h " + up.toMinutesPart() + " min", "desde el último despliegue"))
                .append("</div>")
                .append(j48Panel())
                .append("<div class=\"cols\">");

        // usuarios por rol
        Map<Role, Long> byRole = new EnumMap<>(Role.class);
        for (Role r : Role.values()) byRole.put(r, 0L);
        users.forEach(u -> byRole.merge(u.role(), 1L, Long::sum));
        sb.append("<div class=\"card-box\"><h2>Usuarios por tipo</h2><table class=\"table compact\"><tbody>");
        for (Map.Entry<Role, Long> e : byRole.entrySet()) {
            int pct = users.isEmpty() ? 0 : (int) (e.getValue() * 100 / users.size());
            sb.append("<tr><td><span class=\"badge role-").append(e.getKey().name().toLowerCase()).append("\">").append(e.getKey().label())
                    .append("</span></td><td class=\"bar-cell\"><progress max=\"100\" value=\"").append(pct).append("\"></progress></td><td class=\"num\">")
                    .append(e.getValue()).append("</td></tr>");
        }
        sb.append("</tbody></table></div>");

        // géneros
        Map<String, Long> genreCount = new TreeMap<>();
        ctx.db().ratingMatrix().values().forEach(row -> row.keySet().forEach(id ->
                ctx.db().movie(id).ifPresent(m -> m.genres().forEach(g -> genreCount.merge(g, 1L, Long::sum)))));
        long maxG = genreCount.values().stream().mapToLong(Long::longValue).max().orElse(1);
        sb.append("<div class=\"card-box\"><h2>Interés por género</h2><table class=\"table compact\"><tbody>");
        genreCount.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(10).forEach(e ->
                sb.append("<tr><td>").append(esc(e.getKey())).append("</td><td class=\"bar-cell\"><progress max=\"").append(maxG).append("\" value=\"")
                        .append(e.getValue()).append("\"></progress></td><td class=\"num\">").append(e.getValue()).append("</td></tr>"));
        sb.append("</tbody></table></div></div><div class=\"cols\">");

        // top películas
        List<Movie> all = ctx.db().movies();
        sb.append("<div class=\"card-box\"><h2>Más vistas</h2><ol class=\"toplist\">");
        all.stream().filter(m -> stats.get(m.id()).views() > 0)
                .sorted(Comparator.comparingLong((Movie m) -> stats.get(m.id()).views()).reversed()).limit(10)
                .forEach(m -> sb.append("<li><a href=\"/pelicula/").append(m.id()).append("\">").append(esc(m.title())).append("</a><span>")
                        .append(stats.get(m.id()).views()).append(stats.get(m.id()).views() == 1 ? " vista" : " vistas").append("</span></li>"));
        sb.append("</ol>").append(all.stream().noneMatch(m -> stats.get(m.id()).views() > 0) ? "<p class=\"muted\">Aún no hay reproducciones.</p>" : "")
                .append("</div><div class=\"card-box\"><h2>Mejor valoradas</h2><ol class=\"toplist\">");
        all.stream().sorted(Comparator.comparingDouble((Movie m) -> stats.get(m.id()).bayesian()).reversed()).limit(10)
                .forEach(m -> sb.append("<li><a href=\"/pelicula/").append(m.id()).append("\">").append(esc(m.title())).append("</a><span>★ ")
                        .append(String.format("%.2f", stats.get(m.id()).average())).append(" (").append(stats.get(m.id()).count()).append(")</span></li>"));
        sb.append("</ol></div></div>");

        // actividad
        String type = req.query("tipo");
        List<ActivityEvent> events = ctx.db().recentActivity(2000).stream()
                .filter(e -> type == null || type.isBlank() || e.type().equals(type)).limit(60).toList();
        Set<String> types = ctx.db().recentActivity(2000).stream().map(ActivityEvent::type).collect(Collectors.toCollection(java.util.TreeSet::new));
        sb.append("<div class=\"card-box\"><div class=\"panel-head\"><h2>Auditoría reciente</h2><form method=\"get\" action=\"/panel\" class=\"inline\">")
                .append("<select name=\"tipo\" aria-label=\"Tipo de evento\"><option value=\"\">Todos los eventos</option>");
        types.forEach(t -> sb.append("<option").append(t.equals(type) ? " selected" : "").append(">").append(esc(t)).append("</option>"));
        sb.append("</select><button class=\"btn btn-ghost small\" type=\"submit\">Filtrar</button></form></div>")
                .append("<div class=\"table-wrap\"><table class=\"table\"><thead><tr><th>Fecha</th><th>Usuario</th><th>Evento</th><th>Detalle</th></tr></thead><tbody>");
        for (ActivityEvent e : events)
            sb.append("<tr><td class=\"nowrap\">").append(Html.date(e.at())).append("</td><td>").append(esc(e.username()))
                    .append("</td><td><code>").append(esc(e.type())).append("</code></td><td>").append(esc(e.detail())).append("</td></tr>");
        if (events.isEmpty()) sb.append("<tr><td colspan=\"4\" class=\"muted\">Sin eventos.</td></tr>");
        sb.append("</tbody></table></div></div></section>");
        return Response.html(Html.page(req, "Panel de control", "panel", sb.toString()));
    }

    /** Tarjeta didáctica: estado y métricas del árbol J48 (Weka) entrenado en este servidor. */
    private String j48Panel() {
        var weka = ctx.recommender().weka();
        var cfg = weka.config();
        var eval = ctx.recommender().modelEvaluation().orElse(null);
        StringBuilder p = new StringBuilder("<div class=\"card-box j48-panel\"><div class=\"panel-head\"><h2>Modelo J48 (Weka) · árbol de decisión</h2>")
                .append("<div class=\"actions\"><a class=\"btn btn-ghost small\" href=\"/modelo\">Ver árbol y explicación didáctica →</a></div></div>");
        if (eval != null) {
            p.append("<div class=\"kpis\">")
                    .append(kpi("Precisión CV", String.format(java.util.Locale.ROOT, "%.1f%%", eval.accuracyPct()), "validación cruzada (hasta 10 folds)"))
                    .append(kpi("Kappa", String.format(java.util.Locale.ROOT, "%.2f", eval.kappa()), "acuerdo más allá del azar"))
                    .append(kpi("MAE", String.format(java.util.Locale.ROOT, "%.3f", eval.meanAbsoluteError()), "error absoluto medio"))
                    .append(kpi("Instancias", eval.trainingInstances(), eval.positiveClass() + " SI · " + eval.negativeClass() + " NO"))
                    .append("</div>")
                    .append("<p class=\"muted small\">").append(esc(eval.oneLine())).append("</p>");
        } else {
            p.append("<p class=\"muted\">El árbol J48 no está entrenado todavía (mínimo 30 instancias y ambas clases). ")
                    .append("El motor usa el híbrido clásico mientras tanto.</p>");
        }
        p.append("<p class=\"muted small\">Podado: ").append(cfg.pruned() ? "sí" : "no (unpruned)")
                .append(" · confidenceFactor=").append(cfg.confidenceFactor())
                .append(" · minNumObj=").append(cfg.minNumObj())
                .append(" · folds=").append(cfg.folds())
                .append(" · Clase: <code>recomienda</code> (SI = estrellas ≥ 4) · JSON en <a href=\"/api/modelo\">/api/modelo</a></p></div>");
        return p.toString();
    }

    private static String kpi(String label, Object value, String hint) {
        return "<div class=\"kpi\"><span class=\"kpi-label\">" + esc(label) + "</span><strong>" + esc(value) + "</strong><span class=\"muted small\">" + esc(hint) + "</span></div>";
    }

    // ================================================================ reportes CSV

    private Response activityCsv(Request req) {
        StringBuilder sb = new StringBuilder("﻿fecha,usuario,evento,detalle\n");
        for (ActivityEvent e : ctx.db().recentActivity(2000))
            sb.append(csv(Html.date(e.at()))).append(',').append(csv(e.username())).append(',').append(csv(e.type())).append(',').append(csv(e.detail())).append('\n');
        ctx.db().log(req.user().username(), "REPORTE", "Exportó auditoría CSV");
        return csvResponse("auditoria-cinematch.csv", sb.toString());
    }

    private Response moviesCsv(Request req) {
        Map<Integer, CatalogService.MovieStats> stats = ctx.catalog().stats();
        StringBuilder sb = new StringBuilder("﻿id,titulo,anio,generos,director,clasificacion,minutos,promedio,calificaciones,vistas\n");
        for (Movie m : ctx.db().movies()) {
            CatalogService.MovieStats s = stats.get(m.id());
            sb.append(m.id()).append(',').append(csv(m.title())).append(',').append(m.year()).append(',').append(csv(String.join(" / ", m.genres())))
                    .append(',').append(csv(m.director())).append(',').append(csv(m.ageRating().label())).append(',').append(m.minutes())
                    .append(',').append(String.format(java.util.Locale.ROOT, "%.2f", s.average())).append(',').append(s.count()).append(',').append(s.views()).append('\n');
        }
        ctx.db().log(req.user().username(), "REPORTE", "Exportó reporte de películas CSV");
        return csvResponse("reporte-peliculas.csv", sb.toString());
    }

    private static Response csvResponse(String filename, String content) {
        return Response.bytes("text/csv; charset=utf-8", content.getBytes(StandardCharsets.UTF_8))
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"");
    }

    private static String csv(String v) {
        if (v == null) return "";
        String s = v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s; // evita inyección de fórmulas en Excel
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    // ================================================================ usuarios

    private Response users(Request req) {
        User actor = req.user();
        String q = req.query("q") == null ? "" : CatalogService.normalize(req.query("q"));
        List<User> list = ctx.db().users().stream()
                .filter(u -> q.isEmpty() || CatalogService.normalize(u.username() + " " + u.displayName() + " " + u.email()).contains(q)).toList();

        StringBuilder sb = new StringBuilder("<section class=\"panel\"><div class=\"panel-head\"><h1>Usuarios</h1>")
                .append("<form method=\"get\" action=\"/usuarios\" class=\"inline\"><input type=\"search\" name=\"q\" placeholder=\"Buscar usuario\" value=\"")
                .append(esc(req.query("q"))).append("\"><button class=\"btn btn-ghost small\" type=\"submit\">Buscar</button></form></div>");
        if (actor.role() == Role.SUPERVISOR)
            sb.append("<div class=\"notice\">Como <strong>Supervisor</strong> puedes crear suscriptores, activarlos/desactivarlos, cambiar su plan y restablecer su contraseña. Las cuentas del staff solo las gestiona un Administrador.</div>");

        sb.append("<div class=\"table-wrap\"><table class=\"table\"><thead><tr><th>Usuario</th><th>Tipo</th><th>Estado</th><th>Actividad</th><th>Último acceso</th><th>Acciones</th></tr></thead><tbody>");
        for (User u : list) {
            boolean can = ctx.users().canManage(actor, u);
            sb.append("<tr><td><strong>").append(esc(u.displayName())).append("</strong><br><span class=\"muted small\">@").append(esc(u.username()))
                    .append(" · ").append(esc(u.email())).append("</span></td><td>");
            if (can) {
                sb.append("<form method=\"post\" action=\"/usuarios/").append(u.id()).append("/rol\" class=\"inline\">").append(Html.csrf(req))
                        .append("<select name=\"rol\" aria-label=\"Tipo de cuenta\">");
                for (Role r : Role.values()) {
                    if (!ctx.users().canAssignRole(actor, r)) continue;
                    sb.append("<option value=\"").append(r.name()).append("\"").append(r == u.role() ? " selected" : "").append(">").append(r.label()).append("</option>");
                }
                sb.append("</select><button class=\"btn btn-ghost small\" type=\"submit\">Cambiar</button></form>");
            } else {
                sb.append("<span class=\"badge role-").append(u.role().name().toLowerCase()).append("\">").append(u.role().label()).append("</span>");
            }
            sb.append("</td><td>").append(u.active() ? "<span class=\"status ok\">Activo</span>" : "<span class=\"status off\">Inactivo</span>")
                    .append("</td><td class=\"small\">").append(ctx.db().watchedOf(u.id()).size()).append(" vistas<br>")
                    .append(ctx.db().ratingsOf(u.id()).size()).append(" calif.</td><td class=\"small nowrap\">").append(Html.date(u.lastLogin())).append("</td><td>");
            if (can) {
                sb.append("<div class=\"row-actions\"><form method=\"post\" action=\"/usuarios/").append(u.id()).append("/estado\">").append(Html.csrf(req))
                        .append("<input type=\"hidden\" name=\"activo\" value=\"").append(!u.active()).append("\"><button class=\"btn small ")
                        .append(u.active() ? "btn-warn\">Desactivar" : "btn-ok\">Activar").append("</button></form>")
                        .append("<details class=\"pop\"><summary class=\"btn btn-ghost small\">Contraseña</summary><form method=\"post\" action=\"/usuarios/")
                        .append(u.id()).append("/password\" class=\"form tight\">").append(Html.csrf(req))
                        .append("<input type=\"password\" name=\"password\" placeholder=\"Nueva contraseña\" minlength=\"8\" required autocomplete=\"new-password\">")
                        .append("<button class=\"btn btn-primary small\" type=\"submit\">Restablecer</button></form></details>");
                if (actor.role() == Role.ADMIN)
                    sb.append("<details class=\"pop\"><summary class=\"btn btn-danger small\">Eliminar</summary><form method=\"post\" action=\"/usuarios/")
                            .append(u.id()).append("/eliminar\" class=\"form tight\">").append(Html.csrf(req))
                            .append("<p class=\"small\">Se borrará la cuenta y todo su historial. No se puede deshacer.</p>")
                            .append("<button class=\"btn btn-danger small\" type=\"submit\">Confirmar eliminación</button></form></details>");
                sb.append("</div>");
            } else {
                sb.append("<span class=\"muted small\">").append(actor.id().equals(u.id()) ? "Tu cuenta" : "Sin permisos").append("</span>");
            }
            sb.append("</td></tr>");
        }
        sb.append("</tbody></table></div>");

        sb.append("<div class=\"card-box\"><h2>Crear usuario</h2><form method=\"post\" action=\"/usuarios\" class=\"form grid-form\">").append(Html.csrf(req))
                .append("<label>Nombre completo<input name=\"nombre\" required maxlength=\"60\"></label>")
                .append("<label>Usuario<input name=\"usuario\" required pattern=\"[a-zA-Z0-9._\\-]{3,30}\"></label>")
                .append("<label>Correo<input type=\"email\" name=\"email\" required></label>")
                .append("<label>Contraseña inicial<input type=\"password\" name=\"password\" required minlength=\"8\" autocomplete=\"new-password\"></label>")
                .append("<label>Tipo de cuenta<select name=\"rol\">");
        for (Role r : Role.values())
            if (ctx.users().canAssignRole(actor, r))
                sb.append("<option value=\"").append(r.name()).append("\"").append(r == Role.ESTANDAR ? " selected" : "").append(">").append(r.label()).append("</option>");
        sb.append("</select></label><div class=\"form-end\"><button class=\"btn btn-primary\" type=\"submit\">Crear usuario</button></div></form></div></section>");
        return Response.html(Html.page(req, "Usuarios", "usuarios", sb.toString()));
    }

    private Response createUser(Request req) {
        UserService.Result r = ctx.users().create(req.form("usuario"), req.form("nombre"), req.form("email"),
                req.form("password", ""), null, Role.parse(req.form("rol"), Role.ESTANDAR), req.user());
        return back(req, r, r.ok() ? "Usuario @" + r.user().username() + " creado." : null);
    }

    private Response toggleActive(Request req) {
        boolean active = Boolean.parseBoolean(req.form("activo"));
        UserService.Result r = ctx.users().setActive(req.user(), req.pathParam(1), active);
        return back(req, r, r.ok() ? "@" + r.user().username() + (active ? " activado." : " desactivado; sus sesiones se cerraron.") : null);
    }

    private Response changeRole(Request req) {
        UserService.Result r = ctx.users().changeRole(req.user(), req.pathParam(1), Role.parse(req.form("rol"), null));
        return back(req, r, r.ok() ? "@" + r.user().username() + " ahora es " + r.user().role().label() + "." : null);
    }

    private Response resetPassword(Request req) {
        UserService.Result r = ctx.users().resetPassword(req.user(), req.pathParam(1), req.form("password", ""));
        return back(req, r, r.ok() ? "Contraseña de @" + r.user().username() + " restablecida." : null);
    }

    private Response deleteUser(Request req) {
        UserService.Result r = ctx.users().delete(req.user(), req.pathParam(1));
        return back(req, r, r.ok() ? "Cuenta @" + r.user().username() + " eliminada." : null);
    }

    private static Response back(Request req, UserService.Result r, String okMessage) {
        req.session().flash(r.ok() ? okMessage : r.error(), r.ok() ? "ok" : "error");
        return Response.redirect("/usuarios");
    }
}
