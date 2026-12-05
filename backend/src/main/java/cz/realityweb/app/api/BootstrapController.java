package cz.realityweb.app.api;

import cz.realityweb.app.auth.CsrfTokenService;
import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import cz.realityweb.app.config.SmtpSecurity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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
        try {
            prepareDatabase(request);
            return Map.of("message", "Připojení je ověřené a databázové struktury jsou připravené.");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "PostgreSQL nelze připravit. Detail: " + diagnosticDetails(exception, request), exception);
        }
    }

    @PostMapping("/test-smtp")
    public Map<String, String> testSmtp(@RequestBody BootstrapRequest request) {
        ensureNotConfigured();
        validateSmtp(request);
        try {
            sendTestMessage(request);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Testovací e-mail se nepodařilo odeslat. Detail: " + diagnosticDetails(exception, request), exception);
        }
        return Map.of("message", "Zkušební e-mail byl úspěšně odeslán.");
    }

    @PostMapping("/complete")
    public Map<String, String> complete(@RequestBody BootstrapRequest request) {
        ensureNotConfigured();
        validateRequest(request);
        RuntimeConfiguration configuration = configuration(request);
        String phase = "přípravy databáze a jejích tabulek";
        try {
            prepareDatabase(request);
            phase = "odeslání zkušebního e-mailu přes SMTP";
            sendTestMessage(request);
            phase = "vytvoření účtu správce v PostgreSQL";
            JdbcTemplate jdbc = new JdbcTemplate(database(request));
            String passwordHash = new BCryptPasswordEncoder(12).encode(request.adminPassword());
            jdbc.update("INSERT INTO rw_users(username,email,password_hash,role,language) VALUES (?,?,?,'ADMIN','cs')",
                    request.adminUsername().trim(), request.adminEmail().trim(), passwordHash);
            phase = "uložení šifrované konfigurace RealityWeb";
            try {
                vault.write(configuration);
            } catch (RuntimeException exception) {
                try {
                    jdbc.update("DELETE FROM rw_users WHERE username = ?", request.adminUsername().trim());
                } catch (RuntimeException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
            return Map.of("message", "Konfigurace byla uložena a účet správce vytvořen.");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "První nastavení selhalo během " + phase + ". Detail: " + diagnosticDetails(exception, request), exception);
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleBootstrapError(ResponseStatusException exception) {
        String message = exception.getReason();
        if (message == null || message.isBlank()) message = "Požadavek při prvním nastavení se nezdařil.";
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", message));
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
        boolean adminUsernameProvided = request.dbAdminUsername() != null && !request.dbAdminUsername().isBlank();
        boolean adminPasswordProvided = request.dbAdminPassword() != null && !request.dbAdminPassword().isBlank();
        boolean invalidOptionalAdmin = adminUsernameProvided != adminPasswordProvided
                || (adminUsernameProvided && (!validIdentifier(request.dbAdminUsername())
                || request.dbAdminPassword().length() > 256
                || request.dbAdminUsername().equalsIgnoreCase(request.dbUsername())));
        if (request.dbHost() == null || !request.dbHost().matches("[A-Za-z0-9.:-]{1,253}")
                || !validIdentifier(request.dbName()) || request.dbName().equalsIgnoreCase("postgres")
                || request.dbName().equalsIgnoreCase("template0") || request.dbName().equalsIgnoreCase("template1")
                || !validIdentifier(request.dbUsername()) || request.dbPassword() == null || request.dbPassword().isBlank()
                || request.dbPassword().length() > 128
                || invalidOptionalAdmin
                || request.dbPort() < 1 || request.dbPort() > 65535) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vyplňte platné aplikační připojení. Volitelný PostgreSQL správce vyžaduje uživatelské jméno i heslo a musí se lišit od aplikačního účtu.");
        }
    }

    private boolean validIdentifier(String value) {
        return value != null && value.matches("[A-Za-z_][A-Za-z0-9_]{0,62}");
    }

    private void validateSmtp(BootstrapRequest request) {
        if (request.smtpHost() == null || !request.smtpHost().matches("[A-Za-z0-9.-]{1,253}")
                || request.smtpPort() < 1 || request.smtpPort() > 65535
                || !SmtpSecurity.isValid(request.smtpSecurity())
                || !validEmail(request.smtpFrom()) || !validEmail(request.testRecipient())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vyplňte SMTP server, port, režim zabezpečení, platného odesílatele a adresu pro zkušební e-mail.");
        }
    }

    private boolean validEmail(String value) {
        return value != null && value.length() <= 254 && value.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    }

    private RuntimeConfiguration configuration(BootstrapRequest request) {
        return new RuntimeConfiguration(request.dbHost().trim(), request.dbPort(), request.dbName().trim(),
                request.dbUsername().trim(), request.dbPassword(), request.smtpHost().trim(),
                request.smtpPort(), SmtpSecurity.normalize(request.smtpSecurity(), request.smtpPort()),
                blankToEmpty(request.smtpUsername()), blankToEmpty(request.smtpPassword()),
                request.smtpFrom().trim(), request.adminEmail().trim());
    }

    private void prepareDatabase(BootstrapRequest request) throws Exception {
        if (hasAdminCredentials(request)) provisionDatabaseWithAdmin(request);

        DataSource appDataSource = database(request);
        try (Connection app = appDataSource.getConnection(); Statement statement = app.createStatement()) {
            statement.setQueryTimeout(10);
            statement.execute("SELECT 1");
        }
        new ResourceDatabasePopulator(new ClassPathResource("db/schema.sql")).execute(appDataSource);
    }

    private boolean hasAdminCredentials(BootstrapRequest request) {
        return request.dbAdminUsername() != null && !request.dbAdminUsername().isBlank()
                && request.dbAdminPassword() != null && !request.dbAdminPassword().isBlank();
    }

    private void provisionDatabaseWithAdmin(BootstrapRequest request) throws Exception {
        String appUsername = request.dbUsername().trim();
        String databaseName = request.dbName().trim();
        boolean needsAppGrants;
        try (Connection admin = adminDatabase(request).getConnection()) {
            if (roleExists(admin, appUsername)) {
                executeFormatted(admin,
                        "ALTER ROLE %I WITH LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS NOINHERIT",
                        appUsername, request.dbPassword());
            } else {
                executeFormatted(admin,
                        "CREATE ROLE %I WITH LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS NOINHERIT",
                        appUsername, request.dbPassword());
            }

            if (!databaseExists(admin, databaseName)) {
                executeFormatted(admin, "CREATE DATABASE %I OWNER %I", databaseName, appUsername);
                needsAppGrants = false;
            } else {
                needsAppGrants = !databaseOwner(admin, databaseName).equalsIgnoreCase(appUsername);
            }
            if (needsAppGrants) {
                executeFormatted(admin, "GRANT CONNECT, CREATE, TEMPORARY ON DATABASE %I TO %I",
                        databaseName, appUsername);
            }
        }

        if (needsAppGrants) {
            try (Connection admin = databaseAsAdmin(request).getConnection()) {
                executeFormatted(admin, "GRANT USAGE, CREATE ON SCHEMA public TO %I", appUsername);
                executeFormatted(admin, "GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO %I", appUsername);
                executeFormatted(admin, "GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO %I", appUsername);
            }
        }

    }

    private boolean roleExists(Connection connection, String username) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM pg_roles WHERE rolname = ?")) {
            statement.setString(1, username);
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    private boolean databaseExists(Connection connection, String databaseName) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            statement.setString(1, databaseName);
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    private String databaseOwner(Connection connection, String databaseName) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = ?")) {
            statement.setString(1, databaseName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : "";
            }
        }
    }

    private void executeFormatted(Connection connection, String format, String... values) throws Exception {
        String sql;
        try (PreparedStatement statement = connection.prepareStatement("SELECT format(?, "
                + String.join(", ", java.util.Collections.nCopies(values.length, "?")) + ")")) {
            statement.setString(1, format);
            for (int index = 0; index < values.length; index++) statement.setString(index + 2, values[index]);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new IllegalStateException("PostgreSQL did not return a formatted statement.");
                sql = result.getString(1);
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(15);
            statement.execute(sql);
        }
    }

    private DataSource adminDatabase(BootstrapRequest request) {
        return dataSource(request, "postgres", request.dbAdminUsername(), request.dbAdminPassword());
    }

    private DataSource databaseAsAdmin(BootstrapRequest request) {
        return dataSource(request, request.dbName().trim(), request.dbAdminUsername(), request.dbAdminPassword());
    }

    private DataSource database(BootstrapRequest request) {
        return dataSource(request, request.dbName().trim(), request.dbUsername().trim(), request.dbPassword());
    }

    private DataSource dataSource(BootstrapRequest request, String databaseName, String username, String password) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.postgresql.Driver");
        dataSource.setUrl("jdbc:postgresql://" + request.dbHost().trim() + ":" + request.dbPort() + "/" + databaseName
                + "?connectTimeout=10&socketTimeout=20&sslmode=prefer");
        dataSource.setUsername(username.trim());
        dataSource.setPassword(password);
        return dataSource;
    }

    private void sendTestMessage(BootstrapRequest request) throws Exception {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(request.smtpHost().trim());
        sender.setPort(request.smtpPort());
        sender.setUsername(blankToEmpty(request.smtpUsername()));
        sender.setPassword(blankToEmpty(request.smtpPassword()));
        Properties properties = sender.getJavaMailProperties();
        properties.put("mail.smtp.auth", !sender.getUsername().isBlank());
        SmtpSecurity.apply(properties, request.smtpSecurity());
        setMailTimeouts(properties);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(request.smtpFrom().trim());
        message.setTo(request.testRecipient().trim());
        message.setSubject("RealityWeb – test e-mailového připojení");
        message.setText("Testovací zpráva potvrzuje, že RealityWeb může odesílat e-mailová upozornění.");
        sender.send(message);
    }

    private String diagnosticDetails(Throwable failure, BootstrapRequest request) {
        List<String> details = new ArrayList<>();
        Throwable current = failure;
        int depth = 0;
        while (current != null && depth++ < 6) {
            if (!(current instanceof ResponseStatusException)) {
                String type = current.getClass().getSimpleName();
                String message = current.getMessage();
                if (current instanceof SQLException sqlException && sqlException.getSQLState() != null) {
                    type += " [SQLSTATE " + sqlException.getSQLState() + "]";
                }
                String detail = type + (message == null || message.isBlank() ? "" : ": " + message);
                detail = detail.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s{2,}", " ").trim();
                if (!detail.isBlank() && !details.contains(detail)) details.add(detail);
            }
            current = current.getCause();
        }
        String result = details.isEmpty() ? failure.getClass().getSimpleName() : String.join(" -> ", details);
        String[] secrets = { request.adminPassword(), request.dbAdminPassword(), request.dbPassword(), request.smtpPassword() };
        for (String secret : secrets) {
            if (secret != null && !secret.isEmpty()) result = result.replace(secret, "[skryté]");
        }
        return result.length() <= 1200 ? result : result.substring(0, 1197) + "...";
    }

    private void setMailTimeouts(Properties properties) {
        properties.put("mail.smtp.connectiontimeout", "10000");
        properties.put("mail.smtp.timeout", "10000");
        properties.put("mail.smtp.writetimeout", "10000");
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    public record BootstrapRequest(String adminUsername, String adminEmail, String adminPassword,
                                  String dbHost, int dbPort, String dbName, String dbAdminUsername, String dbAdminPassword,
                                  String dbUsername, String dbPassword,
                                  String smtpHost, int smtpPort, String smtpSecurity, String smtpUsername, String smtpPassword,
                                  String smtpFrom, String testRecipient) { }
}
