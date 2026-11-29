package com.cinematch;

import com.cinematch.config.AppConfig;
import com.cinematch.data.DataSeeder;
import com.cinematch.data.Database;
import com.cinematch.security.SessionManager;
import com.cinematch.service.CatalogService;
import com.cinematch.service.PosterService;
import com.cinematch.service.RecommendationEngine;
import com.cinematch.service.UserService;
import com.cinematch.web.Router;
import com.cinematch.web.WebServer;
import com.cinematch.web.controller.AdminMoviesController;
import com.cinematch.web.controller.ApiController;
import com.cinematch.web.controller.AuthController;
import com.cinematch.web.controller.CatalogController;
import com.cinematch.web.controller.ModelController;
import com.cinematch.web.controller.StaffController;

import java.time.Duration;
import java.time.Instant;
import java.util.logging.Logger;

/**
 * Punto de entrada de CineMatch.
 * <p>En NetBeans: clic derecho sobre el proyecto → Run (o F6) y abrir http://localhost:8080</p>
 */
public final class App {

    private App() {
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tF %1$tT %4$-7s [%3$s] %5$s%6$s%n");
        Logger log = Logger.getLogger(App.class.getName());

        AppContext ctx = bootstrap(AppConfig.fromEnvironment());
        Router router = new Router();
        new AuthController(ctx).register(router);
        new CatalogController(ctx).register(router);
        new ModelController(ctx).register(router);
        new StaffController(ctx).register(router);
        new AdminMoviesController(ctx).register(router);
        new ApiController(ctx).register(router);

        WebServer server = new WebServer(ctx, router);
        server.start();
        ctx.posters().prefetchAsync();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Deteniendo CineMatch…");
            server.stop();
        }, "shutdown"));

        log.info("============================================================");
        log.info(" CineMatch listo en http://localhost:" + ctx.config().port());
        log.info(" Datos: " + ctx.config().dataDir());
        log.info(" Pósters TMDB: " + (ctx.config().tmdbEnabled() ? "activados" : "desactivados (se usan pósters generados)"));
        log.info("============================================================");
    }

    /** Construye todas las dependencias (también lo usan las pruebas). */
    public static AppContext bootstrap(AppConfig config) {
        Database db = new Database(config.dataDir());
        db.load();
        DataSeeder.seedUsersIfEmpty(db);
        db.setCommunity(DataSeeder.generateCommunity(db.movies()));
        SessionManager sessions = new SessionManager(Duration.ofHours(config.sessionHours()));
        CatalogService catalog = new CatalogService(db);
        return new AppContext(config, db, sessions, new UserService(db, sessions), catalog,
                new RecommendationEngine(db, catalog), new PosterService(config, db), Instant.now());
    }
}
