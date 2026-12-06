package cz.realityweb.app.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.realityweb.app.auth.AuthUser;
import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import cz.realityweb.app.config.SmtpSecurity;
import cz.realityweb.app.jobs.CrawlerService;
import cz.realityweb.app.jobs.CrawlerService.ExtractionSelectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AdminController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final CrawlerService crawler;
    private final RuntimeConfigurationVault vault;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);

    public AdminController(JdbcTemplate jdbc, ObjectMapper objectMapper, CrawlerService crawler,
                           RuntimeConfigurationVault vault) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.crawler = crawler;
        this.vault = vault;
    }

    @GetMapping("/sources")
    public List<SourceDto> activeSources() {
        return sourceQuery(true);
    }

    @GetMapping("/admin/sources")
    public List<SourceDto> sources() {
        return sourceQuery(false);
    }

    @PostMapping("/admin/sources")
    public SourceDto addSource(@RequestBody SourceRequest request) {
        requireText(request.name(), "Zadejte název webu.");
        crawler.validatePublicUrl(request.baseUrl());
        long id = jdbc.queryForObject("""
                INSERT INTO rw_sources(name,base_url) VALUES (?,?) RETURNING id
                """, Long.class, request.name().trim(), request.baseUrl().trim());
        return sourceQuery(false).stream().filter(source -> source.id() == id).findFirst().orElseThrow();
    }

    @PutMapping("/admin/sources/{id}")
    public SourceDto updateSource(@PathVariable long id, @RequestBody SourceRequest request) {
        requireText(request.name(), "Zadejte název webu.");
        crawler.validatePublicUrl(request.baseUrl());
        if (jdbc.update("UPDATE rw_sources SET name=?,base_url=?,state='NEW' WHERE id=?",
                request.name().trim(), request.baseUrl().trim(), id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Web nebyl nalezen.");
        }
        return sourceQuery(false).stream().filter(source -> source.id() == id).findFirst().orElseThrow();
    }

    @DeleteMapping("/admin/sources/{id}")
    public Map<String, String> deleteSource(@PathVariable long id) {
        jdbc.update("DELETE FROM rw_sources WHERE id=?", id);
        return Map.of("message", "Web byl odstraněn.");
    }

    @PostMapping("/admin/sources/{id}/diagnose")
    public CrawlerService.Diagnostic diagnose(@PathVariable long id) {
        SourceDto source = findSource(id);
        ExtractionSelectors selectors = parseSourceSelectors(source.selectors());
        CrawlerService.Diagnostic result = crawler.inspect(source.baseUrl(), selectors);
        jdbc.update("UPDATE rw_sources SET last_checked_at=?,state=CASE WHEN state='NEW' THEN 'CHECKED' ELSE state END WHERE id=?",
                Timestamp.from(Instant.now()), id);
        return result;
    }

    @PostMapping("/admin/sources/{id}/preview")
    public List<CrawlerService.PreviewListing> preview(@PathVariable long id,
                                                        @RequestBody ExtractionSelectors selectors) {
        return crawler.preview(findSource(id).baseUrl(), selectors);
    }

    @PostMapping("/admin/sources/{id}/train")
    public Map<String, Object> train(@PathVariable long id, @RequestBody TrainRequest request) {
        if (!request.confirmed()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Potvrďte konfiguraci extrakce.");
        if (request.selectors() == null || request.selectors().cards() == null
                || request.selectors().cards().isBlank() || request.selectors().title() == null
                || request.selectors().title().isBlank() || request.selectors().link() == null
                || request.selectors().link().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyplňte selektor karty, názvu a odkazu.");
        }
        List<CrawlerService.PreviewListing> preview = crawler.preview(findSource(id).baseUrl(), request.selectors());
        if (preview.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selektory nevrátily žádné nabídky.");
        jdbc.update("UPDATE rw_sources SET selectors=?::jsonb,state='ACTIVE',last_checked_at=? WHERE id=?",
                json(request.selectors()), Timestamp.from(Instant.now()), id);
        return Map.of("message", "Konfigurace byla uložena.", "previewCount", preview.size());
    }

    @GetMapping("/admin/job-definitions")
    public List<JobDefinitionDto> jobDefinitions() {
        return jdbc.query("""
                SELECT id,name,interval_minutes,source_ids::text,active,next_run_at
                FROM rw_download_job_definitions ORDER BY id DESC
                """, (rs, row) -> new JobDefinitionDto(rs.getLong("id"), rs.getString("name"),
                rs.getInt("interval_minutes"), readLongs(rs.getString("source_ids")),
                rs.getBoolean("active"), iso(rs.getTimestamp("next_run_at"))));
    }

    @PostMapping("/admin/job-definitions")
    public JobDefinitionDto addJobDefinition(@RequestBody JobDefinitionRequest request) {
        requireText(request.name(), "Zadejte název úlohy.");
        if (request.intervalMinutes() < 15 || request.intervalMinutes() > 10080) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Interval musí být mezi 15 minutami a 7 dny.");
        }
        List<Long> sourceIds = requireActiveSources(request.sourceIds());
        long id = jdbc.queryForObject("""
                INSERT INTO rw_download_job_definitions(name,interval_minutes,source_ids,active,next_run_at)
                VALUES (?,?,?::jsonb,true,now()) RETURNING id
                """, Long.class, request.name().trim(), request.intervalMinutes(), json(sourceIds));
        return jobDefinitions().stream().filter(job -> job.id() == id).findFirst().orElseThrow();
    }

    @PutMapping("/admin/job-definitions/{id}")
    public JobDefinitionDto updateJob(@PathVariable long id, @RequestBody JobDefinitionRequest request) {
        requireText(request.name(), "Zadejte název úlohy.");
        if (request.intervalMinutes() < 15 || request.intervalMinutes() > 10080
                || request.sourceIds() == null || request.sourceIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ověřte interval a vyberte alespoň jeden web.");
        }
        List<Long> sourceIds = requireActiveSources(request.sourceIds());
        if (jdbc.update("""
                UPDATE rw_download_job_definitions
                SET name=?,interval_minutes=?,source_ids=?::jsonb
                WHERE id=?
                """, request.name().trim(), request.intervalMinutes(), json(sourceIds), id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Definice úlohy nebyla nalezena.");
        }
        return jobDefinitions().stream().filter(job -> job.id() == id).findFirst().orElseThrow();
    }

    @org.springframework.web.bind.annotation.PatchMapping("/admin/job-definitions/{id}/active")
    public Map<String, String> setJobActive(@PathVariable long id, @RequestBody ActiveRequest request) {
        if (jdbc.update("UPDATE rw_download_job_definitions SET active=? WHERE id=?", request.active(), id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Definice úlohy nebyla nalezena.");
        }
        return Map.of("message", "Definice úlohy byla aktualizována.");
    }

    @DeleteMapping("/admin/job-definitions/{id}")
    public Map<String, String> deleteJob(@PathVariable long id) {
        jdbc.update("DELETE FROM rw_download_job_definitions WHERE id=?", id);
        return Map.of("message", "Definice úlohy byla odstraněna.");
    }

    @GetMapping("/admin/runs/downloads")
    public List<RunDto> downloadRuns() {
        return jdbc.query("""
                SELECT id,name,status,counts::text,error,started_at,ended_at
                FROM rw_download_job_runs ORDER BY started_at DESC LIMIT 100
                """, (rs, row) -> new RunDto(rs.getLong("id"), rs.getString("name"), rs.getString("status"),
                rs.getTimestamp("started_at").toInstant().toString(), iso(rs.getTimestamp("ended_at")),
                readStringMap(rs.getString("counts")), rs.getString("error")));
    }

    @GetMapping("/admin/runs/users")
    public List<AdminUserRunDto> userRuns() {
        return jdbc.query("""
                SELECT r.id,r.name,u.username AS requester,r.recipient_email,r.filters::text,
                       r.status,r.counts::text,r.error,r.started_at,r.ended_at
                FROM rw_user_job_runs r JOIN rw_users u ON u.id=r.user_id
                ORDER BY r.started_at DESC LIMIT 100
                """, (rs, row) -> new AdminUserRunDto(rs.getLong("id"), rs.getString("name"),
                rs.getString("requester"), rs.getString("recipient_email"), readObjectMap(rs.getString("filters")),
                rs.getString("status"),
                rs.getTimestamp("started_at").toInstant().toString(), iso(rs.getTimestamp("ended_at")),
                readStringMap(rs.getString("counts")), rs.getString("error")));
    }

    @GetMapping("/admin/users")
    public List<UserDto> users() {
        return jdbc.query("""
                SELECT id,username,email,role,language,mfa_enabled,created_at
                FROM rw_users ORDER BY username
                """, (rs, row) -> new UserDto(rs.getLong("id"), rs.getString("username"),
                rs.getString("email"), rs.getString("role"), rs.getString("language"),
                rs.getBoolean("mfa_enabled"), iso(rs.getTimestamp("created_at"))));
    }

    @PostMapping("/admin/users")
    public UserDto addUser(@RequestBody NewUserRequest request) {
        requireText(request.username(), "Zadejte uživatelské jméno.");
        if (!request.username().trim().matches("[A-Za-z0-9._-]{3,80}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uživatelské jméno není platné.");
        }
        if (request.password() == null || request.password().length() < 14 || request.password().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Heslo musí mít 14 až 128 znaků.");
        }
        if (request.email() == null || !request.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zadejte platný e-mail.");
        }
        String role = "ADMIN".equals(request.role()) ? "ADMIN" : "USER";
        long id;
        try {
            id = jdbc.queryForObject("""
                    INSERT INTO rw_users(username,email,password_hash,role,language)
                    VALUES (?,?,?,?,?) RETURNING id
                    """, Long.class, request.username().trim(), request.email().trim(),
                    passwords.encode(request.password()), role, "cs");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Uživatele nelze vytvořit. Zkontrolujte, zda jméno již není použité.");
        }
        return users().stream().filter(user -> user.id() == id).findFirst().orElseThrow();
    }

    @GetMapping("/admin/settings")
    public Map<String, String> settings() {
        RuntimeConfiguration config = vault.read().orElseThrow();
        Map<String, String> result = new LinkedHashMap<>();
        result.put("dbHost", config.dbHost());
        result.put("dbPort", String.valueOf(config.dbPort()));
        result.put("dbName", config.dbName());
        result.put("dbUsername", config.dbUsername());
        result.put("smtpHost", config.smtpHost());
        result.put("smtpPort", String.valueOf(config.smtpPort()));
        result.put("smtpSecurity", config.smtpSecurity());
        result.put("smtpUsername", config.smtpUsername());
        result.put("smtpFrom", config.smtpFrom());
        result.put("dbPassword", "");
        result.put("smtpPassword", "");
        return result;
    }

    @PutMapping("/admin/settings/database")
    public Map<String, String> updateDatabaseSettings(@RequestBody Map<String, String> values) {
        RuntimeConfiguration current = vault.read().orElseThrow();
        RuntimeConfiguration next = new RuntimeConfiguration(
                value(values, "dbHost", current.dbHost()), integer(values, "dbPort", current.dbPort()),
                value(values, "dbName", current.dbName()), value(values, "dbUsername", current.dbUsername()),
                secret(values, "dbPassword", current.dbPassword()), current.smtpHost(), current.smtpPort(),
                current.smtpSecurity(), current.smtpUsername(), current.smtpPassword(), current.smtpFrom(), current.adminContactEmail());
        validateSavedDatabase(next);
        DataSource test = dataSource(next);
        try (var connection = test.getConnection(); var statement = connection.createStatement()) {
            statement.execute("SELECT 1");
            vault.write(next);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Databázové připojení nelze ověřit.");
        }
        return Map.of("message", "Databázové nastavení bylo uloženo.");
    }

    @PutMapping("/admin/settings/smtp")
    public Map<String, String> updateSmtpSettings(@RequestBody Map<String, String> values) {
        RuntimeConfiguration current = vault.read().orElseThrow();
        RuntimeConfiguration next = new RuntimeConfiguration(current.dbHost(), current.dbPort(), current.dbName(),
                current.dbUsername(), current.dbPassword(), value(values, "smtpHost", current.smtpHost()),
                integer(values, "smtpPort", current.smtpPort()), value(values, "smtpSecurity", current.smtpSecurity()),
                value(values, "smtpUsername", current.smtpUsername()),
                secret(values, "smtpPassword", current.smtpPassword()), value(values, "smtpFrom", current.smtpFrom()),
                current.adminContactEmail());
        validateSavedSmtp(next);
        vault.write(next);
        return Map.of("message", "SMTP nastavení bylo uloženo.");
    }

    @PostMapping("/admin/settings/test-database")
    public Map<String, String> testDatabase() {
        RuntimeConfiguration config = vault.read().orElseThrow();
        try (var connection = dataSource(config).getConnection(); var statement = connection.createStatement()) {
            statement.execute("SELECT 1");
            return Map.of("message", "Databáze je dostupná.");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Databázové připojení nelze ověřit.");
        }
    }

    @PostMapping("/admin/settings/test-smtp")
    public Map<String, String> testSmtp() {
        RuntimeConfiguration config = vault.read().orElseThrow();
        sendTestMessage(config);
        return Map.of("message", "Zkušební e-mail byl odeslán.");
    }

    private void sendTestMessage(RuntimeConfiguration config) {
        try {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost(config.smtpHost());
            sender.setPort(config.smtpPort());
            sender.setUsername(config.smtpUsername());
            sender.setPassword(config.smtpPassword());
            sender.getJavaMailProperties().put("mail.smtp.auth", !config.smtpUsername().isBlank());
            SmtpSecurity.apply(sender.getJavaMailProperties(), config.smtpSecurity());
            sender.getJavaMailProperties().put("mail.smtp.connectiontimeout", "10000");
            sender.getJavaMailProperties().put("mail.smtp.timeout", "10000");
            sender.getJavaMailProperties().put("mail.smtp.writetimeout", "10000");
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(config.smtpFrom());
            message.setTo(config.adminContactEmail());
            message.setSubject("RealityWeb – test e-mailového připojení");
            message.setText("Testovací zpráva od RealityWeb.");
            sender.send(message);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Testovací e-mail se nepodařilo odeslat.");
        }
    }

    private DataSource dataSource(RuntimeConfiguration config) {
        DriverManagerDataSource source = new DriverManagerDataSource();
        source.setDriverClassName("org.postgresql.Driver");
        source.setUrl(config.jdbcUrl());
        source.setUsername(config.dbUsername());
        source.setPassword(config.dbPassword());
        return source;
    }

    private void validateSavedDatabase(RuntimeConfiguration config) {
        if (!config.dbHost().matches("[A-Za-z0-9.:-]{1,253}") || !config.dbName().matches("[A-Za-z0-9_]{1,63}")
                || config.dbPort() < 1 || config.dbPort() > 65535) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Databázové údaje nejsou platné.");
        }
    }

    private void validateSavedSmtp(RuntimeConfiguration config) {
        if (config.smtpHost() == null || !config.smtpHost().matches("[A-Za-z0-9.-]{1,253}")
                || config.smtpPort() < 1 || config.smtpPort() > 65535
                || !SmtpSecurity.isValid(config.smtpSecurity())
                || config.smtpFrom() == null || !config.smtpFrom().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SMTP údaje nebo režim zabezpečení nejsou platné.");
        }
    }

    private SourceDto findSource(long id) {
        return sourceQuery(false).stream().filter(source -> source.id() == id).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Web nebyl nalezen."));
    }

    private List<SourceDto> sourceQuery(boolean activeOnly) {
        String stateFilter = activeOnly ? "WHERE s.state='ACTIVE'" : "";
        return jdbc.query("""
                SELECT s.id,s.name,s.base_url,s.state,s.last_checked_at,s.selectors::text AS selectors,count(l.id) AS listing_count
                FROM rw_sources s LEFT JOIN rw_listings l ON l.source_id=s.id
                """ + stateFilter + " GROUP BY s.id ORDER BY s.name",
                (rs, row) -> new SourceDto(rs.getLong("id"), rs.getString("name"), rs.getString("base_url"),
                        rs.getString("state"), rs.getLong("listing_count"), iso(rs.getTimestamp("last_checked_at")),
                        rs.getString("selectors")));
    }

    private ExtractionSelectors parseSourceSelectors(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.trim())) {
            return CrawlerService.defaultSelectors();
        }
        try {
            return objectMapper.readValue(json, ExtractionSelectors.class);
        } catch (Exception ignored) {
            return CrawlerService.defaultSelectors();
        }
    }

    private void requireText(String value, String message) {
        if (value == null || value.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (Exception exception) { throw new IllegalStateException("Data could not be encoded.", exception); }
    }

    private List<Long> readLongs(String value) {
        try { return objectMapper.readValue(value, new TypeReference<>() {}); }
        catch (Exception ignored) { return List.of(); }
    }

    private List<Long> requireActiveSources(List<Long> requested) {
        List<Long> ids = requested == null ? List.of() : requested.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyberte alespoň jeden naučený web.");
        String placeholders = String.join(",", ids.stream().map(ignored -> "?").toList());
        Integer activeCount = jdbc.queryForObject("SELECT count(*) FROM rw_sources WHERE state='ACTIVE' AND id IN (" + placeholders + ")",
                Integer.class, ids.toArray());
        if (activeCount == null || activeCount != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyberte pouze naučené a aktivní weby.");
        }
        return ids;
    }

    private Map<String, Integer> readStringMap(String value) {
        try { return objectMapper.readValue(value, new TypeReference<>() {}); }
        catch (Exception ignored) { return Map.of(); }
    }

    private Map<String, Object> readObjectMap(String value) {
        try { return objectMapper.readValue(value, new TypeReference<>() {}); }
        catch (Exception ignored) { return Map.of(); }
    }

    private String iso(Timestamp value) { return value == null ? "" : value.toInstant().toString(); }
    private String value(Map<String, String> source, String key, String fallback) {
        String value = source.get(key);
        return value == null || value.isBlank() ? fallback : value.trim();
    }
    private String secret(Map<String, String> source, String key, String fallback) {
        String value = source.get(key);
        return value == null || value.isBlank() ? fallback : value;
    }
    private int integer(Map<String, String> source, String key, int fallback) {
        try { return Integer.parseInt(source.get(key)); }
        catch (Exception ignored) { return fallback; }
    }

    public record SourceRequest(String name, String baseUrl) {}
    public record SourceDto(long id, String name, String baseUrl, String state, long listingCount, String checkedAt, String selectors) {}
    public record TrainRequest(ExtractionSelectors selectors, boolean confirmed) {}
    public record JobDefinitionRequest(String name, int intervalMinutes, List<Long> sourceIds) {}
    public record JobDefinitionDto(long id, String name, int intervalMinutes, List<Long> sourceIds, boolean active, String nextRunAt) {}
    public record ActiveRequest(boolean active) {}
    public record RunDto(long id, String name, String status, String startedAt, String endedAt, Map<String, Integer> counts, String error) {}
    public record AdminUserRunDto(long id, String name, String requester, String recipientEmail,
                                  Map<String, Object> filters, String status, String startedAt,
                                  String endedAt, Map<String, Integer> counts, String error) {}
    public record UserDto(long id, String username, String email, String role, String language, boolean mfaEnabled, String createdAt) {}
    public record NewUserRequest(String username, String email, String password, String role) {}
}
