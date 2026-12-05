package cz.realityweb.app.config;

import java.util.Locale;
import java.util.Properties;

public final class SmtpSecurity {
    private SmtpSecurity() { }

    public static boolean isValid(String value) {
        return value != null && switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "NONE", "STARTTLS", "TLS" -> true;
            default -> false;
        };
    }

    public static String normalize(String value, int port) {
        if (value == null || value.isBlank()) return port == 465 ? "TLS" : "STARTTLS";
        return value.trim().toUpperCase(Locale.ROOT);
    }

    public static void apply(Properties properties, String value) {
        String security = normalize(value, 587);
        boolean startTls = "STARTTLS".equals(security);
        boolean tls = "TLS".equals(security);
        properties.put("mail.smtp.starttls.enable", Boolean.toString(startTls));
        properties.put("mail.smtp.starttls.required", Boolean.toString(startTls));
        properties.put("mail.smtp.ssl.enable", Boolean.toString(tls));
        if (tls) properties.put("mail.smtp.ssl.checkserveridentity", "true");
    }
}
