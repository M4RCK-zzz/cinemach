# Árbol de decisiones en CineMatch

Entrega del curso — Oracle Academy / SENATI · algoritmo **J48** (Weka) · 2026-11-29 · rama `arena/53a6504d-cinemach`.

CineMatch tiene **dos árboles de decisión** distintos (y complementarios):

1. **La lógica de decisión de la app** — «árbol» de reglas por rol, visibilidad y exclusión de ya-vistos.
2. **El árbol J48 (C4.5) entrenado con los datos** — el clasificador Weka que predice «¿recomendar esta película a este usuario?».

---

## Parte A — Cómo decide CineMatch qué recomendarte

```mermaid
flowchart TD
    A["Usuario abre Inicio (/) o una ficha (/pelicula/id)"] --> B{"¿Rol de la cuenta?"}
    B -->|"Infantil"| C["Solo contenido ATP y +7"]
    B -->|"Estándar"| D["Catálogo sin estrenos (año < 2022)<br/>Mi lista hasta 20 títulos"]
    B -->|"Premium · Supervisor · Admin"| E["Catálogo completo, incluidos estrenos"]
    C --> F["Excluir deltas: películas ya vistas o calificadas"]
    D --> F
    E --> F
    F --> G{"¿Hay ≥ 30 instancias<br/>y ambas clases?"}
    G -->|"No (arranque en frío)"| H["Híbrido clásico:<br/>contenido + colaborativo + popularidad"]
    G -->|"Sí"| I["J48 (Weka) desciende por el árbol aprendido<br/>con 11 atributos del par (usuario, película)<br/>y devuelve P(recomienda=SI) de la hoja"]
    I --> J["Puntaje híbrido:<br/>0.55·J48 + 0.25·contenido<br/>+ ≤0.10·colaborativo + resto popularidad"]
    H --> K["Ranking por puntaje + diversificación<br/>(máx. 3 títulos por director)"]
    J --> K
    K --> L["«% para ti» y explicación:<br/>«J48 · confianza 82% · porque te gusta Ciencia ficción»"]
```

**Reglas que ningún árbol puede violar:** visibilidad por rol (Infantil ATP/+7, Estándar sin estrenos), exclusión de vistas/calificadas, máximo 3 por director.

---

## Parte B — El árbol J48 entrenado con los datos de CineMatch

### B.1 Qué aprende el modelo

| | |
|---|---|
| **Conjunto de entrenamiento** | **2 091 instancias** = 2 081 comunidad sintética (64 perfiles, `Random(20261129L)`) + **10** semilla (lucia 5, carlos 3, sofia 2) |
| **Clase** | `recomienda ∈ {NO, SI}` — `SI` si estrellas ≥ 4 → **SI = 1 387 (66.3 %)** · NO = 704 (33.7 %) · baseline mayoría = 66.3 % |
| **Atributos** | 11 (ver tabla en el README §3.1 de la GUIA): 3 nominales (`genero_principal`, `estreno`, `clasificacion_edad`) + 8 numéricos (leave-one-out: afinidades por género/director, media y #calificaciones del usuario, popularidad y #calificaciones de la película, `anio`, `edad_minima`) |
| **Algoritmo** | J48 = C4.5 de Quinlan en Weka (`weka.classifiers.trees.J48`): particiones por ganancia de información normalizada (*gain ratio*) + poda pesimista (`confidenceFactor=0.25`, `minNumObj=2`, `folds=3`) |
| **Evaluación en la app** | Validación cruzada interna al arrancar (hasta 10 folds) vía `weka.classifiers.Evaluation`; métricas visibles en `/modelo`, `/panel` y `/api/modelo` |

### B.2 Dos «árboles Weka» y esta réplica — léelo antes de usar los números

1. **El árbol J48 (Weka) real** se entrena al arrancar la app (lazy) y su texto está en **`/modelo` → sección 5 «El árbol aprendido (salida real de Weka)»** y en el log (`J48 entrenado: …`). Este sandbox no tiene JDK, así que ese texto exacto no se pudo extraer aquí; lo que sí se pudo hacer (y se hizo) es reentrenar un **análogo C4.5** fuera de la app con *los mismos datos, atributos y criterio* (gain ratio + poda pesimista), cuya salida se muestra abajo.
2. El análogo es **Python puro** (`/tmp/j48sim`, no forma parte del jar): reimplementa `java.util.Random` (LCG de 48 bits) para reproducir bit a bit la comunidad sintética (2 081 calificaciones) y las calificaciones semilla (10), aplica el mismo cálculo leave-one-out y entrena el árbol.

### B.3 Resultado del análogo entrenado (números reales, 2026-11-29)

| Métrica | Valor |
|---|---|
| Nodos / hojas | **45 nodos · 23 hojas** |
| Raíz | `popularidad_pelicula ≤ 1.833` |
| Profundidad máx. | 12 (árbol muy sesgado: una rama principal) |
| Precisión resubstitution | **71.1 %** (baseline mayoría 66.3 %) |
| CV 5 folds (estratificado) | **67.6 % ± 1.9** |
| Tamaño del split por atributo | `nota_media_usuario` ×11 · `genero_afinidad` ×7 · `num_califs_pelicula` ×2 · `popularidad_pelicula` ×1 · `num_califs_usuario` ×1 |
| Atributos no usados por este árbol | `genero_principal`, `estreno`, `clasificacion_edad`, `director_afinidad`, `anio`, `edad_minima` |

**Lectura honesta:** la señal aprendible de la comunidad sintética es débil (límites de un catálogo con gustos asignados aleatoriamente por arquétipo), así que el árbol apenas supera al baseline. Weka J48 puede diferir — misma idea de gain ratio, pero poda y manejo de empates/numéricos distintos, y evaluación con CV sobre el conjunto completo. Por eso en CineMatch J48 pesa **0.55** y no 1.0.

### B.4 Diagrama del árbol (primeros 6 niveles; «… subárbol» = continúa en el texto completo)

```mermaid
flowchart TD
    n1{"popularidad_pelicula ≤ 1.833?"}
    n2[/"«NO»  n=2"/]
    n1 -->|"<= 1.833"| n2
    n3{"nota_media_usuario ≤ 3.493?"}
    n1 -->|"> 1.833"| n3
    n4[/"«SI»  n=38"/]
    n3 -->|"<= 3.493"| n4
    n5{"nota_media_usuario ≤ 4.393?"}
    n3 -->|"> 3.493"| n5
    n6{"nota_media_usuario ≤ 4.203?"}
    n5 -->|"<= 4.393"| n6
    n7{"genero_afinidad ≤ 6.77?"}
    n6 -->|"<= 4.203"| n7
    n8{"num_califs_pelicula ≤ 17.5?"}
    n7 -->|"<= 6.77"| n8
    n9["… subárbol (n=713)"]
    n8 -->|"<= 17.5"| n9
    n10[/"«SI»  n=3"/]
    n8 -->|"> 17.5"| n10
    n11{"nota_media_usuario ≤ 3.524?"}
    n7 -->|"> 6.77"| n11
    n12[/"«SI»  n=15"/]
    n11 -->|"<= 3.524"| n12
    n13["… subárbol (n=1292)"]
    n11 -->|"> 3.524"| n13
    n14[/"«NO»  n=18"/]
    n6 -->|"> 4.203"| n14
    n15[/"«SI»  n=10"/]
    n5 -->|"> 4.393"| n15
```

### B.5 Árbol completo (texto del análogo, tal cual sale el entrenador)

<details><summary>Árbol de decisión completo (23 hojas)</summary>

```text
popularidad_pelicula ?
├─ <= 1.833
    → NO  (n=2, err=0)
├─ > 1.833
    nota_media_usuario ?
    ├─ <= 3.493
        → SI  (n=38, err=0)
    ├─ > 3.493
        nota_media_usuario ?
        ├─ <= 4.393
            nota_media_usuario ?
            ├─ <= 4.203
                genero_afinidad ?
                ├─ <= 6.77
                    num_califs_pelicula ?
                    ├─ <= 17.5
                        genero_afinidad ?
                        ├─ <= -1.101
                            → SI  (n=2, err=0)
                        ├─ > -1.101
                            nota_media_usuario ?
                            ├─ <= 4.191
                                genero_afinidad ?
                                ├─ <= 6.716
                                    num_califs_pelicula ?
                                    ├─ <= 1.5
                                        → NO  (n=3, err=0)
                                    ├─ > 1.5
                                        nota_media_usuario ?
                                        ├─ <= 3.524
                                            num_califs_usuario ?
                                            ├─ <= 31.5
                                                → SI  (n=17, err=0)
                                            ├─ > 31.5
                                                → SI  (n=15, err=7)
                                        ├─ > 3.524
                                            genero_afinidad ?
                                            ├─ <= 6.674
                                                → NO  (n=666, err=304)
                                            ├─ > 6.674
                                                → SI  (n=5, err=1)
                                ├─ > 6.716
                                    → NO  (n=3, err=0)
                            ├─ > 4.191
                                → SI  (n=2, err=0)
                    ├─ > 17.5
                        → SI  (n=3, err=0)
                ├─ > 6.77
                    nota_media_usuario ?
                    ├─ <= 3.524
                        → SI  (n=15, err=0)
                    ├─ > 3.524
                        nota_media_usuario ?
                        ├─ <= 4.189
                            nota_media_usuario ?
                            ├─ <= 4.166
                                nota_media_usuario ?
                                ├─ <= 4.154
                                    genero_afinidad ?
                                    ├─ <= 22.38
                                        nota_media_usuario ?
                                        ├─ <= 3.597
                                            nota_media_usuario ?
                                            ├─ <= 3.565
                                                → SI  (n=17, err=5)
                                            ├─ > 3.565
                                                → NO  (n=8, err=0)
                                        ├─ > 3.597
                                            → SI  (n=1236, err=287)
                                    ├─ > 22.38
                                        → SI  (n=5, err=0)
                                ├─ > 4.154
                                    → SI  (n=8, err=0)
                            ├─ > 4.166
                                genero_afinidad ?
                                ├─ <= 13.64
                                    genero_afinidad ?
                                    ├─ <= 11.33
                                        → NO  (n=2, err=0)
                                    ├─ > 11.33
                                        → SI  (n=4, err=0)
                                ├─ > 13.64
                                    → NO  (n=6, err=0)
                        ├─ > 4.189
                            → SI  (n=6, err=0)
            ├─ > 4.203
                → NO  (n=18, err=0)
        ├─ > 4.393
            → SI  (n=10, err=0)
```

</details>

### B.6 Cómo obtener el árbol J48 real (Weka) en tu máquina

```bash
git checkout arena/53a6504d-cinemach
mvn package
java -jar target/cinematch.jar     # log: "J48 entrenado: N instancias · precisión CV10=…% · …"
# navegador → http://localhost:8080 → /modelo → sección 5 «El árbol aprendido (salida real de Weka)»
```
