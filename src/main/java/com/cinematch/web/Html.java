package com.cinematch.web;

import com.cinematch.model.Movie;
import com.cinematch.model.Recommendation;
import com.cinematch.model.Role;
import com.cinematch.model.User;

import java.util.List;

/** Plantillas HTML generadas en Java: layout común y componentes reutilizables. */
public final class Html {

    private static volatile boolean tmdbAttribution;

    private Html() {
    }

    static void setTmdbAttribution(boolean enabled) {
        tmdbAttribution = enabled;
    }

    public static String esc(Object o) {
        if (o == null) return "";
        String s = String.valueOf(o);
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String csrf(Request req) {
        return req.session() == null ? "" : "<input type=\"hidden\" name=\"_csrf\" value=\"" + esc(req.session().csrf()) + "\">";
    }

    // ================================================================ layouts

    public static String page(Request req, String title, String active, String body) {
        User u = req.user();
        StringBuilder sb = new StringBuilder(16_384);
        head(sb, title);
        sb.append("<body class=\"app\"><header class=\"topbar\"><div class=\"topbar-inner\">")
                .append("<a class=\"logo\" href=\"/\">CINE<span>MATCH</span></a><nav class=\"mainnav\">")
                .append(navLink("/", "Inicio", "inicio", active))
                .append(navLink("/explorar", "Explorar", "explorar", active))
                .append(navLink("/mi-lista", "Mi lista", "lista", active));
        if (u != null && u.role().isStaff()) {
            sb.append(navLink("/panel", "Panel", "panel", active));
            sb.append(navLink("/usuarios", "Usuarios", "usuarios", active));
        }
        if (u != null && u.role() == Role.ADMIN) sb.append(navLink("/admin/peliculas", "Catálogo", "catalogo", active));
        sb.append("</nav><form class=\"search\" action=\"/explorar\" method=\"get\" role=\"search\">")
                .append("<input type=\"search\" name=\"q\" placeholder=\"Títulos, directores, años…\" aria-label=\"Buscar\" value=\"")
                .append(esc(req.query("q"))).append("\"></form>");
        if (u != null) {
            sb.append("<details class=\"usermenu\"><summary><span class=\"avatar role-").append(u.role().name().toLowerCase())
                    .append("\">").append(esc(u.initials())).append("</span></summary><div class=\"menu\">")
                    .append("<div class=\"menu-head\"><strong>").append(esc(u.displayName())).append("</strong><span class=\"badge role-")
                    .append(u.role().name().toLowerCase()).append("\">").append(esc(u.role().label())).append("</span></div>")
                    .append("<a href=\"/perfil\">Mi perfil y gustos</a><a href=\"/historial\">Historial</a><a href=\"/modelo\">El algoritmo J48 (Weka)</a>")
                    .append("<form method=\"post\" action=\"/logout\">").append(csrf(req))
                    .append("<button type=\"submit\" class=\"linklike\">Cerrar sesión</button></form></div></details>");
        }
        sb.append("</div></header><main class=\"content\">");
        String[] flash = req.session() == null ? null : req.session().consumeFlash();
        if (flash != null) sb.append("<div class=\"flash flash-").append(esc(flash[1])).append("\" role=\"status\">").append(esc(flash[0])).append("</div>");
        sb.append(body).append("</main>");
        footer(sb);
        sb.append("</body></html>");
        return sb.toString();
    }

    public static String authPage(String title, String body) {
        StringBuilder sb = new StringBuilder(8192);
        head(sb, title);
        sb.append("<body class=\"auth\"><div class=\"auth-bg\" aria-hidden=\"true\">");
        for (int i = 1; i <= 48; i++) {
            int id = (i * 37) % 240 + 1;
            sb.append("<img src=\"/poster/").append(id).append("\" alt=\"\" loading=\"lazy\">");
        }
        sb.append("</div><div class=\"auth-shade\"></div><header class=\"auth-top\"><a class=\"logo\" href=\"/\">CINE<span>MATCH</span></a></header>")
                .append("<main class=\"auth-main\">").append(body).append("</main>");
        footer(sb);
        sb.append("</body></html>");
        return sb.toString();
    }

    private static void head(StringBuilder sb, String title) {
        sb.append("<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<meta name=\"description\" content=\"CineMatch: películas recomendadas según tus gustos.\">")
                .append("<meta name=\"theme-color\" content=\"#141414\">")
                .append("<title>").append(esc(title)).append(" · CineMatch</title>")
                .append("<link rel=\"icon\" href=\"/static/favicon.svg\" type=\"image/svg+xml\">")
                .append("<link rel=\"stylesheet\" href=\"/static/styles.css?v=1\"></head>");
    }

    private static void footer(StringBuilder sb) {
        sb.append("<footer class=\"footer\"><p>CineMatch · Plataforma de recomendación de películas desarrollada 100% en Java.</p>");
        sb.append("<p>Motor de recomendación: árbol de decisión <a href=\"/modelo\">J48 de Weka</a> · <a href=\"/modelo\">Cómo funciona y métricas del modelo</a></p>");
        if (tmdbAttribution)
            sb.append("<p class=\"muted\">Pósters proporcionados por TMDB. Este producto usa la API de TMDB pero no está avalado ni certificado por TMDB.</p>");
        sb.append("</footer>");
    }

    private static String navLink(String href, String label, String key, String active) {
        return "<a href=\"" + href + "\"" + (key.equals(active) ? " class=\"active\" aria-current=\"page\"" : "") + ">" + label + "</a>";
    }

    // ================================================================ componentes

    public static String card(Movie m, String reason, Integer match) {
        StringBuilder sb = new StringBuilder(600);
        sb.append("<a class=\"card\" href=\"/pelicula/").append(m.id()).append("\" title=\"").append(esc(m.title())).append("\">")
                .append("<div class=\"poster\"><img src=\"/poster/").append(m.id()).append("\" alt=\"Póster de ").append(esc(m.title()))
                .append("\" loading=\"lazy\" width=\"300\" height=\"450\">");
        if (m.isPremiere()) sb.append("<span class=\"ribbon\">ESTRENO</span>");
        sb.append("</div><div class=\"card-info\">");
        if (match != null) sb.append("<span class=\"match\">").append(match).append("% para ti</span>");
        sb.append("<strong>").append(esc(m.title())).append("</strong><span class=\"meta\">").append(m.year())
                .append(" · <span class=\"age\">").append(esc(m.ageRating().label())).append("</span> · ").append(esc(m.durationLabel())).append("</span>");
        if (reason != null) sb.append("<em>").append(esc(reason)).append("</em>");
        sb.append("</div></a>");
        return sb.toString();
    }

    public static String card(Recommendation r) {
        return card(r.movie(), r.reason(), r.matchPercent());
    }

    public static String rowOfRecs(String title, String subtitle, List<Recommendation> recs) {
        if (recs.isEmpty()) return "";
        StringBuilder cards = new StringBuilder();
        recs.forEach(r -> cards.append(card(r)));
        return row(title, subtitle, cards.toString());
    }

    public static String rowOfMovies(String title, String subtitle, List<Movie> movies, boolean numbered) {
        if (movies.isEmpty()) return "";
        StringBuilder cards = new StringBuilder();
        int i = 1;
        for (Movie m : movies) {
            if (numbered) cards.append("<div class=\"ranked\"><span class=\"rank\">").append(i++).append("</span>").append(card(m, null, null)).append("</div>");
            else cards.append(card(m, null, null));
        }
        return row(title, subtitle, cards.toString());
    }

    public static String row(String title, String subtitle, String cardsHtml) {
        return "<section class=\"row\"><div class=\"row-head\"><h2>" + esc(title) + "</h2>"
                + (subtitle == null ? "" : "<span class=\"muted\">" + esc(subtitle) + "</span>")
                + "</div><div class=\"row-track\">" + cardsHtml + "</div></section>";
    }

    public static String grid(List<Movie> movies) {
        StringBuilder sb = new StringBuilder("<div class=\"grid\">");
        movies.forEach(m -> sb.append(card(m, null, null)));
        return sb.append("</div>").toString();
    }

    public static String stars(double value) {
        int full = (int) Math.round(value);
        StringBuilder sb = new StringBuilder("<span class=\"stars\" aria-label=\"").append(String.format("%.1f", value)).append(" de 5\">");
        for (int i = 1; i <= 5; i++) sb.append(i <= full ? "★" : "☆");
        return sb.append("</span>").toString();
    }

    private static final java.time.ZoneId ZONE = zone();
    private static final java.time.format.DateTimeFormatter DATE_FMT =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZONE);

    private static java.time.ZoneId zone() {
        try {
            String tz = System.getenv("APP_TIMEZONE");
            return java.time.ZoneId.of(tz == null || tz.isBlank() ? "America/Lima" : tz);
        } catch (RuntimeException e) {
            return java.time.ZoneId.of("America/Lima");
        }
    }

    public static String date(java.time.Instant at) {
        return at == null ? "—" : DATE_FMT.format(at);
    }

    /** Casillas de género con estilo de "chips". */
    public static String genreChecks(java.util.Collection<String> all, java.util.Set<String> selected) {
        StringBuilder sb = new StringBuilder("<div class=\"chips\">");
        for (String g : all) {
            sb.append("<label class=\"chip-check\"><input type=\"checkbox\" name=\"generos\" value=\"").append(esc(g)).append("\"")
                    .append(selected.contains(g) ? " checked" : "").append("><span>").append(esc(g)).append("</span></label>");
        }
        return sb.append("</div>").toString();
    }

    public static String errorPage(Request req, int status, String title, String message) {
        String body = "<section class=\"error-page\"><h1>" + status + "</h1><h2>" + esc(title) + "</h2><p>" + esc(message)
                + "</p><a class=\"btn btn-primary\" href=\"/\">Volver al inicio</a></section>";
        return req.user() == null ? authPage(title, "<div class=\"auth-card\">" + body + "</div>") : page(req, title, "", body);
    }
}
