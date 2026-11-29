package com.cinematch.web.controller;

import com.cinematch.AppContext;
import com.cinematch.data.DataSeeder;
import com.cinematch.model.Role;
import com.cinematch.model.User;
import com.cinematch.security.SessionManager.Session;
import com.cinematch.service.UserService;
import com.cinematch.web.Html;
import com.cinematch.web.Request;
import com.cinematch.web.Response;
import com.cinematch.web.Router;
import com.cinematch.web.WebServer;

import static com.cinematch.web.Html.esc;

/** Inicio de sesión, registro y cierre de sesión. */
public final class AuthController {

    private final AppContext ctx;
    private final boolean demoMode;

    public AuthController(AppContext ctx) {
        this.ctx = ctx;
        String v = System.getenv("DEMO_MODE");
        this.demoMode = v == null || v.isBlank() || Boolean.parseBoolean(v);
    }

    public void register(Router r) {
        r.publicGet("/login", this::loginForm);
        r.publicPost("/login", this::login);
        r.publicGet("/registro", this::registerForm);
        r.publicPost("/registro", this::doRegister);
        r.post("/logout", this::logout);
    }

    private Response loginForm(Request req) {
        if (req.user() != null) return Response.redirect("/");
        return Response.html(loginPage(req.query("next"), req.query("usuario"), null));
    }

    private Response login(Request req) {
        String username = req.form("usuario", "");
        String next = req.form("next", "");
        UserService.Result res = ctx.users().login(username, req.form("password", ""));
        if (!res.ok()) return Response.html(401, loginPage(next, username, res.error()));
        return startSession(req, res.user(), next, "¡Hola, " + res.user().displayName() + "!");
    }

    private Response startSession(Request req, User u, String next, String welcome) {
        if (req.session() != null) ctx.sessions().invalidate(req.session().token()); // evita fijación de sesión
        Session s = ctx.sessions().create(u.id());
        s.flash(welcome);
        String target = safeNext(next);
        if (target == null) {
            boolean newbie = u.role().isSubscriber() && u.favoriteGenres().isEmpty() && ctx.db().ratingsOf(u.id()).isEmpty();
            target = newbie ? "/bienvenida" : u.role().isStaff() ? "/panel" : "/";
        }
        return Response.redirect(target)
                .cookie(WebServer.sessionCookie(req, s.token(), ctx.sessions().ttlSeconds(), ctx.config().forceSecureCookies()));
    }

    private Response logout(Request req) {
        if (req.session() != null) ctx.sessions().invalidate(req.session().token());
        ctx.db().log(req.user().username(), "LOGOUT", "Cerró sesión");
        return Response.redirect("/login")
                .cookie(WebServer.sessionCookie(req, "", 0, ctx.config().forceSecureCookies()));
    }

    private Response registerForm(Request req) {
        if (req.user() != null) return Response.redirect("/");
        return Response.html(registerPage(null, "", "", ""));
    }

    private Response doRegister(Request req) {
        String user = req.form("usuario", ""), name = req.form("nombre", ""), email = req.form("email", "");
        UserService.Result res = ctx.users().register(user, name, email, req.form("password", ""), req.form("confirmar", ""));
        if (!res.ok()) return Response.html(400, registerPage(res.error(), user, name, email));
        return startSession(req, res.user(), "/bienvenida", "Cuenta creada. ¡Bienvenido a CineMatch!");
    }

    /** Solo se permiten redirecciones internas (evita open redirect). */
    private static String safeNext(String next) {
        if (next == null || next.isBlank() || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/\\")
                || next.equals("/login") || next.equals("/registro")) return null;
        return next;
    }

    // ================================================================ vistas

    private String loginPage(String next, String username, String error) {
        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"auth-card\"><h1>Iniciar sesión</h1>");
        if (error != null) sb.append("<div class=\"alert\">").append(esc(error)).append("</div>");
        sb.append("<form method=\"post\" action=\"/login\" class=\"form\">")
                .append("<input type=\"hidden\" name=\"next\" value=\"").append(esc(next)).append("\">")
                .append("<label>Usuario o correo<input name=\"usuario\" autocomplete=\"username\" required autofocus value=\"").append(esc(username)).append("\"></label>")
                .append("<label>Contraseña<input type=\"password\" name=\"password\" autocomplete=\"current-password\" required></label>")
                .append("<button class=\"btn btn-primary btn-block\" type=\"submit\">Ingresar</button></form>")
                .append("<p class=\"muted\">¿Nuevo en CineMatch? <a href=\"/registro\">Crea tu cuenta</a>.</p>");
        if (demoMode) {
            sb.append("<details class=\"demo\"><summary>Cuentas de demostración</summary><table class=\"table compact\"><thead><tr><th>Rol</th><th>Usuario</th><th>Contraseña</th></tr></thead><tbody>");
            for (DataSeeder.SeedUser s : DataSeeder.SEED_USERS) {
                boolean overridden = System.getenv(s.passwordEnv()) != null && !System.getenv(s.passwordEnv()).isBlank();
                sb.append("<tr><td><span class=\"badge role-").append(s.role().name().toLowerCase()).append("\">").append(esc(s.role().label()))
                        .append("</span></td><td><code>").append(esc(s.username())).append("</code></td><td><code>")
                        .append(overridden ? "(configurada en el servidor)" : esc(s.defaultPassword())).append("</code></td></tr>");
            }
            sb.append("</tbody></table><p class=\"muted small\">Desactiva este recuadro en producción con <code>DEMO_MODE=false</code>.</p></details>");
        }
        sb.append("</div>");
        return Html.authPage("Iniciar sesión", sb.toString());
    }

    private String registerPage(String error, String user, String name, String email) {
        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"auth-card\"><h1>Crear cuenta</h1><p class=\"muted\">Las cuentas nuevas son <strong>")
                .append(Role.ESTANDAR.label()).append("</strong>. Un administrador puede cambiar tu plan.</p>");
        if (error != null) sb.append("<div class=\"alert\">").append(esc(error)).append("</div>");
        sb.append("<form method=\"post\" action=\"/registro\" class=\"form\">")
                .append("<label>Nombre completo<input name=\"nombre\" required maxlength=\"60\" value=\"").append(esc(name)).append("\"></label>")
                .append("<label>Usuario<input name=\"usuario\" required pattern=\"[a-zA-Z0-9._\\-]{3,30}\" autocomplete=\"username\" value=\"").append(esc(user)).append("\"></label>")
                .append("<label>Correo electrónico<input type=\"email\" name=\"email\" required value=\"").append(esc(email)).append("\"></label>")
                .append("<label>Contraseña<input type=\"password\" name=\"password\" required minlength=\"8\" autocomplete=\"new-password\"></label>")
                .append("<label>Confirmar contraseña<input type=\"password\" name=\"confirmar\" required minlength=\"8\" autocomplete=\"new-password\"></label>")
                .append("<p class=\"muted small\">Mínimo 8 caracteres, con letras y números.</p>")
                .append("<button class=\"btn btn-primary btn-block\" type=\"submit\">Crear cuenta</button></form>")
                .append("<p class=\"muted\">¿Ya tienes cuenta? <a href=\"/login\">Inicia sesión</a>.</p></div>");
        return Html.authPage("Crear cuenta", sb.toString());
    }
}
