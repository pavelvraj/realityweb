package cz.realityweb.app.api;

import cz.realityweb.app.auth.CsrfTokenService;
import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.util.Map;
import java.util.Properties;

@RestController
@RequestMapping("/api/public/bootstrap")
public class BootstrapController {
    private final RuntimeConfigurationVault vault;
    private final CsrfTokenService csrfTokens;
    private final String version;

    public BootstrapController(RuntimeConfigurationVault vault, CsrfTokenService csrfTokens,
                               @Value("${realityweb.version:unknown}") String version) {
        this.vault = vault;
        this.csrfTokens = csrfTokens;
        this.version = version;
    }

    @GetMapping("/status")
    public Map<String, Object> status(HttpServletRequest request) {
        return Map.of("configured", vault.isConfigured(), "version", version,
                "csrfToken", csrfTokens.token(request));
    }

    @PostMapping("/test-database")
    public Map<String, String> testDatabase(@RequestBody BootstrapRequest request) {
        ensureNotConfigured();
        validateDatabase(request);
        try (var connection = database(request).getConnection(); var statement = connection.createStatement()) {
            statement.setQueryTimeout(10);
            statement.execute("SELECT 1");
            return Map.of("message", "Databázové připojení je dostupné.");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Databázi se nepodařilo připojit. Zkontrolujte server, port, databázi a oprávnění.");
        }
    }

    @PostMapping("/test-smtp")
    public Map<String, String> testSmtp(@RequestBody BootstrapRequest request) {
        ensureNotConfigured();
        validateSmtp(request);
        sendTestMessage(request);
        return Map.of("message", "Zkušební e-mail byl úspěšně odeslán.");
    }

    @PostMapping("/complete")
    public Map<String, String> complete(@RequestBody BootstrapRequest request) {
        ensureNotConfigured();
        validateRequest(request);
        RuntimeConfiguration configuration = configuration(request);
        DataSource dataSource = database(request);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        try {
            sendTestMessage(request);
            new ResourceDatabasePopulator(new ClassPathResource("db/schema.sql")).execute(dataSource);
            String passwordHash = new BCryptPasswordEncoder(12).encode(request.adminPassword());
            jdbc.update("INSERT INTO rw_users(username,email,password_hash,role,language) VALUES (?,?,?,'ADMIN','cs')",
                    request.adminUsername().trim(), request.adminEmail().trim(), passwordHash);
            try {
                vault.write(configuration);
            } catch (RuntimeException exception) {
                jdbc.update("DELETE FROM rw_users WHERE username = ?", request.adminUsername().trim());
                throw exception;
            }
            return Map.of("message", "Konfigurace byla uložena a účet správce vytvořen.");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "První nastavení se nepodařilo dokončit. Ověřte databázi, SMTP a runtime šifrovací klíč.");
        }
    }

    private void ensureNotConfigured() {
        if (vault.isConfigured()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Aplikace je již nakonfigurována.");
    }

    private void validateRequest(BootstrapRequest request) {
        validateDatabase(request);
        validateSmtp(request);
        if (request.adminUsername() == null || !request.adminUsername().trim().matches("[A-Za-z0-9._-]{3,80}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uživatelské jméno může obsahovat písmena, číslice, tečku, podtržítko a pomlčku.");
        }
        if (!validEmail(request.adminEmail())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zadejte platný kontaktní e-mail správce.");
        }
        if (request.adminPassword() == null || request.adminPassword().length() < 14 || request.adminPassword().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Heslo správce musí mít 14 až 128 znaků.");
        }
    }

    private void validateDatabase(BootstrapRequest request) {
        if (request.dbHost() == null || !request.dbHost().matches("[A-Za-z0-9.:-]{1,253}")
                || request.dbName() == null || !request.dbName().matches("[A-Za-z0-9_]{1,63}")
                || request.dbUsername() == null || request.dbUsername().isBlank()
                || request.dbPassword() == null || request.dbPassword().isBlank()
                || request.dbPort() < 1 || request.dbPort() > 65535) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyplňte platné připojení k PostgreSQL.");
        }
    }

    private void validateSmtp(BootstrapRequest request) {
        if (request.smtpHost() == null || !request.smtpHost().matches("[A-Za-z0-9.-]{1,253}")
                || request.smtpPort() < 1 || request.smtpPort() > 65535
                || !validEmail(request.smtpFrom()) || !validEmail(request.testRecipient())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyplňte SMTP server, port, platného odesílatele a adresu pro zkušební e-mail.");
        }
    }

    private boolean validEmail(String value) {
        return value != null && value.length() <= 254 && value.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    }

    private RuntimeConfiguration configuration(BootstrapRequest request) {
        return new RuntimeConfiguration(request.dbHost().trim(), request.dbPort(), request.dbName().trim(),
                request.dbUsername().trim(), request.dbPassword(), request.smtpHost().trim(),
                request.smtpPort(), blankToEmpty(request.smtpUsername()), blankToEmpty(request.smtpPassword()),
                request.smtpFrom().trim(), request.adminEmail().trim());
    }

    private DataSource database(BootstrapRequest request) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.postgresql.Driver");
        dataSource.setUrl("jdbc:postgresql://" + request.dbHost().trim() + ":" + request.dbPort() + "/" + request.dbName().trim()
                + "?connectTimeout=10&socketTimeout=20&sslmode=prefer");
        dataSource.setUsername(request.dbUsername().trim());
        dataSource.setPassword(request.dbPassword());
        return dataSource;
    }

    private void sendTestMessage(BootstrapRequest request) {
        try {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost(request.smtpHost().trim());
            sender.setPort(request.smtpPort());
            sender.setUsername(blankToEmpty(request.smtpUsername()));
            sender.setPassword(blankToEmpty(request.smtpPassword()));
            Properties properties = sender.getJavaMailProperties();
            properties.put("mail.smtp.auth", !sender.getUsername().isBlank());
            properties.put("mail.smtp.starttls.enable", request.smtpPort() != 465);
            properties.put("mail.smtp.ssl.enable", request.smtpPort() == 465);
            properties.put("mail.smtp.connectiontimeout", "10000");
            properties.put("mail.smtp.timeout", "10000");
            properties.put("mail.smtp.writetimeout", "10000");
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(request.smtpFrom().trim());
            message.setTo(request.testRecipient().trim());
            message.setSubject("RealityWeb – test e-mailového připojení");
            message.setText("Testovací zpráva potvrzuje, že RealityWeb může odesílat e-mailová upozornění.");
            sender.send(message);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Testovací e-mail se nepodařilo odeslat. Zkontrolujte SMTP údaje, TLS a příjemce.");
        }
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    public record BootstrapRequest(String adminUsername, String adminEmail, String adminPassword,
                                  String dbHost, int dbPort, String dbName, String dbUsername, String dbPassword,
                                  String smtpHost, int smtpPort, String smtpUsername, String smtpPassword,
                                  String smtpFrom, String testRecipient) {}
}
