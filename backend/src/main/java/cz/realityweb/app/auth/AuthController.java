package cz.realityweb.app.auth;

import cz.realityweb.app.config.RuntimeConfigurationVault;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final JdbcTemplate jdbc;
    private final CsrfTokenService csrfTokens;
    private final RuntimeConfigurationVault vault;
    private final TotpService totp;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String version;
    private final ConcurrentHashMap<String, AttemptWindow> attempts = new ConcurrentHashMap<>();

    public AuthController(JdbcTemplate jdbc, CsrfTokenService csrfTokens, RuntimeConfigurationVault vault,
                          TotpService totp, @Value("${realityweb.version:unknown}") String version) {
        this.jdbc = jdbc;
        this.csrfTokens = csrfTokens;
        this.vault = vault;
        this.totp = totp;
        this.version = version;
    }

    @PostMapping("/auth/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        String username = request.username() == null ? "" : request.username().trim();
        if (username.isBlank() || request.password() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Uživatelské jméno nebo heslo není správné.");
        }
        String key = servletRequest.getRemoteAddr() + ":" + username.toLowerCase();
        AttemptWindow window = attempts.compute(key, (ignored, current) -> current == null || current.expired()
                ? new AttemptWindow() : current);
        if (window.count >= 8) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Příliš mnoho pokusů. Počkejte 15 minut.");

        UserRecord user;
        try {
            user = jdbc.queryForObject("""
                    SELECT id, username, email, password_hash, role, language, mfa_enabled, mfa_secret_enc, enabled
                    FROM rw_users WHERE lower(username) = lower(?)
                    """, (rs, row) -> new UserRecord(rs.getLong("id"), rs.getString("username"),
                    rs.getString("email"), rs.getString("password_hash"), rs.getString("role"),
                    rs.getString("language"), rs.getBoolean("mfa_enabled"), rs.getString("mfa_secret_enc"),
                    rs.getBoolean("enabled")), username);
        } catch (Exception ignored) {
            user = null;
        }

        if (user == null || !user.enabled() || !passwords.matches(request.password(), user.passwordHash())) {
            window.count++;
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Uživatelské jméno nebo heslo není správné.");
        }
        if (user.mfaEnabled()) {
            String secret = vault.decryptText(user.mfaSecret());
            if (request.code() == null || request.code().isBlank()) {
                return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("mfaRequired", true));
            }
            if (!totp.verify(secret, request.code())) {
                window.count++;
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Ověřovací kód není správný.");
            }
        }

        attempts.remove(key);
        if (servletRequest.getSession(false) != null) servletRequest.changeSessionId();
        HttpSession session = servletRequest.getSession(true);
        AuthUser authUser = new AuthUser(user.id(), user.username(), user.role(), user.language(), user.mfaEnabled());
        session.setAttribute("RW_USER", authUser);
        String token = csrfTokens.rotate(session);
        return ResponseEntity.ok(sessionDto(authUser, token));
    }

    @GetMapping("/auth/session")
    public Map<String, Object> session(@RequestAttribute("rw.authenticatedUser") AuthUser user,
                                       HttpServletRequest request) {
        return sessionDto(user, csrfTokens.token(request));
    }

    @PostMapping("/auth/logout")
    public Map<String, String> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        return Map.of("message", "Odhlášení proběhlo.");
    }

    @PatchMapping("/account/language")
    public Map<String, Object> language(@RequestAttribute("rw.authenticatedUser") AuthUser user,
                                        @RequestBody LanguageRequest request, HttpServletRequest servletRequest) {
        if (!"cs".equals(request.language()) && !"en".equals(request.language())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyberte češtinu nebo angličtinu.");
        }
        jdbc.update("UPDATE rw_users SET language = ? WHERE id = ?", request.language(), user.id());
        AuthUser updated = new AuthUser(user.id(), user.username(), user.role(), request.language(), user.mfaEnabled());
        servletRequest.getSession(false).setAttribute("RW_USER", updated);
        return sessionDto(updated, csrfTokens.token(servletRequest));
    }

    @PostMapping("/account/mfa/start")
    public Map<String, String> startMfa(@RequestAttribute("rw.authenticatedUser") AuthUser user, HttpSession session) {
        String secret = totp.newSecret();
        session.setAttribute("RW_PENDING_MFA", secret);
        return Map.of("secret", secret, "uri", totp.provisioningUri(user.username(), secret));
    }

    @PostMapping("/account/mfa/confirm")
    public Map<String, String> confirmMfa(@RequestAttribute("rw.authenticatedUser") AuthUser user,
                                          @RequestBody MfaCode code, HttpSession session) {
        Object pending = session.getAttribute("RW_PENDING_MFA");
        if (!(pending instanceof String secret) || !totp.verify(secret, code.code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ověřovací kód není správný.");
        }
        jdbc.update("UPDATE rw_users SET mfa_enabled = true, mfa_secret_enc = ? WHERE id = ?",
                vault.encryptText(secret), user.id());
        session.removeAttribute("RW_PENDING_MFA");
        AuthUser updated = new AuthUser(user.id(), user.username(), user.role(), user.language(), true);
        session.setAttribute("RW_USER", updated);
        return Map.of("message", "Vícefaktorové ověření bylo zapnuto.");
    }

    @PostMapping("/account/mfa/disable")
    public Map<String, String> disableMfa(@RequestAttribute("rw.authenticatedUser") AuthUser user,
                                          @RequestBody MfaDisableRequest request, HttpSession session) {
        if (request.code() == null || request.password() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zadejte heslo a kód z Authenticatoru.");
        }
        String passwordHash = jdbc.queryForObject("SELECT password_hash FROM rw_users WHERE id = ?", String.class, user.id());
        String secretEnc = jdbc.queryForObject("SELECT mfa_secret_enc FROM rw_users WHERE id = ?", String.class, user.id());
        if (!passwords.matches(request.password(), passwordHash) || !totp.verify(vault.decryptText(secretEnc), request.code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Heslo nebo ověřovací kód není správný.");
        }
        jdbc.update("UPDATE rw_users SET mfa_enabled = false, mfa_secret_enc = NULL WHERE id = ?", user.id());
        session.setAttribute("RW_USER", new AuthUser(user.id(), user.username(), user.role(), user.language(), false));
        return Map.of("message", "Vícefaktorové ověření bylo vypnuto.");
    }

    private Map<String, Object> sessionDto(AuthUser user, String csrfToken) {
        return Map.of("id", user.id(), "username", user.username(), "role", user.role(),
                "language", user.language(), "mfaEnabled", user.mfaEnabled(),
                "csrfToken", csrfToken, "version", version);
    }

    public record LoginRequest(String username, String password, String code) {}
    public record LanguageRequest(String language) {}
    public record MfaCode(String code) {}
    public record MfaDisableRequest(String password, String code) {}
    private record UserRecord(long id, String username, String email, String passwordHash, String role,
                              String language, boolean mfaEnabled, String mfaSecret, boolean enabled) {}
    private static final class AttemptWindow {
        private final long started = System.currentTimeMillis();
        private int count = 1;
        private boolean expired() { return System.currentTimeMillis() - started > 900_000; }
    }
}
