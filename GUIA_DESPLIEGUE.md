# Guía de despliegue — CineMatch

Plataforma de streaming con recomendaciones personalizadas, escrita **100% en Java 17** (sin frameworks web, sin base de datos externa; la única dependencia es Weka para el árbol de decisión J48). Esta guía cubre: ejecución en NetBeans, Docker local, Render y Vercel.

---

## 1. Credenciales iniciales

Se crean automáticamente la **primera vez** que arranca la aplicación (cuando `data/users.tsv` no existe).

| Rol | Usuario | Contraseña | Variable para cambiarla | Qué puede hacer |
|---|---|---|---|---|
| **Administrador** | `admin` | `Admin2026!` | `ADMIN_PASSWORD` | Todo: usuarios (incluido staff), catálogo de películas, panel, auditoría, reportes |
| **Supervisor** | `supervisor` | `Super2026!` | `SUPERVISOR_PASSWORD` | Panel de métricas, auditoría, reportes CSV; crear/activar/desactivar suscriptores y cambiar su plan |
| **Premium** | `lucia` | `Lucia2026!` | `PREMIUM_PASSWORD` | Catálogo completo con estrenos (2022+), lista ilimitada |
| **Estándar** | `carlos` | `Carlos2026!` | `ESTANDAR_PASSWORD` | Catálogo sin estrenos, lista de hasta 20 títulos |
| **Infantil** | `sofia` | `Sofia2026!` | `INFANTIL_PASSWORD` | Solo películas ATP y +7 |

También se puede iniciar sesión con el correo (`admin@cinematch.pe`, etc.).
Las cuentas nuevas creadas desde **/registro** son de tipo Estándar.

> **Seguridad:** las contraseñas se guardan con PBKDF2-SHA256 (120 000 iteraciones + sal). En un despliegue público define `ADMIN_PASSWORD` y `SUPERVISOR_PASSWORD` **antes del primer arranque** y pon `DEMO_MODE=false` para ocultar la tabla de cuentas demo del login. Las variables solo se aplican al crear los usuarios: después, cambia las contraseñas desde **Mi perfil** o **Usuarios**.

---

## 2. Requisitos

- **JDK 17 o superior** (probado con 17 y 21).
- **Apache NetBeans 17+** (trae Maven integrado).
- Para desplegar: cuenta en **GitHub**, **Render** y **Vercel** (todas tienen plan gratuito).
- Opcional: **Docker Desktop** para probar la imagen en tu PC.

---

## 3. Ejecutar en NetBeans

1. Descomprime `cinematch.zip`.
2. NetBeans → **File → Open Project** → selecciona la carpeta `cinematch` (aparece con el ícono de Maven).
3. Espera a que NetBeans descargue JUnit (la única dependencia, solo para pruebas).
4. Clic derecho en el proyecto → **Run** (o `F6`). Si pregunta la clase principal, elige `com.cinematch.App`.
5. En la consola verás `CineMatch listo en http://localhost:8080`. Abre esa dirección en el navegador.
6. Para correr las pruebas: clic derecho → **Test** (10 pruebas JUnit 5).

Los datos se guardan en la carpeta `data/` del proyecto. **Para reiniciar todo** (usuarios, calificaciones, catálogo) detén la app y borra esa carpeta.

### Desde la terminal (opcional)
```bash
mvn package
java -jar target/cinematch.jar
```

### Variables de entorno disponibles

| Variable | Por defecto | Descripción |
|---|---|---|
| `PORT` | `8080` | Puerto HTTP (Render lo define solo) |
| `DATA_DIR` | `data` | Carpeta donde se guardan los archivos de datos |
| `WEKA_J48_PRUNED` | `true` | `false` entrena el árbol J48 **sin podar** (unpruned) |
| `WEKA_J48_CONFIDENCE` | `0.25` | Factor de confianza de la poda pesimista (menor = poda más agresiva) |
| `WEKA_J48_MIN_OBJ` | `2` | Mínimo de instancias por hoja del árbol J48 |
| `WEKA_J48_FOLDS` | `3` | Folds para la poda interna del J48 |
| `TMDB_API_KEY` | — | Activa los pósters oficiales de TMDB (ver sección 7) |
| `TMDB_READ_TOKEN` | — | Alternativa a la anterior (token v4 "Read Access Token") |
| `COOKIE_SECURE` | `false` | `true` en producción con HTTPS |
| `DEMO_MODE` | `true` | `false` oculta las credenciales demo del login |
| `SESSION_HOURS` | `8` | Duración de la sesión |
| `APP_TIMEZONE` | `America/Lima` | Zona horaria de las fechas |
| `ADMIN_PASSWORD`, `SUPERVISOR_PASSWORD`, `PREMIUM_PASSWORD`, `ESTANDAR_PASSWORD`, `INFANTIL_PASSWORD` | ver tabla | Contraseñas iniciales |

### 3.1 El motor de recomendación J48 (Weka)

CineMatch recomienda con un **árbol de decisión J48** (`weka.classifiers.trees.J48`, la C4.5 de Quinlan implementada en Weka), entrenado con todas las calificaciones disponibles (usuarios reales + 64 perfiles sintéticos de la comunidad que se generan de forma determinista en el arranque y que nunca se guardan en disco).

- **Qué predice:** la clase nominal `recomienda ∈ {NO, SI}` (un par usuario–película vale `SI` cuando la calificación es ≥ 4 estrellas).
- **Atributos:** `genero_principal` y `clasificacion_edad` (nominales), `estreno` (nominal), y numéricos `genero_afinidad`, `director_afinidad`, `nota_media_usuario`, `num_califs_usuario`, `popularidad_pelicula`, `num_califs_pelicula`, `anio`, `edad_minima`. Las afinidades se calculan con *leave-one-out* para que la fila a predecir no se filtre a sí misma.
- **Nominales y UTF-8:** los valores nominales se declaran una sola vez en la cabecera del `Instances` y se reutilizan en entrenamiento y predicción; el catálogo se persiste en UTF-8 (TSV escapado) y Weka recibe `String` de Java ya decodificados.
- **Evaluación:** tras cada entrenamiento se corre una **validación cruzada (hasta 10 folds)** con un `weka.classifiers.Evaluation` independiente y las métricas (precisión, kappa, MAE) quedan disponibles en logs y vía `RecommendationEngine.modelEvaluation()`.
- **Reentrenamiento:** el modelo se entrena de forma perezosa y se reconstruye solo cuando cambia la "firma" del almacén (nº de calificaciones, nº de películas, conjunto de géneros).
- **Poda:** por defecto J48 se entrena **podado** (`WEKA_J48_PRUNED=true`, `WEKA_J48_CONFIDENCE=0.25`, `WEKA_J48_MIN_OBJ=2`, `WEKA_J48_FOLDS=3`). Con `WEKA_J48_PRUNED=false` el árbol no se poda.
- **Reglas por rol intactas:** el árbol jamás viola las reglas de negocio — los candidatos se filtran antes por visibilidad (edad del perfil Infantil, estrenos solo Premium/Staff) y se excluyen las películas ya vistas o calificadas.
- **Arranque en frío:** sin calificaciones suficientes (< 30 instancias o una sola clase), el motor cae al híbrido clásico (contenido + colaborativo + popularidad) y las fichas lo indican.
- **Documentación de entrega (Mermaid):** `docs/arbol-de-decisiones.md` (pipeline de decisión + árbol C4.5/J48 entrenado con los datos, con métricas reales), `docs/diagrama-clases.md` (tres vistas: dominio, ML/persistencia/servicios, web/seguridad) y `docs/modelo-j48.md` (informe técnico del modelo: datos, los 11 atributos, leave-one-out, CV/poda, consumo por la app, despliegue y limitaciones).
- **Didáctica en la web:** la ruta `/modelo` (cualquier usuario con sesión) explica el algoritmo paso a paso con el estado REAL del modelo: instancias, precisión de validación cruzada, kappa, MAE, parámetros de poda vigentes, la salida textual del árbol aprendido y las reglas que J48 no rompe. La ficha de cada película muestra qué opina J48 para ti (probabilidad, veredicto y los 11 atributos exactos que leyó), el panel de staff incluye una tarjeta con las métricas del modelo y `/api/modelo` expone las mismas métricas en JSON.

---

## 4. Docker (local)

```bash
docker build -t cinematch .
docker run -p 8080:8080 -v cinematch-data:/app/data cinematch
```
Abre http://localhost:8080. El volumen `cinematch-data` conserva los datos entre reinicios.

---

## 5. Desplegar en Render (Docker)

### 5.1 Subir el código a GitHub
```bash
cd cinematch
git init
git add .
git commit -m "CineMatch inicial"
git branch -M main
git remote add origin https://github.com/TU_USUARIO/cinematch.git
git push -u origin main
```

### 5.2 Opción A — Blueprint (recomendada)
1. En https://dashboard.render.com → **New → Blueprint**.
2. Conecta tu repositorio `cinematch`. Render lee `render.yaml`.
3. Te pedirá `ADMIN_PASSWORD`, `SUPERVISOR_PASSWORD` y `TMDB_API_KEY` (esta última puedes dejarla vacía).
4. **Apply**. El primer build tarda unos 4–6 minutos.

### 5.2 Opción B — Manual
1. **New → Web Service** → elige el repositorio.
2. **Language/Runtime:** `Docker`. **Instance type:** Free.
3. **Health Check Path:** `/health`.
4. En **Environment** agrega: `COOKIE_SECURE=true`, `ADMIN_PASSWORD=…`, `SUPERVISOR_PASSWORD=…` y opcionalmente `TMDB_API_KEY`.
5. **Create Web Service**.

### 5.3 Verificar
- `https://cinematch.onrender.com/health` debe responder `{"status":"UP","movies":277,...}`.
- Entra con `admin` y la contraseña que configuraste.

### 5.4 Importante sobre el plan gratuito
- **Se duerme tras 15 min sin tráfico**; la primera visita después tarda ~50 s en despertar.
- **El disco es efímero:** cada redeploy o reinicio vuelve a los datos iniciales (usuarios demo, catálogo de 277 películas). Para conservar datos usa un plan de pago con **Persistent Disk** montado en `/app/data` (bloque `disk` comentado en `render.yaml`).

---

## 6. Publicar en Vercel

Vercel **no ejecuta servidores Java** (solo Node, Python, Go, Ruby y sitios estáticos), así que la aplicación corre en Render y Vercel actúa como **proxy con tu dominio de Vercel**: todas las peticiones a `https://cinematch.vercel.app` se reenvían a Render. El usuario nunca ve la URL de Render; sesiones, formularios y pósters funcionan igual.

1. Edita `vercel/vercel.json` y reemplaza `https://cinematch.onrender.com` por **tu URL real de Render**.
2. Haz commit y push.
3. En https://vercel.com → **Add New → Project** → importa el mismo repositorio.
4. **Root Directory:** `vercel` (botón *Edit*). **Framework Preset:** `Other`. Deja vacíos Build Command y Output Directory.
5. **Deploy**. Abre `https://TU-PROYECTO.vercel.app`.

> Si Render está dormido, la primera carga por Vercel puede tardar o dar timeout; recarga después de unos segundos.

---

## 7. Pósters de las películas

La app siempre muestra un póster para cada una de las 277 películas, con este orden de prioridad:

1. **URL personalizada** cargada por el administrador en *Catálogo → Editar*.
2. **Póster oficial de TMDB** si configuras `TMDB_API_KEY`. Se buscan automáticamente por título original y año, se precargan en segundo plano al arrancar y quedan en caché (`data/poster-cache.tsv`).
3. **Póster generado en Java (SVG)**: diseño propio con colores según el género. Funciona sin internet ni claves.

**Obtener la clave de TMDB (gratis):** crea una cuenta en https://www.themoviedb.org → *Settings → API* → solicita una clave de tipo *Developer* → copia la **API Key (v3)** en la variable `TMDB_API_KEY`. Cuando está activa, el pie de página muestra la atribución que TMDB exige.

---

## 8. Cómo funciona el recomendador

Motor híbrido en `RecommendationEngine.java`:

- **Filtrado colaborativo usuario-usuario:** similitud de Pearson entre tus calificaciones y las de los demás espectadores (con penalización si comparten pocas películas); predice qué nota le darías a cada título.
- **Basado en contenido:** perfil de pesos por género y director que se arma con tus calificaciones (5★ suma, 1★ resta), lo que viste y los géneros favoritos que elegiste.
- **Popularidad:** promedio bayesiano + reproducciones, para usuarios nuevos ("arranque en frío").
- Los pesos se adaptan: cuanto más calificas, más pesa el colaborativo. La fila se diversifica (máx. 3 títulos del mismo director) y cada sugerencia trae su explicación ("Porque te gusta Ciencia ficción", "Porque disfrutaste Interestelar"...).
- Para que el colaborativo funcione desde el primer día, se genera una **comunidad simulada de 64 espectadores** (unas 2 400 calificaciones con semilla fija). No son cuentas y no pueden iniciar sesión.
- La **ficha de cada película** incluye el panel «¿Qué opina J48?»: probabilidad de la clase `recomienda`, veredicto, la explicación de la predicción y la tabla de señales exactas (afinidades, medias, popularidad…) que el árbol leyó para ti.

---

## 9. Rutas principales

| Ruta | Acceso | Descripción |
|---|---|---|
| `/` | Todos | Inicio con recomendaciones, "Porque te gustó…", Top 10, estrenos, filas por género |
| `/explorar` | Todos | Búsqueda por título/director/año, filtros por género y orden |
| `/pelicula/{id}` | Todos | Detalle, calificar 1–5★, Mi lista, reproducir, similares |
| `/mi-lista`, `/historial`, `/perfil` | Todos | Lista, historial y edición de perfil, gustos y contraseña |
| `/modelo` | Sesión iniciada | Panel didáctico del algoritmo J48: estado real, métricas CV, configuración de poda, árbol aprendido y atributos |
| `/panel` | Admin, Supervisor | KPIs, usuarios por tipo, interés por género, top, auditoría |
| `/usuarios` | Admin, Supervisor | Gestión de cuentas (con reglas por rol) |
| `/admin/peliculas` | Admin | CRUD del catálogo |
| `/api/recomendaciones?limit=10` | Sesión iniciada | JSON con recomendaciones |
| `/api/peliculas?q=&genero=` | Sesión iniciada | JSON del catálogo visible |
| `/api/modelo` | Sesión iniciada | JSON con las métricas del modelo J48 (validación cruzada, poda, clase) |
| `/health` | Público | Estado para Render |

---

## 10. Seguridad implementada

- Contraseñas con PBKDF2-HMAC-SHA256 + sal aleatoria; comparación en tiempo constante.
- Bloqueo de 5 minutos tras 5 intentos fallidos de inicio de sesión.
- Sesiones con token aleatorio de 256 bits, cookie `HttpOnly` + `SameSite=Lax` (+ `Secure` con HTTPS), regeneradas al iniciar sesión.
- Token **CSRF** en todos los formularios autenticados.
- Cabeceras: Content-Security-Policy estricta (sin JavaScript), X-Frame-Options, nosniff, HSTS, Referrer-Policy.
- Escapado de HTML en todas las vistas; protección contra *open redirect* e inyección de fórmulas en los CSV.
- Autorización por rol en cada ruta y en la capa de servicio (un supervisor no puede tocar cuentas del staff; no se puede eliminar al último administrador).
- Bitácora de auditoría de inicios de sesión, cambios administrativos, calificaciones y reproducciones (`data/activity.tsv`, exportable a CSV).

---

## 11. Solución de problemas

| Problema | Solución |
|---|---|
| `Address already in use` | Otro programa usa el puerto 8080. Cierra la otra instancia o define `PORT=8081`. |
| NetBeans no encuentra la clase principal | Clic derecho → Properties → Run → Main Class: `com.cinematch.App`. |
| Olvidé la contraseña del admin | Detén la app, borra la carpeta `data/` y vuelve a arrancar (se recrean los usuarios demo). |
| Los pósters salen "generados" en vez de oficiales | Falta `TMDB_API_KEY`, o la clave es inválida (revisa los logs: `TMDB respondió 401`). |
| En Render se perdieron los datos | Es normal en el plan Free (disco efímero). Usa Persistent Disk. |
| Vercel muestra error 504 | Render estaba dormido; espera ~1 min y recarga. |
| "El formulario expiró por seguridad" | La sesión caducó o se reinició el servidor: vuelve a iniciar sesión. |
