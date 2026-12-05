package cz.realityweb.app.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

@Component
public class CsrfTokenService {
    private static final String ATTRIBUTE = "RW_CSRF";
    private final SecureRandom random = new SecureRandom();

    public String token(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        Object existing = session.getAttribute(ATTRIBUTE);
        if (existing instanceof String value && !value.isBlank()) return value;
        String value = newToken();
        session.setAttribute(ATTRIBUTE, value);
        return value;
    }

    public boolean valid(HttpServletRequest request, String supplied) {
        HttpSession session = request.getSession(false);
        Object expected = session == null ? null : session.getAttribute(ATTRIBUTE);
        if (!(expected instanceof String value) || supplied == null) return false;
        return java.security.MessageDigest.isEqual(
                value.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public String rotate(HttpSession session) {
        String token = newToken();
        session.setAttribute(ATTRIBUTE, token);
        return token;
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
