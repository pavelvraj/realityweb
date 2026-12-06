package cz.realityweb.app.jobs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.realityweb.app.api.UserJobsController.UserJobRequest;
import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import cz.realityweb.app.config.SmtpSecurity;
import cz.realityweb.app.jobs.CrawlerService.ExtractionSelectors;
import cz.realityweb.app.jobs.CrawlerService.PreviewListing;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Component
public class JobScheduler {
    private final JdbcTemplate jdbc;
    private final RuntimeConfigurationVault vault;
    private final CrawlerService crawler;
    private final ObjectMapper objectMapper;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public JobScheduler(JdbcTemplate jdbc, RuntimeConfigurationVault vault, CrawlerService crawler,
                        ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.vault = vault;
        this.crawler = crawler;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 30_000)
    public void poll() {
        if (!vault.isConfigured() || !running.compareAndSet(false, true)) return;
        try {
            runDueDownloadJobs();
            runDueUserJobs();
        } catch (Exception ignored) {
            // Job-level errors are recorded on the run row; the next poll can continue.
        } finally {
            running.set(false);
        }
    }

    private void runDueDownloadJobs() {
        List<DueDownloadJob> due = jdbc.query("""
                SELECT id,name,interval_minutes,source_ids::text
                FROM rw_download_job_definitions WHERE active=true AND next_run_at <= now()
                ORDER BY next_run_at LIMIT 4
                """, (rs, row) -> new DueDownloadJob(rs.getLong("id"), rs.getString("name"),
                rs.getInt("interval_minutes"), readLongs(rs.getString("source_ids"))));
        for (DueDownloadJob job : due) {
            int claimed = jdbc.update("""
                    UPDATE rw_download_job_definitions
                    SET next_run_at=now() + (interval_minutes * interval '1 minute')
                    WHERE id=? AND active=true AND next_run_at <= now()
                    """, job.id());
            if (claimed == 1) executeDownloadJob(job);
        }
    }

    private void executeDownloadJob(DueDownloadJob job) {
        long runId = jdbc.queryForObject("""
                INSERT INTO rw_download_job_runs(definition_id,name,status,started_at)
                VALUES (?,?,'RUNNING',now()) RETURNING id
                """, Long.class, job.id(), job.name());
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        int successfulSources = 0;
        for (Long sourceId : job.sourceIds()) {
            Source source = source(sourceId);
            if (source == null) {
                errors.add("Zdroj " + sourceId + ": web nebyl nalezen.");
                continue;
            }
            try {
                ExtractionSelectors selectors = objectMapper.readValue(source.selectors(), ExtractionSelectors.class);
                List<PreviewListing> listings = crawler.extractAllPages(source.baseUrl(), selectors);
                for (PreviewListing listing : listings) saveListing(source.id(), selectors, listing);
                counts.put(source.name(), listings.size());
                successfulSources++;
                jdbc.update("UPDATE rw_sources SET last_checked_at=now() WHERE id=?", source.id());
            } catch (Exception exception) {
                errors.add(source.name() + ": " + safeError(exception));
            }
        }
        String status = errors.isEmpty() ? "SUCCEEDED" : successfulSources == 0 ? "FAILED" : "PARTIAL";
        String error = errors.isEmpty() ? null : String.join("\n", errors);
        jdbc.update("UPDATE rw_download_job_runs SET status=?,counts=?::jsonb,error=?,ended_at=now() WHERE id=?",
                status, json(counts), error, runId);
    }

    private void runDueUserJobs() {
        List<DueUserJob> due = jdbc.query("""
                SELECT id,user_id,name,recipient_email,frequency,filters::text,source_ids::text
                FROM rw_user_job_definitions WHERE active=true AND next_run_at <= now()
                ORDER BY next_run_at LIMIT 10
                """, (rs, row) -> new DueUserJob(rs.getLong("id"), rs.getLong("user_id"),
                rs.getString("name"), rs.getString("recipient_email"), rs.getString("frequency"),
                rs.getString("filters"), readLongs(rs.getString("source_ids"))));
        for (DueUserJob job : due) {
            int claimed = jdbc.update("""
                    UPDATE rw_user_job_definitions
                    SET next_run_at=now() + CASE WHEN frequency='daily' THEN interval '1 day' ELSE interval '7 days' END
                    WHERE id=? AND active=true AND next_run_at <= now()
                    """, job.id());
            if (claimed == 1) executeUserJob(job);
        }
    }

    private void executeUserJob(DueUserJob job) {
        long runId = jdbc.queryForObject("""
                INSERT INTO rw_user_job_runs(definition_id,user_id,name,recipient_email,status,filters,started_at)
                VALUES (?,?,?,?,'RUNNING',?::jsonb,now()) RETURNING id
                """, Long.class, job.id(), job.userId(), job.name(), job.recipient(), job.filters());
        try {
            Map<String, Object> filters = readObjectMap(job.filters());
            List<ListingRow> matches = findMatches(job, filters);
            Map<String, Integer> counts = matches.stream().collect(Collectors.groupingBy(
                    ListingRow::sourceName, LinkedHashMap::new, Collectors.summingInt(ignored -> 1)));
            sendOffers(job, matches);
            jdbc.update("UPDATE rw_user_job_runs SET status='SUCCEEDED',counts=?::jsonb,ended_at=now() WHERE id=?",
                    json(counts), runId);
        } catch (Exception exception) {
            jdbc.update("UPDATE rw_user_job_runs SET status='FAILED',error=?,ended_at=now() WHERE id=?",
                    safeError(exception), runId);
        }
    }

    private List<ListingRow> findMatches(DueUserJob job, Map<String, Object> filters) {
        if (job.sourceIds().isEmpty()) return List.of();
        String placeholders = String.join(",", job.sourceIds().stream().map(ignored -> "?").toList());
        StringBuilder sql = new StringBuilder("""
                SELECT s.name AS source_name,l.title,l.city,l.price,l.currency,l.url
                FROM rw_listings l JOIN rw_sources s ON s.id=l.source_id
                WHERE s.state='ACTIVE' AND l.source_id IN (
                """).append(placeholders).append(")");
        List<Object> args = new ArrayList<>(job.sourceIds());
        Object city = filters.get("city");
        if (city instanceof String value && !value.isBlank()) {
            sql.append(" AND lower(l.city) LIKE lower(?)");
            args.add("%" + value + "%");
        }
        Object maxPrice = filters.get("maxPrice");
        if (maxPrice instanceof String value && !value.isBlank()) {
            try {
                sql.append(" AND l.price <= ?");
                args.add(new BigDecimal(value));
            } catch (NumberFormatException ignored) { /* invalid filter is ignored */ }
        }
        sql.append(" ORDER BY l.fetched_at DESC LIMIT 100");
        return jdbc.query(sql.toString(), (rs, row) -> new ListingRow(
                rs.getString("source_name"), rs.getString("title"), rs.getString("city"),
                rs.getBigDecimal("price"), rs.getString("currency"), rs.getString("url")), args.toArray());
    }

    private void sendOffers(DueUserJob job, List<ListingRow> listings) {
        RuntimeConfiguration config = vault.read().orElseThrow();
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
        message.setTo(job.recipient());
        message.setSubject("RealityWeb – " + job.name());
        if (listings.isEmpty()) {
            message.setText("V tomto termínu se podle vašeho filtru nenašly nové nabídky.");
        } else {
            StringBuilder body = new StringBuilder("Nabídky z již stažených dat:\n\n");
            for (ListingRow listing : listings) {
                body.append(listing.title()).append("\n")
                        .append(listing.city()).append(" · ").append(formatPrice(listing.price(), listing.currency())).append("\n")
                        .append(listing.url()).append("\n\n");
            }
            message.setText(body.toString());
        }
        sender.send(message);
    }

    private void saveListing(long sourceId, ExtractionSelectors selectors, PreviewListing listing) {
        if (listing.url().isBlank()) return;
        BigDecimal price = numeric(listing.price());
        BigDecimal area = numeric(listing.area());
        String title = listing.title().length() > 500 ? listing.title().substring(0, 500) : listing.title();
        String externalId = (listing.externalId() != null && !listing.externalId().isBlank())
                ? listing.externalId()
                : CrawlerService.deriveExternalId(listing.url(), null, selectors.idSelector(), selectors.idPattern());
        if (externalId.length() > 1000) externalId = externalId.substring(0, 1000);
        jdbc.update("""
                INSERT INTO rw_listings(source_id,external_id,title,city,property_type,offer_type,price,currency,
                                       area_m2,rooms,description,url,image_url,fetched_at)
                VALUES (?,?,?,?,?,?,?,'CZK',?,?,?,?,?,now())
                ON CONFLICT(source_id,external_id) DO UPDATE SET title=EXCLUDED.title,city=EXCLUDED.city,
                    property_type=EXCLUDED.property_type,offer_type=EXCLUDED.offer_type,price=EXCLUDED.price,
                    area_m2=EXCLUDED.area_m2,rooms=EXCLUDED.rooms,description=EXCLUDED.description,
                    url=EXCLUDED.url,image_url=EXCLUDED.image_url,
                    fetched_at=now()
                """, sourceId, externalId, title, safe(listing.city()), safe(selectors.propertyType()),
                safe(selectors.offerType()), price, area, safe(listing.rooms()), safe(listing.description()),
                listing.url(), safe(listing.imageUrl()));
    }

    private Source source(long id) {
        try {
            return jdbc.queryForObject("SELECT id,name,base_url,selectors::text FROM rw_sources WHERE id=? AND state='ACTIVE'",
                    (rs, row) -> new Source(rs.getLong("id"), rs.getString("name"), rs.getString("base_url"),
                            rs.getString("selectors")), id);
        } catch (Exception ignored) { return null; }
    }

    private BigDecimal numeric(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.replaceAll("[^0-9,.]", "").replace(',', '.');
        if (cleaned.isBlank()) return null;
        try { return new BigDecimal(cleaned); }
        catch (NumberFormatException ignored) {
            String digits = raw.replaceAll("[^0-9]", "");
            try { return digits.isBlank() ? null : new BigDecimal(digits); }
            catch (NumberFormatException ignoredAgain) { return null; }
        }
    }

    private String formatPrice(BigDecimal price, String currency) {
        return price == null ? "Cena na vyžádání" : price.stripTrailingZeros().toPlainString() + " " + currency;
    }

    private String safe(String value) {
        if (value == null) return "";
        return value.length() > 4000 ? value.substring(0, 4000) : value;
    }

    private String safeError(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) return "Úloha selhala (" + exception.getClass().getSimpleName() + ").";
        return message.length() > 1500 ? message.substring(0, 1500) : message;
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (Exception exception) { throw new IllegalStateException("Data could not be encoded.", exception); }
    }

    private List<Long> readLongs(String value) {
        try { return objectMapper.readValue(value, new TypeReference<>() {}); }
        catch (Exception ignored) { return List.of(); }
    }

    private Map<String, Object> readObjectMap(String value) {
        try { return objectMapper.readValue(value, new TypeReference<>() {}); }
        catch (Exception ignored) { return Map.of(); }
    }

    private record Source(long id, String name, String baseUrl, String selectors) {}
    private record DueDownloadJob(long id, String name, int intervalMinutes, List<Long> sourceIds) {}
    private record DueUserJob(long id, long userId, String name, String recipient, String frequency,
                              String filters, List<Long> sourceIds) {}
    private record ListingRow(String sourceName, String title, String city, BigDecimal price,
                              String currency, String url) {}
}
