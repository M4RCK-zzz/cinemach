package com.cinematch.web;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Respuesta HTTP inmutable en su contenido; se construye con los métodos de fábrica. */
public final class Response {

    private final int status;
    private final String contentType;
    private final byte[] body;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private final List<String> cookies = new ArrayList<>();

    private Response(int status, String contentType, byte[] body) {
        this.status = status;
        this.contentType = contentType;
        this.body = body;
    }

    public static Response html(String html) {
        return html(200, html);
    }

    public static Response html(int status, String html) {
        return new Response(status, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
    }

    public static Response text(int status, String text) {
        return new Response(status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    public static Response json(int status, String json) {
        return new Response(status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    public static Response bytes(String contentType, byte[] data) {
        return new Response(200, contentType, data);
    }

    public static Response redirect(String location) {
        Response r = new Response(303, null, new byte[0]);
        r.headers.put("Location", location);
        return r;
    }

    /** Redirección temporal 302 (para imágenes externas). */
    public static Response found(String location) {
        Response r = new Response(302, null, new byte[0]);
        r.headers.put("Location", location);
        return r;
    }

    public Response header(String name, String value) {
        headers.put(name, value);
        return this;
    }

    public Response cookie(String setCookie) {
        cookies.add(setCookie);
        return this;
    }

    public int status() { return status; }
    public String contentType() { return contentType; }
    public byte[] body() { return body; }
    public Map<String, String> headers() { return headers; }
    public List<String> cookies() { return cookies; }
}
