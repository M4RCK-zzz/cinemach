package com.cinematch.ml;

import com.cinematch.data.Database;
import com.cinematch.model.AgeRating;
import com.cinematch.model.Movie;
import com.cinematch.model.User;

import weka.classifiers.Evaluation;
import weka.classifiers.trees.J48;
import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.Instance;
import weka.core.Instances;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;

/**
 * Motor de recomendación basado en el árbol de decisión <b>J48</b> de Weka
 * ({@code weka.classifiers.trees.J48}, versión WEKA C4.5).
 *
 * <h2>Qué aprende</h2>
 * A partir de TODAS las calificaciones disponibles (usuarios reales + comunidad sintética de
 * {@code DataSeeder.generateCommunity}), entrena un clasificador binario cuya clase es
 * {@code recomienda ∈ {NO, SI}} — definida como {@code estrellas ≥ 4}. Cada fila de entrenamiento es un
 * par (usuario, película) que ya fue calificado.
 *
 * <h2>Atributos</h2>
 * <ol>
 *   <li>{@code genero_principal} — nominal: primer género declarado por la película.</li>
 *   <li>{@code estreno} — nominal {@code {NO, SI}}: año ≥ {@link Movie#PREMIERE_FROM_YEAR}.</li>
 *   <li>{@code clasificacion_edad} — nominal {@code {ATP, +7, +13, +16, +18}}.</li>
 *   <li>{@code genero_afinidad} — numérico: suma de desviaciones de estrellas del usuario por género de la
 *       película (leave-one-out, centrado en 3 estrellas), normalizada por √(nº de géneros).</li>
 *   <li>{@code director_afinidad} — numérico: desviación acumulada del usuario con el director de la película
 *       (leave-one-out).</li>
 *   <li>{@code nota_media_usuario} — numérico: media de estrellas del usuario (leave-one-out).</li>
 *   <li>{@code num_califs_usuario} — numérico: nº de calificaciones del usuario (leave-one-out).</li>
 *   <li>{@code popularidad_pelicula} — numérico: media de estrellas de la película en toda la base
 *       (leave-one-out para no filtrar la fila objetivo).</li>
 *   <li>{@code num_califs_pelicula} — numérico: nº de calificaciones de la película (leave-one-out).</li>
 *   <li>{@code anio} — numérico: año de estreno.</li>
 *   <li>{@code edad_minima} — numérico: edad mínima de la clasificación (ATP=0 … +18=18).</li>
 * </ol>
 *
 * <h2>Consistencia Nominal/Numérico y UTF-8</h2>
 * Los valores nominales (géneros, clasificaciones) se declaran UNA vez en la cabecera de
 * {@link Instances} y se reutilizan tal cual en entrenamiento y predicción: sin acentos normalizados
 * distintos entre rutas, sin tildes reescapadas; el catálogo se persiste en UTF-8 y entra a Weka como
 * {@link String} de Java ya decodificado. Los atributos numéricos son siempre {@code double} vía
 * {@link DenseInstance#setValue(Attribute, double)}; la clase se declara como nominal al final y su índice
 * se fija con {@link Instances#setClassIndex(int)}.
 *
 * <h2>Reentrenamiento</h2>
 * El modelo se entrena de forma perezosa en la primera predicción y se reconstruye automáticamente cuando
 * cambia la "firma" del almacén (nº total de calificaciones incluido comunidad, nº de películas y conjunto
 * de géneros). Es seguro para uso concurrente (todos los métodos públicos son sincronizados).
 *
 * <h2>Parámetros J48</h2>
 * Valores por defecto inspirados en C4.5 Podado ({@link #DEFAULT_PRUNED}, {@link #DEFAULT_CONFIDENCE},
 * {@link #DEFAULT_MIN_NUM_OBJ}, {@link #DEFAULT_FOLDS}), sobreescribibles por variables de entorno
 * {@code WEKA_J48_PRUNED}, {@code WEKA_J48_CONFIDENCE}, {@code WEKA_J48_MIN_OBJ}, {@code WEKA_J48_FOLDS}
 * (o propiedades del sistema con el mismo nombre). Con {@code unpruned=true} el árbol no se poda.
 */
public final class J48Recommender {

    private static final Logger LOG = Logger.getLogger(J48Recommender.class.getName());

    /** Media global de estrellas usada como valor por defecto cuando no hay datos (arranque en frío). */
    private static final double GLOBAL_MEAN = 3.5;
    /** Mínimo de instancias para considerar el modelo utilizable. */
    private static final int MIN_TRAINING_INSTANCES = 30;

    static final boolean DEFAULT_PRUNED = true;
    static final double DEFAULT_CONFIDENCE = 0.25;
    static final int DEFAULT_MIN_NUM_OBJ = 2;
    static final int DEFAULT_FOLDS = 3;

    private static final String RELATION = "cinematch-recomendacion";
    private static final String CLASS_NO = "NO";
    private static final String CLASS_SI = "SI";

    private final Database db;
    private final J48Config config;

    private J48 model;
    private Instances header;          // Instances vacío con atributos y classIndex fijado (plantilla)
    private long trainedSignature = Long.MIN_VALUE;
    private EvaluationSummary lastEvaluation;

    public J48Recommender(Database db) {
        this(db, J48Config.fromEnvironment());
    }

    public J48Recommender(Database db, J48Config config) {
        this.db = db;
        this.config = config;
    }

    // ================================================================ API pública

    /** Configuración efectiva del árbol J48. */
    public J48Config config() {
        return config;
    }

    /** true si el modelo está entrenado y hay suficientes datos de ambas clases. */
    public synchronized boolean isReady() {
        ensureModel();
        return model != null;
    }

    /**
     * Probabilidad (0..1) de que el usuario disfrute la película según J48,
     * o {@code -1} si el modelo no está disponible (pocos datos).
     */
    public synchronized double probabilityRecommend(User user, Movie movie) {
        ensureModel();
        if (model == null) return -1.0;
        try {
            Instance inst = buildInstance(user, movie);
            double[] dist = model.distributionForInstance(inst);
            int idxYes = header.classAttribute().indexOfValue(CLASS_SI);
            if (idxYes < 0 || dist.length == 0) return -1.0;
            return clamp01(dist[idxYes]);
        } catch (Exception e) {
            LOG.warning("J48 no pudo puntuar la película " + movie.id() + ": " + e.getMessage());
            return -1.0;
        }
    }

    /**
     * Explicación legible de la predicción J48 para un par usuario/película.
     * Pensada para el chip de "¿por qué ves esto?" de la ficha de la película.
     */
    public synchronized String explain(User user, Movie movie, double probability) {
        if (probability < 0) return "Modelo J48 aún no disponible (faltan calificaciones)";
        int pct = (int) Math.round(probability * 100.0);
        StringBuilder sb = new StringBuilder("J48 · confianza ").append(pct).append('%');

        Map<String, Double> dev = genreDeviations(user.id());
        String bestGenre = null;
        double best = 0.5; // exigimos un mínimo de señal para citar un género
        for (String g : movie.genres()) {
            double w = dev.getOrDefault(g, 0.0);
            if (w > best) {
                best = w;
                bestGenre = g;
            }
        }
        double dirAffinity = directorDeviation(user.id(), movie.director());

        if (bestGenre != null) {
            sb.append(" · porque te gusta ").append(bestGenre);
        } else if (dirAffinity >= 1.0) {
            sb.append(" · porque disfrutas del cine de ").append(movie.director());
        } else if (popularityOf(movie.id()) >= 4.0) {
            sb.append(" · muy bien valorada por la comunidad");
        } else {
            sb.append(" · patrón aprendido de usuarios con gustos parecidos");
        }
        return sb.toString();
    }

    /** Métricas de la última validación cruzada (10-fold) tras el último entrenamiento. */
    public synchronized Optional<EvaluationSummary> lastEvaluation() {
        ensureModel();
        return Optional.ofNullable(lastEvaluation);
    }

    /** Resumen breve del árbol J48 construido (número aproximado de hojas y reglas) para logs o panel. */
    public synchronized String modelSummary() {
        ensureModel();
        if (model == null) return "J48: modelo no entrenado (datos insuficientes)";
        int trained = lastEvaluation != null ? lastEvaluation.trainingInstances() : 0;
        return "J48: " + trained + " instancias de entrenamiento · perfil "
                + (config.pruned() ? "podado (confidenceFactor=" + config.confidenceFactor() + ")" : "sin podar")
                + ", minNumObj=" + config.minNumObj();
    }

    /** Texto del árbol J48 aprendido (salida de {@code J48.toString()}), tal como lo genera Weka. */
    public synchronized Optional<String> treeText() {
        ensureModel();
        return model == null ? Optional.empty() : Optional.of(model.toString());
    }

    /**
     * Predicción detallada de J48 para mostrar en la ficha de la película: probabilidad, veredicto,
     * explicación legible y los 11 atributos exactos que el árbol leyó. {@code Optional.empty()} si
     * el modelo no está entrenado (datos insuficientes).
     */
    public synchronized Optional<Insight> insightFor(User user, Movie movie) {
        ensureModel();
        if (model == null || header == null) return Optional.empty();
        try {
            Instance inst = buildInstance(user, movie);
            double[] dist = model.distributionForInstance(inst);
            int idxYes = header.classAttribute().indexOfValue(CLASS_SI);
            if (idxYes < 0 || dist.length == 0) return Optional.empty();
            double p = clamp01(dist[idxYes]);
            FeatureSet fs = computeFeatureSet(user, movie);

            List<FeatureValue> rows = List.of(
                    new FeatureValue("genero_principal (nominal)", movie.genres().isEmpty() ? "—" : movie.genres().get(0)),
                    new FeatureValue("estreno (nominal)", movie.isPremiere() ? "SI" : "NO"),
                    new FeatureValue("clasificacion_edad (nominal)", movie.ageRating().label()),
                    new FeatureValue("genero_afinidad", signed(fs.genreAffinity())),
                    new FeatureValue("director_afinidad", signed(fs.directorAffinity())),
                    new FeatureValue("nota_media_usuario",
                            String.format(java.util.Locale.ROOT, "%.2f ★", fs.userMean()) + (fs.userRatings() == 0 ? " (sin historial)" : "")),
                    new FeatureValue("num_califs_usuario", Integer.toString(fs.userRatings())),
                    new FeatureValue("popularidad_pelicula", String.format(java.util.Locale.ROOT, "%.2f ★", fs.moviePopularity())),
                    new FeatureValue("num_califs_pelicula", Integer.toString(fs.movieRatings())),
                    new FeatureValue("anio", Integer.toString(movie.year())),
                    new FeatureValue("edad_minima", Integer.toString(movie.ageRating().minAge())));
            return Optional.of(new Insight(p, p >= 0.5, explain(user, movie, p), rows));
        } catch (Exception e) {
            LOG.warning("J48: no se pudo explicar la predicción de la película " + movie.id() + ": " + e.getMessage());
            return Optional.empty();
        }
    }

    private static String signed(double v) {
        return String.format(java.util.Locale.ROOT, "%+.2f", v);
    }

    // ================================================================ construcción del modelo

    /** Firma del almacén: cambia cuando se agregan/quitan calificaciones, películas o géneros. */
    private long signature() {
        long sig = 1_000_003L * db.movieCount() ^ 97L * db.totalRatings(true) ^ 31L * db.users().size();
        sig ^= (long) db.allGenres().hashCode() * 8_254_199L;
        return sig;
    }

    private void ensureModel() {
        long sig = signature();
        if (model != null && sig == trainedSignature) return;
        try {
            TrainResult result = buildTrainingData();
            if (result == null) {
                model = null;
                header = null;
                lastEvaluation = null;
                trainedSignature = sig;
                LOG.info("J48: datos insuficientes para entrenar (se requiere ≥ " + MIN_TRAINING_INSTANCES + " instancias y ambas clases).");
                return;
            }
            // 1) Evaluación: validación cruzada con un J48 independiente (no contamina el final).
            lastEvaluation = crossValidate(result.data, result.numNo, result.numSi);

            // 2) Modelo final: se entrena con TODO el conjunto.
            J48 finalModel = newJ48();
            finalModel.buildClassifier(result.data);
            model = finalModel;
            header = new Instances(RELATION, result.attributes, 0);
            header.setClassIndex(result.attributes.size() - 1);
            trainedSignature = sig;

            int evalMsg = lastEvaluation != null ? (int) Math.round(lastEvaluation.accuracyPct()) : -1;
            LOG.info(() -> "J48 entrenado: " + result.data.numInstances() + " instancias · precisión CV10="
                    + (evalMsg >= 0 ? evalMsg + "%" : "n/d") + " · " + modelSummary());
        } catch (Exception e) {
            LOG.warning("J48: no se pudo entrenar el modelo (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
            model = null;
            header = null;
            trainedSignature = sig; // no reintentar en bucle dentro de la misma petición
        }
    }

    private TrainResult buildTrainingData() {
        Map<String, Map<Integer, Integer>> matrix = db.ratingMatrix();
        Map<String, Integer> userSum = new LinkedHashMap<>();
        Map<String, Integer> userCount = new LinkedHashMap<>();
        Map<Integer, Integer> movieSum = new LinkedHashMap<>();
        Map<Integer, Integer> movieCount = new LinkedHashMap<>();
        Map<String, Map<String, Double>> userGenreDev = new LinkedHashMap<>();
        Map<String, Map<String, Double>> userDirectorDev = new LinkedHashMap<>();

        // Primera pasada: agregados globales por usuario y por película.
        for (Map.Entry<String, Map<Integer, Integer>> e : matrix.entrySet()) {
            String userId = e.getKey();
            for (Map.Entry<Integer, Integer> r : e.getValue().entrySet()) {
                Optional<Movie> om = db.movie(r.getKey());
                if (om.isEmpty()) continue; // película eliminada: no aporta ruido
                Movie m = om.get();
                int stars = r.getValue();
                double dev = stars - 3.0;

                userSum.merge(userId, stars, Integer::sum);
                userCount.merge(userId, 1, Integer::sum);
                movieSum.merge(m.id(), stars, Integer::sum);
                movieCount.merge(m.id(), 1, Integer::sum);

                double perGenre = dev / Math.sqrt(Math.max(1, m.genres().size()));
                Map<String, Double> gdev = userGenreDev.computeIfAbsent(userId, k -> new LinkedHashMap<>());
                for (String g : m.genres()) gdev.merge(g, perGenre, Double::sum);
                userDirectorDev.computeIfAbsent(userId, k -> new LinkedHashMap<>()).merge(m.director(), dev, Double::sum);
            }
        }

        int total = matrix.values().stream().mapToInt(Map::size).sum();
        if (total < MIN_TRAINING_INSTANCES) return null;

        // Atributos: se declaran una sola vez y se comparten entre entrenamiento y predicción.
        Set<String> genreValues = new TreeSet<>(db.allGenres());
        Attribute gPrincipal = new Attribute("genero_principal", new ArrayList<>(genreValues));
        Attribute estreno = new Attribute("estreno", List.of("NO", "SI"));
        Attribute edad = new Attribute("clasificacion_edad", List.of(
                AgeRating.ATP.label(), AgeRating.MAS7.label(), AgeRating.MAS13.label(),
                AgeRating.MAS16.label(), AgeRating.MAS18.label()));
        Attribute generoAfinidad = new Attribute("genero_afinidad");
        Attribute directorAfinidad = new Attribute("director_afinidad");
        Attribute notaMedia = new Attribute("nota_media_usuario");
        Attribute numCalifs = new Attribute("num_califs_usuario");
        Attribute popularidad = new Attribute("popularidad_pelicula");
        Attribute numCalifsPel = new Attribute("num_califs_pelicula");
        Attribute anio = new Attribute("anio");
        Attribute edadMinima = new Attribute("edad_minima");
        Attribute recomienda = new Attribute("recomienda", List.of(CLASS_NO, CLASS_SI));
        List<Attribute> attributes = List.of(gPrincipal, estreno, edad, generoAfinidad, directorAfinidad,
                notaMedia, numCalifs, popularidad, numCalifsPel, anio, edadMinima, recomienda);

        Instances data = new Instances(RELATION, new ArrayList<>(attributes), total);
        data.setClassIndex(attributes.size() - 1);

        int no = 0, si = 0;
        for (Map.Entry<String, Map<Integer, Integer>> e : matrix.entrySet()) {
            String userId = e.getKey();
            int uSum = userSum.getOrDefault(userId, 0);
            int uCount = userCount.getOrDefault(userId, 0);
            Map<String, Double> gDev = userGenreDev.getOrDefault(userId, Map.of());
            Map<String, Double> dDev = userDirectorDev.getOrDefault(userId, Map.of());

            for (Map.Entry<Integer, Integer> r : e.getValue().entrySet()) {
                Optional<Movie> om = db.movie(r.getKey());
                if (om.isEmpty()) continue;
                Movie m = om.get();
                int stars = r.getValue();
                double dev = stars - 3.0;

                // ---- features leave-one-out (la fila objetivo no se filtra a sí misma)
                double genreAffinity = 0.0;
                double perGenre = dev / Math.sqrt(Math.max(1, m.genres().size()));
                for (String g : m.genres()) genreAffinity += gDev.getOrDefault(g, 0.0) - perGenre;
                genreAffinity /= Math.sqrt(Math.max(1, m.genres().size()));

                double dirAffinity = dDev.getOrDefault(m.director(), 0.0) - dev;
                double userMean = uCount - 1 > 0 ? (uSum - stars) / (double) (uCount - 1) : GLOBAL_MEAN;
                int userCountLoo = Math.max(0, uCount - 1);
                int mSum = movieSum.getOrDefault(m.id(), 0);
                int mCount = movieCount.getOrDefault(m.id(), 0);
                double movieMean = mCount - 1 > 0 ? (mSum - stars) / (double) (mCount - 1) : GLOBAL_MEAN;
                int movieCountLoo = Math.max(0, mCount - 1);

                DenseInstance inst = new DenseInstance(attributes.size());
                inst.setDataset(data);
                setNominal(inst, gPrincipal, m.genres().get(0), genreValues);
                inst.setValue(estreno, m.isPremiere() ? "SI" : "NO");
                inst.setValue(edad, m.ageRating().label());
                inst.setValue(generoAfinidad, genreAffinity);
                inst.setValue(directorAfinidad, dirAffinity);
                inst.setValue(notaMedia, userMean);
                inst.setValue(numCalifs, userCountLoo);
                inst.setValue(popularidad, movieMean);
                inst.setValue(numCalifsPel, movieCountLoo);
                inst.setValue(anio, m.year());
                inst.setValue(edadMinima, m.ageRating().minAge());
                inst.setValue(recomienda, stars >= 4 ? CLASS_SI : CLASS_NO);
                data.add(inst);
                if (stars >= 4) si++; else no++;
            }
        }
        if (no == 0 || si == 0 || data.numInstances() < MIN_TRAINING_INSTANCES) return null;
        return new TrainResult(data, new ArrayList<>(attributes), no, si);
    }

    /** Construye la instancia de predicción para (usuario, película) con el mismo orden de atributos. */
    private Instance buildInstance(User user, Movie movie) {
        if (header == null) throw new IllegalStateException("Modelo no entrenado");
        List<Attribute> attributes = headerAttributes();
        FeatureSet fs = computeFeatureSet(user, movie);
        double genreAffinity = fs.genreAffinity();
        double userMean = fs.userMean();
        int mCountM = fs.movieRatings();
        double movieMean = fs.moviePopularity();

        Set<String> genreValues = new TreeSet<>(db.allGenres());
        DenseInstance inst = new DenseInstance(attributes.size());
        inst.setDataset(header);
        setNominal(inst, attributes.get(0), movie.genres().get(0), genreValues);
        inst.setValue(attributes.get(1), movie.isPremiere() ? "SI" : "NO");
        inst.setValue(attributes.get(2), movie.ageRating().label());
        inst.setValue(attributes.get(3), genreAffinity);
        inst.setValue(attributes.get(4), fs.directorAffinity());
        inst.setValue(attributes.get(5), userMean);
        inst.setValue(attributes.get(6), fs.userRatings());
        inst.setValue(attributes.get(7), movieMean);
        inst.setValue(attributes.get(8), mCountM);
        inst.setValue(attributes.get(9), movie.year());
        inst.setValue(attributes.get(10), movie.ageRating().minAge());
        // La clase queda sin valor: solo se usa para predecir, nunca como entrada.
        return inst;
    }

    /**
     * Características numéricas EXACTAS que J48 lee para el par (usuario, película),
     * calculadas una sola vez y compartidas por la predicción y la explicación web.
     * En predicción no se aplica leave-one-out (la clase no existe aún para este par).
     */
    private FeatureSet computeFeatureSet(User user, Movie movie) {
        Map<String, Map<Integer, Integer>> matrix = db.ratingMatrix();

        int uSum = 0, uCount = 0;
        Map<String, Double> gDev = new LinkedHashMap<>();
        Map<String, Double> dDev = new LinkedHashMap<>();
        Map<Integer, Integer> mSum = new LinkedHashMap<>();
        Map<Integer, Integer> mCount = new LinkedHashMap<>();
        for (Map.Entry<String, Map<Integer, Integer>> e : matrix.entrySet()) {
            for (Map.Entry<Integer, Integer> r : e.getValue().entrySet()) {
                Optional<Movie> om = db.movie(r.getKey());
                if (om.isEmpty()) continue;
                Movie rm = om.get();
                int stars = r.getValue();
                mSum.merge(rm.id(), stars, Integer::sum);
                mCount.merge(rm.id(), 1, Integer::sum);
                if (!e.getKey().equals(user.id())) continue;
                double dev = stars - 3.0;
                uSum += stars;
                uCount++;
                double perGenre = dev / Math.sqrt(Math.max(1, rm.genres().size()));
                for (String g : rm.genres()) gDev.merge(g, perGenre, Double::sum);
                dDev.merge(rm.director(), dev, Double::sum);
            }
        }

        double genreAffinity = 0.0;
        for (String g : movie.genres()) genreAffinity += gDev.getOrDefault(g, 0.0);
        genreAffinity /= Math.sqrt(Math.max(1, movie.genres().size()));

        double userMean = uCount > 0 ? (double) uSum / uCount : GLOBAL_MEAN;
        int mCountM = mCount.getOrDefault(movie.id(), 0);
        double movieMean = mCountM > 0 ? (double) mSum.get(movie.id()) / mCountM : GLOBAL_MEAN;

        return new FeatureSet(genreAffinity, dDev.getOrDefault(movie.director(), 0.0),
                userMean, uCount, movieMean, mCountM);
    }

    /** Atributos del modelo final (los mismos objetos que el header). */
    private List<Attribute> headerAttributes() {
        List<Attribute> list = new ArrayList<>(header.numAttributes());
        for (int i = 0; i < header.numAttributes(); i++) list.add(header.attribute(i));
        return list;
    }

    private static void setNominal(Instance inst, Attribute attr, String preferred, Set<String> allowed) {
        String value = preferred != null && allowed.contains(preferred) ? preferred : allowed.iterator().next();
        inst.setValue(attr, value);
    }

    private EvaluationSummary crossValidate(Instances data, int numNo, int numSi) {
        int folds = Math.min(10, Math.min(numNo, numSi));
        if (folds < 2) return null;
        try {
            Evaluation eval = new Evaluation(data);
            J48 cvModel = newJ48();
            eval.crossValidateModel(cvModel, data, folds, new Random(42));
            String summary = "";
            try {
                summary = eval.toSummaryString();
            } catch (Exception ignored) {
                summary = "pctCorrect=" + eval.pctCorrect();
            }
            return new EvaluationSummary(data.numInstances(), numSi, numNo,
                    eval.pctCorrect(), eval.kappa(), eval.meanAbsoluteError(),
                    eval.weightedPrecision(), eval.weightedRecall(), summary);
        } catch (Exception e) {
            LOG.warning("J48: la validación cruzada falló (" + e.getMessage() + ")");
            return null;
        }
    }

    private J48 newJ48() {
        J48 j48 = new J48();
        // --- Configuración de poda (C4.5 podado por defecto) ---
        j48.setUnpruned(!config.pruned());     // false ⇒ subárbol reemplazado por hojas cuando reduce error
        j48.setConfidenceFactor((float) config.confidenceFactor()); // umbral de poda (menor = más agresivo)
        j48.setMinNumObj(config.minNumObj());  // mínimo de instancias por hoja (-M)
        j48.setNumFolds(config.folds());       // folds para la poda interna (-N)
        return j48;
    }

    // ------------------------------------------------------------ utilidades

    private Map<String, Double> genreDeviations(String userId) {
        Map<String, Double> dev = new LinkedHashMap<>();
        Map<Integer, Integer> row = db.ratingMatrix().get(userId);
        if (row == null) return dev;
        for (Map.Entry<Integer, Integer> r : row.entrySet()) {
            db.movie(r.getKey()).ifPresent(m -> {
                double d = (r.getValue() - 3.0) / Math.sqrt(Math.max(1, m.genres().size()));
                for (String g : m.genres()) dev.merge(g, d, Double::sum);
            });
        }
        return dev;
    }

    private double directorDeviation(String userId, String director) {
        Map<Integer, Integer> row = db.ratingMatrix().get(userId);
        if (row == null) return 0.0;
        double sum = 0.0;
        for (Map.Entry<Integer, Integer> r : row.entrySet()) {
            Optional<Movie> om = db.movie(r.getKey());
            if (om.isPresent() && om.get().director().equals(director)) sum += r.getValue() - 3.0;
        }
        return sum;
    }

    private double popularityOf(int movieId) {
        Map<String, Map<Integer, Integer>> matrix = db.ratingMatrix();
        int sum = 0, n = 0;
        for (Map<Integer, Integer> row : matrix.values()) {
            Integer s = row.get(movieId);
            if (s != null) {
                sum += s;
                n++;
            }
        }
        return n == 0 ? GLOBAL_MEAN : (double) sum / n;
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    /** Resultado intermedio del entrenamiento. */
    private record TrainResult(Instances data, ArrayList<Attribute> attributes, int numNo, int numSi) {
    }

    /** Características numéricas del par (usuario, película) calculadas en una sola pasada. */
    private record FeatureSet(double genreAffinity, double directorAffinity, double userMean,
                              int userRatings, double moviePopularity, int movieRatings) {
    }

    /** Un atributo del modelo y el valor exacto que J48 leyó para el par (usuario, película). */
    public record FeatureValue(String attribute, String value) {
    }

    /**
     * Predicción J48 completa para la web: probabilidad de la clase «recomienda», veredicto binario
     * (umbral 0.5, la decisión de la hoja), explicación legible y los atributos leídos por el árbol.
     */
    public record Insight(double probability, boolean recommend, String explanation, List<FeatureValue> features) {
    }

    // ================================================================ configuración

    /**
     * Parámetros de J48. Valores por defecto: podado, confidenceFactor=0.25, minNumObj=2, folds=3.
     *
     * @param pruned            true ⇒ árbol podado (recomendado; equivalente a unpruned=false)
     * @param confidenceFactor  factor de confianza para la poda pesimista (0.25 = estándar C4.5; menor poda más)
     * @param minNumObj         mínimo de instancias en cada hoja (default 2)
     * @param folds             folds para la poda interna de J48 (default 3)
     */
    public record J48Config(boolean pruned, double confidenceFactor, int minNumObj, int folds) {

        public static J48Config defaults() {
            return new J48Config(DEFAULT_PRUNED, DEFAULT_CONFIDENCE, DEFAULT_MIN_NUM_OBJ, DEFAULT_FOLDS);
        }

        /** Lee WEKA_J48_PRUNED / WEKA_J48_CONFIDENCE / WEKA_J48_MIN_OBJ / WEKA_J48_FOLDS (env o propiedad del sistema). */
        public static J48Config fromEnvironment() {
            boolean pruned = Boolean.parseBoolean(env("WEKA_J48_PRUNED", String.valueOf(DEFAULT_PRUNED)));
            double confidence = parseDouble(env("WEKA_J48_CONFIDENCE", String.valueOf(DEFAULT_CONFIDENCE)), DEFAULT_CONFIDENCE);
            int minObj = parseInt(env("WEKA_J48_MIN_OBJ", String.valueOf(DEFAULT_MIN_NUM_OBJ)), DEFAULT_MIN_NUM_OBJ);
            int folds = parseInt(env("WEKA_J48_FOLDS", String.valueOf(DEFAULT_FOLDS)), DEFAULT_FOLDS);
            if (confidence <= 0.0 || confidence >= 1.0) confidence = DEFAULT_CONFIDENCE;
            if (minObj < 1) minObj = DEFAULT_MIN_NUM_OBJ;
            if (folds < 2 || folds > 10) folds = DEFAULT_FOLDS;
            return new J48Config(pruned, confidence, minObj, folds);
        }

        private static String env(String name, String fallback) {
            String v = System.getenv(name);
            if (v == null || v.isBlank()) v = System.getProperty(name);
            return v == null || v.isBlank() ? fallback : v.trim();
        }

        private static double parseDouble(String s, double fallback) {
            try {
                return Double.parseDouble(s);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        private static int parseInt(String s, int fallback) {
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }

    /** Métricas de la validación cruzada (CV10 o el máximo aplicable según las clases). */
    public record EvaluationSummary(int trainingInstances, int positiveClass, int negativeClass,
                                    double accuracyPct, double kappa, double meanAbsoluteError,
                                    double weightedPrecision, double weightedRecall, String summary) {

        /** Línea compacta para logs o para mostrar en el panel de administración. */
        public String oneLine() {
            return String.format("CV: %.1f%% precisión · κ=%.2f · MAE=%.3f · P=%.1f%% · R=%.1f%% · n=%d",
                    accuracyPct, kappa, meanAbsoluteError, weightedPrecision, weightedRecall, trainingInstances);
        }
    }
}
