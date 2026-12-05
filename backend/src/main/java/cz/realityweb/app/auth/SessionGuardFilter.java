package cz.realityweb.app.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

@Component
public class SessionGuardFilter extends OncePerRequestFilter {
    private static final String USER_ATTRIBUTE = "RW_USER";
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private final CsrfTokenService csrfTokens;
    private final ObjectMapper objectMapper;

    public SessionGuardFilter(CsrfTokenService csrfTokens, ObjectMapper objectMapper) {
        this.csrfTokens = csrfTokens;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if (!path.startsWith("/api/") || path.startsWith("/api/public/")) {
            chain.doFilter(request, response);
            return;
        }
        if (!SAFE_METHODS.contains(request.getMethod())
                && !csrfTokens.valid(request, request.getHeader("X-CSRF-Token"))) {
            writeError(response, 403, "Požadavek vypršel. Obnovte stránku a zkuste akci znovu.");
            return;
        }

        if (!"/api/auth/login".equals(path)) {
            HttpSession session = request.getSession(false);
            Object value = session == null ? null : session.getAttribute(USER_ATTRIBUTE);
            if (!(value instanceof AuthUser user)) {
                writeError(response, 401, "Přihlášení vypršelo.");
                return;
            }
            if (path.startsWith("/api/admin/") && !user.isAdmin()) {
                writeError(response, 403, "K této části nemáte přístup.");
                return;
            }
            request.setAttribute("rw.authenticatedUser", user);
        }
        chain.doFilter(request, response);
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), Map.of("message", message));
    }
}
