package cz.realityweb.app.auth;

public record AuthUser(long id, String username, String role, String language, boolean mfaEnabled) {
    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
