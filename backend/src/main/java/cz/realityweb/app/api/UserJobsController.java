package cz.realityweb.app.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.realityweb.app.auth.AuthUser;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/user")
public class UserJobsController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public UserJobsController(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/jobs")
    public List<UserJobDto> jobs(@RequestAttribute("rw.authenticatedUser") AuthUser user) {
        return jdbc.query("""
                SELECT id,name,recipient_email,frequency,active,created_at
                FROM rw_user_job_definitions WHERE user_id=? ORDER BY created_at DESC
                """, (rs, row) -> new UserJobDto(rs.getLong("id"), rs.getString("name"),
                rs.getString("recipient_email"), rs.getString("frequency"), rs.getBoolean("active"),
                rs.getTimestamp("created_at").toInstant().toString()), user.id());
    }

    @PostMapping("/jobs")
    public UserJobDto create(@RequestAttribute("rw.authenticatedUser") AuthUser user,
                             @RequestBody UserJobRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zadejte název zasílání.");
        }
        if (request.name().trim().length() > 160 || request.email() == null || request.email().length() > 254
                || !request.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zadejte platný e-mail příjemce.");
        }
        if (request.city() != null && request.city().length() > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Město nebo oblast je příliš dlouhá.");
        }
        if (request.maxPrice() != null && !request.maxPrice().isBlank()) {
            try {
                if (new java.math.BigDecimal(request.maxPrice().trim().replace(',', '.')).signum() <= 0) throw new NumberFormatException();
            } catch (NumberFormatException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Maximální cena musí být kladné číslo.");
            }
        }
        if (!"daily".equals(request.frequency()) && !"weekly".equals(request.frequency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyberte denní nebo týdenní zasílání.");
        }
        List<Long> sourceIds = request.sourceIds() == null ? List.of() : request.sourceIds().stream().distinct().toList();
        if (sourceIds.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyberte alespoň jeden naučený web.");
        String placeholders = String.join(",", sourceIds.stream().map(ignored -> "?").toList());
        Integer activeCount = jdbc.queryForObject("SELECT count(*) FROM rw_sources WHERE state='ACTIVE' AND id IN (" + placeholders + ")",
                Integer.class, sourceIds.toArray());
        if (activeCount == null || activeCount != sourceIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vyberte pouze naučené a aktivní weby.");
        }
        Instant nextRun = Instant.now().plus("daily".equals(request.frequency()) ? 1 : 7, ChronoUnit.DAYS);
        Map<String, Object> filters = Map.of(
                "city", request.city() == null ? "" : request.city().trim(),
                "maxPrice", request.maxPrice() == null ? "" : request.maxPrice().trim());
        long id = jdbc.queryForObject("""
                INSERT INTO rw_user_job_definitions(user_id,name,recipient_email,frequency,filters,source_ids,active,next_run_at)
                VALUES (?,?,?, ?,?::jsonb,?::jsonb,?,?) RETURNING id
                """, Long.class, user.id(), request.name().trim(), request.email().trim(), request.frequency(),
                json(filters), json(sourceIds), request.active(), Timestamp.from(nextRun));
        return jobs(user).stream().filter(job -> job.id() == id).findFirst().orElseThrow();
    }

    @GetMapping("/runs")
    public List<AdminController.RunDto> runs(@RequestAttribute("rw.authenticatedUser") AuthUser user) {
        return jdbc.query("""
                SELECT id,name,status,counts::text,error,started_at,ended_at
                FROM rw_user_job_runs WHERE user_id=? ORDER BY started_at DESC LIMIT 100
                """, (rs, row) -> new AdminController.RunDto(rs.getLong("id"), rs.getString("name"),
                rs.getString("status"), rs.getTimestamp("started_at").toInstant().toString(),
                rs.getTimestamp("ended_at") == null ? "" : rs.getTimestamp("ended_at").toInstant().toString(),
                readStringMap(rs.getString("counts")), rs.getString("error")), user.id());
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (Exception exception) { throw new IllegalStateException("Data could not be encoded.", exception); }
    }

    private Map<String, Integer> readStringMap(String value) {
        try { return objectMapper.readValue(value, new TypeReference<>() {}); }
        catch (Exception ignored) { return Map.of(); }
    }

    public record UserJobRequest(String name, String city, String maxPrice, String email,
                                 String frequency, List<Long> sourceIds, boolean active) {}
    public record UserJobDto(long id, String name, String email, String frequency, boolean active, String createdAt) {}
}
