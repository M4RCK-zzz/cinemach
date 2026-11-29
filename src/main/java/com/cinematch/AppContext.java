package com.cinematch;

import com.cinematch.config.AppConfig;
import com.cinematch.data.Database;
import com.cinematch.security.SessionManager;
import com.cinematch.service.CatalogService;
import com.cinematch.service.PosterService;
import com.cinematch.service.RecommendationEngine;
import com.cinematch.service.UserService;

import java.time.Instant;

/** Contenedor de dependencias de la aplicación (inyección manual, sin frameworks). */
public record AppContext(AppConfig config, Database db, SessionManager sessions, UserService users,
                         CatalogService catalog, RecommendationEngine recommender, PosterService posters,
                         Instant startedAt) {
}
