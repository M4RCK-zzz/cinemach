package com.cinematch.web;

import com.cinematch.model.Role;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Enrutador simple por método + expresión regular, con roles requeridos por ruta. */
public final class Router {

    @FunctionalInterface
    public interface Handler {
        Response handle(Request req) throws Exception;
    }

    /** Acceso de la ruta: pública, cualquier usuario autenticado, o un conjunto de roles. */
    public record Route(String method, Pattern pattern, Handler handler, boolean publicRoute, Set<Role> roles) {
    }

    record Match(Route route, Matcher matcher) {
    }

    private final List<Route> routes = new ArrayList<>();

    public void publicGet(String regex, Handler h) {
        add("GET", regex, h, true, EnumSet.allOf(Role.class));
    }

    public void publicPost(String regex, Handler h) {
        add("POST", regex, h, true, EnumSet.allOf(Role.class));
    }

    public void get(String regex, Handler h) {
        add("GET", regex, h, false, EnumSet.allOf(Role.class));
    }

    public void post(String regex, Handler h) {
        add("POST", regex, h, false, EnumSet.allOf(Role.class));
    }

    public void get(String regex, Set<Role> roles, Handler h) {
        add("GET", regex, h, false, roles);
    }

    public void post(String regex, Set<Role> roles, Handler h) {
        add("POST", regex, h, false, roles);
    }

    private void add(String method, String regex, Handler h, boolean isPublic, Set<Role> roles) {
        routes.add(new Route(method, Pattern.compile("^" + regex + "$"), h, isPublic, roles));
    }

    Optional<Match> match(String method, String path) {
        for (Route r : routes) {
            Matcher m = r.pattern().matcher(path);
            if (m.matches() && (r.method().equals(method) || ("HEAD".equals(method) && "GET".equals(r.method()))))
                return Optional.of(new Match(r, m));
        }
        return Optional.empty();
    }

    boolean pathExists(String path) {
        return routes.stream().anyMatch(r -> r.pattern().matcher(path).matches());
    }
}
