package com.cinematch.web;

import com.cinematch.model.User;
import com.cinematch.security.SessionManager.Session;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;

/** Envoltorio de {@link HttpExchange} con acceso cómodo a parámetros, cookies y sesión. */
public final class Request {

    private static final int MAX_BODY = 64 * 1024;

    private final HttpExchange exchange;
    private final String method;
    private final String path;
    private final Map<String, List<String>> query;
    private Map<String, List<String>> form;
    private Matcher pathMatch;
    private Session session;
    private User user;

    Request(HttpExchange exchange) {
        this.exchange = exchange;
        this.method = exchange.getRequestMethod().toUpperCase();
        String p = exchange.getRequestURI().getPath();
        this.path = p == null || p.isEmpty() ? "/" : p;
        this.query = parse(exchange.getRequestURI().getRawQuery());
    }

    public String method() { return method; }
    public String path() { return path; }
    public Session session() { return session; }
    public User user() { return user; }

    void setSession(Session s, User u) {
        this.session = s;
        this.user = u;
    }

    void setPathMatch(Matcher m) {
        this.pathMatch = m;
    }

    public String pathParam(int group) {
        return pathMatch == null ? null : pathMatch.group(group);
    }

    public int pathInt(int group) {
        try {
            return Integer.parseInt(pathParam(group));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    public String query(String name) {
        List<String> v = query.get(name);
        return v == null || v.isEmpty() ? null : v.get(0);
    }

    public String form(String name) {
        List<String> v = form().get(name);
        return v == null || v.isEmpty() ? null : v.get(0);
    }

    public String form(String name, String fallback) {
        String v = form(name);
        return v == null ? fallback : v;
    }

    public List<String> formAll(String name) {
        return form().getOrDefault(name, List.of());
    }

    public int formInt(String name, int fallback) {
        try {
            return Integer.parseInt(form(name, "").trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public String header(String name) {
        return exchange.getRequestHeaders().getFirst(name);
    }

    public String cookie(String name) {
        List<String> headers = exchange.getRequestHeaders().get("Cookie");
        if (headers == null) return null;
        for (String h : headers) {
            for (String part : h.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(name)) return kv[1];
            }
        }
        return null;
    }

    /** true si la petición llegó por HTTPS (directo o a través de un proxy como Render/Vercel). */
    public boolean secure() {
        String proto = header("X-Forwarded-Proto");
        return proto != null && proto.toLowerCase().startsWith("https");
    }

    private Map<String, List<String>> form() {
        if (form == null) {
            if (!"POST".equals(method)) {
                form = Collections.emptyMap();
            } else {
                try (InputStream in = exchange.getRequestBody()) {
                    byte[] body = in.readNBytes(MAX_BODY + 1);
                    if (body.length > MAX_BODY) throw new IllegalArgumentException("Formulario demasiado grande");
                    form = parse(new String(body, StandardCharsets.UTF_8));
                } catch (IOException e) {
                    form = Collections.emptyMap();
                }
            }
        }
        return form;
    }

    private static Map<String, List<String>> parse(String raw) {
        Map<String, List<String>> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            String[] kv = pair.split("=", 2);
            try {
                String k = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
                String v = kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
                map.computeIfAbsent(k, x -> new ArrayList<>()).add(v);
            } catch (IllegalArgumentException ignored) {
                // parámetro mal codificado: se ignora
            }
        }
        return map;
    }
}
