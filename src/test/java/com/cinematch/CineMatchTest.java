package com.cinematch;

import com.cinematch.config.AppConfig;
import com.cinematch.model.Movie;
import com.cinematch.model.Recommendation;
import com.cinematch.model.Role;
import com.cinematch.model.User;
import com.cinematch.security.PasswordHasher;
import com.cinematch.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de seguridad, permisos por rol y motor de recomendación. */
class CineMatchTest {

    private AppContext ctx;

    @BeforeEach
    void setUp() throws Exception {
        Path dir = Files.createTempDirectory("cinematch-test");
        System.setProperty("DATA_DIR", dir.toString());
        System.setProperty("POSTER_PREFETCH", "false");
        ctx = App.bootstrap(AppConfig.fromEnvironment());
    }

    private User user(String username) {
        return ctx.db().userByUsername(username).orElseThrow();
    }

    @Test
    void catalogHasAtLeast200Movies() {
        assertTrue(ctx.db().movieCount() >= 200, "El catálogo debe tener 200+ películas");
    }

    @Test
    void seedCreatesAllRoles() {
        for (Role r : Role.values())
            assertTrue(ctx.db().users().stream().anyMatch(u -> u.role() == r), "Falta un usuario con rol " + r);
    }

    @Test
    void passwordHashingIsSaltedAndVerifiable() {
        String a = PasswordHasher.hash("Secreta123");
        String b = PasswordHasher.hash("Secreta123");
        assertNotEquals(a, b, "Cada hash debe usar sal distinta");
        assertTrue(PasswordHasher.verify("Secreta123", a));
        assertFalse(PasswordHasher.verify("secreta123", a));
        assertTrue(PasswordHasher.validateStrength("corta") != null);
    }

    @Test
    void loginWorksWithSeedCredentialsAndRejectsWrongPassword() {
        assertTrue(ctx.users().login("admin", "Admin2026!").ok());
        assertTrue(ctx.users().login("supervisor", "Super2026!").ok());
        assertFalse(ctx.users().login("admin", "incorrecta").ok());
    }

    @Test
    void kidsProfileOnlyGetsAllAgesContent() {
        User kid = user("sofia");
        List<Recommendation> recs = ctx.recommender().recommendFor(kid, 40);
        assertFalse(recs.isEmpty());
        assertTrue(recs.stream().allMatch(r -> r.movie().ageRating().minAge() <= 7));
    }

    @Test
    void recommendationsExcludeAlreadyWatchedOrRated() {
        User lucia = user("lucia");
        Set<Integer> seen = ctx.db().ratingsOf(lucia.id()).keySet();
        List<Recommendation> recs = ctx.recommender().recommendFor(lucia, 50);
        assertTrue(recs.stream().noneMatch(r -> seen.contains(r.movie().id())));
    }

    @Test
    void recommendationsFollowTaste() {
        User lucia = user("lucia"); // le gusta la ciencia ficción
        long scifi = ctx.recommender().recommendFor(lucia, 10).stream()
                .filter(r -> r.movie().hasGenre("Ciencia ficción") || r.movie().hasGenre("Fantasía")).count();
        assertTrue(scifi >= 5, "Se esperaban mayormente títulos de ciencia ficción/fantasía, hubo " + scifi);
    }

    @Test
    void standardPlanCannotPlayPremieres() {
        Movie premiere = ctx.db().movies().stream().filter(Movie::isPremiere)
                .filter(m -> m.ageRating().minAge() <= 13).findFirst().orElseThrow();
        assertFalse(ctx.catalog().canPlay(user("carlos"), premiere));
        assertTrue(ctx.catalog().canPlay(user("lucia"), premiere));
    }

    @Test
    void supervisorCannotManageStaffButCanManageSubscribers() {
        User sup = user("supervisor");
        assertFalse(ctx.users().canManage(sup, user("admin")));
        assertTrue(ctx.users().canManage(sup, user("carlos")));
        assertFalse(ctx.users().canAssignRole(sup, Role.ADMIN));
        UserService.Result r = ctx.users().changeRole(sup, user("carlos").id(), Role.PREMIUM);
        assertTrue(r.ok());
        assertEquals(Role.PREMIUM, user("carlos").role());
    }

    @Test
    void j48ModelTrainsEvaluatesExplainsAndExposesTree() {
        User lucia = user("lucia");
        // elegir una película visible para lucia para probar la explicación personalizada
        Movie visible = ctx.db().movies().stream()
                .filter(m -> ctx.catalog().canView(lucia, m))
                .findFirst().orElseThrow();

        assertTrue(ctx.recommender().weka().isReady(),
                "El árbol J48 debe entrenarse con la comunidad sintética sembrada");

        var eval = ctx.recommender().modelEvaluation();
        assertTrue(eval.isPresent(), "Debe existir la evaluación de validación cruzada");
        assertTrue(eval.get().trainingInstances() >= 30);
        assertTrue(eval.get().accuracyPct() >= 0.0 && eval.get().accuracyPct() <= 100.0);

        var insight = ctx.recommender().weka().insightFor(lucia, visible);
        assertTrue(insight.isPresent(), "insightFor debe explicar la predicción cuando el modelo está entrenado");
        assertTrue(insight.get().probability() >= 0.0 && insight.get().probability() <= 1.0);
        assertFalse(insight.get().explanation().isBlank());
        assertFalse(insight.get().features().isEmpty(), "Deben exponerse los atributos leídos por el árbol");

        assertTrue(ctx.recommender().weka().treeText().isPresent(), "El texto del árbol debe estar disponible");
    }

    @Test
    void lastAdminCannotBeDeleted() {
        User admin = user("admin");
        assertFalse(ctx.users().delete(admin, admin.id()).ok());
    }

    @Test
    void legacyUsersTsvIsAccepted() throws Exception {
        Path legacyDir = Files.createTempDirectory("cinematch-legacy");
        String hash = PasswordHasher.hash("Admin2026!");
        String legacyTsv = "# id\tusuario\tnombre\temail\trol\thash\tactivo\tgeneros\tcreado\tultimo_acceso\n"
                + "u-admin-1\tadmin\tAdministrador Legacy\tadmin@cinematch.pe\tADMIN\t"
                + hash + "\ttrue\tCiencia ficción,Drama\t2026-11-23T13:58:46Z\t\n";
        Files.writeString(legacyDir.resolve("users.tsv"), legacyTsv, java.nio.charset.StandardCharsets.UTF_8);

        System.setProperty("DATA_DIR", legacyDir.toString());
        System.setProperty("POSTER_PREFETCH", "false");
        AppContext legacyCtx = App.bootstrap(AppConfig.fromEnvironment());

        UserService.Result res = legacyCtx.users().login("admin", "Admin2026!");
        assertTrue(res.ok(), "Debe permitir iniciar sesión con users.tsv en formato legacy");
        assertTrue(res.user().active());
        assertTrue(res.user().favoriteGenres().contains("Ciencia ficción"));
        assertTrue(res.user().favoriteGenres().contains("Drama"));
    }
}
