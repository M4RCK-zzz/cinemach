# Modelo de recomendación J48 — CineMatch

Entrega del curso — Oracle Academy / SENATI · algoritmo **J48** (Weka) · 2026-11-29 · rama `arena/53a6504d-cinemach`.
Complementa a [`docs/arbol-de-decisiones.md`](arbol-de-decisiones.md) (cómo decide la app) y a [`docs/diagrama-clases.md`](diagrama-clases.md) (estructura de clases).
Todo lo descrito aquí sale del código de `main` / rama (`8d53fe8` o posterior): `src/main/java/com/cinematch/ml/J48Recommender.java`, `service/RecommendationEngine.java`, `data/DataSeeder.java`, `data/Database.java`.

---

## 1. Qué es y qué aprende

CineMatch usa un **árbol de decisión J48** —la implementación de Weka del algoritmo C4.5 de Quinlan (`weka.classifiers.trees.J48`, Weka 3.8.6)— como **clasificador binario supervisado**:

- **Entrada**: un par *(usuario, película)* que ya fue calificado, representado por **11 atributos** (§4).
- **Salida**: la clase `recomienda ∈ {NO, SI}`, definida como **`SI` si el usuario calificó la película con ≥ 4 estrellas**, `NO` en caso contrario.
- **Inferencia en caliente**: cuando un usuario ve una película aún no calificada, el árbol recibe el par y devuelve `P(recomienda = SI)` (frecuencia de clase en la hoja, suavizada por la poda).

No es filtrado colaborativo puro ni un modelo de regresión: es un **clasificador de margen recto** que aprende reglas del tipo «si `popularidad_pelicula ≤ 1.833` y `genero_afinidad > x`, entonces…».

---

## 2. Qué datos toma (y de dónde salen)

El entrenamiento usa **todas** las calificaciones visibles en `Database.ratingMatrix()` = calificaciones reales + comunidad sintética.

### 2.1 Calificaciones reales (10, semilla)

Insertadas en `DataSeeder.seedSampleRatings` la primera vez que arranca el almacén (persisten en `data/ratings.tsv`):

| Usuario (rol) | Calificaciones |
|---|---|
| `lucia` (Premium) | Inception 5 · Interstellar 5 · The Empire Strikes Back 5 · Blade Runner 4 · The Fifth Element 4 |
| `carlos` (Estándar) | Forrest Gump 5 · La vita è bella 5 · The Big Lebowski 4 |
| `sofia` (Infantil) | Toy Story 5 · Coco 5 |

### 2.2 Comunidad sintética (64 usuarios, ~2 081 calificaciones)

`DataSeeder.generateCommunity` crea **8 arquétipos de gusto × 8 usuarios** (`com-01`…`com-64`), **determinista** (`new Random(20261129L)` → mismas filas en cada arranque) y **solo en memoria** (no toca el disco):

- 8 arquétipos: Ciencia ficción/Fantasía/Aventura · Romance/Drama/Comedia · Animación/Familia/Fantasía · Terror/Suspense/Misterio · Acción/Crimen/Guerra · Drama/Historia/Guerra · Comedia/Musical/Romance · Documental/Deportes/Historia.
- Cada usuario: **30–45 calificaciones**, 75 % a películas de su arquétipo con reparto 45/35/15/2 % (5/4/3/2★) y 25 % al resto con reparto 10/25/35/20/10 % (5/4/3/2/1★), con dedup por película.
- Al descontar duplicados y calificaciones de películas eliminadas, quedan **≈ 2 081** efectivas → **≈ 2 091 instancias** de entrenamiento (2 081 comunidad + 10 semilla).

### 2.3 Reparto de clases

`SI = 1 387 (66.3 %)` · `NO = 704 (33.7 %)` · *baseline* (predecir siempre SI) = 66.3 %. Por eso las métricas de la validación cruzada deben leerse contra ese baseline, no contra 50 %.

> Las cifras exactas del arranque (N instancias y precisión CV10) se registran en los logs del primer acceso y se muestran en **`/modelo`** en el servidor desplegado. Este doc fija los números medidos con la réplica local de la semilla (ver `docs/arbol-de-decisiones.md` §B); el árbol real de producción lo imprime Weka en `/modelo`.

---

## 3. Una fila = un par (usuario, película) calificado

Cada calificación existente genera **una instancia**. Ejemplo (lucia, Inception, 5★):

| genero_principal | estreno | clasificacion_edad | genero_afinidad | … | recomienda |
|---|---|---|---|---|---|
| Ciencia ficción | NO | +13 | +1.83 | … | SI |

La clase se deriva **estrictamente** de las estrellas (`estrellas >= 4 ⇒ SI`), nunca se usa como atributo de entrada.

---

## 4. Los 11 atributos

| # | Atributo | Tipo | Cómo se calcula |
|---|---|---|---|
| 1 | `genero_principal` | nominal | Primer género declarado de la película (alfabeto ordenado de `allGenres()`; valor desconocido ⇒ primer valor permitido) |
| 2 | `estreno` | nominal `{NO, SI}` | Año ≥ 2022 (`Movie#isPremiere`, año `PREMIERE_FROM_YEAR`) |
| 3 | `clasificacion_edad` | nominal | `ATP · +7 · +13 · +16 · +18` (de `AgeRating.label()`) |
| 4 | `genero_afinidad` | numérico | Para los géneros de la película: suma de desviaciones (★−3) del usuario por género de la película, normalizada por √(nº géneros) |
| 5 | `director_afinidad` | numérico | Σ (★−3) de las calificaciones del usuario a películas de **ese mismo director** |
| 6 | `nota_media_usuario` | numérico | Media de estrellas del usuario |
| 7 | `num_califs_usuario` | numérico | Nº de calificaciones del usuario |
| 8 | `popularidad_pelicula` | numérico | Media de estrellas de la película en toda la base |
| 9 | `num_califs_pelicula` | numérico | Nº de calificaciones de la película |
| 10 | `anio` | numérico | Año de estreno |
| 11 | `edad_minima` | numérico | Edad mínima de la clasificación (ATP=0 … +18=18) |

### 4.1 Leave-one-out (anti-fuga)

Las features que resumen estadísticas del **propio par** se calculan excluyendo la fila objetivo del cálculo:

- `genero_afinidad` / `director_afinidad`: se resta la contribución de esta calificación (`perGenre` y `dev`).
- `nota_media_usuario` / `num_califs_usuario`: se excluye esta calificación de la media/conteo.
- `popularidad_pelicula` / `num_califs_pelicula`: se excluyen de la media/conteo global de la película.

Sin esto, el árbol podría «reconocer» su propia etiqueta y sobreajustar trivialmente (la diana estadística ya está en las features). En **predicción** no hay leave-one-out (aún no hay clase).

---

## 5. Cómo se entrena, paso a paso

1. **Perezoso (lazy)**: no se entrena en el arranque; ocurre en la **primera predicción** o en el primer vistazo a `/modelo` (`ensureModel()`).
2. **Firma del almacén**: `signature() = f(total de calificaciones REALES+comunidad, nº de películas, nº de usuarios, hash de géneros)`. Si la firma no cambió, el árbol se reutiliza; si cambió (alguien califica), **se reentrena solo**.
3. **Validación cruzada previa** con un J48 *independiente* (no contamina el modelo final): `folds = min(10, min(#NO, #SI))`, `Random(42)`, reporta precisión, κ (kappa), MAE, precisión/recall ponderadas. Si hay demasiadas pocas instancias de una clase, la CV se degrada graciosamente a `folds ≥ 2` o se omite (`EvaluationSummary = null`).
4. **Modelo final**: se entrena sobre **todo** el conjunto con `newJ48()`:
   - `unpruned = false` (equivalente a **podado = sí**, C4.5 con poda pesimista),
   - `confidenceFactor = 0.25` (menor ⇒ poda más agresiva),
   - `minNumObj = 2` (mínimo de instancias por hoja),
   - `numFolds = 3` (folds internos de la poda).
5. **Mínimo de datos**: `MIN_TRAINING_INSTANCES = 30` y ambas clases presentes; si no se cumple, el modelo queda **no disponible** y la app cae al híbrido clásico (contenido + colaborativo + popularidad) sin romperse.
6. **Concurrencia**: todo es `synchronized`; la firma se marca aunque el entrenamiento falle (no hay reintentos en bucle dentro de la misma petición).

**Variables de entorno** (sobreescriben los valores por defecto):

| Variable | Por defecto | Efecto |
|---|---|---|
| `WEKA_J48_PRUNED` | `true` | `false` ⇒ árbol **sin podar** |
| `WEKA_J48_CONFIDENCE` | `0.25` | Factor de confianza de la poda pesimista (0<f<1; otros valores se ignoran) |
| `WEKA_J48_MIN_OBJ` | `2` | Mínimo de instancias por hoja (≥1; otros valores se ignoran) |
| `WEKA_J48_FOLDS` | `3` | Folds internos de la poda (2–10; otros valores se ignoran) |

Al entrenar se registra: `J48 entrenado: N instancias · precisión CV10=…% · …` (Render → servicio → **Logs**).

---

## 6. Cómo lo consume la aplicación

### 6.1 Ranking (`RecommendationEngine.recommendFor`)

Con el modelo listo (`wJ48 = 0.55`):

```
puntaje = 0.55·P(recomienda=SI)   // árbol (señal principal)
        + 0.25·contenido          // TasteProfile (0.05 si el usuario no tiene historial)
        + ≤0.10·colaborativo      // CF ítem-ítem (acotado)
        + resto·popularidad       // bayesiano + log1p(vistas)·0.15
```

- Sin predicción (`-1`): se usa 0.5 (neutro). Con el modelo no listo, se usa el híbrido clásico (contenido 0.45 / popularidad / CF clásico).
- Candidatos: catálogo **visible para el rol**, excluyendo lo ya visto/calificado. Máx. **3 títulos por director** en el resultado (`diversify`).

### 6.2 En la ficha de la película (`/pelicula/{id}`)

`CatalogController` llama a `ctx.recommender().weka().insightFor(u, m)` → `Optional<Insight>`:

- `probability` (0..1) y veredicto (`recommend = p ≥ 0.5`, la decisión de la hoja),
- `explanation` («J48 · confianza 73% · porque te gusta Ciencia ficción» — cita el mejor género afín del par, o el director si `director_afinidad ≥ 1`, o la popularidad),
- **los 11 atributos exactos** que el árbol leyó para el par, con formato para tabla (`genero_principal`, `estreno`, …).

### 6.3 En el panel didáctico (`/modelo`, ver `WEB` §/modelo en la GUIA)

`ModelController` muestra: el **árbol J48 real** de producción (`J48.toString()`), las métricas de la validación cruzada (`EvaluationSummary`), la distribución de clases, el histograma/tabla de los 11 atributos y la explicación paso a paso del descenso del árbol para pares reales del catálogo. Es la mejor evidencia, en vivo, de que J48 está realmente en funcionamiento.

### 6.4 API pública

- `GET /api/peliculas` — incluye `"recomendaciones"` (prob J48 y razón) por película para el usuario autenticado según rol.
- El endpoint de salud `GET /health` expone `{"status":"UP","movies":277,"users":5,"tmdb":false,…}` y es el que usa Render para el health check.

---

## 7. Ejemplo de inferencia

Par (`lucia`, Inception): `genero_principal=Ciencia ficción · estreno=NO · clasificacion_edad=+13 · genero_afinidad≈+1.8 · director_afinidad≈+3 · nota_media_usuario=4.6 · num_califs_usuario=5 · popularidad_pelicula≈4.5 · num_califs_pelicula≈2 000 · anio=2010 · edad_minima=13` → el árbol desciende por sus nodos (el raíz aprendido en producción parte de `popularidad_pelicula`) y devuelve p. ej. `P(SI) ≈ 0.96` → chip «J48 · confianza 96% · porque te gusta Ciencia ficción».

El detalle completo del descenso (con los valores reales de la semilla y la comparación con la réplica local) está en `docs/arbol-de-decisiones.md` §B.

---

## 8. Despliegue en Render y ciclo de vida

- La imagen Docker corre `java -jar cinematch.jar` con `DATA_DIR=/app/data` (disco **efímero** en el plan Free). En cada arranque: se recrean catálogo, usuarios demo y **10 calificaciones semilla**; la comunidad sintética se regenera igual por determinismo ⇒ **el árbol entrenado es idéntico en cada arranque** (salvo calificaciones reales nuevas, que sí disparan reentrenamiento por firma).
- `tmdb:false` en producción (sin `TMDB_API_KEY`): los pósters son SVG generados en Java, no TMDB. El modelo no depende de TMDB.
- Para cambiar el comportamiento del árbol sin tocar código: Render → servicio → **Environment** → `WEKA_J48_*` → **Save & Deploy**.
- Para revisar qué aprendió: `/modelo` en vivo, o los logs del arranque («J48 entrenado: …»).

---

## 9. Limitaciones y sesgos (honestidad algorítmica)

1. **La comunidad es sintética**: 64 usuarios construidos a mano con 8 arquetipos y una distribución de estrellas fija. El árbol ha aprendido **esos patrones**, no comportamiento real de una audiencia. 10 calificaciones reales pesan ~0.5 %; su valor es didáctico y de arranque en frío, no estadístico.
2. **Riesgo de sobreajuste al generador**: las importancias dependen de la distribución sintética (género y popularidad dominan). Si llegaran calificaciones reales, la firma cambia y el árbol se reentrena con ellas, pero el arranque siempre empieza de la comunidad sintética.
3. **Las probabilidades son frecuencias de hoja**, no probabilidades calibradas; úsalas como *scores*, no como predicciones de negocio.
4. **Sin manejo de desbalance por pesos de clase** (`setClassWeights` no se usa): el árbol prefiere tender a SI (66 % prior). Se mitiga leyendo las métricas CV con el *baseline* en mente.
5. **AUC/Ps no optimizadas**: el árbol sirve para ordenar candidatas y explicar razones, no como clasificador de precisión última.
6. **Predicción NO contamina el entrenamiento**: `buildInstance` nunca inserta la clase prevista y la firma evita reentrenamientos ruidosos; aun así, cada calificación real nueva provoca un reentrenamiento completo en la siguiente petición (O(N) con N≈2 000, trivial).
7. **Leave-one-out del par objetivo**: protege el entrenamiento; la explicación del chip en la ficha usa el mismo cálculo **sin** LOO para reflejar lo que el árbol realmente verá en predicción.

---

## 10. Cómo verificarlo tú (reproducible)

```bash
# compila y corre los 12 tests (incluye legacyUsersTsvIsAccepted)
mvn clean test

# arranca local; el J48 se entrena en la primera predicción
mvn package && java -jar target/cinematch.jar
# → http://localhost:8080 (admin / Admin2026!)
```

Dónde mirar:

- `GET /modelo` (login admin): árbol real, CV, reparto de clases, diccionario de atributos.
- `GET /api/modelo` (JSON): mismos datos para auditoría.
- Logs del arranque/primer acceso: línea «J48 entrenado: …».
- `docs/arbol-de-decisiones.md` §B: árbol de referencia obtenido con una réplica local exacta de la semilla (Weka no está en este sandbox; en tu máquina, `/modelo` imprime el árbol de Weka genuino).

---

## 11. Archivos clave

| Archivo | Rol |
|---|---|
| `src/main/java/com/cinematch/ml/J48Recommender.java` | Construcción de instancias (LOO), CV, poda, `ensureModel`, `insightFor`, `treeText` |
| `src/main/java/com/cinematch/service/RecommendationEngine.java` | Mezcla 0.55/0.25/CF/popularidad, razones, diversificación por director |
| `src/main/java/com/cinematch/data/DataSeeder.java` | Catálogo semilla (277), calificaciones semilla (10), comunidad sintética (64×30–45) |
| `src/main/java/com/cinematch/data/Database.java` | `ratingMatrix()`, `totalRatings(true)`, persistencia TSV |
| `src/main/java/com/cinematch/web/controller/ModelController.java` | Panel didáctico `/modelo` (árbol, CV, atributos) |
| `src/main/java/com/cinematch/web/controller/ApiController.java` | `/poster/{id}` (SVG), `/health`, `/api/peliculas` |
| `pom.xml` | `weka-stable 3.8.6`, shade plugin, Java 17 |
