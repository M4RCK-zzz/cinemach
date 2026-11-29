# CineMatch 🎬

Plataforma tipo streaming que **recomienda películas según tus gustos**, con 5 tipos de usuario, 240 películas con póster, panel de supervisión y administración completa. **100% Java 17**: sin Spring, sin base de datos externa, sin JavaScript. Solo el JDK.

## Inicio rápido (NetBeans)
1. *File → Open Project* → carpeta `cinematch`.
2. *Run* (F6) → abre http://localhost:8080
3. Entra con `admin` / `Admin2026!` (más cuentas en la guía).

## Características
- Recomendador híbrido (colaborativo + contenido + popularidad) con explicación de cada sugerencia.
- Roles: Administrador, Supervisor, Premium, Estándar, Infantil.
- 240 películas; pósters oficiales vía TMDB (opcional) o generados en Java.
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
├── service/                 Recomendador, catálogo, usuarios, pósters
└── web/                     Servidor HTTP, router, vistas y controladores
```

📘 **Despliegue y credenciales:** [GUIA_DESPLIEGUE.md](GUIA_DESPLIEGUE.md)
