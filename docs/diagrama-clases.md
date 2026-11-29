# Diagrama de clases — CineMatch

Entrega del curso — Oracle Academy / SENATI · 2026-11-29 · rama `arena/53a6504d-cinemach`.
Tres vistas: **(1)** modelo de dominio, **(2)** persistencia y servicios + motor ML, **(3)** capa web y seguridad.
Los miembros son los públicos reales del código (simplificados: se omiten genéricos anidados y parámetros largos).

## 1 · Modelo de dominio

```mermaid
classDiagram
    direction LR
    class Movie {
        <<record>>
        +int id
        +String title
        +String originalTitle
        +int year
        +List~String~ genres
        +String director
        +AgeRating ageRating
        +int minutes
        +String description
        +String posterUrl
        +int PREMIERE_FROM_YEAR$
        +isPremiere() boolean
        +hasGenre(String) boolean
        +durationLabel() String
        +withPosterUrl(String) Movie
    }
    class AgeRating {
        <<enum>>
        ATP MAS7 MAS13 MAS16 MAS18
        +minAge() int
        +label() String
        +fromLabel(String)$ AgeRating
    }
    class Role {
        <<enum>>
        ADMIN SUPERVISOR PREMIUM ESTANDAR INFANTIL
        +STANDARD_LIST_LIMIT$ int
        +label() String
        +isStaff() boolean
        +canPlayPremium() boolean
        +listLimit() int
        +maxAge() int
        +parse(String, Role)$ Role
    }
    class User {
        +String id
        +String username
        +Set~String~ favoriteGenres
        +favoriteGenres() Set~String~
        +setFavoriteGenres(Set~String~) void
        +displayName() String
        +email() String
        +active() boolean
        +role() Role
        +lastLogin() Instant
        +initials() String
    }
    class Rating {
        <<record>>
        +String userId
        +int movieId
        +int stars
        +Instant at
    }
    class Recommendation {
        <<record>>
        +Movie movie
        +double score
        +String reason
        +matchPercent() int
    }
    class ActivityEvent {
        <<record>>
        +Instant at
        +String username
        +String type
        +String detail
    }
    Movie --> AgeRating : "clasificación"
    User --> Role : "tipo de cuenta"
    Rating ..> Movie : "movieId references Movie.id"
    Recommendation --> Movie
    Rating ..> User : "userId references User.id"
```

## 2 · Persistencia, semilla y motor de recomendación (J48/Weka)

```mermaid
classDiagram
    direction LR
    class Database {
        <<final>>
        +load() synchronized void
        +movies() synchronized List~Movie~
        +movie(int) synchronized Optional~Movie~
        +movieCount() synchronized int
        +saveMovie(Movie) synchronized Movie
        +deleteMovie(int) synchronized boolean
        +allGenres() synchronized Set~String~
        +users() synchronized List~User~
        +user(String) synchronized Optional~User~
        +userByUsername(String) synchronized Optional~User~
        +saveUser(User) synchronized void
        +deleteUser(String) synchronized boolean
        +ratingsOf(String) synchronized Map
        +ratingOf(String, int) synchronized Optional~Integer~
        +rate(String, int, int) synchronized void
        +removeRating(String, int) synchronized void
        +totalRatings(boolean) synchronized int
        +watchedOf(String) synchronized Map
        +markWatched(String, int) synchronized void
        +totalViews() synchronized long
        +viewCounts() synchronized Map
        +myListOf(String) synchronized List~Integer~
        +inMyList(String, int) synchronized boolean
        +addToList(String, int) synchronized void
        +removeFromList(String, int) synchronized void
        +ratingMatrix() synchronized Map
        +setCommunity(Map) synchronized void
        +log(String, String, String) synchronized void
        +recentActivity(int) synchronized List~ActivityEvent~
        note for Database "TSV/UTF-8 en data/ · escrituras atómicas<br/>ratingMatrix() = reales + comunidad sintética"
    }
    class DataSeeder {
        <<final>>
        +SEED_USERS$ List~SeedUser~
        +seedUsersIfEmpty(Database)$ void
        +generateCommunity(List~Movie~)$ Map
        note for DataSeeder "Catálogo: 277 películas (ids 1–277)<br/>Comunidad: 64 usuarios · Random(20261129L)"
    }
    class RecommendationEngine {
        <<final>>
        -Database db
        -CatalogService catalog
        -J48Recommender j48
        +RecommendationEngine(Database, CatalogService)
        +recommendFor(User, int) List~Recommendation~
        +anchorFor(User) Optional~Movie~
        +becauseYouWatched(User, Movie, int) List~Recommendation~
        +similarTo(Movie, User, int) List~Recommendation~
        +trending(User, int) List~Movie~
        +topRated(User, int) List~Movie~
        +collaborativePredictions(String) Map
        +weka() J48Recommender
        +modelEvaluation() Optional~EvaluationSummary~
        note for RecommendationEngine "Híbrido: J48 (0.55) dominante<br/>+ contenido · colaborativo · popularidad<br/>excluye vistas · respeta rol"
    }
    class TasteProfile {
        <<static final class>>
        +build(User, Map, Set~Integer~, Database)$ TasteProfile
        +score(Movie) double
        +explain(Movie) String
    }
    class J48Recommender {
        <<final>>
        +DEFAULT_PRUNED$ boolean
        +DEFAULT_CONFIDENCE$ double
        +DEFAULT_MIN_NUM_OBJ$ int
        +DEFAULT_FOLDS$ int
        +J48Recommender(Database)
        +J48Recommender(Database, J48Config)
        +config() J48Config
        +isReady() synchronized boolean
        +probabilityRecommend(User, Movie) synchronized double
        +explain(User, Movie, double) synchronized String
        +insightFor(User, Movie) synchronized Optional~Insight~
        +treeText() synchronized Optional~String~
        +modelSummary() synchronized String
        +lastEvaluation() synchronized Optional~EvaluationSummary~
        note for J48Recommender "weka.classifiers.trees.J48<br/>entrenamiento perezoso + firma de datos<br/>leave-one-out · nominales UTF-8 declarados una vez"
    }
    class J48Config {
        <<record>>
        +boolean pruned
        +double confidenceFactor
        +int minNumObj
        +int folds
        +defaults()$ J48Config
        +fromEnvironment()$ J48Config
    }
    class EvaluationSummary {
        <<record>>
        +int trainingInstances
        +int positiveClass
        +int negativeClass
        +double accuracyPct
        +double kappa
        +double meanAbsoluteError
        +double weightedPrecision
        +double weightedRecall
        +oneLine() String
    }
    class FeatureValue {
        <<record>>
        +String attribute
        +String value
    }
    class Insight {
        <<record>>
        +double probability
        +boolean recommend
        +String explanation
        +List~FeatureValue~ features
    }
    class CatalogService {
        <<final>>
        +visibleTo(User) List~Movie~
        +canView(User, Movie) boolean
        +canPlay(User, Movie) boolean
        +search(User, String, String, String) List~Movie~
        +stats() Map
        +normalize(String)$ String
    }
    class MovieStats {
        <<record>>
        +double average
        +int count
        +long views
        +double bayesian
    }
    class UserService {
        <<final>>
        +login(String, String) Result
        +create(...) Result
        +updateProfile(User, ..., Set~String~) Result
        +changePassword(...) Result
        +resetPassword(...) Result
        +setActive(User, String, boolean) Result
        +changeRole(User, String, Role) Result
        +delete(User, String) Result
        +canManage(User, User) boolean
        +canAssignRole(User, Role) boolean
    }
    class Result {
        <<record>>
        +User user
        +String error
        +ok() boolean
    }
    class PosterService {
        <<final>>
        +externalUrl(Movie) Optional~String~
        +svg(Movie) String
        +prefetchAsync() void
        +forget(int) void
        +tmdbEnabled() boolean
    }
    RecommendationEngine *-- J48Recommender : "motor ML"
    RecommendationEngine --> CatalogService : "filtrado por rol"
    RecommendationEngine --> Database
    RecommendationEngine ..> TasteProfile : "contenido"
    RecommendationEngine ..> Recommendation : "devuelve"
    J48Recommender --> Database
    J48Recommender --> J48Config
    J48Recommender ..> EvaluationSummary : "tras cada CV"
    J48Recommender ..> Insight
    Insight o-- FeatureValue
    CatalogService --> Database
    CatalogService ..> MovieStats
    UserService --> Database
    UserService --> SessionManager : "sesión al entrar"
    UserService ..> Result
    Result o-- User
    PosterService --> Database
    DataSeeder ..> Database : "semilla inicial"
    DataSeeder ..> Movie : "catálogo"
```

## 3 · Capa web y seguridad

```mermaid
classDiagram
    direction LR
    class App {
        <<final>>
        +main(String[])$ void
        +bootstrap(AppConfig)$ AppContext
    }
    class AppContext {
        <<record>>
        +AppConfig config
        +Database db
        +SessionManager sessions
        +UserService users
        +CatalogService catalog
        +RecommendationEngine recommender
        +PosterService posters
        +Instant startedAt
    }
    class Router {
        <<final>>
        +get(String, Handler) void
        +post(String, Handler) void
        +get(String, Set~Role~, Handler) void
        +post(String, Set~Role~, Handler) void
        +publicGet(String, Handler) void
        +match(String, String) Optional~Match~
        +pathExists(String) boolean
    }
    class Route {
        <<record>>
        +String method
        +Pattern pattern
        +Handler handler
        +boolean publicRoute
        +Set~Role~ roles
    }
    class WebServer {
        <<final>>
        +WebServer(AppContext, Router)
        +start() void
        +stop() void
        note for WebServer "com.sun.net.httpserver · CSP estricta<br/>estáticos → sesión → ruta → auth → rol → CSRF"
    }
    class Request {
        <<final>>
        +user() User
        +query(String) String
        +pathInt(int) int
        +form(String) String
        +formInt(String, int) int
        +formAll(String) List~String~
        +session() Session
        +secure() boolean
    }
    class Response {
        <<final>>
        +html(String)$ Response
        +html(int, String)$ Response
        +json(int, String)$ Response
        +bytes(String, byte[])$ Response
    }
    class Html {
        <<final>>
        +esc(Object)$ String
        +page(Request, String, String, String)$ String
        +authPage(String, String)$ String
        +card(Movie)$ String
        +rowOfRecs(String, String, List~Recommendation~)$ String
        +rowOfMovies(String, String, List~Movie~, boolean)$ String
        +grid(List~Movie~)$ String
        +csrf(Request)$ String
        +errorPage(Request, int, String, String)$ String
    }
    class AuthController
    class CatalogController
    class ModelController {
        +register(Router) void
        note for ModelController "Ruta: /modelo (didáctica del árbol J48)"
    }
    class StaffController
    class AdminMoviesController
    class ApiController
    class SessionManager {
        <<final>>
        +COOKIE_NAME$ String
        +create(String) Session
        +find(String) Optional~Session~
        +invalidate(String) void
        +invalidateUser(String) void
        +activeCount() long
        +ttlSeconds() int
    }
    class Session {
        <<final inner>>
        +token() String
        +userId() String
        +csrf() String
        +expiresAt() Instant
        +flash(String) void
        +flash(String, String) void
        +consumeFlash()
    }
    class PasswordHasher {
        <<final>>
        +hash(String)$ String
        +verify(String, String)$ boolean
        +validateStrength(String)$ String
    }
    class LoginThrottle {
        <<final>>
        +isLocked(String) boolean
        +recordFailure(String) void
        +recordSuccess(String) void
        +lockMinutes() long
    }
    App --> AppContext : "bootstrap()"
    App --> Router : "registra controladores"
    App ..> WebServer : "start()"
    AppContext *-- Database
    AppContext *-- SessionManager
    AppContext *-- UserService
    AppContext *-- CatalogService
    AppContext *-- RecommendationEngine
    AppContext *-- PosterService
    WebServer --> Router
    WebServer --> AppContext
    Router o-- Route
    AuthController --> AppContext
    CatalogController --> AppContext
    ModelController --> AppContext
    StaffController --> AppContext
    AdminMoviesController --> AppContext
    ApiController --> AppContext
    AuthController ..> Html
    CatalogController ..> Html
    ModelController ..> Html
    StaffController ..> Html
    AdminMoviesController ..> Html
    SessionManager *-- Session
    UserService --> LoginThrottle
```

**Lectura rápida de las flechas:** `*--` composición · `o--` agregación · `-->` colaboración/uso · `..>` dependencia.

**Erratas inevitables:** se omiten constructores largos, genéricos anidados (`Map~String, Map~Integer, Integer~~`) y utilidades internas; los nombres y paquetes son exactos: `model`, `data`, `ml`, `service`, `web`, `web.controller`, `security`, `config`.
