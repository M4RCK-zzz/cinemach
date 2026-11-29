# CineMatch 🎬

Plataforma tipo streaming que **recomienda películas según tus gustos**, con 5 tipos de usuario, 277 películas con póster, panel de supervisión y administración completa. **100% Java 17**: sin Spring, sin base de datos externa, sin JavaScript. Única dependencia: Weka (J48).

## Inicio rápido (NetBeans)
1. *File → Open Project* → carpeta `cinematch`.
2. *Run* (F6) → abre http://localhost:8080
3. Entra con `admin` / `Admin2026!` (más cuentas en la guía).

## Características
- Motor de recomendación híbrido con **árbol de decisión J48 (Weka)** entrenado con las calificaciones:
  predice "recomendar / no recomendar" por película y usuario, con validación cruzada y explicación de cada sugerencia
  (además de contenido, colaborativo y popularidad como señales complementarias).
- **`/modelo` (didáctica del algoritmo):** estado real del modelo, precisión de validación cruzada, kappa, MAE,
  parámetros de poda (`WEKA_J48_*`), el árbol aprendido en texto y los 12 atributos — visible para cualquier cuenta.
  La ficha de cada película muestra qué opina J48 para ti (probabilidad, veredicto y señales exactas); el panel de staff
  incluye la tarjeta del modelo y `/api/modelo` expone las métricas en JSON.
- Roles: Administrador, Supervisor, Premium, Estándar, Infantil.
- 277 películas; pósters oficiales vía TMDB (opcional) o generados en Java.
- Calificaciones 1–5★, Mi lista, historial, reproducción simulada, búsqueda y filtros.
- Panel de métricas, auditoría y reportes CSV; CRUD de usuarios y catálogo.
- API JSON, health check, Docker, Render y Vercel listos.

## Estructura
```
src/main/java/com/cinematch/
├── App.java                 Punto de entrada
├── config/                  Configuración por variables de entorno
├── model/                   Movie, User, Role, Rating…
├── data/                    Persistencia en archivos + catálogo semilla
├── security/                PBKDF2, sesiones, bloqueo de intentos
├── ml/                      Motor Weka: J48 (weka.classifiers.trees.J48) + Evaluation
├── data/                    Persistencia en archivos (TSV/UTF-8) + catálogo semilla de 277 películas
├── service/                 Recomendador, catálogo, usuarios, pósters
└── web/                     Servidor HTTP, router, vistas y controladores
```

📘 **Despliegue y credenciales:** [GUIA_DESPLIEGUE.md](GUIA_DESPLIEGUE.md)
