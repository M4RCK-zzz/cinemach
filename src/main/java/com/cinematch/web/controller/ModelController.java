package com.cinematch.web.controller;

import com.cinematch.AppContext;
import com.cinematch.model.Movie;
import com.cinematch.web.Html;
import com.cinematch.web.Request;
import com.cinematch.web.Response;
import com.cinematch.web.Router;

import java.util.Locale;
import java.util.Optional;

import static com.cinematch.web.Html.esc;

/**
 * Panel didáctico del motor de recomendación: explica cómo opera el árbol de decisión
 * <b>J48</b> de Weka ({@code weka.classifiers.trees.J48}) en las recomendaciones de CineMatch.
 * <p>Visible para cualquier usuario autenticado; no expone datos de otras cuentas ni rompe
 * las reglas por rol (ver a detalle una predicción ahí no otorga acceso a contenido restringido).</p>
 */
public final class ModelController {

    /** Máximo de caracteres del árbol que se muestran en pantalla (el resto se trunca con aviso). */
    private static final int TREE_PREVIEW_CHARS = 8000;

    private final AppContext ctx;

    public ModelController(AppContext ctx) {
        this.ctx = ctx;
    }

    public void register(Router r) {
        r.get("/modelo", this::model);
    }

    private Response model(Request req) {
        var weka = ctx.recommender().weka();
        var cfg = weka.config();
        var evalOpt = ctx.recommender().modelEvaluation();
        var eval = evalOpt.orElse(null);

        StringBuilder sb = new StringBuilder(16_384);

        // ---------- encabezado
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><div><h1>El algoritmo J48 en CineMatch</h1>")
                .append("<p class=\"muted\">Cómo el árbol de decisión de Weka decide qué recomendarte — y por qué.</p></div>")
                .append("<span class=\"badge badge-j48\">weka.classifiers.trees.J48 · C4.5</span></div>");

        sb.append("<div class=\"notice\">Esta página es didáctica: muestra el estado REAL del modelo entrenado en tu servidor ")
                .append("(instancias, métricas de validación cruzada, parámetros de poda y el árbol aprendido). ")
                .append("No revela datos personales de otras cuentas.</div></section>");

        // ---------- estado del modelo + métricas de validación cruzada
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><h2>1 · Estado del modelo y evaluación</h2></div>");
        if (eval != null) {
            sb.append("<div class=\"kpis\">")
                    .append(kpi("Instancias de entrenamiento", Integer.toString(eval.trainingInstances()),
                            eval.positiveClass() + " SI · " + eval.negativeClass() + " NO"))
                    .append(kpi("Precisión CV", String.format(Locale.ROOT, "%.1f%%", eval.accuracyPct()),
                            "hasta 10 folds sobre el conjunto completo"))
                    .append(kpi("Kappa de Cohen", String.format(Locale.ROOT, "%.2f", eval.kappa()),
                            "acuerdo más allá del azar (1 = perfecto)"))
                    .append(kpi("MAE", String.format(Locale.ROOT, "%.3f", eval.meanAbsoluteError()),
                            "error absoluto medio de las probabilidades"))
                    .append(kpi("Precisión ponderada", String.format(Locale.ROOT, "%.1f%%", eval.weightedPrecision()),
                            "ponderada por soporte de cada clase"))
                    .append(kpi("Recall ponderado", String.format(Locale.ROOT, "%.1f%%", eval.weightedRecall()),
                            "ponderado por soporte de cada clase"))
                    .append("</div>")
                    .append("<p class=\"muted small\">Resumen de Weka (<code>Evaluation.toSummaryString()</code>):</p>")
                    .append("<pre class=\"tree-pre small-pre\">").append(esc(eval.summary())).append("</pre>");
        } else {
            sb.append("<p class=\"empty\">El árbol aún no está entrenado: se necesitan al menos 30 instancias ")
                    .append("y ambas clases (SI y NO). CineMatch sigue recomendando con el híbrido clásico ")
                    .append("(contenido + colaborativo + popularidad). Vuelve a calificar algunas películas.</p>");
        }
        sb.append("<p class=\"muted small\">La validación cruzada se corre sobre el mismo conjunto usado para entrenar ")
                .append("(usuarios reales + comunidad sintética determinista); no es una garantía de precisión en producción, ")
                .append("pero sí una medida honesta del ajuste del árbol. El resumen también está disponible en ")
                .append("<a href=\"/api/modelo\">/api/modelo</a> (JSON).</p></section>");

        // ---------- cómo decide
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><h2>2 · Cómo decide J48, paso a paso</h2></div>")
                .append("<ol class=\"didactic\">")
                .append("<li><strong>Datos de partida.</strong> Cada calificación (tuya o de la comunidad) se convierte en una fila: un par <em>usuario–película</em> con 11 atributos y la clase <code>recomienda</code>.</li>")
                .append("<li><strong>Clase binaria.</strong> <code>SI</code> cuando la calificación es ≥ 4 estrellas, <code>NO</code> en caso contrario. El árbol aprende a separar ambos grupos.</li>")
                .append("<li><strong>Particiones recursivas.</strong> Desde la raíz, J48 elige en cada nodo el atributo y el umbral que más reducen la entropía (ganancia de información normalizada por <em>split-info</em>), exactamente como C4.5 de Quinlan.</li>")
                .append("<li><strong>Crecimiento y poda.</strong> El árbol crece hasta que ninguna hoja puede subdividirse (respeta <code>minNumObj</code>) y después se <strong>poda</strong> con confianza <code>confidenceFactor</code>: si sustituir un subárbol por una hoja reduce el error esperado, se sustituye.</li>")
                .append("<li><strong>Predicción.</strong> Para ti y una película concreta, desciende por las ramas con tus 11 valores y devuelve la distribución de clases de la hoja alcanzada (la probabilidad que ves como «% para ti»).</li>")
                .append("<li><strong>De la probabilidad a la fila.</strong> Con el peso dominante (0.55) cuando J48 está entrenado, esa probabilidad alimenta el puntaje híbrido junto con contenido (0.25), colaborativo (máx. 0.10) y popularidad; luego se excluye lo ya visto y se respetan los permisos por rol.</li>")
                .append("</ol></section>");

        // ---------- atributos
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><h2>3 · Los 12 atributos del modelo</h2>")
                .append("<span class=\"muted small\">11 entradas + la clase · leave-one-out donde aplica</span></div>")
                .append("<div class=\"table-wrap\"><table class=\"table\"><thead><tr><th>#</th><th>Atributo</th><th>Tipo</th><th>Qué mide</th></tr></thead><tbody>");
        String[][] attrs = {
                {"1", "genero_principal", "nominal", "Primer género declarado por la película"},
                {"2", "estreno", "nominal {NO, SI}", "La película es de " + Movie.PREMIERE_FROM_YEAR + " en adelante"},
                {"3", "clasificacion_edad", "nominal {ATP, +7, +13, +16, +18}", "Clasificación por edad del título"},
                {"4", "genero_afinidad", "numérico", "Σ desviaciones de estrellas por género de la película (leave-one-out, centrado en 3★)"},
                {"5", "director_afinidad", "numérico", "Desviación acumulada con ese director (leave-one-out)"},
                {"6", "nota_media_usuario", "numérico", "Media de estrellas del usuario (leave-one-out)"},
                {"7", "num_califs_usuario", "numérico", "Nº de calificaciones del usuario (leave-one-out)"},
                {"8", "popularidad_pelicula", "numérico", "Media de estrellas de la película en toda la base"},
                {"9", "num_califs_pelicula", "numérico", "Nº de calificaciones de la película"},
                {"10", "anio", "numérico", "Año de estreno"},
                {"11", "edad_minima", "numérico", "Edad mínima de la clasificación (ATP=0 … +18=18)"},
                {"12", "recomienda", "clase nominal {NO, SI}", "SI cuando las estrellas son ≥ 4 — lo que el árbol aprende a predecir"},
        };
        for (String[] a : attrs) {
            sb.append("<tr><td class=\"num\">").append(a[0]).append("</td><td><code>").append(esc(a[1])).append("</code></td>")
                    .append("<td>").append(esc(a[2])).append("</td><td>").append(esc(a[3])).append("</td></tr>");
        }
        sb.append("</tbody></table></div>")
                .append("<p class=\"muted small\">Los valores leave-one-out excluyen la fila objetivo para que el árbol no ")
                .append("aprenda «copiando» la etiqueta que debe predecir. Los nominales se declaran una sola vez en la ")
                .append("cabecera del <code>Instances</code> y el catálogo se persiste/lee en UTF-8, por eso tildes y eñes ")
                .append("(«Acción», «Ciencia ficción») llegan intactos a Weka.</p></section>");

        // ---------- configuración vigente
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><h2>4 · Configuración vigente del árbol</h2>")
                .append("<span class=\"muted small\">configurable por variables de entorno</span></div>")
                .append("<div class=\"table-wrap\"><table class=\"table\"><thead><tr><th>Parámetro J48 (Weka)</th><th>Valor actual</th><th>Variable / significado</th></tr></thead><tbody>")
                .append(row("Unpruned", cfg.pruned() ? "false (árbol PODADO)" : "true (sin podar)",
                        "WEKA_J48_PRUNED · poda pesimista con reemplazo de subárboles por hojas"))
                .append(row("ConfidenceFactor", String.format(Locale.ROOT, "%.2f", cfg.confidenceFactor()),
                        "WEKA_J48_CONFIDENCE · confianza para la poda (0.25 = estándar C4.5; menor poda más)"))
                .append(row("MinNumObj", Integer.toString(cfg.minNumObj()),
                        "WEKA_J48_MIN_OBJ · mínimo de instancias por hoja (-M de C4.5)"))
                .append(row("NumFolds", Integer.toString(cfg.folds()),
                        "WEKA_J48_FOLDS · folds de la poda interna (-N de C4.5)"))
                .append(row("Validación cruzada", eval != null ? "hasta 10 folds" : "n/d (sin modelo)",
                        "Evaluation.crossValidateModel sobre el conjunto completo"))
                .append(row("Relación", "cinematch-recomendacion", "Nombre del Instances de entrenamiento"))
                .append("</tbody></table></div>")
                .append("<p class=\"muted small\">Cambiar cualquiera de estas variables y reiniciar el servidor entrena un árbol distinto; ")
                .append("el modelo también se reconstruye solo cuando cambia la firma del almacén (calificaciones, películas o géneros).</p></section>");

        // ---------- el árbol aprendido
        Optional<String> tree = weka.treeText();
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><h2>5 · El árbol aprendido (salida real de Weka)</h2></div>");
        if (tree.isPresent()) {
            String t = tree.get();
            boolean truncated = t.length() > TREE_PREVIEW_CHARS;
            if (truncated) t = t.substring(0, TREE_PREVIEW_CHARS);
            sb.append("<details class=\"tree-details\">")
                    .append("<summary>Ver el árbol de decisión (").append(t.lines().count()).append(truncated ? "+ líneas, truncado" : " líneas").append(")</summary>")
                    .append("<pre class=\"tree-pre\">").append(esc(t)).append(truncated ? "\n… (truncado para la vista; entrena localmente para el texto completo)" : "").append("</pre></details>");
        } else {
            sb.append("<p class=\"empty\">Todavía no hay árbol entrenado; aparecerá aquí en cuanto haya suficientes calificaciones.</p>");
        }
        sb.append("</section>");

        // ---------- reglas que J48 nunca rompe
        sb.append("<section class=\"panel\"><div class=\"panel-head\"><h2>6 · Lo que J48 no decide (y quién lo hace)</h2></div>")
                .append("<ul class=\"didactic\">")
                .append("<li><strong>Permisos por rol.</strong> Antes de puntuar, los candidatos se filtran por visibilidad: el perfil <strong>Infantil</strong> solo recibe ATP/+7, el plan <strong>Estándar</strong> no recibe estrenos, y Staff/Premium ven todo. El árbol nunca «recomienda» contenido fuera de tu plan.</li>")
                .append("<li><strong>Ya vistas o calificadas.</strong> Se excluyen de cualquier lista de recomendaciones, decida lo que decida el árbol.</li>")
                .append("<li><strong>Arranque en frío.</strong> Con menos de 30 instancias o una sola clase, J48 se desactiva y el híbrido clásico toma el relevo; las fichas lo indican.</li>")
                .append("<li><strong>Diversidad.</strong> Máximo 3 títulos del mismo director por fila para que el árbol no sature la pantalla con una sola saga.</li>")
                .append("</ul>")
                .append("<div class=\"actions\"><a class=\"btn btn-primary\" href=\"/\">← Volver al inicio</a>")
                .append("<a class=\"btn btn-ghost\" href=\"/api/modelo\">Ver métricas en JSON</a></div>")
                .append("</section>");

        return Response.html(Html.page(req, "El algoritmo J48", "", sb.toString()));
    }

    private static String row(String param, String value, String meaning) {
        return "<tr><td><code>" + esc(param) + "</code></td><td>" + esc(value) + "</td><td class=\"small\">" + esc(meaning) + "</td></tr>";
    }

    private static String kpi(String label, String value, String hint) {
        return "<div class=\"kpi\"><span class=\"kpi-label\">" + esc(label) + "</span><strong>" + esc(value)
                + "</strong><span class=\"muted small\">" + esc(hint) + "</span></div>";
    }
}
