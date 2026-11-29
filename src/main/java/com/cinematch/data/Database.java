package com.cinematch.data;

import com.cinematch.model.ActivityEvent;
import com.cinematch.model.AgeRating;
import com.cinematch.model.Movie;
import com.cinematch.model.Rating;
import com.cinematch.model.Role;
import com.cinematch.model.User;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;

/**
 * Persistencia en archivos de texto (TSV) codificados en <b>UTF-8</b> dentro de {@code DATA_DIR}.
 *
 * <p>No usa base de datos externa: cada entidad se guarda en un archivo {@code .tsv} con los campos
 * escapados ({@code \\}, {@code \t}, {@code \n}, {@code \r}) y las escrituras son atómicas
 * (<em>tmp + rename</em>) para no corromper datos si el proceso muere a mitad de una escritura.</p>
 *
 * <p>La "comunidad" (usuarios sintéticos generados por {@link DataSeeder#generateCommunity}) vive
 * solo en memoria y se combina con las calificaciones reales para alimentar el filtrado
 * colaborativo y el motor Weka J48; nunca se persiste.</p>
 *
 * <p>Todos los métodos públicos son sincronizados: varias peticiones HTTP pueden tocar el almacén
 * a la vez.</p>
 */
public final class Database {

    private static final Logger LOG = Logger.getLogger(Database.class.getName());
    private static final int MAX_ACTIVITY_IN_MEMORY = 5000;

    private final Path dataDir;
    private final Path usersFile;
    private final Path moviesFile;
    private final Path ratingsFile;
    private final Path watchedFile;
    private final Path listsFile;
    private final Path activityFile;

    /** Usuarios por id (orden de creación). */
    private final Map<String, User> users = new LinkedHashMap<>();
    /** Películas por id. */
    private final Map<Integer, Movie> movies = new LinkedHashMap<>();
    /** Calificaciones reales: userId → movieId → Rating. */
    private final Map<String, Map<Integer, Rating>> ratings = new LinkedHashMap<>();
    /** Reproducciones reales: userId → (movieId → instante), en orden de inserción. */
    private final Map<String, Map<Integer, Instant>> watched = new LinkedHashMap<>();
    /** "Mi lista": userId → movieIds en orden de agregado. */
    private final Map<String, List<Integer>> lists = new LinkedHashMap<>();
    /** Bitácora de auditoría (memoria acotada, newest last). */
    private final List<ActivityEvent> activity = new ArrayList<>();

    /** Calificaciones sintéticas de la comunidad (no persistidas): userId → movieId → estrellas. */
    private Map<String, Map<Integer, Integer>> community = Map.of();

    public Database(Path dataDir) {
        this.dataDir = dataDir;
        this.usersFile = dataDir.resolve("users.tsv");
        this.moviesFile = dataDir.resolve("movies.tsv");
        this.ratingsFile = dataDir.resolve("ratings.tsv");
        this.watchedFile = dataDir.resolve("watched.tsv");
        this.listsFile = dataDir.resolve("lists.tsv");
        this.activityFile = dataDir.resolve("activity.tsv");
    }

    // ================================================================ carga

    /** Crea el directorio si no existe y carga todos los archivos (los ausentes se tratan como vacíos). */
    public synchronized void load() {
        try {
            Files.createDirectories(dataDir);
            loadUsers();
            loadMovies();
            loadRatings();
            loadWatched();
            loadLists();
            loadActivity();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo cargar el almacén de datos en " + dataDir, e);
        }
        LOG.info(() -> "Datos cargados: " + movies.size() + " películas, " + users.size() + " usuarios, "
                + totalRatings(false) + " calificaciones reales (" + dataDir + ")");
    }

    private void loadUsers() throws IOException {
        users.clear();
        // Orden actual (ver persistUsers): id, username, nombre, email, rol, activo, hash, géneros, createdAt, lastLogin.
        // Tolerancia legacy: si f[5] comienza con "pbkdf2$", se asume orden antiguo (hash, activo) y géneros por coma o ';'.
        // splitEscaped() ya devuelve los campos sin escapar.
        for (String[] f : readTsv(usersFile)) {
            if (f.length < 10) {
                LOG.warning("Línea de users.tsv ignorada (campos=" + f.length + ")");
                continue;
            }
            Instant created = parseInstant(f[8], Instant.now());
            Instant lastLogin = f[9].isBlank() ? null : parseInstant(f[9], null);
            Set<String> genres = f[7].isBlank() ? Set.of()
                    : new LinkedHashSet<>(List.of(f[7].split("[;,]")));
            boolean legacyOrder = f[5].startsWith("pbkdf2$");
            if (!legacyOrder && !"true".equalsIgnoreCase(f[5]) && !"false".equalsIgnoreCase(f[5])) {
                LOG.warning("Columna 'activo' ambigua en users.tsv para usuario '" + f[1]
                        + "' (valor='" + f[5] + "'); se interpreta como inactivo.");
            }
            String hash = legacyOrder ? f[5] : f[6];
            boolean active = Boolean.parseBoolean(legacyOrder ? f[6] : f[5]);
            User u = new User(f[0], f[1], f[2], f[3], Role.parse(f[4], Role.ESTANDAR),
                    hash, active, genres, created, lastLogin);
            users.put(u.id(), u);
        }
    }

    private void loadMovies() throws IOException {
        movies.clear();
        for (String[] f : readTsv(moviesFile)) {
            if (f.length < 10) {
                LOG.warning("Línea de movies.tsv ignorada (campos=" + f.length + ")");
                continue;
            }
            int id = parseInt(f[0], -1);
            if (id <= 0) continue;
            List<String> genres = f[4].isBlank() ? List.of("Drama")
                    : new ArrayList<>(List.of(f[4].split("[;,]")));
            Movie m = new Movie(id, f[1], f[2], parseInt(f[3], 2000), genres,
                    f[5], AgeRating.fromLabel(f[6]), parseInt(f[7], 90),
                    f[8], f.length > 9 ? f[9] : "");
            movies.put(m.id(), m);
        }
    }

    private void loadRatings() throws IOException {
        ratings.clear();
        for (String[] f : readTsv(ratingsFile)) {
            if (f.length < 4) continue;
            String userId = f[0];
            int movieId = parseInt(f[1], -1);
            int stars = parseInt(f[2], 0);
            if (movieId <= 0 || stars < 1 || stars > 5) continue;
            ratings.computeIfAbsent(userId, k -> new LinkedHashMap<>())
                    .put(movieId, new Rating(userId, movieId, stars, parseInstant(f[3], Instant.now())));
        }
    }

    private void loadWatched() throws IOException {
        watched.clear();
        for (String[] f : readTsv(watchedFile)) {
            if (f.length < 3) continue;
            int movieId = parseInt(f[1], -1);
            if (movieId <= 0) continue;
            watched.computeIfAbsent(f[0], k -> new LinkedHashMap<>())
                    .put(movieId, parseInstant(f[2], Instant.now()));
        }
    }

    private void loadLists() throws IOException {
        lists.clear();
        for (String[] f : readTsv(listsFile)) {
            if (f.length < 2) continue;
            int movieId = parseInt(f[1], -1);
            if (movieId <= 0) continue;
            List<Integer> list = lists.computeIfAbsent(f[0], k -> new ArrayList<>());
            if (!list.contains(movieId)) list.add(movieId);
        }
    }

    private void loadActivity() throws IOException {
        activity.clear();
        for (String[] f : readTsv(activityFile)) {
            if (f.length < 4) continue;
            activity.add(new ActivityEvent(parseInstant(f[0], Instant.now()), f[1], f[2], f[3]));
        }
        if (activity.size() > MAX_ACTIVITY_IN_MEMORY) {
            List<ActivityEvent> tail = new ArrayList<>(activity.subList(activity.size() - MAX_ACTIVITY_IN_MEMORY, activity.size()));
            activity.clear();
            activity.addAll(tail);
        }
    }

    // ================================================================ comunidad (en memoria)

    /** Fija las calificaciones sintéticas de la comunidad (las usa el motor de recomendación). */
    public synchronized void setCommunity(Map<String, Map<Integer, Integer>> community) {
        Map<String, Map<Integer, Integer>> copy = new LinkedHashMap<>();
        if (community != null) {
            community.forEach((u, row) -> copy.put(u, Collections.unmodifiableMap(new LinkedHashMap<>(row))));
        }
        this.community = Collections.unmodifiableMap(copy);
    }

    /** Calificaciones reales + comunidad: userId → (movieId → estrellas). Copia defensiva. */
    public synchronized Map<String, Map<Integer, Integer>> ratingMatrix() {
        Map<String, Map<Integer, Integer>> matrix = new LinkedHashMap<>();
        ratings.forEach((u, row) -> {
            Map<Integer, Integer> copy = new LinkedHashMap<>();
            row.forEach((movieId, r) -> copy.put(movieId, r.stars()));
            matrix.put(u, copy);
        });
        community.forEach((u, row) -> matrix.put(u, new LinkedHashMap<>(row)));
        return matrix;
    }

    // ================================================================ películas

    /** Películas ordenadas por id (orden de inserción del catálogo). */
    public synchronized List<Movie> movies() {
        return movies.values().stream().sorted(Comparator.comparingInt(Movie::id)).toList();
    }

    public synchronized Optional<Movie> movie(int id) {
        return Optional.ofNullable(movies.get(id));
    }

    public synchronized int movieCount() {
        return movies.size();
    }

    /** Inserta o actualiza; con {@code id <= 0} asigna un id nuevo ({@code max + 1}). Devuelve la guardada. */
    public synchronized Movie saveMovie(Movie draft) {
        int id = draft.id();
        if (id <= 0) {
            id = movies.keySet().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
        }
        Movie saved = id == draft.id() ? draft : new Movie(id, draft.title(), draft.originalTitle(), draft.year(),
                draft.genres(), draft.director(), draft.ageRating(), draft.minutes(), draft.description(), draft.posterUrl());
        movies.put(id, saved);
        persistMovies();
        return saved;
    }

    /** Elimina la película y todas sus huellas (calificaciones, vistas, listas). */
    public synchronized boolean deleteMovie(int id) {
        if (movies.remove(id) == null) return false;
        for (Map<Integer, Rating> row : ratings.values()) row.remove(id);
        for (Map<Integer, Instant> row : watched.values()) row.remove(id);
        for (List<Integer> list : lists.values()) list.removeIf(mid -> mid == id);
        persistMovies();
        persistRatings();
        persistWatched();
        persistLists();
        return true;
    }

    /** Géneros distintos del catálogo en orden alfabético (conserva los acentos en Unicode NFC). */
    public synchronized Set<String> allGenres() {
        Set<String> genres = new TreeSet<>();
        for (Movie m : movies.values()) genres.addAll(m.genres());
        return Collections.unmodifiableSet(genres);
    }

    // ================================================================ usuarios

    public synchronized List<User> users() {
        return new ArrayList<>(users.values());
    }

    public synchronized Optional<User> user(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(users.get(id));
    }

    public synchronized Optional<User> userByUsername(String username) {
        if (username == null) return Optional.empty();
        String q = username.trim().toLowerCase(java.util.Locale.ROOT);
        return users.values().stream().filter(u -> u.username().toLowerCase(java.util.Locale.ROOT).equals(q)).findFirst();
    }

    public synchronized Optional<User> userByEmail(String email) {
        if (email == null) return Optional.empty();
        String q = email.trim().toLowerCase(java.util.Locale.ROOT);
        return users.values().stream().filter(u -> u.email().toLowerCase(java.util.Locale.ROOT).equals(q)).findFirst();
    }

    public synchronized void saveUser(User u) {
        users.put(u.id(), u);
        persistUsers();
    }

    /** Elimina la cuenta y sus datos asociados. El último administrador está protegido en UserService. */
    public synchronized boolean deleteUser(String id) {
        if (users.remove(id) == null) return false;
        ratings.remove(id);
        watched.remove(id);
        lists.remove(id);
        persistUsers();
        persistRatings();
        persistWatched();
        persistLists();
        return true;
    }

    // ================================================================ calificaciones

    /** Calificaciones del usuario: movieId → Rating (copia no modificable). */
    public synchronized Map<Integer, Rating> ratingsOf(String userId) {
        Map<Integer, Rating> row = ratings.get(userId);
        if (row == null) return Map.of();
        return Collections.unmodifiableMap(new LinkedHashMap<>(row));
    }

    public synchronized Optional<Integer> ratingOf(String userId, int movieId) {
        Map<Integer, Rating> row = ratings.get(userId);
        return row == null ? Optional.empty() : Optional.ofNullable(row.get(movieId)).map(Rating::stars);
    }

    /** Registra o reemplaza la calificación (1..5). */
    public synchronized void rate(String userId, int movieId, int stars) {
        ratings.computeIfAbsent(userId, k -> new LinkedHashMap<>())
                .put(movieId, new Rating(userId, movieId, stars, Instant.now()));
        persistRatings();
    }

    public synchronized void removeRating(String userId, int movieId) {
        Map<Integer, Rating> row = ratings.get(userId);
        if (row != null && row.remove(movieId) != null) {
            if (row.isEmpty()) ratings.remove(userId);
            persistRatings();
        }
    }

    /** Cuenta calificaciones; con {@code includeCommunity} suma las sintéticas. */
    public synchronized int totalRatings(boolean includeCommunity) {
        int real = ratings.values().stream().mapToInt(Map::size).sum();
        if (!includeCommunity) return real;
        return real + community.values().stream().mapToInt(Map::size).sum();
    }

    // ================================================================ reproducciones

    /** Historial del usuario: movieId → instante de la última reproducción (orden cronológico). */
    public synchronized Map<Integer, Instant> watchedOf(String userId) {
        Map<Integer, Instant> row = watched.get(userId);
        if (row == null) return Map.of();
        return Collections.unmodifiableMap(new LinkedHashMap<>(row));
    }

    /** Marca la película como vista (o actualiza la fecha de última vista). */
    public synchronized void markWatched(String userId, int movieId) {
        Map<Integer, Instant> row = watched.computeIfAbsent(userId, k -> new LinkedHashMap<>());
        row.remove(movieId); // reinsertar para conservar "la más reciente al final"
        row.put(movieId, Instant.now());
        persistWatched();
    }

    /** Total de reproducciones reales (no comunidad). */
    public synchronized long totalViews() {
        return watched.values().stream().mapToLong(Map::size).sum();
    }

    /** Vistas reales por película: movieId → cantidad. */
    public synchronized Map<Integer, Long> viewCounts() {
        Map<Integer, Long> counts = new HashMap<>();
        for (Map<Integer, Instant> row : watched.values()) {
            for (Integer movieId : row.keySet()) counts.merge(movieId, 1L, Long::sum);
        }
        return counts;
    }

    // ================================================================ mi lista

    /** Ids en la lista personal, en orden de agregado (copia). */
    public synchronized List<Integer> myListOf(String userId) {
        List<Integer> list = lists.get(userId);
        return list == null ? List.of() : List.copyOf(list);
    }

    public synchronized boolean inMyList(String userId, int movieId) {
        List<Integer> list = lists.get(userId);
        return list != null && list.contains(movieId);
    }

    public synchronized void addToList(String userId, int movieId) {
        List<Integer> list = lists.computeIfAbsent(userId, k -> new ArrayList<>());
        if (!list.contains(movieId)) {
            list.add(movieId);
            persistLists();
        }
    }

    public synchronized void removeFromList(String userId, int movieId) {
        List<Integer> list = lists.get(userId);
        if (list != null && list.remove(Integer.valueOf(movieId))) {
            if (list.isEmpty()) lists.remove(userId);
            persistLists();
        }
    }

    // ================================================================ auditoría

    /** Registra un evento de auditoría (memoria + archivo append-only). */
    public synchronized void log(String username, String type, String detail) {
        ActivityEvent event = new ActivityEvent(Instant.now(),
                username == null ? "sistema" : username,
                type == null ? "EVENTO" : type,
                detail == null ? "" : detail);
        activity.add(event);
        if (activity.size() > MAX_ACTIVITY_IN_MEMORY) {
            activity.remove(0);
        }
        try {
            Files.createDirectories(dataDir);
            String line = event.at() + "\t" + escape(event.username()) + "\t" + escape(event.type()) + "\t" + escape(event.detail()) + "\n";
            Files.writeString(activityFile, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.warning("No se pudo escribir en activity.tsv: " + e.getMessage());
        }
    }

    /** Últimos {@code max} eventos, del más reciente al más antiguo. */
    public synchronized List<ActivityEvent> recentActivity(int max) {
        int from = Math.max(0, activity.size() - Math.max(0, max));
        List<ActivityEvent> out = new ArrayList<>(activity.subList(from, activity.size()));
        Collections.reverse(out);
        return Collections.unmodifiableList(out);
    }

    // ================================================================ persistencia interna

    private void persistUsers() {
        List<String> lines = new ArrayList<>(users.size());
        for (User u : users.values()) {
            lines.add(String.join("\t",
                    u.id(),
                    escape(u.username()),
                    escape(u.displayName()),
                    escape(u.email()),
                    u.role().name(),
                    Boolean.toString(u.active()),
                    escape(u.passwordHash()),
                    String.join(";", u.favoriteGenres()),
                    u.createdAt().toString(),
                    u.lastLogin() == null ? "" : u.lastLogin().toString()));
        }
        writeAtomic(usersFile, lines);
    }

    private void persistMovies() {
        List<String> lines = new ArrayList<>(movies.size());
        for (Movie m : movies.values()) {
            lines.add(String.join("\t",
                    Integer.toString(m.id()),
                    escape(m.title()),
                    escape(m.originalTitle()),
                    Integer.toString(m.year()),
                    String.join(";", m.genres()),
                    escape(m.director()),
                    m.ageRating().label(),
                    Integer.toString(m.minutes()),
                    escape(m.description()),
                    escape(m.posterUrl())));
        }
        writeAtomic(moviesFile, lines);
    }

    private void persistRatings() {
        List<String> lines = new ArrayList<>();
        ratings.forEach((userId, row) -> row.forEach((movieId, r) ->
                lines.add(userId + "\t" + movieId + "\t" + r.stars() + "\t" + r.at())));
        writeAtomic(ratingsFile, lines);
    }

    private void persistWatched() {
        List<String> lines = new ArrayList<>();
        watched.forEach((userId, row) -> row.forEach((movieId, at) ->
                lines.add(userId + "\t" + movieId + "\t" + at)));
        writeAtomic(watchedFile, lines);
    }

    private void persistLists() {
        List<String> lines = new ArrayList<>();
        lists.forEach((userId, ids) -> ids.forEach(movieId -> lines.add(userId + "\t" + movieId)));
        writeAtomic(listsFile, lines);
    }

    /** Escritura atómica: archivo temporal en el mismo directorio + rename atómico. UTF-8 siempre. */
    private static void writeAtomic(Path target, List<String> lines) {
        try {
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.write(tmp, (String.join("\n", lines) + (lines.isEmpty() ? "" : "\n")).getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo escribir " + target, e);
        }
    }

    /** Lee un TSV en UTF-8; campos escapados ya resueltos. Devuelve lista de líneas como arreglos. */
    private static List<String[]> readTsv(Path file) throws IOException {
        List<String[]> rows = new ArrayList<>();
        if (!Files.exists(file)) return rows;
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (raw.isBlank() || raw.startsWith("#")) continue;
            rows.add(splitEscaped(raw));
        }
        return rows;
    }

    // ---------------------------------------------------------- escapado TSV

    private static String escape(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String unescape(String value) {
        if (value == null || value.indexOf('\\') < 0) return value == null ? "" : value;
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char n = value.charAt(++i);
                switch (n) {
                    case 't' -> sb.append('\t');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case '\\' -> sb.append('\\');
                    default -> sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String[] splitEscaped(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\t') {
                fields.add(unescape(cur.toString()));
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        fields.add(unescape(cur.toString()));
        return fields.toArray(new String[0]);
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static Instant parseInstant(String s, Instant fallback) {
        try {
            return Instant.parse(s.trim());
        } catch (DateTimeParseException | NullPointerException e) {
            return fallback;
        }
    }
}
