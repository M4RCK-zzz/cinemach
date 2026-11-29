package com.cinematch.web;

import com.cinematch.AppContext;
import com.cinematch.model.User;
import com.cinematch.security.SessionManager;
import com.cinematch.security.SessionManager.Session;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Servidor HTTP basado en {@code com.sun.net.httpserver} (incluido en el JDK).
 * Aplica, en orden: archivos estáticos → sesión → enrutado → autenticación → autorización por rol
 * → validación CSRF → controlador → cabeceras de seguridad.
 */
public final class WebServer {

    private static final Logger LOG = Logger.getLogger(WebServer.class.getName());
    private static final String CSP = "default-src 'self'; img-src 'self' https: data:; style-src 'self'; "
            + "script-src 'none'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    private final AppContext ctx;
    private final Router router;
    private final Map<String, byte[]> staticCache = new ConcurrentHashMap<>();
    private HttpServer server;
    private ExecutorService executor;

    public WebServer(AppContext ctx, Router router) {
        this.ctx = ctx;
        this.router = router;
        Html.setTmdbAttribution(ctx.posters().tmdbEnabled());
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("0.0.0.0", ctx.config().port()), 128);
        executor = Executors.newFixedThreadPool(Math.max(16, Runtime.getRuntime().availableProcessors() * 8));
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(1);
        if (executor != null) executor.shutdown();
    }

    private void handle(HttpExchange ex) {
        long t0 = System.nanoTime();
        Request req = new Request(ex);
        Response res;
        try {
            res = dispatch(req);
        } catch (IllegalArgumentException e) {
            res = Response.html(400, Html.errorPage(req, 400, "Solicitud inválida", e.getMessage()));
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Error procesando " + req.method() + " " + req.path(), e);
            res = Response.html(500, Html.errorPage(req, 500, "Error interno", "Ocurrió un problema inesperado. Ya quedó registrado."));
        }
        try {
            write(ex, req, res);
        } catch (IOException e) {
            LOG.fine("Cliente desconectado: " + e.getMessage());
        } finally {
            ex.close();
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        int status = res.status();
        if (!req.path().startsWith("/static/") && !req.path().startsWith("/poster/"))
            LOG.info(() -> req.method() + " " + req.path() + " → " + status + " (" + ms + " ms)");
    }

    private Response dispatch(Request req) throws Exception {
        if (req.path().startsWith("/static/")) return serveStatic(req.path().substring(8));

        // Sesión
        String token = req.cookie(SessionManager.COOKIE_NAME);
        Optional<Session> session = ctx.sessions().find(token);
        if (session.isPresent()) {
            Optional<User> u = ctx.db().user(session.get().userId()).filter(User::active);
            if (u.isPresent()) req.setSession(session.get(), u.get());
            else ctx.sessions().invalidate(token);
        }

        Optional<Router.Match> match = router.match(req.method(), req.path());
        if (match.isEmpty()) {
            if (router.pathExists(req.path()))
                return Response.html(405, Html.errorPage(req, 405, "Método no permitido", "Esta dirección no acepta ese tipo de solicitud."));
            return Response.html(404, Html.errorPage(req, 404, "No encontramos esta página", "Puede que el enlace esté roto o que la película ya no esté en el catálogo."));
        }
        Router.Route route = match.get().route();
        req.setPathMatch(match.get().matcher());

        if (!route.publicRoute()) {
            if (req.user() == null) {
                if ("GET".equals(req.method()))
                    return Response.redirect("/login?next=" + URLEncoder.encode(req.path(), StandardCharsets.UTF_8));
                return Response.redirect("/login");
            }
            if (!route.roles().contains(req.user().role()))
                return Response.html(403, Html.errorPage(req, 403, "Acceso restringido", "Tu tipo de cuenta (" + req.user().role().label() + ") no tiene permiso para ver esta sección."));
            if ("POST".equals(req.method()) && !validCsrf(req))
                return Response.html(403, Html.errorPage(req, 403, "Sesión expirada", "El formulario expiró por seguridad. Vuelve a intentarlo."));
        }
        return route.handler().handle(req);
    }

    private static boolean validCsrf(Request req) {
        String sent = req.form("_csrf");
        return sent != null && req.session() != null
                && MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8), req.session().csrf().getBytes(StandardCharsets.UTF_8));
    }

    private Response serveStatic(String name) throws IOException {
        if (name.contains("..") || name.contains("\\") || name.isEmpty()) return Response.text(404, "No encontrado");
        byte[] data = staticCache.get(name);
        if (data == null) {
            try (InputStream in = WebServer.class.getResourceAsStream("/static/" + name)) {
                if (in == null) return Response.text(404, "No encontrado");
                data = in.readAllBytes();
            }
            staticCache.put(name, data);
        }
        String type = name.endsWith(".css") ? "text/css; charset=utf-8"
                : name.endsWith(".svg") ? "image/svg+xml"
                : name.endsWith(".png") ? "image/png"
                : name.endsWith(".ico") ? "image/x-icon" : "application/octet-stream";
        return Response.bytes(type, data).header("Cache-Control", "public, max-age=86400");
    }

    private void write(HttpExchange ex, Request req, Response res) throws IOException {
        var h = ex.getResponseHeaders();
        if (res.contentType() != null) h.set("Content-Type", res.contentType());
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        h.set("Referrer-Policy", "strict-origin-when-cross-origin");
        h.set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        if (res.contentType() != null && res.contentType().startsWith("text/html")) {
            h.set("Content-Security-Policy", CSP);
            h.set("Cache-Control", "no-store");
        }
        if (req.secure() || ctx.config().forceSecureCookies()) h.set("Strict-Transport-Security", "max-age=31536000");
        res.headers().forEach(h::set);
        for (String c : res.cookies()) h.add("Set-Cookie", c);

        boolean head = "HEAD".equals(req.method());
        byte[] body = res.body();
        if (head || body.length == 0) {
            ex.sendResponseHeaders(res.status(), -1);
        } else {
            ex.sendResponseHeaders(res.status(), body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        }
    }

    /** Cookie de sesión con los atributos de seguridad adecuados. */
    public static String sessionCookie(Request req, String token, int maxAgeSeconds, boolean forceSecure) {
        StringBuilder c = new StringBuilder(SessionManager.COOKIE_NAME).append('=').append(token)
                .append("; Path=/; HttpOnly; SameSite=Lax; Max-Age=").append(maxAgeSeconds);
        if (req.secure() || forceSecure) c.append("; Secure");
        return c.toString();
    }
}
