package com.cinematch.service;

import com.cinematch.data.Database;
import com.cinematch.model.Role;
import com.cinematch.model.User;
import com.cinematch.security.LoginThrottle;
import com.cinematch.security.PasswordHasher;
import com.cinematch.security.SessionManager;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Autenticación, registro y administración de cuentas con reglas de permisos por rol. */
public final class UserService {

    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9._-]{3,30}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final Database db;
    private final SessionManager sessions;
    private final LoginThrottle throttle = new LoginThrottle(5, Duration.ofMinutes(5));

    public UserService(Database db, SessionManager sessions) {
        this.db = db;
        this.sessions = sessions;
    }

    /** Resultado de una operación: usuario o mensaje de error. */
    public record Result(User user, String error) {
        static Result ok(User u) { return new Result(u, null); }
        static Result fail(String msg) { return new Result(null, msg); }
        public boolean ok() { return error == null; }
    }

    public Result login(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isEmpty())
            return Result.fail("Ingresa tu usuario y contraseña.");
        if (throttle.isLocked(username))
            return Result.fail("Demasiados intentos fallidos. Intenta de nuevo en " + throttle.lockMinutes() + " minutos.");
        Optional<User> found = db.userByUsername(username).or(() -> db.userByEmail(username));
        if (found.isEmpty() || !PasswordHasher.verify(password, found.get().passwordHash())) {
            throttle.recordFailure(username);
            db.log(username, "LOGIN_FALLIDO", "Credenciales inválidas");
            return Result.fail("Usuario o contraseña incorrectos.");
        }
        User u = found.get();
        if (!u.active()) {
            db.log(u.username(), "LOGIN_BLOQUEADO", "Cuenta desactivada");
            return Result.fail("Tu cuenta está desactivada. Contacta al administrador.");
        }
        throttle.recordSuccess(username);
        u.setLastLogin(Instant.now());
        db.saveUser(u);
        db.log(u.username(), "LOGIN", "Inicio de sesión (" + u.role().label() + ")");
        return Result.ok(u);
    }

    /** Registro público: siempre crea cuentas Estándar. */
    public Result register(String username, String name, String email, String password, String confirm) {
        return create(username, name, email, password, confirm, Role.ESTANDAR, null);
    }

    public Result create(String username, String name, String email, String password, String confirm,
                         Role role, User actor) {
        if (actor != null && !canAssignRole(actor, role)) return Result.fail("No tienes permiso para crear usuarios con rol " + role.label() + ".");
        String err = validate(username, name, email);
        if (err != null) return Result.fail(err);
        if (confirm != null && !password.equals(confirm)) return Result.fail("Las contraseñas no coinciden.");
        String pw = PasswordHasher.validateStrength(password);
        if (pw != null) return Result.fail(pw);
        if (db.userByUsername(username).isPresent()) return Result.fail("Ese nombre de usuario ya está en uso.");
        if (db.userByEmail(email).isPresent()) return Result.fail("Ese correo ya está registrado.");
        User u = new User(UUID.randomUUID().toString(), username.trim(), name.trim(), email.trim().toLowerCase(), role,
                PasswordHasher.hash(password), true, new LinkedHashSet<>(), Instant.now(), null);
        db.saveUser(u);
        db.log(actor == null ? u.username() : actor.username(), "USUARIO_CREADO", u.username() + " (" + role.label() + ")");
        return Result.ok(u);
    }

    public Result updateProfile(User u, String name, String email, Set<String> genres) {
        if (name == null || name.isBlank() || name.length() > 60) return Result.fail("El nombre es obligatorio (máx. 60 caracteres).");
        if (email == null || !EMAIL.matcher(email.trim()).matches()) return Result.fail("Correo electrónico inválido.");
        Optional<User> other = db.userByEmail(email);
        if (other.isPresent() && !other.get().id().equals(u.id())) return Result.fail("Ese correo ya está registrado.");
        u.setDisplayName(name.trim());
        u.setEmail(email.trim().toLowerCase());
        u.setFavoriteGenres(genres);
        db.saveUser(u);
        db.log(u.username(), "PERFIL", "Actualizó su perfil y gustos");
        return Result.ok(u);
    }

    public Result changePassword(User u, String current, String next, String confirm) {
        if (!PasswordHasher.verify(current, u.passwordHash())) return Result.fail("La contraseña actual no es correcta.");
        if (!next.equals(confirm)) return Result.fail("Las contraseñas nuevas no coinciden.");
        String pw = PasswordHasher.validateStrength(next);
        if (pw != null) return Result.fail(pw);
        u.setPasswordHash(PasswordHasher.hash(next));
        db.saveUser(u);
        db.log(u.username(), "PASSWORD", "Cambió su contraseña");
        return Result.ok(u);
    }

    // ------------------------------------------------------------ acciones administrativas

    /** Admin gestiona a todos; Supervisor solo a suscriptores (no al staff). */
    public boolean canManage(User actor, User target) {
        if (actor.id().equals(target.id())) return false;
        if (actor.role() == Role.ADMIN) return true;
        return actor.role() == Role.SUPERVISOR && target.role().isSubscriber();
    }

    public boolean canAssignRole(User actor, Role role) {
        if (actor.role() == Role.ADMIN) return true;
        return actor.role() == Role.SUPERVISOR && role.isSubscriber();
    }

    public Result setActive(User actor, String targetId, boolean active) {
        User t = db.user(targetId).orElse(null);
        if (t == null) return Result.fail("Usuario no encontrado.");
        if (!canManage(actor, t)) return Result.fail("No tienes permiso sobre esta cuenta.");
        t.setActive(active);
        db.saveUser(t);
        if (!active) sessions.invalidateUser(t.id());
        db.log(actor.username(), active ? "USUARIO_ACTIVADO" : "USUARIO_DESACTIVADO", t.username());
        return Result.ok(t);
    }

    public Result changeRole(User actor, String targetId, Role role) {
        if (role == null) return Result.fail("Tipo de cuenta inválido.");
        User t = db.user(targetId).orElse(null);
        if (t == null) return Result.fail("Usuario no encontrado.");
        if (!canManage(actor, t) || !canAssignRole(actor, role)) return Result.fail("No tienes permiso para asignar ese rol.");
        Role old = t.role();
        t.setRole(role);
        db.saveUser(t);
        sessions.invalidateUser(t.id());
        db.log(actor.username(), "ROL_CAMBIADO", t.username() + ": " + old.label() + " → " + role.label());
        return Result.ok(t);
    }

    public Result resetPassword(User actor, String targetId, String newPassword) {
        User t = db.user(targetId).orElse(null);
        if (t == null) return Result.fail("Usuario no encontrado.");
        if (!canManage(actor, t)) return Result.fail("No tienes permiso sobre esta cuenta.");
        String pw = PasswordHasher.validateStrength(newPassword);
        if (pw != null) return Result.fail(pw);
        t.setPasswordHash(PasswordHasher.hash(newPassword));
        db.saveUser(t);
        sessions.invalidateUser(t.id());
        db.log(actor.username(), "PASSWORD_RESET", t.username());
        return Result.ok(t);
    }

    public Result delete(User actor, String targetId) {
        User t = db.user(targetId).orElse(null);
        if (t == null) return Result.fail("Usuario no encontrado.");
        if (actor.role() != Role.ADMIN || actor.id().equals(t.id())) return Result.fail("Solo un administrador puede eliminar cuentas (y no la propia).");
        long admins = db.users().stream().filter(x -> x.role() == Role.ADMIN).count();
        if (t.role() == Role.ADMIN && admins <= 1) return Result.fail("No se puede eliminar al último administrador.");
        sessions.invalidateUser(t.id());
        db.deleteUser(t.id());
        db.log(actor.username(), "USUARIO_ELIMINADO", t.username());
        return Result.ok(t);
    }

    private static String validate(String username, String name, String email) {
        if (username == null || !USERNAME.matcher(username.trim()).matches())
            return "El usuario debe tener 3 a 30 caracteres: letras, números, punto, guion o guion bajo.";
        if (name == null || name.isBlank() || name.length() > 60) return "El nombre es obligatorio (máx. 60 caracteres).";
        if (email == null || !EMAIL.matcher(email.trim()).matches()) return "Correo electrónico inválido.";
        return null;
    }
}
