package com.cinematch.data;

import com.cinematch.config.AppConfig;
import com.cinematch.model.AgeRating;
import com.cinematch.model.Movie;
import com.cinematch.model.Role;
import com.cinematch.model.User;
import com.cinematch.security.PasswordHasher;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Catálogo semilla y cuentas iniciales de CineMatch.
 *
 * <p>El catálogo contiene <b>277 películas reales</b> (título en español, título original para
 * buscar el póster en TMDB, año, géneros, dirección, clasificación por edad, duración y una
 * sinopsis breve). Los datos se escriben en UTF-8 a través de {@link Database}.</p>
 *
 * <p>Las cuentas iniciales documentadas en GUIA_DESPLIEGUE.md se crean únicamente la primera vez
 * (cuando {@code users.tsv} no existe). Las contraseñas se pueden sobrescribir con las variables
 * ADMIN_PASSWORD, SUPERVISOR_PASSWORD, PREMIUM_PASSWORD, ESTANDAR_PASSWORD e INFANTIL_PASSWORD.</p>
 *
 * <p>{@link #generateCommunity(List)} crea calificaciones sintéticas de 64 "usuarios comunidad"
 * (8 arquétipos de gusto × 8 usuarios). Se generan de forma determinista y solo viven en memoria;
 * alimentan el filtrado colaborativo y el árbol J48 sin escribir en disco.</p>
 */
public final class DataSeeder {

    private static final Logger LOG = Logger.getLogger(DataSeeder.class.getName());

    private DataSeeder() {
    }

    /** Cuenta semilla documentada públicamente en la guía de despliegue. */
    public record SeedUser(String username, String displayName, String email, Role role,
                           String defaultPassword, String passwordEnv, Set<String> favoriteGenres) {
    }

    public static final List<SeedUser> SEED_USERS = List.of(
            new SeedUser("admin", "Administrador", "admin@cinematch.pe", Role.ADMIN,
                    "Admin2026!", "ADMIN_PASSWORD", Set.of("Drama", "Crimen")),
            new SeedUser("supervisor", "Supervisor", "supervisor@cinematch.pe", Role.SUPERVISOR,
                    "Super2026!", "SUPERVISOR_PASSWORD", Set.of("Drama", "Documental")),
            new SeedUser("lucia", "Lucía Fernández", "lucia@cinematch.pe", Role.PREMIUM,
                    "Lucia2026!", "PREMIUM_PASSWORD", new LinkedHashSet<>(List.of("Ciencia ficción", "Fantasía"))),
            new SeedUser("carlos", "Carlos Ramírez", "carlos@cinematch.pe", Role.ESTANDAR,
                    "Carlos2026!", "ESTANDAR_PASSWORD", new LinkedHashSet<>(List.of("Comedia", "Drama"))),
            new SeedUser("sofia", "Sofía Ramírez", "sofia@cinematch.pe", Role.INFANTIL,
                    "Sofia2026!", "INFANTIL_PASSWORD", new LinkedHashSet<>(List.of("Animación", "Familia"))));

    /**
     * Crea el catálogo si está vacío y las cuentas si no existen.
     * (Conserva el nombre que usaba la versión original de la app en el arranque.)
     */
    public static void seedUsersIfEmpty(Database db) {
        seedCatalogIfEmpty(db);
        if (!db.users().isEmpty()) {
            LOG.info("Usuarios existentes; no se crea la semilla otra vez.");
            return;
        }
        for (SeedUser s : SEED_USERS) {
            String password = AppConfig.seedPassword(s.passwordEnv(), s.defaultPassword());
            User u = new User(UUID.randomUUID().toString(), s.username(), s.displayName(), s.email(), s.role(),
                    PasswordHasher.hash(password), true, s.favoriteGenres(), Instant.now(), null);
            db.saveUser(u);
        }
        seedSampleRatings(db);
        db.log("sistema", "SEMILLA", "Usuarios iniciales creados (Administrador, Supervisor, Premium, Estándar, Infantil)");
    }

    /** Calificaciones de ejemplo: la comunidad real arranca con gusto conocido para lucia, carlos y sofia. */
    private static void seedSampleRatings(Database db) {
        Map<String, User> byName = new LinkedHashMap<>();
        for (User u : db.users()) byName.put(u.username(), u);
        Map<String, Integer> idByOriginal = new LinkedHashMap<>();
        for (Movie m : db.movies()) idByOriginal.putIfAbsent(m.originalTitle(), m.id());

        String[][] samples = {
                // Lucía (Premium): le gusta la ciencia ficción
                {"lucia", "Inception", "5"}, {"lucia", "Interstellar", "5"},
                {"lucia", "The Empire Strikes Back", "5"}, {"lucia", "Blade Runner", "4"},
                {"lucia", "The Fifth Element", "4"},
                // Carlos (Estándar): comedia y drama
                {"carlos", "Forrest Gump", "5"}, {"carlos", "La vita è bella", "5"}, {"carlos", "The Big Lebowski", "4"},
                // Sofía (Infantil): familiar y animación
                {"sofia", "Toy Story", "5"}, {"sofia", "Coco", "5"}};
        for (String[] s : samples) {
            User u = byName.get(s[0]);
            Integer movieId = idByOriginal.get(s[1]);
            if (u != null && movieId != null) db.rate(u.id(), movieId, Integer.parseInt(s[2]));
        }
    }

    private static void seedCatalogIfEmpty(Database db) {
        if (db.movieCount() > 0) return;
        List<Movie> catalog = catalog();
        for (Movie m : catalog) db.saveMovie(m);
        db.log("sistema", "SEMILLA", "Catálogo inicial creado (" + catalog.size() + " películas)");
        LOG.info(() -> "Catálogo semilla creado: " + catalog.size() + " películas");
    }

    /**
     * Comunidad sintética determinista: 8 arquétipos × 8 usuarios (com-01..com-64),
     * del orden de 30–45 calificaciones cada uno, sesgadas a los géneros preferidos del arquétipo.
     * Misma semilla aleatoria en cada arranque ⇒ mismo resultado siempre.
     */
    public static Map<String, Map<Integer, Integer>> generateCommunity(List<Movie> movies) {
        Map<String, Map<Integer, Integer>> community = new LinkedHashMap<>();
        if (movies == null || movies.isEmpty()) return community;

        String[][] archetypes = {
                {"Ciencia ficción", "Fantasía", "Aventura"},
                {"Romance", "Drama", "Comedia"},
                {"Animación", "Familia", "Fantasía"},
                {"Terror", "Suspense", "Misterio"},
                {"Acción", "Crimen", "Guerra"},
                {"Drama", "Historia", "Guerra"},
                {"Comedia", "Musical", "Romance"},
                {"Documental", "Deportes", "Historia"}
        };

        Random rng = new Random(20261129L);
        List<Movie> preferred;
        List<Movie> rest;

        for (int a = 0; a < archetypes.length; a++) {
            Set<String> preferredGenres = new LinkedHashSet<>(List.of(archetypes[a]));
            preferred = new ArrayList<>();
            rest = new ArrayList<>();
            for (Movie m : movies) {
                boolean match = m.genres().stream().anyMatch(preferredGenres::contains);
                (match ? preferred : rest).add(m);
            }
            if (preferred.isEmpty()) preferred = new ArrayList<>(movies);

            for (int u = 1; u <= 8; u++) {
                String uid = "com-" + String.format("%02d", a * 8 + u);
                Map<Integer, Integer> row = new LinkedHashMap<>();
                int target = 30 + rng.nextInt(16); // 30..45
                for (int i = 0; i < target; i++) {
                    boolean fromPreferred = rng.nextDouble() < 0.75 && !preferred.isEmpty();
                    List<Movie> pool = fromPreferred ? preferred : (rest.isEmpty() ? preferred : rest);
                    Movie m = pool.get(rng.nextInt(pool.size()));
                    if (row.containsKey(m.id())) continue;
                    int stars;
                    if (fromPreferred) {
                        double r = rng.nextDouble();
                        stars = r < 0.45 ? 5 : r < 0.80 ? 4 : r < 0.95 ? 3 : 2;
                    } else {
                        double r = rng.nextDouble();
                        stars = r < 0.10 ? 5 : r < 0.35 ? 4 : r < 0.70 ? 3 : r < 0.90 ? 2 : 1;
                    }
                    row.put(m.id(), stars);
                }
                community.put(uid, row);
            }
        }
        return community;
    }

    // ================================================================ catálogo semilla

    private static Movie m(int id, String title, String originalTitle, int year, String genres,
                           String director, AgeRating age, int minutes, String description) {
        return new Movie(id, title, originalTitle, year, List.of(genres.split(",")),
                director, age, minutes, description, "");
    }

    /** Las 240 películas del catálogo inicial (título ES, título original, año, géneros, dirección, clasificación, duración, sinopsis). */
    private static List<Movie> catalog() {
        List<Movie> c = new ArrayList<>(240);

        // ---- Ciencia ficción y fantasía
        c.add(m(1, "2001: Odisea del espacio", "2001: A Space Odyssey", 1968, "Ciencia ficción", "Stanley Kubrick", AgeRating.MAS13, 149, "Un monolito extraterrestre guía la evolución humana y el viaje de la nave Discovery hacia Júpiter."));
        c.add(m(2, "La guerra de las galaxias", "Star Wars", 1977, "Ciencia ficción,Aventura,Fantasía", "George Lucas", AgeRating.MAS13, 121, "Luke Skywalker se une a la Alianza Rebelde para destruir la Estrella de la Muerte del Imperio."));
        c.add(m(3, "El imperio contraataca", "The Empire Strikes Back", 1980, "Ciencia ficción,Aventura,Fantasía", "Irvin Kershner", AgeRating.MAS13, 124, "Los rebeldes huyen del Imperio; Luke entrena con Yoda mientras Vader le revela su origen."));
        c.add(m(4, "El retorno del jedi", "Return of the Jedi", 1983, "Ciencia ficción,Aventura,Fantasía", "Richard Marquand", AgeRating.MAS13, 131, "La Alianza Rebelde planea la destrucción de la segunda Estrella de la Muerte y el rescate de Han Solo."));
        c.add(m(5, "Encuentros en la tercera fase", "Close Encounters of the Third Kind", 1977, "Ciencia ficción,Misterio", "Steven Spielberg", AgeRating.MAS13, 132, "Un hombre siente una atracción mortal por una montaña donde los extraterrestres harán contacto."));
        c.add(m(6, "Blade Runner", "Blade Runner", 1982, "Ciencia ficción,Suspense", "Ridley Scott", AgeRating.MAS16, 117, "Un detective debe identificar y retirar replicantes Nexus-6 que se hicieron pasar por humanos en Los Ángeles 2019."));
        c.add(m(7, "De vuelta al futuro", "Back to the Future", 1985, "Ciencia ficción,Comedia,Aventura", "Robert Zemeckis", AgeRating.MAS13, 116, "Marty McFly viaja a 1955 en un DeLorean y pone en riesgo su propia existencia."));
        c.add(m(8, "E.T., el extraterrestre", "E.T. the Extra-Terrestrial", 1982, "Ciencia ficción,Familia,Fantasía", "Steven Spielberg", AgeRating.ATP, 115, "Un niño esconde en su casa a un extraterrestre varado y lo ayuda a llamar a casa."));
        c.add(m(9, "Terminator", "The Terminator", 1984, "Ciencia ficción,Acción,Suspense", "James Cameron", AgeRating.MAS18, 107, "Un cyborg asesino viaja al pasado para eliminar a la madre del futuro líder de la resistencia humana."));
        c.add(m(10, "Aliens: el regreso", "Aliens", 1986, "Ciencia ficción,Acción", "James Cameron", AgeRating.MAS18, 137, "Ripley vuelve a la luna LV-426 con marines y encuentra una colonia devastada por los xenomorfos."));
        c.add(m(11, "Parque Jurásico", "Jurassic Park", 1993, "Ciencia ficción,Aventura", "Steven Spielberg", AgeRating.MAS13, 127, "Un parque de dinosaurios clonados abre sus puertas y sus sistemas de seguridad fallan."));
        c.add(m(12, "El abismo", "The Abyss", 1989, "Ciencia ficción,Aventura", "James Cameron", AgeRating.MAS13, 146, "Una tripulación de rescate submarino descubre una inteligencia no humana en lo profundo del océano."));
        c.add(m(13, "Eduardo Manostijeras", "Edward Scissorhands", 1990, "Fantasía,Romance,Drama", "Tim Burton", AgeRating.MAS13, 105, "Un joven artificial con tijeras por manos descubre el mundo suburbano y sus crueldades."));
        c.add(m(14, "El quinto elemento", "The Fifth Element", 1997, "Ciencia ficción,Acción,Aventura", "Luc Besson", AgeRating.MAS13, 126, "Un taxista del futuro debe escoltas a Leeloo, la única capaz de salvar la Tierra del Mal Supremo."));
        c.add(m(15, "Hombres de negro", "Men in Black", 1997, "Ciencia ficción,Comedia,Acción", "Barry Sonnenfeld", AgeRating.MAS13, 98, "Dos agentes secretos custodian la Tierra de visitantes extraterrestres integrados en la sociedad."));
        c.add(m(16, "Contacto", "Contact", 1997, "Ciencia ficción,Drama", "Robert Zemeckis", AgeRating.MAS13, 150, "Una astrónoma recibe una señal extraterrestre y lucha por viajar al punto de origen."));
        c.add(m(17, "Matrix", "The Matrix", 1999, "Ciencia ficción,Acción", "The Wachowskis", AgeRating.MAS16, 136, "Un hacker descubre que la realidad es una simulación controlada por las máquinas."));
        c.add(m(18, "La amenaza fantasma", "Star Wars: Episode I – The Phantom Menace", 1999, "Ciencia ficción,Aventura,Fantasía", "George Lucas", AgeRating.ATP, 136, "Los Jedi Qui-Gon Jinn y Obi-Wan encuentran al pequeño Anakin Skywalker en Tatooine."));
        c.add(m(19, "Inteligencia artificial", "A.I. Artificial Intelligence", 2001, "Ciencia ficción,Drama", "Steven Spielberg", AgeRating.MAS13, 146, "Un niño robot programado para amar busca convertirse en un humano de verdad."));
        c.add(m(20, "El planeta de los simios", "Planet of the Apes", 2001, "Ciencia ficción,Aventura", "Tim Burton", AgeRating.MAS13, 119, "Un astronauta naufraga en un futuro donde los simios gobiernan el planeta."));
        c.add(m(21, "El informe de la minoría", "Minority Report", 2002, "Ciencia ficción,Suspense,Crimen", "Steven Spielberg", AgeRating.MAS16, 146, "Una unidad policial detiene crímenes antes de que ocurran; su jefe es acusado del próximo asesinato."));
        c.add(m(22, "El ataque de los clones", "Star Wars: Episode II – Attack of the Clones", 2002, "Ciencia ficción,Aventura,Fantasía", "George Lucas", AgeRating.MAS13, 142, "Anakin Skywalker y Obi-Wan investigan un atentado contra Padmé mientras se prepara un ejército clon."));
        c.add(m(23, "Yo, robot", "I, Robot", 2004, "Ciencia ficción,Acción,Suspense", "Alex Proyas", AgeRating.MAS13, 115, "Un detective desconfía de los robots tras la muerte de un científico en 2035."));
        c.add(m(24, "La venganza de los Sith", "Star Wars: Episode III – Revenge of the Sith", 2005, "Ciencia ficción,Aventura,Fantasía,Acción", "George Lucas", AgeRating.MAS13, 140, "Anakin Skywalker cae ante el Lado Oscuro y se convierte en Darth Vader."));
        c.add(m(25, "La guerra de los mundos", "War of the Worlds", 2005, "Ciencia ficción,Acción", "Steven Spielberg", AgeRating.MAS13, 116, "Un padre divorciado huye con sus hijos durante una invasión extraterrestre en Nueva Jersey."));
        c.add(m(26, "Soy leyenda", "I Am Legend", 2007, "Ciencia ficción,Drama,Suspense", "Francis Lawrence", AgeRating.MAS16, 101, "El último hombre en Nueva York resiste a mutantes sedientos tras un virus global."));
        c.add(m(27, "Señales", "Signs", 2002, "Ciencia ficción,Suspense,Misterio", "M. Night Shyamalan", AgeRating.MAS13, 106, "Un expastor descubre círculos de cultivo y la inminencia de una invasión alienígena."));
        c.add(m(28, "El truco final", "The Prestige", 2006, "Misterio,Drama,Ciencia ficción", "Christopher Nolan", AgeRating.MAS13, 130, "Dos magos rivales del Londres victoriano compiten por el mayor truco jamás creado."));
        c.add(m(29, "Origen", "Inception", 2010, "Ciencia ficción,Acción,Suspense", "Christopher Nolan", AgeRating.MAS16, 148, "Un ladrón especialista planta ideas en sueños ajenos para un último gran golpe."));
        c.add(m(30, "Interstellar", "Interstellar", 2014, "Ciencia ficción,Drama", "Christopher Nolan", AgeRating.MAS13, 169, "Una tripulación cruza un agujero de gusano en busca de un nuevo hogar para la humanidad."));
        c.add(m(31, "Ex Machina", "Ex Machina", 2014, "Ciencia ficción,Suspense,Drama", "Alex Garland", AgeRating.MAS18, 108, "Un programador evalúa la consciencia de una androide en un laboratorio aislado."));
        c.add(m(32, "Mad Max: Furia en la carretera", "Mad Max: Fury Road", 2015, "Ciencia ficción,Acción,Aventura", "George Miller", AgeRating.MAS18, 120, "Furiosa escapa con las esposas del tirano Immortan Joe por el desierto postapocalíptico."));
        c.add(m(33, "El despertar de la fuerza", "Star Wars: The Force Awakens", 2015, "Ciencia ficción,Aventura,Fantasía", "J.J. Abrams", AgeRating.MAS13, 138, "Una chatarrera de Jakku descubre un droide con el mapa a Luke Skywalker."));
        c.add(m(34, "Blade Runner 2049", "Blade Runner 2049", 2017, "Ciencia ficción,Suspense,Drama", "Denis Villeneuve", AgeRating.MAS18, 164, "Un blade runner descubre un secreto que podría colapsar a la sociedad y busca a Rick Deckard."));
        c.add(m(35, "Dune", "Dune", 2021, "Ciencia ficción,Aventura", "Denis Villeneuve", AgeRating.MAS16, 155, "Paul Atreides sobrevive a la traición de los Harkonnen en el desierto de Arrakis."));
        c.add(m(36, "Dune: Parte dos", "Dune: Part Two", 2024, "Ciencia ficción,Aventura,Acción", "Denis Villeneuve", AgeRating.MAS16, 166, "Paul se une a los Fremen y desata una guerra de venganza en Arrakis."));
        c.add(m(37, "Primer contacto", "Arrival", 2016, "Ciencia ficción,Drama,Misterio", "Denis Villeneuve", AgeRating.MAS13, 116, "Una lingüista aprende el lenguaje de alienígenas para evitar una guerra mundial."));
        c.add(m(38, "Ella", "Her", 2013, "Ciencia ficción,Romance,Drama", "Spike Jonze", AgeRating.MAS16, 126, "Un escritor se enamora del sistema operativo inteligente de su computadora."));
        c.add(m(39, "Lucy", "Lucy", 2014, "Ciencia ficción,Acción", "Luc Besson", AgeRating.MAS16, 90, "Una mujer absorbe accidentalmente una droga que despierta el 100% de su cerebro."));
        c.add(m(40, "Maze Runner: Correr o morir", "The Maze Runner", 2014, "Ciencia ficción,Aventura,Suspense", "Wes Ball", AgeRating.MAS13, 113, "Adolescentes atrapados en un laberinto gigante con un griever acechando cada noche."));
        c.add(m(41, "Los juegos del hambre", "The Hunger Games", 2012, "Ciencia ficción,Aventura,Acción", "Gary Ross", AgeRating.MAS13, 142, "Katniss Everdeen se ofrece como tributo para salvar a su hermana en un combate televisado."));
        c.add(m(42, "Divergente", "Divergent", 2014, "Ciencia ficción,Acción,Aventura", "Neil Burger", AgeRating.MAS13, 139, "En una Chicago distópica, Tris no encaja en ninguna facción social."));
        c.add(m(43, "Star Trek", "Star Trek", 2009, "Ciencia ficción,Aventura,Acción", "J.J. Abrams", AgeRating.MAS13, 127, "El joven Kirk conoce a Spock y ayuda a salvar el Enterprise de Nero."));
        c.add(m(44, "Avatar", "Avatar", 2009, "Ciencia ficción,Aventura,Fantasía", "James Cameron", AgeRating.MAS13, 162, "Un marine encarna un cuerpo na'vi en Pandora y elige entre dos mundos."));
        c.add(m(45, "El señor de los anillos: La comunidad del anillo", "The Lord of the Rings: The Fellowship of the Ring", 2001, "Fantasía,Aventura,Acción", "Peter Jackson", AgeRating.MAS13, 178, "Frodo emprende la destrucción del Anillo Único con la Comunidad en Tierra Media."));
        c.add(m(46, "El señor de los anillos: Las dos torres", "The Lord of the Rings: The Two Towers", 2002, "Fantasía,Aventura,Acción", "Peter Jackson", AgeRating.MAS13, 179, "La Comunidad se divide; los Uruk-hai secuestran a Merry y Pippin camino a Isengard."));
        c.add(m(47, "El señor de los anillos: El retorno del rey", "The Lord of the Rings: The Return of the King", 2003, "Fantasía,Aventura,Acción", "Peter Jackson", AgeRating.MAS13, 201, "Aragorn asume el trono de Gondor mientras Frodo se acerca al Monte del Destino."));
        c.add(m(48, "El hobbit: Un viaje inesperado", "The Hobbit: An Unexpected Journey", 2012, "Fantasía,Aventura", "Peter Jackson", AgeRating.MAS7, 169, "Bilbo Bolsón se une a trece enanos y un mago para recuperar Erebor del dragón Smaug."));
        c.add(m(49, "El hobbit: La batalla de los cinco ejércitos", "The Hobbit: The Battle of the Five Armies", 2014, "Fantasía,Aventura,Acción", "Peter Jackson", AgeRating.MAS13, 144, "Thorin reclama Erebor y la batalla por el tesoro estalla sobre los Hombres y los Elfos."));
        c.add(m(50, "Harry Potter y la piedra filosofal", "Harry Potter and the Sorcerer's Stone", 2001, "Fantasía,Aventura,Familia", "Chris Columbus", AgeRating.MAS7, 152, "Harry descubre que es un mago y estudia su primer año en Hogwarts."));
        c.add(m(51, "Harry Potter y el prisionero de Azkaban", "Harry Potter and the Prisoner of Azkaban", 2004, "Fantasía,Aventura", "Alfonso Cuarón", AgeRating.MAS7, 142, "Sirius Black escapa de Azkaban y Harry descubre la verdad sobre su familia."));
        c.add(m(52, "Harry Potter y las Reliquias de la Muerte - Parte 2", "Harry Potter and the Deathly Hallows – Part 2", 2011, "Fantasía,Aventura,Acción", "David Yates", AgeRating.MAS13, 130, "Harry y sus amigos libran la batalla final en Hogwarts contra Voldemort."));
        c.add(m(53, "Animales fantásticos y dónde encontrarlos", "Fantastic Beasts and Where to Find Them", 2016, "Fantasía,Aventura", "David Yates", AgeRating.MAS7, 133, "Newt Scamander llega a Nueva York con una maleta llena de criaturas mágicas."));
        c.add(m(54, "Alicia en el país de las maravillas", "Alice in Wonderland", 2010, "Fantasía,Aventura,Familia", "Tim Burton", AgeRating.ATP, 108, "Alicia regresa al País de las Maravillas para enfrentar a la Reina Roja."));
        c.add(m(55, "Charlie y la fábrica de chocolate", "Charlie and the Chocolate Factory", 2005, "Fantasía,Familia,Musical", "Tim Burton", AgeRating.ATP, 115, "Charlie Bucket gana un pase dorado para la misteriosa fábrica de Willy Wonka."));
        c.add(m(56, "Las crónicas de Narnia: El león, la bruja y el ropero", "The Chronicles of Narnia: The Lion, the Witch and the Wardrobe", 2005, "Fantasía,Aventura,Familia", "Andrew Adamson", AgeRating.ATP, 143, "Cuatro hermanos descubren Narnia al cruzar un ropero y deberán vencer a la Bruja Blanca."));
        c.add(m(57, "Stardust", "Stardust", 2007, "Fantasía,Aventura,Romance", "Matthew Vaughn", AgeRating.MAS13, 127, "Un joven cruza el Muro para recuperar una estrella caída y hacerse merecedor del amor."));
        c.add(m(58, "La brújula dorada", "The Golden Compass", 2007, "Fantasía,Aventura", "Chris Weitz", AgeRating.MAS7, 113, "Lyra viaja al Ártico con un aletiómetro tras el secuestro de su amigo Roger."));
        c.add(m(59, "El gran Pez", "Big Fish", 2003, "Fantasía,Drama,Comedia", "Tim Burton", AgeRating.MAS13, 125, "Un hijo intenta reconciliarse con las historias fantásticas de su padre moribundo."));
        c.add(m(60, "Maléfica", "Maleficent", 2014, "Fantasía,Aventura,Familia", "Robert Stromberg", AgeRating.MAS7, 97, "La historia de la malvada de La bella durmiente: su amor traicionado y la maldición sobre Aurora."));
        c.add(m(118, "El laberinto del fauno", "Pan's Labyrinth", 2006, "Fantasía,Drama,Guerra,Terror", "Guillermo del Toro", AgeRating.MAS16, 118, "Oflia escapa a un mundo fantástico bajo la España franquista de 1944."));
        c.add(m(119, "La forma del agua", "The Shape of Water", 2017, "Fantasía,Romance,Drama,Ciencia ficción", "Guillermo del Toro", AgeRating.MAS16, 123, "Una limpiadora muda entabla amistad con una criatura anfibia en un laboratorio secreto."));
        c.add(m(120, "El espinazo del diablo", "The Devil's Backbone", 2001, "Fantasía,Drama,Terror", "Guillermo del Toro", AgeRating.MAS13, 106, "En un orfanato de la Guerra Civil española, un niño ve el fantasma de un compañero."));
        c.add(m(121, "Crimson Peak", "Crimson Peak", 2015, "Terror,Romance,Misterio", "Guillermo del Toro", AgeRating.MAS16, 119, "Una escritora descubre los oscuros secretos de la mansión a la que se mudó tras casarse."));
        c.add(m(122, "El orfanato", "El orfanato", 2007, "Terror,Misterio,Drama", "J.A. Bayona", AgeRating.MAS16, 106, "Una mujer regresa al orfanato de su infancia y su hijo desaparece."));
        c.add(m(123, "El chico y la garza", "The Boy and the Heron", 2023, "Animación,Fantasía,Familia,Drama", "Hayao Miyazaki", AgeRating.MAS13, 124, "Un niño atraviesa una torre hacia un mundo mágico tras la muerte de su madre."));

        // ---- Animación (la mayoría ATP / +7)
        c.add(m(61, "Toy Story", "Toy Story", 1995, "Animación,Familia,Comedia", "John Lasseter", AgeRating.ATP, 81, "Los juguetes de Andy cobran vida y Woody celos de Buzz Lightyear."));
        c.add(m(62, "Toy Story 2", "Toy Story 2", 1999, "Animación,Familia,Comedia,Aventura", "John Lasseter", AgeRating.ATP, 93, "Woody es robado por un coleccionista y sus juguetes planean el rescate."));
        c.add(m(63, "Toy Story 3", "Toy Story 3", 2010, "Animación,Familia,Comedia", "Lee Unkrich", AgeRating.ATP, 103, "Los juguetes de Andy parten hacia la guardería antes de que él se vaya a la universidad."));
        c.add(m(64, "Toy Story 4", "Toy Story 4", 2019, "Animación,Familia,Comedia", "Josh Cooley", AgeRating.ATP, 100, "Woody y la pandilla rescatan a un nuevo forky y conocen a la muppet Bo Peep."));
        c.add(m(65, "Buscando a Nemo", "Finding Nemo", 2003, "Animación,Familia,Aventura", "Andrew Stanton", AgeRating.ATP, 100, "Marlin cruza el océano para encontrar a su hijo Nemo, capturado por un dentista."));
        c.add(m(66, "Buscando a Dory", "Finding Dory", 2016, "Animación,Familia,Comedia", "Andrew Stanton, Angus MacLane", AgeRating.ATP, 97, "Dory debe encontrar a sus padres con la ayuda de Marlin y Nemo."));
        c.add(m(67, "Los Increíbles", "The Incredibles", 2004, "Animación,Familia,Acción,Aventura", "Brad Bird", AgeRating.MAS7, 115, "Una familia de superhéroes retirados vuelve a la acción contra el Síndrome."));
        c.add(m(68, "Los Increíbles 2", "Incredibles 2", 2018, "Animación,Familia,Acción,Aventura", "Brad Bird", AgeRating.MAS7, 118, "Elastigirl asume la misión pública mientras Mr. Increíble cuida a los niños."));
        c.add(m(69, "Monstruos, S.A.", "Monsters, Inc.", 2001, "Animación,Familia,Comedia", "Pete Docter", AgeRating.ATP, 92, "Los monstruos de Monstruópolis se alimentan de gritos; Sully y Mike cuidan de Boo."));
        c.add(m(70, "Intensamente", "Inside Out", 2015, "Animación,Familia,Comedia,Drama", "Pete Docter, Ronnie Del Carmen", AgeRating.ATP, 95, "Alegría y Tristeza viajan por la mente de Riley, una niña que se muda a San Francisco."));
        c.add(m(71, "Ratatouille", "Ratatouille", 2007, "Animación,Familia,Comedia", "Brad Bird", AgeRating.ATP, 111, "Un ratón con talento culinario sueña con ser chef en París."));
        c.add(m(72, "Wall-E", "WALL·E", 2008, "Animación,Familia,Ciencia ficción", "Andrew Stanton", AgeRating.ATP, 98, "El último robot compactador de basura en una Tierra abandonada encuentra el amor."));
        c.add(m(73, "Up", "Up", 2009, "Animación,Familia,Aventura,Comedia", "Pete Docter, Bob Peterson", AgeRating.ATP, 96, "Carl, un viudo octogenario, vuela su casa con globos hacia las cataratas del Paraíso."));
        c.add(m(74, "Coco", "Coco", 2017, "Animación,Familia,Musical,Fantasía", "Lee Unkrich, Adrián Molina", AgeRating.ATP, 105, "Miguel viaja al mundo de los muertos para desentrañar la historia de su familia mexicana."));
        c.add(m(75, "Encanto", "Encanto", 2021, "Animación,Familia,Musical", "Byron Howard, Jared Bush", AgeRating.ATP, 109, "En la mágica casa de los Madrigal, Mirabel no recibió ningún don sobrenatural."));
        c.add(m(76, "Soul", "Soul", 2020, "Animación,Familia,Comedia,Drama", "Pete Docter, Kemp Powers", AgeRating.ATP, 100, "Joe Gardner sueña con tocar jazz… hasta acabar en el Más Allá."));
        c.add(m(77, "El rey león", "The Lion King", 1994, "Animación,Familia,Drama,Musical", "Roger Allers, Rob Minkoff", AgeRating.ATP, 88, "Simba huye tras la muerte de su padre y regresa a reclamar el trono de las Tierras del Orgullo."));
        c.add(m(78, "El rey león (2019)", "The Lion King", 2019, "Aventura,Familia,Drama", "Jon Favreau", AgeRating.ATP, 118, "Remake fotorrealista del clásico de Disney sobre Simba, Scar y la Roca del Orgullo."));
        c.add(m(79, "La sirenita", "The Little Mermaid", 1989, "Animación,Familia,Musical,Fantasía", "John Musker, Ron Clements", AgeRating.ATP, 83, "Ariel, la sirena menor, cambia su voz por piernas para estar con el príncipe Eric."));
        c.add(m(80, "La Bella y la Bestia", "Beauty and the Beast", 1991, "Animación,Familia,Musical,Fantasía", "Gary Trousdale, Kirk Wise", AgeRating.ATP, 84, "Bella acepta ocupar el lugar de su padre en el castillo de la Bestia."));
        c.add(m(81, "Aladdín", "Aladdin", 1992, "Animación,Familia,Musical,Aventura", "John Musker, Ron Clements", AgeRating.ATP, 90, "Un ladrón con buen corazón encuentra una lámpara mágica en la cueva de las maravillas."));
        c.add(m(82, "El jorobado de Notre Dame", "The Hunchback of Notre Dame", 1996, "Animación,Familia,Musical,Drama", "Gary Trousdale, Kirk Wise", AgeRating.MAS7, 91, "Quasimodo sueña con pertenecer a un mundo que lo teme."));
        c.add(m(83, "Mulán", "Mulan", 1998, "Animación,Familia,Aventura,Musical", "Tony Bancroft, Barry Cook", AgeRating.ATP, 87, "Una joven china toma el lugar de su padre en el ejército."));
        c.add(m(84, "Frozen: El reino del hielo", "Frozen", 2013, "Animación,Familia,Musical,Fantasía", "Chris Buck, Jennifer Lee", AgeRating.ATP, 102, "Elsa huye a las montañas y Anna busca rescatar el reino con la ayuda de Kristoff."));
        c.add(m(85, "Frozen II", "Frozen II", 2019, "Animación,Familia,Musical,Fantasía,Aventura", "Chris Buck, Jennifer Lee", AgeRating.ATP, 103, "Anna y Elsa viajan al bosque encantado que rodea Arendelle para descubrir su origen."));
        c.add(m(86, "Shrek", "Shrek", 2001, "Animación,Familia,Comedia,Fantasía", "Andrew Adamson, Vicky Jenson", AgeRating.ATP, 90, "Un ogro verde rescata a una princesa ogra para recuperar su pantano."));
        c.add(m(87, "Shrek 2", "Shrek 2", 2004, "Animación,Familia,Comedia,Fantasía", "Andrew Adamson, Kelly Asbury, Conrad Vernon", AgeRating.ATP, 93, "Shrek y Fiona visitan a la familia real de Muy Muy Lejano."));
        c.add(m(88, "Shrek tercero", "Shrek the Third", 2007, "Animación,Familia,Comedia,Fantasía", "Raman Hui, Chris Miller", AgeRating.ATP, 93, "Shrek debe convertirse en rey mientras un príncipe sale de prisión para vengarse."));
        c.add(m(89, "Mi villano favorito", "Despicable Me", 2010, "Animación,Familia,Comedia", "Pierre Coffin, Chris Renaud", AgeRating.ATP, 96, "Gru, el supervillano, adopta a tres niñas y cuestiona sus planes de robar la Luna."));
        c.add(m(90, "Mi villano favorito 2", "Despicable Me 2", 2013, "Animación,Familia,Comedia", "Pierre Coffin, Chris Renaud", AgeRating.ATP, 97, "Gru y Lucy Wilde investigan un villano que convierte animales en muppets venenosos."));
        c.add(m(91, "Kung Fu Panda", "Kung Fu Panda", 2008, "Animación,Familia,Acción,Comedia,Aventura", "John Stevenson, Mark Osborne", AgeRating.ATP, 92, "Po, un panda torpe, es elegido Guerrero Dragón de la aldea."));
        c.add(m(92, "El viaje de Chihiro", "Spirited Away", 2001, "Animación,Fantasía,Familia,Aventura", "Hayao Miyazaki", AgeRating.ATP, 125, "Chihiro atrapada en un balneario de los espíritus debe trabajar para liberar a sus padres."));
        c.add(m(93, "El castillo ambulante", "Howl's Moving Castle", 2004, "Animación,Fantasía,Familia,Aventura", "Hayao Miyazaki", AgeRating.ATP, 119, "Sophie, convertida en anciana por una bruja, encuentra refugio en el castillo de Howl."));
        c.add(m(94, "Mi vecino Totoro", "My Neighbor Totoro", 1988, "Animación,Familia,Fantasía", "Hayao Miyazaki", AgeRating.ATP, 86, "Dos niñas descubren criaturas mágicas en el bosque detrás de su nueva casa."));
        c.add(m(95, "La princesa Mononoke", "Princess Mononoke", 1997, "Animación,Fantasía,Aventura,Acción", "Hayao Miyazaki", AgeRating.MAS7, 134, "Ashitaka defiende a los dioses del bosque de los hombres que lo talan para fundir hierro."));
        c.add(m(96, "Lorax: En busca de la trúfula perdida", "The Lorax", 2012, "Animación,Familia,Comedia,Aventura", "Chris Renaud", AgeRating.ATP, 86, "Un niño busca el último árbol trúfula en una ciudad sin árboles."));
        c.add(m(97, "Cómo entrenar a tu dragón", "How to Train Your Dragon", 2010, "Animación,Familia,Aventura,Fantasía,Acción", "Chris Sanders, Dean DeBlois", AgeRating.MAS7, 98, "Hiccup, el vikingo torpe, doma al dragón Furia Nocturna y desafía las costumbres de Berk."));
        c.add(m(98, "Cómo entrenar a tu dragón 2", "How to Train Your Dragon 2", 2014, "Animación,Familia,Aventura,Fantasía,Acción", "Dean DeBlois", AgeRating.MAS7, 102, "Hiccup descubre al verdadero jefe de los dragones y sus orígenes vikingos."));
        c.add(m(99, "Intensamente 2", "Inside Out 2", 2024, "Animación,Familia,Comedia,Drama", "Kelsey Mann", AgeRating.ATP, 96, "Riley cumple 13 años y Ansiedad toma el control de la consola de emociones."));
        c.add(m(100, "Zootopia", "Zootopia", 2016, "Animación,Familia,Comedia,Misterio", "Byron Howard, Rich Moore", AgeRating.ATP, 108, "Judy Hopps, la primera coneja policía de Zootopia, investiga desapariciones de depredadores."));

        // ---- Cine familiar de acción real
        c.add(m(101, "Mary Poppins", "Mary Poppins", 1964, "Familia,Musical,Fantasía", "Robert Stevenson", AgeRating.ATP, 139, "Una niñera mágica llega volando a la casa de los Banks en el Londres de 1910."));
        c.add(m(102, "Hook", "Hook", 1991, "Aventura,Fantasía,Familia,Comedia", "Steven Spielberg", AgeRating.ATP, 143, "Peter Pan adulto regresa al País de Nunca Jamás para rescatar a sus hijos del Capitán Garfio."));
        c.add(m(103, "Solo en casa", "Home Alone", 1990, "Comedia,Familia", "Chris Columbus", AgeRating.ATP, 103, "Kevin, olvidado en casa en Navidad, defiende la casa de dos ladrones."));
        c.add(m(104, "Mrs. Doubtfire", "Mrs. Doubtfire", 1993, "Comedia,Familia,Drama", "Chris Columbus", AgeRating.MAS7, 125, "Un padre divorciado se hace pasar por niñera británica para ver a sus hijos."));
        c.add(m(105, "Jumanji", "Jumanji", 1995, "Aventura,Fantasía,Familia", "Joe Johnston", AgeRating.MAS7, 104, "Un juego de mesa mágico libera la jungla dentro de la casa de los Parrish."));
        c.add(m(106, "Elf", "Elf", 2003, "Comedia,Familia,Fantasía", "Jon Favreau", AgeRating.ATP, 97, "Buddy, un humano criado por los elfos, viaja al Nueva York de verdad."));
        c.add(m(107, "Paddington", "Paddington", 2014, "Aventura,Comedia,Familia", "Paul King", AgeRating.ATP, 95, "Un oso de Perú con sombrero rojo llega a Londres en busca de un hogar."));
        c.add(m(108, "Paddington 2", "Paddington 2", 2017, "Aventura,Comedia,Familia", "Paul King", AgeRating.ATP, 103, "Paddington es incriminado por robar un pop-up book y cae en la cárcel."));
        c.add(m(109, "La historia interminable", "The NeverEnding Story", 1984, "Fantasía,Aventura,Familia", "Wolfgang Petersen", AgeRating.ATP, 102, "Bastián descubre un libro infinito y entra en el mundo de Fantasia."));
        c.add(m(110, "Chitty Chitty Bang Bang", "Chitty Chitty Bang Bang", 1968, "Familia,Musical,Fantasía,Aventura", "Ken Hughes", AgeRating.ATP, 144, "Un coche volador con hélice unirá a dos familias en una aventura loca."));
        c.add(m(111, "Pee-wee: Su gran aventura", "Pee-wee's Big Adventure", 1985, "Comedia,Aventura,Familia", "Tim Burton", AgeRating.MAS7, 87, "Pee-wee viaja por EE. UU. para recuperar su bicicleta roja."));
        c.add(m(112, "El mago de Oz", "The Wizard of Oz", 1939, "Fantasía,Musical,Familia,Aventura", "Victor Fleming", AgeRating.ATP, 102, "Dorothy es arrastrada por un tornado a la tierra de Oz y busca al Mago para volver a Kansas."));
        c.add(m(113, "Casper", "Casper", 1995, "Fantasía,Comedia,Familia", "Brad Silberling", AgeRating.MAS7, 101, "Un fantasma bueno busca convertirse en humano junto a una tímida chica."));
        c.add(m(114, "Un monstruo en casa", "Monster House", 2006, "Animación,Familia,Comedia,Terror", "Gil Kenan", AgeRating.MAS7, 91, "Niños del barrio descubren que la casa abandonada está viva."));

        c.add(m(115, "El calor de la noche", "In the Heat of the Night", 1967, "Crimen,Suspense,Misterio", "Norman Jewison", AgeRating.MAS13, 110, "Un policía de Filadelfia detenido en Misisipi se convierte en el único sospechoso de un asesinato."));
        c.add(m(116, "Un tranvía llamado Deseo", "A Streetcar Named Desire", 1951, "Drama", "Elia Kazan", AgeRating.MAS13, 125, "Blanche DuBois llega a Nueva Orleans y su fragilidad choca con la brutalidad de Stanley."));
        c.add(m(117, "El gatopardo", "The Leopard", 1963, "Drama,Historia", "Luchino Visconti", AgeRating.MAS7, 205, "Un aristócrata siciliano contempla el derrumbe de su clase durante el Risorgimento."));
        // ---- Crimen, suspenso, acción y thrillers
        c.add(m(124, "El padrino", "The Godfather", 1972, "Crimen,Drama", "Francis Ford Coppola", AgeRating.MAS18, 175, "La familia Corleone enfrenta guerras de honor tras el intento de asesinato contra Don Vito."));
        c.add(m(125, "El padrino II", "The Godfather Part II", 1974, "Crimen,Drama", "Francis Ford Coppola", AgeRating.MAS18, 202, "Michael Corleone expande el imperio familiar mientras se cuenta el ascenso de su padre."));
        c.add(m(126, "El padrino III", "The Godfather Part III", 1990, "Crimen,Drama", "Francis Ford Coppola", AgeRating.MAS18, 162, "Michael intenta llevar a la familia al mundo legítimo y redimir sus pecados."));
        c.add(m(127, "Taxi Driver", "Taxi Driver", 1976, "Crimen,Drama", "Martin Scorsese", AgeRating.MAS18, 113, "Un veterano de Vietnam con insomnio recorre Nueva York en taxi al borde de la locura."));
        c.add(m(128, "Toro salvaje", "Raging Bull", 1980, "Deportes,Drama", "Martin Scorsese", AgeRating.MAS18, 129, "El boxeador Jake La Motta asciende al título mundial y desciende al autoengaño."));
        c.add(m(129, "Casino", "Casino", 1995, "Crimen,Drama", "Martin Scorsese", AgeRating.MAS18, 178, "Sam 'Ace' Rothstein administra casinos en Las Vegas para la mafia de Chicago."));
        c.add(m(130, "Buenos muchachos", "Goodfellas", 1990, "Crimen,Drama", "Martin Scorsese", AgeRating.MAS18, 146, "Henry Hill crece obsesionado con el poder dentro de la familia criminal de Brooklyn."));
        c.add(m(131, "Infiltrados", "The Departed", 2006, "Crimen,Suspense,Drama", "Martin Scorsese", AgeRating.MAS18, 151, "Un policía encubierto y un topo de la mafia en la policía de Boston juegan al gato y al ratón."));
        c.add(m(132, "El irlandés", "The Irishman", 2019, "Crimen,Drama", "Martin Scorsese", AgeRating.MAS18, 209, "Un veterano de la Segunda Guerra Mundial narra su vida dentro del sindicato asesino de la mafia."));
        c.add(m(133, "Scarface", "Scarface", 1983, "Crimen,Drama", "Brian De Palma", AgeRating.MAS18, 170, "Tony Montana, un inmigrante cubano, construye un imperio de cocaína en Miami."));
        c.add(m(134, "Perros de reserva", "Reservoir Dogs", 1992, "Crimen,Suspense", "Quentin Tarantino", AgeRating.MAS18, 99, "Tras un asalto fallido a una joyería, seis criminales sospechan de un traidor."));
        c.add(m(135, "Tiempos violentos", "Pulp Fiction", 1994, "Crimen,Drama", "Quentin Tarantino", AgeRating.MAS18, 154, "Historias entrelazadas de criminales de Los Ángeles en un fin de semana caótico."));
        c.add(m(136, "Jackie Brown", "Jackie Brown", 1997, "Crimen,Drama", "Quentin Tarantino", AgeRating.MAS18, 154, "Una azafata contrabandista traza su propia jugada entre traficantes y policías."));
        c.add(m(137, "Kill Bill: Volumen 1", "Kill Bill: Volume 1", 2003, "Acción,Crimen", "Quentin Tarantino", AgeRating.MAS18, 111, "La Novia despierta de un coma y comienza su venganza contra el Escuadrón Asesino de la Víbora Mortal."));
        c.add(m(138, "Bastardos sin gloria", "Inglourious Basterds", 2009, "Guerra,Aventura,Drama", "Quentin Tarantino", AgeRating.MAS18, 153, "Un grupo de soldados judíos-estadounidenses aterroriza a los nazis en la Francia ocupada."));
        c.add(m(139, "Django sin cadenas", "Django Unchained", 2012, "Western,Acción,Drama", "Quentin Tarantino", AgeRating.MAS18, 165, "Un esclavo liberado cruza el Sur de EE. UU. para rescatar a su esposa de Candyland."));
        c.add(m(140, "Ocho hombres sin piedad", "12 Angry Men", 1957, "Drama,Crimen", "Sidney Lumet", AgeRating.MAS13, 96, "Doce jurados deliberan la culpabilidad de un adolescente acusado de matar a su padre."));
        c.add(m(141, "El golpe", "The Sting", 1973, "Crimen,Comedia", "George Roy Hill", AgeRating.MAS13, 129, "Dos estafadores de Chicago planean el gran golpe para vengar a un amigo asesinado."));
        c.add(m(142, "Atrapado por su pasado", "Carlito's Way", 1993, "Crimen,Drama,Suspense", "Brian De Palma", AgeRating.MAS18, 144, "Carlito Brigante intenta salir del crimen tras prisión, pero su pasado lo alcanza."));
        c.add(m(143, "El silencio de los inocentes", "The Silence of the Lambs", 1991, "Suspense,Crimen,Misterio", "Jonathan Demme", AgeRating.MAS18, 118, "La cadete Clarice Starling entrevista al caníbal Hannibal Lecter para atrapar a Buffalo Bill."));
        c.add(m(144, "Sospechosos habituales", "The Usual Suspects", 1995, "Crimen,Misterio,Suspense", "Bryan Singer", AgeRating.MAS18, 106, "Cinco criminales sospechosos son interrogados y un sobreviviente cuenta la historia."));
        c.add(m(145, "Se7en", "Se7en", 1995, "Crimen,Suspense,Misterio", "David Fincher", AgeRating.MAS18, 127, "Dos detectives cazan a un asesino serial que mata según los siete pecados capitales."));
        c.add(m(146, "El club de la pelea", "Fight Club", 1999, "Drama", "David Fincher", AgeRating.MAS18, 139, "Un insomne crea un club clandestino de lucha que se convierte en un movimiento anarquista."));
        c.add(m(147, "La red social", "The Social Network", 2010, "Drama", "David Fincher", AgeRating.MAS16, 120, "La creación de Facebook y las demandas que siguieron entre sus fundadores."));
        c.add(m(148, "Perdida", "Gone Girl", 2014, "Suspense,Misterio,Drama", "David Fincher", AgeRating.MAS18, 149, "Tras la desaparición de su esposa, un marido se convierte en el principal sospechoso mediático."));
        c.add(m(149, "Misión: Imposible", "Mission: Impossible", 1996, "Acción,Aventura,Suspense", "Brian De Palma", AgeRating.MAS13, 110, "Ethan Hunt es acusado del asesinato de su equipo IMF y debe limpiar su nombre."));
        c.add(m(150, "Misión: Imposible - Protocolo fantasma", "Mission: Impossible – Ghost Protocol", 2011, "Acción,Aventura,Suspense", "Brad Bird", AgeRating.MAS13, 133, "El IMF es disuelto tras un ataque nuclear; Hunt opera fuera de la ley."));
        c.add(m(151, "Misión: Imposible - Fallout", "Mission: Impossible – Fallout", 2018, "Acción,Aventura,Suspense", "Christopher McQuarrie", AgeRating.MAS13, 147, "Hunt busca recuperar plutonio robado mientras es perseguido por un sicario llamado el Lobo Blanco."));
        c.add(m(152, "Misión: Imposible - Sentencia mortal", "Mission: Impossible – Dead Reckoning Part One", 2023, "Acción,Aventura,Suspense", "Christopher McQuarrie", AgeRating.MAS13, 163, "Hunt y Benji persiguen la Llave y la Entidad, una IA fuera de control."));
        c.add(m(153, "Misión: Imposible - Sentencia final", "Mission: Impossible – The Final Reckoning", 2025, "Acción,Aventura,Suspense", "Christopher McQuarrie", AgeRating.MAS13, 169, "El enfrentamiento definitivo de Ethan Hunt contra la Entidad."));
        c.add(m(154, "John Wick", "John Wick", 2014, "Acción,Suspense,Crimen", "Chad Stahelski", AgeRating.MAS18, 101, "Un exsicario busca venganza tras el robo de su coche vintage y la muerte de su perro."));
        c.add(m(155, "John Wick: Capítulo 2", "John Wick: Chapter 2", 2017, "Acción,Suspense,Crimen", "Chad Stahelski", AgeRating.MAS18, 122, "Wick se ve obligado a cumplir una última deuda de sangre con la Alta Mesa."));
        c.add(m(156, "Rápidos y furiosos", "The Fast and the Furious", 2001, "Acción,Crimen", "Rob Cohen", AgeRating.MAS16, 106, "Un oficial encubierto se infiltra en carreras callejeras para atrapar a ladrones de carga."));
        c.add(m(157, "Rápidos y furiosos 7", "Furious 7", 2015, "Acción,Crimen", "James Wan", AgeRating.MAS13, 137, "Dom y sus amigos son cazados por un sicario despiadado tras la muerte de un jefe."));
        c.add(m(158, "Batman inicia", "Batman Begins", 2005, "Acción,Crimen,Drama", "Christopher Nolan", AgeRating.MAS13, 140, "Bruce Wayne entrena con la Liga de las Sombras y regresa a Gotham como Batman."));
        c.add(m(159, "Batman: El caballero de la noche", "The Dark Knight", 2008, "Acción,Crimen,Drama", "Christopher Nolan", AgeRating.MAS13, 152, "El Joker siembra el caos en Gotham y lleva a Batman al límite moral."));
        c.add(m(160, "El caballero de la noche asciende", "The Dark Knight Rises", 2012, "Acción,Crimen,Drama", "Christopher Nolan", AgeRating.MAS13, 165, "Ocho años después, Bane encarcela a Batman y Gotham cae en anarquía."));
        c.add(m(161, "Iron Man", "Iron Man", 2008, "Acción,Ciencia ficción,Aventura", "Jon Favreau", AgeRating.MAS13, 126, "Tony Stark, secuestrado, crea un traje de alta tecnología para escapar y cambia de bando."));
        c.add(m(162, "Vengadores: Endgame", "Avengers: Endgame", 2019, "Acción,Ciencia ficción,Aventura", "Anthony Russo, Joe Russo", AgeRating.MAS13, 181, "Los Vengadores viajan en el tiempo para revertir el chasquido de Thanos."));
        c.add(m(163, "Hombre araña", "Spider-Man", 2002, "Acción,Ciencia ficción,Aventura", "Sam Raimi", AgeRating.MAS13, 121, "Peter Parker es picado por una araña y descubre el peso del gran poder."));
        c.add(m(164, "Guardianes de la Galaxia", "Guardians of the Galaxy", 2014, "Acción,Ciencia ficción,Aventura,Comedia", "James Gunn", AgeRating.MAS13, 121, "Peter Quill y un grupo de parias cósmicos protegen un orbe misterioso."));
        c.add(m(165, "Logan", "Logan", 2017, "Acción,Drama,Ciencia ficción", "James Mangold", AgeRating.MAS18, 137, "Un Logan envejecido y herido protege a una niña con sus mismas habilidades."));
        c.add(m(166, "El fugitivo", "The Fugitive", 1993, "Acción,Suspense,Crimen", "Andrew Davis", AgeRating.MAS13, 130, "Un cirujano acusado del asesinato de su esposa huye para encontrar al verdadero culpable."));
        c.add(m(167, "Máximo riesgo", "The Rock", 1996, "Acción,Aventura,Suspense", "Michael Bay", AgeRating.MAS13, 136, "Un químico del FBI y un exmarine negocian con terroristas en Alcatraz."));
        c.add(m(168, "Duro de matar", "Die Hard", 1988, "Acción,Suspense", "John McTiernan", AgeRating.MAS18, 131, "El detective de Nueva York John McClane frustra un asalto terrorista en Nakatomi Plaza."));
        c.add(m(169, "Arma letal", "Lethal Weapon", 1987, "Acción,Crimen,Drama", "Richard Donner", AgeRating.MAS18, 110, "Un detective suicida y su veterano compañero investigan el narcotráfico en Los Ángeles."));
        c.add(m(170, "Rambo", "First Blood", 1982, "Acción,Aventura,Drama", "Ted Kotcheff", AgeRating.MAS18, 93, "Un veterano de Vietnam es perseguido por la policía de un pueblo del Pacífico."));
        c.add(m(171, "Top Gun", "Top Gun", 1986, "Acción,Drama,Deportes", "Tony Scott", AgeRating.MAS13, 110, "Maverick, el mejor piloto de caza de EE. UU., domina la escuela Top Gun."));
        c.add(m(172, "Top Gun: Maverick", "Top Gun: Maverick", 2022, "Acción,Drama", "Joseph Kosinski", AgeRating.MAS13, 130, "Maverick entrena a la próxima generación de pilotos para una misión suicida."));
        c.add(m(173, "Gladiador", "Gladiator", 2000, "Acción,Aventura,Drama,Historia", "Ridley Scott", AgeRating.MAS16, 155, "Máximo Décimo Meridio busca venganza contra el emperador Cómodo tras asesinar a su familia."));
        c.add(m(174, "Gladiador II", "Gladiator II", 2024, "Acción,Aventura,Historia", "Ridley Scott", AgeRating.MAS16, 148, "Lucio, el sobrino de Lucio Vero, regresa al Coliseo para vengar a Roma."));
        c.add(m(175, "Cruzada", "Kingdom of Heaven", 2005, "Aventura,Drama,Guerra,Historia", "Ridley Scott", AgeRating.MAS16, 144, "Un herrero francés viaja a Jerusalén durante las Cruzadas bajo el mando de Balduino IV."));
        c.add(m(176, "Black Hawk derribado", "Black Hawk Down", 2001, "Guerra,Acción,Drama", "Ridley Scott", AgeRating.MAS18, 144, "La batalla de Mogadiscio de 1993: una incursión estadounidense sale catastróficamente mal."));
        c.add(m(177, "La chaqueta metálica", "Full Metal Jacket", 1987, "Guerra,Drama", "Stanley Kubrick", AgeRating.MAS18, 116, "Un escuadrón de marines pasa por el brutal entrenamiento de Parris Island y la guerra en Vietnam."));
        c.add(m(178, "Platoon", "Platoon", 1986, "Guerra,Drama", "Oliver Stone", AgeRating.MAS18, 120, "Un joven soldado vive el infierno moral de un pelotón en la jungla vietnamita."));
        c.add(m(179, "Nacido el cuatro de julio", "Born on the Fourth of July", 1989, "Guerra,Drama", "Oliver Stone", AgeRating.MAS18, 145, "Ron Kovic regresa paralítico de Vietnam y se convierte en activista antibelicista."));
        c.add(m(180, "Apocalipsis ahora", "Apocalypse Now", 1979, "Guerra,Drama", "Francis Ford Coppola", AgeRating.MAS18, 153, "Willard remonta el río Nung en busca del coronel Kurtz, perdido en la locura."));
        c.add(m(181, "Salvar al soldado Ryan", "Saving Private Ryan", 1998, "Guerra,Drama,Acción", "Steven Spielberg", AgeRating.MAS18, 169, "Un pelotón cruza la Normandía ocupada para encontrar a un paracaidista desaparecido."));
        c.add(m(182, "La lista de Schindler", "Schindler's List", 1993, "Drama,Historia,Guerra", "Steven Spielberg", AgeRating.MAS18, 195, "Oskar Schindler salva a más de mil judíos empleándolos en sus fábricas durante el Holocausto."));
        c.add(m(183, "El pianista", "The Pianist", 2002, "Drama,Historia,Guerra", "Roman Polanski", AgeRating.MAS18, 150, "El pianista Władysław Szpilman sobrevive al gueto de Varsovia mientras Europa arde."));
        c.add(m(184, "Dunkerque", "Dunkirk", 2017, "Guerra,Acción,Drama,Historia", "Christopher Nolan", AgeRating.MAS13, 106, "La evacuación de Dunkerque en 1940 contada desde tierra, mar y aire."));

        // ---- Drama clásico, historia y romance
        c.add(m(185, "Casablanca", "Casablanca", 1942, "Romance,Drama,Guerra", "Michael Curtiz", AgeRating.MAS7, 102, "Rick Blaine, dueño de un café en Casablanca, reencuentra a Ilsa, su antiguo amor."));
        c.add(m(186, "Lo que el viento se llevó", "Gone with the Wind", 1939, "Romance,Drama,Historia", "Victor Fleming", AgeRating.MAS7, 221, "Scarlett O'Hara lucha por sobrevivir y amar durante la Guerra Civil estadounidense."));
        c.add(m(187, "Cantando bajo la lluvia", "Singin' in the Rain", 1952, "Musical,Romance,Comedia", "Gene Kelly, Stanley Donen", AgeRating.ATP, 103, "Hollywood pasa del cine mudo al sonoro mientras una estrella y su chica cantan bajo la lluvia."));
        c.add(m(188, "Desayuno con diamantes", "Breakfast at Tiffany's", 1961, "Romance,Comedia,Drama", "Blake Edwards", AgeRating.MAS7, 115, "Holly Golightly sobrevive en Nueva York entre fiestas, hombres y el escaparate de Tiffany's."));
        c.add(m(189, "El graduado", "The Graduate", 1967, "Romance,Drama,Comedia", "Mike Nichols", AgeRating.MAS13, 106, "Ben, recién graduado, se ve envuelto en una aventura con la señora Robinson."));
        c.add(m(190, "Sonrisas y lágrimas", "The Sound of Music", 1965, "Musical,Familia,Romance,Drama", "Robert Wise", AgeRating.ATP, 172, "María, una novicia alegre, se convierte en gobernanta de los siete hijos del capitán von Trapp."));
        c.add(m(191, "El gran dictador", "The Great Dictator", 1940, "Comedia,Historia,Drama", "Charlie Chaplin", AgeRating.MAS7, 125, "Un barbero judío idéntico a Adenoid Hynkel termina haciéndose pasar por el dictador."));
        c.add(m(192, "Tiempos modernos", "Modern Times", 1936, "Comedia,Drama", "Charlie Chaplin", AgeRating.ATP, 87, "Charlot sobrevive a la deshumanización de la fábrica y de la gran depresión."));
        c.add(m(193, "Ciudadano Kane", "Citizen Kane", 1941, "Drama", "Orson Welles", AgeRating.MAS7, 119, "Un periodista investiga la última palabra de un magnate mediático: Rosebud."));
        c.add(m(194, "El apartamento", "The Apartment", 1960, "Comedia,Romance,Drama", "Billy Wilder", AgeRating.MAS7, 125, "Un empleado presta su apartamento para aventuras de ejecutivos… y se enamora de una chica."));
        c.add(m(195, "Sunset Boulevard", "Sunset Boulevard", 1950, "Drama", "Billy Wilder", AgeRating.MAS7, 110, "Un guionista en la ruina es acogido por una estrella del cine mudo olvidada."));
        c.add(m(196, "Lawrence de Arabia", "Lawrence of Arabia", 1962, "Drama,Historia,Aventura,Guerra", "David Lean", AgeRating.MAS7, 227, "T.E. Lawrence une a las tribus árabes contra los turcos en el desierto."));
        c.add(m(197, "Doctor Zhivago", "Doctor Zhivago", 1965, "Romance,Drama,Historia,Guerra", "David Lean", AgeRating.MAS7, 200, "Un médico y poeta ruso vive un amor imposible durante la Revolución Rusa."));
        c.add(m(198, "El puente sobre el río Kwai", "The Bridge on the River Kwai", 1957, "Guerra,Drama", "David Lean", AgeRating.MAS7, 161, "Prisioneros británicos construyen un puente para los japoneses; el coronel Nicholson supervisa."));
        c.add(m(199, "Forrest Gump", "Forrest Gump", 1994, "Drama,Romance,Comedia", "Robert Zemeckis", AgeRating.MAS13, 142, "Un hombre sencillo atraviesa los grandes eventos de EE. UU. con su caja de chocolates."));
        c.add(m(200, "La vida es bella", "La vita è bella", 1997, "Drama,Comedia,Romance", "Roberto Benigni", AgeRating.MAS13, 116, "Un padre protege a su hijo en un campo de concentración inventando un juego."));
        c.add(m(201, "Cinema Paradiso", "Cinema Paradiso", 1988, "Drama,Romance", "Giuseppe Tornatore", AgeRating.MAS7, 155, "Salvatore vuelve a su pueblo siciliano y recuerda al proyectista que marcó su vida."));
        c.add(m(202, "La gran belleza", "The Great Beauty", 2013, "Drama", "Paolo Sorrentino", AgeRating.MAS16, 142, "Jep Gambardella recorre la alta sociedad decadente de Roma tras su cumpleaños 65."));
        c.add(m(203, "Parásitos", "Parasite", 2019, "Drama,Suspense,Comedia,Crimen", "Bong Joon-ho", AgeRating.MAS18, 132, "Una familia pobre se infiltra poco a poco en la vida de una familia adinerada de Seúl."));
        c.add(m(204, "Whiplash", "Whiplash", 2014, "Drama,Musical", "Damien Chazelle", AgeRating.MAS16, 106, "Un joven baterista soporta la brutal exigencia de un profesor de conservatorio."));
        c.add(m(205, "La la land", "La La Land", 2016, "Musical,Romance,Drama,Comedia", "Damien Chazelle", AgeRating.MAS7, 128, "Un pianista de jazz y una actriz persiguen sus sueños en Los Ángeles y el amor entre ambos."));
        c.add(m(206, "El curioso caso de Benjamin Button", "The Curious Case of Benjamin Button", 2008, "Drama,Romance,Fantasía", "David Fincher", AgeRating.MAS13, 166, "Benjamin Button nace viejo y rejuvenece a medida que pasan los años."));
        c.add(m(207, "Náufrago", "Cast Away", 2000, "Drama,Aventura", "Robert Zemeckis", AgeRating.MAS13, 143, "Un ejecutivo sobrevive cuatro años en una isla desierta tras un accidente de avión."));
        c.add(m(208, "En busca de la felicidad", "The Pursuit of Happyness", 2006, "Drama", "Gabriele Muccino", AgeRating.ATP, 117, "Chris Gardner cría a su hijo como vendedor sin hogar aspirando a corredor de bolsa."));
        c.add(m(209, "Una mente brillante", "A Beautiful Mind", 2001, "Drama,Historia", "Ron Howard", AgeRating.MAS13, 135, "El matemático John Nash enfrenta la esquizofrenia y gana el Premio Nobel."));
        c.add(m(210, "Tokio nocturno", "Tokyo Story", 1953, "Drama", "Yasujirō Ozu", AgeRating.MAS7, 136, "Una pareja mayor visita a sus hijos en la ciudad y enfrenta la distancia emocional."));
        c.add(m(211, "Los siete samuráis", "Seven Samurai", 1954, "Acción,Drama,Aventura,Historia", "Akira Kurosawa", AgeRating.MAS13, 207, "Siete samuráis defienden una aldea de leñadores del ataque de los bandidos."));
        c.add(m(212, "Rashomon", "Rashomon", 1950, "Drama,Crimen,Misterio", "Akira Kurosawa", AgeRating.MAS13, 88, "Cuatro testimonios contradictorios de un asesinato en un bosque japonés."));
        c.add(m(213, "Kagemusha", "Kagemusha", 1980, "Drama,Historia,Acción", "Akira Kurosawa", AgeRating.MAS13, 162, "Un ladrón es usado como doble de un señor de la guerra japonés moribundo."));
        c.add(m(214, "Deseando amar", "In the Mood for Love", 2000, "Romance,Drama", "Wong Kar-wai", AgeRating.MAS13, 98, "Dos vecinos descubren que sus cónyuges se engañan y desarrollan un amor imposible."));
        c.add(m(215, "2046", "2046", 2004, "Drama,Romance,Ciencia ficción", "Wong Kar-wai", AgeRating.MAS16, 129, "Un periodista y amante de las mujeres revive sus obsesiones en un tren de ciencia ficción."));
        c.add(m(216, "El tigre y el dragón", "Crouching Tiger, Hidden Dragon", 2000, "Acción,Aventura,Romance,Drama", "Ang Lee", AgeRating.MAS13, 120, "Una guerrera oculta roba una espada legendaria y desata artes marciales y romance en la China imperial."));
        c.add(m(217, "Una separación", "A Separation", 2011, "Drama", "Asghar Farhadi", AgeRating.MAS13, 123, "Una pareja iraní se separa y el conflicto escala a tribunales y dilemas morales."));
        c.add(m(218, "El aviador", "The Aviator", 2004, "Drama,Historia", "Martin Scorsese", AgeRating.MAS13, 170, "Howard Hughes conquista el cine y la aviación mientras su obsesión lo acecha."));
        c.add(m(219, "Cisne negro", "Black Swan", 2010, "Drama,Suspense", "Darren Aronofsky", AgeRating.MAS18, 108, "Una bailarina obsesiva se transforma en el cisne negro del Lago de los Cisnes."));
        c.add(m(220, "Léon: El profesional", "Léon: The Professional", 1994, "Crimen,Drama,Suspense", "Luc Besson", AgeRating.MAS18, 110, "Un asesino a sueldo cuida de una niña cuya familia fue asesinada por la DEA."));
        c.add(m(221, "Roma", "Roma", 2018, "Drama", "Alfonso Cuarón", AgeRating.MAS16, 135, "Cleo, trabajadora del hogar en la Ciudad de México de 1970, atraviesa amor y adversidad."));
        c.add(m(222, "Amores perros", "Amores perros", 2000, "Drama,Crimen", "Alejandro G. Iñárritu", AgeRating.MAS18, 153, "Tres historias de la Ciudad de México entrelazadas por un trágico accidente automovilístico."));
        c.add(m(223, "Babel", "Babel", 2006, "Drama", "Alejandro G. Iñárritu", AgeRating.MAS16, 143, "Una bala disparada en Marruecos desencadena una cadena de tragedias en tres continentes."));
        c.add(m(224, "Intocable", "Intouchables", 2011, "Drama,Comedia", "Olivier Nakache, Éric Toledano", AgeRating.MAS13, 112, "Un cuadripléjico contrata como cuidador a un joven marginal de París."));
        c.add(m(225, "Los intocables de Eliot Ness", "The Untouchables", 1987, "Crimen,Drama", "Brian De Palma", AgeRating.MAS16, 119, "Eliot Ness enfrenta a Al Capone con un equipo de policías incorruptibles en Chicago."));
        c.add(m(226, "Relatos salvajes", "Wild Tales", 2014, "Comedia,Drama,Suspense,Crimen", "Damián Szifrón", AgeRating.MAS18, 122, "Seis historias de venganza y violencia cotidiana en la Argentina contemporánea."));
        c.add(m(227, "El secreto de sus ojos", "El secreto de sus ojos", 2009, "Drama,Crimen,Misterio,Romance", "Juan José Campanella", AgeRating.MAS16, 129, "Un exagente investiga un asesinato de hace 25 años y enfrenta su pasado y sus sentimientos."));
        c.add(m(228, "Diarios de motocicleta", "The Motorcycle Diaries", 2004, "Drama,Historia", "Walter Salles", AgeRating.MAS7, 126, "El joven Ernesto 'Che' Guevara recorre Sudamérica en moto y despierta su conciencia política."));

        // ---- Comedia, musical y deportes
        c.add(m(229, "El gran Lebowski", "The Big Lebowski", 1998, "Comedia,Crimen", "Ethan Coen, Joel Coen", AgeRating.MAS18, 117, "Un tipo despreocupado llamado el Nota se ve envuelto en un secuestro por error."));
        c.add(m(230, "Fargo", "Fargo", 1996, "Crimen,Comedia,Drama", "Ethan Coen, Joel Coen", AgeRating.MAS18, 98, "Un vendedor de coches planea el secuestro de su esposa para cobrar el rescate."));
        c.add(m(231, "Atrapado en el tiempo", "Groundhog Day", 1993, "Comedia,Romance,Fantasía", "Harold Ramis", AgeRating.MAS7, 101, "Un meteorólogo cínico revive el mismo día una y otra vez en Punxsutawney."));
        c.add(m(232, "Annie Hall", "Annie Hall", 1977, "Comedia,Romance", "Woody Allen", AgeRating.MAS13, 93, "Alvy Singer y Annie Hall, una relación neurótica entre Nueva York y Los Ángeles."));
        c.add(m(233, "Manhattan", "Manhattan", 1979, "Comedia,Romance,Drama", "Woody Allen", AgeRating.MAS13, 96, "Un escritor de televisión de 42 años sale con una adolescente de 17 en Nueva York."));
        c.add(m(234, "Tres hombres y un bebé", "Three Men and a Baby", 1987, "Comedia,Familia", "Leonard Nimoy", AgeRating.ATP, 102, "Tres solteros neoyorquinos reciben a un bebé en la puerta de su apartamento."));
        c.add(m(235, "Tonto y retonto", "Dumb and Dumber", 1994, "Comedia", "Peter Farrelly, Bobby Farrelly", AgeRating.MAS13, 107, "Harry y Lloyd viajan en un viejo autobús para devolver un maletín de dinero."));
        c.add(m(236, "¿Qué pasó anoche?", "The Hangover", 2009, "Comedia", "Todd Phillips", AgeRating.MAS18, 100, "Un grupo de amigos despierta en Las Vegas sin memoria de la despedida de soltero."));
        c.add(m(237, "El club de los cinco", "The Breakfast Club", 1985, "Drama,Comedia", "John Hughes", AgeRating.MAS13, 97, "Cinco adolescentes de mundos distintos pasan un sábado de castigo y se entienden."));
        c.add(m(238, "Dirty Dancing", "Dirty Dancing", 1987, "Romance,Musical,Drama", "Emile Ardolino", AgeRating.MAS13, 100, "Baby aprende a bailar con Johnny en un resort de verano de los años 60."));
        c.add(m(239, "Grease", "Grease", 1978, "Musical,Romance,Comedia", "Randal Kleiser", AgeRating.ATP, 110, "Danny y Sandy viven el último verano antes de la secundaria en 1958."));
        c.add(m(240, "Chicago", "Chicago", 2002, "Musical,Crimen,Drama", "Rob Marshall", AgeRating.MAS13, 113, "Dos asesinas en la cárcel buscan fama mediática durante los locos años 20 en Chicago."));
        c.add(m(241, "Rocky", "Rocky", 1976, "Deportes,Drama", "John G. Avildsen", AgeRating.MAS13, 119, "Un peleador del club árbitro recibe la oportunidad de enfrentar al campeón mundial."));
        c.add(m(242, "Rocky III", "Rocky III", 1982, "Deportes,Drama,Acción", "Sylvester Stallone", AgeRating.MAS13, 98, "Apollo Creed le roba el título mundial a Rocky Balboa y ahora irán por la revancha."));
        c.add(m(243, "Creed", "Creed", 2015, "Deportes,Drama,Acción", "Ryan Coogler", AgeRating.MAS13, 133, "Adonis Creed busca ser entrenado por Rocky Balboa y pelear en el ring de su padre."));
        c.add(m(244, "Un paseo para recordar", "A Walk to Remember", 2002, "Romance,Drama", "Adam Shankman", AgeRating.MAS13, 101, "Un chico popular se enamora de la hija tímida del pastor del pueblo."));
        c.add(m(245, "Antes de amanecer", "Before Sunrise", 1995, "Romance,Drama", "Richard Linklater", AgeRating.MAS13, 101, "Un estadounidense y una francesa se conocen en un tren y pasan un día en Viena."));
        c.add(m(246, "El Gran Hotel Budapest", "The Grand Budapest Hotel", 2014, "Comedia,Drama", "Wes Anderson", AgeRating.MAS13, 99, "M. Gustave, conserje legendario, y su protegido Zero atraviesan un robo y asesinato en Europa."));

        // ---- Terror, misterio y thriller
        c.add(m(247, "Tiburón", "Jaws", 1975, "Suspense,Aventura,Terror", "Steven Spielberg", AgeRating.MAS13, 124, "Un gran tiburón blanco asola una playa de verano en Amity Island."));
        c.add(m(248, "El exorcista", "The Exorcist", 1973, "Terror", "William Friedkin", AgeRating.MAS18, 122, "Una niña de doce años es poseída por una entidad demoníaca en Georgetown."));
        c.add(m(249, "El resplandor", "The Shining", 1980, "Terror,Suspense,Misterio", "Stanley Kubrick", AgeRating.MAS18, 146, "La familia Torrance cuida el Overlook Hotel durante el invierno; algo antiguo los observa."));
        c.add(m(250, "Psicosis", "Psycho", 1960, "Terror,Suspense,Misterio", "Alfred Hitchcock", AgeRating.MAS16, 109, "Marion Crane roba dinero y desaparece en el Motel Bates, donde Norman trabaja con su madre."));
        c.add(m(251, "Los pájaros", "The Birds", 1963, "Terror,Suspense", "Alfred Hitchcock", AgeRating.MAS13, 119, "Los pájaros comienzan a atacar sin explicación en una pequeña bahía de California."));
        c.add(m(252, "Alien, el octavo pasajero", "Alien", 1979, "Ciencia ficción,Terror,Suspense", "Ridley Scott", AgeRating.MAS18, 117, "La tripulación del Nostromo responde a una señal de socorro y un xenomorfo se cuela a bordo."));
        c.add(m(253, "La noche de los muertos vivientes", "Night of the Living Dead", 1968, "Terror", "George A. Romero", AgeRating.MAS16, 96, "Supervivientes de un ataque zombi se refugian en una casa de Pensilvania."));
        c.add(m(254, "Pesadilla en Elm Street", "A Nightmare on Elm Street", 1984, "Terror,Misterio", "Wes Craven", AgeRating.MAS18, 91, "Freddy Krueger caza adolescentes dentro de sus sueños."));
        c.add(m(255, "It", "It", 2017, "Terror,Suspense", "Andy Muschietti", AgeRating.MAS18, 135, "El payaso Pennywise despierta cada 27 años para aterrorizar a los niños de Derry."));
        c.add(m(256, "Hereditary", "Hereditary", 2018, "Terror,Drama,Misterio", "Ari Aster", AgeRating.MAS18, 127, "Una familia hereda secretos oscuros tras la muerte de la abuela."));
        c.add(m(257, "Get Out: ¡Huye!", "Get Out", 2017, "Terror,Suspense,Misterio", "Jordan Peele", AgeRating.MAS18, 104, "Un joven afroamericano descubre un horrendo secreto en la casa de la familia de su novia."));
        c.add(m(258, "El sexto sentido", "The Sixth Sense", 1999, "Misterio,Suspense,Drama", "M. Night Shyamalan", AgeRating.MAS13, 107, "Un niño que ve muertos es tratado por un psicólogo… que tiene sus propios fantasmas."));
        c.add(m(259, "El protegido", "Unbreakable", 2000, "Suspense,Acción,Misterio", "M. Night Shyamalan", AgeRating.MAS13, 106, "Un coleccionista de cómics cree ser el único a salvo de un accidente ferroviario."));

        // ---- Western
        c.add(m(260, "El bueno, el malo y el feo", "The Good, the Bad and the Ugly", 1966, "Western,Acción,Drama", "Sergio Leone", AgeRating.MAS13, 161, "Tres cazarrecompensas compiten por un botín confederado enterrado durante la Guerra Civil."));
        c.add(m(261, "Por un puñado de dólares", "A Fistful of Dollars", 1964, "Western,Acción", "Sergio Leone", AgeRating.MAS13, 99, "Un forastero solitario enfrenta a dos familias criminales de San Miguel."));
        c.add(m(262, "Valor de ley", "True Grit", 2010, "Western,Aventura,Drama", "Ethan Coen, Joel Coen", AgeRating.MAS13, 110, "Una adolescente contrata a un alguacil tuerto para vengar a su padre."));
        c.add(m(263, "Bailando con lobos", "Dances with Wolves", 1990, "Western,Drama,Aventura", "Kevin Costner", AgeRating.MAS13, 181, "Un teniente de la Unión convive con los sioux y se debate entre dos mundos."));

        // ---- Documental
        c.add(m(264, "Tierra", "Earth", 2007, "Documental,Familia", "Alastair Fothergill, Mark Linfield", AgeRating.ATP, 99, "Un año en el planeta Tierra: de los polos al desierto, siguiendo a su fauna más emblemática."));
        c.add(m(265, "Marcha de los pingüinos", "March of the Penguins", 2005, "Documental,Familia", "Luc Jacquet", AgeRating.ATP, 85, "Pingüinos emperador emprenden su épica marcha por la Antártida para reproducirse."));
        c.add(m(266, "Una verdad incómoda", "An Inconvenient Truth", 2006, "Documental", "Davis Guggenheim", AgeRating.ATP, 96, "Al Gore expone la evidencia del calentamiento global y sus consecuencias."));
        c.add(m(267, "Senna", "Senna", 2010, "Documental,Deportes", "Asif Kapadia", AgeRating.MAS7, 106, "La vida y muerte de Ayrton Senna, el triple campeón mundial de Fórmula 1."));
        c.add(m(268, "Free Solo", "Free Solo", 2018, "Documental,Deportes", "Elizabeth Chai Vasarhelyi, Jimmy Chin", AgeRating.MAS7, 100, "Alex Honnold intenta escalar El Capitán sin cuerdas en Yosemite."));
        c.add(m(269, "Jiro y el sushi", "Jiro Dreams of Sushi", 2011, "Documental", "David Gelb", AgeRating.ATP, 81, "El maestro Jiro Ono y su búsqueda de la perfección tras el mostrador de sushi de Tokio."));

        // ---- Éxitos recientes (estrenos)
        c.add(m(270, "Oppenheimer", "Oppenheimer", 2023, "Drama,Historia,Guerra", "Christopher Nolan", AgeRating.MAS18, 180, "J. Robert Oppenheimer lidera el Proyecto Manhattan y carga con sus consecuencias."));
        c.add(m(271, "Barbie", "Barbie", 2023, "Comedia,Fantasía,Aventura,Familia", "Greta Gerwig", AgeRating.MAS7, 114, "Barbie y Ken descubren el mundo real después de años viviendo en Barbielandia."));
        c.add(m(272, "Pobres criaturas", "Poor Things", 2023, "Fantasía,Romance,Comedia,Drama", "Yorgos Lanthimos", AgeRating.MAS18, 141, "Bella Baxter, resucitada por un científico, descubre el mundo con mentalidad de infante."));
        c.add(m(273, "Avatar: El camino del agua", "Avatar: The Way of Water", 2022, "Ciencia ficción,Aventura,Acción", "James Cameron", AgeRating.MAS13, 192, "La familia Sully huye a los arrecifes de Pandora y aprende a vivir con el clan Metkayina."));
        c.add(m(274, "Todo a la vez en todas partes", "Everything Everywhere All at Once", 2022, "Ciencia ficción,Comedia,Acción,Drama", "Daniel Kwan, Daniel Scheinert", AgeRating.MAS18, 139, "Una inmigrante china en un atraco de la lavandería debe salvar el multiverso."));
        c.add(m(275, "Furiosa: De la saga Mad Max", "Furiosa: A Mad Max Saga", 2024, "Acción,Aventura,Ciencia ficción", "George Miller", AgeRating.MAS16, 148, "El origen de Furiosa en el páramo: secuestrada de niño por motoristas del páramo."));
        c.add(m(276, "Wicked", "Wicked", 2024, "Musical,Fantasía,Aventura,Familia", "Jon M. Chu", AgeRating.ATP, 160, "Elphaba y Glinda, dos estudiantes de Shiz, se convierten en enemigas antes de El mago de Oz."));
        c.add(m(277, "F1", "F1", 2025, "Acción,Drama,Deportes", "Joseph Kosinski", AgeRating.MAS13, 155, "Un veterano piloto de F1 regresa a la parrilla para salvar a la escudería APXGP."));

        return c;
    }
}
